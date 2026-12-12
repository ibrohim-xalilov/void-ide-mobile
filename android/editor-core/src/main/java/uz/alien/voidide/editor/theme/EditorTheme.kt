package uz.alien.voidide.editor.theme

import uz.alien.voidide.editor.core.TokenKind

/**
 * Colours of the code editor (ARGB). Our own palettes: no theme files of other
 * projects, so no licence terms to carry.
 */
data class EditorTheme(
    val id: String,
    val title: String,
    val dark: Boolean,
    val background: Int,
    val text: Int,
    val gutterBackground: Int,
    val lineNumber: Int,
    val currentLineNumber: Int,
    val currentLine: Int,
    val selection: Int,
    val cursor: Int,
    val error: Int,
    val warning: Int,
    val tokens: Map<TokenKind, Int>,
    /** Kinds drawn in italics (comments in most themes). */
    val italic: Set<TokenKind> = setOf(TokenKind.Comment),
) {
    fun colorOf(kind: TokenKind?): Int = kind?.let { tokens[it] } ?: text

    companion object {
        private fun c(hex: Long) = hex.toInt()

        val VOID_DARK = EditorTheme(
            id = "void-dark", title = "Void Dark", dark = true,
            background = c(0xFF1E1F22), text = c(0xFFBCBEC4),
            gutterBackground = c(0xFF1E1F22), lineNumber = c(0xFF4B5059), currentLineNumber = c(0xFFA1A3AB),
            currentLine = c(0xFF26282E), selection = c(0xFF214283), cursor = c(0xFFFD9000),   // the brand's orange
            error = c(0xFFF75464), warning = c(0xFFE0B000),
            tokens = mapOf(
                TokenKind.Keyword to c(0xFFCF8E6D), TokenKind.Constant to c(0xFFCF8E6D), TokenKind.Builtin to c(0xFF8888C6),
                TokenKind.SelfName to c(0xFF94558D), TokenKind.FunctionDef to c(0xFF56A8F5), TokenKind.ClassDef to c(0xFF2FBAA3),
                TokenKind.Call to c(0xFF57AAF7), TokenKind.Decorator to c(0xFFB3AE60), TokenKind.Number to c(0xFF2AACB8),
                TokenKind.Str to c(0xFF6AAB73), TokenKind.StrEscape to c(0xFFCF8E6D), TokenKind.Comment to c(0xFF7A7E85),
            ),
        )

        val VOID_LIGHT = EditorTheme(
            id = "void-light", title = "Void Light", dark = false,
            background = c(0xFFFFFFFF), text = c(0xFF080808),
            gutterBackground = c(0xFFFFFFFF), lineNumber = c(0xFFAEB3C2), currentLineNumber = c(0xFF767A8A),
            currentLine = c(0xFFF6F6F8), selection = c(0xFFA6D2FF), cursor = c(0xFFD9770A),   // the brand's orange, a shade deeper on white
            error = c(0xFFE51400), warning = c(0xFFBE9117),
            tokens = mapOf(
                TokenKind.Keyword to c(0xFF0033B3), TokenKind.Constant to c(0xFF0033B3), TokenKind.Builtin to c(0xFF000080),
                TokenKind.SelfName to c(0xFF94558D), TokenKind.FunctionDef to c(0xFF00627A), TokenKind.ClassDef to c(0xFF008080),
                TokenKind.Call to c(0xFF00627A), TokenKind.Decorator to c(0xFF9E880D), TokenKind.Number to c(0xFF1750EB),
                TokenKind.Str to c(0xFF067D17), TokenKind.StrEscape to c(0xFF0037A6), TokenKind.Comment to c(0xFF8C8C8C),
            ),
        )

        val AYU_DARK = EditorTheme(
            id = "ayu-dark", title = "Ayu Dark", dark = true,
            background = c(0xFF0D1017), text = c(0xFFBFBDB6),
            gutterBackground = c(0xFF0D1017), lineNumber = c(0xFF464B55), currentLineNumber = c(0xFF8A9199),
            currentLine = c(0xFF131721), selection = c(0xFF273747), cursor = c(0xFFE6B450),
            error = c(0xFFD95757), warning = c(0xFFE6B673),
            tokens = mapOf(
                TokenKind.Keyword to c(0xFFFF8F40), TokenKind.Constant to c(0xFFD2A6FF), TokenKind.Builtin to c(0xFF59C2FF),
                TokenKind.SelfName to c(0xFFF07178), TokenKind.FunctionDef to c(0xFFFFB454), TokenKind.ClassDef to c(0xFF59C2FF),
                TokenKind.Call to c(0xFFFFB454), TokenKind.Decorator to c(0xFFE6C08A), TokenKind.Number to c(0xFFD2A6FF),
                TokenKind.Str to c(0xFFAAD94C), TokenKind.StrEscape to c(0xFF95E6CB), TokenKind.Comment to c(0xFF5C6773),
                TokenKind.Operator to c(0xFFF29668),
            ),
        )

        val SOLARIZED_DARK = EditorTheme(
            id = "solarized-dark", title = "Solarized Dark", dark = true,
            background = c(0xFF002B36), text = c(0xFF93A1A1),
            gutterBackground = c(0xFF002B36), lineNumber = c(0xFF586E75), currentLineNumber = c(0xFF93A1A1),
            currentLine = c(0xFF073642), selection = c(0xFF274642), cursor = c(0xFFD30102),
            error = c(0xFFDC322F), warning = c(0xFFB58900),
            tokens = mapOf(
                TokenKind.Keyword to c(0xFF859900), TokenKind.Constant to c(0xFFCB4B16), TokenKind.Builtin to c(0xFF268BD2),
                TokenKind.SelfName to c(0xFF6C71C4), TokenKind.FunctionDef to c(0xFF268BD2), TokenKind.ClassDef to c(0xFFCB4B16),
                TokenKind.Call to c(0xFFB58900), TokenKind.Decorator to c(0xFF6C71C4), TokenKind.Number to c(0xFFD33682),
                TokenKind.Str to c(0xFF2AA198), TokenKind.StrEscape to c(0xFFDC322F), TokenKind.Comment to c(0xFF586E75),
                TokenKind.Operator to c(0xFF859900),
            ),
        )

        val AYU_LIGHT = EditorTheme(
            id = "ayu-light", title = "Ayu Light", dark = false,
            background = c(0xFFFCFCFC), text = c(0xFF5C6166),
            gutterBackground = c(0xFFFCFCFC), lineNumber = c(0xFFC0C4C9), currentLineNumber = c(0xFF8A9199),
            currentLine = c(0xFFF3F4F5), selection = c(0xFFD8E6F6), cursor = c(0xFFFFAA33),
            error = c(0xFFE65050), warning = c(0xFFB8860B),
            tokens = mapOf(
                TokenKind.Keyword to c(0xFFFA8D3E), TokenKind.Constant to c(0xFFA37ACC), TokenKind.Builtin to c(0xFF55B4D4),
                TokenKind.SelfName to c(0xFFF07171), TokenKind.FunctionDef to c(0xFFF2AE49), TokenKind.ClassDef to c(0xFF399EE6),
                TokenKind.Call to c(0xFFF2AE49), TokenKind.Decorator to c(0xFFE6BA7E), TokenKind.Number to c(0xFFA37ACC),
                TokenKind.Str to c(0xFF86B300), TokenKind.StrEscape to c(0xFF4CBF99), TokenKind.Comment to c(0xFFADAEB1),
                TokenKind.Operator to c(0xFFED9366),
            ),
        )

        val SOLARIZED_LIGHT = EditorTheme(
            id = "solarized-light", title = "Solarized Light", dark = false,
            background = c(0xFFFDF6E3), text = c(0xFF657B83),
            gutterBackground = c(0xFFFDF6E3), lineNumber = c(0xFF93A1A1), currentLineNumber = c(0xFF586E75),
            currentLine = c(0xFFEEE8D5), selection = c(0xFFDDD6C1), cursor = c(0xFFD30102),
            error = c(0xFFDC322F), warning = c(0xFFB58900),
            // Solarized's accents are the same by day and by night; only the base tones swap.
            tokens = SOLARIZED_DARK.tokens + (TokenKind.Comment to c(0xFF93A1A1)),
        )

        /** Every variant (both of each pair). */
        val ALL = listOf(VOID_DARK, VOID_LIGHT, AYU_DARK, AYU_LIGHT, SOLARIZED_DARK, SOLARIZED_LIGHT)

        val PAIRS = listOf(
            ThemePair("void", "Void", VOID_LIGHT, VOID_DARK),
            ThemePair("ayu", "Ayu", AYU_LIGHT, AYU_DARK),
            ThemePair("solarized", "Solarized", SOLARIZED_LIGHT, SOLARIZED_DARK),
        )

        const val DEFAULT = "void"

        /** A saved choice if it is still a pair's id, else the default. */
        fun normalize(choice: String?): String = choice?.takeIf { c -> PAIRS.any { it.id == c } } ?: DEFAULT

        /** The variant to show: the chosen pair's night one when the phone is dark. */
        fun resolve(choice: String, systemDark: Boolean): EditorTheme {
            val pair = PAIRS.firstOrNull { it.id == choice } ?: PAIRS.first()
            return if (systemDark) pair.night else pair.day
        }
    }
}

/**
 * What the user picks: a theme with a day and a night variant. The phone's dark or
 * light mode chooses between them, so the editor changes with the rest of the app.
 */
data class ThemePair(val id: String, val title: String, val day: EditorTheme, val night: EditorTheme)
