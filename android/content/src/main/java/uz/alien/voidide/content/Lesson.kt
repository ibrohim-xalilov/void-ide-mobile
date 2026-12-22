package uz.alien.voidide.content

import org.json.JSONObject

/**
 * One lesson of the Learn tab, read from `content/<language>/learn/<id>/lesson.json`:
 *
 * ```
 * { "order": 1, "emoji": "🎨", "title": "Things on the screen", "about": "..." }
 * ```
 *
 * Its text is lesson.md next to it ([LessonText]); the programs its steps run (step3.py ...)
 * are there too.
 */
data class Lesson(val id: String, val order: Int, val emoji: String, val title: String, val about: String) {
    companion object {
        fun parse(id: String, json: String): Lesson {
            val o = JSONObject(json)
            return Lesson(id, o.optInt("order", Int.MAX_VALUE), o.optString("emoji"), o.getString("title"), o.optString("about"))
        }
    }
}

/**
 * A lesson's text: a small part of Markdown, as blocks to show.
 *
 * - `# Title`, `## Step` headings
 * - paragraphs (lines together), `- ` and `1. ` list items, `> ` a note in a box
 * - fenced code blocks (```), shown as they are
 * - `@run step3.py` on a line of its own: a button that opens that program in the editor
 *
 * Inside text, `code` and **bold** (see [Inline]).
 */
object LessonText {

    sealed interface Block {
        data class Heading(val level: Int, val text: String) : Block
        data class Paragraph(val text: String) : Block
        data class Item(val marker: String, val text: String) : Block
        data class Note(val text: String) : Block
        data class Code(val code: String) : Block
        data class Run(val file: String) : Block
    }

    fun parse(markdown: String): List<Block> {
        val out = ArrayList<Block>()
        val lines = markdown.replace("\r\n", "\n").split('\n')
        var i = 0
        val paragraph = StringBuilder()
        fun flush() {
            if (paragraph.isNotEmpty()) out += Block.Paragraph(paragraph.toString())
            paragraph.clear()
        }
        // A line that goes on the text before it (a list item or note written over lines)
        fun continues(line: String) = line.isNotBlank() && !line.startsWith("```") && !line.startsWith("#") &&
            !line.startsWith("@run ") && !line.startsWith("- ") && !line.startsWith("> ") && !ITEM.containsMatchIn(line)
        while (i < lines.size) {
            val line = lines[i]
            val number = ITEM.find(line)
            when {
                line.startsWith("```") -> {
                    flush()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].startsWith("```")) {
                        if (code.isNotEmpty()) code.append('\n')
                        code.append(lines[i])
                        i++
                    }
                    out += Block.Code(code.toString())
                }
                line.startsWith("#") -> {
                    flush()
                    val level = line.takeWhile { it == '#' }.length
                    out += Block.Heading(level, line.drop(level).trim())
                }
                line.startsWith("@run ") -> {
                    flush()
                    out += Block.Run(line.removePrefix("@run ").trim())
                }
                line.startsWith("- ") || number != null || line.startsWith("> ") -> {
                    flush()
                    val text = StringBuilder(
                        when {
                            line.startsWith("- ") -> line.drop(2)
                            line.startsWith("> ") -> line.drop(2)
                            else -> line.substring(number!!.range.last + 1)
                        }.trim(),
                    )
                    while (i + 1 < lines.size && (continues(lines[i + 1]) || (line.startsWith("> ") && lines[i + 1].startsWith("> ")))) {
                        i++
                        text.append(' ').append(lines[i].removePrefix("> ").trim())
                    }
                    out += when {
                        line.startsWith("> ") -> Block.Note(text.toString())
                        line.startsWith("- ") -> Block.Item("•", text.toString())
                        else -> Block.Item(number!!.groupValues[1] + ".", text.toString())
                    }
                }
                line.isBlank() -> flush()
                else -> {
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(line.trim())
                }
            }
            i++
        }
        flush()
        return out
    }

    /** A piece of text: plain, `code` or **bold**. */
    data class Inline(val text: String, val code: Boolean = false, val bold: Boolean = false)

    fun inline(text: String): List<Inline> {
        val out = ArrayList<Inline>()
        var i = 0
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) out += Inline(plain.toString())
            plain.clear()
        }
        while (i < text.length) {
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    flush()
                    out += Inline(text.substring(i + 1, end), code = true)
                    i = end + 1
                    continue
                }
            }
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end > i) {
                    flush()
                    out += Inline(text.substring(i + 2, end), bold = true)
                    i = end + 2
                    continue
                }
            }
            plain.append(text[i])
            i++
        }
        flush()
        return out
    }

    private val ITEM = Regex("""^(\d+)\. """)
}
