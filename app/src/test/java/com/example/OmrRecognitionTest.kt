package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.omr.OmrEngine
import com.example.omr.SheetTemplate
import com.example.omr.SheetTemplateType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.hypot
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OmrRecognitionTest {

    private fun loadDrawablePixels(fileName: String): Pair<BufferedImage, IntArray> {
        val candidates = listOf(
            File("src/main/res/drawable/$fileName"),
            File("app/src/main/res/drawable/$fileName")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not find drawable $fileName from ${File(".").absolutePath}")
        val img = ImageIO.read(file) ?: error("Failed to decode $file")
        val w = img.width
        val h = img.height
        val pixels = IntArray(w * h)
        img.getRGB(0, 0, w, h, pixels, 0, w)
        return img to pixels
    }

    private fun toBitmap(pixels: IntArray, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    private fun rotate180(pixels: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            out[i] = pixels[pixels.size - 1 - i]
        }
        return out
    }

    private fun applyUnevenLighting(pixels: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(pixels.size)
        for (y in 0 until h) {
            val fy = y.toFloat() / h
            for (x in 0 until w) {
                val fx = x.toFloat() / w
                // Simulate diagonal shadow + slight dimness
                val shade = (0.72f + 0.28f * (1f - 0.65f * fx - 0.35f * fy)).coerceIn(0.55f, 1f)
                val c = pixels[y * w + x]
                val r = (((c ushr 16) and 0xFF) * shade).roundToInt().coerceIn(0, 255)
                val g = (((c ushr 8) and 0xFF) * shade).roundToInt().coerceIn(0, 255)
                val b = ((c and 0xFF) * shade).roundToInt().coerceIn(0, 255)
                out[y * w + x] = Color.rgb(r, g, b)
            }
        }
        return out
    }

    private fun drawableNameFor(type: SheetTemplateType): String = when (type) {
        SheetTemplateType.BGD_COLOR -> "preview_bgd_color.png"
        SheetTemplateType.BGD_BW -> "preview_bgd_bw.png"
        SheetTemplateType.QM2025_COLOR -> "preview_qm2025.png"
    }

    @Test
    fun `all 3 blank templates are recognized with zero false positives`() {
        SheetTemplateType.entries.forEach { type ->
            val (img, pixels) = loadDrawablePixels(drawableNameFor(type))
            val bmp = toBitmap(pixels, img.width, img.height)
            val result = OmrEngine.processSheet(bmp, type)

            assertTrue(
                "Expected $type to be recognized, error=${result.errorMessage}",
                result.success
            )
            assertNotNull("Expected decoded data for $type", result.data)
            val data = result.data!!
            val p1Filled = data.p1.count { it.isNotEmpty() }
            val p2Filled = data.p2.count { it.isNotEmpty() }
            val p3Filled = data.p3.count { it.isNotEmpty() }
            assertEquals("False positives in P.I for $type: ${data.p1}", 0, p1Filled)
            assertEquals("False positives in P.II for $type: ${data.p2}", 0, p2Filled)
            assertEquals("False positives in P.III for $type: ${data.p3}", 0, p3Filled)
            assertTrue("Expected empty SBD on blank $type, got '${data.studentCode}'", data.studentCode.isEmpty())
            assertTrue("Expected empty exam code on blank $type, got '${data.examCode}'", data.examCode.isEmpty())
            println("OK blank $type conf=${result.corners?.confidence} w=${img.width} h=${img.height}")
        }
    }

    @Test
    fun `all 3 templates survive 180 degree rotation`() {
        SheetTemplateType.entries.forEach { type ->
            val (img, pixels) = loadDrawablePixels(drawableNameFor(type))
            val rotated = rotate180(pixels, img.width, img.height)
            val bmp = toBitmap(rotated, img.width, img.height)
            val result = OmrEngine.processSheet(bmp, type)
            assertTrue(
                "Expected rotated $type to be recognized, error=${result.errorMessage}",
                result.success
            )
            val data = result.data!!
            assertEquals("False positives in rotated P.I for $type: ${data.p1}", 0, data.p1.count { it.isNotEmpty() })
            assertEquals("False positives in rotated P.II for $type: ${data.p2}", 0, data.p2.count { it.isNotEmpty() })
            assertEquals("False positives in rotated P.III for $type: ${data.p3}", 0, data.p3.count { it.isNotEmpty() })
            println("OK rotated180 $type conf=${result.corners?.confidence}")
        }
    }

    @Test
    fun `all 3 templates survive uneven shadow lighting`() {
        SheetTemplateType.entries.forEach { type ->
            val (img, pixels) = loadDrawablePixels(drawableNameFor(type))
            val shaded = applyUnevenLighting(pixels, img.width, img.height)
            val bmp = toBitmap(shaded, img.width, img.height)
            val result = OmrEngine.processSheet(bmp, type)
            assertTrue(
                "Expected shaded $type to be recognized, error=${result.errorMessage}",
                result.success
            )
            val data = result.data!!
            assertEquals("False positives in shaded P.I for $type: ${data.p1}", 0, data.p1.count { it.isNotEmpty() })
            assertEquals("False positives in shaded P.II for $type: ${data.p2}", 0, data.p2.count { it.isNotEmpty() })
            assertEquals("False positives in shaded P.III for $type: ${data.p3}", 0, data.p3.count { it.isNotEmpty() })
            println("OK shaded $type conf=${result.corners?.confidence}")
        }
    }

    @Test
    fun `fast corner detection works for all 3 templates`() {
        SheetTemplateType.entries.forEach { type ->
            val (img, pixels) = loadDrawablePixels(drawableNameFor(type))
            val bmp = toBitmap(pixels, img.width, img.height)
            val corners = OmrEngine.detectCornersFast(bmp, type)
            assertNotNull("Expected fast corners for $type", corners)
            assertTrue(
                "Expected decent confidence for $type, got ${corners!!.confidence}",
                corners.confidence >= 0.60f
            )
            println("OK detectCornersFast $type conf=${corners.confidence}")
        }
    }

    @Test
    fun `synthetic filled bubbles decode accurately across all 3 templates`() {
        SheetTemplateType.entries.forEach { type ->
            val (img, rawPixels) = loadDrawablePixels(drawableNameFor(type))
            val pixels = rawPixels.copyOf()
            val w = img.width
            val h = img.height
            val baseBmp = toBitmap(pixels, w, h)
            val baseOut = OmrEngine.processSheet(baseBmp, type)
            assertTrue("Base detection failed for $type", baseOut.success)
            val c = baseOut.corners!!
            val spec = SheetTemplate.specFor(type)

            // Map canonical (u, v) to image (x, y) via bilinear approximation from detected corners
            fun fillBubble(u: Float, v: Float, radiusFrac: Float = 0.0085f) {
                val topX = c.topLeft.x * w + (c.topRight.x - c.topLeft.x) * w * u
                val topY = c.topLeft.y * h + (c.topRight.y - c.topLeft.y) * h * u
                val botX = c.bottomLeft.x * w + (c.bottomRight.x - c.bottomLeft.x) * w * u
                val botY = c.bottomLeft.y * h + (c.bottomRight.y - c.bottomLeft.y) * h * u
                val cx = topX + (botX - topX) * v
                val cy = topY + (botY - topY) * v
                val rPx = (w * radiusFrac).roundToInt().coerceAtLeast(5)
                for (dy in -rPx..rPx) {
                    val py = cy.roundToInt() + dy
                    if (py !in 0 until h) continue
                    for (dx in -rPx..rPx) {
                        val px = cx.roundToInt() + dx
                        if (px !in 0 until w) continue
                        if (hypot(dx.toDouble(), dy.toDouble()) <= rPx) {
                            pixels[py * w + px] = Color.rgb(35, 35, 40) // dark graphite pencil
                        }
                    }
                }
            }

            // Fill SBD: 01234567
            val expectedSbd = "01234567"
            expectedSbd.forEachIndexed { col, ch ->
                fillBubble(spec.sbdCols[col], spec.headerRows[ch - '0'])
            }

            // Fill Mã đề: 0429
            val expectedCode = "0429"
            expectedCode.forEachIndexed { col, ch ->
                fillBubble(spec.examCodeCols[col], spec.headerRows[ch - '0'])
            }

            // Fill P.I: Q1=A, Q2=C, Q15=B, Q40=D
            val p1Expect = mapOf(0 to 0, 1 to 2, 14 to 1, 39 to 3)
            p1Expect.forEach { (q, opt) ->
                val bp = spec.part1Bubble(q, opt)
                fillBubble(bp.u, bp.v)
            }

            // Fill P.II: Q1a=Đ, Q1b=S, Q8d=Đ
            listOf(Triple(0, 0, true), Triple(0, 1, false), Triple(7, 3, true)).forEach { (q, sub, isTrue) ->
                val bp = spec.part2Bubble(q, sub, isTrue)
                fillBubble(bp.u, bp.v)
            }

            // Fill P.III: Q1 = -1,5 -> col0='-', col1='1', col2=',', col3='5'
            val q1Cols = spec.part3BlocksU[0]
            fillBubble(q1Cols[0], spec.part3RowsV[0]) // '-'
            fillBubble(q1Cols[1], spec.part3RowsV[3]) // '1'
            fillBubble(q1Cols[2], spec.part3RowsV[1]) // ','
            fillBubble(q1Cols[3], spec.part3RowsV[7]) // '5'

            val filledBmp = toBitmap(pixels, w, h)
            val result = OmrEngine.processSheet(filledBmp, type)
            assertTrue("Filled sheet recognition failed for $type", result.success)
            val data = result.data!!

            assertEquals("SBD mismatch for $type", expectedSbd, data.studentCode)
            assertEquals("Exam code mismatch for $type", expectedCode, data.examCode)
            assertEquals("P.I Q1 mismatch for $type", "A", data.p1[0])
            assertEquals("P.I Q2 mismatch for $type", "C", data.p1[1])
            assertEquals("P.I Q15 mismatch for $type", "B", data.p1[14])
            assertEquals("P.I Q40 mismatch for $type", "D", data.p1[39])
            assertEquals("P.II Q1a mismatch for $type", "Đ", data.p2[0])
            assertEquals("P.II Q1b mismatch for $type", "S", data.p2[1])
            assertEquals("P.II Q8d mismatch for $type", "Đ", data.p2[31])
            assertEquals("P.III Q1 mismatch for $type", "-1,5", data.p3[0])
            println("OK filled decode $type sbd=${data.studentCode} code=${data.examCode} p3[0]=${data.p3[0]}")
        }
    }

    @Test
    fun `renderAnnotatedOverlay creates mutable bitmap and draws cleanly for all 3 templates`() {
        val config = com.example.omr.ScoringEngine.ExamConfig(
            p1Count = 40,
            p1Point = 0.25,
            p2Count = 8,
            p2MaxPoint = 1.0,
            p2Progressive = true,
            p3Count = 6,
            p3Point = 0.5
        )
        SheetTemplateType.entries.forEach { type ->
            val (img, pixels) = loadDrawablePixels(drawableNameFor(type))
            val bmp = toBitmap(pixels, img.width, img.height)
            val out = OmrEngine.processSheet(bmp, type)
            assertTrue("Process failed for $type", out.success)
            val argb = out.canonicalArgb!!
            val data = out.data!!
            val key = com.example.omr.ScoringEngine.AnswerKeyData(
                examCode = "0101",
                p1 = List(40) { "A" },
                p2 = List(32) { "Đ" },
                p3 = List(6) { "1,5" }
            )
            val graded = com.example.omr.ScoringEngine.grade(config, key, data)
            val overlay = OmrEngine.renderAnnotatedOverlay(
                canonicalArgb = argb,
                cw = out.canonicalWidth,
                ch = out.canonicalHeight,
                templateType = type,
                graded = graded,
                studentCode = "01234567",
                examCode = "0101",
                config = config
            )
            assertTrue("Expected mutable overlay bitmap for $type", overlay.isMutable)
            assertEquals(out.canonicalWidth, overlay.width)
            assertEquals(out.canonicalHeight, overlay.height)
            println("OK overlay $type ${overlay.width}x${overlay.height}")
        }
    }
}
