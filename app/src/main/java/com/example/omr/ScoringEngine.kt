package com.example.omr

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Kotlin grading engine following the official Vietnam 2025 exam rubric:
 * - Phần I: 4-choice MCQ (default 0.25 đ/câu)
 * - Phần II: True/False 4-item groups (default progressive rubric: 1→0.1, 2→0.25, 3→0.5, 4→1.0)
 * - Phần III: Short numeric answer (default 0.5 đ/câu, supports ',' or '.' decimal and '-' sign)
 */
object ScoringEngine {

    data class ExamConfig(
        val p1Count: Int = 40,
        val p1Point: Double = 0.25,
        val p2Count: Int = 8,
        val p2MaxPoint: Double = 1.0,
        val p2Progressive: Boolean = true,
        val p3Count: Int = 6,
        val p3Point: Double = 0.5
    ) {
        fun maxPossibleScore(): Double {
            return round2(p1Count * p1Point + p2Count * p2MaxPoint + p3Count * p3Point)
        }
    }

    data class AnswerKeyData(
        val examCode: String,
        val p1: List<String>, // size 40, values "A"|"B"|"C"|"D"|""
        val p2: List<String>, // size 32 (8*4), values "Đ"|"S"|""
        val p3: List<String>  // size 6, e.g. "-1,5", "12", ""
    )

    data class ScannedSheetData(
        val studentCode: String,
        val examCode: String,
        val p1: List<String>, // size 40, values "A"|"B"|"C"|"D"|""|"?" (multi/ambiguous)
        val p2: List<String>, // size 32, values "Đ"|"S"|""|"?"
        val p3: List<String>, // size 6, e.g. "-0,5", "12", "?", ""
        val warnings: List<String> = emptyList()
    )

    enum class ItemStatus { CORRECT, WRONG, BLANK, MULTI, UNUSED }

    data class Part1Item(
        val number: Int,
        val studentAnswer: String,
        val correctAnswer: String,
        val status: ItemStatus,
        val points: Double
    )

    data class Part2SubItem(
        val label: String, // a, b, c, d
        val studentAnswer: String,
        val correctAnswer: String,
        val status: ItemStatus
    )

    data class Part2Group(
        val number: Int,
        val items: List<Part2SubItem>,
        val correctCount: Int,
        val points: Double,
        val maxPoints: Double
    )

    data class Part3Item(
        val number: Int,
        val studentAnswer: String,
        val correctAnswer: String,
        val status: ItemStatus,
        val points: Double
    )

    data class GradedResult(
        val totalScore: Double,
        val maxScore: Double,
        val p1Score: Double,
        val p2Score: Double,
        val p3Score: Double,
        val p1Correct: Int,
        val p2ItemsCorrect: Int,
        val p3Correct: Int,
        val p1Details: List<Part1Item>,
        val p2Details: List<Part2Group>,
        val p3Details: List<Part3Item>,
        val warnings: List<String>
    )

