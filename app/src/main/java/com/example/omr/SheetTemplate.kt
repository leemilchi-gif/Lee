package com.example.omr

/**
 * Exact normalized coordinates (u, v) calibrated directly from the attached PDF:
 * "Phiếu trả lời trắc nghiệm 2025 - Mã đề 4 số đen trắng".
 *
 * Canonical coordinate frame spans the centers of the 4 outer black corner anchor squares:
 *   TL = (0.0, 0.0)   TR = (1.0, 0.0)
 *   BL = (0.0, 1.0)   BR = (1.0, 1.0)
 *
 * Physical frame ratio: H / W = 1602.0 / 1084.5 = 1.47718
 */
object SheetTemplate {

    const val CANONICAL_WIDTH = 1000
    const val CANONICAL_HEIGHT = 1477
    const val FRAME_ASPECT_RATIO = 1.47718f

    /** Normalized bubble radius relative to canonical width (measured d ≈ 20.8 / 1084.5). */
    const val BUBBLE_RADIUS_NORM = 0.0096f
    const val BUBBLE_RADIUS_PX = 9.6f

    /** Expected positions of the 4 inner/intermediate large anchor squares for verification. */
    val SECONDARY_ANCHORS: List<Pair<Float, Float>> = listOf(
        0.67635f to 0.0f,     // Top-Mid (above SBD/MaDe)
        0.0f to 0.29619f,     // Mid-Left (above Phan I)
        0.67174f to 0.29619f, // Mid-Center (below SBD)
        1.0f to 0.29619f      // Mid-Right (below MaDe)
    )

    // --- 7. SỐ BÁO DANH (8 columns x 10 rows: digits 0..9) ---
    val SBD_COLS: FloatArray = floatArrayOf(
        0.69986f, 0.72199f, 0.74412f, 0.76625f,
        0.78746f, 0.80913f, 0.83080f, 0.85247f
    )
    val HEADER_ROWS: FloatArray = floatArrayOf(
        0.07461f, 0.09582f, 0.11706f, 0.13826f, 0.15949f,
        0.18071f, 0.20194f, 0.22316f, 0.24438f, 0.26562f
    )

    // --- 8. MÃ ĐỀ THI (4 columns x 10 rows: digits 0..9) ---
    val EXAM_CODE_COLS: FloatArray = floatArrayOf(
        0.90687f, 0.92900f, 0.95067f, 0.97234f
    )

    // --- PHẦN I (40 multiple choice questions, 4 blocks x 10 rows x 4 options A..D) ---
    val PART1_BLOCKS_U: Array<FloatArray> = arrayOf(
        floatArrayOf(0.08852f, 0.13555f, 0.18257f, 0.22914f), // Q1..Q10
        floatArrayOf(0.32319f, 0.37068f, 0.41770f, 0.46427f), // Q11..Q20
        floatArrayOf(0.55832f, 0.60535f, 0.65237f, 0.69894f), // Q21..Q30
        floatArrayOf(0.79345f, 0.84048f, 0.88751f, 0.93361f)  // Q31..Q40
    )
    val PART1_ROWS_V: FloatArray = floatArrayOf(
        0.37079f, 0.38702f, 0.40333f, 0.41979f, 0.43614f,
        0.45318f, 0.46973f, 0.48572f, 0.50218f, 0.51873f
    )
    val PART1_LABELS = arrayOf("A", "B", "C", "D")

    // --- PHẦN II (8 True/False questions, 4 blocks x 2 questions x 4 items a..d x 2 bubbles Đ/S) ---
    val PART2_BLOCKS_U: Array<FloatArray> = arrayOf(
        floatArrayOf(0.08806f, 0.13532f, 0.18349f, 0.22914f), // Cau 1 (Đ,S), Cau 2 (Đ,S)
        floatArrayOf(0.32411f, 0.37114f, 0.41817f, 0.46519f), // Cau 3 (Đ,S), Cau 4 (Đ,S)
        floatArrayOf(0.55832f, 0.60535f, 0.65422f, 0.70113f), // Cau 5 (Đ,S), Cau 6 (Đ,S)
        floatArrayOf(0.79438f, 0.84140f, 0.88843f, 0.93545f)  // Cau 7 (Đ,S), Cau 8 (Đ,S)
    )
    val PART2_ROWS_V: FloatArray = floatArrayOf(
        0.60861f, 0.62484f, 0.64107f, 0.65762f
    )
    val PART2_SUB_LABELS = arrayOf("a", "b", "c", "d")

