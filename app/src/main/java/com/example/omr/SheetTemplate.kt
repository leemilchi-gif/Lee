package com.example.omr

import androidx.annotation.DrawableRes
import com.example.R

/**
 * Supported exam answer sheet templates (all 4-digit Mã đề, 2025 structure:
 * SBD 8 digits, Mã đề 4 digits, Phần I 40 MCQ, Phần II 8x4 Đ/S, Phần III 6 short numeric).
 */
enum class SheetTemplateType(
    val id: String,
    val displayName: String,
    val shortName: String,
    val description: String,
    val assetFileName: String,
    val mimeType: String,
    val exportFileName: String,
    val useRedChannelForBubbles: Boolean,
    @DrawableRes val previewDrawableRes: Int
) {
    BGD_COLOR(
        id = "BGD_COLOR",
        displayName = "BGD Mẫu màu (4 số)",
        shortName = "BGD Màu",
        description = "Phiếu trả lời trắc nghiệm Bộ GD&ĐT in màu hồng/đỏ, mốc định vị đen, mã đề 4 số.",
        assetFileName = "template_bgd_color.pdf",
        mimeType = "application/pdf",
        exportFileName = "Phieu_TLTN_BGD_mau_4so.pdf",
        useRedChannelForBubbles = true,
        previewDrawableRes = R.drawable.preview_bgd_color
    ),
    BGD_BW(
        id = "BGD_BW",
        displayName = "BGD Đen trắng (4 số)",
        shortName = "BGD Đen trắng",
        description = "Phiếu trả lời trắc nghiệm 2025 in đen trắng tiết kiệm mực, mã đề 4 số.",
        assetFileName = "template_bgd_bw.pdf",
        mimeType = "application/pdf",
        exportFileName = "Phieu_TLTN_2025_dentrang_4so.pdf",
        useRedChannelForBubbles = false,
        previewDrawableRes = R.drawable.preview_bgd_bw
    ),
    QM2025_COLOR(
        id = "QM2025_COLOR",
        displayName = "QM 2025 - CV 1239",
        shortName = "QM 2025",
        description = "Mẫu phiếu chuẩn QM 2025 (CV 1239), mã đề 4 số, có khung lưới SBD/Mã đề và ô ghi số Phần III.",
        assetFileName = "template_qm2025.jpg",
        mimeType = "image/jpeg",
        exportFileName = "QM2025_CV1239_4so.jpg",
        useRedChannelForBubbles = true,
        previewDrawableRes = R.drawable.preview_qm2025
    );

    companion object {
        fun fromId(id: String?): SheetTemplateType =
            entries.firstOrNull { it.id == id } ?: BGD_COLOR
    }
}

/**
 * Exact normalized geometry (u, v) in the canonical 4-corner frame:
 *   TL = (0, 0), TR = (1, 0), BL = (0, 1), BR = (1, 1)
 */
class SheetSpec(
    val type: SheetTemplateType,
    val canonicalWidth: Int,
    val canonicalHeight: Int,
    val frameAspectRatio: Float,
    val bubbleRadiusPx: Float,
    val secondaryAnchors: List<Pair<Float, Float>>,
    val sbdCols: FloatArray,
    val headerRows: FloatArray,
    val examCodeCols: FloatArray,
    val part1BlocksU: Array<FloatArray>,
    val part1RowsV: FloatArray,
    val part2BlocksU: Array<FloatArray>,
    val part2RowsV: FloatArray,
    val part3BlocksU: Array<FloatArray>,
    val part3RowsV: FloatArray,
    /** Marker row used to verify right-side-up orientation vs 180-degree flip. */
    val topOrientationMarker: Pair<Float, Float>,
    val minMarkThreshold: Float,
    val hasInnerGridLines: Boolean = false
) {
    data class BubblePoint(val u: Float, val v: Float, val value: String)

    fun part1Bubble(questionIndex: Int, optionIndex: Int): BubblePoint {
        val block = questionIndex / 10
        val row = questionIndex % 10
        return BubblePoint(
            u = part1BlocksU[block][optionIndex],
            v = part1RowsV[row],
            value = SheetTemplate.PART1_LABELS[optionIndex]
        )
    }

    fun part2Bubble(questionIndex: Int, subIndex: Int, isTrue: Boolean): BubblePoint {
        val block = questionIndex / 2
        val pairPos = questionIndex % 2
        val col = pairPos * 2 + if (isTrue) 0 else 1
        return BubblePoint(
            u = part2BlocksU[block][col],
            v = part2RowsV[subIndex],
            value = if (isTrue) "Đ" else "S"
        )
    }

    fun part3Bubble(questionIndex: Int, col: Int, row: Int, label: String): BubblePoint {
        return BubblePoint(
            u = part3BlocksU[questionIndex][col],
            v = part3RowsV[row],
            value = label
        )
    }
}

