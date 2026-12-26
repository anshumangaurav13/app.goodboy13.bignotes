package app.goodboy13.bignotes.core.model

enum class PaperColor(
    val id: String,
    val displayName: String,
    val colorHex: Long,
    val r: Float,
    val g: Float,
    val b: Float,
    val a: Float = 1.0f,
    val isDark: Boolean = false
) {
    WHITE(
        id = "white",
        displayName = "Alabaster Stone",
        colorHex = 0xFFFAF9F6,
        r = 0.98039f,
        g = 0.97647f,
        b = 0.96471f,
        isDark = false
    ),
    BLACK(
        id = "black",
        displayName = "Warm Charcoal",
        colorHex = 0xFF141413,
        r = 0.07843f,
        g = 0.07843f,
        b = 0.07451f,
        isDark = true
    ),
    PARCHMENT(
        id = "parchment",
        displayName = "Alabaster Stone",
        colorHex = 0xFFFAF9F6,
        r = 0.98039f,
        g = 0.97647f,
        b = 0.96471f,
        isDark = false
    ),
    DARK_CHARCOAL(
        id = "dark_charcoal",
        displayName = "Warm Charcoal",
        colorHex = 0xFF1B1A18,
        r = 0.10588f,
        g = 0.10196f,
        b = 0.09412f,
        isDark = true
    );

    val colorInt: Int
        get() = colorHex.toInt()

    val hexString: String
        get() = String.format("#%06X", 0xFFFFFF and colorInt)

    companion object {
        fun fromId(id: String?): PaperColor {
            return entries.find { it.id == id } ?: WHITE
        }

        fun forTheme(isDark: Boolean): PaperColor {
            return if (isDark) BLACK else WHITE
        }

        fun forTheme(presetName: String, isDark: Boolean): PaperColor {
            return forTheme(isDark)
        }
    }
}
