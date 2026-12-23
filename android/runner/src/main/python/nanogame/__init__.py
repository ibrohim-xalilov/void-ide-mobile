"""nanogame — easy games for Void IDE.

    from nanogame import *

    ball = circle(200, 300, 20, "#ffcc00")
    while frame():
        ball.x += 3

In the app the runner attaches the window (_android.py); the desktop prototype attaches its
browser page; tests use Headless.
"""

import enum
import math
import os
import random as _random
import re
import struct
import sys
import threading
import time

__all__ = [
    "screen", "background", "circle", "rect", "line", "polygon", "text", "sprite",
    "frame", "wait", "wait_tap", "every", "touch", "keys", "tilt", "vibrate",
    "sound", "tone", "melody", "music", "group", "Ease", "Swipe", "Sound", "figure", "Figure",
]

FPS = 60
WIDTH = 400
# ---------------------------------------------------------------- choices (enums)
# A short, fixed list is an enum, not a word in quotes: typing "Ease." shows every choice,
# and a typo stops at its own line instead of silently doing nothing.

class _ChoiceType(enum.EnumMeta):
    def __getattr__(cls, name):
        # Only for names that are not there: Ease.BOUCNE
        if name.startswith("_"):
            raise AttributeError(name)
        raise AttributeError("%s has no %s; it has: %s" % (
            cls.__name__, name, ", ".join("%s.%s" % (cls.__name__, m) for m in cls.__members__)))


class _Choice(enum.Enum, metaclass=_ChoiceType):
    def __repr__(self):
        return "%s.%s" % (type(self).__name__, self.name)

    __str__ = __repr__

    def __eq__(self, other):
        if isinstance(other, str):
            kind = type(self).__name__
            if other.upper() in type(self).__members__:
                raise TypeError('write %s.%s (not "%s")' % (kind, other.upper(), other))
            raise TypeError('compare with one of %s, not "%s"' % (
                ", ".join("%s.%s" % (kind, m) for m in type(self).__members__), other))
        return self is other

    __hash__ = enum.Enum.__hash__


class Ease(_Choice):
    """How an animation moves: glide(x, y, 0.5, ease=Ease.BOUNCE)."""
    LINEAR = "linear"     # the same speed all the way
    OUT = "out"           # fast, then slows down to stop (the default)
    IN = "in"             # slow, then faster
    IN_OUT = "in_out"     # slow, fast, slow
    BACK = "back"         # goes a little past, then comes back
    BOUNCE = "bounce"     # bounces like a ball
    ELASTIC = "elastic"   # wobbles like a spring


class Swipe(_Choice):
    """Where a finger swiped: if touch.swipe == Swipe.LEFT:"""
    LEFT = "left"
    RIGHT = "right"
    UP = "up"
    DOWN = "down"


class Sound(_Choice):
    """Our sounds: sound(Sound.COIN). A file of your own: sound("boom.wav")."""
    POP = "pop"
    COIN = "coin"
    JUMP = "jump"
    HIT = "hit"
    LASER = "laser"
    EXPLODE = "explode"
    POWER = "power"
    WIN = "win"
    LOSE = "lose"
    CLICK = "click"


def _choice(value, kind, where):
    if isinstance(value, kind):
        return value
    names = ", ".join("%s.%s" % (kind.__name__, m.name) for m in kind)
    if isinstance(value, str) and value.upper() in kind.__members__:
        raise TypeError("%s: write %s.%s (not \"%s\")" % (where, kind.__name__, value.upper(), value))
    raise TypeError("%s: choose one of %s" % (where, names))


def _ease(e, t):
    if e is Ease.LINEAR:
        return t
    if e is Ease.IN:
        return t ** 3
    if e is Ease.OUT:
        return 1 - (1 - t) ** 3
    if e is Ease.IN_OUT:
        return 4 * t ** 3 if t < 0.5 else 1 - (-2 * t + 2) ** 3 / 2
    if e is Ease.BACK:
        c1 = 1.70158
        return 1 + (c1 + 1) * (t - 1) ** 3 + c1 * (t - 1) ** 2
    if e is Ease.ELASTIC:
        if t in (0, 1):
            return t
        return 2 ** (-10 * t) * math.sin((t * 10 - 0.75) * (2 * math.pi / 3)) + 1
    # BOUNCE
    n, d = 7.5625, 2.75
    if t < 1 / d:
        return n * t * t
    if t < 2 / d:
        t -= 1.5 / d
        return n * t * t + 0.75
    if t < 2.5 / d:
        t -= 2.25 / d
        return n * t * t + 0.9375
    t -= 2.625 / d
    return n * t * t + 0.984375
_IMAGE_EXT = (".png", ".jpg", ".jpeg", ".gif", ".webp")
_SOUND_EXT = (".wav", ".mp3", ".ogg")


class _Done(Exception):
    """Raised in headless runs after the frame budget: the game ran fine."""


# ---------------------------------------------------------------- runtime
#
# The runtime is the same everywhere; a backend says where frames go and where input comes
# from: the app (_android.AndroidBackend, through the runner's bridge), the desktop prototype's
# browser page, or nowhere (Headless, for tests). A backend has:
#     realtime, autoflush, hints   booleans
#     open(rt)       shows the game window; returns once rt.height is known
#     frame(rt)      one frame of rt (rt.scene() is it as a dict); may wait until the last is drawn
#     event(msg)     sound, vibrate, hint... (a dict with "t")
#     poll()         input that came since the last call: a list of dicts with "t"


def _reads(source, name):
    """Whether the program reads name.<something> (keys. shows the pult, tilt. starts the
    phone's motion sensor). Tokens, not text: "tap the keys." in a comment does not count."""
    import io
    import tokenize
    try:
        toks = [t for t in tokenize.generate_tokens(io.StringIO(source).readline)
                if t.type in (tokenize.NAME, tokenize.OP)]
    except (tokenize.TokenError, SyntaxError, IndentationError):
        return bool(re.search(r"\b%s\." % name, source))
    return any(a.string == name and b.string == "." for a, b in zip(toks, toks[1:]))


