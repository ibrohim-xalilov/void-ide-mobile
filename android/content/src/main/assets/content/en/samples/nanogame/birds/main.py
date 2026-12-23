# Feed the birds: tap anywhere to throw a seed. The nearest bird flies to it and eats it.
# Every bird is a Bird: it knows how to fly to a place, flap its wings and look where it goes.
# Try it: add more birds, give them other colors, or make them fly faster.
from nanogame import *
import random
import math

COLORS = [("#ef5350", "#ffcdd2"), ("#42a5f5", "#bbdefb"), ("#ffca28", "#fff8e1"), ("#66bb6a", "#c8e6c9"), ("#ab47bc", "#e1bee7")]

# A soft evening: sky, sun, a hill with a tree branch to sit on
SKY = ["#ffb88c", "#ffc49a", "#ffd0a8", "#ffdcb6", "#ffe8c4", "#fff3d2"]
background(SKY[-1])
for i in range(6):
    rect(200, i * 70 + 35, 400, 72, SKY[i])
circle(90, 160, 50, "#fff3c4")
circle(90, 160, 80, "#fff3c440")
hill = circle(200, 0, 420, "#a5d6a7")
hill.top = screen.height - 140
meadow = rect(200, 0, 400, 400, "#81c784")
meadow.top = screen.height - 60
trunk = rect(395, 0, 34, 2000, "#6d4c41", round=8)
trunk.top = 200
branch = rect(260, 300, 300, 12, "#6d4c41", round=6)
for x in [160, 230, 330]:
    circle(x, 292, 14, "#7cb342")


class Bird(Figure):
    """Flies to a place, flapping; sits and looks around when it gets there."""
    def __init__(self, color, belly):
        self.wing = polygon([(-4, 0), (-20, -14), (-16, 4)], belly)
        super().__init__(
            polygon([(-14, -2), (-26, -8), (-24, 4)], color),     # tail
            circle(0, 0, 13, color),                               # body
            circle(3, 5, 8, belly),                                # belly
            circle(6, -5, 3, "#ffffff"),
            circle(7, -5, 1.6, "#222222"),
            polygon([(11, -3), (19, 0), (11, 3)], "#ff9800"),      # beak
            self.wing,
        )
        self.x = random.randint(130, 370)
        self.y = 284
        self.scale = 1.3
        self.goal = None          # where it flies to, or None: it sits
        self.seed = None          # the seed it goes for
        self.speed = random.uniform(3, 4.5)
        self.full = 0             # seeds eaten

    def fly_to(self, x, y):
        self.goal = (x, y)

    def update(self):
        if self.goal is None:
            # Sitting: now and then it hops and looks the other way
            self.wing.angle = 0
            if every(0.5) and random.random() < 0.3:
                self.flip = not self.flip
                self.y -= 4
                self.animate(y=self.y + 4, seconds=0.15)
            return
        gx, gy = self.goal
        self.flip = gx < self.x
        if self.distance(gx, gy) < self.speed:
            self.x = gx
            self.y = gy
            self.goal = None
            self.landed()
            return
        # Look at the goal, go a step that way (and stay upright: the angle is only for the step)
        self.point_to(gx, gy)
        self.forward(self.speed)
        self.angle = 0
        self.wing.angle = math.sin(screen.time * 30) * 40

    def landed(self):
        if self.seed is not None and self.seed in seeds:
            self.seed.remove()
            self.full += 1
            self.scale = 1.3 + self.full * 0.08
            tone(random.choice(["E6", "G6", "A6"]), 0.08, volume=0.3)
            heart = hearts.add(text("♥", self.x, self.y - 26, "#e91e63", size=20))
            heart.animate(y=self.y - 60, opacity=0, seconds=0.8)
            self.seed = None
            # Back to the branch, to a free spot
            self.fly_to(random.randint(130, 370), 284)


birds = []
for color, belly in COLORS:
    birds.append(Bird(color, belly))
seeds = group()
hearts = group()
info = text("tap to throw a seed", 200, 80, "#8d6e63", size=20)

while frame():
    if screen.resized:
        hill.top = screen.height - 140
        meadow.top = screen.height - 60

    if touch.pressed:
        info.animate(opacity=0, seconds=0.4)
        seed = seeds.add(circle(touch.x, touch.y, 4, "#795548"))
        seed.y -= 30
        seed.animate(y=touch.y, seconds=0.25, ease=Ease.BOUNCE)
        sound(Sound.CLICK, volume=0.4)

    # A seed nobody goes for yet: the nearest bird that is not busy goes for it
    taken = [b.seed for b in birds]
    for seed in seeds:
        if seed in taken:
            continue
        nearest = None
        for b in birds:
            if b.seed is None and (nearest is None or b.distance(seed) < nearest.distance(seed)):
                nearest = b
        if nearest:
            nearest.seed = seed
            nearest.fly_to(seed.x, seed.y)
            taken.append(seed)
            tone("C6", 0.05, volume=0.2)

    for h in hearts:
        if not h.moving:
            h.remove()
