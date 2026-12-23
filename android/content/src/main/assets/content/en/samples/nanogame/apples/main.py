# Catch the apples: tilt the phone to move the basket (or drag it with your finger).
# An apple shakes on the tree before it falls: watch the tree! 🍏 is worth 3. Watch out for 🐝.
# Try it: change GRAVITY, or how often apples fall.
from nanogame import *
import random

GRAVITY = 0.18

# Sky, sun, clouds
SKY = ["#7ec8f2", "#8dd0f3", "#9dd7f4", "#aedef5", "#bfe5f6", "#d0ecf7"]
background(SKY[-1])
for i in range(6):
    rect(200, i * 90 + 45, 400, 92, SKY[i])
sun = circle(340, 70, 34, "#fff3b0")
circle(340, 70, 54, "#fff3b040")
clouds = []
for x, y in [(60, 140), (250, 210)]:
    clouds.append(figure(circle(-22, 4, 18), circle(0, -6, 24), circle(24, 4, 18), rect(0, 12, 76, 16, "#ffffff", round=8), x=x, y=y))

# The ground (it goes on below: a taller screen still has grass)
ground = rect(200, 0, 400, 800, "#7cc35a")
ground.top = screen.height - 110
grass_line = rect(200, 0, 400, 12, "#69b04a")
grass_line.top = ground.top

# The tree: a trunk down to the grass and a big crown of leaves
trunk = rect(200, 0, 56, ground.top - 120, "#7a4b2a", round=12)
trunk.top = 130
crown = figure(
    circle(-120, 40, 70, "#3f8f3a"),
    circle(120, 40, 70, "#3f8f3a"),
    circle(-60, -10, 85, "#4fa045"),
    circle(60, -10, 85, "#4fa045"),
    circle(0, 40, 90, "#58ac4c"),
    circle(-150, 100, 50, "#3f8f3a"),
    circle(150, 100, 50, "#3f8f3a"),
    x=200, y=110,
)
crown.scale = 0.85

basket = sprite("🧺", 200, screen.height - 110, size=74)
apples = group()
effects = group()


class Apple(Figure):
    """Hangs in the tree and shakes for a moment, then falls faster and faster."""
    def __init__(self, kind):
        super().__init__(sprite(kind, 0, 0, size=38))
        self.kind = kind
        self.x = random.randint(40, 360)
        self.y = random.randint(110, 210)
        self.dy = 0
        self.shake = 50          # frames it shakes before it falls
        self.scale = 0
        self.animate(scale=1, seconds=0.3, ease=Ease.BACK)

    def update(self):
        if self.shake > 0:
            self.shake -= 1
            self.angle = random.choice([-12, 0, 12])
            return
        self.angle = 0
        self.dy += GRAVITY
        self.y += self.dy


class Bee(Figure):
    """Flies across, up and down; catch it and it stings."""
    def __init__(self):
        super().__init__(sprite("🐝", 0, 0, size=34))
        self.kind = "🐝"
        self.dx = random.choice([-2.5, 2.5])
        self.x = -30 if self.dx > 0 else 430
        self.y = screen.height - 260
        self.flip = self.dx > 0
        self.time = 0

    def update(self):
        self.time += 1
        self.x += self.dx
        self.y += 2.2 if self.time % 60 < 30 else -1.2
        if self.x < -40 or self.x > 440:
            self.remove()


score = text("0", 200, 40, "#ffffff", size=36)
hearts = []
for i in range(3):
    hearts.append(sprite("❤️", 370 - i * 32, 40, size=24))

title = text("Apple tree", 200, screen.height - 60, "#ffffff", size=40)
info = text("tilt the phone · tap to start", 200, screen.height - 25, "#2f5d24", size=17)
basket.hide()
wait_tap()
basket.show()
title.animate(opacity=0, seconds=0.3)
info.animate(opacity=0, seconds=0.3)

points = 0
lives = 3

while frame():
    if screen.resized:
        ground.top = screen.height - 110
        grass_line.top = ground.top
        basket.y = screen.height - 110
        trunk.height = ground.top - 120
        trunk.top = 130

    # Tilt moves the basket; a finger does too
    basket.x += tilt.x * 12
    if touch.down:
        basket.glide(touch.x, basket.y, 0.12)
    if basket.left < 0:
        basket.left = 0
    if basket.right > screen.width:
        basket.right = screen.width
    basket.angle = tilt.x * 10

    for cloud in clouds:
        cloud.x += 0.25
        if cloud.left > 400:
            cloud.right = 0

    # A new apple in the tree now and then: more of them at once as you get better
    if len(apples) < 1 + points // 8 and random.random() < 0.03:
        apples.add(Apple("🍏" if random.random() < 0.15 else "🍎"))
        crown.scale = 0.87
        crown.animate(scale=0.85, seconds=0.3)
    if points > 8 and random.random() < 0.004:
        apples.add(Bee())

    for apple in apples:
        if apple.touches(basket):
            apple.remove()
            if apple.kind == "🐝":
                lives -= 1
                sound(Sound.HIT)
                vibrate(0.3)
                ouch = effects.add(text("ouch!", basket.x, basket.y - 50, "#c62828", size=26))
            else:
                gain = 3 if apple.kind == "🍏" else 1
                points += gain
                sound(Sound.COIN, volume=0.6)
                vibrate(0.03)
                ouch = effects.add(text("+" + str(gain), basket.x, basket.y - 50, "#ffffff", size=26))
                score.text = points
                score.size = 48
                score.animate(size=36, seconds=0.3, ease=Ease.BACK)
            ouch.animate(y=ouch.y - 50, opacity=0, seconds=0.7)
            basket.size = 86
            basket.animate(size=74, seconds=0.25, ease=Ease.BACK)
        elif apple.kind != "🐝" and apple.bottom > ground.top + 20:
            # It hits the ground: it rolls a bit and is gone
            apple.remove()
            lives -= 1
            sound(Sound.POP)
            fallen = effects.add(sprite(apple.kind, apple.x, ground.top + 4, size=34))
            fallen.animate(x=fallen.x + random.choice([-40, 40]), angle=random.choice([-200, 200]), opacity=0, seconds=0.9)

    while len(hearts) > lives:
        heart = hearts.pop()
        heart.animate(size=0, seconds=0.3, ease=Ease.IN)
    if lives <= 0:
        break

    for e in effects:
        if not e.moving:
            e.remove()

sound(Sound.LOSE)
shade = rect(200, screen.height / 2, 400, screen.height, "#00000000")
shade.animate(color="#00000088", seconds=0.5)
text("Basket full!", 200, screen.height / 2 - 40, size=36)
result = text(str(points) + " apples", 200, screen.height / 2 + 20, "#ffeb3b", size=10)
result.animate(size=48, seconds=0.8, ease=Ease.ELASTIC)
