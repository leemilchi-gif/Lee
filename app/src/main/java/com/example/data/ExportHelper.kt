package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.omr.ScoringEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportHelper {

    suspend fun shareCsvResults(
        context: Context,
        exam: ExamEntity,
        scans: List<ScanResultEntity>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = exam.name
                .replace(Regex("[^a-zA-Z0-9\\p{L}\\s_-]"), "")
                .trim()
                .replace(Regex("\\s+"), "_")
                .ifEmpty { "ket_qua" }
            val file = File(dir, "LMCMarker_${safeName}.csv")
            val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

            val sb = StringBuilder()
            // UTF-8 BOM so Microsoft Excel displays Vietnamese diacritics properly
            sb.append('\uFEFF')
            sb.append("STT,Số báo danh,Mã đề,Điểm tổng,Thang điểm,Điểm Phần I,Đúng P.I,Điểm Phần II,Ý đúng P.II,Điểm Phần III,Đúng P.III,Thời gian chấm,Cảnh báo,Ghi chú\n")

            scans.sortedBy { it.studentCode }.forEachIndexed { idx, scan ->
                val warnings = JsonCodec.decodeStringList(scan.warningsJson).joinToString("; ")
                val cells = listOf(
                    (idx + 1).toString(),
                    "\t${scan.studentCode}", // keep leading zeros in Excel
                    "\t${scan.examCode}",
                    ScoringEngine.formatScoreVi(scan.totalScore),
                    ScoringEngine.formatScoreVi(scan.maxScore),
                    ScoringEngine.formatScoreVi(scan.p1Score),
                    scan.p1Correct.toString(),
                    ScoringEngine.formatScoreVi(scan.p2Score),
                    scan.p2ItemsCorrect.toString(),
                    ScoringEngine.formatScoreVi(scan.p3Score),
                    scan.p3Correct.toString(),
                    dateFmt.format(Date(scan.scannedAt)),
                    warnings,
                    scan.note
                )
                sb.append(cells.joinToString(",") { escapeCsv(it) })
                sb.append('\n')
            }

            FileOutputStream(file).use { out ->
                out.write(sb.toString().toByteArray(Charsets.UTF_8))
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            withContext(Dispatchers.Main) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Bảng điểm ${exam.name} - LMCMarker")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(shareIntent, "Xuất bảng điểm CSV")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun shareTemplateFile(
        context: Context,
        template: com.example.omr.SheetTemplateType
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, template.exportFileName)
            context.assets.open(template.assetFileName).use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            withContext(Dispatchers.Main) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = template.mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, template.displayName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(shareIntent, "Chia sẻ / In ${template.shortName}")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun escapeCsv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