def _uses_keys(source):
    return _reads(source, "keys")


class _Runtime:
    def __init__(self):
        self.objects = []
        self.bg = "#000000"
        self.bg_set = False
        self.height = 722
        self.files_dir = os.getcwd()
        self.source = ""           # the program's code
        self.backend = None
        self.opened = False
        self.events = []
        self.lock = threading.Lock()
        self.ready = threading.Event()
        self.started = time.perf_counter()
        self.next_tick = None
        self.last_tick = 0.0
        self.last_send = 0.0
        self.ticks = 0
        self.text_widths = {}
        self.anims = {}   # thing -> {property: (start, end, first tick, ticks, ease)}
        self.image_aspect = {}
        self._changing = 0
        self._last_scene = None
        self._hinted = set()
        self.ended = False
        self.game_globals = None   # the program's own names (for hints that name its variables)
        self._resized = False
        self._next_id = 0

    # -- setup

    def attach(self, backend, files_dir=None, source=""):
        """Says where the game goes; the window opens with the first thing drawn."""
        self.backend = backend
        self.files_dir = os.path.abspath(files_dir or os.getcwd())
        self.source = source

    @property
    def uses_keys(self):
        return _reads(self.source, "keys")

    @property
    def uses_tilt(self):
        return _reads(self.source, "tilt")

    def ensure_open(self):
        if self.opened:
            return
        if self.backend is None:
            raise RuntimeError("nanogame works only inside Void IDE")
        self.opened = True
        self.backend.open(self)
        if self.backend.autoflush:
            threading.Thread(target=self._autoflush, name="nanogame-autoflush", daemon=True).start()

    def receive(self, m):
        """Input from the window (any thread)."""
        t = m.get("t")
        if t == "size":
            h = int(m["h"])
            if self.ready.is_set() and h != self.height:
                self._resized = True   # screen.resized in the next frame
            self.height = h
            self.ready.set()
        elif t == "measure":
            self.text_widths[(m["s"], float(m["size"]))] = float(m["w"])
        elif t == "imgsize":
            self.image_aspect[m["name"]] = float(m["w"]) / max(1.0, float(m["h"]))
        else:
            with self.lock:
                self.events.append(m)

    # -- objects

    def add(self, obj):
        self.ensure_open()
        self._next_id += 1
        obj.__dict__["_id"] = self._next_id
        self.objects.append(obj)

    def scene(self):
        objs = [o._pack() for o in list(self.objects) if o.visible]
        objs.sort(key=lambda d: d["l"])
        # "empty": nothing drawn yet (the IDE greets over an empty screen; never part of the game)
        empty = not self.bg_set and not self.objects
        return {"t": "frame", "bg": self.bg, "objs": objs, "n": self.ticks, "empty": empty}

    def send_scene(self):
        self.last_send = time.perf_counter()
        if self.opened:
            self.backend.frame(self)

    def send(self, msg):
        self.ensure_open()
        self.backend.event(msg)

    def hint(self, key, message):
        if key in self._hinted:
            return
        self._hinted.add(key)
        if self.opened and self.backend.hints:
            self.backend.event({"t": "hint", "text": message})

    def _check_figures(self):
        """A figure left at (0, 0) — its middle in the top-left corner, partly off the screen:
        most likely its place was never set (the parts count from its middle)."""
        if "figure0" in self._hinted:
            return
        now = time.perf_counter()
        for o in list(self.objects):
            if not isinstance(o, Figure) or not o.visible or o.x != 0 or o.y != 0:
                continue
            if now - o.__dict__.get("_born", now) < 0.5:
                continue
            left, top, _, _ = o._box()
            if left >= 0 and top >= 0:
                continue          # made in screen places on purpose: it is all on the screen
            name = None
            names = self.game_globals or getattr(sys.modules.get("__main__"), "__dict__", {})
            for k, v in list(names.items()):
                if v is o and not k.startswith("_"):
                    name = k
                    break
            if name:
                head = "%s is at x=0, y=0" % name
            else:
                head, name = "A figure is at x=0, y=0", "fig"
            self.hint("figure0", "%s — the top-left corner, partly off the screen. A figure's parts "
                      "count from its middle: give it a place, like  %s.x = 200  and  %s.y = 300"
                      % (head, name, name))
            return

    def _autoflush(self):
        """Shows drawing done without frame() (a picture, a slow loop) and spots a loop
        that forgot frame()."""
        while True:
            time.sleep(1 / 30)
            try:
                self._check_figures()
                now = time.perf_counter()
                if now - self.last_send < 0.05 or now - self.last_tick < 0.1:
                    continue
                if now - self.last_tick > 0.3 and not self.ended:
                    key = repr(self.scene()["objs"])
                    self._changing = self._changing + 1 if key != self._last_scene else 0
                    self._last_scene = key
                    if self._changing > 20:
                        self.hint("noframe", "Things change but the screen can't keep up: "
                                  "put frame() in your loop, like  while frame():")
                    for m in self.backend.poll():
                        self.receive(m)
                    with self.lock:
                        waiting = bool(self.events)
                    if waiting and now - self.last_tick > 2:
                        self.hint("noinput", "touch and keys update only in frame(): "
                                  "wait with  while not touch.down: frame()")
                self.last_send = now
                self.backend.frame(self)
            except Exception:
                pass   # a picture still being built; the next round will do

    # -- the frame clock

    def tick(self):
        self.ensure_open()
        self.send_scene()
        if self.backend.realtime:
            now = time.perf_counter()
            if self.next_tick is None or now - self.next_tick > 0.25:
                self.next_tick = now
            self.next_tick += 1 / FPS
            delay = self.next_tick - time.perf_counter()
            if delay > 0:
                time.sleep(delay)
        self.last_tick = time.perf_counter()
        self.ticks += 1
        for obj in list(self.anims):
            obj._step_animations(self.ticks)
        touch._new_frame()
        for m in self.backend.poll():
            self.receive(m)
        screen.resized, self._resized = self._resized, False
        with self.lock:
            events, self.events = self.events, []
        for m in events:
            self._apply(m)
        self._call_living()
        if self.ticks % 30 == 0 and self.backend.hints:
            self._check_figures()

    def finish(self, limit=10.0):
        """The program has ended: its last animations still play, then the last picture stays."""
        if not self.opened:
            return
        self.ended = True
        started = time.perf_counter()
        while self.anims and time.perf_counter() - started < limit:
            self.tick()
        self.send_scene()

    def _call_living(self):
        """Things of your own class come alive: on_tap(self) when tapped (only the one on top),
        then update(self), every frame."""
        living = []
        def walk(things):
            for o in things:
                living.append(o)
                if "_parts" in o.__dict__:
                    walk(o._parts)
        walk(list(self.objects))
        if touch.pressed and touch._press is not None:
            tappable = [o for o in living if callable(getattr(o, "on_tap", None)) and o._alive
                        and o.visible and o.__dict__.get("_parent") is None and o.contains(*touch._press)]
            if tappable:
                order = {id(o): i for i, o in enumerate(self.objects)}
                top = max(tappable, key=lambda o: (o.layer, order.get(id(o), -1)))
                top.on_tap()
        for o in living:
            update = getattr(o, "update", None)
            if callable(update) and o._alive:
                update()

    def _apply(self, m):
        t = m["t"]
        if t == "down":
            touch.down = True
            touch.pressed = True
            touch.x, touch.y = m["x"], m["y"]
            touch._press = (m["x"], m["y"])
        elif t == "move":
            touch.x, touch.y = m["x"], m["y"]
        elif t == "up":
            touch.down = False
            touch.released = True
            touch.x, touch.y = m["x"], m["y"]
            touch.swipe = Swipe(m["swipe"]) if m.get("swipe") else None
        elif t == "key":
            if m["k"] in _Keys.NAMES:
                setattr(keys, m["k"], bool(m["v"]))
        elif t == "tilt":
            tilt.x, tilt.y = float(m["x"]), float(m["y"])


