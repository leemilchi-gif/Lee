package com.example.omr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure Kotlin on-device OMR engine specifically calibrated for the attached
 * "Phiếu trả lời trắc nghiệm 2025 - Mã đề 4 số đen trắng" template.
 *
 * Pipeline:
 * 1. Convert input Bitmap to downscaled grayscale array for fast marker detection.
 * 2. Adaptive integral-image thresholding to handle uneven exam-room lighting & shadows.
 * 3. Connected-component detection of the 4 outer black square fiducial markers (TL, TR, BL, BR).
 * 4. Compute exact 3x3 perspective homography canonical <-> source image.
 * 5. Warp sheet into canonical 1000x1477 grayscale frame.
 * 6. Sample concentric interiors of every calibrated bubble coordinate relative to local paper white.
 * 7. Decode SBD (8 digits), Mã đề (4 digits), Phần I (40 MCQ), Phần II (8x4 Đ/S), Phần III (6 short numeric).
 * 8. Optionally render an annotated overlay Bitmap showing detected & graded marks.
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
        val canonicalGray: IntArray? = null,
        val canonicalWidth: Int = SheetTemplate.CANONICAL_WIDTH,
        val canonicalHeight: Int = SheetTemplate.CANONICAL_HEIGHT
    )

    private data class CandidateMarker(
        val cx: Float,
        val cy: Float,
        val bw: Int,
        val bh: Int,
        val area: Int,
        val fillRatio: Float,
        val score: Float
    )

    /**
     * Quick corner detection for real-time camera viewfinder guide overlay.
     * Downscales aggressively so it runs comfortably at ~10-15 FPS.
     */
    fun detectCornersFast(bitmap: Bitmap): DetectedCorners? {
        val targetMax = 520
        val scale = targetMax.toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1)
        val sw = (bitmap.width * scale).roundToInt().coerceAtLeast(60)
        val sh = (bitmap.height * scale).roundToInt().coerceAtLeast(60)
        val scaled = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val gray = toGrayscale(scaled)
        if (scaled !== bitmap) scaled.recycle()

        val found = findFourCorners(gray, sw, sh) ?: return null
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
     * Full-resolution OMR analysis pipeline.
     * Works on camera snapshots or imported gallery images.
     */
    fun processSheet(sourceBitmap: Bitmap): ScanOutput {
        // Resize overly huge photos (e.g. 12MP) to ~1800px max dimension for speed & memory safety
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
        val fullGray = toGrayscale(workBitmap)

        // Detect corners on a manageable detection resolution
        val detMax = 760
        val detScale = detMax.toFloat() / max(w, h).coerceAtLeast(1)
        val dw = (w * detScale).roundToInt().coerceAtLeast(80)
        val dh = (h * detScale).roundToInt().coerceAtLeast(80)
        val detGray = downsampleGray(fullGray, w, h, dw, dh)

        val detCorners = findFourCorners(detGray, dw, dh)
            ?: return ScanOutput(
                success = false,
                errorMessage = "Chưa tìm thấy đủ 4 ô vuông đen ở 4 góc phiếu. Hãy căn đều phiếu trong khung và tránh bóng đổ."
            )

        val inv = 1f / detScale
        val tl = refineMarkerCenter(fullGray, w, h, detCorners.topLeft.x * inv, detCorners.topLeft.y * inv)
        val tr = refineMarkerCenter(fullGray, w, h, detCorners.topRight.x * inv, detCorners.topRight.y * inv)
        val bl = refineMarkerCenter(fullGray, w, h, detCorners.bottomLeft.x * inv, detCorners.bottomLeft.y * inv)
        val br = refineMarkerCenter(fullGray, w, h, detCorners.bottomRight.x * inv, detCorners.bottomRight.y * inv)

        // Sanity check quad geometry
        val topW = hypot(tr.x - tl.x, tr.y - tl.y)
        val botW = hypot(br.x - bl.x, br.y - bl.y)
        val leftH = hypot(bl.x - tl.x, bl.y - tl.y)
        val rightH = hypot(br.x - tr.x, br.y - tr.y)
        if (min(topW, botW) < w * 0.25f || min(leftH, rightH) < h * 0.25f) {
            return ScanOutput(
                success = false,
                errorMessage = "Phiếu quá nhỏ hoặc bị cắt góc. Hãy đưa camera lại gần hơn."
            )
        }

        val cw = SheetTemplate.CANONICAL_WIDTH
        val ch = SheetTemplate.CANONICAL_HEIGHT

        // Homography mapping canonical (0..cw-1, 0..ch-1) -> source (tl, tr, bl, br)
        val homography = computeHomography(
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
            errorMessage = "Góc chụp bị méo quá mức. Vui lòng giữ điện thoại song song với mặt phiếu."
        )

        val canonical = warpGrayscale(fullGray, w, h, cw, ch, homography)

        // Validate intermediate fiducial markers to confirm this is really our 2025 sheet
        val anchorHits = SheetTemplate.SECONDARY_ANCHORS.count { (u, v) ->
            val ax = (u * (cw - 1)).roundToInt().coerceIn(8, cw - 9)
            val ay = (v * (ch - 1)).roundToInt().coerceIn(8, ch - 9)
            val darkAvg = sampleBoxMean(canonical, cw, ch, ax, ay, 4)
            darkAvg < 115f
        }

        val warnings = mutableListOf<String>()
        if (anchorHits < 2) {
            return ScanOutput(
                success = false,
                errorMessage = "Không khớp mẫu Phiếu TLTN 2025 (4 số đen trắng). Hãy kiểm tra lại mẫu giấy."
            )
        } else if (anchorHits < 4) {
            warnings.add("Một số mốc định vị phụ bị mờ, nên kiểm tra lại kết quả")
        }

        val decoded = decodeCanonicalSheet(canonical, cw, ch, warnings)

        if (workBitmap !== sourceBitmap) workBitmap.recycle()

        return ScanOutput(
            success = true,
            corners = DetectedCorners(
                topLeft = PointF(tl.x / w, tl.y / h),
                topRight = PointF(tr.x / w, tr.y / h),
                bottomLeft = PointF(bl.x / w, bl.y / h),
                bottomRight = PointF(br.x / w, br.y / h),
                confidence = (anchorHits / 4f).coerceIn(0.5f, 1f)
            ),
            data = decoded,
            canonicalGray = canonical,
            canonicalWidth = cw,
            canonicalHeight = ch
        )
    }

    /**
     * Generates a crisp annotated JPEG-ready Bitmap showing the straightened sheet
     * overlaid with color-coded grading marks for teacher verification.
     */
    fun renderAnnotatedOverlay(
        canonicalGray: IntArray,
        cw: Int,
        ch: Int,
        graded: ScoringEngine.GradedResult,
        studentCode: String,
        examCode: String,
        config: ScoringEngine.ExamConfig
    ): Bitmap {
        val pixels = IntArray(cw * ch) { i ->
            val g = canonicalGray[i].coerceIn(0, 255)
            Color.rgb(g, g, g)
        }
        val bmp = Bitmap.createBitmap(pixels, cw, ch, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val correctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(115, 22, 163, 74)
            style = Paint.Style.FILL
        }
        val correctStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(21, 128, 61)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val wrongPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(115, 220, 38, 38)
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
            strokeWidth = 2.6f
        }
        val warnStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(217, 119, 6)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 15, 118, 110)
            style = Paint.Style.FILL
        }
        val r = SheetTemplate.BUBBLE_RADIUS_PX * 1.15f

        // Highlight SBD bubbles
        studentCode.forEachIndexed { col, chDigit ->
            val d = chDigit.digitToIntOrNull()
            if (col < SheetTemplate.SBD_COLS.size && d != null) {
                val x = SheetTemplate.SBD_COLS[col] * (cw - 1)
                val y = SheetTemplate.HEADER_ROWS[d] * (ch - 1)
                canvas.drawCircle(x, y, r, headerPaint)
            }
        }
        // Highlight Mã đề bubbles
        examCode.forEachIndexed { col, chDigit ->
            val d = chDigit.digitToIntOrNull()
            if (col < SheetTemplate.EXAM_CODE_COLS.size && d != null) {
                val x = SheetTemplate.EXAM_CODE_COLS[col] * (cw - 1)
                val y = SheetTemplate.HEADER_ROWS[d] * (ch - 1)
                canvas.drawCircle(x, y, r, headerPaint)
            }
        }

        // Part I
        graded.p1Details.forEachIndexed { qIdx, item ->
            if (qIdx >= config.p1Count) return@forEachIndexed
            val stuIdx = SheetTemplate.PART1_LABELS.indexOf(item.studentAnswer)
            val ansIdx = SheetTemplate.PART1_LABELS.indexOf(item.correctAnswer)
            if (stuIdx >= 0) {
                val b = SheetTemplate.part1Bubble(qIdx, stuIdx)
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
                val b = SheetTemplate.part1Bubble(qIdx, ansIdx)
                canvas.drawCircle(b.u * (cw - 1), b.v * (ch - 1), r, keyHintStroke)
            }
            if (item.status == ScoringEngine.ItemStatus.MULTI) {
                val b = SheetTemplate.part1Bubble(qIdx, 0)
                canvas.drawCircle(b.u * (cw - 1), b.v * (ch - 1), r * 0.7f, warnStroke)
            }
        }

        // Part II
        graded.p2Details.forEachIndexed { qIdx, group ->
            if (qIdx >= config.p2Count) return@forEachIndexed
            group.items.forEachIndexed { subIdx, sub ->
                val stuTrue = when (sub.studentAnswer) {
                    "Đ" -> true
                    "S" -> false
                    else -> null
                }
                val ansTrue = when (sub.correctAnswer) {
                    "Đ" -> true
                    "S" -> false
                    else -> null
                }
                if (stuTrue != null) {
                    val b = SheetTemplate.part2Bubble(qIdx, subIdx, stuTrue)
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
                    val b = SheetTemplate.part2Bubble(qIdx, subIdx, ansTrue)
                    canvas.drawCircle(b.u * (cw - 1), b.v * (ch - 1), r, keyHintStroke)
                }
            }
        }

        // Part III summary badge per block
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        graded.p3Details.forEachIndexed { qIdx, item ->
            if (qIdx >= config.p3Count) return@forEachIndexed
            val cx = (SheetTemplate.PART3_BLOCKS_U[qIdx][1] + SheetTemplate.PART3_BLOCKS_U[qIdx][2]) * 0.5f * (cw - 1)
            val cy = SheetTemplate.PART3_ROWS_V[0] * (ch - 1) - 18f
            val bg = when (item.status) {
                ScoringEngine.ItemStatus.CORRECT -> Color.argb(200, 21, 128, 61)
                ScoringEngine.ItemStatus.BLANK -> Color.argb(190, 100, 116, 139)
                else -> Color.argb(200, 185, 28, 28)
            }
            badgePaint.color = bg
            canvas.drawRoundRect(cx - 56f, cy - 19f, cx + 56f, cy + 9f, 8f, 8f, badgePaint)
            badgePaint.color = Color.WHITE
            val text = if (item.studentAnswer.isBlank()) "Trống" else item.studentAnswer
            canvas.drawText(text, cx, cy + 2f, badgePaint)
        }

        // Stamp score banner top-left inside the "Điểm" area on the sheet
        val scoreBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 15, 118, 110)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(24f, 122f, 226f, 214f, 14f, 14f, scoreBg)
        val scoreTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(ScoringEngine.formatScoreVi(graded.totalScore), 125f, 180f, scoreTextPaint)
        val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 204, 251, 241)
            textSize = 18f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("ĐIỂM / ${ScoringEngine.formatScoreVi(graded.maxScore)}", 125f, 204f, subTextPaint)

        return bmp
    }

    // --- Bubble Decoding ---

    private fun decodeCanonicalSheet(
        gray: IntArray,
        cw: Int,
        ch: Int,
        warnings: MutableList<String>
    ): ScoringEngine.ScannedSheetData {
        // Estimate global paper white percentile (85th percentile of image)
        val paperWhite = estimatePaperWhite(gray)

        // 1. SBD (8 columns x 10 rows)
        val sbdBuilder = StringBuilder()
        for (col in SheetTemplate.SBD_COLS.indices) {
            val scores = FloatArray(10) { row ->
                sampleBubbleFill(
                    gray, cw, ch,
                    SheetTemplate.SBD_COLS[col] * (cw - 1),
                    SheetTemplate.HEADER_ROWS[row] * (ch - 1),
                    paperWhite
                )
            }
            val pick = pickSingleBubble(scores, allowBlank = true)
            sbdBuilder.append(
                when (pick) {
                    -2 -> "?"
                    -1 -> ""
                    else -> pick.toString()
                }
            )
        }

        // 2. Mã đề thi (4 columns x 10 rows)
        val examCodeBuilder = StringBuilder()
        for (col in SheetTemplate.EXAM_CODE_COLS.indices) {
            val scores = FloatArray(10) { row ->
                sampleBubbleFill(
                    gray, cw, ch,
                    SheetTemplate.EXAM_CODE_COLS[col] * (cw - 1),
                    SheetTemplate.HEADER_ROWS[row] * (ch - 1),
                    paperWhite
                )
            }
            val pick = pickSingleBubble(scores, allowBlank = true)
            examCodeBuilder.append(
                when (pick) {
                    -2 -> "?"
                    -1 -> ""
                    else -> pick.toString()
                }
            )
        }

        // 3. PHẦN I (40 questions x 4 options)
        val p1 = List(SheetTemplate.TOTAL_PART1) { q ->
            val scores = FloatArray(4) { opt ->
                val b = SheetTemplate.part1Bubble(q, opt)
                sampleBubbleFill(gray, cw, ch, b.u * (cw - 1), b.v * (ch - 1), paperWhite)
            }
            when (val pick = pickSingleBubble(scores, allowBlank = true)) {
                -2 -> "?"
                -1 -> ""
                else -> SheetTemplate.PART1_LABELS[pick]
            }
        }

        // 4. PHẦN II (8 questions x 4 sub-items x 2 bubbles Đ/S)
        val p2 = mutableListOf<String>()
        for (q in 0 until SheetTemplate.TOTAL_PART2) {
            for (sub in 0 until 4) {
                val bTrue = SheetTemplate.part2Bubble(q, sub, true)
                val bFalse = SheetTemplate.part2Bubble(q, sub, false)
                val scores = floatArrayOf(
                    sampleBubbleFill(gray, cw, ch, bTrue.u * (cw - 1), bTrue.v * (ch - 1), paperWhite),
                    sampleBubbleFill(gray, cw, ch, bFalse.u * (cw - 1), bFalse.v * (ch - 1), paperWhite)
                )
                p2.add(
                    when (pickSingleBubble(scores, allowBlank = true)) {
                        -2 -> "?"
                        0 -> "Đ"
                        1 -> "S"
                        else -> ""
                    }
                )
            }
        }

        // 5. PHẦN III (6 short numeric questions x 4 cols)
        val p3 = List(SheetTemplate.TOTAL_PART3) { q ->
            val sb = StringBuilder()
            for (col in 0 until 4) {
                val opts = SheetTemplate.part3ColumnOptions(col)
                val scores = FloatArray(opts.size) { i ->
                    val (row, label) = opts[i]
                    val b = SheetTemplate.part3Bubble(q, col, row, label)
                    sampleBubbleFill(gray, cw, ch, b.u * (cw - 1), b.v * (ch - 1), paperWhite)
                }
                when (val pick = pickSingleBubble(scores, allowBlank = true)) {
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

    /**
     * Measures darkness ratio [0.0 .. 1.0] inside a bubble's inner circle,
     * normalized against local paper background so shadows never cause false marks.
     */
    private fun sampleBubbleFill(
        gray: IntArray,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        globalWhite: Float
    ): Float {
        val innerR = SheetTemplate.BUBBLE_RADIUS_PX * 0.62f
        val innerR2 = innerR * innerR
        val outerMinR = SheetTemplate.BUBBLE_RADIUS_PX * 1.25f
        val outerMaxR = SheetTemplate.BUBBLE_RADIUS_PX * 1.65f
        val outerMinR2 = outerMinR * outerMinR
        val outerMaxR2 = outerMaxR * outerMaxR

        val icx = cx.roundToInt()
        val icy = cy.roundToInt()
        val pad = outerMaxR.roundToInt() + 1

        var innerSum = 0.0
        var innerCnt = 0
        var bgSum = 0.0
        var bgCnt = 0
        val bgValues = ArrayList<Int>(48)

        for (y in (icy - pad).coerceAtLeast(0)..(icy + pad).coerceAtMost(h - 1)) {
            val dy = y - cy
            val dy2 = dy * dy
            val rowOff = y * w
            for (x in (icx - pad).coerceAtLeast(0)..(icx + pad).coerceAtMost(w - 1)) {
                val dx = x - cx
                val d2 = dx * dx + dy2
                val v = gray[rowOff + x]
                if (d2 <= innerR2) {
                    innerSum += v
                    innerCnt++
                } else if (d2 >= outerMinR2 && d2 <= outerMaxR2) {
                    bgValues.add(v)
                    bgSum += v
                    bgCnt++
                }
            }
        }
        if (innerCnt == 0) return 0f

        // Use upper quartile (bright pixels) around bubble as local paper white
        val localWhite = if (bgValues.size >= 8) {
            bgValues.sort()
            bgValues[(bgValues.size * 0.80).toInt().coerceAtMost(bgValues.lastIndex)].toFloat()
        } else {
            globalWhite
        }.coerceAtLeast(80f)

        val innerMean = (innerSum / innerCnt).toFloat()
        return ((localWhite - innerMean) / localWhite).coerceIn(0f, 1f)
    }

    /**
     * Picks the single marked index from fill scores:
     *   >= 0 -> selected index
     *   -1   -> blank
     *   -2   -> multiple marks / ambiguous
     */
    private fun pickSingleBubble(scores: FloatArray, allowBlank: Boolean): Int {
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

        val minMarkThreshold = 0.24f
        val clearMargin = 0.11f

        if (maxVal < minMarkThreshold) {
            return if (allowBlank) -1 else -1
        }
        // Check double marking (two bubbles strongly shaded)
        if (secondVal >= minMarkThreshold + 0.04f && (maxVal - secondVal) < clearMargin) {
            return -2
        }
        return maxIdx
    }

    // --- Fiducial Marker Detection ---

    private fun findFourCorners(gray: IntArray, w: Int, h: Int): DetectedCorners? {
        val binary = adaptiveThreshold(gray, w, h)
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val candidates = mutableListOf<CandidateMarker>()

        val minSize = (min(w, h) * 0.012f).roundToInt().coerceAtLeast(4)
        val maxSize = (min(w, h) * 0.085f).roundToInt().coerceAtLeast(18)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val idx = rowOff + x
                if (binary[idx] && !visited[idx]) {
                    var head = 0
                    var tail = 0
                    queue[tail++] = idx
                    visited[idx] = true
                    var minX = x
                    var maxX = x
                    var minY = y
                    var maxY = y
                    var sumX = 0L
                    var sumY = 0L
                    var area = 0

                    while (head < tail) {
                        val cur = queue[head++]
                        val cy = cur / w
                        val cx = cur - cy * w
                        area++
                        sumX += cx
                        sumY += cy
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
                        if (aspect in 0.62f..1.60f && fillRatio >= 0.70f) {
                            val cx = sumX.toFloat() / area
                            val cy = sumY.toFloat() / area
                            val squareness = 1f - abs(1f - aspect)
                            val score = fillRatio * squareness * sqrt(area.toFloat())
                            candidates.add(CandidateMarker(cx, cy, bw, bh, area, fillRatio, score))
                        }
                    }
                }
            }
        }

        if (candidates.size < 4) return null

        // Keep strongest markers (our sheet has 8 large markers and 23 smaller ones)
        val sorted = candidates.sortedByDescending { it.area }
        val topPool = sorted.take(20)

        // Pick extreme corner candidates using diagonal projection scores
        val tl = topPool.minByOrNull { (it.cx / w) + (it.cy / h) } ?: return null
        val tr = topPool.maxByOrNull { (it.cx / w) - (it.cy / h) } ?: return null
        val bl = topPool.maxByOrNull { (it.cy / h) - (it.cx / w) } ?: return null
        val br = topPool.maxByOrNull { (it.cx / w) + (it.cy / h) } ?: return null

        // Must be 4 distinct markers
        val distinct = setOf(tl, tr, bl, br)
        if (distinct.size < 4) return null

        // Sanity: TL left of TR, BL left of BR, TL above BL, TR above BR
        if (tr.cx <= tl.cx || br.cx <= bl.cx || bl.cy <= tl.cy || br.cy <= tr.cy) return null

        val avgConfidence = ((tl.fillRatio + tr.fillRatio + bl.fillRatio + br.fillRatio) / 4f)
            .coerceIn(0f, 1f)

        return DetectedCorners(
            topLeft = PointF(tl.cx, tl.cy),
            topRight = PointF(tr.cx, tr.cy),
            bottomLeft = PointF(bl.cx, bl.cy),
            bottomRight = PointF(br.cx, br.cy),
            confidence = avgConfidence
        )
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

    // --- Image Utilities ---

    private fun toGrayscale(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            gray[i] = (r * 77 + g * 150 + b * 29) shr 8
        }
        return gray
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

    /** Integral-image adaptive thresholding (fast O(W*H), robust to shadows). */
    private fun adaptiveThreshold(gray: IntArray, w: Int, h: Int): BooleanArray {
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
        val radius = (min(w, h) * 0.045f).roundToInt().coerceAtLeast(10)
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
                binary[rowOff + x] = gray[rowOff + x] < (mean - 30f) && gray[rowOff + x] < 135
            }
        }
        return binary
    }

    private fun estimatePaperWhite(gray: IntArray): Float {
        val hist = IntArray(256)
        for (i in gray.indices step 4) {
            hist[gray[i].coerceIn(0, 255)]++
        }
        val total = hist.sum()
        val target = (total * 0.85).toInt()
        var acc = 0
        for (v in 255 downTo 0) {
            acc += hist[v]
            if (acc >= total - target) return v.toFloat()
        }
        return 220f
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

    private fun warpGrayscale(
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
                    val p00 = src[iy * sw + ix]
                    val p10 = src[iy * sw + ix + 1]
                    val p01 = src[(iy + 1) * sw + ix]
                    val p11 = src[(iy + 1) * sw + ix + 1]
                    val top = p00 + (p10 - p00) * fx
                    val bot = p01 + (p11 - p01) * fx
                    dst[rowOff + x] = (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
                } else {
                    dst[rowOff + x] = 255
                }
            }
        }
        return dst
    }

    /** Solves 8x8 linear system for projective homography (h22 = 1). */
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

        // Gaussian elimination with partial pivoting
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
