package at.stefl.quire

/**
 * A line of text that OCR found on a page. The box is in fractions of the page (0..1), measured
 * from the top left corner of the page as it is shown (after its rotation).
 */
data class TextLine(
    val text: String,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)
