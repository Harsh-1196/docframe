package com.docframe.gallery.data.demo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import com.docframe.gallery.data.local.db.PhotoEntity
import com.docframe.gallery.domain.model.PhotoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Generates crisp, high-resolution sample document photos strictly on-device inside
 * `filesDir/demo_photos/` so Play Store reviewers and first-time users can explore
 * the gallery, viewer, multi-select, share sheet, and MediaStore save flow instantly.
 */
class DemoPhotoManager(private val context: Context) {

    companion object {
        const val DEMO_DIR_NAME = "demo_photos"
        private const val WIDTH = 1600
        private const val HEIGHT = 1200
    }

    private data class SampleSpec(
        val id: String,
        val fileName: String,
        val title: String,
        val subtitle: String,
        val startColor: Int,
        val endColor: Int,
        val accentColor: Int,
        val style: Int,
        val ageOffsetMinutes: Long
    )

    private val samples = listOf(
        SampleSpec(
            id = "demo_blueprint_01",
            fileName = "DOC_Blueprint_Studio_Plan.jpg",
            title = "Studio Floor Plan",
            subtitle = "Architectural Draft • 1600×1200",
            startColor = Color.rgb(22, 46, 84),
            endColor = Color.rgb(41, 79, 130),
            accentColor = Color.rgb(189, 217, 255),
            style = 0,
            ageOffsetMinutes = 5
        ),
        SampleSpec(
            id = "demo_sunset_02",
            fileName = "DOC_Sunset_Ridge_Raw.jpg",
            title = "Sunset Ridge",
            subtitle = "Full-Res Landscape • Uncompressed",
            startColor = Color.rgb(232, 114, 72),
            endColor = Color.rgb(58, 41, 84),
            accentColor = Color.rgb(252, 216, 138),
            style = 1,
            ageOffsetMinutes = 28
        ),
        SampleSpec(
            id = "demo_botanical_03",
            fileName = "DOC_Botanical_Field_Study.jpg",
            title = "Botanical Study",
            subtitle = "Macro Document Photo • High Detail",
            startColor = Color.rgb(241, 245, 236),
            endColor = Color.rgb(210, 226, 200),
            accentColor = Color.rgb(44, 98, 69),
            style = 2,
            ageOffsetMinutes = 95
        ),
        SampleSpec(
            id = "demo_coffee_04",
            fileName = "DOC_Coffee_Journal_Note.jpg",
            title = "Morning Roast Notes",
            subtitle = "Editorial Card • Pour Over Log",
            startColor = Color.rgb(246, 235, 219),
            endColor = Color.rgb(226, 202, 173),
            accentColor = Color.rgb(92, 57, 36),
            style = 3,
            ageOffsetMinutes = 240
        ),
        SampleSpec(
            id = "demo_urban_05",
            fileName = "DOC_Urban_Nightscape.jpg",
            title = "Harbor Nightscape",
            subtitle = "Low-Light Frame • Original Quality",
            startColor = Color.rgb(18, 23, 41),
            endColor = Color.rgb(45, 62, 102),
            accentColor = Color.rgb(244, 189, 98),
            style = 4,
            ageOffsetMinutes = 610
        ),
        SampleSpec(
            id = "demo_receipt_06",
            fileName = "DOC_Studio_Equipment_Receipt.jpg",
            title = "Equipment Invoice",
            subtitle = "Clean Scan • Demo Sample",
            startColor = Color.rgb(250, 250, 252),
            endColor = Color.rgb(233, 237, 245),
            accentColor = Color.rgb(27, 42, 74),
            style = 5,
            ageOffsetMinutes = 1440
        )
    )

    val demoDirectory: File
        get() = File(context.filesDir, DEMO_DIR_NAME)

