package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LmcMarkerApplication
import com.example.data.AnswerKeyEntity
import com.example.data.AppSettings
import com.example.data.ExamEntity
import com.example.data.ExamRepository
import com.example.data.ExamSummary
import com.example.data.ExportHelper
import com.example.data.ScanResultEntity
import com.example.data.SettingsStore
import com.example.omr.OmrEngine
import com.example.omr.SheetTemplateType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ScanEventState {
    data object Idle : ScanEventState
    data object Processing : ScanEventState
    data class Graded(val result: ScanResultEntity) : ScanEventState
    data class KeyScanned(val examId: Long, val data: com.example.omr.ScoringEngine.ScannedSheetData) : ScanEventState
    data class Error(val message: String) : ScanEventState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LmcMarkerApplication
    private val repository: ExamRepository = app.repository
    private val settingsStore: SettingsStore = app.settingsStore

    val examSummaries: StateFlow<List<ExamSummary>> = repository.examSummaries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _scanState = MutableStateFlow<ScanEventState>(ScanEventState.Idle)
    val scanState: StateFlow<ScanEventState> = _scanState.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    // Temporary handoff for a scanned answer key sheet -> Key Editor
    private val _pendingScannedKey = MutableStateFlow<com.example.omr.ScoringEngine.ScannedSheetData?>(null)
    val pendingScannedKey: StateFlow<com.example.omr.ScoringEngine.ScannedSheetData?> = _pendingScannedKey.asStateFlow()

    fun consumePendingScannedKey(): com.example.omr.ScoringEngine.ScannedSheetData? {
        val current = _pendingScannedKey.value
        _pendingScannedKey.value = null
        return current
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun resetScanState() {
        _scanState.value = ScanEventState.Idle
    }

    fun observeExam(examId: Long): Flow<ExamEntity?> = repository.observeExam(examId)
    fun observeKeys(examId: Long): Flow<List<AnswerKeyEntity>> = repository.observeKeys(examId)
    fun observeScans(examId: Long): Flow<List<ScanResultEntity>> = repository.observeScans(examId)
    fun observeScan(scanId: Long): Flow<ScanResultEntity?> = repository.observeScan(scanId)

    suspend fun getExam(examId: Long): ExamEntity? = repository.getExam(examId)
    suspend fun getKeyById(keyId: Long): AnswerKeyEntity? = repository.getKeyById(keyId)
    suspend fun getKeyByCode(examId: Long, code: String): AnswerKeyEntity? = repository.getKeyByCode(examId, code)

    // --- Settings ---
    fun setAutoCapture(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoCapture(enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setVibrationEnabled(enabled) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setSoundEnabled(enabled) }
    }

    fun setDefaultTemplate(template: SheetTemplateType) {
        viewModelScope.launch { settingsStore.setDefaultTemplateId(template.id) }
    }

    // --- Exam CRUD ---
    fun createExam(
        name: String,
        subject: String,
        p1Count: Int,
        p1Point: Double,
        p2Count: Int,
        p2MaxPoint: Double,
        p2Progressive: Boolean,
        p3Count: Int,
        p3Point: Double,
        templateType: SheetTemplateType = SheetTemplateType.BGD_COLOR,
        onCreated: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val id = repository.createExam(
                ExamEntity(
                    name = name.trim(),
                    subject = subject.trim().ifEmpty { "Trắc nghiệm" },
                    p1Count = p1Count.coerceIn(0, 40),
                    p1Point = p1Point.coerceAtLeast(0.0),
                    p2Count = p2Count.coerceIn(0, 8),
                    p2MaxPoint = p2MaxPoint.coerceAtLeast(0.0),
                    p2Progressive = p2Progressive,
                    p3Count = p3Count.coerceIn(0, 6),
                    p3Point = p3Point.coerceAtLeast(0.0),
                    templateId = templateType.id
                )
            )
            settingsStore.setActiveExamId(id)
            settingsStore.setDefaultTemplateId(templateType.id)
            _toastMessage.value = "Đã tạo bài thi \"$name\""
            onCreated(id)
        }
    }

    fun updateExam(exam: ExamEntity) {
        viewModelScope.launch {
            repository.updateExam(exam)
            _toastMessage.value = "Đã lưu cấu hình & chấm lại điểm"
        }
    }

    fun deleteExam(exam: ExamEntity, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteExam(exam)
            _toastMessage.value = "Đã xóa bài thi"
            onDeleted()
        }
    }

    // --- Answer Keys ---
    fun saveAnswerKey(
        examId: Long,
        examCode: String,
        p1: List<String>,
        p2: List<String>,
        p3: List<String>,
        existingId: Long = 0,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveAnswerKey(examId, examCode, p1, p2, p3, existingId)
            _toastMessage.value = "Đã lưu đáp án mã $examCode"
            onSaved()
        }
    }

    fun deleteAnswerKey(key: AnswerKeyEntity) {
        viewModelScope.launch {
            repository.deleteAnswerKey(key)
            _toastMessage.value = "Đã xóa mã đề ${key.examCode}"
        }
    }

    // --- Scanning & Grading ---
    fun processBitmapForScan(
        examId: Long,
        bitmap: Bitmap,
        isKeyMode: Boolean,
        templateType: SheetTemplateType
    ) {
        if (_scanState.value is ScanEventState.Processing) return
        _scanState.value = ScanEventState.Processing

        viewModelScope.launch {
            try {
                val exam = repository.getExam(examId)
                if (exam == null) {
                    _scanState.value = ScanEventState.Error("Không tìm thấy bài thi.")
                    return@launch
                }
                val output = withContext(Dispatchers.Default) {
                    OmrEngine.processSheet(bitmap, templateType)
                }
                if (!output.success || output.data == null) {
                    _scanState.value = ScanEventState.Error(
                        output.errorMessage ?: "Không nhận diện được phiếu. Vui lòng thử lại."
                    )
                    return@launch
                }
                if (isKeyMode) {
                    _pendingScannedKey.value = output.data
                    _scanState.value = ScanEventState.KeyScanned(examId, output.data)
                } else {
                    val saved = repository.gradeAndSaveScan(exam, output)
                    _scanState.value = ScanEventState.Graded(saved)
                }
            } catch (e: Exception) {
                _scanState.value = ScanEventState.Error("Lỗi xử lý ảnh: ${e.message ?: "không xác định"}")
            }
        }
    }

    fun processImageUri(
        examId: Long,
        uri: Uri,
        isKeyMode: Boolean,
        templateType: SheetTemplateType
    ) {
        _scanState.value = ScanEventState.Processing
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                        BitmapFactory.decodeStream(stream, null, options)
                    }
                } catch (_: Exception) {
                    null
                }
            }
            if (bitmap == null) {
                _scanState.value = ScanEventState.Error("Không thể mở ảnh đã chọn.")
                return@launch
            }
            _scanState.value = ScanEventState.Idle
            processBitmapForScan(examId, bitmap, isKeyMode, templateType)
        }
    }

    fun updateScanManually(
        scan: ScanResultEntity,
        newStudentCode: String,
        newExamCode: String,
        newP1: List<String>,
        newP2: List<String>,
        newP3: List<String>,
        newNote: String,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.updateScanManually(
                scan = scan,
                newStudentCode = newStudentCode,
                newExamCode = newExamCode,
                newP1 = newP1,
                newP2 = newP2,
                newP3 = newP3,
                newNote = newNote
            )
            _toastMessage.value = "Đã cập nhật bài làm & tính lại điểm"
            onSaved()
        }
    }

    fun deleteScan(scan: ScanResultEntity, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteScan(scan)
            _toastMessage.value = "Đã xóa kết quả quét"
            onDeleted()
        }
    }

    // --- Export & Template Sharing ---
    fun exportCsv(exam: ExamEntity, scans: List<ScanResultEntity>) {
        if (scans.isEmpty()) {
            _toastMessage.value = "Chưa có bài chấm nào để xuất CSV"
            return
        }
        viewModelScope.launch {
            val res = ExportHelper.shareCsvResults(app, exam, scans)
            if (res.isFailure) {
                _toastMessage.value = "Không thể xuất file CSV: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun shareTemplateFile(template: SheetTemplateType) {
        viewModelScope.launch {
            val res = ExportHelper.shareTemplateFile(app, template)
            if (res.isFailure) {
                _toastMessage.value = "Không thể mở file mẫu ${template.shortName}"
            }
        }
    }
}
