package uz.alien.voidide.editor.assist

import uz.alien.voidide.editor.assist.LspEdit
import uz.alien.voidide.editor.assist.Suggestion

/**
 * Turns ty's raw completion items into the short, ordered list a learner sees.
 * Plain Kotlin (no Android), unit-tested on the JVM.
 *
 * ty matches fuzzily (`sa` -> `marshal`), returns up to 1000 items with
 * auto-imports near the top, and offers every keyword everywhere. The rules
 * here: prefix matches only (fuzzy only as a typo fallback), keywords only
 * where they can stand, auto-imports last and only after 3 letters, names from
 * this file first, then the everyday builtins, and what the user picks often
 * rises over time.
 */
object CompletionRanker {

    /** One item as ty sent it (TyClient converts the JSON). */
    data class RawItem(
        val label: String,
        val kind: Int?,
        val insertText: String?,
        val sortText: String?,
        val detail: String?,
        val extraEdits: List<LspEdit>,
    )

    /**
     * Where a name comes from; also the order of groups in the full list. The app names
     * each group in the user's language (this module has no text of its own).
     */
    enum class Group { Param, Local, Keyword, Name, Module, AutoImport, Tag, Attribute, Property, Value }

    /** Small badge on a chip: what kind of thing the name is. */
    enum class Badge(val letter: String) {
        Variable("v"), Function("f"), Class("C"), Module("m"), Keyword("K"), Param("p"),
        /** HTML and CSS: a tag, an attribute, a CSS property, a value. */
        Tag("<"), Attribute("a"), Property("s"), Value("·"),
    }

    /** Builtins a beginner uses all the time: above other names with the same prefix. */
    val EVERYDAY = setOf(
        "print", "input", "range", "len", "int", "str", "float", "list", "dict", "set", "tuple",
        "bool", "type", "abs", "sum", "min", "max", "sorted", "enumerate", "zip", "open", "round",
        "isinstance", "self", "append", "split", "join", "upper", "lower", "strip", "format",
        "replace", "items", "keys", "values", "get",
    )

    /** Keywords that begin a statement: only at the start of a line. */
    private val STATEMENT_KEYWORDS = setOf(
        "def", "class", "import", "from", "return", "try", "while", "with", "elif", "except",
        "finally", "pass", "break", "continue", "del", "global", "nonlocal", "assert", "raise",
        "async", "yield",
    )

    /** Keywords that cannot begin a statement. */
    private val NEVER_FIRST_KEYWORDS = setOf("in", "is", "and", "or", "as")

    /** Keywords that also work inside an expression. */
    private val EXPRESSION_KEYWORDS = setOf(
        "if", "else", "for", "in", "is", "not", "and", "or", "lambda", "None", "True", "False", "await",
    )

    /**
     * Picking a statement keyword at line start inserts a template; $1, $2 are
     * stops (see Snippets): typing the text after a stop, or Enter, jumps on.
     */
    val SNIPPETS = mapOf(
        "if" to "if $1:",
        "elif" to "elif $1:",
        "else" to "else:$1",
        "while" to "while $1:",
        "for" to "for $1 in $2:",
        "def" to "def $1($2):",
        "class" to "class $1:",
        "try" to "try:$1",
        "except" to "except $1:",
        "finally" to "finally:$1",
        "with" to "with $1 as $2:",
        "import" to "import $1",
        "from" to "from $1 import $2",
        "return" to "return $1",
    )

    const val BAR_SIZE = 15
    const val LIST_SIZE = 80
    private const val MAX_AUTO_IMPORTS = 5
    private const val AUTO_IMPORT_MIN_PREFIX = 3
    private const val LEARNED_PICKS = 3

    fun rank(items: List<RawItem>, ctx: CompletionContext, usage: Map<String, Int> = emptyMap()): List<Suggestion> {
        val prefix = ctx.prefix
        val candidates = ArrayList<Candidate>()
        val seen = HashSet<String>()
        for (item in items) {
            val name = nameOf(item)
            val autoImport = item.extraEdits.isNotEmpty()
            val isParam = name.endsWith("=")
            val isKeyword = item.kind == 14
            if (name.startsWith("_") && !prefix.startsWith("_")) continue
            if (isKeyword && !keywordFits(name, ctx)) continue
            if (autoImport && ctx.afterDot) continue
            if (isParam && !ctx.inCall) continue

            val match = when {
                name.startsWith(prefix) -> 0
                name.startsWith(prefix, ignoreCase = true) -> 1
                // Typos ("prnt" -> print): ty's fuzzy match, only for longer prefixes.
                prefix.length >= 3 && !autoImport && isSubsequence(prefix.lowercase(), name.lowercase()) -> 2
                else -> continue
            }
            val snippet = if (isKeyword && ctx.lineStart && !ctx.afterDot) SNIPPETS[name] else null
            // What was typed is already there: only a template still adds something.
            if (name == prefix && snippet == null) continue

            val group = when {
                isParam -> Group.Param
                autoImport -> Group.AutoImport
                isKeyword -> Group.Keyword
                !ctx.afterDot && name in ctx.localNames -> Group.Local
                item.kind == 9 -> Group.Module
                else -> Group.Name
            }
            if (!seen.add("$name|${group == Group.AutoImport}")) continue
            candidates += Candidate(item, name, group, match, snippet)
        }

        val nonImports = candidates.count { it.group != Group.AutoImport && it.match < 2 }
        val showImports = prefix.length >= AUTO_IMPORT_MIN_PREFIX || nonImports == 0
        val ranked = candidates
            .filter { it.group != Group.AutoImport || showImports }
            .sortedWith(
                compareBy<Candidate> { it.match >= 2 }   // typo matches after real matches
                    .thenBy { tier(it, ctx, usage) }
                    .thenByDescending { usage[it.name] ?: 0 }
                    .thenBy { it.match }
                    .thenBy { it.name !in EVERYDAY }
                    .thenBy { it.name.length }
                    .thenBy { it.item.sortText ?: "" }
            )
        var imports = 0
        return ranked.filter { it.group != Group.AutoImport || imports++ < MAX_AUTO_IMPORTS }
            .take(LIST_SIZE)
            .map { toSuggestion(it, ctx) }
    }