object SheetTemplate {

    const val TOTAL_PART1 = 40
    const val TOTAL_PART2 = 8
    const val TOTAL_PART3 = 6
    const val SBD_LENGTH = 8
    const val EXAM_CODE_LENGTH = 4
    val PART1_LABELS = arrayOf("A", "B", "C", "D")
    val PART2_SUB_LABELS = arrayOf("a", "b", "c", "d")

    fun part3ColumnOptions(col: Int): List<Pair<Int, String>> {
        val list = mutableListOf<Pair<Int, String>>()
        if (col == 0) list.add(0 to "-")
        if (col == 1 || col == 2) list.add(1 to ",")
        for (d in 0..9) {
            list.add((d + 2) to d.toString())
        }
        return list
    }

    val BGD_COLOR_SPEC = SheetSpec(
        type = SheetTemplateType.BGD_COLOR,
        canonicalWidth = 1000,
        canonicalHeight = 1477,
        frameAspectRatio = 1.47718f,
        bubbleRadiusPx = 9.87f,
        secondaryAnchors = listOf(
            0.67681f to 0.0f,     // Top-Mid
            0.0f to 0.29650f,     // Mid-Left
            0.67220f to 0.29650f, // Mid-Center
            1.0f to 0.29650f      // Mid-Right
        ),
        sbdCols = floatArrayOf(
            0.69986f, 0.72199f, 0.74412f, 0.76625f,
            0.78746f, 0.80959f, 0.83080f, 0.85293f
        ),
        headerRows = floatArrayOf(
            0.07491f, 0.09613f, 0.11735f, 0.13858f, 0.15980f,
            0.18102f, 0.20225f, 0.22347f, 0.24469f, 0.26592f
        ),
        examCodeCols = floatArrayOf(
            0.90733f, 0.92946f, 0.95067f, 0.97280f
        ),
        part1BlocksU = arrayOf(
            floatArrayOf(0.08852f, 0.13601f, 0.18303f, 0.22914f),
            floatArrayOf(0.32365f, 0.37114f, 0.41817f, 0.46427f),
            floatArrayOf(0.55832f, 0.60535f, 0.65237f, 0.69940f),
            floatArrayOf(0.79345f, 0.84094f, 0.88797f, 0.93361f)
        ),
        part1RowsV = floatArrayOf(
            0.37079f, 0.38733f, 0.40356f, 0.41979f, 0.43602f,
            0.45350f, 0.46973f, 0.48572f, 0.50203f, 0.51873f
        ),
        part2BlocksU = arrayOf(
            floatArrayOf(0.08806f, 0.13555f, 0.18396f, 0.22960f),
            floatArrayOf(0.32457f, 0.37114f, 0.41817f, 0.46519f),
            floatArrayOf(0.55878f, 0.60581f, 0.65422f, 0.70124f),
            floatArrayOf(0.79484f, 0.84186f, 0.88889f, 0.93592f)
        ),
        part2RowsV = floatArrayOf(
            0.60861f, 0.62516f, 0.64139f, 0.65762f
        ),
        part3BlocksU = arrayOf(
            floatArrayOf(0.08114f, 0.11342f, 0.14607f, 0.17842f),
            floatArrayOf(0.23098f, 0.26325f, 0.29595f, 0.32872f),
            floatArrayOf(0.38128f, 0.41355f, 0.44583f, 0.47856f),
            floatArrayOf(0.53158f, 0.56478f, 0.59747f, 0.63024f),
            floatArrayOf(0.68280f, 0.71508f, 0.74735f, 0.78008f),
            floatArrayOf(0.83310f, 0.86538f, 0.89761f, 0.92992f)
        ),
        part3RowsV = floatArrayOf(
            0.75499f, 0.77122f, 0.78933f, 0.80556f, 0.82303f, 0.84020f,
            0.85643f, 0.87297f, 0.89014f, 0.90637f, 0.92353f, 0.94101f
        ),
        topOrientationMarker = 0.67681f to 0.0f,
        minMarkThreshold = 0.20f,
        hasInnerGridLines = false
    )

