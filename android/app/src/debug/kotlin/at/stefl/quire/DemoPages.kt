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

    /** `invoice`: Brightline Energy, an address, "Invoice", a table of 5 lines, a total. */
    fun invoice(): Bitmap = page {
        // No logo beside the name: the text reader would take it as part of the name's line.
        drawText("Brightline Energy", 110f, 192f, text(72f, bold = true))
        drawText("Invoice", 110f, 300f, text(60f, bold = true))
        val small = text(26f, color = 0xFF6E6E73.toInt())
        val address = text(30f)
        listOf("Alex Morgan", "12 Maple Lane", "Riverton").forEachIndexed { i, line ->
            drawText(line, 110f, 420f + i * 42f, address)
        }
        listOf("Brightline Energy", "Customer service", "help@brightline.example").forEachIndexed {
            i,
            line ->
            drawText(line, WIDTH - 110f - small.measureText(line), 420f + i * 36f, small)
        }
        drawText("Invoice no. 2026-118 · 2026-12-21", 110f, 672f, small)
        fill.color = 0xFFF2F2F4.toInt()
        drawRect(110f, 730f, WIDTH - 110f, 790f, fill)
        val head = text(28f, bold = true)
        drawText("Item", 130f, 770f, head)
        drawText("Amount", WIDTH - 130f - head.measureText("Amount"), 770f, head)
        val rows =
            listOf(
                "Standing charge, 12 months" to "41.88",
                "Electricity, 2140 kWh" to "96.30",
                "Network, 2140 kWh" to "31.46",
                "Metering, 12 months" to "3.21",
                "Green energy, 12 months" to "14.57",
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
        drawText("Total", 130f, 1210f, total)
        drawText("187.42", WIDTH - 130f - total.measureText("187.42"), 1210f, total)
        drawText("Please pay by 2027-01-10.", 110f, 1290f, small)
        lines(110f, 1360f, 4, WIDTH - 220f, seed = 1)
        lines(110f, 1560f, 2, 520f, seed = 2)
    }

    /** `letter`: a mark, "Copperleaf Insurance", "Policy Renewal", paragraphs as grey lines. */
    fun letter(): Bitmap = page {
        fill.color = 0xFFB87345.toInt()
        drawCircle(158f, 158f, 48f, fill)
        val leaf =
            Path().apply {
                moveTo(134f, 182f)
                quadTo(132f, 132f, 182f, 134f)
                quadTo(184f, 184f, 134f, 182f)
                close()
            }
        fill.color = Color.WHITE
        drawPath(leaf, fill)
        drawText("Copperleaf Insurance", 230f, 172f, text(52f, bold = true))
        drawText("Home and contents", 230f, 216f, text(28f, color = 0xFF6E6E73.toInt()))
        listOf("Alex Morgan", "12 Maple Lane", "Riverton").forEachIndexed { i, line ->
            drawText(line, 110f, 380f + i * 42f, text(30f))
        }
        drawText("Policy Renewal", 110f, 620f, text(56f, bold = true))
        drawText("Your cover for the year 2027", 110f, 672f, text(30f))
        var y = lines(110f, 760f, 6, WIDTH - 220f, seed = 3)
        y = lines(110f, y + 40f, 5, WIDTH - 220f, seed = 4)
        lines(110f, y + 40f, 7, WIDTH - 220f, seed = 5)
    }

    /** `table`: a contract page, "Lease Agreement", numbered paragraphs as lines. */
    fun table(): Bitmap = page {
        drawText("Lease Agreement", 110f, 220f, text(64f, bold = true))
        drawText(
            "between the parties named below",
            110f,
            276f,
            text(30f, color = 0xFF6E6E73.toInt()),
        )
        var y = 380f
        for (n in 1..6) {
            drawText("$n.", 110f, y + 10f, text(30f, bold = true))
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
