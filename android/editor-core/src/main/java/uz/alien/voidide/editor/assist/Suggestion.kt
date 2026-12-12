package uz.alien.voidide.editor.assist

/**
 * One completion item, from any source (the language server, snippets, our own guesses).
 * The editor shows and applies it; it does not know where it came from.
 */
data class Suggestion(
    val label: String,
    val kind: Int?,
    /** Text that replaces the identifier being typed. */
    val insert: String,
    /** Extra edits, e.g. an import added at the top for an auto-import completion. */
    val extraEdits: List<LspEdit>,
    val group: CompletionRanker.Group = CompletionRanker.Group.Name,
    val badge: CompletionRanker.Badge = CompletionRanker.Badge.Variable,
    /** Shown next to the name: a template ("if …:") or the import it adds. */
    val hint: String? = null,
    /** Where the cursor goes inside [insert] (templates); null = after it. */
    val cursorInInsert: Int? = null,
    /** All stops of a template, as offsets in [insert] (see Snippets). */
    val stops: List<Int> = emptyList(),
    /**
     * How many characters before the cursor it replaces; null: the identifier being typed. A
     * CSS property's word has dashes (`background-co`), which an identifier has not.
     */
    val replace: Int? = null,
)

/** LSP position-based edit (UTF-16 line/character, as Kotlin strings index). */
data class LspEdit(val startLine: Int, val startChar: Int, val endLine: Int, val endChar: Int, val text: String)

/**
 * This suggestion put in at [cursor]: the identifier being typed is replaced by [Suggestion.insert]
 * and the extra edits (an auto-import) are made. Returns the new text and cursor.
 */
fun Suggestion.applyTo(text: String, cursor: Int): Pair<String, Int> {
    class Edit(val start: Int, val end: Int, val text: String)
    val start = cursor - (replace ?: CompletionContext.identifierBefore(text, cursor).length)
    val main = Edit(start, cursor, insert)
    val extra = extraEdits.map { Edit(lspOffset(text, it.startLine, it.startChar), lspOffset(text, it.endLine, it.endChar), it.text) }
    var result = text
    var newCursor = start + (cursorInInsert ?: insert.length)
    // From the end, so earlier offsets stay valid. At the same offset the word goes first:
    // an import inserted at the very start of the file must not be overwritten by it.
    for (e in (extra + main).sortedWith(compareByDescending<Edit> { it.start }.thenBy { if (it === main) 0 else 1 })) {
        result = result.substring(0, e.start) + e.text + result.substring(e.end)
        // An edit before the word (an import) moves the cursor.
        if (e !== main && e.end <= start) newCursor += e.text.length - (e.end - e.start)
    }
    return result to newCursor
}

/** An LSP position (0-based line, UTF-16 character) as an index into [text]. */
fun lspOffset(text: String, line: Int, character: Int): Int {
    var index = 0
    repeat(line) {
        val next = text.indexOf('\n', index)
        if (next < 0) return text.length
        index = next + 1
    }
    return (index + character).coerceAtMost(text.length)
}
