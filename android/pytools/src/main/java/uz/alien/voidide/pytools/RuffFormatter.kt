package uz.alien.voidide.pytools

import android.content.Context
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The "format file" button: runs ruff (Astral's Rust formatter) on the code.
 *
 * ruff ships as jniLibs/<abi>/libruff.so (tools/fetch_tools.py) and is run
 * from nativeLibraryDir, like ty. Like ty it does not run on x86_64
 * (emulators): its musl build calls poll(), which the app seccomp filter kills.
 *
 * [format] blocks (tens of ms): call it off the main thread.
 */
class RuffFormatter(context: Context) {

    sealed interface Outcome {
        data class Formatted(val text: String, val ms: Long) : Outcome
        /** The code does not parse: ruff's own words (English), [line] is 1-based when it says it. */
        data class Failed(val message: String, val line: Int?) : Outcome
        /** ruff could not be used; [detail] is for logs. */
        data class Unavailable(val reason: ToolUnavailable, val detail: String? = null) : Outcome
    }

    private val app = context.applicationContext

    fun format(code: String): Outcome {
        if (Build.SUPPORTED_ABIS.firstOrNull() == "x86_64") return Outcome.Unavailable(ToolUnavailable.UnsupportedAbi)
        val ruff = File(app.applicationInfo.nativeLibraryDir, "libruff.so")
        if (!ruff.exists()) return Outcome.Unavailable(ToolUnavailable.NotInstalled)
        val started = SystemClock.elapsedRealtime()
        return try {
            val p = ProcessBuilder(
                ruff.path, "format",
                "--isolated",                              // no config files from the project
                "--config", "indent-width = $INDENT_WIDTH", // the editor's 2 spaces
                "--no-cache",
                "--stdin-filename", "main.py", "-",
            ).directory(app.cacheDir).start()
            // Write and read on separate threads: a big file could fill one pipe.
            val writer = Thread {
                p.outputStream.use { it.write(code.toByteArray(Charsets.UTF_8)) }
            }.also { it.start() }
            val errors = StringBuilder()
            val errorReader = Thread {
                errors.append(p.errorStream.bufferedReader(Charsets.UTF_8).readText())
            }.also { it.start() }
            // A watchdog instead of waitFor(timeout), which needs API 26: past the limit it
            // stops ruff, and the reads below end at once
            val finished = CountDownLatch(1)
            val timedOut = AtomicBoolean(false)
            Thread {
                if (!finished.await(TIMEOUT_S, TimeUnit.SECONDS)) {
                    timedOut.set(true)
                    p.destroy()
                }
            }.also { it.isDaemon = true; it.start() }
            val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText()
            p.waitFor()
            finished.countDown()
            if (timedOut.get()) return Outcome.Unavailable(ToolUnavailable.TimedOut)
            writer.join()
            errorReader.join()
            if (p.exitValue() == 0) Outcome.Formatted(out, SystemClock.elapsedRealtime() - started)
            else parseError(errors.toString())
        } catch (e: Exception) {
            Outcome.Unavailable(ToolUnavailable.NotStarted, e.message)
        }
    }

    companion object {
        const val INDENT_WIDTH = 2   // = EditorAssist.INDENT
        private const val TIMEOUT_S = 10L

        // "error: Failed to parse main.py:3:5: Expected ':', found newline"
        private val PARSE_ERROR = Regex("""main\.py:(\d+):\d+: (.+)""")

        fun parseError(stderr: String): Outcome.Failed {
            val m = PARSE_ERROR.find(stderr)
            return if (m != null) Outcome.Failed(m.groupValues[2].trim(), m.groupValues[1].toInt())
            else Outcome.Failed(stderr.trim().removePrefix("error:").trim().ifEmpty { "unknown error" }, null)
        }

        /**
         * Where the cursor goes after formatting: after the same number of
         * non-whitespace characters as before (formatting only moves spaces,
         * newlines, quotes and commas around, so this lands on the same spot
         * in almost every case).
         */
        fun mapCursor(old: String, cursor: Int, new: String): Int {
            val target = (0 until cursor.coerceAtMost(old.length)).count { !old[it].isWhitespace() }
            if (target == 0) return 0
            var seen = 0
            for (i in new.indices) {
                if (!new[i].isWhitespace() && ++seen == target) return i + 1
            }
            return new.length
        }
    }
}
