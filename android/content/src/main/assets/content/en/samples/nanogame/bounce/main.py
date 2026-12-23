# Bouncy balls: tap to make a ball, drag it and let go to throw it.
# Each ball rings a note when it hits something: big balls low, small ones high.
# Try it: change GRAVITY or BOUNCE, or the colors.
from nanogame import *
import random

GRAVITY = 0.5
BOUNCE = 0.8          # how much speed a ball keeps when it bounces (1 = all of it)
COLORS = ["#ff4d6d", "#ffd166", "#06d6a0", "#4cc9f0", "#b388ff", "#ff9f1c"]
NOTES = ["C5", "A4", "G4", "E4", "D4", "C4", "A3", "G3"]   # high to low

background("#0d0b1e")
for i in range(7):   # big soft lights far behind
    circle(random.randint(0, 400), random.randint(0, 700), random.randint(60, 140), random.choice(COLORS) + "0c")
floor = rect(200, screen.height + 200, 400, 400, "#1b1736")
floor.top = screen.height - 40
ripples = group()


class Ball(Figure):
    def __init__(self, x, y):
        self.size = random.randint(14, 36)
        color = random.choice(COLORS)
        super().__init__(
            circle(0, 0, self.size + 10, color + "28"),                       # glow
            circle(0, 0, self.size, color),
            circle(-self.size / 3, -self.size / 3, self.size / 4, "#ffffff90"),  # shine
        )
        self.x = x
        self.y = y
        self.dx = 0
        self.dy = 0
        self.held = True
        self.note = NOTES[(self.size - 14) * len(NOTES) // 23]
        self.scale = 0.2
        self.animate(scale=1, seconds=0.25, ease=Ease.BACK)

    def ring(self, x, y, speed):
        if speed < 2:
            return
        tone(self.note, 0.25, volume=min(0.5, speed / 25))
        ripple = ripples.add(circle(x, y, 6, "#ffffff", outline=2))
        ripple.animate(r=self.size + 26, opacity=0, seconds=0.5)

    def update(self):
        if self.held:
            return
        self.dy += GRAVITY
        self.x += self.dx
        self.y += self.dy
        r = self.size
        if self.y + r > floor.top:
            self.y = floor.top - r
            self.ring(self.x, floor.top, abs(self.dy))
            self.dy = -self.dy * BOUNCE
            self.dx *= 0.95
        if self.x - r < 0:
            self.x = r
            self.ring(0, self.y, abs(self.dx))
            self.dx = abs(self.dx) * BOUNCE
        if self.x + r > screen.width:
            self.x = screen.width - r
            self.ring(screen.width, self.y, abs(self.dx))
            self.dx = -abs(self.dx) * BOUNCE


title = text("Bouncy balls", 200, 220, size=42)
info = text("tap to make a ball · drag to throw it", 200, 270, "#8f88c4", size=17)
count = text("", 200, 40, "#8f88c4", size=16)
balls = group()
held = None
last_x = 0
last_y = 0

while frame():
    if screen.resized:
        floor.top = screen.height - 40

    if touch.pressed:
        if len(balls) == 0:            # the first ball: the title goes
            title.animate(opacity=0, y=180, seconds=0.4)
            info.animate(opacity=0, seconds=0.4)
        if held:
            held.held = False          # a quick second tap: the last one flies off
        held = balls.add(Ball(touch.x, touch.y))
        sound(Sound.POP, volume=0.4)
        if len(balls) > 25:
            balls[0].remove()          # the oldest goes
        count.text = str(len(balls)) + " balls"

    if held:
        if touch.down:
            # It follows the finger; the way the finger moves is the way it flies
            held.x = touch.x
            held.y = touch.y
            held.dx = (touch.x - last_x) * 0.8
            held.dy = (touch.y - last_y) * 0.8
        else:
            held.held = False
            held = None
    last_x = touch.x
    last_y = touch.y

    for ripple in ripples:
        if not ripple.moving:
            ripple.remove()
