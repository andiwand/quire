package at.stefl.quire.scan

/**
 * The look Auto (spec/looks.md): Colour, Grey or B&W for a page by what is on it, from the small
 * evened copy of the page (the one [PaperLight] looks at, divided and levelled). Pure Kotlin; the
 * iOS app does the same with the same numbers.
 */
object AutoLook {
    /** A pixel is coloured when max(r, g, b) − min(r, g, b) is above this. */
    const val COLOURED = 0.15f

    /** Colour when more than this share of the pixels is coloured. */
    const val COLOURED_SHARE = 0.002f

    /** A pixel is mid-grey when its grey is between these. */
    const val GREY_LOW = 0.25f
    const val GREY_HIGH = 0.75f

    /**
     * B&W when less than this share of the pixels is mid-grey with its 8 neighbours: the soft edges
     * of letters at this size are mid-grey too, but they border paper or ink.
     */
    const val GREY_SHARE = 0.01f

    /**
     * What is on a page: the share of its pixels that are coloured and that are mid-grey; [flat]
     * counts only mid-grey pixels whose 8 neighbours are mid-grey too.
     */
    data class Shares(val coloured: Float, val grey: Float, val flat: Float = grey)

    /** The look for a page of [width] × [height] pixels, [rgb] three floats (0..1) each. */
    fun of(rgb: FloatArray, width: Int, height: Int): Look = pick(shares(rgb, width, height))

    fun pick(shares: Shares): Look =
        when {
            shares.coloured > COLOURED_SHARE -> Look.COLOUR
            shares.flat < GREY_SHARE -> Look.BW
            else -> Look.GREY
        }

    /** The shares of the page made even by its [PaperLight]. */
    fun shares(rgb: FloatArray, width: Int, height: Int): Shares {
        val light = PaperLight.of(rgb, width, height)
        var coloured = 0
        var grey = 0
        val value = FloatArray(3)
        val mid = BooleanArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            val i = (y * width + x) * 3
            val fx = (x + 0.5f) / width
            val fy = (y + 0.5f) / height
            for (k in 0 until 3) value[k] = light.even(rgb[i + k], fx, fy, k)
            val max = maxOf(value[0], value[1], value[2])
            val min = minOf(value[0], value[1], value[2])
            if (max - min > COLOURED) coloured++
            val g = 0.299f * value[0] + 0.587f * value[1] + 0.114f * value[2]
            if (g in GREY_LOW..GREY_HIGH) {
                grey++
                mid[y * width + x] = true
            }
        }
        var flat = 0
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            var all = true
            for (dy in -1..1) for (dx in -1..1) if (!mid[(y + dy) * width + x + dx]) all = false
            if (all) flat++
        }
        val n = (width * height).toFloat()
        return Shares(coloured / n, grey / n, flat / n)
    }
}
