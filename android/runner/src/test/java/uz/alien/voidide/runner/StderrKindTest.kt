package uz.alien.voidide.runner

import org.junit.Assert.assertEquals
import org.junit.Test
import uz.alien.voidide.runner.PythonRunner.ErrKind

class StderrKindTest {

    @Test
    fun serverLogsAreNotErrors() {
        // uvicorn 0.54 without colours (stderr is not a terminal).
        assertEquals(ErrKind.Info, PythonRunner.stderrKind("INFO:     Started server process [4211]"))
        assertEquals(ErrKind.Info, PythonRunner.stderrKind("INFO:     Uvicorn running on http://127.0.0.1:8000 (Press CTRL+C to quit)"))
        // logging.basicConfig() default format.
        assertEquals(ErrKind.Info, PythonRunner.stderrKind("INFO:root:bot started"))
        assertEquals(ErrKind.Info, PythonRunner.stderrKind("DEBUG:asyncio:Using selector"))
    }

    @Test
    fun warnings() {
        assertEquals(ErrKind.Warning, PythonRunner.stderrKind("WARNING:  Invalid HTTP request received."))
        assertEquals(ErrKind.Warning, PythonRunner.stderrKind("main.py:3: DeprecationWarning: old api"))
        assertEquals(ErrKind.Warning, PythonRunner.stderrKind("main.py:12: UserWarning: careful"))
    }

    @Test
    fun everythingElseIsAnError() {
        assertEquals(ErrKind.Error, PythonRunner.stderrKind("ERROR:    Exception in ASGI application"))
        assertEquals(ErrKind.Error, PythonRunner.stderrKind("Traceback (most recent call last):"))
        assertEquals(ErrKind.Error, PythonRunner.stderrKind("  File \"main.py\", line 3, in <module>"))
        assertEquals(ErrKind.Error, PythonRunner.stderrKind("NameError: name 'x' is not defined"))
        assertEquals(ErrKind.Error, PythonRunner.stderrKind("  INFO: indented is not a log line"))
    }
}
