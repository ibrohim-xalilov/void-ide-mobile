package uz.alien.voidide.editor.assist

import uz.alien.voidide.editor.core.Language

/**
 * The editing help for one open document, between the code view and the app: it sees each
 * change the user makes and answers with the text the editor should show instead.
 *
 * - Single keys get IDE help ([EditorAssist]): indentation on Enter, bracket and quote pairs,
 *   typing over a closer, Backspace on an empty pair or on indentation.
 * - A picked template ("for $1 in $2:") is a [Snippets] session: typing the text after a stop
 *   (" in ", ":") or Enter jumps to the next stop; editing elsewhere moves the stops along.
 *
 * Plain Kotlin and no threads: the caller feeds it every change, in order, on one thread.
 */
class EditSession(text: String = "", cursor: Int = 0) {

    /**
     * The document's language: HTML, CSS and JavaScript get [WebAssist]; the rest (Python, and
     * plain text as before) [EditorAssist].
     */
    var language: Language = Language.Python

    /** Text and selection; [start] == [end] is a cursor. */
    data class State(val text: String, val start: Int, val end: Int = start) {
        val collapsed: Boolean get() = start == end
    }

    var state = State(text, cursor)
        private set

    private var snippet: Snippets.Session? = null

    /** Another document (or a fresh start): no template in progress. */
    fun load(text: String, cursor: Int = 0) {
        state = State(text, cursor)
        snippet = null
    }

    /** Puts the cursor at [index] (e.g. on a traceback's line): no template in progress. */
    fun moveCursor(index: Int): State {
        val at = index.coerceIn(0, state.text.length)
        state = State(state.text, at)
        snippet = null
        return state
    }

    /** Where [line] (1-based, as in tracebacks) starts in the text; past the end: the end. */
    fun lineStart(line: Int): Int {
        var index = 0
        repeat(line - 1) {
            val next = state.text.indexOf('\n', index)
            if (next < 0) return state.text.length
            index = next + 1
        }
        return index
    }

    /**
     * The user changed the text or moved the selection to [input]. [assist] is false while the
     * keyboard is still composing a word: that text is provisional, so it is taken as it is.
     * Returns the new [state]; when it differs from [input], the editor should show it.
     */
    fun onChange(input: State, assist: Boolean = true): State {
        val old = state
        val oldCursor = old.start
        val collapsed = assist && old.collapsed && input.collapsed
        // The one character typed at the cursor, if that is all that happened
        val typed = if (collapsed && input.text.length == old.text.length + 1 && input.start == oldCursor + 1 &&
            input.text.regionMatches(0, old.text, 0, oldCursor) &&
            input.text.regionMatches(oldCursor + 1, old.text, oldCursor, old.text.length - oldCursor)
        ) input.text[oldCursor] else null

        val jump = snippet?.let { session -> typed?.let { Snippets.onKey(session, old.text, oldCursor, it) } }
        val value = when {
            jump != null -> {
                snippet = jump.second
                State(jump.first.text, jump.first.cursor)
            }
            collapsed -> (
                if (language in WebContext.WEB) WebAssist.onInput(language, old.text, oldCursor, input.text, input.start)
                else EditorAssist.onInput(old.text, oldCursor, input.text, input.start)
                )?.let { State(it.text, it.cursor) } ?: input
            else -> input
        }
        if (jump == null) {
            snippet = snippet?.let { session ->
                if (value.text != old.text) Snippets.shift(session, old.text, value.text)
                else session.takeIf { Snippets.contains(it, value.start) }   // tapped elsewhere: done
            }
        }
        state = value
        return value
    }

    /** [s] was picked from the suggestions: put it in, and start its template if it has stops. */
    fun pick(s: Suggestion): State {
        val old = state.text
        val (text, cursor) = s.applyTo(old, state.start)
        // A template with several stops starts its own session; anything else
        // (e.g. "range" picked inside "for i in |:") moves the current session's stops.
        val start = cursor - (s.cursorInInsert ?: s.insert.length)
        snippet = Snippets.start(Snippets.Template(s.insert, s.stops), start)
            ?: snippet?.let { Snippets.shift(it, old, text) }
        state = State(text, cursor)
        return state
    }
}
