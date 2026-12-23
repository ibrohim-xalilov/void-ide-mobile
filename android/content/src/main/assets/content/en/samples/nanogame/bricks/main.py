# Bricks: drag the paddle, break every brick. The grey bricks need two hits.
# Catch a falling 🍄 and your paddle grows for a while.
# Try it: add rows of bricks, or change the ball's SPEED.
from nanogame import *
import random
import math

SPEED = 6.5
ROWS = ["#ff5370", "#ff8a4c", "#ffcb47", "#7ee07e", "#4fc3f7", "#7c8cff", "#c77dff"]

background("#0c0a1d")
for i in range(5):
    circle(random.randint(0, 400), random.randint(100, 700), random.randint(80, 160), random.choice(ROWS) + "08")

bricks = group()
strong_bricks = []
for row in range(len(ROWS)):
    for col in range(8):
        color = ROWS[row]
        strong = row < 2 and (col + row) % 3 == 0      # some bricks at the top need two hits
        if strong:
            color = "#9e9eb8"
        brick = figure(
            rect(0, 0, 44, 18, color, round=4),
            rect(0, -6, 38, 3, "#ffffff55", round=2),     # shine
            x=26 + col * 49.7, y=110 + row * 24,
        )
        bricks.add(brick)
        if strong:
            strong_bricks.append(brick)

paddle = rect(200, screen.height - 60, 90, 14, "#e8e8ff", round=7)
paddle_glow = rect(200, screen.height - 60, 110, 30, "#7c8cff30", round=15)
ball = circle(200, screen.height - 80, 8)
ball_glow = circle(200, screen.height - 80, 16, "#ffffff22")

score = text("0", 200, 45, size=30)
lives = []
for i in range(3):
    lives.append(circle(380 - i * 20, 45, 6, "#e8e8ff"))
effects = group()
drops = group()


class Spark(Figure):
    """A piece of a broken brick: it falls and fades."""
    def __init__(self, x, y, color):
        super().__init__(rect(0, 0, random.randint(3, 7), random.randint(3, 7), color))
        self.x = x
        self.y = y
        self.dx = random.uniform(-3, 3)
        self.dy = random.uniform(-4, 1)
        self.spin = random.uniform(-15, 15)

    def update(self):
        self.dy += 0.25
        self.x += self.dx
        self.y += self.dy
        self.angle += self.spin
        self.opacity -= 0.025
        if self.opacity <= 0:
            self.remove()


def launch():
    global dx, dy
    angle = math.radians(random.uniform(-30, 30))
    dx = math.sin(angle) * SPEED
    dy = -math.cos(angle) * SPEED


info = text("drag to move · tap to launch", 200, 400, "#9a98c8", size=18)
dx = 0
dy = 0
held = True          # the ball waits on the paddle
points = 0
big_until = 0

while frame():
    if screen.resized:
        paddle.y = screen.height - 60
        paddle_glow.y = paddle.y

    if touch.down:
        paddle.glide(touch.x, paddle.y, 0.06)
    if paddle.left < 0:
        paddle.left = 0
    if paddle.right > screen.width:
        paddle.right = screen.width
    paddle_glow.x = paddle.x
    paddle_glow.width = paddle.width + 20

    if held:
        ball.x = paddle.x
        ball.bottom = paddle.top - 2
        if touch.released:
            held = False
            info.animate(opacity=0, seconds=0.3)
            launch()
            sound(Sound.CLICK)
    else:
        before_x = ball.x
        before_y = ball.y
        ball.x += dx
        ball.y += dy

        if ball.left < 0 or ball.right > screen.width:
            dx = -dx
            ball.x = before_x
            tone(520, 0.04, volume=0.2)
        if ball.top < 70:
            dy = abs(dy)
            tone(520, 0.04, volume=0.2)

        # The paddle: where it hits decides where it goes
        if dy > 0 and ball.touches(paddle):
            off = (ball.x - paddle.x) / (paddle.width / 2)
            angle = math.radians(off * 60)
            dx = math.sin(angle) * SPEED
            dy = -math.cos(angle) * SPEED
            paddle_glow.opacity = 1
            paddle_glow.animate(opacity=0.4, seconds=0.3)
            tone(330, 0.06, volume=0.3)

        hit = ball.touches(bricks)
        if hit:
            # Came in from the side, or from above or below?
            ball.x = before_x
            if ball.touches(hit):
                dy = -dy
            else:
                dx = -dx
            ball.y = before_y
            row = int((hit.y - 110) // 24)
            if hit in strong_bricks:
                strong_bricks.remove(hit)
                hit.parts[0].color = "#5f5f78"     # cracked: one more hit
                tone(200, 0.08, volume=0.4)
            else:
                hit.remove()
                points += 10
                score.text = points
                tone(880 - row * 70, 0.09, volume=0.35)
                color = hit.parts[0].color
                for i in range(8):
                    Spark(hit.x, hit.y, color)
                ghost = effects.add(rect(hit.x, hit.y, 44, 18, color, round=4))
                ghost.animate(width=64, height=30, opacity=0, seconds=0.3)
                if random.random() < 0.08:
                    drops.add(sprite("🍄", hit.x, hit.y, size=30))
                if len(bricks) == 0:
                    break

        # Lost the ball
        if ball.top > screen.height:
            sound(Sound.HIT)
            vibrate(0.2)
            lives.pop().animate(r=0, seconds=0.3)
            if len(lives) == 0:
                break
            held = True

    ball_glow.x = ball.x
    ball_glow.y = ball.y

    # 🍄: the paddle grows for eight seconds
    for drop in drops:
        drop.y += 2.5
        drop.angle += 3
        if drop.touches(paddle):
            drop.remove()
            sound(Sound.POWER)
            paddle.animate(width=150, seconds=0.3, ease=Ease.BACK)
            big_until = screen.time + 8
        elif drop.top > screen.height:
            drop.remove()
    if big_until and screen.time > big_until:
        big_until = 0
        paddle.animate(width=90, seconds=0.3)

    for e in effects:
        if not e.moving:
            e.remove()

ball.hide()
ball_glow.hide()
if len(bricks) == 0:
    sound(Sound.WIN)
    end = text("You win!", 200, screen.height / 2, "#ffcb47", size=10)
    for i in range(60):
        Spark(random.randint(0, 400), random.randint(-100, 300), random.choice(ROWS))
else:
    sound(Sound.LOSE)
    end = text("Game over", 200, screen.height / 2, size=10)
end.animate(size=52, seconds=0.8, ease=Ease.ELASTIC)
text(str(points) + " points", 200, screen.height / 2 + 50, "#9a98c8", size=22)
wait(3)   # the pieces still fall
