package uz.alien.voidide.pytools

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import uz.alien.voidide.editor.assist.Suggestion

/**
 * The real ty binary in the app sandbox. On x86_64 only "unavailable" is checked.
 * Standard library and own code only: library sources (canvas, aiogram, the web stack) come
 * from the runner, and their tests come back with it.
 */
@RunWith(AndroidJUnit4::class)
class TyClientTest {

    companion object {
        private val isX86 = Build.SUPPORTED_ABIS.firstOrNull() == "x86_64"
        private lateinit var ty: TyClient

        @JvmStatic
        @BeforeClass
        fun startTy() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            ty = TyClient(context, java.io.File(context.filesDir, "scratch")).also { it.start() }
            waitFor("ty started", 30_000) { ty.state.value.available != null }
        }

        @JvmStatic
        @AfterClass
        fun stop() {
            ty.close()
        }

        private fun waitFor(what: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + timeoutMs
            while (!condition()) {
                if (SystemClock.elapsedRealtime() > deadline) fail("Timed out: $what; ty=${ty.state.value}")
                SystemClock.sleep(20)
            }
        }
    }

    @Test
    fun x86ReportsUnavailableInsteadOfCrashing() {
        assumeTrue(isX86)
        assertEquals(false, ty.state.value.available)
        assertEquals(ToolUnavailable.UnsupportedAbi, ty.state.value.unavailableReason)
    }

    @Test
    fun startsQuickly() {
        assumeTrue(!isX86)
        assertEquals(true, ty.state.value.available)
        assertTrue("startup ${ty.state.value.startupMs} ms", ty.state.value.startupMs!! < 3_000)
    }

    @Test
    fun completesStdlibAndOwnCode() {
        assumeTrue(!isX86)
        for ((code, expected) in listOf(
            "import os\nos.pa" to "path",
            "name = 'hello'\nname.up" to "upper",
            "class Robot:\n    def __init__(self):\n        self.speed = 1\n\nRobot().spe" to "speed",
        )) {
            assertTrue("$expected for $code: ${labels(code)}", expected in labels(code))
        }
    }

    @Test
    fun prefixMatchesFirstThenTypoMatches() {
        assumeTrue(!isX86)
        val got = labels("pri")
        assertEquals("print", got.first())
        val firstTypo = got.indexOfFirst { !it.startsWith("pri", ignoreCase = true) }
        if (firstTypo >= 0) assertTrue(got.toString(), got.drop(firstTypo).none { it.startsWith("pri", ignoreCase = true) })
    }

    @Test
    fun shortPrefixShowsOwnNamesNotAutoImports() {
        assumeTrue(!isX86)
        // The user's case: "sa" used to start with long auto-import names.
        val got = labelsWithGroups("saved = 'hi'\nsa")
        assertEquals("saved", got.first().first)
        assertTrue(got.toString(), got.none { it.second == "AutoImport" })
    }

    @Test
    fun statementKeywordsAtLineStartAreTemplates() {
        assumeTrue(!isX86)
        val got = labels("x = 1\ni")
        assertTrue(got.toString(), got.indexOf("if") in 0..2)
        val s = ty.state.value.suggestions.first { it.label == "if" }
        assertEquals("if :", s.insert)
        assertTrue("mid-line: no import", "import" !in labels("x = i"))
    }

    @Test
    fun slowCompletionIsCancelledAndTheServerKeepsWorking() {
        assumeTrue(!isX86)
        try {
            ty.timeoutMs = 1
            ty.clearSuggestions()
            ty.onEdit("import os\nos.", 13)
            waitFor("timeout") { ty.state.value.timedOut }
            assertTrue(ty.state.value.suggestions.isEmpty())
        } finally {
            ty.timeoutMs = 300
        }
        assertTrue("path" in labels("import os\nos.pa"))
    }

    @Test
    fun reportsErrors() {
        assumeTrue(!isX86)
        ty.onEdit("prnt(1)\n", 0)
        waitFor("diagnostics") { ty.state.value.diagnostics.any { "prnt" in it.message } }
        assertEquals(0, ty.state.value.diagnostics.first { "prnt" in it.message }.line)
        ty.onEdit("print(1)\n", 0)
        waitFor("errors cleared") { ty.state.value.diagnostics.none { "prnt" in it.message } }
    }

    @Test
    fun reportsErrorsInAProjectFolderOpenedByItsCanonicalPath() {
        assumeTrue(!isX86)
        // The app gives ty filesDir (/data/user/0/…) as the root and opens files that
        // ProjectStore resolved canonically (/data/data/…): errors must still come.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = java.io.File(context.filesDir, "ty_project_test").apply { mkdirs() }
        val main = java.io.File(dir, "main.py").apply { writeText("") }
        val client = TyClient(context, dir).also { it.start() }
        try {
            waitFor("project ty", 30_000) { client.state.value.available == true }
            client.openDocument(main.canonicalFile)
            client.updateText("print(nums)\n")
            waitFor("errors", 10_000) { client.state.value.diagnostics.any { "nums" in it.message } }
            val d = client.state.value.diagnostics.first { "nums" in it.message }
            assertEquals(0, d.line)
            assertEquals(6, d.startChar)   // the range is kept: the editor underlines exactly "nums"
            assertEquals(10, d.endChar)
        } finally {
            client.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun completeAnswersOnceForTheEditorPopup() {
        assumeTrue(!isX86)
        val got = java.util.concurrent.LinkedBlockingQueue<List<Suggestion>>()
        // Like the popup: the next key asks again if one answer was too slow.
        var first: List<Suggestion>? = null
        repeat(3) {
            if (first.isNullOrEmpty()) {
                ty.complete("import os\nos.pa", 15) { got.put(it ?: emptyList()) }
                first = got.poll(5, java.util.concurrent.TimeUnit.SECONDS)
            }
        }
        assertTrue("$first", first.orEmpty().any { it.label == "path" })
        // A newer request replaces an older one: the older gets null (here: empty).
        ty.complete("import os\nos.ge", 15) { got.put(it ?: emptyList()) }
        ty.complete("import os\nos.pa", 15) { got.put(it ?: listOf()) }
        val a = got.poll(5, java.util.concurrent.TimeUnit.SECONDS)
        val b = got.poll(5, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue("$a / $b", a != null && b != null)
    }

    private fun labelsWithGroups(code: String): List<Pair<String, String>> {
        labels(code)
        return ty.state.value.suggestions.map { it.label to it.group.name }
    }

    /**
     * A first lookup of a module can exceed the time limit on a budget phone;
     * by design it then shows nothing, and the next keystroke gets the answer.
     */
    private fun labels(code: String): List<String> =
        runCatching { labelsOnce(code) }.getOrElse { labelsOnce(code) }

    private fun labelsOnce(code: String): List<String> {
        ty.clearSuggestions()
        // clearSuggestions runs on the main thread later: wait until it has (also resets timedOut).
        waitFor("cleared") { ty.state.value.suggestions.isEmpty() && !ty.state.value.timedOut }
        val before = ty.state.value.lastMs
        ty.onEdit(code, code.length)
        // An answer (even an empty one) changes lastMs or sets timedOut.
        waitFor("answer for $code") {
            ty.state.value.suggestions.isNotEmpty() || ty.state.value.timedOut ||
                (ty.state.value.lastMs != null && ty.state.value.lastMs != before)
        }
        assertFalse("timed out: $code", ty.state.value.timedOut)
        return ty.state.value.suggestions.map { it.label }
    }
}
