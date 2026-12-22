package uz.alien.voidide.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LessonsTest {

    private val root = File("src/main/assets/${ContentRepository.ROOT}")

    /** Every lesson reads, and every program its steps run is there. */
    @Test
    fun everyLessonIsWhole() {
        for (language in root.listFiles().orEmpty().filter { it.isDirectory }) {
            val dirs = File(language, ContentRepository.LEARN).listFiles().orEmpty().filter { it.isDirectory }
            val lessons = dirs.map { it to Lesson.parse(it.name, File(it, ContentRepository.LESSON_JSON).readText()) }
            assertEquals("orders are unique in ${language.name}", lessons.size, lessons.map { it.second.order }.toSet().size)
            for ((dir, lesson) in lessons) {
                assertTrue("${lesson.id}: a title", lesson.title.isNotBlank())
                val blocks = LessonText.parse(File(dir, ContentRepository.LESSON_TEXT).readText())
                assertTrue("${lesson.id}: a heading first", blocks.first() is LessonText.Block.Heading)
                for (run in blocks.filterIsInstance<LessonText.Block.Run>()) {
                    assertTrue("${lesson.id}: ${run.file}", File(dir, run.file).isFile)
                }
            }
        }
    }

    @Test
    fun markdownBecomesBlocks() {
        val md = """
            # Title

            Some `code` and
            **bold** words.

            - one
              more
            1. first
            > a note
            > on two lines

            ```
            x = 1
              y = 2
            ```
            @run step1.py
        """.trimIndent()
        assertEquals(
            listOf(
                LessonText.Block.Heading(1, "Title"),
                LessonText.Block.Paragraph("Some `code` and **bold** words."),
                LessonText.Block.Item("•", "one more"),
                LessonText.Block.Item("1.", "first"),
                LessonText.Block.Note("a note on two lines"),
                LessonText.Block.Code("x = 1\n  y = 2"),
                LessonText.Block.Run("step1.py"),
            ),
            LessonText.parse(md),
        )
        assertEquals(
            listOf(LessonText.Inline("a "), LessonText.Inline("b", code = true), LessonText.Inline(" "), LessonText.Inline("c", bold = true)),
            LessonText.inline("a `b` **c**"),
        )
    }
}
