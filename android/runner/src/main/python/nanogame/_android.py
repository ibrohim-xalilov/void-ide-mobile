"""nanogame in the app: frames go to the runner's bridge (MSG_FRAME, drawn by NanogameView), events
(sound, vibrate, hints) go out as MSG_GAME_EVENT, input (touch, keys, tilt, sizes) comes back
as MSG_GAME_INPUT.

Frame format (little-endian), one command after another; see NanogameView.kt:
    1  BG_COLOR  argb:u32
    2  BG_IMAGE  str
    16 PUSH      x y angle scale opacity:f32 flip:u8       a figure: its parts follow
    17 POP
    32 CIRCLE    x y angle opacity r outline:f32 argb:u32
    33 RECT      x y angle opacity w h round outline:f32 argb:u32
    34 LINE      x1 y1 x2 y2 thick opacity:f32 argb:u32
    35 POLYGON   x y angle opacity outline:f32 argb:u32 n:u16 (px py:f32)*n
    36 TEXT      x y angle opacity size:f32 argb:u32 str
    37 SPRITE    x y angle opacity size w h:f32 flip file:u8 str
str = len:u16 utf8[len]. Angles in degrees; parts' x, y count from their figure's middle.
"""

import json
import struct
import threading
import time

BG_COLOR, BG_IMAGE = 1, 2
PUSH, POP = 16, 17
CIRCLE, RECT, LINE, POLYGON, TEXT, SPRITE = 32, 33, 34, 35, 36, 37

MAX_FRAME_BYTES = 512 * 1024   # Protocol.MAX_FRAME_BYTES: a Binder transaction must stay small

_BG = struct.Struct("<BI")
_PUSH = struct.Struct("<B5fB")
_CIRCLE = struct.Struct("<B6fI")
_RECT = struct.Struct("<B8fI")
_LINE = struct.Struct("<B6fI")
_POLY = struct.Struct("<B5fIH")
_POINT = struct.Struct("<2f")
_TEXT = struct.Struct("<B5fI")
_SPRITE = struct.Struct("<B7fBB")
_LEN = struct.Struct("<H")

_argb_cache = {}


def _argb(color):
    """"#rrggbb" or "#rrggbbaa" (checked by nanogame) -> 0xAARRGGBB."""
    v = _argb_cache.get(color)
    if v is None:
        rgb = int(color[1:7], 16)
        a = int(color[7:9], 16) if len(color) == 9 else 255
        v = _argb_cache[color] = (a << 24) | rgb
    return v


def _str(b, s):
    data = str(s).encode("utf-8")[:65535]
    b += _LEN.pack(len(data))
    b += data


def _thing(b, o):
    k = o["k"]
    if k == "f":
        b += _PUSH.pack(PUSH, o["x"], o["y"], o["a"], o["s"], o["op"], 1 if o["f"] else 0)
        for p in sorted(o["parts"], key=lambda d: d["l"]):
            _thing(b, p)
        b.append(POP)
    elif k == "c":
        b += _CIRCLE.pack(CIRCLE, o["x"], o["y"], o["a"], o["op"], o["r"], o["o"], _argb(o["c"]))
    elif k == "r":
        b += _RECT.pack(RECT, o["x"], o["y"], o["a"], o["op"], o["w"], o["h"], o["rd"], o["o"], _argb(o["c"]))
    elif k == "ln":
        b += _LINE.pack(LINE, o["x1"], o["y1"], o["x2"], o["y2"], o["w"], o["op"], _argb(o["c"]))
    elif k == "p":
        pts = o["pts"]
        b += _POLY.pack(POLYGON, o["x"], o["y"], o["a"], o["op"], o["o"], _argb(o["c"]), len(pts))
        for px, py in pts:
            b += _POINT.pack(px, py)
    elif k == "t":
        b += _TEXT.pack(TEXT, o["x"], o["y"], o["a"], o["op"], o["size"], _argb(o["c"]))
        _str(b, o["s"])
    elif k == "s":
        b += _SPRITE.pack(SPRITE, o["x"], o["y"], o["a"], o["op"], o["size"], o["w"], o["h"],
                          1 if o["f"] else 0, 1 if o["file"] else 0)
        _str(b, o["img"])


