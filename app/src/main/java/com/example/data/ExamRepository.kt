package com.example.data

import android.content.Context
import android.graphics.Bitmap
import com.example.omr.OmrEngine
import com.example.omr.ScoringEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ExamRepository(
    private val dao: ExamDao,
    private val appContext: Context
) {
    val examSummaries: Flow<List<ExamSummary>> = combine(
        dao.observeAllExams(),
        dao.observeAllKeys(),
        dao.observeAllScans()
    ) { exams, allKeys, allScans ->
        val keysByExam = allKeys.groupBy { it.examId }
        val scansByExam = allScans.groupBy { it.examId }
        exams.map { exam ->
            val scans = scansByExam[exam.id].orEmpty()
            val avg = if (scans.isNotEmpty()) {
                ScoringEngine.round2(scans.map { it.totalScore }.average())
            } else null
            ExamSummary(
                exam = exam,
                keyCount = keysByExam[exam.id]?.size ?: 0,
                scanCount = scans.size,
                averageScore = avg
            )
        }
    }

    fun observeExam(examId: Long): Flow<ExamEntity?> = dao.observeExam(examId)
    fun observeKeys(examId: Long): Flow<List<AnswerKeyEntity>> = dao.observeKeysForExam(examId)
    fun observeScans(examId: Long): Flow<List<ScanResultEntity>> = dao.observeScansForExam(examId)
    fun observeScan(scanId: Long): Flow<ScanResultEntity?> = dao.observeScanById(scanId)

    suspend fun getExam(examId: Long): ExamEntity? = dao.getExamById(examId)
    suspend fun getKeys(examId: Long): List<AnswerKeyEntity> = dao.getKeysForExam(examId)
    suspend fun getKeyByCode(examId: Long, code: String): AnswerKeyEntity? = dao.getKeyByCode(examId, code)
    suspend fun getKeyById(keyId: Long): AnswerKeyEntity? = dao.getKeyById(keyId)
    suspend fun getScan(scanId: Long): ScanResultEntity? = dao.getScanById(scanId)
    suspend fun getScans(examId: Long): List<ScanResultEntity> = dao.getScansForExam(examId)

    suspend fun createExam(exam: ExamEntity): Long = dao.insertExam(exam)

    suspend fun updateExam(exam: ExamEntity) {
        dao.updateExam(exam)
        regradeExamScans(exam.id)
    }

    suspend fun deleteExam(exam: ExamEntity) {
        val scans = dao.getScansForExam(exam.id)
        scans.forEach { deleteOverlayFile(it.overlayImagePath) }
        dao.deleteExam(exam)
    }

    suspend fun saveAnswerKey(
        examId: Long,
        examCode: String,
        p1: List<String>,
        p2: List<String>,
        p3: List<String>,
        existingId: Long = 0
    ): Long {
        val normalizedCode = examCode.filter { it.isDigit() }.padStart(4, '0').takeLast(4)
        val existing = if (existingId != 0L) dao.getKeyById(existingId) else dao.getKeyByCode(examId, normalizedCode)
        val entity = AnswerKeyEntity(
            id = existing?.id ?: 0L,
            examId = examId,
            examCode = normalizedCode,
            p1Json = JsonCodec.encodeStringList(List(40) { p1.getOrElse(it) { "" } }),
            p2Json = JsonCodec.encodeStringList(List(32) { p2.getOrElse(it) { "" } }),
            p3Json = JsonCodec.encodeStringList(List(6) { p3.getOrElse(it) { "" } }),
            updatedAt = System.currentTimeMillis()
        )
        val id = dao.upsertKey(entity)
        regradeExamScans(examId)
        return id
    }

    suspend fun deleteAnswerKey(key: AnswerKeyEntity) {
        dao.deleteKey(key)
        regradeExamScans(key.examId)
    }

    suspend fun gradeAndSaveScan(
        exam: ExamEntity,
        scanOutput: OmrEngine.ScanOutput,
        overrideKeyCode: String? = null
    ): ScanResultEntity = withContext(Dispatchers.Default) {
        val data = scanOutput.data ?: error("Scan output has no decoded data")
        val resolvedCode = overrideKeyCode ?: data.examCode
        val matchedKey = dao.getKeyByCode(exam.id, resolvedCode)
            ?: dao.getKeysForExam(exam.id).firstOrNull()

        val warnings = data.warnings.toMutableList()
        val keyData = if (matchedKey != null) {
            if (matchedKey.examCode != data.examCode) {
                warnings.add(
                    if (data.examCode.isBlank() || data.examCode.contains("?")) {
                        "Không đọc rõ mã đề, tạm chấm theo mã ${matchedKey.examCode}"
                    } else {
                        "Không tìm thấy đáp án mã ${data.examCode}, tạm chấm theo ${matchedKey.examCode}"
                    }
                )
            }
            matchedKey.toAnswerKeyData()
        } else {
            warnings.add("Chưa có đáp án cho bài thi này")
            ScoringEngine.AnswerKeyData(
                examCode = resolvedCode,
                p1 = List(40) { "" },
                p2 = List(32) { "" },
                p3 = List(6) { "" }
            )
        }

        val config = exam.toScoringConfig()
        val graded = ScoringEngine.grade(
            config = config,
            key = keyData,
            scanned = data.copy(warnings = warnings)
        )

        var overlayPath: String? = null
        val canonicalArgb = scanOutput.canonicalArgb
        if (canonicalArgb != null) {
            val overlayBmp = OmrEngine.renderAnnotatedOverlay(
                canonicalArgb = canonicalArgb,
                cw = scanOutput.canonicalWidth,
                ch = scanOutput.canonicalHeight,
                templateType = scanOutput.templateType,
                graded = graded,
                studentCode = data.studentCode,
                examCode = resolvedCode,
                config = config
            )
            overlayPath = saveOverlayBitmap(overlayBmp)
            overlayBmp.recycle()
        }

        val entity = ScanResultEntity(
            examId = exam.id,
            studentCode = data.studentCode,
            examCode = matchedKey?.examCode ?: data.examCode,
            totalScore = graded.totalScore,
            maxScore = graded.maxScore,
            p1Score = graded.p1Score,
            p2Score = graded.p2Score,
            p3Score = graded.p3Score,
            p1Correct = graded.p1Correct,
            p2ItemsCorrect = graded.p2ItemsCorrect,
            p3Correct = graded.p3Correct,
            p1AnsJson = JsonCodec.encodeStringList(data.p1),
            p2AnsJson = JsonCodec.encodeStringList(data.p2),
            p3AnsJson = JsonCodec.encodeStringList(data.p3),
            warningsJson = JsonCodec.encodeStringList(graded.warnings),
            overlayImagePath = overlayPath,
            scannedAt = System.currentTimeMillis()
        )
        val newId = dao.insertScan(entity)
        entity.copy(id = newId)
    }

    suspend fun updateScanManually(
        scan: ScanResultEntity,
        newStudentCode: String,
        newExamCode: String,
        newP1: List<String>,
        newP2: List<String>,
        newP3: List<String>,
        newNote: String
    ): ScanResultEntity {
        val exam = dao.getExamById(scan.examId) ?: return scan
        val matchedKey = dao.getKeyByCode(exam.id, newExamCode)
        val warnings = mutableListOf<String>()
        val keyData = if (matchedKey != null) {
            matchedKey.toAnswerKeyData()
        } else {
            warnings.add("Chưa có đáp án mã $newExamCode")
            ScoringEngine.AnswerKeyData(newExamCode, List(40) { "" }, List(32) { "" }, List(6) { "" })
        }
        val scanned = ScoringEngine.ScannedSheetData(
            studentCode = newStudentCode,
            examCode = newExamCode,
            p1 = List(40) { newP1.getOrElse(it) { "" } },
            p2 = List(32) { newP2.getOrElse(it) { "" } },
            p3 = List(6) { newP3.getOrElse(it) { "" } },
            warnings = warnings
        )
        val graded = ScoringEngine.grade(exam.toScoringConfig(), keyData, scanned)
        val updated = scan.copy(
            studentCode = newStudentCode,
            examCode = newExamCode,
            totalScore = graded.totalScore,
            maxScore = graded.maxScore,
            p1Score = graded.p1Score,
            p2Score = graded.p2Score,
            p3Score = graded.p3Score,
            p1Correct = graded.p1Correct,
            p2ItemsCorrect = graded.p2ItemsCorrect,
            p3Correct = graded.p3Correct,
            p1AnsJson = JsonCodec.encodeStringList(scanned.p1),
            p2AnsJson = JsonCodec.encodeStringList(scanned.p2),
            p3AnsJson = JsonCodec.encodeStringList(scanned.p3),
            warningsJson = JsonCodec.encodeStringList(graded.warnings),
            note = newNote
        )
        dao.updateScan(updated)
        return updated
    }

    suspend fun deleteScan(scan: ScanResultEntity) {
        deleteOverlayFile(scan.overlayImagePath)
        dao.deleteScan(scan)
    }

    suspend fun regradeExamScans(examId: Long) {
        val exam = dao.getExamById(examId) ?: return
        val keys = dao.getKeysForExam(examId).associateBy { it.examCode }
        val scans = dao.getScansForExam(examId)
        val config = exam.toScoringConfig()
        for (scan in scans) {
            val key = keys[scan.examCode]
            val warnings = mutableListOf<String>()
            val keyData = if (key != null) {
                key.toAnswerKeyData()
            } else {
                warnings.add("Chưa có đáp án mã ${scan.examCode}")
                ScoringEngine.AnswerKeyData(scan.examCode, List(40) { "" }, List(32) { "" }, List(6) { "" })
            }
            val graded = ScoringEngine.grade(config, keyData, scan.toScannedSheetData().copy(warnings = warnings))
            dao.updateScan(
                scan.copy(
                    totalScore = graded.totalScore,
                    maxScore = graded.maxScore,
                    p1Score = graded.p1Score,
                    p2Score = graded.p2Score,
                    p3Score = graded.p3Score,
                    p1Correct = graded.p1Correct,
                    p2ItemsCorrect = graded.p2ItemsCorrect,
                    p3Correct = graded.p3Correct,
                    warningsJson = JsonCodec.encodeStringList(graded.warnings)
                )
            )
        }
    }

    private suspend fun saveOverlayBitmap(bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        try {
            val dir = File(appContext.filesDir, "scans").apply { mkdirs() }
            val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun deleteOverlayFile(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Ignore cleanup failure
        }
    }
}
