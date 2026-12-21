package at.stefl.quire

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import at.stefl.quire.scan.Point
import at.stefl.quire.scan.Quad
import kotlin.random.Random

/**
 * The pages of the demo mode, drawn in code (spec/screenshots.md): three fictional documents and a
 * photo of one on a wooden table. Never real documents.
 */
object DemoPages {
    /** A4 at 150 dpi. */
    const val WIDTH = 1240
    const val HEIGHT = 1754

    private const val TEAL = 0xFF0F8C7E.toInt()
    private const val INK = 0xFF1C1C1E.toInt()
    private const val GREY = 0xFFB8BCC4.toInt()

    private fun page(draw: Canvas.() -> Unit): Bitmap =
        createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.drawColor(Color.WHITE)
            canvas.draw()
        }

    private fun text(size: Float, bold: Boolean = false, color: Int = INK) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface =
                Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Paragraphs as grey lines, as text looks from afar. */
    private fun Canvas.lines(
        x: Float,
        y: Float,
        count: Int,
        width: Float,
        seed: Int,
        gap: Float = 34f,
    ): Float {
        val random = Random(seed)
        fill.color = GREY
        var top = y
        repeat(count) { i ->
            val w =
                if (i == count - 1) width * (0.35f + random.nextFloat() * 0.3f)
                else width * (0.85f + random.nextFloat() * 0.15f)
            drawRoundRect(RectF(x, top, x + w, top + 12f), 6f, 6f, fill)
            top += gap
        }
        return top
    }

    /** `invoice`: Wien Energie, an address, "Rechnung", a table of 5 lines, a total. */
    fun invoice(): Bitmap = page {
        fill.color = TEAL
        drawRoundRect(RectF(110f, 110f, 210f, 210f), 18f, 18f, fill)
        drawText("Wien Energie", 240f, 192f, text(72f, bold = true))
        val small = text(26f, color = 0xFF6E6E73.toInt())
        drawText("Kundenservice · Postfach 1 · 1000 Wien", 110f, 262f, small)
        val address = text(30f)
        listOf("Anna Beispiel", "Musterweg 12/3", "1234 Beispielstadt").forEachIndexed { i, line ->
            drawText(line, 110f, 380f + i * 42f, address)
        }
        drawText(
            "21. Dezember 2026",
            WIDTH - 110f - text(28f).measureText("21. Dezember 2026"),
            380f,
            text(28f),
        )
        drawText("Rechnung", 110f, 620f, text(56f, bold = true))
        drawText("Rechnungsnummer 2026-004711 · Kundennummer 900123", 110f, 672f, small)
        fill.color = 0xFFF2F2F4.toInt()
        drawRect(110f, 730f, WIDTH - 110f, 790f, fill)
        val head = text(28f, bold = true)
        drawText("Leistung", 130f, 770f, head)
        drawText("Betrag", WIDTH - 130f - head.measureText("Betrag"), 770f, head)
        val rows =
            listOf(
                "Energie Strom, 01.01.–31.12." to "512,40 €",
                "Netznutzung" to "238,15 €",
                "Messleistung" to "28,80 €",
                "Abgaben und Steuern" to "96,32 €",
                "Gutschrift Teilbeträge" to "−720,00 €",
            )
        val row = text(28f)
        fill.color = 0xFFE5E5EA.toInt()
        rows.forEachIndexed { i, (name, amount) ->
            val y = 850f + i * 64f
            drawText(name, 130f, y, row)
            drawText(amount, WIDTH - 130f - row.measureText(amount), y, row)
            drawRect(110f, y + 22f, WIDTH - 110f, y + 24f, fill)
        }
        val total = text(34f, bold = true)
        drawText("Summe", 130f, 1210f, total)
        drawText("155,67 €", WIDTH - 130f - total.measureText("155,67 €"), 1210f, total)
        lines(110f, 1330f, 4, WIDTH - 220f, seed = 1)
        lines(110f, 1560f, 2, 520f, seed = 2)
    }

    /** `letter`: a crest, "Finanzamt Österreich", "Bescheid", paragraphs as grey lines. */
    fun letter(): Bitmap = page {
        val crest =
            Path().apply {
                moveTo(110f, 110f)
                lineTo(200f, 110f)
                lineTo(200f, 170f)
                quadTo(200f, 215f, 155f, 232f)
                quadTo(110f, 215f, 110f, 170f)
                close()
            }
        fill.color = 0xFFC8102E.toInt()
        drawPath(crest, fill)
        fill.color = Color.WHITE
        drawRect(110f, 150f, 200f, 172f, fill)
        drawText("Finanzamt Österreich", 230f, 172f, text(52f, bold = true))
        drawText("Dienststelle Beispielstadt", 230f, 216f, text(28f, color = 0xFF6E6E73.toInt()))
        listOf("Anna Beispiel", "Musterweg 12/3", "1234 Beispielstadt").forEachIndexed { i, line ->
            drawText(line, 110f, 380f + i * 42f, text(30f))
        }
        drawText("Bescheid", 110f, 620f, text(56f, bold = true))
        drawText("über die Einkommensteuer 2025", 110f, 672f, text(30f))
        var y = lines(110f, 760f, 6, WIDTH - 220f, seed = 3)
        y = lines(110f, y + 40f, 5, WIDTH - 220f, seed = 4)
        lines(110f, y + 40f, 7, WIDTH - 220f, seed = 5)
    }

    /** `table`: a contract page, "Mietvertrag", numbered paragraphs as lines. */
    fun table(): Bitmap = page {
        drawText("Mietvertrag", 110f, 220f, text(64f, bold = true))
        drawText(
            "über eine Wohnung in Beispielstadt",
            110f,
            276f,
            text(30f, color = 0xFF6E6E73.toInt()),
        )
        var y = 380f
        for (n in 1..6) {
            drawText("§ $n", 110f, y + 10f, text(30f, bold = true))
            y = lines(190f, y - 8f, 3 + n % 3, WIDTH - 300f, seed = 10 + n) + 36f
        }
    }

    /** `photo`: [page] slightly turned and in perspective on a wooden table, with a soft shadow. */
    fun photo(page: Bitmap, corners: Quad = PHOTO_QUAD): Bitmap {
        val width = 1500
        val height = 2000
        val photo = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(photo)
        wood(canvas, width, height)
        val points = corners.points.flatMap { listOf(it.x * width, it.y * height) }.toFloatArray()
        val shadow =
            Path().apply {
                moveTo(points[0] + 18, points[1] + 30)
                for (i in 1 until 4) lineTo(points[i * 2] + 18, points[i * 2 + 1] + 30)
                close()
            }
        canvas.drawPath(
            shadow,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x88000000.toInt()
                maskFilter = BlurMaskFilter(36f, BlurMaskFilter.Blur.NORMAL)
            },
        )
        val matrix = Matrix()
        val source =
            floatArrayOf(
                0f,
                0f,
                page.width.toFloat(),
                0f,
                page.width.toFloat(),
                page.height.toFloat(),
                0f,
                page.height.toFloat(),
            )
        matrix.setPolyToPoly(source, 0, points, 0, 4)
        canvas.drawBitmap(page, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        // The light of a room: a little darker at the bottom.
        canvas.drawRect(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            Paint().apply {
                shader =
                    LinearGradient(
                        0f,
                        0f,
                        0f,
                        height.toFloat(),
                        0x00000000,
                        0x33000000,
                        Shader.TileMode.CLAMP,
                    )
            },
        )
        return photo
    }

    /** Where the page is in [photo]: slightly turned, in perspective. */
    val PHOTO_QUAD =
        Quad(Point(0.17f, 0.12f), Point(0.84f, 0.15f), Point(0.88f, 0.86f), Point(0.12f, 0.89f))

    /** A warm brown gradient with grain lines. */
    private fun wood(canvas: Canvas, width: Int, height: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader =
            LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                0xFF8A5A3B.toInt(),
                0xFF5E3A22.toInt(),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        val random = Random(7)
        repeat(70) {
            paint.color = if (random.nextBoolean()) 0x22000000 else 0x18FFFFFF
            paint.strokeWidth = 2f + random.nextFloat() * 5f
            val y = random.nextFloat() * height
            val path =
                Path().apply {
                    moveTo(-20f, y)
                    cubicTo(
                        width * 0.3f,
                        y + random.nextFloat() * 60 - 30,
                        width * 0.7f,
                        y + random.nextFloat() * 60 - 30,
                        width + 20f,
                        y + random.nextFloat() * 40 - 20,
                    )
                }
            canvas.drawPath(path, paint)
        }
    }

    /** A photo with no page in it: a landscape (it is "Kept as is"). */
    fun landscape(): Bitmap {
        val width = 1500
        val height = 2000
        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader =
            LinearGradient(
                0f,
                0f,
                0f,
                height * 0.7f,
                0xFF8EC3E8.toInt(),
                0xFFCFE6F5.toInt(),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.color = 0xFFF6D365.toInt()
        canvas.drawCircle(width * 0.7f, height * 0.3f, 150f, paint)
        paint.color = 0xFF5C9E5A.toInt()
        canvas.drawPath(
            Path().apply {
                moveTo(0f, height * 0.75f)
                lineTo(width * 0.35f, height * 0.5f)
                lineTo(width * 0.6f, height * 0.68f)
                lineTo(width * 0.8f, height * 0.55f)
                lineTo(width.toFloat(), height * 0.7f)
                lineTo(width.toFloat(), height.toFloat())
                lineTo(0f, height.toFloat())
                close()
            },
            paint,
        )
        paint.color = 0xFF3F7D45.toInt()
        canvas.drawRect(0f, height * 0.85f, width.toFloat(), height.toFloat(), paint)
        return bitmap
    }
}
