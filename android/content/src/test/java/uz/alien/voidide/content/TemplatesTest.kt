package uz.alien.voidide.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every template in the assets is whole: its json reads, its files are there. */
class TemplatesTest {

    private val root = File("src/main/assets/${ContentRepository.ROOT}")

    private fun templates(language: String): List<Pair<File, ProjectTemplate>> =
        File(root, "$language/${ContentRepository.TEMPLATES}").listFiles().orEmpty()
            .filter { it.isDirectory }
            .map { it to ProjectTemplate.parse(it.name, File(it, ContentRepository.TEMPLATE_JSON).readText()) }

    @Test
    fun englishHasThePlatformsInOrder() {
        val all = templates(ContentRepository.FALLBACK).map { it.second }.sortedBy { it.order }
        assertEquals(listOf("console", "canvas", "bot", "web", "javascript", "webpage"), all.map { it.id })
    }

    @Test
    fun answersGoIntoTheirFile() {
        val ask = ProjectTemplate.Ask("BOT_TOKEN", ".env", "Bot token", "")
        val files = mapOf("main.py" to "print()\n", ".env" to "# token\nBOT_TOKEN=\n")
        val done = ProjectTemplate.answered(files, listOf(ask), mapOf("BOT_TOKEN" to " 42:abc "))
        assertEquals("# token\nBOT_TOKEN=42:abc\n", done[".env"])
        assertEquals("print()\n", done["main.py"])
        // Not there yet: added; blank: nothing changes
        assertEquals("X=1\nBOT_TOKEN=7\n", ProjectTemplate.answered(mapOf(".env" to "X=1"), listOf(ask), mapOf("BOT_TOKEN" to "7"))[".env"])
        assertEquals(files, ProjectTemplate.answered(files, listOf(ask), mapOf("BOT_TOKEN" to "  ")))
    }

    @Test
    fun everySampleIsWhole() {
        for (language in root.listFiles().orEmpty().filter { it.isDirectory }.map { it.name }) {
            val collections = File(root, "$language/${ContentRepository.SAMPLES}").listFiles().orEmpty().filter { it.isDirectory }
            for (collection in collections) wholeCollection(collection, "${ContentRepository.SAMPLES}/${collection.name}")
        }
    }

    private fun wholeCollection(collection: File, folder: String) {
        val all = collection.listFiles().orEmpty().filter { it.isDirectory }
            .map { it to ProjectTemplate.parse(it.name, File(it, ContentRepository.SAMPLE_JSON).readText(), folder) }
        val about = SampleCollection.parse(collection.name, File(collection, ContentRepository.COLLECTION_JSON).readText(), all.map { it.second })
        assertTrue("$folder: a title", about.title.isNotBlank())
        assertTrue("$folder: samples", all.isNotEmpty())
        assertEquals("orders are unique in $folder", all.size, all.map { it.second.order }.toSet().size)
        for ((dir, s) in all) {
            assertTrue("${s.id}: a title", s.title.isNotBlank())
            assertTrue("${s.id}: what it is", s.about.isNotBlank())
            assertTrue("${s.id}: starts at main.py, index.html or main.js", s.files.keys.any { it in setOf("main.py", "index.html", "main.js") })
            for ((path, asset) in s.files) {
                assertTrue("${s.id}: $asset for $path", File(dir, asset).isFile)
                assertFalse("${s.id}: $asset starts with a dot", asset.startsWith("."))
            }
        }
    }

    @Test
    fun everyTemplateIsWhole() {
        for (language in root.listFiles().orEmpty().filter { it.isDirectory }.map { it.name }) {
            val all = templates(language)
            assertEquals("orders are unique in $language", all.size, all.map { it.second.order }.toSet().size)
            for ((dir, t) in all) {
                assertTrue("${t.id}: a title", t.title.isNotBlank())
                assertTrue("${t.id}: what it is", t.about.isNotBlank())
                // What ▶ starts: a Python program, a page, or a JavaScript program
                assertTrue("${t.id}: starts at main.py, index.html or main.js", t.files.keys.any { it in setOf("main.py", "index.html", "main.js") })
                assertTrue("${t.id}: words for the start dialog", t.intro.isNotBlank())
                for (ask in t.asks) assertTrue("${t.id}: ${ask.key} goes to a file it has", ask.file in t.files)
                for ((path, asset) in t.files) {
                    assertTrue("${t.id}: $asset for $path", File(dir, asset).isFile)
                    // Android drops assets named ".something" from the APK
                    assertFalse("${t.id}: $asset starts with a dot", asset.startsWith("."))
                }
            }
        }
    }
}
