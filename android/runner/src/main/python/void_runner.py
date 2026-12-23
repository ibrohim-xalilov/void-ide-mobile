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
        # Debug: where the program asks ("main.py:6"), so the app answers by that line
        self.where = lambda: None

    def readline(self, size=-1):
        self._output.flush()   # the prompt must be visible before we block
        line = self._bridge.readLine(self.where())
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


class _Debugger:
    """Debug in the app: stops the program at breakpoints and steps through it.

    Only the project's own files are traced (main.py and the files next to it),
    and only on the main thread: libraries run at full speed. At a stop the
    current place, the call stack and the variables go to the app, and the
    program waits in ``bridge.pause()`` until the user picks the next step.
    The reply carries the breakpoints as they are now, so ones set or removed
    while stopped count from the next step on.

    Steps (the app's words for them in brackets):
      "continue"  run to the next breakpoint (Continue)
      "step"      stop at the next line run, also inside a called function (Step into)
      "over"      the next line of this function; calls run through (Step over)
      "out"       run until this function returns, stop in its caller (Step out)
    """

    MAX_VARIABLES = 200
    # The app shows a value cut short after the line that uses it, and in full
    # when it is tapped: "full" up to these limits (a stop must stay well under
    # Binder's 1 MB, and a huge list is not readable on a phone anyway).
    MAX_VALUE = 2000
    MAX_ITEMS = 100

    def __init__(self, bridge, output, cwd, breakpoints):
        self._bridge = bridge
        self._output = output
        self._root = os.path.abspath(cwd) + os.sep
        self._names = {}
        self._breaks = _breakpoints(breakpoints)
        # No breakpoint anywhere: stop at the first line, or Debug would just run
        self._mode = "continue" if any(self._breaks.values()) else "step"
        self._frame = None   # where "over" and "out" began

    def _name(self, filename):
        """The project's name for a code file ("main.py", "lib/util.py"), or
        None for anything else (libraries, frozen modules, <string>)."""
        try:
            return self._names[filename]
        except KeyError:
            pass
        name = None
        if filename == FILENAME:
            name = FILENAME
        elif not filename.startswith("<") and filename.endswith(".py"):
            path = os.path.abspath(filename)
            if path.startswith(self._root):
                name = path[len(self._root):].replace(os.sep, "/")
        self._names[filename] = name
        return name

    def where(self):
        """The project's innermost line running now, as "main.py:6" (or None)."""
        f = sys._getframe(1)
        while f is not None:
            name = self._name(f.f_code.co_filename)
            if name is not None:
                return "%s:%d" % (name, f.f_lineno)
            f = f.f_back
        return None

    def trace(self, frame, event, arg):
        # Called for every new frame: only the project's own get the line tracer.
        if self._name(frame.f_code.co_filename) is None:
            return None
        return self._local

    def _local(self, frame, event, arg):
        if event == "line":
            if self._should_stop(frame):
                self._pause(frame)
        elif event == "return" and frame is self._frame:
            # The function "over" or "out" was in has returned: the next line run
            # (in its caller) is where it stops.
            self._mode, self._frame = "step", None
        return self._local

    def _should_stop(self, frame):
        if frame.f_lineno in self._breaks.get(self._name(frame.f_code.co_filename), ()):
            return True
        if self._mode == "step":
            return True
        return self._mode == "over" and frame is self._frame

    def _pause(self, frame):
        # What was printed before this line must be visible while stopped.
        self._output.flush()
        # While this tracer runs Python does not trace, so a variable's own
        # __repr__ (user code) cannot stop the program here a second time.
        reply = str(self._bridge.pause(json.dumps(self._snapshot(frame))))
        command, _, breaks = reply.partition("\n")
        self._breaks = _breakpoints(json.loads(breaks or "{}"))
        self._mode = command if command in ("continue", "step", "over", "out") else "continue"
        self._frame = frame if self._mode in ("over", "out") else None

    def _snapshot(self, frame):
        stack = []
        f = frame
        while f is not None:
            name = self._name(f.f_code.co_filename)
            if name is not None:
                stack.append({"file": name, "line": f.f_lineno, "function": f.f_code.co_name,
                              "first_line": f.f_code.co_firstlineno})
            f = f.f_back
        data = {
            "file": self._name(frame.f_code.co_filename),
            "line": frame.f_lineno,
            # This code's own lines up to the stop (a function's body, or the module's without
            # the bodies of its functions and classes): where its variables' values belong
            "lines": sorted({ln for _, _, ln in frame.f_code.co_lines() if ln and ln <= frame.f_lineno}),
            "stack": stack,
            "locals": self._variables(frame.f_locals),
        }
        # In a function its own names come first; the module's are shown apart.
        if frame.f_code.co_name != "<module>":
            data["globals"] = self._variables(frame.f_globals)
        return data

    def _variables(self, names):
        import types
        short = _ValueRepr()
        short.maxstring = short.maxother = short.maxlong = self.MAX_VALUE
        short.maxlist = short.maxtuple = short.maxdict = short.maxset = short.maxfrozenset = short.maxdeque = self.MAX_ITEMS
        short.maxlevel = 4
        skip = (types.ModuleType, types.FunctionType, types.BuiltinFunctionType, type)
        result = []
        for name, value in list(names.items()):
            # The learner's own data: not dunders, imports, functions or classes
            if name.startswith("__") or isinstance(value, skip):
                continue
            try:
                text = short.repr(value)
            except BaseException as e:
                text = "<%s>" % type(e).__name__
            if len(text) > self.MAX_VALUE:
                text = text[:self.MAX_VALUE] + "..."
            result.append([name, type(value).__name__, text])
            if len(result) >= self.MAX_VARIABLES:
                break
        return result


