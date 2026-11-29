package uz.alien.voidide.runner

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import uz.alien.voidide.runner.PythonRunner.Phase

/** Runs real Python in the real `:runner` process, many times in a row. */
@RunWith(AndroidJUnit4::class)
class PythonRunnerTest {

    companion object {
        private lateinit var runner: PythonRunner

        @JvmStatic
        @BeforeClass
        fun startRunner() {
            runner = PythonRunner(InstrumentationRegistry.getInstrumentation().targetContext)
            runner.start()
        }

        @JvmStatic
        @AfterClass
        fun closeRunner() = runner.close()
    }

    @Before
    fun waitUntilReady() = awaitPhase(Phase.Ready, timeoutMs = 60_000)

    @Test
    fun printsOutput_andEveryRunGetsAFreshProcess() {
        val pids = mutableSetOf<Int>()
        repeat(5) { i ->
            awaitPhase(Phase.Ready)
            pids += runner.status.value.pid!!
            val out = runAndWait("print('run', $i)")
            assertTrue(out, out.contains("run $i"))
            assertEquals(0, runner.status.value.lastExitCode)
        }
        assertEquals("each run must use a new process", 5, pids.size)
    }

    @Test
    fun interpreterStateDoesNotLeakBetweenRuns() {
        val code = """
            import sys
            print("leaked" if hasattr(sys, "void_mark") else "clean")
            sys.void_mark = True
        """.trimIndent()
        repeat(3) {
            val out = runAndWait(code)
            assertTrue(out, out.contains("clean"))
            assertFalse(out, out.contains("leaked"))
        }
    }

    @Test
    fun inputBlocksUntilTheUserAnswers() {
        val before = runner.status.value.completedRuns
        runner.clearConsole()
        runner.run("name = input('Name: ')\nage = input('Age: ')\nprint('Hi ' + name + ', ' + age)")
        awaitPhase(Phase.WaitingInput)
        assertTrue(consoleText().contains("Name: "))
        runner.sendInput("Ali")
        await("second prompt") { runner.status.value.phase == Phase.WaitingInput && consoleText().contains("Age: ") }
        runner.sendInput("12")
        await("run finished") { runner.status.value.completedRuns > before }
        assertTrue(consoleText(), consoleText().contains("Hi Ali, 12"))
    }

    @Test
    fun debugStopsAtBreakpoints_andSteps() {
        val before = runner.status.value.completedRuns
        runner.clearConsole()
        val code = "def add(a, b):\n    s = a + b\n    return s\n\nx = 1\ny = add(x, 2)\nprint('y =', y)"
        runner.run(code, breakpoints = mapOf(PythonRunner.FILENAME to setOf(6)))
        awaitPhase(Phase.Paused)
        var pause = runner.status.value.pause!!
        assertEquals(6, pause.line)
        assertEquals(listOf("x"), pause.locals.map { it.name })
        assertEquals(null, pause.globals)

        runner.resume(PythonRunner.Step.Into, mapOf(PythonRunner.FILENAME to setOf(6)))
        await("in add") { runner.status.value.pause?.line == 2 }
        pause = runner.status.value.pause!!
        assertEquals(listOf("add", "<module>"), pause.stack.map { it.function })
        assertEquals(listOf("a" to "1", "b" to "2"), pause.locals.map { it.name to it.value })
        assertEquals(listOf("x"), pause.globals!!.map { it.name })

        runner.resume(PythonRunner.Step.Out, emptyMap())
        await("back in the module") { runner.status.value.pause?.line == 7 }
        assertEquals("3", runner.status.value.pause!!.locals.first { it.name == "y" }.value)

        runner.resume(PythonRunner.Step.Continue, emptyMap())
        await("run finished") { runner.status.value.completedRuns > before }
        assertFalse(runner.status.value.debugging)
        assertTrue(consoleText(), consoleText().contains("y = 3"))
    }

    @Test
    fun debugWithoutBreakpointsStopsAtTheFirstLine() {
        runner.run("a = 1\nb = 2", breakpoints = emptyMap())
        awaitPhase(Phase.Paused)
        assertEquals(1, runner.status.value.pause!!.line)
        runner.stop()
        awaitPhase(Phase.Ready, timeoutMs = 15_000)
    }

    @Test
    fun stopKillsAnEndlessLoop_andTheNextRunWorks() {
        runner.run("while True:\n    pass")
        awaitPhase(Phase.Running)
        SystemClock.sleep(500)
        val runsBefore = runner.status.value.completedRuns
        runner.stop()
        awaitPhase(Phase.Ready, timeoutMs = 15_000)
        assertEquals(runsBefore, runner.status.value.completedRuns)
        assertTrue(runAndWait("print('alive')").contains("alive"))
    }

