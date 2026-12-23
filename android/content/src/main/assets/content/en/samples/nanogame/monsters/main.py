# Monster night: tap the monsters before they reach the bottom of the screen.
# Every kind of monster is a class of its own. They all come from Monster: it knows how to
# take a hit and go "poof"; each kind only says how it looks and how it moves.
# Try it: write a new kind of monster (class Spider(Monster): ...) and add it to KINDS.
from nanogame import *
import random
import math

# A night garden
SKY = ["#0b0920", "#110d2c", "#181238", "#201745", "#291d52"]
background(SKY[-1])
for i in range(5):
    rect(200, i * 80 + 40, 400, 82, SKY[i])
moon = circle(320, 100, 40, "#fff8e1")
circle(320, 100, 64, "#fff8e118")
for i in range(30):
    circle(random.randint(0, 400), random.randint(0, 380), 1, "#ffffff90")
ground = rect(200, 0, 400, 400, "#14102a")
ground.top = screen.height - 70
for x in range(0, 420, 24):   # grass
    polygon([(x - 10, 0), (x, -18 - x % 7 * 2), (x + 10, 0)], "#1e1838").bottom = ground.top + 2


class Score(Figure):
    """The points: the number jumps when it grows."""
    def __init__(self):
        self.label = text("0", 0, 0, "#fff8e1", size=34)
        super().__init__(self.label)
        self.x = 40
        self.y = 40
        self.points = 0

    def add(self, n):
        self.points += n
        self.label.text = self.points
        self.scale = 1.4
        self.animate(scale=1, seconds=0.3, ease=Ease.BACK)


class Monster(Figure):
    """What every monster can do. A kind of monster gives its parts and its points."""
    hp = 1
    points = 10
    bits = "#ffffff"      # the color of the bits it breaks into

    def __init__(self, *parts):
        super().__init__(*parts)
        self.x = random.randint(50, 350)
        self.y = -40
        self.hits = 0
        self.scale = 0
        self.animate(scale=1, seconds=0.3, ease=Ease.BACK)

    def on_tap(self):
        self.hits += 1
        sound(Sound.CLICK)
        self.opacity = 0.3
        self.animate(opacity=1, seconds=0.2)
        if self.hits >= self.hp:
            self.poof()

    def poof(self):
        sound(Sound.POP)
        score.add(self.points)
        for i in range(10):
            bit = effects.add(circle(self.x, self.y, random.randint(3, 7), self.bits))
            bit.animate(x=self.x + random.randint(-60, 60), y=self.y + random.randint(-60, 60), r=0, seconds=0.5)
        label = effects.add(text("+" + str(self.points), self.x, self.y, "#fff8e1", size=22))
        label.animate(y=self.y - 50, opacity=0, seconds=0.7)
        self.remove()

    def reached_bottom(self):
        return self.bottom > ground.top + 10


class Slime(Monster):
    """Hops down, a little at a time."""
    bits = "#76ff03"

    def __init__(self):
        super().__init__(
            rect(0, 0, 50, 40, "#76ff03", round=18),
            rect(0, 8, 34, 10, "#b2ff59", round=5),
            circle(-10, -4, 5, "#1b1b1b"),
            circle(10, -4, 5, "#1b1b1b"),
        )
        self.dy = 0

    def update(self):
        if every(0.9):
            self.dy = -5         # a hop
        self.dy += 0.35
        self.y += max(self.dy, 0.5) + 0.6


