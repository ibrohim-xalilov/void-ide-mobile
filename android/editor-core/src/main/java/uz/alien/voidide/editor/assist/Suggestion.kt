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
)

/** LSP position-based edit (UTF-16 line/character, as Kotlin strings index). */
data class LspEdit(val startLine: Int, val startChar: Int, val endLine: Int, val endChar: Int, val text: String)
