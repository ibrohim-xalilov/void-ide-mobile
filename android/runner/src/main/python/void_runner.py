"""Void IDE runner.

Runs exactly one user program inside the ``:runner`` process. The Kotlin side
kills the whole process when the program ends or is stopped, so every run
starts in a fresh interpreter and nothing here has to undo its own changes.
"""

import builtins
import io
import json
import linecache
import os
import sys
import threading
import time
import traceback

FILENAME = "main.py"

# Output is batched so that a print() loop costs one Java call per batch,
# not one per print().
FLUSH_INTERVAL = 0.03   # seconds
MAX_BATCH = 16 * 1024   # characters


def python_version():
    return sys.version.split()[0]


class _Output:
    """Collects stdout/stderr writes and ships them to Kotlin in batches."""

    def __init__(self, bridge):
        self._bridge = bridge
        self._lock = threading.RLock()
        self._parts = []
        self._size = 0
        self._last_flush = time.monotonic()
        self._closed = threading.Event()

    def write(self, stream, text):
        with self._lock:
            self._parts.append((stream, text))
            self._size += len(text)
            if (self._size >= MAX_BATCH
                    or time.monotonic() - self._last_flush >= FLUSH_INTERVAL):
                self._flush_locked()

    def flush(self):
        with self._lock:
            self._flush_locked()

    def _flush_locked(self):
        self._last_flush = time.monotonic()
        if not self._parts:
            return
        parts, self._parts, self._size = self._parts, [], 0
        # Merge neighbouring writes to the same stream; keep stdout/stderr order.
        stream, chunk = parts[0][0], [parts[0][1]]
        for s, text in parts[1:]:
            if s == stream:
                chunk.append(text)
            else:
                self._bridge.write(stream, "".join(chunk))
                stream, chunk = s, [text]
        # The Java call blocks while the UI is behind, which throttles floods.
        self._bridge.write(stream, "".join(chunk))

    def pump_forever(self):
        # Delivers output that is followed by silence, e.g. print() + sleep().
        # Event.wait, not time.sleep: the program may replace time.sleep.
        while not self._closed.wait(FLUSH_INTERVAL):
            self.flush()

    def close(self):
        # On iOS the interpreter outlives the run, so the pump must end with it.
        self._closed.set()
        self.flush()


class _Stream:
    encoding = "utf-8"
    errors = "strict"

    def __init__(self, output, name):
        self._output = output
        self.name = "<std%s>" % name
        self._kind = name

    def write(self, s):
        if not isinstance(s, str):
            raise TypeError("write() argument must be str, not %s" % type(s).__name__)
        if s:
            self._output.write(self._kind, s)
        return len(s)

    def writelines(self, lines):
        for line in lines:
            self.write(line)

    def flush(self):
        self._output.flush()

    def isatty(self):
        return False

    def readable(self):
        return False

    def writable(self):
        return True

    def fileno(self):
        raise io.UnsupportedOperation("fileno")


class _Stdin:
    """Blocking stdin backed by the app's console; input() uses it as is."""

    encoding = "utf-8"
    errors = "strict"
    name = "<stdin>"

    def __init__(self, output, bridge):
        self._output = output
        self._bridge = bridge

    def readline(self, size=-1):
        self._output.flush()   # the prompt must be visible before we block
        line = self._bridge.readLine()
        return "" if line is None else str(line) + "\n"

    def read(self, size=-1):
        return self.readline()

    def __iter__(self):
        return self

    def __next__(self):
        line = self.readline()
        if not line:
            raise StopIteration
        return line

    def isatty(self):
        return False

    def readable(self):
        return True

    def writable(self):
        return False

    def fileno(self):
        raise io.UnsupportedOperation("fileno")


def prepare_editor_sources(modules):
    """Android: Chaquopy writes extractPackages to disk when a package is first
    looked up. The editor's ty reads library sources from there, so look them
    up (without importing them: aiogram takes ~20 s to import on a budget phone)."""
    import importlib.util
    for name in modules.split(","):
        try:
            importlib.util.find_spec(name)
        except Exception:
            pass


def preload(modules):
    """Imports libraries ahead of the run. Errors are ignored here: if a module
    is broken, the user's own import will show the real error."""
    import importlib
    for name in modules.split(","):
        if name:
            try:
                importlib.import_module(name)
            except BaseException:
                pass


def run(code, cwd, env_json, bridge):
    """Executes ``code`` as main.py in ``cwd``. Returns the exit code."""
    # Runs on the thread that started Python, which Python treats as the main
    # thread: signal handlers work, so aiogram's start_polling() needs no tweaks.
    os.environ.update(json.loads(env_json))

    import canvas
    canvas._bridge = bridge

    # Threads that exist before the program starts are not the program's.
    threads_before = set(threading.enumerate())
    output = _Output(bridge)
    threading.Thread(target=output.pump_forever, name="void-output", daemon=True).start()

    sys.stdout = _Stream(output, "out")
    sys.stderr = _Stream(output, "err")
    sys.stdin = _Stdin(output, bridge)
    sys.argv = [FILENAME]
    os.makedirs(cwd, exist_ok=True)
    os.chdir(cwd)
    sys.path.insert(0, cwd)
    # Lets tracebacks show the user's source lines.
    linecache.cache[FILENAME] = (len(code), None, code.splitlines(True), FILENAME)

    exit_code = 0
    try:
        program = compile(code, FILENAME, "exec")
        exec(program, {"__name__": "__main__", "__file__": FILENAME, "__builtins__": builtins})
        _join_user_threads(threads_before)
    except SystemExit as e:
        exit_code = _exit_code(e)
    except BaseException as e:
        exit_code = 1
        _print_user_traceback(e)
    finally:
        output.close()
    return exit_code


def _join_user_threads(threads_before):
    # Like a real interpreter: the program ends when its non-daemon threads do.
    current = threading.current_thread()
    for t in threading.enumerate():
        if t is not current and not t.daemon and t not in threads_before:
            t.join()


def _exit_code(e):
    if e.code is None:
        return 0
    if isinstance(e.code, int):
        return e.code
    print(e.code, file=sys.stderr)
    return 1


def _print_user_traceback(exc):
    # Hide this module's frames: the learner should only see main.py.
    tb = exc.__traceback__
    while tb is not None and tb.tb_frame.f_code.co_filename != FILENAME:
        tb = tb.tb_next
    traceback.print_exception(type(exc), exc, tb, file=sys.stderr)
