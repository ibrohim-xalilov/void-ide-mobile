package uz.alien.voidide.editor.assist

/**
 * Templates with stops, like an IDE's snippets: `for $1 in $2:`.
 *
 * After a template is inserted the cursor is at stop 1. Typing the first
 * character of the text that follows a stop (the space of " in ", the "(" of
 * a def) jumps to the next stop instead of typing it; Enter jumps too, and at
 * the last stop finishes the line. Plain Kotlin, unit-tested on the JVM.
 */
object Snippets {

    /** A parsed template: the text to insert and where its stops are in it. */
    data class Template(val text: String, val stops: List<Int>) {
        /** What a chip shows after the keyword: "for" + "… in …:". */
        fun hint(keyword: String): String {
            val sb = StringBuilder(text)
            for (i in stops.indices.reversed()) sb.insert(stops[i], "…")
            return sb.toString().removePrefix(keyword).trim()
        }
    }

    /** `$1`, `$2`… are stops, in order. */
    fun parse(template: String): Template {
        val sb = StringBuilder()
        val stops = sortedMapOf<Int, Int>()
        var i = 0
        while (i < template.length) {
            if (template[i] == '$' && i + 1 < template.length && template[i + 1].isDigit()) {
                stops[template[i + 1].digitToInt()] = sb.length
                i += 2
            } else {
                sb.append(template[i++])
            }
        }
        return Template(sb.toString(), stops.values.toList())
    }

    /** An inserted template that still has stops to visit (absolute offsets). */
    data class Session(val stops: List<Int>, val index: Int) {
        val current: Int get() = stops[index]
        val next: Int? get() = stops.getOrNull(index + 1)
    }

    /** Starts a session for a template inserted at [start]; null if it has a single stop. */
    fun start(template: Template, start: Int): Session? =
        if (template.stops.size < 2) null else Session(template.stops.map { start + it }, 0)

    /**
     * [ch] typed at [cursor] in [text] (not inserted yet) during [session].
     * Returns the new text, cursor and session, or null to let typing happen normally.
     */
    fun onKey(session: Session, text: String, cursor: Int, ch: Char): Pair<EditorAssist.Result, Session?>? {
        val next = session.next
        if (cursor < session.current || (next != null && cursor > next)) return null
        val following = text.getOrNull(cursor)
        return when {
            // Typing what already follows the stop ("for i" + " "): go to the next stop.
            ch != '\n' && ch == following && next != null ->
                EditorAssist.Result(text, next) to session.copy(index = session.index + 1)
            // ...or, at the last stop, step over it (":" / ")") and finish.
            ch != '\n' && ch == following && next == null ->
                EditorAssist.Result(text, cursor + 1) to null
            ch == '\n' && next != null ->
                EditorAssist.Result(text, next) to session.copy(index = session.index + 1)
            ch == '\n' -> {
                // Last stop: finish the line ("def f(x|):" -> after ":") and start the body.
                val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
                EditorAssist.afterNewline(text, lineEnd) to null
            }
            else -> null
        }
    }

    /**
     * The text changed from [old] to [new] (typing, a picked suggestion…):
     * move the stops after the change. Ends the session when the change is
     * not inside the current stop.
     */
    fun shift(session: Session, old: String, new: String): Session? {
        if (old == new) return session
        var prefix = 0
        val max = minOf(old.length, new.length)
        while (prefix < max && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < max - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
        val oldEnd = old.length - suffix
        val delta = new.length - old.length
        val next = session.next
        if (prefix < session.current || (next != null && oldEnd > next)) return null
        val stops = session.stops.mapIndexed { i, s -> if (i > session.index) s + delta else s }
        return session.copy(stops = stops)
    }

    /** Is [cursor] still where the session is working? (Tapping elsewhere ends it.) */
    fun contains(session: Session, cursor: Int): Boolean {
        val end = session.stops.last()
        return cursor in session.current..end
    }
}
