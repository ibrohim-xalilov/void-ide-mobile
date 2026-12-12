package uz.alien.voidide.editor.core

/**
 * What a piece of code is, for colouring. The names come from Python, the first
 * language; the other lexers reuse them, so every theme colours every language:
 *
 * | Kind        | Python             | HTML               | CSS                      | JavaScript          |
 * |-------------|--------------------|--------------------|--------------------------|---------------------|
 * | Keyword     | `def`, `if`        | tag name, doctype  | element selector         | `const`, `if`       |
 * | Builtin     | `print`, `len`     | attribute name     | property name            | `console`, `Math`   |
 * | ClassDef    | class name         |                    | `.class`, `#id` selector | class name          |
 * | Decorator   | `@app.get`         |                    | `@media`, `:hover`       |                     |
 * | Constant    | `True`, `None`     |                    | `!important`             | `true`, `null`      |
 * | Str         | strings            | attribute value    | strings, `url(...)`      | strings, templates  |
 * | StrEscape   | `\n`               | `&amp;`            | `\` escapes              | `\n`, `${`          |
 * | Number      | numbers            |                    | `12px`, `#fff`           | numbers             |
 */
enum class TokenKind {
    Keyword, Constant, Builtin, SelfName, Name, FunctionDef, ClassDef, Call, Decorator,
    Number, Str, StrEscape, Comment, Operator, Punctuation,
}

/** A coloured piece of a line: [start] inclusive, [end] exclusive. */
data class Token(val start: Int, val end: Int, val kind: TokenKind)

/** One line's tokens and the state the next line starts in. */
data class LexedLine<out S>(val tokens: List<Token>, val end: S)

/**
 * A lexer that works one line at a time: a line starts in the state the line above
 * ended in (inside a comment, a string, a `<style>` block...), so after an edit only
 * the lines whose starting state changed are lexed again ([HighlightCache]). States
 * must compare by value.
 */
interface LineLexer<S> {
    /** The state the first line starts in. */
    val initial: S

    /** Tokens of [line] (no line break in it) starting in [start]. */
    fun lex(line: String, start: S): LexedLine<S>
}
