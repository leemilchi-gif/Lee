package com.example.omr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Upgraded robust on-device OMR engine supporting all 3 calibrated 4-digit templates:
 *   1. BGD_COLOR     — Phiếu TLTN BGD mẫu màu (hồng/đỏ)
 *   2. BGD_BW        — Phiếu TLTN 2025 đen trắng
 *   3. QM2025_COLOR  — QM 2025 - CV 1239
 *
 * Key recognition improvements:
 * - Large-window integral-image adaptive thresholding (window radius >= 0.08 * minDim)
 *   so solid black corner squares NEVER hollow out in the middle!
 * - Multi-threshold fallback pass (adaptive -> global Otsu) handles both harsh shadows
 *   AND washed-out/overexposed photocopies.
 * - Template-verified quadrilateral scoring: tests candidate 4-corner quads against the
 *   selected template's expected secondary anchor markers inside a tolerant search radius
 *   (±18 px), so stray dark edges, desks, pens, or shaded bubbles never fool corner lock!
 * - Automatic 180-degree flip detection & recovery if teacher scans a sheet upside-down.
 * - Red-channel optical dropout for color pink/mauve templates (BGD_COLOR & QM2025_COLOR).
 */
object OmrEngine {

    data class DetectedCorners(
        val topLeft: PointF,
        val topRight: PointF,
        val bottomLeft: PointF,
        val bottomRight: PointF,
        val confidence: Float
    )

    data class ScanOutput(
        val success: Boolean,
        val errorMessage: String? = null,
        val corners: DetectedCorners? = null,
        val data: ScoringEngine.ScannedSheetData? = null,
        val canonicalArgb: IntArray? = null,
        val canonicalWidth: Int = 1000,
        val canonicalHeight: Int = 1477,
        val templateType: SheetTemplateType = SheetTemplateType.BGD_COLOR
    )

    private data class CandidateMarker(
        val cx: Float,
        val cy: Float,
        val bw: Int,
        val bh: Int,
        val area: Int,
        val fillRatio: Float,
        val darkMean: Float
    )

    /**
     * Quick corner detection for real-time camera viewfinder guide overlay.
     */
    fun detectCornersFast(
        bitmap: Bitmap,
        templateType: SheetTemplateType = SheetTemplateType.BGD_COLOR
    ): DetectedCorners? {
        val spec = SheetTemplate.specFor(templateType)
        val targetMax = 520
        val scale = targetMax.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1)
        val sw = (bitmap.width * scale).roundToInt().coerceAtLeast(80)
        val sh = (bitmap.height * scale).roundToInt().coerceAtLeast(80)
        val scaled = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val gray = toGrayscale(scaled)
        if (scaled !== bitmap) scaled.recycle()