class Headless:
    """No window: frames go nowhere, a fake player taps, swipes, holds keys and tilts.
    After `frames` frames _Done is raised (0: never). For tests."""
    realtime = False
    autoflush = False
    hints = False

    def __init__(self, frames=0, player=True, height=722):
        self.frames = frames
        self.player = player
        self.height = height
        self.rng = _random.Random(7)
        self.release_at = None
        self.rt = None

    def open(self, rt):
        self.rt = rt
        rt.height = self.height
        rt.ready.set()

    def frame(self, rt):
        pass

    def event(self, msg):
        pass

    def poll(self):
        rt = self.rt
        if self.frames and rt.ticks > self.frames:
            raise _Done(rt.ticks)
        if not self.player:
            return []
        n = rt.ticks
        r = self.rng
        out = []
        if self.release_at is None and r.random() < 0.06:
            x, y = r.uniform(0, WIDTH), r.uniform(0, rt.height)
            out.append({"t": "down", "x": x, "y": y})
            self.release_at = n + r.randint(1, 20)
            self.press = (x, y)
        elif self.release_at is not None and n >= self.release_at:
            swipe = r.choice([None, None, "left", "right", "up", "down"])
            out.append({"t": "up", "x": self.press[0], "y": self.press[1], "swipe": swipe})
            self.release_at = None
        if r.random() < 0.05:
            out.append({"t": "key", "k": r.choice(_Keys.NAMES), "v": r.random() < 0.5})
        out.append({"t": "tilt", "x": math.sin(n / 40), "y": math.cos(n / 55) * 0.5})
        return out


_rt = _Runtime()


def _finish():
    """Called by the runner after the program: see _Runtime.finish."""
    _rt.finish()


# ---------------------------------------------------------------- checks

_HEX = re.compile(r"#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})")


_good_colors = {}   # "#FF9000" -> "#ff9000": a game sets the same few colors every frame


def _color(value, where):
    if value.__class__ is str:
        v = _good_colors.get(value)
        if v is not None:
            return v
    if isinstance(value, str) and _HEX.fullmatch(value):
        v = value.lower()
        if len(_good_colors) < 4096:
            _good_colors[value] = v
        return v
    if isinstance(value, str) and re.fullmatch(r"[0-9a-fA-F]{6}|[0-9a-fA-F]{8}", value):
        raise ValueError('%s: a color starts with #, like "#%s"' % (where, value))
    raise ValueError('%s: a color looks like "#ff9000" (or "#ff900080" to see through it), not %r'
                     % (where, value))


def _relink(value, made):
    """value with every thing that was copied swapped for its copy (lists, tuples, dicts too)."""
    if isinstance(value, _Thing):
        return made.get(id(value), value)
    if isinstance(value, list):
        return [_relink(v, made) for v in value]
    if isinstance(value, tuple):
        return tuple(_relink(v, made) for v in value)
    if isinstance(value, dict):
        return {k: _relink(v, made) for k, v in value.items()}
    return value


def _mix(a, b, k):
    """A color between "#rrggbb(aa)" a and b; k from 0 to 1 (more than 1 for BACK/ELASTIC)."""
    pa = [int(a[i:i + 2], 16) for i in (1, 3, 5)] + [int(a[7:9], 16) if len(a) == 9 else 255]
    pb = [int(b[i:i + 2], 16) for i in (1, 3, 5)] + [int(b[7:9], 16) if len(b) == 9 else 255]
    parts = [max(0, min(255, round(x + (y - x) * k))) for x, y in zip(pa, pb)]
    if parts[3] == 255 and len(a) == 7 and len(b) == 7:
        parts = parts[:3]
    return "#" + "".join("%02x" % p for p in parts)