    fun grade(
        config: ExamConfig,
        key: AnswerKeyData,
        scanned: ScannedSheetData
    ): GradedResult {
        val warnings = scanned.warnings.toMutableList()

        // Part I
        var p1Correct = 0
        var p1Score = 0.0
        val p1Details = (0 until SheetTemplate.TOTAL_PART1).map { i ->
            val stu = scanned.p1.getOrElse(i) { "" }
            val ans = key.p1.getOrElse(i) { "" }
            if (i >= config.p1Count) {
                Part1Item(i + 1, stu, ans, ItemStatus.UNUSED, 0.0)
            } else {
                val status = when {
                    stu == "?" -> ItemStatus.MULTI
                    stu.isBlank() -> ItemStatus.BLANK
                    ans.isNotBlank() && stu.equals(ans, ignoreCase = true) -> ItemStatus.CORRECT
                    else -> ItemStatus.WRONG
                }
                val pts = if (status == ItemStatus.CORRECT) config.p1Point else 0.0
                if (status == ItemStatus.CORRECT) p1Correct++
                p1Score += pts
                Part1Item(i + 1, stu, ans, status, pts)
            }
        }

        // Part II
        var p2ItemsCorrect = 0
        var p2Score = 0.0
        val p2Details = (0 until SheetTemplate.TOTAL_PART2).map { q ->
            var groupCorrect = 0
            val subItems = (0 until 4).map { sub ->
                val idx = q * 4 + sub
                val stu = scanned.p2.getOrElse(idx) { "" }
                val ans = key.p2.getOrElse(idx) { "" }
                val label = SheetTemplate.PART2_SUB_LABELS[sub]
                if (q >= config.p2Count) {
                    Part2SubItem(label, stu, ans, ItemStatus.UNUSED)
                } else {
                    val status = when {
                        stu == "?" -> ItemStatus.MULTI
                        stu.isBlank() -> ItemStatus.BLANK
                        ans.isNotBlank() && normalizeTrueFalse(stu) == normalizeTrueFalse(ans) -> ItemStatus.CORRECT
                        else -> ItemStatus.WRONG
                    }
                    if (status == ItemStatus.CORRECT) {
                        groupCorrect++
                        p2ItemsCorrect++
                    }
                    Part2SubItem(label, stu, ans, status)
                }
            }
            val pts = if (q >= config.p2Count) {
                0.0
            } else if (config.p2Progressive) {
                progressivePart2Score(groupCorrect, config.p2MaxPoint)
            } else {
                (groupCorrect / 4.0) * config.p2MaxPoint
            }
            p2Score += pts
            Part2Group(
                number = q + 1,
                items = subItems,
                correctCount = groupCorrect,
                points = round2(pts),
                maxPoints = if (q < config.p2Count) config.p2MaxPoint else 0.0
            )
        }

        // Part III
        var p3Correct = 0
        var p3Score = 0.0
        val p3Details = (0 until SheetTemplate.TOTAL_PART3).map { i ->
            val stu = scanned.p3.getOrElse(i) { "" }
            val ans = key.p3.getOrElse(i) { "" }
            if (i >= config.p3Count) {
                Part3Item(i + 1, stu, ans, ItemStatus.UNUSED, 0.0)
            } else {
                val status = when {
                    stu == "?" || stu.contains("?") -> ItemStatus.MULTI
                    stu.isBlank() -> ItemStatus.BLANK
                    ans.isNotBlank() && shortAnswersMatch(stu, ans) -> ItemStatus.CORRECT
                    else -> ItemStatus.WRONG
                }
                val pts = if (status == ItemStatus.CORRECT) config.p3Point else 0.0
                if (status == ItemStatus.CORRECT) p3Correct++
                p3Score += pts
                Part3Item(i + 1, stu, ans, status, pts)
            }
        }

        if (scanned.studentCode.contains("?") || scanned.studentCode.length < SheetTemplate.SBD_LENGTH) {
            if (warnings.none { it.contains("SBD") }) {
                warnings.add("Số báo danh chưa rõ hoặc tô thiếu")
            }
        }
        val multiCount = p1Details.count { it.status == ItemStatus.MULTI } +
            p2Details.sumOf { g -> g.items.count { it.status == ItemStatus.MULTI } } +
            p3Details.count { it.status == ItemStatus.MULTI }
        if (multiCount > 0) {
            warnings.add("Phát hiện $multiCount ô tô đúp/mờ cần kiểm tra")
        }

        val total = round2(p1Score + p2Score + p3Score)
        return GradedResult(
            totalScore = total,
            maxScore = config.maxPossibleScore(),
            p1Score = round2(p1Score),
            p2Score = round2(p2Score),
            p3Score = round2(p3Score),
            p1Correct = p1Correct,
            p2ItemsCorrect = p2ItemsCorrect,
            p3Correct = p3Correct,
            p1Details = p1Details,
            p2Details = p2Details,
            p3Details = p3Details,
            warnings = warnings.distinct()
        )
    }

    fun progressivePart2Score(correctCount: Int, maxPoint: Double): Double {
        val ratio = when (correctCount) {
            1 -> 0.10
            2 -> 0.25
            3 -> 0.50
            4 -> 1.00
            else -> 0.0
        }
        return ratio * maxPoint
    }

    fun normalizeTrueFalse(value: String): String {
        return when (value.trim().uppercase()) {
            "Đ", "D", "T", "TRUE", "ĐÚNG", "DUNG" -> "Đ"
            "S", "F", "FALSE", "SAI" -> "S"
            else -> value.trim().uppercase()
        }
    }

    fun shortAnswersMatch(student: String, key: String): Boolean {
        val sClean = student.trim().replace(",", ".").replace(" ", "")
        val kClean = key.trim().replace(",", ".").replace(" ", "")
        if (sClean.isEmpty() || kClean.isEmpty()) return false
        if (sClean.equals(kClean, ignoreCase = true)) return true
        val sNum = sClean.toDoubleOrNull()
        val kNum = kClean.toDoubleOrNull()
        return if (sNum != null && kNum != null) {
            abs(sNum - kNum) < 1e-6
        } else {
            false
        }
    }

    fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    fun formatScoreVi(value: Double): String {
        val rounded = round2(value)
        return if (abs(rounded - rounded.roundToInt()) < 1e-9) {
            "${rounded.roundToInt()}"
        } else {
            val formatted = String.format(java.util.Locale.US, "%.2f", rounded)
                .trimEnd('0')
                .trimEnd('.')
            formatted.replace('.', ',')
        }
    }
}