        val found = findBestSheetQuad(gray, sw, sh, spec) ?: return null
        val inv = 1f / scale
        return DetectedCorners(
            topLeft = PointF(found.topLeft.x * inv / bitmap.width, found.topLeft.y * inv / bitmap.height),
            topRight = PointF(found.topRight.x * inv / bitmap.width, found.topRight.y * inv / bitmap.height),
            bottomLeft = PointF(found.bottomLeft.x * inv / bitmap.width, found.bottomLeft.y * inv / bitmap.height),
            bottomRight = PointF(found.bottomRight.x * inv / bitmap.width, found.bottomRight.y * inv / bitmap.height),
            confidence = found.confidence
        )
    }

    /**
     * Full-resolution OMR recognition and bubble decoding pipeline.
     */
    fun processSheet(
        sourceBitmap: Bitmap,
        templateType: SheetTemplateType = SheetTemplateType.BGD_COLOR
    ): ScanOutput {
        val spec = SheetTemplate.specFor(templateType)

        // Resize very high-res photos to keep processing fast (< 400ms) and OOM-safe
        val maxDim = 1800
        val workBitmap = if (max(sourceBitmap.width, sourceBitmap.height) > maxDim) {
            val ratio = maxDim.toFloat() / max(sourceBitmap.width, sourceBitmap.height)
            Bitmap.createScaledBitmap(
                sourceBitmap,
                (sourceBitmap.width * ratio).roundToInt(),
                (sourceBitmap.height * ratio).roundToInt(),
                true
            )
        } else {
            sourceBitmap
        }

        val w = workBitmap.width
        val h = workBitmap.height
        val fullPixels = IntArray(w * h)
        workBitmap.getPixels(fullPixels, 0, w, 0, 0, w, h)
        val fullGray = pixelsToGrayscale(fullPixels)

        val detMax = 800
        val detScale = detMax.toFloat() / max(w, h).coerceAtLeast(1)
        val dw = (w * detScale).roundToInt().coerceAtLeast(100)
        val dh = (h * detScale).roundToInt().coerceAtLeast(100)
        val detGray = downsampleGray(fullGray, w, h, dw, dh)

        val detCorners = findBestSheetQuad(detGray, dw, dh, spec)
            ?: return ScanOutput(
                success = false,
                errorMessage = "Chưa tìm thấy đủ 4 ô vuông đen ở 4 góc mẫu ${templateType.shortName}. Hãy giữ đủ 4 góc phiếu trong khung hình và tránh chói sáng.",
                templateType = templateType
            )

        val inv = 1f / detScale
        var tl = refineMarkerCenter(fullGray, w, h, detCorners.topLeft.x * inv, detCorners.topLeft.y * inv)
        var tr = refineMarkerCenter(fullGray, w, h, detCorners.topRight.x * inv, detCorners.topRight.y * inv)
        var bl = refineMarkerCenter(fullGray, w, h, detCorners.bottomLeft.x * inv, detCorners.bottomLeft.y * inv)
        var br = refineMarkerCenter(fullGray, w, h, detCorners.bottomRight.x * inv, detCorners.bottomRight.y * inv)

        val topW = hypot(tr.x - tl.x, tr.y - tl.y)
        val botW = hypot(br.x - bl.x, br.y - bl.y)
        val leftH = hypot(bl.x - tl.x, bl.y - tl.y)
        val rightH = hypot(br.x - tr.x, br.y - tr.y)
        if (min(topW, botW) < w * 0.22f || min(leftH, rightH) < h * 0.22f) {
            return ScanOutput(
                success = false,
                errorMessage = "Phiếu quá nhỏ hoặc bị cắt góc. Hãy đưa camera lại gần hơn.",
                templateType = templateType
            )
        }

        val cw = spec.canonicalWidth
        val ch = spec.canonicalHeight

        var homography = computeHomography(
            src = arrayOf(
                0.0 to 0.0,
                (cw - 1).toDouble() to 0.0,
                0.0 to (ch - 1).toDouble(),
                (cw - 1).toDouble() to (ch - 1).toDouble()
            ),
            dst = arrayOf(
                tl.x.toDouble() to tl.y.toDouble(),
                tr.x.toDouble() to tr.y.toDouble(),
                bl.x.toDouble() to bl.y.toDouble(),
                br.x.toDouble() to br.y.toDouble()
            )
        ) ?: return ScanOutput(
            success = false,
            errorMessage = "Góc chụp bị méo quá mức. Vui lòng giữ điện thoại song song với mặt phiếu.",
            templateType = templateType
        )

        var canonicalArgb = warpArgb(fullPixels, w, h, cw, ch, homography)
        var canonicalGray = pixelsToGrayscale(canonicalArgb)

        // Check orientation: if sheet appears upside-down (180° rotated), flip corners automatically!
        val uprightScore = scoreCanonicalAnchors(canonicalGray, cw, ch, spec)
        val flippedGrayCheck = flipGray180(canonicalGray, cw, ch)
        val flippedScore = scoreCanonicalAnchors(flippedGrayCheck, cw, ch, spec)
        if (flippedScore > uprightScore + 1) {
            val oldTl = tl; val oldTr = tr
            tl = br; tr = bl; bl = oldTr; br = oldTl
            homography = computeHomography(
                src = arrayOf(
                    0.0 to 0.0,
                    (cw - 1).toDouble() to 0.0,
                    0.0 to (ch - 1).toDouble(),
                    (cw - 1).toDouble() to (ch - 1).toDouble()
                ),
                dst = arrayOf(
                    tl.x.toDouble() to tl.y.toDouble(),
                    tr.x.toDouble() to tr.y.toDouble(),
                    bl.x.toDouble() to bl.y.toDouble(),
                    br.x.toDouble() to br.y.toDouble()
                )
            ) ?: homography
            canonicalArgb = warpArgb(fullPixels, w, h, cw, ch, homography)
            canonicalGray = pixelsToGrayscale(canonicalArgb)
        }

        val anchorHits = scoreCanonicalAnchors(canonicalGray, cw, ch, spec)
        val totalAnchors = spec.secondaryAnchors.size
        val warnings = mutableListOf<String>()

        if (anchorHits == 0 && totalAnchors >= 3) {
            return ScanOutput(
                success = false,
                errorMessage = "Không khớp mốc định vị của mẫu ${templateType.shortName}. Hãy kiểm tra lại xem đã chọn đúng mẫu giấy chưa.",
                templateType = templateType
            )
        } else if (anchorHits < max(2, totalAnchors / 2)) {
            warnings.add("Một số mốc định vị bị mờ, nên kiểm tra lại kết quả")
        }

        // Choose optimal color channel: RED channel erases pink/red printed ink on color sheets!
        val bubbleChannel = if (templateType.useRedChannelForBubbles) {
            pixelsToRedChannel(canonicalArgb)
        } else {
            canonicalGray
        }

        val decoded = decodeCanonicalSheet(bubbleChannel, cw, ch, spec, warnings)

        if (workBitmap !== sourceBitmap) workBitmap.recycle()

        return ScanOutput(
            success = true,
            corners = DetectedCorners(
                topLeft = PointF(tl.x / w, tl.y / h),
                topRight = PointF(tr.x / w, tr.y / h),
                bottomLeft = PointF(bl.x / w, bl.y / h),
                bottomRight = PointF(br.x / w, br.y / h),
                confidence = ((anchorHits + 1f) / (totalAnchors + 1f)).coerceIn(0.55f, 1f)
            ),
            data = decoded,
            canonicalArgb = canonicalArgb,
            canonicalWidth = cw,
            canonicalHeight = ch,
            templateType = templateType
        )
    }

    /**
     * Generates a crisp full-color annotated JPEG-ready Bitmap showing the straightened
     * sheet overlaid with color-coded grading marks for teacher verification.
     */
    fun renderAnnotatedOverlay(
        canonicalArgb: IntArray,
        cw: Int,
        ch: Int,
        templateType: SheetTemplateType,
        graded: ScoringEngine.GradedResult,
        studentCode: String,
        examCode: String,
        config: ScoringEngine.ExamConfig
    ): Bitmap {
        val spec = SheetTemplate.specFor(templateType)
        val bmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        bmp.setPixels(canonicalArgb, 0, cw, 0, 0, cw, ch)
        val canvas = Canvas(bmp)

        val correctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 22, 163, 74)
            style = Paint.Style.FILL
        }
        val correctStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(21, 128, 61)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val wrongPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 220, 38, 38)
            style = Paint.Style.FILL
        }
        val wrongStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(185, 28, 28)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val keyHintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(21, 128, 61)
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        val warnStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(217, 119, 6)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(115, 15, 118, 110)
            style = Paint.Style.FILL
        }
        val r = spec.bubbleRadiusPx * 1.15f

        studentCode.forEachIndexed { col, chDigit ->
            val d = chDigit.digitToIntOrNull()
            if (col < spec.sbdCols.size && d != null) {
                canvas.drawCircle(
                    spec.sbdCols[col] * (cw - 1),
                    spec.headerRows[d] * (ch - 1),
                    r,
                    headerPaint
                )
            }
        }
        examCode.forEachIndexed { col, chDigit ->
            val d = chDigit.digitToIntOrNull()
            if (col < spec.examCodeCols.size && d != null) {
                canvas.drawCircle(
                    spec.examCodeCols[col] * (cw - 1),
                    spec.headerRows[d] * (ch - 1),
                    r,
                    headerPaint
                )
            }
        }

        // Part I
        graded.p1Details.forEachIndexed { qIdx, item ->
            if (qIdx >= config.p1Count) return@forEachIndexed
            val stuIdx = SheetTemplate.PART1_LABELS.indexOf(item.studentAnswer)
            val ansIdx = SheetTemplate.PART1_LABELS.indexOf(item.correctAnswer)
            if (stuIdx >= 0) {
                val b = spec.part1Bubble(qIdx, stuIdx)
                val x = b.u * (cw - 1)
                val y = b.v * (ch - 1)
                if (item.status == ScoringEngine.ItemStatus.CORRECT) {
                    canvas.drawCircle(x, y, r, correctPaint)
                    canvas.drawCircle(x, y, r, correctStroke)
                } else {
                    canvas.drawCircle(x, y, r, wrongPaint)
                    canvas.drawCircle(x, y, r, wrongStroke)
                }
            }
            if (item.status != ScoringEngine.ItemStatus.CORRECT && ansIdx >= 0) {
                val b = spec.part1Bubble(qIdx, ansIdx)
                canvas.drawCircle(b.u * (cw - 1), b.v * (ch - 1), r, keyHintStroke)
            }
            if (item.status == ScoringEngine.ItemStatus.MULTI) {
                val b = spec.part1Bubble(qIdx, 0)
                canvas.drawCircle(b.u * (cw - 1), b.v * (ch - 1), r * 0.7f, warnStroke)
            }
        }

        // Part II
        graded.p2Details.forEachIndexed { qIdx, group ->
            if (qIdx >= config.p2Count) return@forEachIndexed
            group.items.forEachIndexed { subIdx, sub ->
                val stuTrue = when (sub.studentAnswer) {
                    "Đ" -> true; "S" -> false; else -> null
                }
                val ansTrue = when (sub.correctAnswer) {
                    "Đ" -> true; "S" -> false; else -> null
                }
                if (stuTrue != null) {
                    val b = spec.part2Bubble(qIdx, subIdx, stuTrue)
                    val x = b.u * (cw - 1)
                    val y = b.v * (ch - 1)
                    if (sub.status == ScoringEngine.ItemStatus.CORRECT) {
                        canvas.drawCircle(x, y, r, correctPaint)
                        canvas.drawCircle(x, y, r, correctStroke)
                    } else {
                        canvas.drawCircle(x, y, r, wrongPaint)
                        canvas.drawCircle(x, y, r, wrongStroke)
                    }
                }
                if (sub.status != ScoringEngine.ItemStatus.CORRECT && ansTrue != null) {
                    val b = spec.part2Bubble(qIdx, subIdx, ansTrue)
                    canvas.drawCircle(b.u * (cw - 1), b.v * (ch - 1), r, keyHintStroke)
                }
            }
        }

        // Part III summary badge
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        graded.p3Details.forEachIndexed { qIdx, item ->
            if (qIdx >= config.p3Count) return@forEachIndexed
            val cx = (spec.part3BlocksU[qIdx][1] + spec.part3BlocksU[qIdx][2]) * 0.5f * (cw - 1)
            val cy = spec.part3RowsV[0] * (ch - 1) - 18f
            val bg = when (item.status) {
                ScoringEngine.ItemStatus.CORRECT -> Color.argb(215, 21, 128, 61)
                ScoringEngine.ItemStatus.BLANK -> Color.argb(200, 100, 116, 139)
                else -> Color.argb(215, 185, 28, 28)
            }
            badgePaint.color = bg
            canvas.drawRoundRect(cx - 56f, cy - 19f, cx + 56f, cy + 9f, 8f, 8f, badgePaint)
            badgePaint.color = Color.WHITE
            canvas.drawText(if (item.studentAnswer.isBlank()) "Trống" else item.studentAnswer, cx, cy + 2f, badgePaint)
        }

        // Stamp score banner
        val scoreBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(232, 15, 118, 110)
            style = Paint.Style.FILL
        }
        val boxTop = if (templateType == SheetTemplateType.QM2025_COLOR) 262f else 122f
        canvas.drawRoundRect(24f, boxTop, 226f, boxTop + 92f, 14f, 14f, scoreBg)
        val scoreTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(ScoringEngine.formatScoreVi(graded.totalScore), 125f, boxTop + 58f, scoreTextPaint)
        val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 204, 251, 241)
            textSize = 18f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("ĐIỂM / ${ScoringEngine.formatScoreVi(graded.maxScore)}", 125f, boxTop + 82f, subTextPaint)

        return bmp
    }

    // --- Bubble Decoding ---

    private fun decodeCanonicalSheet(
        channel: IntArray,
        cw: Int,
        ch: Int,
        spec: SheetSpec,
        warnings: MutableList<String>
    ): ScoringEngine.ScannedSheetData {
        val paperWhite = estimatePaperWhite(channel)
        val rPx = spec.bubbleRadiusPx

        // 1. SBD (8 cols x 10 rows)
        val sbdBuilder = StringBuilder()
        for (col in spec.sbdCols.indices) {
            val scores = FloatArray(10) { row ->
                sampleBubbleFill(
                    channel, cw, ch,
                    spec.sbdCols[col] * (cw - 1),
                    spec.headerRows[row] * (ch - 1),
                    rPx, paperWhite, spec.hasInnerGridLines
                )
            }
            val pick = pickSingleBubble(scores, spec.minMarkThreshold)
            sbdBuilder.append(when (pick) { -2 -> "?"; -1 -> ""; else -> pick.toString() })
        }

        // 2. Mã đề thi (4 cols x 10 rows)
        val examCodeBuilder = StringBuilder()
        for (col in spec.examCodeCols.indices) {
            val scores = FloatArray(10) { row ->
                sampleBubbleFill(
                    channel, cw, ch,
                    spec.examCodeCols[col] * (cw - 1),
                    spec.headerRows[row] * (ch - 1),
                    rPx, paperWhite, spec.hasInnerGridLines
                )
            }
            val pick = pickSingleBubble(scores, spec.minMarkThreshold)
            examCodeBuilder.append(when (pick) { -2 -> "?"; -1 -> ""; else -> pick.toString() })
        }

        // 3. PHẦN I
        val p1 = List(SheetTemplate.TOTAL_PART1) { q ->
            val scores = FloatArray(4) { opt ->
                val b = spec.part1Bubble(q, opt)
                sampleBubbleFill(channel, cw, ch, b.u * (cw - 1), b.v * (ch - 1), rPx, paperWhite, false)
            }
            when (val pick = pickSingleBubble(scores, spec.minMarkThreshold)) {
                -2 -> "?"; -1 -> ""; else -> SheetTemplate.PART1_LABELS[pick]
            }
        }

        // 4. PHẦN II
        val p2 = mutableListOf<String>()
        for (q in 0 until SheetTemplate.TOTAL_PART2) {
            for (sub in 0 until 4) {
                val bt = spec.part2Bubble(q, sub, true)
                val bf = spec.part2Bubble(q, sub, false)
                val scores = floatArrayOf(
                    sampleBubbleFill(channel, cw, ch, bt.u * (cw - 1), bt.v * (ch - 1), rPx, paperWhite, false),
                    sampleBubbleFill(channel, cw, ch, bf.u * (cw - 1), bf.v * (ch - 1), rPx, paperWhite, false)
                )
                p2.add(when (pickSingleBubble(scores, spec.minMarkThreshold)) {
                    -2 -> "?"; 0 -> "Đ"; 1 -> "S"; else -> ""
                })
            }
        }

        // 5. PHẦN III
        val p3 = List(SheetTemplate.TOTAL_PART3) { q ->
            val sb = StringBuilder()
            for (col in 0 until 4) {
                val opts = SheetTemplate.part3ColumnOptions(col)
                val scores = FloatArray(opts.size) { i ->
                    val (row, label) = opts[i]
                    val b = spec.part3Bubble(q, col, row, label)
                    sampleBubbleFill(channel, cw, ch, b.u * (cw - 1), b.v * (ch - 1), rPx, paperWhite, false)
                }
                when (val pick = pickSingleBubble(scores, spec.minMarkThreshold)) {
                    -2 -> sb.append("?")
                    -1 -> Unit
                    else -> sb.append(opts[pick].second)
                }
            }
            sb.toString()
        }

        return ScoringEngine.ScannedSheetData(
            studentCode = sbdBuilder.toString(),
            examCode = examCodeBuilder.toString(),
            p1 = p1,
            p2 = p2,
            p3 = p3,
            warnings = warnings
        )
    }

    private fun sampleBubbleFill(
        channel: IntArray,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        radiusPx: Float,
        globalWhite: Float,
        tightInner: Boolean
    ): Float {
        // Use slightly tighter inner sampling on gridded SBD/Mã đề cells to avoid touching lines
        val innerR = radiusPx * if (tightInner) 0.54f else 0.62f
        val innerR2 = innerR * innerR
        val outerMinR = radiusPx * 1.25f
        val outerMaxR = radiusPx * 1.65f
        val outerMinR2 = outerMinR * outerMinR
        val outerMaxR2 = outerMaxR * outerMaxR

        val icx = cx.roundToInt()
        val icy = cy.roundToInt()
        val pad = outerMaxR.roundToInt() + 1

        var innerSum = 0.0
        var innerCnt = 0
        val bgValues = ArrayList<Int>(48)

        for (y in (icy - pad).coerceAtLeast(0)..(icy + pad).coerceAtMost(h - 1)) {
            val dy = y - cy
            val dy2 = dy * dy
            val rowOff = y * w
            for (x in (icx - pad).coerceAtLeast(0)..(icx + pad).coerceAtMost(w - 1)) {
                val dx = x - cx
                val d2 = dx * dx + dy2
                val v = channel[rowOff + x]
                if (d2 <= innerR2) {
                    innerSum += v
                    innerCnt++
                } else if (d2 >= outerMinR2 && d2 <= outerMaxR2) {
                    bgValues.add(v)
                }
            }
        }
        if (innerCnt == 0) return 0f

        val localWhite = if (bgValues.size >= 8) {
            bgValues.sort()
            bgValues[(bgValues.size * 0.80).toInt().coerceAtMost(bgValues.lastIndex)].toFloat()
        } else {
            globalWhite
        }.coerceAtLeast(70f)

        val innerMean = (innerSum / innerCnt).toFloat()
        return ((localWhite - innerMean) / localWhite).coerceIn(0f, 1f)
    }

    private fun pickSingleBubble(scores: FloatArray, minThreshold: Float): Int {
        if (scores.isEmpty()) return -1
        var maxIdx = 0
        var maxVal = scores[0]
        var secondVal = 0f
        for (i in 1 until scores.size) {
            val v = scores[i]
            if (v > maxVal) {
                secondVal = maxVal
                maxVal = v
                maxIdx = i
            } else if (v > secondVal) {
                secondVal = v
            }
        }
        if (maxVal < minThreshold) return -1
        val clearMargin = 0.10f
        if (secondVal >= minThreshold + 0.04f && (maxVal - secondVal) < clearMargin) {
            return -2
        }
        return maxIdx
    }

    // --- Robust Multi-Pass Fiducial Marker & Quad Detection ---

    private fun findBestSheetQuad(
        gray: IntArray,
        w: Int,
        h: Int,
        spec: SheetSpec
    ): DetectedCorners? {
        // Pass 1: Large-window adaptive threshold (resists shadows & avoids hollowing black squares!)
        val adaptiveBin = adaptiveThresholdLargeWindow(gray, w, h)
        val pass1 = selectBestQuadFromBinary(adaptiveBin, gray, w, h, spec)
        if (pass1 != null && pass1.confidence >= 0.72f) return pass1

        // Pass 2: Global Otsu threshold fallback (great for bright clean scans or slightly soft focus)
        val otsuThresh = computeOtsuThreshold(gray)
        val otsuBin = BooleanArray(w * h) { gray[it] < otsuThresh }
        val pass2 = selectBestQuadFromBinary(otsuBin, gray, w, h, spec)

        return when {
            pass1 == null -> pass2
            pass2 == null -> pass1
            pass2.confidence > pass1.confidence -> pass2
            else -> pass1
        }
    }

    private fun selectBestQuadFromBinary(
        binary: BooleanArray,
        gray: IntArray,
        w: Int,
        h: Int,
        spec: SheetSpec
    ): DetectedCorners? {
        val candidates = extractSquareMarkers(binary, gray, w, h)
        if (candidates.size < 4) return null

        // Focus on the largest dark square markers near each image corner quadrant
        val byArea = candidates.sortedByDescending { it.area }
        val maxArea = byArea.first().area
        // Keep solid markers that are at least 22% of the largest marker's area (handles perspective!)
        val strongPool = byArea.filter { it.area >= maxArea * 0.22f }.take(24)
        if (strongPool.size < 4) return null

        val midX = w * 0.5f
        val midY = h * 0.5f

        val tlCandidates = strongPool.filter { it.cx < midX && it.cy < midY }
            .sortedBy { it.cx + it.cy }.take(4)
            .ifEmpty { strongPool.sortedBy { it.cx + it.cy }.take(4) }
        val trCandidates = strongPool.filter { it.cx >= midX && it.cy < midY }
            .sortedByDescending { it.cx - it.cy }.take(4)
            .ifEmpty { strongPool.sortedByDescending { it.cx - it.cy }.take(4) }
        val blCandidates = strongPool.filter { it.cx < midX && it.cy >= midY }
            .sortedByDescending { it.cy - it.cx }.take(4)
            .ifEmpty { strongPool.sortedByDescending { it.cy - it.cx }.take(4) }
        val brCandidates = strongPool.filter { it.cx >= midX && it.cy >= midY }
            .sortedByDescending { it.cx + it.cy }.take(4)
            .ifEmpty { strongPool.sortedByDescending { it.cx + it.cy }.take(4) }

        var bestScore = -1f
        var bestCorners: DetectedCorners? = null

        val targetRatio = spec.frameAspectRatio

        for (tl in tlCandidates) {
            for (tr in trCandidates) {
                if (tr === tl || tr.cx <= tl.cx) continue
                for (bl in blCandidates) {
                    if (bl === tl || bl === tr || bl.cy <= tl.cy) continue
                    for (br in brCandidates) {
                        if (br === tl || br === tr || br === bl) continue
                        if (br.cx <= bl.cx || br.cy <= tr.cy) continue

                        val topW = hypot(tr.cx - tl.cx, tr.cy - tl.cy)
                        val botW = hypot(br.cx - bl.cx, br.cy - bl.cy)
                        val leftH = hypot(bl.cx - tl.cx, bl.cy - tl.cy)
                        val rightH = hypot(br.cx - tr.cx, br.cy - tr.cy)

                        if (min(topW, botW) < w * 0.25f || min(leftH, rightH) < h * 0.25f) continue

                        val widthSymmetry = min(topW, botW) / max(topW, botW)
                        val heightSymmetry = min(leftH, rightH) / max(leftH, rightH)
                        if (widthSymmetry < 0.62f || heightSymmetry < 0.62f) continue

                        val avgW = (topW + botW) * 0.5f
                        val avgH = (leftH + rightH) * 0.5f
                        val ratio = avgH / avgW
                        // Allow moderate tilt/perspective OR landscape-ish slight distortion
                        val ratioError = abs(ratio - targetRatio) / targetRatio
                        if (ratioError > 0.42f) continue

                        // Check roughly rectangular corner angles (avoid bow-ties/skewed triangles)
                        if (!isReasonableQuad(tl, tr, br, bl)) continue

                        // Compute projective anchor verification score using fast homography mapping
                        val anchorRatio = verifyAnchorsFast(
                            gray, w, h, spec,
                            tl.cx, tl.cy, tr.cx, tr.cy, bl.cx, bl.cy, br.cx, br.cy
                        )

                        val areaScore = (tl.area + tr.area + bl.area + br.area).toFloat() / (w * h)
                        val markerQuality = (tl.fillRatio + tr.fillRatio + bl.fillRatio + br.fillRatio) * 0.25f
                        val geomScore = (widthSymmetry + heightSymmetry) * 0.5f * (1f - ratioError)

                        val totalScore = anchorRatio * 0.55f + geomScore * 0.30f + markerQuality * 0.15f + min(areaScore * 12f, 0.08f)
                        if (totalScore > bestScore) {
                            bestScore = totalScore
                            bestCorners = DetectedCorners(
                                topLeft = PointF(tl.cx, tl.cy),
                                topRight = PointF(tr.cx, tr.cy),
                                bottomLeft = PointF(bl.cx, bl.cy),
                                bottomRight = PointF(br.cx, br.cy),
                                confidence = (anchorRatio * 0.65f + geomScore * 0.35f).coerceIn(0f, 1f)
                            )
                        }
                    }
                }
            }
        }
        return bestCorners
    }

    private fun verifyAnchorsFast(
        gray: IntArray,
        w: Int,
        h: Int,
        spec: SheetSpec,
        tlx: Float, tly: Float,
        trx: Float, try_: Float,
        blx: Float, bly: Float,
        brx: Float, bry: Float
    ): Float {
        if (spec.secondaryAnchors.isEmpty()) return 1f
        val hMat = computeHomography(
            src = arrayOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0),
            dst = arrayOf(
                tlx.toDouble() to tly.toDouble(),
                trx.toDouble() to try_.toDouble(),
                blx.toDouble() to bly.toDouble(),
                brx.toDouble() to bry.toDouble()
            )
        ) ?: return 0f

        val white = estimatePaperWhite(gray)
        val searchR = (min(w, h) * 0.018f).roundToInt().coerceIn(4, 14)
        var hits = 0
        for ((u, v) in spec.secondaryAnchors) {
            val denom = hMat[6] * u + hMat[7] * v + 1.0
            val px = ((hMat[0] * u + hMat[1] * v + hMat[2]) / denom).roundToInt()
            val py = ((hMat[3] * u + hMat[4] * v + hMat[5]) / denom).roundToInt()
            if (isDarkMarkerNear(gray, w, h, px, py, searchR, white)) {
                hits++
            }
        }
        return hits.toFloat() / spec.secondaryAnchors.size.toFloat()
    }

    private fun scoreCanonicalAnchors(
        canonicalGray: IntArray,
        cw: Int,
        ch: Int,
        spec: SheetSpec
    ): Int {
        val white = estimatePaperWhite(canonicalGray)
        val searchR = 16
        return spec.secondaryAnchors.count { (u, v) ->
            val ax = (u * (cw - 1)).roundToInt().coerceIn(4, cw - 5)
            val ay = (v * (ch - 1)).roundToInt().coerceIn(4, ch - 5)
            isDarkMarkerNear(canonicalGray, cw, ch, ax, ay, searchR, white)
        }
    }

    /** Tolerantly checks if a dark solid marker patch exists near (cx, cy). */
    private fun isDarkMarkerNear(
        gray: IntArray,
        w: Int,
        h: Int,
        cx: Int,
        cy: Int,
        searchR: Int,
        paperWhite: Float
    ): Boolean {
        val step = max(2, searchR / 4)
        val darkThresh = (paperWhite * 0.58f).coerceIn(75f, 165f)
        for (oy in -searchR..searchR step step) {
            val y = cy + oy
            if (y !in 3 until h - 3) continue
            for (ox in -searchR..searchR step step) {
                val x = cx + ox
                if (x !in 3 until w - 3) continue
                val mean = sampleBoxMean(gray, w, h, x, y, 3)
                if (mean < darkThresh) return true
            }
        }
        return false
    }

    private fun isReasonableQuad(
        tl: CandidateMarker,
        tr: CandidateMarker,
        br: CandidateMarker,
        bl: CandidateMarker
    ): Boolean {
        val angles = listOf(
            cornerAngleDeg(bl, tl, tr),
            cornerAngleDeg(tl, tr, br),
            cornerAngleDeg(tr, br, bl),
            cornerAngleDeg(br, bl, tl)
        )
        return angles.all { it in 52.0..128.0 }
    }

    private fun cornerAngleDeg(a: CandidateMarker, b: CandidateMarker, c: CandidateMarker): Double {
        val abx = (a.cx - b.cx).toDouble()
        val aby = (a.cy - b.cy).toDouble()
        val cbx = (c.cx - b.cx).toDouble()
        val cby = (c.cy - b.cy).toDouble()
        val dot = abx * cbx + aby * cby
        val cross = abx * cby - aby * cbx
        return Math.toDegrees(abs(atan2(cross, dot)))
    }

    private fun extractSquareMarkers(
        binary: BooleanArray,
        gray: IntArray,
        w: Int,
        h: Int
    ): List<CandidateMarker> {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val candidates = mutableListOf<CandidateMarker>()

        val minSize = (min(w, h) * 0.012f).roundToInt().coerceAtLeast(5)
        val maxSize = (min(w, h) * 0.085f).roundToInt().coerceAtLeast(22)
        val paperWhite = estimatePaperWhite(gray)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                if (binary[idx] && !visited[idx]) {
                    var head = 0
                    var tail = 0
                    queue[tail++] = idx
                    visited[idx] = true
                    var minX = x; var maxX = x
                    var minY = y; var maxY = y
                    var sumX = 0L; var sumY = 0L
                    var sumGray = 0L
                    var area = 0

                    while (head < tail) {
                        val cur = queue[head++]
                        val cy = cur / w
                        val cx = cur - cy * w
                        area++
                        sumX += cx; sumY += cy
                        sumGray += gray[cur]
                        if (cx < minX) minX = cx
                        if (cx > maxX) maxX = cx
                        if (cy < minY) minY = cy
                        if (cy > maxY) maxY = cy

                        if (cx > 0 && binary[cur - 1] && !visited[cur - 1]) {
                            visited[cur - 1] = true; queue[tail++] = cur - 1
                        }
                        if (cx + 1 < w && binary[cur + 1] && !visited[cur + 1]) {
                            visited[cur + 1] = true; queue[tail++] = cur + 1
                        }
                        if (cy > 0 && binary[cur - w] && !visited[cur - w]) {
                            visited[cur - w] = true; queue[tail++] = cur - w
                        }
                        if (cy + 1 < h && binary[cur + w] && !visited[cur + w]) {
                            visited[cur + w] = true; queue[tail++] = cur + w
                        }
                    }

                    val bw = maxX - minX + 1
                    val bh = maxY - minY + 1
                    if (bw in minSize..maxSize && bh in minSize..maxSize) {
                        val aspect = bw.toFloat() / bh.toFloat()
                        val fillRatio = area.toFloat() / (bw * bh).toFloat()
                        val darkMean = sumGray.toFloat() / area
                        if (aspect in 0.58f..1.72f && fillRatio >= 0.65f && darkMean < paperWhite * 0.66f) {
                            candidates.add(
                                CandidateMarker(
                                    cx = sumX.toFloat() / area,
                                    cy = sumY.toFloat() / area,
                                    bw = bw,
                                    bh = bh,
                                    area = area,
                                    fillRatio = fillRatio,
                                    darkMean = darkMean
                                )
                            )
                        }
                    }
                }
            }
        }
        return candidates
    }

    private fun refineMarkerCenter(gray: IntArray, w: Int, h: Int, estX: Float, estY: Float): PointF {
        val radius = (min(w, h) * 0.032f).roundToInt().coerceAtLeast(10)
        val x0 = (estX.roundToInt() - radius).coerceAtLeast(0)
        val x1 = (estX.roundToInt() + radius).coerceAtMost(w - 1)
        val y0 = (estY.roundToInt() - radius).coerceAtLeast(0)
        val y1 = (estY.roundToInt() + radius).coerceAtMost(h - 1)

        var minVal = 255
        var maxVal = 0
        for (y in y0..y1) {
            val rowOff = y * w
            for (x in x0..x1) {
                val v = gray[rowOff + x]
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
            }
        }
        val thresh = (minVal * 0.65f + maxVal * 0.35f).roundToInt()
        var sumX = 0.0
        var sumY = 0.0
        var cnt = 0
        for (y in y0..y1) {
            val rowOff = y * w
            for (x in x0..x1) {
                if (gray[rowOff + x] <= thresh) {
                    sumX += x
                    sumY += y
                    cnt++
                }
            }
        }
        return if (cnt > 12) PointF((sumX / cnt).toFloat(), (sumY / cnt).toFloat())
        else PointF(estX, estY)
    }

    // --- Thresholding & Image Utilities ---

    private fun adaptiveThresholdLargeWindow(gray: IntArray, w: Int, h: Int): BooleanArray {
        val integral = LongArray((w + 1) * (h + 1))
        val iw = w + 1
        for (y in 0 until h) {
            var rowSum = 0L
            val srcOff = y * w
            val curOff = (y + 1) * iw
            val prevOff = y * iw
            for (x in 0 until w) {
                rowSum += gray[srcOff + x]
                integral[curOff + x + 1] = integral[prevOff + x + 1] + rowSum
            }
        }
        // Large window radius (~8% of shorter dim) keeps solid black corner squares completely filled!
        val radius = (min(w, h) * 0.080f).roundToInt().coerceAtLeast(18)
        val binary = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = (y - radius).coerceAtLeast(0)
            val y1 = (y + radius).coerceAtMost(h - 1)
            val rowOff = y * w
            for (x in 0 until w) {
                val x0 = (x - radius).coerceAtLeast(0)
                val x1 = (x + radius).coerceAtMost(w - 1)
                val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = integral[(y1 + 1) * iw + (x1 + 1)] -
                    integral[y0 * iw + (x1 + 1)] -
                    integral[(y1 + 1) * iw + x0] +
                    integral[y0 * iw + x0]
                val mean = sum.toFloat() / area
                val g = gray[rowOff + x]
                binary[rowOff + x] = g < (mean - 34f) && g < 170
            }
        }
        return binary
    }

    private fun computeOtsuThreshold(gray: IntArray): Int {
        val hist = IntArray(256)
        for (v in gray) hist[v.coerceIn(0, 255)]++
        val total = gray.size
        var sumAll = 0.0
        for (i in 0..255) sumAll += i * hist[i].toDouble()

        var sumB = 0.0
        var wB = 0
        var maxVar = 0.0
        var thresh = 128

        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val diff = mB - mF
            val between = wB.toDouble() * wF.toDouble() * diff * diff
            if (between > maxVar) {
                maxVar = between
                thresh = t
            }
        }
        // Bias slightly lower so only genuinely dark black squares/ink pass
        return (thresh * 0.85f).roundToInt().coerceIn(50, 175)
    }

    private fun flipGray180(src: IntArray, w: Int, h: Int): IntArray {
        val total = w * h
        return IntArray(total) { i -> src[total - 1 - i] }
    }

    private fun toGrayscale(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return pixelsToGrayscale(pixels)
    }

    private fun pixelsToGrayscale(pixels: IntArray): IntArray {
        val gray = IntArray(pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            gray[i] = (r * 77 + g * 150 + b * 29) shr 8
        }
        return gray
    }

    private fun pixelsToRedChannel(pixels: IntArray): IntArray {
        val red = IntArray(pixels.size)
        for (i in pixels.indices) {
            red[i] = (pixels[i] shr 16) and 0xFF
        }
        return red
    }

    private fun downsampleGray(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        val out = IntArray(dw * dh)
        val xRatio = sw.toFloat() / dw
        val yRatio = sh.toFloat() / dh
        for (y in 0 until dh) {
            val sy = (y * yRatio).toInt().coerceIn(0, sh - 1)
            val sRow = sy * sw
            val dRow = y * dw
            for (x in 0 until dw) {
                val sx = (x * xRatio).toInt().coerceIn(0, sw - 1)
                out[dRow + x] = src[sRow + sx]
            }
        }
        return out
    }

    private fun estimatePaperWhite(channel: IntArray): Float {
        val hist = IntArray(256)
        for (i in channel.indices step 4) {
            hist[channel[i].coerceIn(0, 255)]++
        }
        val total = hist.sum()
        val target = (total * 0.85).toInt()
        var acc = 0
        for (v in 255 downTo 0) {
            acc += hist[v]
            if (acc >= total - target) return v.toFloat()
        }
        return 225f
    }

    private fun sampleBoxMean(gray: IntArray, w: Int, h: Int, cx: Int, cy: Int, r: Int): Float {
        var sum = 0L
        var cnt = 0
        for (y in (cy - r).coerceAtLeast(0)..(cy + r).coerceAtMost(h - 1)) {
            val rowOff = y * w
            for (x in (cx - r).coerceAtLeast(0)..(cx + r).coerceAtMost(w - 1)) {
                sum += gray[rowOff + x]
                cnt++
            }
        }
        return if (cnt > 0) sum.toFloat() / cnt else 255f
    }

    private fun warpArgb(
        src: IntArray,
        sw: Int,
        sh: Int,
        dw: Int,
        dh: Int,
        hMat: DoubleArray
    ): IntArray {
        val dst = IntArray(dw * dh)
        val h0 = hMat[0]; val h1 = hMat[1]; val h2 = hMat[2]
        val h3 = hMat[3]; val h4 = hMat[4]; val h5 = hMat[5]
        val h6 = hMat[6]; val h7 = hMat[7]

        for (y in 0 until dh) {
            val rowOff = y * dw
            val h1y = h1 * y + h2
            val h4y = h4 * y + h5
            val h7y = h7 * y + 1.0
            for (x in 0 until dw) {
                val denom = h6 * x + h7y
                val sx = (h0 * x + h1y) / denom
                val sy = (h3 * x + h4y) / denom
                val ix = sx.toInt()
                val iy = sy.toInt()
                if (ix in 0 until (sw - 1) && iy in 0 until (sh - 1)) {
                    val fx = sx - ix
                    val fy = sy - iy
                    val w00 = (1.0 - fx) * (1.0 - fy)
                    val w10 = fx * (1.0 - fy)
                    val w01 = (1.0 - fx) * fy
                    val w11 = fx * fy

                    val p00 = src[iy * sw + ix]
                    val p10 = src[iy * sw + ix + 1]
                    val p01 = src[(iy + 1) * sw + ix]
                    val p11 = src[(iy + 1) * sw + ix + 1]

                    val r = (w00 * ((p00 shr 16) and 0xFF) + w10 * ((p10 shr 16) and 0xFF) +
                        w01 * ((p01 shr 16) and 0xFF) + w11 * ((p11 shr 16) and 0xFF)).roundToInt().coerceIn(0, 255)
                    val g = (w00 * ((p00 shr 8) and 0xFF) + w10 * ((p10 shr 8) and 0xFF) +
                        w01 * ((p01 shr 8) and 0xFF) + w11 * ((p11 shr 8) and 0xFF)).roundToInt().coerceIn(0, 255)
                    val b = (w00 * (p00 and 0xFF) + w10 * (p10 and 0xFF) +
                        w01 * (p01 and 0xFF) + w11 * (p11 and 0xFF)).roundToInt().coerceIn(0, 255)

                    dst[rowOff + x] = Color.rgb(r, g, b)
                } else {
                    dst[rowOff + x] = Color.WHITE
                }
            }
        }
        return dst
    }

    private fun computeHomography(
        src: Array<Pair<Double, Double>>,
        dst: Array<Pair<Double, Double>>
    ): DoubleArray? {
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val (x, y) = src[i]
            val (u, v) = dst[i]
            val r1 = i * 2
            a[r1][0] = x; a[r1][1] = y; a[r1][2] = 1.0
            a[r1][6] = -x * u; a[r1][7] = -y * u; a[r1][8] = u
            val r2 = r1 + 1
            a[r2][3] = x; a[r2][4] = y; a[r2][5] = 1.0
            a[r2][6] = -x * v; a[r2][7] = -y * v; a[r2][8] = v
        }

        for (col in 0 until 8) {
            var pivot = col
            var maxAbs = abs(a[col][col])
            for (row in col + 1 until 8) {
                val cur = abs(a[row][col])
                if (cur > maxAbs) {
                    maxAbs = cur
                    pivot = row
                }
            }
            if (maxAbs < 1e-10) return null
            if (pivot != col) {
                val tmp = a[col]
                a[col] = a[pivot]
                a[pivot] = tmp
            }
            val div = a[col][col]
            for (j in col until 9) a[col][j] /= div
            for (row in 0 until 8) {
                if (row == col) continue
                val factor = a[row][col]
                for (j in col until 9) {
                    a[row][j] -= factor * a[col][j]
                }
            }
        }
        return DoubleArray(8) { i -> a[i][8] }
    }
}