    // --- PHẦN III (6 short numeric questions, 6 blocks x 4 cols) ---
    // Row 0: '-' only in col 0
    // Row 1: ',' only in col 1 and col 2
    // Rows 2..11: digits '0'..'9' in all 4 cols
    val PART3_BLOCKS_U: Array<FloatArray> = arrayOf(
        floatArrayOf(0.08068f, 0.11296f, 0.14565f, 0.17842f), // Cau 1
        floatArrayOf(0.23098f, 0.26325f, 0.29553f, 0.32826f), // Cau 2
        floatArrayOf(0.38128f, 0.41355f, 0.44579f, 0.47810f), // Cau 3
        floatArrayOf(0.53112f, 0.56478f, 0.59705f, 0.62978f), // Cau 4
        floatArrayOf(0.68280f, 0.71508f, 0.74731f, 0.77962f), // Cau 5
        floatArrayOf(0.83264f, 0.86491f, 0.89756f, 0.92992f)  // Cau 6
    )
    val PART3_ROWS_V: FloatArray = floatArrayOf(
        0.75468f, // '-'
        0.77122f, // ','
        0.78933f, // '0'
        0.80587f, // '1'
        0.82272f, // '2'
        0.84020f, // '3'
        0.85643f, // '4'
        0.87266f, // '5'
        0.89014f, // '6'
        0.90637f, // '7'
        0.92385f, // '8'
        0.94070f  // '9'
    )

    data class BubblePoint(val u: Float, val v: Float, val value: String)

    fun part1Bubble(questionIndex: Int, optionIndex: Int): BubblePoint {
        val block = questionIndex / 10
        val row = questionIndex % 10
        return BubblePoint(
            u = PART1_BLOCKS_U[block][optionIndex],
            v = PART1_ROWS_V[row],
            value = PART1_LABELS[optionIndex]
        )
    }

    /**
     * @param questionIndex 0..7 (Câu 1..8)
     * @param subIndex 0..3 (a..d)
     * @param isTrue true = Đúng (Đ), false = Sai (S)
     */
    fun part2Bubble(questionIndex: Int, subIndex: Int, isTrue: Boolean): BubblePoint {
        val block = questionIndex / 2
        val pairPos = questionIndex % 2
        val col = pairPos * 2 + if (isTrue) 0 else 1
        return BubblePoint(
            u = PART2_BLOCKS_U[block][col],
            v = PART2_ROWS_V[subIndex],
            value = if (isTrue) "Đ" else "S"
        )
    }

    /** Returns valid row indices & symbol for a given column (0..3) in Phần III. */
    fun part3ColumnOptions(col: Int): List<Pair<Int, String>> {
        val list = mutableListOf<Pair<Int, String>>()
        if (col == 0) list.add(0 to "-")
        if (col == 1 || col == 2) list.add(1 to ",")
        for (d in 0..9) {
            list.add((d + 2) to d.toString())
        }
        return list
    }

    fun part3Bubble(questionIndex: Int, col: Int, row: Int, label: String): BubblePoint {
        return BubblePoint(
            u = PART3_BLOCKS_U[questionIndex][col],
            v = PART3_ROWS_V[row],
            value = label
        )
    }

    const val TOTAL_PART1 = 40
    const val TOTAL_PART2 = 8
    const val TOTAL_PART3 = 6
    const val SBD_LENGTH = 8
    const val EXAM_CODE_LENGTH = 4
}
