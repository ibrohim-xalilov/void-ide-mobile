package uz.alien.voidide.editor.core

/** A file's language, from its extension: what colours it, if anything. */
enum class Language(val lexer: LineLexer<*>?) {
    Python(PythonLexer),
    Html(HtmlLexer),
    Css(CssLexer),
    JavaScript(JsLexer),
    /** .env, .txt, .json...: plain text. */
    Plain(null);

    companion object {
        fun of(path: String): Language = when (path.substringAfterLast('/').substringAfterLast('.', "").lowercase()) {
            "py" -> Python
            "html", "htm" -> Html
            "css" -> Css
            "js", "mjs" -> JavaScript
            else -> Plain
        }
    }
}