    @Test
    fun tracebackShowsOnlyUserCode() {
        val out = runAndWait("def f():\n    return 1 / 0\n\nf()")
        assertTrue(out, out.contains("ZeroDivisionError"))
        assertTrue(out, out.contains("File \"main.py\", line 2"))
        assertTrue(out, out.contains("return 1 / 0"))
        assertFalse(out, out.contains("void_runner"))
        assertEquals(1, runner.status.value.lastExitCode)
    }

    @Test
    fun syntaxErrorIsReported() {
        val out = runAndWait("print('oops'")
        assertTrue(out, out.contains("SyntaxError"))
        assertFalse(out, out.contains("void_runner"))
    }

    @Test
    fun deepRecursionRaisesRecursionError() {
        val out = runAndWait("def f(n):\n    return f(n + 1)\nf(0)")
        assertTrue(out, out.contains("RecursionError"))
    }

    @Test
    fun sysExitCodeIsReturned() {
        runAndWait("import sys\nsys.exit(3)")
        assertEquals(3, runner.status.value.lastExitCode)
    }

    @Test
    fun floodOfOutputFinishes() {
        val out = runAndWait("for i in range(100_000):\n    print('line', i)\nprint('done')", timeoutMs = 120_000)
        assertTrue(out.contains("line 99999"))
        assertTrue(out.contains("done"))
    }

    @Test
    fun hugeSingleWriteDoesNotBreakIpc() {
        val out = runAndWait("print('x' * 3_000_000)\nprint('after')", timeoutMs = 60_000)
        assertTrue(out.contains("after"))
    }

    @Test
    fun unicodeSurvivesTheRoundTrip() {
        val out = runAndWait("print('oʻgʻil Привет 🐍')")
        assertTrue(out, out.contains("oʻgʻil Привет 🐍"))
    }

    @Test
    fun userThreadsFinishBeforeTheRunEnds() {
        val out = runAndWait(
            """
            import threading, time
            def work():
                time.sleep(0.3)
                print('thread done')
            threading.Thread(target=work).start()
            print('main done')
            """.trimIndent()
        )
        assertTrue(out, out.contains("thread done"))
    }

    @Test
    fun canvasFramesReachTheSinkAndAreAcknowledged() {
        var received = 0
        var lastFrameSize = 0
        val sink = object : FrameSink {
            override fun showFrame(frame: ByteArray, onDrawn: (Int) -> Unit) {
                received++
                lastFrameSize = frame.size
                onDrawn(123)
            }
        }
        runner.attachCanvas(sink)
        try {
            val out = runAndWait(
                """
                import canvas, time
                c = canvas.open(320, 480)
                t = time.perf_counter()
                for i in range(200):
                    c.clear((0, 0, 0))
                    for k in range(500):
                        c.circle(k % 320, i, 4, (255, 0, 0))
                    c.flip()
                fps = 200 / (time.perf_counter() - t)
                print("frames", canvas.stats()["frames"], "draw", canvas.stats()["draw_ms"])
                print("fps", round(fps))
                """.trimIndent(),
                timeoutMs = 60_000,
            )
            assertTrue(out, out.contains("frames 200"))
            assertTrue(out, out.contains("draw 0.123"))
            assertEquals(200, received)
            assertEquals(5 + 500 * 21, lastFrameSize)   // CLEAR + 500 x CIRCLE
            assertEquals(PythonRunner.CanvasSize(320, 480), runner.status.value.canvas)
        } finally {
            runner.detachCanvas(sink)
            runner.closeCanvas()
        }
    }

    @Test
    fun closedCanvasDoesNotBlockTheProgram() {
        // No sink and the canvas closed right away: flip() must not wait forever.
        val out = runAndWait(
            """
            import canvas
            c = canvas.open(100, 100)
            import time; time.sleep(0.2)
            for i in range(50):
                c.clear((0, 0, 0))
                c.flip()
            print("done")
            """.trimIndent().also { runner.closeCanvasSoon() },
        )
        assertTrue(out, out.contains("done"))
    }

    private fun PythonRunner.closeCanvasSoon() = Thread {
        // Running: run() has already reset the previous program's canvas.
        await("canvas open") { status.value.phase == Phase.Running && status.value.canvas != null }
        closeCanvas()
    }.start()

    @Test
    fun oversizedFrameRaisesAClearError() {
        val out = runAndWait(
            """
            import canvas
            c = canvas.open(100, 100)
            for i in range(30000):
                c.circle(1, 1, 1, (1, 1, 1))
            c.flip()
            """.trimIndent().also { runner.closeCanvasSoon() },
        )
        assertTrue(out, out.contains("frame too big"))
    }