def _num(value, name, where):
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise TypeError("%s: %s must be a number, not %r" % (where, name, value))
    return value


def _project_file(name, exts, where):
    path = os.path.join(_rt.files_dir, name)
    if not os.path.isfile(path):
        raise FileNotFoundError("%s: there is no file %r in your project" % (where, name))
    if not name.lower().endswith(exts):
        raise ValueError("%s: %r should be one of %s" % (where, name, ", ".join(exts)))
    return name


def _png_aspect(name):
    try:
        with open(os.path.join(_rt.files_dir, name), "rb") as f:
            head = f.read(24)
        if head[:8] == b"\x89PNG\r\n\x1a\n":
            w, h = struct.unpack(">II", head[16:24])
            return w / max(1, h)
    except OSError:
        pass
    return 1.0


# ---------------------------------------------------------------- objects

class _Thing:
    _numbers = ("x", "y", "angle", "opacity", "layer")
    _fields = ("color", "visible")
    _where = "thing"

    def __init__(self, x, y, color):
        self.__dict__["visible"] = True
        self.__dict__["_alive"] = True
        self.x = x
        self.y = y
        self.angle = 0
        self.opacity = 1
        self.layer = 0
        self.color = color
        _rt.add(self)

    def __init_subclass__(cls, **kwargs):
        super().__init_subclass__(**kwargs)
        cls._numset = frozenset(cls._numbers)

    def __setattr__(self, name, value):
        # Runs for every  ball.x += 3  of every thing, every frame: the common cases come first
        # and stay cheap (a phone runs this ten times slower than a computer).
        cls = type(self)
        if name in cls._numset:
            c = value.__class__
            if c is not float and c is not int:
                _num(value, name, self._where)
        elif name == "color":
            value = _color(value, self._where)
        elif not (name[0] == "_" or name in self._fields or hasattr(cls, name)
                  # a class of your own (class Bird(Figure)) keeps whatever it likes: self.speed
                  or cls.__module__ != __name__):
            raise AttributeError("a %s has no %r (it has: %s)" % (
                self._where, name, ", ".join(self._numbers + self._fields)))
        # Your own  ball.x = 100  wins: it stops ball's animation of x.
        anims = _rt.anims
        if anims:
            running = anims.get(self)
            if running and name in running and not self.__dict__.get("_animating"):
                del running[name]
                if not running:
                    del anims[self]
        object.__setattr__(self, name, value)

    # animation

    _ANIMATED = ("x", "y", "angle", "opacity", "size", "r", "width", "height", "color", "scale")

    def animate(self, seconds=0.3, ease=Ease.OUT, **changes):
        """Changes things smoothly over some seconds; the game goes on meanwhile:
        star.animate(size=80, opacity=0, seconds=0.5, ease=Ease.BACK)"""
        where = "%s.animate()" % self._where
        _num(seconds, "seconds", where)
        ease = _choice(ease, Ease, where)
        if not changes:
            raise TypeError("%s: say what to change, like animate(x=300, seconds=1)" % where)
        plan = {}
        for name, end in changes.items():
            prop = getattr(type(self), name, None)
            settable = name in self.__dict__ or (isinstance(prop, property) and prop.fset is not None)
            if name not in self._ANIMATED or not settable:
                can = [n for n in self._ANIMATED if n in self.__dict__ or (
                    isinstance(getattr(type(self), n, None), property) and getattr(type(self), n).fset)]
                raise AttributeError("%s: a %s can't animate %r (it can: %s)"
                                     % (where, self._where, name, ", ".join(can)))
            if name == "color":
                end = _color(end, where)
            else:
                _num(end, name, where)
            plan[name] = (getattr(self, name), end)
        if seconds <= 0:
            for name, (_, end) in plan.items():
                setattr(self, name, end)
            return
        ticks = max(1, round(seconds * FPS))
        running = _rt.anims.setdefault(self, {})
        for name, (start, end) in plan.items():
            running[name] = (start, end, _rt.ticks, ticks, ease)

    def glide(self, x, y, seconds=0.3, ease=Ease.OUT):
        """Moves smoothly to x, y: ball.glide(touch.x, touch.y, 0.3). Calling it again
        (every frame, even) starts again from where the thing is now."""
        self.animate(seconds, ease, x=x, y=y)

    @property
    def moving(self):
        """True while an animation of this thing is going on."""
        return self in _rt.anims

    def _step_animations(self, now):
        running = _rt.anims.get(self)
        if not running:
            return
        self.__dict__["_animating"] = True
        try:
            for name, (start, end, first, ticks, ease) in list(running.items()):
                t = min(1.0, (now - first) / ticks)
                k = _ease(ease, t)
                if name == "color":
                    value = _mix(start, end, k)
                else:
                    value = start + (end - start) * k
                setattr(self, name, value)
                if t >= 1:
                    setattr(self, name, end)
                    del running[name]
        finally:
            self.__dict__["_animating"] = False
        if not running:
            _rt.anims.pop(self, None)

    # size and edges

    def _box(self):
        w, h = self.width, self.height
        return self.x - w / 2, self.y - h / 2, self.x + w / 2, self.y + h / 2

    @property
    def left(self):
        return self._box()[0]

    @left.setter
    def left(self, v):
        self.x += _num(v, "left", self._where) - self._box()[0]

    @property
    def right(self):
        return self._box()[2]

    @right.setter
    def right(self, v):
        self.x += _num(v, "right", self._where) - self._box()[2]

    @property
    def top(self):
        return self._box()[1]

    @top.setter
    def top(self, v):
        self.y += _num(v, "top", self._where) - self._box()[1]

    @property
    def bottom(self):
        return self._box()[3]

    @bottom.setter
    def bottom(self, v):
        self.y += _num(v, "bottom", self._where) - self._box()[3]

    # visibility

    def hide(self):
        self.visible = False

    def show(self):
        if self._alive:
            self.visible = True

    def remove(self):
        """Takes it off the screen, and out of every group it is in."""
        self.__dict__["_alive"] = False
        self.__dict__["visible"] = False
        if self in _rt.objects:
            _rt.objects.remove(self)
        for g in self.__dict__.pop("_groups", ()):
            g._drop(self)
        _rt.anims.pop(self, None)
        parent = self.__dict__.pop("_parent", None)
        if parent is not None and self in parent._parts:
            parent._parts.remove(self)

    def copy(self, **changes):
        """A new thing just like this one, on the screen too: house.copy(x=300)"""
        made = {}   # id(original) -> its copy, for the thing and all its parts
        twin = self._twin(made)
        # A class's own links to its parts (self.leg = ...) point at the copy's parts
        for new in made.values():
            for k, v in list(new.__dict__.items()):
                if k not in ("_parts", "_parent"):
                    new.__dict__[k] = _relink(v, made)
        _rt.add(twin)
        for name, value in changes.items():
            setattr(twin, name, value)
        return twin

    def _twin(self, made):
        twin = object.__new__(type(self))
        made[id(self)] = twin
        for k, v in self.__dict__.items():
            if k not in ("_groups", "_id", "_parent", "_animating", "_parts"):
                twin.__dict__[k] = list(v) if isinstance(v, list) else v
        if "_parts" in self.__dict__:
            twin.__dict__["_parts"] = []
            for p in self._parts:
                c = p._twin(made)
                c.__dict__["_parent"] = twin
                twin._parts.append(c)
        return twin

    # meeting others

    def touches(self, other):
        if isinstance(other, (list, tuple, set, Group)):
            for o in list(other):
                if o is not self and self.touches(o):
                    return o
            return None
        if not isinstance(other, _Thing):
            raise TypeError("touches(): give it a thing (or a group or list of things), not %r" % (other,))
        if not (self.visible and other.visible):
            return False
        return _hit(self, other)

    def contains(self, x, y):
        l, t, r, b = self._box()
        return l <= x <= r and t <= y <= b

    @property
    def tapped(self):
        p = touch._press
        return touch.pressed and p is not None and self.visible and self.contains(*p)

    def distance(self, x, y=None):
        if isinstance(x, _Thing):
            x, y = x.x, x.y
        return math.hypot(x - self.x, y - self.y)

    def point_to(self, x, y=None):
        if isinstance(x, _Thing):
            x, y = x.x, x.y
        self.angle = math.degrees(math.atan2(y - self.y, x - self.x))

    def forward(self, n):
        a = math.radians(self.angle)
        self.x += math.cos(a) * n
        self.y += math.sin(a) * n

    def _base(self, kind):
        return {"k": kind, "x": self.x, "y": self.y, "a": self.angle, "op": self.opacity,
                "l": self.layer, "c": self.color}