class Ghost(Monster):
    """Floats from side to side and fades: you can tap it only when you can see it."""
    bits = "#e1f5fe"
    points = 20

    def __init__(self):
        super().__init__(
            circle(0, -6, 22, "#e1f5fe"),
            rect(0, 10, 44, 30, "#e1f5fe"),
            circle(-14, 26, 8, "#e1f5fe"),
            circle(0, 26, 8, "#e1f5fe"),
            circle(14, 26, 8, "#e1f5fe"),
            circle(-8, -8, 4, "#263238"),
            circle(8, -8, 4, "#263238"),
            circle(0, 6, 4, "#263238"),
        )
        self.start = self.x
        self.time = random.uniform(0, 6)

    def update(self):
        self.time += 0.03
        self.y += 1
        self.x = self.start + math.sin(self.time * 2) * 60
        self.opacity = 0.55 + math.sin(self.time * 3) * 0.45

    def on_tap(self):
        if self.opacity > 0.4:      # too faint: the tap goes through it
            super().on_tap()


class Bat(Monster):
    """Fast, zigzags, flaps its wings."""
    bits = "#b388ff"
    points = 30

    def __init__(self):
        self.wing_left = polygon([(0, 0), (-34, -14), (-26, 6)], "#9575cd")
        self.wing_right = polygon([(0, 0), (34, -14), (26, 6)], "#9575cd")
        super().__init__(
            self.wing_left,
            self.wing_right,
            circle(0, 0, 14, "#7e57c2"),
            circle(-5, -2, 3, "#ffeb3b"),
            circle(5, -2, 3, "#ffeb3b"),
        )
        self.dx = random.choice([-3, 3])

    def update(self):
        self.y += 1.8
        self.x += self.dx
        if self.left < 0:
            self.dx = abs(self.dx)
        if self.right > screen.width:
            self.dx = -abs(self.dx)
        flap = math.sin(screen.time * 20) * 25
        self.wing_left.angle = flap
        self.wing_right.angle = -flap


class Golem(Monster):
    """Big and slow; three taps. Its bar shows how many it still needs."""
    bits = "#90a4ae"
    hp = 3
    points = 50

    def __init__(self):
        self.bar = rect(0, -50, 60, 6, "#ff5252", round=3)
        super().__init__(
            rect(0, 0, 70, 70, "#78909c", round=10),
            rect(-14, -36, 30, 20, "#607d8b", round=6),
            rect(-14, -8, 14, 6, "#ffab40", round=3),
            rect(14, -8, 14, 6, "#ffab40", round=3),
            rect(0, 18, 34, 6, "#455a64", round=3),
            self.bar,
        )

    def update(self):
        self.y += 0.55

    def on_tap(self):
        super().on_tap()
        self.bar.width = 60 * (self.hp - self.hits) / self.hp
        self.angle = random.choice([-8, 8])
        self.animate(angle=0, seconds=0.3, ease=Ease.ELASTIC)


KINDS = [Slime, Slime, Ghost, Bat, Golem]

score = Score()
effects = group()
monsters = group()
hearts = []
for i in range(3):
    hearts.append(sprite("💜", 375 - i * 30, 40, size=24))

title = text("Monster night", 200, screen.height / 2 - 40, "#b388ff", size=44)
info = text("tap the monsters · tap to start", 200, screen.height / 2 + 10, "#9e9ac8", size=18)
wait_tap()
title.animate(opacity=0, seconds=0.3)
info.animate(opacity=0, seconds=0.3)

lives = 3
while frame():
    if screen.resized:
        ground.top = screen.height - 70

    # A new monster now and then, more often as the points grow
    if random.random() < 0.012 + score.points / 40000:
        kind = random.choice(KINDS[:2 + score.points // 100])     # new kinds come with points
        monsters.add(kind())

    for m in monsters:
        if m.reached_bottom():
            m.remove()
            lives -= 1
            sound(Sound.HIT)
            vibrate(0.2)
            hearts.pop().animate(size=0, seconds=0.3)
    if lives == 0:
        break

    for e in effects:
        if not e.moving:
            e.remove()

sound(Sound.LOSE)
shade = rect(200, screen.height / 2, 400, screen.height, "#00000000")
shade.animate(color="#000000a0", seconds=0.6)
text("They got in!", 200, screen.height / 2 - 30, "#b388ff", size=40)
text(str(score.points) + " points", 200, screen.height / 2 + 20, "#fff8e1", size=24)