    private class Candidate(
        val item: RawItem,
        val name: String,
        val group: Group,
        /** 0 exact-case prefix, 1 other-case prefix, 2 fuzzy. */
        val match: Int,
        val snippet: String?,
    )

    /** Lower comes first. Groups stay together; context decides which group leads. */
    private fun tier(c: Candidate, ctx: CompletionContext, usage: Map<String, Int>): Int = when (c.group) {
        Group.Param -> 0
        Group.Local -> 1
        Group.Keyword -> if (ctx.lineStart) 2 else 4
        // Names the user picks often join the everyday ones (and lead them).
        Group.Name -> if (c.name in EVERYDAY || (usage[c.name] ?: 0) >= LEARNED_PICKS) (if (ctx.lineStart) 3 else 2) else 5
        Group.Module -> if (ctx.importPosition) 1 else 6
        Group.AutoImport -> 7
        // HTML and CSS (WebCompletions): never in ty's list
        Group.Tag, Group.Attribute, Group.Property, Group.Value -> 8
    }

    private fun keywordFits(keyword: String, ctx: CompletionContext): Boolean = when {
        ctx.afterDot || ctx.importPosition -> false
        ctx.lineStart -> keyword !in NEVER_FIRST_KEYWORDS
        else -> keyword in EXPRESSION_KEYWORDS || keyword !in STATEMENT_KEYWORDS
    }

    /** ty labels auto-imports "name (import module)"; insertText is the bare name. */
    fun nameOf(item: RawItem): String = item.insertText?.takeIf { it.isNotEmpty() } ?: item.label

    /** "import math" for an auto-import, from its label. */
    private fun importSource(item: RawItem): String? =
        if (item.extraEdits.isEmpty()) null else item.label.substringAfter(" (", "").removeSuffix(")").ifEmpty { null }

    private fun badge(c: Candidate): Badge = when {
        c.group == Group.Param -> Badge.Param
        c.group == Group.Keyword -> Badge.Keyword
        else -> when (c.item.kind) {
            2, 3, 4 -> Badge.Function
            7, 8, 13 -> Badge.Class
            9 -> Badge.Module
            else -> Badge.Variable
        }
    }

    /** Classes that are usually called (`int(x)`, `range(3)`), unlike `except ValueError`. */
    private val CALLED_CLASSES = setOf(
        "int", "str", "float", "list", "dict", "set", "tuple", "bool", "range", "enumerate", "zip",
        "reversed", "map", "filter", "open", "object", "bytes", "frozenset", "slice", "super", "type",
    )

    /** `print` -> `print(|)`: functions, and the classes people call. */
    private fun addsParens(c: Candidate, ctx: CompletionContext): Boolean {
        if (c.snippet != null || ctx.importPosition || ctx.nextChar == '(') return false
        if (c.group == Group.Param || c.group == Group.Keyword || c.group == Group.Module) return false
        return when (c.item.kind) {
            2, 3, 4 -> true
            7 -> c.name in CALLED_CLASSES && !ctx.inExcept && ctx.charBefore != ','   // isinstance(x, int)
            else -> false
        }
    }

    /**
     * Does the function take arguments? From ty's detail, e.g.
     * "def hasattr(obj: object, name: str, /) -> bool" or
     * "bound method str.upper() -> str". Unknown (classes) counts as yes.
     */
    fun takesArguments(detail: String?): Boolean {
        val d = detail ?: return true
        val open = d.indexOf('(').takeIf { it >= 0 } ?: return true
        var depth = 0
        var close = -1
        for (i in open until d.length) {
            if (d[i] == '(') depth++
            if (d[i] == ')' && --depth == 0) { close = i; break }
        }
        if (close < 0) return true
        val params = d.substring(open + 1, close).split(',').map { it.trim() }
            .filter { it.isNotEmpty() && it != "/" && it != "*" && it != "self" && !it.startsWith("self:") }
        return params.isNotEmpty()
    }

    private fun toSuggestion(c: Candidate, ctx: CompletionContext): Suggestion {
        val template = when {
            c.snippet != null -> c.snippet
            addsParens(c, ctx) -> if (takesArguments(c.item.detail)) "${c.name}(\$1)" else "${c.name}()\$1"
            else -> null
        }?.let(Snippets::parse)
        return Suggestion(
            label = c.name,
            kind = c.item.kind,
            insert = template?.text ?: c.name,
            extraEdits = c.item.extraEdits,
            group = c.group,
            badge = badge(c),
            // The chip already shows the keyword: "for" + "… in …:", not "for for …".
            hint = if (c.snippet != null) template!!.hint(c.name) else importSource(c.item),
            cursorInInsert = template?.stops?.firstOrNull(),
            stops = template?.stops.orEmpty(),
        )
    }

    private fun isSubsequence(needle: String, hay: String): Boolean {
        var i = 0
        for (ch in hay) if (i < needle.length && needle[i] == ch) i++
        return i == needle.length
    }
}
