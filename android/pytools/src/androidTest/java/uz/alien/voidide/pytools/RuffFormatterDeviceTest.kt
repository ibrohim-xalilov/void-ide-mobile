package uz.alien.voidide.pytools

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import uz.alien.voidide.pytools.RuffFormatter.Outcome

/** The real ruff binary in the app sandbox. On x86_64 only "unavailable" is checked. */
@RunWith(AndroidJUnit4::class)
class RuffFormatterDeviceTest {

    private val isX86 = Build.SUPPORTED_ABIS.firstOrNull() == "x86_64"
    private val ruff = RuffFormatter(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun formatsWithTwoSpaces() {
        assumeTrue(!isX86)
        val messy = "def f( a,b ):\n    return {\"x\":a,  \"y\" :b}\nxs=[1,2,\n3]\nprint( f(1,2) )\n"
        // Same as ruff 0.17.6 on a desktop with the same options.
        val expected = "def f(a, b):\n  return {\"x\": a, \"y\": b}\n\n\nxs = [1, 2, 3]\nprint(f(1, 2))\n"
        val out = ruff.format(messy)
        assertTrue(out.toString(), out is Outcome.Formatted)
        assertEquals(expected, (out as Outcome.Formatted).text)
        assertTrue("took ${out.ms} ms", out.ms < 3_000)
    }

    @Test
    fun reportsWhereTheCodeDoesNotParse() {
        assumeTrue(!isX86)
        val out = ruff.format("x = 1\ndef f(:\n  pass\n")
        assertTrue(out.toString(), out is Outcome.Failed)
        assertEquals(2, (out as Outcome.Failed).line)
    }

    @Test
    fun unicodeSurvives() {
        assumeTrue(!isX86)
        val out = ruff.format("print( 'naïve café 🐍' )\n")
        assertEquals("print(\"naïve café 🐍\")\n", (out as Outcome.Formatted).text)
    }

    @Test
    fun x86ReportsUnavailable() {
        assumeTrue(isX86)
        assertEquals(ToolUnavailable.UnsupportedAbi, (ruff.format("x=1") as Outcome.Unavailable).reason)
    }
}