    /** No token needed: the libraries, pydantic's Rust core and a real request to Telegram's API. */
    private val AIOGRAM_CHECK = """
        import time
        import aiogram, pydantic, pydantic_core, aiohttp
        from aiogram import Bot
        from aiogram.types import Message
        from aiogram.exceptions import TelegramUnauthorizedError

        m = Message.model_validate({"message_id": 1, "date": 0,
                      "chat": {"id": 1, "type": "private"}, "text": "hello"})
        print("pydantic (Rust) works:", m.text, m.chat.type)

        import asyncio

        async def check():
          bot = Bot("123456:" + "A" * 35)   # a fake token on purpose
          try:
            await bot.get_me()
          except TelegramUnauthorizedError as e:
            print("Telegram API answered: the fake token was refused ->", e.message)
          finally:
            await bot.session.close()

        asyncio.run(check())
    """.trimIndent()

    @Test
    fun aiogramImportsAndReachesTelegram() {
        // Needs network. Real HTTPS request with a fake token: Telegram must answer 401.
        val out = runAndWait(AIOGRAM_CHECK, timeoutMs = 120_000)
        assertTrue(out, out.contains("pydantic (Rust) works: hello private"))
        assertTrue(out, out.contains("Telegram API answered"))
        assertEquals(0, runner.status.value.lastExitCode)
    }

    @Test
    fun preloadedModulesImportInstantly() {
        runner.setPreloadHint(listOf("aiogram"))
        try {
            await("aiogram preloaded", 120_000) { "aiogram" in runner.status.value.preloaded }
            val out = runAndWait(
                "import time\nt = time.perf_counter()\nimport aiogram\n" +
                    "print('import_ms', round((time.perf_counter() - t) * 1000))"
            )
            val ms = Regex("import_ms (\\d+)").find(out)!!.groupValues[1].toInt()
            assertTrue("aiogram import took $ms ms after preload", ms < 200)
        } finally {
            runner.setPreloadHint(emptyList())
        }
    }

    @Test
    fun outputFollowedBySilenceShowsUpWhileRunning() {
        // The output pump must deliver a print() followed by sleep() right away,
        // not only when the program ends ("Sekin chiqish" sample).
        awaitPhase(Phase.Ready)
        runner.clearConsole()
        val before = runner.status.value.completedRuns
        runner.run("import time\nprint('first')\ntime.sleep(3)\nprint('second')")
        await("first line while running", 2_000) { consoleText().contains("first") }
        assertEquals(Phase.Running, runner.status.value.phase)
        assertFalse(consoleText().contains("second"))
        await("run finished") { runner.status.value.completedRuns > before }
        assertTrue(consoleText().contains("second"))
    }

    @Test
    fun envReachesTheProgram() {
        val before = runner.status.value.completedRuns
        awaitPhase(Phase.Ready)
        runner.clearConsole()
        runner.run("import os\nprint('token=' + os.environ['BOT_TOKEN'])", mapOf("BOT_TOKEN" to "42:abc"))
        await("run finished") { runner.status.value.completedRuns > before }
        assertTrue(consoleText(), consoleText().contains("token=42:abc"))
    }

    @Test
    fun userCodeRunsOnPythonsMainThread() {
        // aiogram's start_polling() installs signal handlers, which only works on
        // the thread that started Python. RunnerService must keep it that way.
        val out = runAndWait(
            """
            import asyncio, signal
            async def main():
                try:
                    asyncio.get_running_loop().add_signal_handler(signal.SIGINT, lambda: None)
                    print("installed")
                except NotImplementedError:
                    print("not supported")
            asyncio.run(main())
            """.trimIndent()
        )
        assertTrue(out, out.contains("installed"))
    }

    // --- helpers -------------------------------------------------------

    private fun runAndWait(code: String, timeoutMs: Long = 30_000): String {
        awaitPhase(Phase.Ready)
        runner.clearConsole()
        val before = runner.status.value.completedRuns
        runner.run(code)
        await("run finished", timeoutMs) { runner.status.value.completedRuns > before }
        return consoleText()
    }

    private fun consoleText() = runner.console.value.joinToString("\n") { it.text }

    private fun awaitPhase(phase: Phase, timeoutMs: Long = 30_000) =
        await("phase $phase", timeoutMs) { runner.status.value.phase == phase }

    private fun await(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > deadline) {
                fail("Timed out waiting for $what; status=${runner.status.value}\n${consoleText()}")
            }
            SystemClock.sleep(20)
        }
    }
}