    val BGD_BW_SPEC = SheetSpec(
        type = SheetTemplateType.BGD_BW,
        canonicalWidth = 1000,
        canonicalHeight = 1477,
        frameAspectRatio = 1.47718f,
        bubbleRadiusPx = 9.60f,
        secondaryAnchors = listOf(
            0.67635f to 0.0f,     // Top-Mid
            0.0f to 0.29619f,     // Mid-Left
            0.67174f to 0.29619f, // Mid-Center
            1.0f to 0.29619f      // Mid-Right
        ),
        sbdCols = floatArrayOf(
            0.69986f, 0.72199f, 0.74412f, 0.76625f,
            0.78746f, 0.80913f, 0.83080f, 0.85247f
        ),
        headerRows = floatArrayOf(
            0.07461f, 0.09582f, 0.11706f, 0.13826f, 0.15949f,
            0.18071f, 0.20194f, 0.22316f, 0.24438f, 0.26562f
        ),
        examCodeCols = floatArrayOf(
            0.90687f, 0.92900f, 0.95067f, 0.97234f
        ),
        part1BlocksU = arrayOf(
            floatArrayOf(0.08852f, 0.13555f, 0.18257f, 0.22914f),
            floatArrayOf(0.32319f, 0.37068f, 0.41770f, 0.46427f),
            floatArrayOf(0.55832f, 0.60535f, 0.65237f, 0.69894f),
            floatArrayOf(0.79345f, 0.84048f, 0.88751f, 0.93361f)
        ),
        part1RowsV = floatArrayOf(
            0.37079f, 0.38702f, 0.40333f, 0.41979f, 0.43614f,
            0.45318f, 0.46973f, 0.48572f, 0.50218f, 0.51873f
        ),
        part2BlocksU = arrayOf(
            floatArrayOf(0.08806f, 0.13532f, 0.18349f, 0.22914f),
            floatArrayOf(0.32411f, 0.37114f, 0.41817f, 0.46519f),
            floatArrayOf(0.55832f, 0.60535f, 0.65422f, 0.70113f),
            floatArrayOf(0.79438f, 0.84140f, 0.88843f, 0.93545f)
        ),
        part2RowsV = floatArrayOf(
            0.60861f, 0.62484f, 0.64107f, 0.65762f
        ),
        part3BlocksU = arrayOf(
            floatArrayOf(0.08068f, 0.11296f, 0.14565f, 0.17842f),
            floatArrayOf(0.23098f, 0.26325f, 0.29553f, 0.32826f),
            floatArrayOf(0.38128f, 0.41355f, 0.44579f, 0.47810f),
            floatArrayOf(0.53112f, 0.56478f, 0.59705f, 0.62978f),
            floatArrayOf(0.68280f, 0.71508f, 0.74731f, 0.77962f),
            floatArrayOf(0.83264f, 0.86491f, 0.89756f, 0.92992f)
        ),
        part3RowsV = floatArrayOf(
            0.75468f, 0.77122f, 0.78933f, 0.80587f, 0.82272f, 0.84020f,
            0.85643f, 0.87266f, 0.89014f, 0.90637f, 0.92385f, 0.94070f
        ),
        topOrientationMarker = 0.67635f to 0.0f,
        minMarkThreshold = 0.22f,
        hasInnerGridLines = false
    )