_Thing._numset = frozenset(_Thing._numbers)


class _Circle(_Thing):
    _numbers = _Thing._numbers + ("r", "outline")
    _where = "circle"

    def __init__(self, x, y, r, color, outline):
        self.r = r
        self.outline = outline
        super().__init__(x, y, color)

    @property
    def width(self):
        return self.r * 2

    @width.setter
    def width(self, v):
        self.r = v / 2

    height = width

    def contains(self, x, y):
        return math.hypot(x - self.x, y - self.y) <= self.r

    def _pack(self):
        d = self._base("c")
        d.update(r=self.r, o=self.outline)
        return d


class _Rect(_Thing):
    _numbers = _Thing._numbers + ("width", "height", "round", "outline")
    _where = "rect"

    def __init__(self, x, y, w, h, color, round, outline):
        self.width = w
        self.height = h
        self.round = round
        self.outline = outline
        super().__init__(x, y, color)

    def _pack(self):
        d = self._base("r")
        d.update(w=self.width, h=self.height, rd=self.round, o=self.outline)
        return d


class _Line(_Thing):
    _numbers = _Thing._numbers + ("x1", "y1", "x2", "y2", "thick")
    _where = "line"

    def __init__(self, x1, y1, x2, y2, color, thick):
        self.x1, self.y1, self.x2, self.y2 = x1, y1, x2, y2
        self.thick = thick
        self.__dict__["visible"] = True
        self.__dict__["_alive"] = True
        self.angle = 0
        self.opacity = 1
        self.layer = 0
        self.color = color
        _rt.add(self)

    # x, y: the middle; moving it moves both ends
    @property
    def x(self):
        return (self.x1 + self.x2) / 2

    @x.setter
    def x(self, v):
        d = _num(v, "x", "line") - self.x
        self.x1 += d
        self.x2 += d

    @property
    def y(self):
        return (self.y1 + self.y2) / 2

    @y.setter
    def y(self, v):
        d = _num(v, "y", "line") - self.y
        self.y1 += d
        self.y2 += d

    @property
    def width(self):
        return abs(self.x2 - self.x1)

    @property
    def height(self):
        return abs(self.y2 - self.y1)

    def _box(self):
        return min(self.x1, self.x2), min(self.y1, self.y2), max(self.x1, self.x2), max(self.y1, self.y2)

    def _pack(self):
        d = self._base("ln")
        d.update(x1=self.x1, y1=self.y1, x2=self.x2, y2=self.y2, w=self.thick)
        return d