import reprlib as _reprlib


class _ValueRepr(_reprlib.Repr):
    """Values as a learner can read them. An object whose class says how it looks
    (its own __repr__, else its own __str__) shows that way; any other shows its
    fields, Talaba(ism='Ali', ballar=[90, 85]), never Python's default
    <__main__.Talaba object at 0x7a3c...>: the address means nothing to a learner
    and hides what is inside."""

    def repr_instance(self, x, level):
        cls = type(x)
        if cls.__repr__ is not object.__repr__:
            return super().repr_instance(x, level)
        if cls.__str__ is not object.__str__:
            text = str(x)
            return text if len(text) <= self.maxother else text[:self.maxother] + "..."
        return self._fields(x, level)

    def _fields(self, x, level):
        name = type(x).__name__
        try:
            fields = vars(x)
        except TypeError:   # __slots__, no __dict__
            fields = {s: getattr(x, s) for s in getattr(type(x), "__slots__", ()) if hasattr(x, s)}
        if not fields:
            return name + "()"
        if level <= 0:
            return name + "(...)"
        parts = []
        for i, (key, value) in enumerate(fields.items()):
            if i >= self.maxlist:
                parts.append("...")
                break
            parts.append("%s=%s" % (key, self.repr1(value, level - 1)))
        return "%s(%s)" % (name, ", ".join(parts))


def _breakpoints(raw):
    """{"main.py": [3, 7]} -> {"main.py": {3, 7}}"""
    return {name: set(lines) for name, lines in (raw or {}).items()}


def run(code, cwd, env_json, bridge, debug_json=None):
    """Executes ``code`` as main.py in ``cwd``. Returns the exit code.

    With ``debug_json`` ({"breakpoints": {"main.py": [3, 7]}}) it runs under
    the debugger (see _Debugger); lines are counted from 1."""
    # Runs on the thread that started Python, which Python treats as the main
    # thread: signal handlers work, so aiogram's start_polling() needs no tweaks.
    os.environ.update(json.loads(env_json))

    import canvas
    canvas._bridge = bridge
    # nanogame's window opens only when the program draws something with it.
    import nanogame
    from nanogame import _android
    nanogame._rt.attach(_android.AndroidBackend(bridge), cwd, code)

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
        names = {"__name__": "__main__", "__file__": FILENAME, "__builtins__": builtins}
        nanogame._rt.game_globals = names   # hints name the learner's own variables
        if debug_json:
            debugger = _Debugger(bridge, output, cwd, json.loads(debug_json).get("breakpoints"))
            sys.stdin.where = debugger.where
            sys.settrace(debugger.trace)
            try:
                exec(program, names)
            finally:
                sys.settrace(None)
        else:
            exec(program, names)
        nanogame._finish()   # its last animations still play; the last picture stays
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
