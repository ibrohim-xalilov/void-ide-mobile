package uz.alien.voidide.editor.core

/**
 * Tokens of every line, kept up to date cheaply: after an edit only the changed
 * lines are lexed again, plus the lines below them while their starting state
 * differs (e.g. an opened `"""` turns the rest of the file into a string).
 */
class HighlightCache {

    private var texts: List<String> = emptyList()
    private var starts: List<PythonLexer.State> = emptyList()
    private var results: List<PythonLexer.Line> = emptyList()

    val lineCount: Int get() = results.size

    fun tokens(line: Int): List<PythonLexer.Token> = results[line].tokens

    /** Brings the cache to [lines]; returns how many lines were lexed (for tests and tuning). */
    fun update(lines: List<String>): Int {
        val oldTexts = texts
        val oldStarts = starts
        val oldResults = results
        // Unchanged lines at the top and at the bottom of the file.
        var prefix = 0
        val maxPrefix = minOf(oldTexts.size, lines.size)
        while (prefix < maxPrefix && oldTexts[prefix] == lines[prefix]) prefix++
        var suffix = 0
        while (suffix < maxPrefix - prefix && oldTexts[oldTexts.size - 1 - suffix] == lines[lines.size - 1 - suffix]) suffix++

        val newStarts = ArrayList<PythonLexer.State>(lines.size)
        val newResults = ArrayList<PythonLexer.Line>(lines.size)
        for (i in 0 until prefix) {
            newStarts += oldStarts[i]
            newResults += oldResults[i]
        }
        var state = if (prefix > 0) oldResults[prefix - 1].end else PythonLexer.State.Normal
        var lexed = 0
        for (i in prefix until lines.size) {
            val oldIndex = i - lines.size + oldTexts.size   // the same line before the edit (suffix part)
            val reusable = i >= lines.size - suffix && oldStarts[oldIndex] == state
            val line = if (reusable) oldResults[oldIndex] else PythonLexer.lex(lines[i], state).also { lexed++ }
            newStarts += state
            newResults += line
            state = line.end
        }
        texts = lines.toList()
        starts = newStarts
        results = newResults
        return lexed
    }
}