class _Polygon(_Thing):
    """Corners are kept around the middle (x, y): moving x, y moves the whole shape,
    angle turns it."""
    _numbers = _Thing._numbers + ("outline",)
    _where = "polygon"

    def __init__(self, points, color, outline):
        xs = [p[0] for p in points]
        ys = [p[1] for p in points]
        cx = (min(xs) + max(xs)) / 2
        cy = (min(ys) + max(ys)) / 2
        self.__dict__["_pts"] = [(px - cx, py - cy) for px, py in points]
        self.outline = outline
        super().__init__(cx, cy, color)

    def _turned(self):
        a = math.radians(self.angle)
        c, s = math.cos(a), math.sin(a)
        return [(px * c - py * s, px * s + py * c) for px, py in self._pts]

    @property
    def points(self):
        """The corners where they are now: [(x, y), ...]. Can be set: the shape changes."""
        return [(self.x + px, self.y + py) for px, py in self._turned()]

    @points.setter
    def points(self, points):
        if not (isinstance(points, (list, tuple)) and len(points) >= 3):
            raise TypeError("polygon.points: give at least 3 corners, like [(0, 0), (50, 0), (25, 40)]")
        # One pass: games like a 2.5D road set hundreds of these every frame
        pts = []
        minx = miny = float("inf")
        maxx = maxy = float("-inf")
        for p in points:
            x = float(p[0])
            y = float(p[1])
            if x < minx:
                minx = x
            if x > maxx:
                maxx = x
            if y < miny:
                miny = y
            if y > maxy:
                maxy = y
            pts.append((x, y))
        cx = (minx + maxx) / 2
        cy = (miny + maxy) / 2
        d = self.__dict__
        d["_pts"] = [(x - cx, y - cy) for x, y in pts]
        d["angle"] = 0
        if _rt.anims and self in _rt.anims:
            self.x = cx      # stops an animation of x, y
            self.y = cy
        else:
            d["x"] = cx
            d["y"] = cy

    def _box(self):
        pts = self.points
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        return min(xs), min(ys), max(xs), max(ys)

    @property
    def width(self):
        l, _, r, _ = self._box()
        return r - l

    @property
    def height(self):
        _, t, _, b = self._box()
        return b - t

    def _pack(self):
        d = self._base("p")
        d.update(pts=self._pts, o=self.outline)
        return d


class _Text(_Thing):
    _numbers = _Thing._numbers + ("size",)
    _fields = _Thing._fields + ("text",)
    _where = "text"

    def __init__(self, s, x, y, color, size):
        self.text = s
        self.size = size
        super().__init__(x, y, color)

    @property
    def width(self):
        s = str(self.text)
        w = _rt.text_widths.get((s, float(self.size)))
        return w if w is not None else len(s) * self.size * 0.55

    @property
    def height(self):
        return self.size * 1.2

    def _pack(self):
        d = self._base("t")
        d.update(s=str(self.text), size=self.size)
        return d


class _Sprite(_Thing):
    _numbers = _Thing._numbers + ("size",)
    _fields = _Thing._fields + ("image", "flip")
    _where = "sprite"

    def __init__(self, image, x, y, size):
        self.image = image
        self.size = size
        self.flip = False
        super().__init__(x, y, "#ffffff")

    def __setattr__(self, name, value):
        if name == "image":
            value = _check_image(value, "sprite")
        _Thing.__setattr__(self, name, value)

    def _aspect(self):
        if not _is_file(self.image):
            return 1.0
        a = _rt.image_aspect.get(self.image)
        if a is None:
            a = _rt.image_aspect[self.image] = _png_aspect(self.image)
        return a

    # An emoji's picture is smaller than its square: its box (edges, touches) is 80% of size,
    # so a bird dies when it is seen to touch a pipe.
    EMOJI_BOX = 0.8

    @property
    def width(self):
        if not _is_file(self.image):
            return self.size * self.EMOJI_BOX
        a = self._aspect()
        return self.size if a >= 1 else self.size * a

    @property
    def height(self):
        if not _is_file(self.image):
            return self.size * self.EMOJI_BOX
        a = self._aspect()
        return self.size / a if a >= 1 else self.size

    def _pack(self):
        d = self._base("s")
        d.update(img=self.image, file=_is_file(self.image), w=self.width, h=self.height,
                 size=self.size, f=bool(self.flip))
        return d


def _is_file(image):
    return image.lower().endswith(_IMAGE_EXT)


def _check_image(image, where):
    if not isinstance(image, str) or not image:
        raise TypeError('%s: give an emoji like "🚀" or a picture file like "ship.png", not %r'
                        % (where, image))
    if _is_file(image):
        _project_file(image, _IMAGE_EXT, where)
    return image


def _hit(a, b):
    if isinstance(a, _Circle) and isinstance(b, _Circle):
        return math.hypot(a.x - b.x, a.y - b.y) < a.r + b.r
    if isinstance(b, _Circle):
        a, b = b, a
    if isinstance(a, _Circle):
        if isinstance(b, _Line):
            return _segment_distance(a.x, a.y, b) < a.r + b.thick / 2
        l, t, r, bt = b._box()
        cx = min(max(a.x, l), r)
        cy = min(max(a.y, t), bt)
        return math.hypot(a.x - cx, a.y - cy) < a.r
    l1, t1, r1, b1 = a._box()
    l2, t2, r2, b2 = b._box()
    return l1 < r2 and l2 < r1 and t1 < b2 and t2 < b1


def _segment_distance(px, py, ln):
    dx, dy = ln.x2 - ln.x1, ln.y2 - ln.y1
    n = dx * dx + dy * dy
    k = 0 if n == 0 else max(0, min(1, ((px - ln.x1) * dx + (py - ln.y1) * dy) / n))
    return math.hypot(px - (ln.x1 + k * dx), py - (ln.y1 + k * dy))


# ---------------------------------------------------------------- making things

def circle(x, y, r, color="#ffffff", outline=0):
    """A circle; x, y is its middle."""
    _num(x, "x", "circle"), _num(y, "y", "circle"), _num(r, "r", "circle")
    return _Circle(x, y, r, color, outline)


def rect(x, y, width, height, color="#ffffff", round=0, outline=0):
    """A rectangle; x, y is its middle."""
    for v, n in ((x, "x"), (y, "y"), (width, "width"), (height, "height")):
        _num(v, n, "rect")
    return _Rect(x, y, width, height, color, round, outline)


