package uz.alien.voidide.runner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlTest {

    @Test
    fun uvicornAnnouncement() {
        assertEquals(
            "http://127.0.0.1:8000",
            PythonRunner.serverUrlIn("INFO:     Uvicorn running on http://127.0.0.1:8000 (Press CTRL+C to quit)\n"),
        )
        // Listening on all interfaces: the app still opens it on the loopback address.
        assertEquals("http://127.0.0.1:5000", PythonRunner.serverUrlIn("Uvicorn running on http://0.0.0.0:5000 (Press"))
    }

    @Test
    fun standardLibraryHttpServer() {
        assertEquals(
            "http://127.0.0.1:8080",
            PythonRunner.serverUrlIn("Serving HTTP on 0.0.0.0 port 8080 (http://0.0.0.0:8080/) ...\n"),
        )
    }

    @Test
    fun ordinaryOutputIsNotAServer() {
        assertNull(PythonRunner.serverUrlIn("print('running on my phone')"))
    }
}
