package uz.alien.voidide.runner

/** Messages exchanged between the app process and the `:runner` process. */
internal object Protocol {
    // App -> runner
    const val MSG_HELLO = 1          // replyTo = app messenger
    const val MSG_RUN = 2            // KEY_CODE, KEY_CWD, KEY_ENV, KEY_DEBUG (absent: a plain run)
    const val MSG_INPUT = 3          // KEY_TEXT: one line, without "\n"
    const val MSG_OUTPUT_ACK = 4     // one per MSG_OUTPUT received (flow control)
    const val MSG_FRAME_ACK = 5      // arg1 = draw time in µs (-1: not drawn); one per MSG_FRAME
    const val MSG_PRELOAD = 6        // KEY_MODULES: import these while idle, before the run
    const val MSG_RESUME = 7         // KEY_STEP, KEY_BREAKPOINTS: the next step of a paused program
    const val MSG_GAME_INPUT = 8     // KEY_TEXT: one JSON object for nanogame (touch, keys, tilt, size...)

    // Runner -> app
    const val MSG_READY = 10         // arg1 = pid, KEY_PY_VERSION, KEY_WARMUP_MS
    const val MSG_FATAL = 11         // KEY_TEXT: Python could not start
    const val MSG_OUTPUT = 12        // KEY_STREAM ("out" | "err"), KEY_TEXT
    const val MSG_INPUT_REQUEST = 13 // program is blocked in input(); KEY_TEXT: "main.py:6" (Debug runs)
    const val MSG_FINISHED = 14      // arg1 = exit code, KEY_DURATION_MS
    const val MSG_CANVAS_OPEN = 15   // arg1 = width, arg2 = height (logical pixels)
    const val MSG_FRAME = 16         // KEY_FRAME: packed draw commands, see python/canvas/__init__.py
    const val MSG_PRELOADED = 17     // KEY_MODULES, KEY_DURATION_MS
    const val MSG_PAUSED = 18        // KEY_TEXT: JSON of the stop (see _Debugger._snapshot in void_runner.py)
    const val MSG_GAME_OPEN = 19     // nanogame's window opens; arg1/arg2 = 1 if the program reads keys (the pult) / tilt, KEY_TEXT = project folder
    const val MSG_GAME_EVENT = 20    // KEY_TEXT: JSON from nanogame (sound, vibrate, hint...); its frames are MSG_FRAME

    const val KEY_CODE = "code"
    const val KEY_CWD = "cwd"
    const val KEY_ENV = "env"        // JSON object: extra environment variables (e.g. BOT_TOKEN)
    const val KEY_TEXT = "text"
    const val KEY_STREAM = "stream"
    const val KEY_PY_VERSION = "py_version"
    const val KEY_WARMUP_MS = "warmup_ms"
    const val KEY_DURATION_MS = "duration_ms"
    const val KEY_FRAME = "frame"
    const val KEY_MODULES = "modules"  // comma-separated module names
    const val KEY_DEBUG = "debug"    // JSON: {"breakpoints": {"main.py": [3, 7]}}, lines from 1
    const val KEY_STEP = "step"      // "continue" | "step" | "over" | "out"
    const val KEY_BREAKPOINTS = "breakpoints"  // JSON: {"main.py": [3, 7]}

    /** OUTPUT messages the runner may send before it waits for an ACK. */
    const val OUTPUT_CREDITS = 4

    /**
     * Frames the runner may send before the previous one is drawn. With 1, Python
     * builds frame N+1 while the app draws frame N, and runs at the display's pace.
     */
    const val FRAME_CREDITS = 1

    /** nanogame paces itself (60 a second): two frames may be on their way while one is drawn. */
    const val GAME_FRAME_CREDITS = 2

    /** Binder transactions must stay well under 1 MB. */
    const val MAX_FRAME_BYTES = 512 * 1024

    /** Characters per OUTPUT message; keeps every Binder transaction small. */
    const val OUTPUT_CHUNK = 16 * 1024
}