def line(x1, y1, x2, y2, color="#ffffff", thick=2, **wrong):
    """A line from (x1, y1) to (x2, y2); thick is how thick it is."""
    if "width" in wrong:
        raise TypeError("line(): a line's thickness is thick=, like line(0, 0, 100, 100, \"#ffffff\", thick=%r)"
                        % (wrong["width"],))
    if wrong:
        raise TypeError("line() has no %s=" % next(iter(wrong)))
    for v, n in ((x1, "x1"), (y1, "y1"), (x2, "x2"), (y2, "y2"), (thick, "thick")):
        _num(v, n, "line")
    return _Line(x1, y1, x2, y2, color, thick)


def polygon(points, color="#ffffff", outline=0):
    """A shape with corners: polygon([(100, 300), (200, 200), (300, 300)], "#8b4513") is a roof.
    x, y is its middle; angle turns it."""
    ok = isinstance(points, (list, tuple)) and len(points) >= 3 and all(
        isinstance(p, (list, tuple)) and len(p) == 2 for p in points)
    if not ok:
        raise TypeError("polygon(): give at least 3 corners, like [(100, 300), (200, 200), (300, 300)]")
    for p in points:
        _num(p[0], "a corner's x", "polygon"), _num(p[1], "a corner's y", "polygon")
    return _Polygon([(float(p[0]), float(p[1])) for p in points], color, outline)


class Figure(_Thing):
    """One thing made of parts: a house, a hero, a car.

        house = figure(
            rect(0, 0, 120, 100, "#c0392b"),
            polygon([(-70, -50), (0, -110), (70, -50)], "#8b4513"),
        )
        house.x = 100

    The parts' x, y count from the figure's middle (0, 0); the figure moves, turns (angle),
    grows (scale), fades and touches as one thing. A class of your own can be a figure:
    class Bird(Figure).
    """
    _numbers = _Thing._numbers + ("scale",)
    _fields = _Thing._fields + ("flip",)
    _where = "figure"

    def __init__(self, *parts, x=0, y=0):
        if len(parts) == 1 and isinstance(parts[0], (list, tuple)):
            parts = tuple(parts[0])
        if not parts:
            raise TypeError("figure(): give it its parts, like figure(circle(0, 0, 20), rect(0, 30, 10, 40))")
        self.__dict__["_parts"] = []
        for p in parts:
            if not isinstance(p, _Thing):
                raise TypeError("figure(): a part is a thing like circle(...) or rect(...), not %r" % (p,))
            if p.__dict__.get("_parent") is not None:
                raise ValueError("figure(): this %s is already a part of another figure "
                                 "(use .copy() for another one)" % p._where)
            if p in _rt.objects:
                _rt.objects.remove(p)
            p.__dict__["_parent"] = self
            self._parts.append(p)
        self.scale = 1
        self.flip = False
        self.__dict__["_born"] = time.perf_counter()
        _Thing.__init__(self, x, y, "#ffffff")

    @property
    def parts(self):
        """The parts, in the order they are drawn."""
        return list(self._parts)

    def _box(self):
        boxes = [p._box() for p in self._parts if p.visible]
        if not boxes:
            return self.x, self.y, self.x, self.y
        s = self.scale
        l, r = min(b[0] for b in boxes), max(b[2] for b in boxes)
        if self.flip:   # mirrored left to right
            l, r = -r, -l
        return (self.x + l * s, self.y + min(b[1] for b in boxes) * s,
                self.x + r * s, self.y + max(b[3] for b in boxes) * s)

    @property
    def width(self):
        l, _, r, _ = self._box()
        return r - l

    @property
    def height(self):
        _, t, _, b = self._box()
        return b - t

    def _pack(self):
        d = self._base("f")
        d.update(s=self.scale, f=bool(self.flip), parts=[p._pack() for p in self._parts if p.visible])
        return d


def figure(*parts, x=0, y=0):
    """One thing made of parts; the parts' x, y count from its middle. See Figure."""
    return Figure(*parts, x=x, y=y)


def text(words, x, y, color="#ffffff", size=20):
    """Words on the screen; x, y is their middle."""
    if isinstance(words, (int, float)) and isinstance(y, str):
        raise TypeError('text(): the words come first: text("%s", %s, %s)' % (y, words, x))
    _num(x, "x", "text"), _num(y, "y", "text")
    return _Text(words, x, y, color, size)


def sprite(image, x, y, size=40):
    """An emoji ("🚀") or a picture from your project ("ship.png"); x, y is its middle."""
    if isinstance(image, (int, float)) and isinstance(y, str):
        raise TypeError('sprite(): the picture comes first: sprite("%s", %s, %s)' % (y, image, x))
    _num(x, "x", "sprite"), _num(y, "y", "sprite")
    return _Sprite(image, x, y, size)


def background(color_or_picture):
    """The color behind everything ("#101030"), or a picture file ("sky.png")."""
    v = color_or_picture
    _rt.ensure_open()
    _rt.bg_set = True
    if isinstance(v, str) and _is_file(v):
        _rt.bg = _project_file(v, _IMAGE_EXT, "background")
    else:
        _rt.bg = _color(v, "background")


class _Screen:
    width = WIDTH
    # True for one frame after the window changed size (full screen on or off, the phone
    # turned): things placed by screen.height can be put in place again.
    resized = False

    @property
    def height(self):
        _rt.ensure_open()   # the window's own height: known once it is open
        return _rt.height

    @property
    def frame(self):
        return _rt.ticks

    @property
    def time(self):
        return time.perf_counter() - _rt.started

    def clear(self):
        """Takes every thing off the screen."""
        for o in list(_rt.objects):
            o.remove()

    def __repr__(self):
        return "screen(width=%d, height=%d)" % (self.width, self.height)


screen = _Screen()


# ---------------------------------------------------------------- time

def frame():
    """Shows what you changed and waits for the next frame (60 a second). Use: while frame():"""
    _rt.tick()
    return True


