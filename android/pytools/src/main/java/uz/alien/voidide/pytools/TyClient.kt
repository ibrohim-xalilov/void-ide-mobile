package uz.alien.voidide.pytools

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import uz.alien.voidide.editor.assist.CompletionContext
import uz.alien.voidide.editor.assist.CompletionRanker
import uz.alien.voidide.editor.assist.LspEdit
import uz.alien.voidide.editor.assist.Suggestion
import java.io.BufferedInputStream
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Completions and errors for the editor, from ty (Astral's Rust type checker)
 * running as an LSP server next to the app.
 *
 * ty ships as jniLibs/<abi>/libty.so (tools/fetch_tools.py), because Android only
 * lets an app execute files from its nativeLibraryDir. It does not run on
 * x86_64 (emulators): its musl build calls poll(), which the app seccomp
 * filter forbids. Then [State.available] is false and the editor simply has
 * no suggestions.
 *
 * Library sources (pip packages, our own Python modules) come from outside as
 * [extraPaths]: this module does not know where the runner keeps them.
 *
 * A completion that does not arrive within [timeoutMs] is cancelled
 * ($/cancelRequest) and shows nothing: on a slow phone a late suggestion is
 * worse than none.
 *
 * Public methods may be called from any thread; work happens on the main thread.
 */
class TyClient(
    context: Context,
    /** The project folder: ty's workspace root, where the program runs. */
    projectDir: File,
    /** Folders of library sources ty reads besides the project (the runner's packages). */
    private val extraPaths: List<File> = emptyList(),
    /** A completion slower than this is cancelled and shows nothing. */
    @Volatile var timeoutMs: Long = 300,
    private val debounceMs: Long = 120,
) {
    /** An error or warning; positions are LSP (0-based line, UTF-16 character). */
    data class Diagnostic(
        val line: Int,
        val message: String,
        val severity: Int,
        val startChar: Int = 0,
        val endLine: Int = line,
        val endChar: Int = startChar,
    )

    data class State(
        /** null while starting. */
        val available: Boolean? = null,
        /** Why ty is not there (when [available] is false); [unavailableDetail] is for logs. */
        val unavailableReason: ToolUnavailable? = null,
        val unavailableDetail: String? = null,
        val startupMs: Long? = null,
        val suggestions: List<Suggestion> = emptyList(),
        /** Round trip of the last answered completion. */
        val lastMs: Long? = null,
        /** The last completion took longer than the limit and was cancelled. */
        val timedOut: Boolean = false,
        val diagnostics: List<Diagnostic> = emptyList(),
    )

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "ty-writer") }
    /**
     * Canonical: filesDir is /data/user/0/… but resolved project files are /data/data/…;
     * ty reports no errors for a document it thinks is outside the workspace.
     */
    private val projectDir: File = projectDir.canonicalFile
    private var documentUri = "file://" + File(this.projectDir, "main.py").path

    // How often each name was picked: frequent picks rise in the list.
    private val usagePrefs = app.getSharedPreferences("completion_usage", Context.MODE_PRIVATE)
    private val usage = HashMap<String, Int>().apply {
        usagePrefs.all.forEach { (k, v) -> if (v is Int) put(k, v) }
    }

    /** The last raw completion items from ty, for tests and tuning the ranking. */
    @Volatile var lastRawItems: JSONArray? = null
        private set

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    // Reader thread puts callbacks here; they run on the main thread.
    private val pending = ConcurrentHashMap<Int, (JSONObject) -> Unit>()

    // Main thread only.
    private var process: Process? = null
    private var output: OutputStream? = null
    private var nextId = 0
    private var started = false
    private var closed = false
    private var sentText: String? = null
    private var version = 0
    private var inflight: Int? = null
    private var inflightAt = 0L
    /** Gets the ranked answer of the in-flight request, or null if it timed out or was replaced. */
    private var inflightCallback: ((List<Suggestion>?) -> Unit)? = null
    private var debounced: Runnable? = null
    private var diagnosticsDebounced: Runnable? = null
    /** The text to check for errors as soon as ty has started. */
    private var waitingDiagnostics: String? = null
    private var timeout: Runnable? = null
    /** Libraries ty has answered for already (the warm-up loads `os`). */
    private val warmLibraries = mutableSetOf("os")
    /** Where the last completion timed out ([placeKey]): the next one there may wait longer. */
    private var slowPlace: String? = null

    fun start() = onMain {
        if (started || closed) return@onMain
        started = true
        Thread(::launch, "ty-start").start()
    }

    /** The editor changed: suggest for the identifier before [cursor], after a short pause. */
    fun onEdit(text: String, cursor: Int) = onMain {
        if (closed) return@onMain
        debounced?.let(main::removeCallbacks)
        scheduleDiagnostics(text)
        if (_state.value.available != true || !CompletionContext.analyze(text, cursor).wantsSuggestions) {
            clearSuggestions()
            return@onMain
        }
        debounced = Runnable { requestCompletion(text, cursor) }.also { main.postDelayed(it, debounceMs) }
    }

    /**
     * Ranked suggestions for [cursor] in [text], now (no debounce): for the code
     * editor's completion popup, which asks on every key itself. [onResult] runs
     * on the main thread with null if the answer was too slow or a newer request
     * replaced this one. Errors are refreshed separately ([updateText]).
     */
    fun complete(text: String, cursor: Int, onResult: (List<Suggestion>?) -> Unit) = onMain {
        if (closed) return@onMain onResult(null)
        debounced?.let(main::removeCallbacks)
        if (!CompletionContext.analyze(text, cursor).wantsSuggestions) {
            cancelInflight()
            return@onMain onResult(emptyList())
        }
        requestCompletion(text, cursor, onResult)
    }

    /** A function's signature while the cursor is in its call: `range(start, stop, step)`. */
    data class Signature(
        val label: String,
        /** Each parameter's place in [label]. */
        val parameters: List<IntRange>,
        /** The parameter being typed, an index into [parameters]; null if unknown. */
        val active: Int?,
    )

    /**
     * The signature of the call around [cursor] in [text], or null (not in a call, ty
     * unavailable, or slower than the completion time limit). [onResult] runs on the main thread.
     */
    fun signatureHelp(text: String, cursor: Int, onResult: (Signature?) -> Unit) = onMain {
        if (closed || _state.value.available != true) return@onMain onResult(null)
        syncDocument(text)
        val (line, character) = position(text, cursor)
        var answered = false
        val giveUp = Runnable { if (!answered) { answered = true; onResult(null) } }
        main.postDelayed(giveUp, timeoutMs)
        send("textDocument/signatureHelp", JSONObject()
            .put("textDocument", JSONObject().put("uri", documentUri))
            .put("position", JSONObject().put("line", line).put("character", character))) { response ->
            main.removeCallbacks(giveUp)
            if (answered) return@send
            answered = true
            onResult(if (text == sentText) parseSignature(response.opt("result"), argumentIndex(text, cursor)) else null)
        }
    }

    /** The text changed: refresh errors after a pause (no suggestions). */
    fun updateText(text: String) = onMain {
        if (!closed) scheduleDiagnostics(text)
    }

    /** The editor switched to [file] (in the project): completions and errors follow it. */
    fun openDocument(file: File) = onMain {
        val uri = "file://" + file.canonicalFile.path
        if (uri == documentUri) return@onMain
        cancelInflight()
        if (sentText != null && _state.value.available == true) {
            notify("textDocument/didClose", JSONObject().put("textDocument", JSONObject().put("uri", documentUri)))
        }
        documentUri = uri
        sentText = null
        _state.update { it.copy(suggestions = emptyList(), diagnostics = emptyList(), timedOut = false) }
    }

    fun clearSuggestions() = onMain {
        debounced?.let(main::removeCallbacks)
        cancelInflight()
        _state.update { it.copy(suggestions = emptyList(), timedOut = false) }
    }

    /** The user picked [s]: remember it, so it ranks higher next time. */
    fun recordPick(s: Suggestion) = onMain {
        val count = (usage[s.label] ?: 0) + 1
        usage[s.label] = count
        usagePrefs.edit().putInt(s.label, count).apply()
    }

    fun close() = onMain {
        if (closed) return@onMain
        closed = true
        // Pending timers would write to the stopped server.
        listOfNotNull(debounced, diagnosticsDebounced, timeout).forEach(main::removeCallbacks)
        inflightCallback?.let { inflightCallback = null; it(null) }
        val p = process ?: return@onMain
        send("shutdown", null) {}
        notify("exit", null)
        writer.execute { runCatching { p.waitFor() }; p.destroy() }
        writer.shutdown()
    }

    // --- Process ------------------------------------------------------------

    private fun launch() {
        val t0 = SystemClock.elapsedRealtime()
        if (android.os.Build.SUPPORTED_ABIS.firstOrNull() == "x86_64") {
            // Its musl build calls poll(), which the app seccomp filter kills (SIGSYS);
            // so it is not even shipped for x86_64 (tools/fetch_tools.py).
            return unavailable(ToolUnavailable.UnsupportedAbi)
        }
        val ty = File(app.applicationInfo.nativeLibraryDir, "libty.so")
        if (!ty.exists()) return unavailable(ToolUnavailable.NotInstalled)
        try {
            projectDir.mkdirs()
            // TOML, not JSON: org.json would write "\/", which TOML rejects.
            val tomlPaths = extraPaths.joinToString(", ") { file ->
                "\"" + file.path.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            }
            File(projectDir, "ty.toml").writeText(
                "[environment]\npython-version = \"3.13\"\nextra-paths = [$tomlPaths]\n"
            )
            val p = ProcessBuilder(ty.path, "server")
                .directory(projectDir)
                .also { it.environment()["HOME"] = app.filesDir.path }
                .start()
            // ty's log, read so its pipe never fills (redirectError(File) needs API 26)
            Thread({
                runCatching {
                    p.errorStream.use { e -> File(app.cacheDir, "ty_stderr.log").outputStream().use { e.copyTo(it) } }
                }
            }, "ty-stderr").start()
            onMain { process = p; output = p.outputStream }
            Thread({ readLoop(p) }, "ty-reader").start()
        } catch (e: Exception) {
            return unavailable(ToolUnavailable.NotStarted, e.message)
        }
        val params = JSONObject()
            .put("processId", android.os.Process.myPid())
            .put("rootUri", "file://" + projectDir.path)
            .put("workspaceFolders", JSONArray().put(JSONObject()
                .put("uri", "file://" + projectDir.path).put("name", "project")))
            .put("capabilities", JSONObject()
                .put("general", JSONObject().put("positionEncodings", JSONArray().put("utf-16")))
                .put("textDocument", JSONObject()
                    .put("completion", JSONObject().put("completionItem", JSONObject()))
                    .put("diagnostic", JSONObject())
                    .put("signatureHelp", JSONObject().put("signatureInformation", JSONObject()
                        .put("parameterInformation", JSONObject().put("labelOffsetSupport", true))))))
        onMain {
            send("initialize", params) { response ->
                if (response.has("error")) return@send unavailable(ToolUnavailable.NotStarted, "initialize: ${response.opt("error")}")
                notify("initialized", JSONObject())
                // The first completion loads the builtins (~700 ms on a budget
                // phone, over the time limit): do it now, before the user types.
                // Then `os.`, the module learners reach for first (its stubs load on first use).
                syncDocument("pri")
                send("textDocument/completion", JSONObject()
                    .put("textDocument", JSONObject().put("uri", documentUri))
                    .put("position", JSONObject().put("line", 0).put("character", 3))) {
                    syncDocument("import os\nos.")
                    send("textDocument/completion", JSONObject()
                        .put("textDocument", JSONObject().put("uri", documentUri))
                        .put("position", JSONObject().put("line", 1).put("character", 3))) {
                        _state.update { it.copy(available = true, startupMs = SystemClock.elapsedRealtime() - t0) }
                        waitingDiagnostics?.let { waitingDiagnostics = null; if (!closed) scheduleDiagnostics(it) }
                    }
                }
            }
        }
    }

    private fun readLoop(p: Process) {
        val input = BufferedInputStream(p.inputStream)
        try {
            while (true) {
                var length = -1
                while (true) {
                    val line = readHeaderLine(input) ?: throw java.io.EOFException()
                    if (line.isEmpty()) break
                    if (line.startsWith("content-length:", ignoreCase = true)) {
                        length = line.substringAfter(':').trim().toInt()
                    }
                }
                val body = ByteArray(length)
                var read = 0
                while (read < length) {
                    val n = input.read(body, read, length - read)
                    if (n < 0) throw java.io.EOFException()
                    read += n
                }
                dispatch(JSONObject(String(body, Charsets.UTF_8)))
            }
        } catch (e: Exception) {
            val code = runCatching { p.waitFor() }.getOrNull()
            if (!closed) unavailable(ToolUnavailable.Stopped, "exit code $code")
        }
    }

    private fun readHeaderLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
    }

    private fun dispatch(msg: JSONObject) {
        val id = msg.opt("id")
        val method = msg.optString("method", "")
        when {
            method.isNotEmpty() && id != null -> {
                // A request from the server: answer so it does not wait.
                val result: Any = if (method == "workspace/configuration") {
                    JSONArray().apply {
                        repeat(msg.optJSONObject("params")?.optJSONArray("items")?.length() ?: 0) { put(JSONObject()) }
                    }
                } else JSONObject.NULL
                write(JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result))
            }
            id is Int -> pending.remove(id)?.let { callback -> main.post { callback(msg) } }
            method == "textDocument/publishDiagnostics" -> {
                val params = msg.optJSONObject("params") ?: return
                if (params.optString("uri") != documentUri) return
                val items = params.optJSONArray("diagnostics") ?: JSONArray()
                main.post { showDiagnostics(items) }
            }
        }
    }

    private fun unavailable(reason: ToolUnavailable, detail: String? = null) = onMain {
        _state.update {
            it.copy(available = false, unavailableReason = reason, unavailableDetail = detail, suggestions = emptyList())
        }
    }

    // --- LSP messages (main thread) -----------------------------------------

    private fun send(method: String, params: Any?, onResponse: (JSONObject) -> Unit): Int {
        val id = ++nextId
        pending[id] = onResponse
        write(JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", params ?: JSONObject.NULL))
        return id
    }

    private fun notify(method: String, params: Any?) {
        write(JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params ?: JSONObject.NULL))
    }

    private fun write(msg: JSONObject) {
        val out = output ?: return
        if (writer.isShutdown) return   // closed: the server is gone
        val body = msg.toString().toByteArray(Charsets.UTF_8)
        writer.execute {
            runCatching {
                out.write("Content-Length: ${body.size}\r\n\r\n".toByteArray(Charsets.US_ASCII))
                out.write(body)
                out.flush()
            }
        }
    }

    private fun syncDocument(text: String) {
        if (text == sentText) return
        version++
        if (sentText == null) {
            notify("textDocument/didOpen", JSONObject().put("textDocument", JSONObject()
                .put("uri", documentUri).put("languageId", "python").put("version", version).put("text", text)))
        } else {
            notify("textDocument/didChange", JSONObject()
                .put("textDocument", JSONObject().put("uri", documentUri).put("version", version))
                .put("contentChanges", JSONArray().put(JSONObject().put("text", text))))
        }
        sentText = text
    }

    private fun requestCompletion(text: String, cursor: Int, onResult: ((List<Suggestion>?) -> Unit)? = null) {
        if (_state.value.available != true) return onResult?.invoke(null) ?: Unit
        cancelInflight()
        inflightCallback = onResult
        syncDocument(text)
        val (line, character) = position(text, cursor)
        val context = CompletionContext.analyze(text, cursor)
        val startedAt = SystemClock.elapsedRealtime()
        // A first lookup can be slow: a library loads (sqlalchemy ~1 s on a budget phone),
        // an object's type is inferred (`app.` ~0.4 s). Cancelled at 300 ms it would start
        // over on every key and never arrive. So a library's first lookup, and the next
        // request at a place that just timed out, may take longer, once.
        val library = libraryAt(text, cursor)?.takeIf { it !in warmLibraries }
        val place = placeKey(text, cursor)
        val cold = library != null || place == slowPlace
        val id = send("textDocument/completion", JSONObject()
            .put("textDocument", JSONObject().put("uri", documentUri))
            .put("position", JSONObject().put("line", line).put("character", character))) { response ->
            if (response.has("result")) {
                if (library != null) warmLibraries += library
                if (place == slowPlace) slowPlace = null
            }
            onCompletion(response, context, startedAt)
        }
        inflight = id
        inflightAt = startedAt
        timeout = Runnable {
            if (inflight == id) {
                slowPlace = place
                cancelInflight()
                _state.update { it.copy(suggestions = emptyList(), timedOut = true, lastMs = null) }
            }
        }.also { main.postDelayed(it, if (cold) maxOf(timeoutMs, COLD_LIBRARY_TIMEOUT_MS) else timeoutMs) }
    }

    private fun onCompletion(response: JSONObject, context: CompletionContext, startedAt: Long) {
        val id = response.optInt("id")
        if (id != inflight) return   // cancelled or replaced
        inflight = null
        timeout?.let(main::removeCallbacks)
        val result = response.opt("result")
        val items = when (result) {
            is JSONObject -> result.optJSONArray("items")
            is JSONArray -> result
            else -> null
        } ?: JSONArray()
        lastRawItems = items
        val raw = (0 until items.length()).map { toRawItem(items.getJSONObject(it)) }
        val suggestions = CompletionRanker.rank(raw, context, usage)
        _state.update {
            it.copy(suggestions = suggestions, timedOut = false, lastMs = SystemClock.elapsedRealtime() - startedAt)
        }
        inflightCallback?.let { inflightCallback = null; it(suggestions) }
    }

    private fun toRawItem(item: JSONObject): CompletionRanker.RawItem {
        val extra = item.optJSONArray("additionalTextEdits")?.let { arr ->
            (0 until arr.length()).map { i ->
                val e = arr.getJSONObject(i)
                val r = e.getJSONObject("range")
                val s = r.getJSONObject("start")
                val en = r.getJSONObject("end")
                LspEdit(s.getInt("line"), s.getInt("character"), en.getInt("line"), en.getInt("character"), e.getString("newText"))
            }
        }.orEmpty()
        return CompletionRanker.RawItem(
            label = item.optString("label"),
            kind = if (item.has("kind")) item.optInt("kind") else null,
            insertText = item.optJSONObject("textEdit")?.optString("newText")
                ?: item.optString("insertText", "").ifEmpty { null },
            sortText = item.optString("sortText", "").ifEmpty { null },
            detail = item.optString("detail", "").ifEmpty { null },
            extraEdits = extra,
        )
    }

    private fun cancelInflight() {
        inflightCallback?.let { inflightCallback = null; it(null) }
        val id = inflight ?: return
        inflight = null
        timeout?.let(main::removeCallbacks)
        pending.remove(id)
        notify("\$/cancelRequest", JSONObject().put("id", id))
    }

    private fun scheduleDiagnostics(text: String) {
        diagnosticsDebounced?.let(main::removeCallbacks)
        if (_state.value.available != true) {
            waitingDiagnostics = text   // checked once ty is up
            return
        }
        diagnosticsDebounced = Runnable {
            syncDocument(text)
            send("textDocument/diagnostic", JSONObject()
                .put("textDocument", JSONObject().put("uri", documentUri))) { response ->
                if (text != sentText) return@send   // stale
                // kind "unchanged" has no items: keep what is shown.
                val items = response.optJSONObject("result")?.optJSONArray("items") ?: return@send
                showDiagnostics(items)
            }
        }.also { main.postDelayed(it, DIAGNOSTICS_DEBOUNCE_MS) }
    }

    private fun showDiagnostics(items: JSONArray) {
        val diagnostics = (0 until items.length()).map { items.getJSONObject(it) }.map {
            val range = it.getJSONObject("range")
            val start = range.getJSONObject("start")
            val end = range.getJSONObject("end")
            Diagnostic(
                line = start.getInt("line"),
                message = it.optString("message"),
                severity = it.optInt("severity", 1),
                startChar = start.getInt("character"),
                endLine = end.getInt("line"),
                endChar = end.getInt("character"),
            )
        }.sortedWith(compareBy({ it.severity }, { it.line }))
        _state.update { it.copy(diagnostics = diagnostics) }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    companion object {
        const val DIAGNOSTICS_DEBOUNCE_MS = 400L
        const val COLD_LIBRARY_TIMEOUT_MS = 2_000L

        private val FROM_IMPORT = Regex("""^\s*from\s+([A-Za-z_][\w.]*)\s+import\b""")
        private val DOTTED_BEFORE = Regex("""([A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*)\.\w*$""")

        /**
         * The module a completion at [cursor] looks into, if any: "sqlalchemy.orm" in
         * `from sqlalchemy.orm import Se|`, "os.path" in `os.path.jo|` when `os` is imported.
         */
        fun libraryAt(text: String, cursor: Int): String? {
            val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
            val before = text.substring(lineStart, cursor)
            FROM_IMPORT.find(before)?.let { return it.groupValues[1].trimEnd('.') }
            val chain = DOTTED_BEFORE.find(before)?.groupValues?.get(1) ?: return null
            val root = chain.substringBefore('.')
            val imported = Regex("""(?m)^\s*import\s+[^#\n]*\b""" + Regex.escape(root) + """\b""").containsMatchIn(text)
            return if (imported) chain else null
        }

        /**
         * Which argument of the call around [cursor] is being typed: commas at the call's own
         * level since its "(" (0 for the first), or null outside a call. Strings are skipped.
         */
        fun argumentIndex(text: String, cursor: Int): Int? {
            var depth = 0
            var commas = 0
            var quote: Char? = null
            var i = cursor - 1
            while (i >= 0) {
                val c = text[i]
                when {
                    quote != null -> if (c == quote && (i == 0 || text[i - 1] != '\\')) quote = null
                    c == '"' || c == '\'' -> quote = c
                    c == ')' || c == ']' || c == '}' -> depth++
                    c == '[' || c == '{' -> if (depth == 0) return null else depth--
                    c == '(' -> if (depth == 0) return commas else depth--
                    c == ',' && depth == 0 -> commas++
                }
                i--
            }
            return null
        }

        /** An LSP SignatureHelp (parameter labels as strings or [start, end] offsets) or null. */
        fun parseSignature(result: Any?, argument: Int? = null): Signature? {
            val help = result as? JSONObject ?: return null
            val signatures = help.optJSONArray("signatures") ?: return null
            if (signatures.length() == 0) return null
            val wanted = help.optInt("activeSignature", 0).coerceIn(0, signatures.length() - 1)
            // `range(1, |`: the active parameter is the 2nd; an overload with room for it wins
            // over the one ty marks (`range(stop)` has a single parameter).
            // ty leaves it out past the marked overload's parameters (`range(1, |`): then count commas.
            val activeParam = if (help.has("activeParameter")) help.optInt("activeParameter") else argument
            fun paramCount(i: Int) = signatures.getJSONObject(i).optJSONArray("parameters")?.length() ?: 0
            val index = if (activeParam == null || activeParam < paramCount(wanted)) wanted
            else (0 until signatures.length()).firstOrNull { paramCount(it) > activeParam } ?: wanted
            val sig = signatures.getJSONObject(index)
            val label = sig.optString("label").ifEmpty { return null }
            val params = sig.optJSONArray("parameters") ?: JSONArray()
            val ranges = (0 until params.length()).mapNotNull { i ->
                when (val l = params.getJSONObject(i).opt("label")) {
                    is JSONArray -> l.optInt(0) until l.optInt(1)
                    is String -> label.indexOf(l).takeIf { it >= 0 }?.let { it until it + l.length }
                    else -> null
                }
            }
            val active = when {
                sig.has("activeParameter") -> sig.optInt("activeParameter")
                help.has("activeParameter") -> help.optInt("activeParameter")
                else -> argument
            }?.takeIf { it in ranges.indices }
            return Signature(label, ranges, active)
        }

        /**
         * "The same place" for completions: the line up to the word being typed, so
         * `app.g` and `app.ge` on one line are one place and `x = ` elsewhere is another.
         */
        fun placeKey(text: String, cursor: Int): String {
            val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
            val wordStart = cursor - CompletionContext.identifierBefore(text, cursor).length
            return text.substring(lineStart, wordStart.coerceAtLeast(lineStart))
        }

        /** LSP position (0-based line, UTF-16 column) of string index [offset]. */
        fun position(text: String, offset: Int): Pair<Int, Int> {
            val before = text.substring(0, offset)
            val line = before.count { it == '\n' }
            return line to (offset - (before.lastIndexOf('\n') + 1))
        }
    }
}
