# Ping-pong against the computer: move your paddle with your finger. First to 5 wins.
# Try it: make the computer faster (CPU_SPEED) or the ball slower (START_SPEED).
from nanogame import *
import random
import math

WIN = 5
START_SPEED = 6
CPU_SPEED = 4.2
PINK = "#ff2e88"
CYAN = "#22e0ff"

background("#07060f")

# The table: a line across the middle, made of dashes
for x in range(10, 400, 30):
    rect(x, screen.height / 2, 16, 3, "#ffffff22")

cpu_score = text("0", 200, screen.height / 2 - 70, PINK + "40", size=90)
my_score = text("0", 200, screen.height / 2 + 70, CYAN + "40", size=90)

cpu = rect(200, 50, 90, 14, PINK, round=7)
me = rect(200, screen.height - 50, 90, 14, CYAN, round=7)
cpu_glow = rect(200, 50, 110, 30, PINK + "30", round=15)
me_glow = rect(200, screen.height - 50, 110, 30, CYAN + "30", round=15)

trail = []
for i in range(6):
    trail.append(circle(200, -50, 9 - i, "#ffffff"))
    trail[i].opacity = 0.35 - i * 0.05
ball = circle(200, screen.height / 2, 10)


class Spark(Figure):
    """A bit flying off where the ball hits; it falls and fades away."""
    def __init__(self, x, y, color, up):
        super().__init__(circle(0, 0, random.uniform(1.5, 3.5), color))
        self.x = x
        self.y = y
        self.dx = random.uniform(-4, 4)
        self.dy = random.uniform(1, 6) * up

    def update(self):
        self.x += self.dx
        self.y += self.dy
        self.dx *= 0.95
        self.dy *= 0.95
        self.opacity -= 0.04
        if self.opacity <= 0:
            self.remove()


def burst(x, y, color, up):
    for i in range(14):
        Spark(x, y, color, up)


def serve(towards):
    """The ball back in the middle; after a moment it goes towards  1 (me) or -1 (cpu)."""
    global dx, dy, speed
    ball.x = 200
    ball.y = screen.height / 2
    ball.r = 0
    ball.animate(r=10, seconds=0.5, ease=Ease.BACK)
    wait(0.7)
    speed = START_SPEED
    angle = math.radians(random.uniform(-35, 35))
    dx = math.sin(angle) * speed
    dy = math.cos(angle) * speed * towards


def bounce(paddle, glow, up):
    """The ball off a paddle: hit it near an end and it flies off to that side."""
    global dx, dy, speed
    speed = min(speed + 0.4, 13)
    off = (ball.x - paddle.x) / (paddle.width / 2)      # -1 left end … 1 right end
    angle = math.radians(off * 55)
    dx = math.sin(angle) * speed
    dy = math.cos(angle) * speed * up
    burst(ball.x, ball.y, paddle.color, up)
    glow.opacity = 1
    glow.animate(opacity=0.3, seconds=0.4)
    tone(880 if up < 0 else 660, 0.08, volume=0.3)


title = text("PONG", 200, screen.height / 2 - 190, CYAN, size=64)
info = text("drag to move · first to " + str(WIN) + " wins · tap to start", 200, screen.height / 2 + 150, "#9a98b8", size=16)
wait_tap()
title.animate(opacity=0, seconds=0.3)
info.animate(opacity=0, seconds=0.3)

mine = 0
theirs = 0
speed = START_SPEED
dx = 0
dy = 0
serve(1)

while frame():
    if screen.resized:
        me.y = screen.height - 50
        me_glow.y = me.y
        my_score.y = screen.height / 2 + 70
        cpu_score.y = screen.height / 2 - 70

    # My paddle: follows the finger, softly
    if touch.down:
        me.glide(touch.x, me.y, 0.08)
    if me.left < 0:
        me.left = 0
    if me.right > screen.width:
        me.right = screen.width
    me_glow.x = me.x

    # The computer's paddle: goes after the ball, but it is not too fast
    if ball.x > cpu.x + 10:
        cpu.x += min(CPU_SPEED, ball.x - cpu.x)
    if ball.x < cpu.x - 10:
        cpu.x -= min(CPU_SPEED, cpu.x - ball.x)
    cpu_glow.x = cpu.x

    # The ball, and its tail behind it
    for i in range(len(trail) - 1, 0, -1):
        trail[i].x = trail[i - 1].x
        trail[i].y = trail[i - 1].y
    trail[0].x = ball.x
    trail[0].y = ball.y
    ball.x += dx
    ball.y += dy

    if ball.left < 0:
        ball.left = 0
        dx = abs(dx)
        tone(440, 0.05, volume=0.2)
    if ball.right > screen.width:
        ball.right = screen.width
        dx = -abs(dx)
        tone(440, 0.05, volume=0.2)
    if dy > 0 and ball.touches(me):
        bounce(me, me_glow, -1)
    if dy < 0 and ball.touches(cpu):
        bounce(cpu, cpu_glow, 1)

    # A goal
    if ball.top > screen.height or ball.bottom < 0:
        if ball.bottom < 0:
            mine += 1
            my_score.text = mine
            my_score.color = CYAN
            my_score.animate(color=CYAN + "40", seconds=1)
            burst(ball.x, 0, CYAN, 1)
            sound(Sound.COIN)
        else:
            theirs += 1
            cpu_score.text = theirs
            cpu_score.color = PINK
            cpu_score.animate(color=PINK + "40", seconds=1)
            burst(ball.x, screen.height, PINK, -1)
            sound(Sound.HIT)
            vibrate(0.1)
        if mine == WIN or theirs == WIN:
            break
        serve(1 if ball.bottom < 0 else -1)

ball.hide()
if mine == WIN:
    sound(Sound.WIN)
    end = text("You win!", 200, screen.height / 2, CYAN)
else:
    sound(Sound.LOSE)
    end = text("Computer wins", 200, screen.height / 2, PINK)
end.size = 10
end.animate(size=48, seconds=0.8, ease=Ease.ELASTIC)
