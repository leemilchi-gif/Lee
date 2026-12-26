package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.omr.ScoringEngine

@Entity(tableName = "exams")
data class ExamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val subject: String,
    val p1Count: Int = 12,
    val p1Point: Double = 0.25,
    val p2Count: Int = 4,
    val p2MaxPoint: Double = 1.0,
    val p2Progressive: Boolean = true,
    val p3Count: Int = 6,
    val p3Point: Double = 0.5,
    val templateId: String = com.example.omr.SheetTemplateType.BGD_COLOR.id,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun getTemplateType(): com.example.omr.SheetTemplateType =
        com.example.omr.SheetTemplateType.fromId(templateId)

    fun toScoringConfig(): ScoringEngine.ExamConfig = ScoringEngine.ExamConfig(
        p1Count = p1Count,
        p1Point = p1Point,
        p2Count = p2Count,
        p2MaxPoint = p2MaxPoint,
        p2Progressive = p2Progressive,
        p3Count = p3Count,
        p3Point = p3Point
    )
}

@Entity(
    tableName = "answer_keys",
    foreignKeys = [
        ForeignKey(
            entity = ExamEntity::class,
            parentColumns = ["id"],
            childColumns = ["examId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["examId", "examCode"], unique = true)]
)
data class AnswerKeyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val examId: Long,
    val examCode: String, // 4 digits e.g. "0101"
    val p1Json: String,   // JSON array of 40 items
    val p2Json: String,   // JSON array of 32 items (8*4)
    val p3Json: String,   // JSON array of 6 items
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toAnswerKeyData(): ScoringEngine.AnswerKeyData = ScoringEngine.AnswerKeyData(
        examCode = examCode,
        p1 = JsonCodec.decodeStringList(p1Json, 40),
        p2 = JsonCodec.decodeStringList(p2Json, 32),
        p3 = JsonCodec.decodeStringList(p3Json, 6)
    )
}

@Entity(
    tableName = "scan_results",
    foreignKeys = [
        ForeignKey(
            entity = ExamEntity::class,
            parentColumns = ["id"],
            childColumns = ["examId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["examId"])]
)
data class ScanResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val examId: Long,
    val studentCode: String, // 8-digit SBD
    val examCode: String,    // 4-digit Mã đề
    val totalScore: Double,
    val maxScore: Double,
    val p1Score: Double,
    val p2Score: Double,
    val p3Score: Double,
    val p1Correct: Int,
    val p2ItemsCorrect: Int,
    val p3Correct: Int,
    val p1AnsJson: String,
    val p2AnsJson: String,
    val p3AnsJson: String,
    val warningsJson: String,
    val overlayImagePath: String? = null,
    val scannedAt: Long = System.currentTimeMillis(),
    val note: String = ""
) {
    fun toScannedSheetData(): ScoringEngine.ScannedSheetData = ScoringEngine.ScannedSheetData(
        studentCode = studentCode,
        examCode = examCode,
        p1 = JsonCodec.decodeStringList(p1AnsJson, 40),
        p2 = JsonCodec.decodeStringList(p2AnsJson, 32),
        p3 = JsonCodec.decodeStringList(p3AnsJson, 6),
        warnings = JsonCodec.decodeStringList(warningsJson)
    )
}

data class ExamSummary(
    val exam: ExamEntity,
    val keyCount: Int,
    val scanCount: Int,
    val averageScore: Double?
)
