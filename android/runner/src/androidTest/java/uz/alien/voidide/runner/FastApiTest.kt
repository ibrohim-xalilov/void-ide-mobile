package uz.alien.voidide.runner

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import uz.alien.voidide.runner.PythonRunner.Phase
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.URL

/**
 * A FastAPI + SQLite program as a real server on the phone, called over
 * HTTP from the app process (which also proves plain http:// to 127.0.0.1 is
 * allowed by the network security config).
 */
@RunWith(AndroidJUnit4::class)
class FastApiTest {

    companion object {
        private lateinit var runner: PythonRunner
        /** A todo API on FastAPI and SQLite, served on the phone itself. */
        private val SAMPLE = """
            from fastapi import FastAPI
            from sqlalchemy import String, create_engine, select
            from sqlalchemy.orm import DeclarativeBase, Mapped, Session, mapped_column
            import uvicorn

            engine = create_engine("sqlite:///todo.db", connect_args={"check_same_thread": False})


            class Base(DeclarativeBase):
              pass


            class Todo(Base):
              __tablename__ = "todos"
              id: Mapped[int] = mapped_column(primary_key=True)
              title: Mapped[str] = mapped_column(String(200))
              done: Mapped[bool] = mapped_column(default=False)


            Base.metadata.create_all(engine)
            app = FastAPI(title="Todo")


            @app.get("/")
            def home():
              return {"hello": "FastAPI on a phone", "docs": "/docs"}


            @app.post("/todos")
            def add_todo(title: str):
              with Session(engine) as s:
                todo = Todo(title=title)
                s.add(todo)
                s.commit()
                return {"id": todo.id, "title": todo.title, "done": todo.done}


            @app.get("/todos")
            def list_todos():
              with Session(engine) as s:
                return [{"id": t.id, "title": t.title, "done": t.done} for t in s.scalars(select(Todo))]


            uvicorn.run(app, host="127.0.0.1", port=8000)
        """.trimIndent()

        @JvmStatic
        @BeforeClass
        fun start() {
            runner = PythonRunner(InstrumentationRegistry.getInstrumentation().targetContext).also { it.start() }
        }

        @JvmStatic
        @AfterClass
        fun stop() = runner.close()
    }

    private fun waitFor(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > deadline) {
                fail("Timed out: $what\n${runner.console.value.joinToString("\n") { it.text }}")
            }
            SystemClock.sleep(50)
        }
    }

    private fun http(method: String, path: String): Pair<Int, String> {
        val c = URL("http://127.0.0.1:8000$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 5_000
        c.readTimeout = 10_000
        return try {
            val code = c.responseCode
            code to (if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    /** Runs the sample and returns how long until the server announced itself. */
    private fun startServer(): Long {
        waitFor("runner ready", 120_000) { runner.status.value.phase == Phase.Ready }
        val t0 = SystemClock.elapsedRealtime()
        runner.run(SAMPLE)
        waitFor("server up", 120_000) { runner.status.value.serverUrl != null }
        return SystemClock.elapsedRealtime() - t0
    }

    private fun stopServer() {
        runner.stop()
        waitFor("stopped") { runner.status.value.phase == Phase.Ready && runner.status.value.serverUrl == null }
    }

    @Test
    fun serverAnswersStoresInSqliteAndStops() {
        // A clean database for this test.
        waitFor("runner ready", 120_000) { runner.status.value.phase == Phase.Ready }
        val before = runner.status.value.completedRuns
        runner.run("import os\nif os.path.exists('todo.db'):\n  os.remove('todo.db')")
        waitFor("cleanup") { runner.status.value.completedRuns > before }

        val startup = startServer()
        Log.i("FastApiTest", "run -> server up: $startup ms")
        assertEquals("http://127.0.0.1:8000", runner.status.value.serverUrl)

        val (code, home) = http("GET", "/")
        assertEquals(200, code)
        assertTrue(home, home.contains("FastAPI on a phone"))

        assertEquals(200, http("POST", "/todos?title=Bread").first)
        assertEquals(200, http("POST", "/todos?title=Milk").first)
        val (_, list) = http("GET", "/todos")
        assertTrue(list, list.contains("\"title\":\"Bread\"") && list.contains("\"title\":\"Milk\""))

        val (docsCode, docs) = http("GET", "/docs")
        assertEquals(200, docsCode)
        assertTrue(docs.contains("swagger", ignoreCase = true))

        // The console shows the request log.
        assertTrue(runner.console.value.any { "GET /todos" in it.text })

        stopServer()
        try {
            http("GET", "/")
            fail("server still answers after Stop")
        } catch (_: ConnectException) {
            // expected: the process and its port are gone
        }

        // Run again: the port is free and the data is still in todo.db.
        val second = startServer()
        Log.i("FastApiTest", "second start: $second ms")
        val (_, again) = http("GET", "/todos")
        assertTrue(again, again.contains("\"title\":\"Bread\""))
        stopServer()
    }
}