def wait(seconds):
    """Waits; the screen keeps showing."""
    _num(seconds, "seconds", "wait")
    for _ in range(max(1, round(seconds * FPS))):
        _rt.tick()


def wait_tap():
    """Waits until the screen is tapped."""
    _rt.tick()
    while not touch.pressed:
        _rt.tick()


_every = {}


def every(seconds):
    """True once every so many seconds, else False: if every(0.5): ...  (counts frames, so it
    keeps time with frame()). Each every() in your code keeps its own clock."""
    _num(seconds, "seconds", "every")
    caller = sys._getframe(1)
    # Inside a method (def update(self)) each thing keeps its own clock: every frog jumps
    # on its own beat, not one frog a second for all of them.
    owner = caller.f_locals.get("self")
    key = (caller.f_code.co_filename, caller.f_lineno, id(owner) if owner is not None else None)
    due = _every.get(key)
    if due is None or _rt.ticks >= due:
        _every[key] = _rt.ticks + max(1, round(seconds * FPS))
        return True
    return False


# ---------------------------------------------------------------- input

class _Touch:
    def __init__(self):
        self.down = False
        self.x = WIDTH / 2
        self.y = 0.0
        self.pressed = False
        self.released = False
        self.swipe = None
        self._press = None

    def _new_frame(self):
        self.pressed = False
        self.released = False
        self.swipe = None

    def __repr__(self):
        return "touch(down=%s, x=%d, y=%d)" % (self.down, self.x, self.y)


class _Keys:
    NAMES = ("left", "right", "up", "down", "a", "b")

    def __init__(self):
        for n in self.NAMES:
            setattr(self, n, False)

    def __repr__(self):
        return "keys(%s)" % ", ".join(n for n in self.NAMES if getattr(self, n)) or "keys()"


class _Tilt:
    def __init__(self):
        self.x = 0.0
        self.y = 0.0

    def __repr__(self):
        return "tilt(x=%.2f, y=%.2f)" % (self.x, self.y)


touch = _Touch()
keys = _Keys()
tilt = _Tilt()


def vibrate(seconds=0.05):
    _rt.send({"t": "vibrate", "s": _num(seconds, "seconds", "vibrate")})


# ---------------------------------------------------------------- sound

_NOTE = re.compile(r"([A-Ga-g])([#b]?)(\d)")
_STEPS = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}


def _freq(note, where):
    if isinstance(note, (int, float)) and not isinstance(note, bool):
        return float(note)
    m = _NOTE.fullmatch(str(note))
    if not m:
        raise ValueError('%s: a note looks like "C4", "F#4" or "Bb3" (or a number like 440), not %r'
                         % (where, note))
    letter, sign, octave = m.groups()
    midi = (int(octave) + 1) * 12 + _STEPS[letter.upper()] + {"#": 1, "b": -1, "": 0}[sign]
    return 440.0 * 2 ** ((midi - 69) / 12)


def sound(which, volume=1.0):
    """Plays one of our sounds (sound(Sound.COIN)) or a file from your project ("boom.wav")."""
    if isinstance(which, str) and which.lower().endswith(_SOUND_EXT):
        _project_file(which, _SOUND_EXT, "sound")
        _rt.send({"t": "sound", "file": which, "v": volume})
        return
    which = _choice(which, Sound, "sound() (or a file like \"boom.wav\")")
    _rt.send({"t": "sound", "name": which.value, "v": volume})


def tone(note, seconds=0.2, volume=0.5):
    """Plays a note ("C4", "A#3") or a frequency (440) for some seconds; does not wait."""
    _rt.send({"t": "tone", "f": _freq(note, "tone"), "s": seconds, "v": volume})


def melody(notes, tempo=120, volume=0.5):
    """Plays notes one after another: "C4 E4 G4 - C5" (- is a rest). Does not wait."""
    beat = 60.0 / tempo
    seq = []
    for word in str(notes).split():
        seq.append(None if word == "-" else _freq(word, "melody"))
    _rt.send({"t": "melody", "notes": seq, "beat": beat, "v": volume})


class _Music:
    def __call__(self, file, volume=0.6):
        """Plays a music file from your project again and again."""
        _project_file(file, _SOUND_EXT, "music")
        _rt.send({"t": "music", "file": file, "v": volume})

    def stop(self):
        _rt.send({"t": "music_stop"})


music = _Music()


# ---------------------------------------------------------------- groups

class Group:
    """Things of one kind: bricks, bullets, aliens.

        bricks = group()
        bricks.add(rect(...))
        hit = ball.touches(bricks)
        if hit:
            hit.remove()            # off the screen and out of the group
        if len(bricks) == 0: ...

    A thing that is removed leaves its groups by itself, and a for loop over a group may
    remove things as it goes.
    """

    def __init__(self):
        self._items = []

    def add(self, thing):
        """Puts a thing in the group and gives it back: ship = enemies.add(sprite("👾", 50, 0))."""
        if not isinstance(thing, _Thing):
            raise TypeError("group.add(): give it a thing like rect(...) or sprite(...), not %r"
                            % (thing,))
        if not thing._alive:
            return thing
        if thing not in self._items:
            self._items.append(thing)
            thing.__dict__.setdefault("_groups", []).append(self)
        return thing

    def _drop(self, thing):
        if thing in self._items:
            self._items.remove(thing)

    def __iter__(self):
        return iter(list(self._items))   # a copy: the loop may remove things

    def __len__(self):
        return len(self._items)

    def __bool__(self):
        return bool(self._items)

    def __contains__(self, thing):
        return thing in self._items

    def __getitem__(self, i):
        return self._items[i]

    def move(self, dx, dy):
        """Moves every thing in the group."""
        for t in list(self._items):
            t.x += dx
            t.y += dy

    def clear(self):
        """Removes every thing in the group from the screen."""
        for t in list(self._items):
            t.remove()

    def __repr__(self):
        return "group(%d things)" % len(self._items)


def group():
    """A new, empty group."""
    return Group()
