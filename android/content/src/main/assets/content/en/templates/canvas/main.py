# A canvas: draw a frame, show it with flip(), and again.
# Press ▶; ■ stops it.
import math

import canvas

c = canvas.open(400, 700)
t = 0.0

while True:
  c.clear((20, 20, 30))
  x = 200 + 120 * math.cos(t)
  y = 350 + 120 * math.sin(t)
  c.circle(200, 350, 120, (60, 60, 80), width=2)
  c.circle(x, y, 30, (253, 144, 0))
  c.text(20, 40, "A dot on a circle", (220, 220, 220), size=22)
  c.flip()
  t += 0.04
