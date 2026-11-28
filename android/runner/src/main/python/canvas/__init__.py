"""Void IDE canvas: a minimal drawing surface shown inside the app.

    import canvas
    c = canvas.open(400, 700)
    while True:
        c.clear((20, 20, 30))
        c.circle(200, 350, 40, (255, 200, 0))
        c.flip()

Draw calls are packed into one buffer. flip() sends the whole frame to the app
in a single call and waits until the previous frame has been drawn, so a loop
around flip() runs at the display's pace (usually 60 FPS).

Frame format (little-endian), one command after another:
    1 CLEAR   color:u32
    2 RECT    x y w h width:f32  color:u32      width 0 = filled
    3 CIRCLE  x y r width:f32    color:u32
    4 LINE    x1 y1 x2 y2 width:f32 color:u32
    5 TEXT    x y size:f32 color:u32 len:u16 utf8[len]
Colors are ARGB.
"""

import struct

_bridge = None   # set by void_runner
_current = None

MAX_FRAME_BYTES = 512 * 1024

_CLEAR = struct.Struct("<BI")
_RECT = struct.Struct("<B5fI")
_CIRCLE = struct.Struct("<B4fI")
_LINE = struct.Struct("<B5fI")
_TEXT = struct.Struct("<B3fIH")

_argb_cache = {}


def _argb(color):
    key = tuple(color) if isinstance(color, list) else color
    value = _argb_cache.get(key)
    if value is None:
        value = _to_argb(key)
        _argb_cache[key] = value
    return value


def _to_argb(color):
    if isinstance(color, int):
        return (0xFF000000 | color) if color <= 0xFFFFFF else color & 0xFFFFFFFF
    if isinstance(color, tuple) and len(color) in (3, 4):
        r, g, b = (max(0, min(255, int(c))) for c in color[:3])
        a = max(0, min(255, int(color[3]))) if len(color) == 4 else 255
        return (a << 24) | (r << 16) | (g << 8) | b
    raise ValueError("color must be (r, g, b), (r, g, b, a) or 0xRRGGBB: %r" % (color,))


class Canvas:
    def __init__(self, width, height):
        self.width = width
        self.height = height
        self._buf = bytearray()
        self._frames = 0
        self._drawn = 0
        self._draw_us = 0

    def clear(self, color=(0, 0, 0)):
        self._buf += _CLEAR.pack(1, _argb(color))

    def rect(self, x, y, w, h, color, width=0):
        self._buf += _RECT.pack(2, x, y, w, h, width, _argb(color))

    def circle(self, x, y, r, color, width=0):
        self._buf += _CIRCLE.pack(3, x, y, r, width, _argb(color))

    def line(self, x1, y1, x2, y2, color, width=1):
        self._buf += _LINE.pack(4, x1, y1, x2, y2, width, _argb(color))

    def text(self, x, y, s, color=(255, 255, 255), size=16):
        data = str(s).encode("utf-8")[:65535]
        self._buf += _TEXT.pack(5, x, y, size, _argb(color), len(data))
        self._buf += data

    @property
    def frame_bytes(self):
        """Size of the frame being built, in bytes."""
        return len(self._buf)

    def flip(self):
        if len(self._buf) > MAX_FRAME_BYTES:
            size = len(self._buf)
            self._buf.clear()
            raise RuntimeError("frame too big: %d KB (the limit is %d KB)" % (size // 1024, MAX_FRAME_BYTES // 1024))
        frame = bytes(self._buf)
        self._buf.clear()
        draw_us = _bridge.submitFrame(frame)
        self._frames += 1
        if draw_us >= 0:
            self._drawn += 1
            self._draw_us += draw_us


def open(width=400, height=700) -> Canvas:
    """Shows the canvas in the app; width x height are logical pixels."""
    global _current
    if _bridge is None:
        raise RuntimeError("canvas works only inside Void IDE")
    _bridge.openCanvas(int(width), int(height))
    # Return the new object itself, not the global: completion engines (Jedi)
    # infer the type from this line, and the global is None at module level.
    c = Canvas(int(width), int(height))
    _current = c
    return c


def stats(reset=False):
    """{'frames': sent, 'draw_ms': average time the app spent drawing a frame}."""
    c = _current
    if c is None:
        return {"frames": 0, "draw_ms": 0.0}
    result = {
        "frames": c._frames,
        "draw_ms": (c._draw_us / c._drawn / 1000.0) if c._drawn else 0.0,
    }
    if reset:
        c._frames = c._drawn = c._draw_us = 0
    return result