def pack(scene):
    """A scene dict (_Runtime.scene) as a frame; tests use it. The app uses pack_runtime."""
    b = bytearray()
    bg = scene["bg"]
    if bg.startswith("#"):
        b += _BG.pack(BG_COLOR, _argb(bg))
    else:
        b.append(BG_IMAGE)
        _str(b, bg)
    for o in scene["objs"]:
        _thing(b, o)
    return bytes(b)


# ---------------------------------------------------------------- straight from the things
# The same frame as pack(rt.scene()), without building a dict per thing first: on a budget
# phone that halves the time a frame of a few hundred things takes.

def _layer(o):
    return o.__dict__["layer"]


def _pack_thing(b, o, nanogame):
    d = o.__dict__
    kind = o.__class__
    if isinstance(o, nanogame.Figure):
        b += _PUSH.pack(PUSH, d["x"], d["y"], d["angle"], d["scale"], d["opacity"], 1 if d["flip"] else 0)
        for p in sorted((p for p in d["_parts"] if p.__dict__["visible"]), key=_layer):
            _pack_thing(b, p, nanogame)
        b.append(POP)
    elif kind is nanogame._Polygon:
        pts = d["_pts"]
        b += _POLY.pack(POLYGON, d["x"], d["y"], d["angle"], d["opacity"], d["outline"], _argb(d["color"]), len(pts))
        point = _POINT.pack
        for px, py in pts:
            b += point(px, py)
    elif kind is nanogame._Rect:
        b += _RECT.pack(RECT, d["x"], d["y"], d["angle"], d["opacity"], d["width"], d["height"],
                        d["round"], d["outline"], _argb(d["color"]))
    elif kind is nanogame._Circle:
        b += _CIRCLE.pack(CIRCLE, d["x"], d["y"], d["angle"], d["opacity"], d["r"], d["outline"], _argb(d["color"]))
    elif kind is nanogame._Line:
        b += _LINE.pack(LINE, d["x1"], d["y1"], d["x2"], d["y2"], d["thick"], d["opacity"], _argb(d["color"]))
    elif kind is nanogame._Text:
        b += _TEXT.pack(TEXT, d["x"], d["y"], d["angle"], d["opacity"], d["size"], _argb(d["color"]))
        _str(b, d["text"])
    elif kind is nanogame._Sprite:
        b += _SPRITE.pack(SPRITE, d["x"], d["y"], d["angle"], d["opacity"], d["size"], o.width, o.height,
                          1 if d["flip"] else 0, 1 if nanogame._is_file(d["image"]) else 0)
        _str(b, d["image"])
    else:   # something new in nanogame that this file does not know yet: the dict way
        _thing(b, o._pack())


def pack_runtime(rt):
    import nanogame
    b = bytearray()
    bg = rt.bg
    if bg.startswith("#"):
        b += _BG.pack(BG_COLOR, _argb(bg))
    else:
        b.append(BG_IMAGE)
        _str(b, bg)
    for o in sorted((o for o in list(rt.objects) if o.__dict__["visible"]), key=_layer):
        _pack_thing(b, o, nanogame)
    return bytes(b)


class AndroidBackend:
    realtime = True
    autoflush = True
    hints = True

    def __init__(self, bridge):
        self.bridge = bridge
        self.lock = threading.Lock()   # the program's thread and the autoflush thread both draw

    def open(self, rt):
        self.bridge.gameOpen(rt.uses_keys, rt.uses_tilt, rt.files_dir)
        # The window tells its height once it is laid out (usually within a frame or two)
        deadline = time.monotonic() + 5
        while not rt.ready.is_set() and time.monotonic() < deadline:
            for m in self.poll():
                rt.receive(m)
            if not rt.ready.is_set():
                time.sleep(0.01)

    def frame(self, rt):
        data = pack_runtime(rt)
        if len(data) > MAX_FRAME_BYTES:
            raise RuntimeError("the picture is too big to draw (%d KB, the limit is %d KB): "
                               "fewer things on the screen" % (len(data) // 1024, MAX_FRAME_BYTES // 1024))
        with self.lock:
            self.bridge.submitFrame(data)

    def event(self, msg):
        self.bridge.gameEvent(json.dumps(msg))

    def poll(self):
        s = str(self.bridge.gameInput())
        return json.loads(s) if len(s) > 2 else []