    val QM2025_COLOR_SPEC = SheetSpec(
        type = SheetTemplateType.QM2025_COLOR,
        canonicalWidth = 1000,
        canonicalHeight = 1410,
        frameAspectRatio = 1.40957f,
        bubbleRadiusPx = 9.56f,
        secondaryAnchors = listOf(
            0.68610f to 0.06432f, // Above SBD
            0.89522f to 0.06432f, // Above Mã đề
            0.0f to 0.31254f,     // Above Phần I Left
            1.0f to 0.31254f,     // Above Phần I Right
            0.0f to 0.54913f,     // Below Phần I Left
            0.50023f to 0.54913f, // Below Phần I Center
            1.0f to 0.54913f,     // Below Phần I Right
            0.33349f to 1.0f,     // Bottom row marker
            0.66651f to 1.0f      // Bottom row marker
        ),
        sbdCols = floatArrayOf(
            0.71572f, 0.73576f, 0.75581f, 0.77585f,
            0.79590f, 0.81595f, 0.83576f, 0.85558f
        ),
        headerRows = floatArrayOf(
            0.08888f, 0.10892f, 0.12896f, 0.14900f, 0.16904f,
            0.18908f, 0.20911f, 0.22915f, 0.24919f, 0.26939f
        ),
        examCodeCols = floatArrayOf(
            0.92346f, 0.94351f, 0.96355f, 0.98360f
        ),
        part1BlocksU = arrayOf(
            floatArrayOf(0.05923f, 0.11134f, 0.16342f, 0.21595f),
            floatArrayOf(0.30897f, 0.36096f, 0.41367f, 0.46556f),
            floatArrayOf(0.55932f, 0.61107f, 0.66342f, 0.71531f),
            floatArrayOf(0.80911f, 0.86105f, 0.91298f, 0.96538f)
        ),
        part1RowsV = floatArrayOf(
            0.36102f, 0.37847f, 0.39550f, 0.41273f, 0.43019f,
            0.44732f, 0.46447f, 0.48190f, 0.49935f, 0.51671f
        ),
        part2BlocksU = arrayOf(
            floatArrayOf(0.05923f, 0.11116f, 0.16321f, 0.21595f),
            floatArrayOf(0.30888f, 0.36093f, 0.41367f, 0.46560f),
            floatArrayOf(0.55934f, 0.61105f, 0.66333f, 0.71526f),
            floatArrayOf(0.80911f, 0.86105f, 0.91310f, 0.96538f)
        ),
        part2RowsV = floatArrayOf(
            0.61894f, 0.63639f, 0.65385f, 0.67130f
        ),
        part3BlocksU = arrayOf(
            floatArrayOf(0.05927f, 0.08383f, 0.10752f, 0.13212f),
            floatArrayOf(0.22597f, 0.24974f, 0.27426f, 0.29886f),
            floatArrayOf(0.39263f, 0.41665f, 0.44100f, 0.46560f),
            floatArrayOf(0.55937f, 0.58314f, 0.60774f, 0.63235f),
            floatArrayOf(0.72528f, 0.74989f, 0.77449f, 0.79818f),
            floatArrayOf(0.89203f, 0.91663f, 0.94123f, 0.96497f)
        ),
        part3RowsV = floatArrayOf(
            0.77602f, 0.79315f, 0.81028f, 0.82773f, 0.84510f, 0.86199f,
            0.87944f, 0.89690f, 0.91435f, 0.93116f, 0.94861f, 0.96606f
        ),
        topOrientationMarker = 0.68610f to 0.06432f,
        minMarkThreshold = 0.20f,
        hasInnerGridLines = true
    )

    fun specFor(type: SheetTemplateType): SheetSpec = when (type) {
        SheetTemplateType.BGD_COLOR -> BGD_COLOR_SPEC
        SheetTemplateType.BGD_BW -> BGD_BW_SPEC
        SheetTemplateType.QM2025_COLOR -> QM2025_COLOR_SPEC
    }
}
