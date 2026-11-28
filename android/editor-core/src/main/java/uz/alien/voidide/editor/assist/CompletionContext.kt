package uz.alien.voidide.editor.assist

/**
 * Where the cursor is, as far as completions care. Plain Kotlin (no Android),
 * so the rules are unit-tested on the JVM.
 */
data class CompletionContext(
    /** The identifier being typed, just before the cursor. */
    val prefix: String,
    /** `obj.pre|`: only members make sense. */
    val afterDot: Boolean,
    /** Only whitespace before the identifier on this line: a statement starts here. */
    val lineStart: Boolean,
    /** Inside a string literal or a comment: no suggestions at all. */
    val inStringOrComment: Boolean,
    /** Inside a triple-quoted string, where a new line is part of the text. */
    val inTripleString: Boolean = false,
    /** Inside an unclosed `(`: keyword arguments (`end=`) come first. */
    val inCall: Boolean,
    /** Inside any unclosed bracket: ( [ or {. */
    val inBrackets: Boolean = false,
    /** `import x|` or `from x import y|`. */
    val importPosition: Boolean,
    /** Names defined in this file (variables, functions, classes, parameters, imports). */
    val localNames: Set<String>,
    /** Last non-space character before the identifier (or before the cursor), or null. */
    val charBefore: Char?,
    /** The character right after the cursor, or null at the end. */
    val nextChar: Char? = null,
    /** The line starts with `except`: names there are types, not calls. */
    val inExcept: Boolean = false,
) {
    /** Is it worth asking ty at all? */
    val wantsSuggestions: Boolean
        get() = !inStringOrComment && (
            prefix.isNotEmpty() || afterDot || importPosition ||
                (inCall && (charBefore == '(' || charBefore == ','))
            )

    companion object {
        fun analyze(text: String, cursor: Int): CompletionContext {
            val c = cursor.coerceIn(0, text.length)
            val prefix = identifierBefore(text, c)
            val start = c - prefix.length
            val lineBegin = text.lastIndexOf('\n', start - 1) + 1
            val beforeOnLine = text.substring(lineBegin, start)
            val scan = scan(text, c)
            val lineToCursor = text.substring(lineBegin, c)
            return CompletionContext(
                prefix = prefix,
                afterDot = start > 0 && text[start - 1] == '.',
                lineStart = beforeOnLine.isBlank(),
                inStringOrComment = scan.inStringOrComment,
                inTripleString = scan.inTripleString,
                inCall = scan.openBrackets.lastOrNull() == '(',
                inBrackets = scan.openBrackets.isNotEmpty(),
                importPosition = IMPORT_LINE.matches(lineToCursor),
                localNames = localNames(text, exclude = start until c),
                charBefore = beforeOnLine.trimEnd().lastOrNull(),
                nextChar = text.getOrNull(c),
                inExcept = beforeOnLine.trimStart().startsWith("except"),
            )
        }

        private val IMPORT_LINE = Regex("""\s*(import\s+[\w., ]*|from\s+[\w.]*|from\s+[\w.]+\s+import\s+[\w, ]*)""")

        fun isIdentifierChar(c: Char) = c == '_' || c.isLetterOrDigit()

        fun identifierBefore(text: String, cursor: Int): String {
            var i = cursor
            while (i > 0 && isIdentifierChar(text[i - 1])) i--
            return text.substring(i, cursor)
        }

        private class Scan(val inStringOrComment: Boolean, val openBrackets: List<Char>, val inTripleString: Boolean = false)

        /** Python-aware scan up to [end]: strings (incl. triple-quoted), comments, brackets. */
        private fun scan(text: String, end: Int): Scan {
            val brackets = ArrayList<Char>()
            var i = 0
            while (i < end) {
                val ch = text[i]
                when {
                    ch == '#' -> {
                        val eol = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                        if (eol >= end) return Scan(true, brackets)
                        i = eol
                    }
                    ch == '\'' || ch == '"' -> {
                        val triple = text.startsWith("$ch$ch$ch", i)
                        val quote = if (triple) "$ch$ch$ch" else "$ch"
                        var j = i + quote.length
                        var closed = false
                        while (j < text.length) {
                            if (text[j] == '\\') { j += 2; continue }
                            if (!triple && text[j] == '\n') break   // unterminated line string
                            if (text.startsWith(quote, j)) { j += quote.length; closed = true; break }
                            j++
                        }
                        if (j > end || (!closed && j >= end)) return Scan(true, brackets, inTripleString = triple)
                        i = j
                        continue
                    }
                    ch == '(' || ch == '[' || ch == '{' -> brackets.add(ch)
                    ch == ')' || ch == ']' || ch == '}' -> if (brackets.isNotEmpty()) brackets.removeAt(brackets.lastIndex)
                }
                i++
            }
            return Scan(false, brackets)
        }

        private val ASSIGN = Regex("""(?m)^\s*([A-Za-z_]\w*(?:\s*,\s*[A-Za-z_]\w*)*)\s*(?:\+|-|\*|/|%)?=(?!=)""")
        private val DEF = Regex("""\bdef\s+([A-Za-z_]\w*)\s*\(([^)]*)""")
        private val CLASS = Regex("""\bclass\s+([A-Za-z_]\w*)""")
        private val FOR = Regex("""\bfor\s+([A-Za-z_][\w\s,]*?)\s+in\b""")
        private val AS = Regex("""\bas\s+([A-Za-z_]\w*)""")
        private val IMPORT = Regex("""(?m)^\s*import\s+([\w.]+)""")
        private val FROM_IMPORT = Regex("""(?m)^\s*from\s+[\w.]+\s+import\s+\(?([\w\s,]+)""")
        private val NAME = Regex("""[A-Za-z_]\w*""")

        /** Names this file defines. [exclude] is the identifier being typed. */
        fun localNames(text: String, exclude: IntRange = IntRange.EMPTY): Set<String> {
            val names = LinkedHashSet<String>()
            fun addAll(group: String) = NAME.findAll(group).forEach { names += it.value }
            ASSIGN.findAll(text).forEach { if (it.range.first !in exclude) addAll(it.groupValues[1]) }
            DEF.findAll(text).forEach { m ->
                names += m.groupValues[1]
                m.groupValues[2].split(',').forEach { p ->
                    NAME.find(p.substringBefore(':').substringBefore('=').trimStart('*', ' '))?.let { names += it.value }
                }
            }
            CLASS.findAll(text).forEach { names += it.groupValues[1] }
            FOR.findAll(text).forEach { addAll(it.groupValues[1]) }
            AS.findAll(text).forEach { names += it.groupValues[1] }
            IMPORT.findAll(text).forEach { names += it.groupValues[1].substringBefore('.') }
            FROM_IMPORT.findAll(text).forEach { m ->
                m.groupValues[1].split(',').forEach { part ->
                    // "a as b" -> b (the "as" rule above), plain "a" -> a
                    if (" as " !in part) NAME.find(part)?.let { names += it.value }
                }
            }
            names -= PY_KEYWORDS
            return names
        }

        val PY_KEYWORDS = setOf(
            "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class",
            "continue", "def", "del", "elif", "else", "except", "finally", "for", "from", "global",
            "if", "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise",
            "return", "try", "while", "with", "yield",
        )
    }
}
