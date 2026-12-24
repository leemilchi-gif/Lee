package com.example

import com.example.omr.ScoringEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoringEngineTest {

    @Test
    fun gradesOfficial2025MathExamRubricCorrectly() {
        val config = ScoringEngine.ExamConfig(
            p1Count = 12,
            p1Point = 0.25,
            p2Count = 4,
            p2MaxPoint = 1.0,
            p2Progressive = true,
            p3Count = 6,
            p3Point = 0.5
        )
        assertEquals(10.0, config.maxPossibleScore(), 1e-6)

        val keyP1 = List(40) { if (it < 12) "A" else "" }
        val keyP2 = MutableList(32) { "" }.apply {
            // Q1: Đ, Đ, S, S (will get 4/4 -> 1.0)
            this[0] = "Đ"; this[1] = "Đ"; this[2] = "S"; this[3] = "S"
            // Q2: Đ, Đ, Đ, S (will get 3/4 -> 0.5)
            this[4] = "Đ"; this[5] = "Đ"; this[6] = "Đ"; this[7] = "S"
            // Q3: S, S, S, S (will get 2/4 -> 0.25)
            this[8] = "S"; this[9] = "S"; this[10] = "S"; this[11] = "S"
            // Q4: Đ, Đ, Đ, Đ (will get 1/4 -> 0.1)
            this[12] = "Đ"; this[13] = "Đ"; this[14] = "Đ"; this[15] = "Đ"
        }
        val keyP3 = listOf("-0,5", "12", "3,25", "100", "0", "7")

        val stuP1 = List(40) { if (it < 10) "A" else if (it == 10) "B" else "?" } // 10 right, 1 wrong, 1 multi
        val stuP2 = MutableList(32) { "" }.apply {
            this[0] = "Đ"; this[1] = "Đ"; this[2] = "S"; this[3] = "S" // 4/4 -> 1.0
            this[4] = "Đ"; this[5] = "Đ"; this[6] = "Đ"; this[7] = "Đ" // 3/4 -> 0.5
            this[8] = "S"; this[9] = "S"; this[10] = "Đ"; this[11] = "Đ" // 2/4 -> 0.25
            this[12] = "Đ"; this[13] = "S"; this[14] = "S"; this[15] = "S" // 1/4 -> 0.1
        }
        val stuP3 = listOf("-0.5", "12,0", "3,25", "", "0", "8") // 4 right, 1 blank, 1 wrong

        val result = ScoringEngine.grade(
            config = config,
            key = ScoringEngine.AnswerKeyData("0101", keyP1, keyP2, keyP3),
            scanned = ScoringEngine.ScannedSheetData("00123456", "0101", stuP1, stuP2, stuP3)
        )

        assertEquals(2.5, result.p1Score, 1e-6)
        assertEquals(10, result.p1Correct)
        assertEquals(1.85, result.p2Score, 1e-6)
        assertEquals(10, result.p2ItemsCorrect)
        assertEquals(2.0, result.p3Score, 1e-6)
        assertEquals(4, result.p3Correct)
        assertEquals(6.35, result.totalScore, 1e-6)
        assertTrue(result.warnings.any { it.contains("tô đúp") })
    }

    @Test
    fun shortAnswerNumericNormalizationWorks() {
        assertTrue(ScoringEngine.shortAnswersMatch("-0,5", "-0.50"))
        assertTrue(ScoringEngine.shortAnswersMatch("12", "12,0"))
        assertTrue(ScoringEngine.shortAnswersMatch("0", "0,0"))
        assertFalse(ScoringEngine.shortAnswersMatch("-1,5", "1,5"))
        assertEquals("8,25", ScoringEngine.formatScoreVi(8.25))
        assertEquals("10", ScoringEngine.formatScoreVi(10.0))
    }
}