    suspend fun ensureDemoPhotos(): List<PhotoEntity> = withContext(Dispatchers.IO) {
        val dir = demoDirectory
        if (!dir.exists()) dir.mkdirs()

        val now = System.currentTimeMillis()
        samples.map { spec ->
            val target = File(dir, spec.fileName)
            if (!target.exists() || target.length() == 0L) {
                renderSampleJpeg(spec, target)
            }
            val timestamp = target.lastModified().takeIf { it > 0L }
                ?: (now - spec.ageOffsetMinutes * 60_000L)
            PhotoEntity(
                source = PhotoSource.DEMO.name,
                documentId = spec.id,
                documentUri = Uri.fromFile(target).toString(),
                displayName = spec.fileName,
                mimeType = "image/jpeg",
                lastModified = timestamp,
                sizeBytes = target.length(),
                supportsThumbnail = false
            )
        }
    }

    suspend fun clearDemoFiles() = withContext(Dispatchers.IO) {
        val dir = demoDirectory
        if (dir.exists()) {
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun renderSampleJpeg(spec: SampleSpec, outputFile: File) {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                    spec.startColor, spec.endColor,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

            val artworkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            when (spec.style) {
                0 -> drawBlueprintArt(canvas, artworkPaint, spec.accentColor)
                1 -> drawSunsetArt(canvas, artworkPaint, spec.accentColor)
                2 -> drawBotanicalArt(canvas, artworkPaint, spec.accentColor)
                3 -> drawCoffeeArt(canvas, artworkPaint, spec.accentColor)
                4 -> drawCityArt(canvas, artworkPaint, spec.accentColor)
                else -> drawReceiptArt(canvas, artworkPaint, spec.accentColor)
            }

            // Crisp editorial caption footer
            val isLightBg = spec.style in setOf(2, 3, 5)
            val footerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLightBg) Color.argb(215, 255, 255, 255) else Color.argb(165, 10, 14, 24)
            }
            canvas.drawRoundRect(
                RectF(72f, HEIGHT - 220f, WIDTH - 72f, HEIGHT - 72f),
                28f, 28f, footerBg
            )

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLightBg) Color.rgb(24, 32, 48) else Color.WHITE
                textSize = 54f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLightBg) Color.rgb(86, 98, 120) else Color.argb(210, 224, 232, 248)
                textSize = 30f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = spec.accentColor
            }
            canvas.drawCircle(130f, HEIGHT - 146f, 16f, badgePaint)
            canvas.drawText(spec.title, 170f, HEIGHT - 150f, titlePaint)
            canvas.drawText(spec.subtitle, 170f, HEIGHT - 104f, subPaint)

            FileOutputStream(outputFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                fos.flush()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawBlueprintArt(canvas: Canvas, paint: Paint, accent: Int) {
        paint.style = Paint.Style.STROKE
        paint.color = Color.argb(45, 255, 255, 255)
        paint.strokeWidth = 2f
        for (x in 0..WIDTH step 80) canvas.drawLine(x.toFloat(), 0f, x.toFloat(), HEIGHT.toFloat(), paint)
        for (y in 0..HEIGHT step 80) canvas.drawLine(0f, y.toFloat(), WIDTH.toFloat(), y.toFloat(), paint)

        paint.color = accent
        paint.strokeWidth = 6f
        canvas.drawRect(220f, 160f, 1380f, 880f, paint)
        canvas.drawRect(220f, 160f, 760f, 560f, paint)
        canvas.drawRect(760f, 160f, 1380f, 480f, paint)
        canvas.drawRect(980f, 480f, 1380f, 880f, paint)
        canvas.drawCircle(520f, 720f, 95f, paint)
    }

    private fun drawSunsetArt(canvas: Canvas, paint: Paint, accent: Int) {
        paint.style = Paint.Style.FILL
        paint.color = accent
        canvas.drawCircle(WIDTH * 0.65f, 420f, 165f, paint)

        val ridge1 = Path().apply {
            moveTo(0f, 900f); lineTo(340f, 560f); lineTo(690f, 780f)
            lineTo(1080f, 490f); lineTo(1600f, 760f); lineTo(1600f, 1200f); lineTo(0f, 1200f); close()
        }
        paint.color = Color.rgb(66, 39, 74)
        canvas.drawPath(ridge1, paint)

        val ridge2 = Path().apply {
            moveTo(0f, 1020f); lineTo(420f, 720f); lineTo(880f, 940f)
            lineTo(1260f, 670f); lineTo(1600f, 890f); lineTo(1600f, 1200f); lineTo(0f, 1200f); close()
        }
        paint.color = Color.rgb(34, 24, 48)
        canvas.drawPath(ridge2, paint)
    }

    private fun drawBotanicalArt(canvas: Canvas, paint: Paint, accent: Int) {
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(40, 44, 98, 69)
        canvas.drawCircle(800f, 490f, 360f, paint)

        paint.color = accent
        val leaf = Path().apply {
            moveTo(800f, 160f)
            cubicTo(1160f, 320f, 1140f, 720f, 800f, 870f)
            cubicTo(460f, 720f, 440f, 320f, 800f, 160f)
            close()
        }
        canvas.drawPath(leaf, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 10f
        paint.color = Color.rgb(225, 238, 218)
        canvas.drawLine(800f, 220f, 800f, 840f, paint)
        for (i in 0..4) {
            val y = 340f + i * 95f
            canvas.drawLine(800f, y, 960f - i * 18f, y - 65f, paint)
            canvas.drawLine(800f, y + 20f, 640f + i * 18f, y - 45f, paint)
        }
    }

    private fun drawCoffeeArt(canvas: Canvas, paint: Paint, accent: Int) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(800f, 520f, 290f, paint)
        paint.color = accent
        canvas.drawCircle(800f, 520f, 220f, paint)
        paint.color = Color.rgb(219, 184, 146)
        canvas.drawOval(RectF(680f, 440f, 920f, 600f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 28f
        paint.color = Color.WHITE
        canvas.drawArc(RectF(1010f, 440f, 1190f, 610f), -90f, 180f, false, paint)
    }

    private fun drawCityArt(canvas: Canvas, paint: Paint, accent: Int) {
        paint.style = Paint.Style.FILL
        val heights = listOf(420, 620, 360, 740, 520, 820, 480, 690, 440, 600)
        val barW = WIDTH / heights.size
        heights.forEachIndexed { i, h ->
            val left = (i * barW + 14).toFloat()
            val right = ((i + 1) * barW - 14).toFloat()
            val top = (960 - h).toFloat()
            paint.color = Color.rgb(14 + i * 2, 22 + i * 2, 42 + i * 3)
            canvas.drawRect(left, top, right, 1020f, paint)

            paint.color = Color.argb(200, Color.red(accent), Color.green(accent), Color.blue(accent))
            var wy = top + 36f
            while (wy < 920f) {
                var wx = left + 22f
                while (wx < right - 26f) {
                    if (((wx.toInt() + wy.toInt() + i) % 3) != 0) {
                        canvas.drawRect(wx, wy, wx + 18f, wy + 24f, paint)
                    }
                    wx += 38f
                }
                wy += 48f
            }
        }
    }

    private fun drawReceiptArt(canvas: Canvas, paint: Paint, accent: Int) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawRoundRect(RectF(420f, 110f, 1180f, 920f), 24f, 24f, paint)

        paint.color = accent
        canvas.drawRoundRect(RectF(480f, 180f, 920f, 228f), 12f, 12f, paint)

        paint.color = Color.rgb(208, 215, 228)
        for (i in 0..7) {
            val y = 300f + i * 68f
            canvas.drawRoundRect(RectF(480f, y, 920f - (i % 3) * 80f, y + 26f), 8f, 8f, paint)
            canvas.drawRoundRect(RectF(990f, y, 1120f, y + 26f), 8f, 8f, paint)
        }
        paint.color = Color.rgb(24, 32, 48)
        canvas.drawRoundRect(RectF(480f, 845f, 1120f, 868f), 8f, 8f, paint)
    }
}
