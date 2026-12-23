from nanogame import *
import math
import random

background("#1d2b53")
ground = rect(200, 0, 400, 120, "#5d4037")
ground.bottom = screen.height
floor = ground.top


class Score(Figure):
    def __init__(self):
        self.label = text("0", 0, 0, size=36)
        super().__init__(self.label)
        self.x = 200
        self.y = 50
        self.points = 0

    def add(self, n):
        self.points += n
        self.label.text = self.points
        self.scale = 1.4
        self.animate(scale=1, seconds=0.3, ease=Ease.BACK)


class Frog(Figure):
    def __init__(self, x):
        super().__init__(
            circle(0, 0, 18, "#2ecc71"),
            circle(-7, -14, 6, "#ffffff"),
            circle(7, -14, 6, "#ffffff"),
            circle(-7, -14, 3, "#000000"),
            circle(7, -14, 3, "#000000"),
        )
        self.x = x
        self.bottom = floor
        self.speed = random.choice([1, 2, 3])

    def update(self):
        self.x -= self.speed
        if self.right < 0:
            self.remove()

    def on_tap(self):
        score.add(1)
        sound(Sound.POP)
        self.remove()


score = Score()
Frog(100)
Frog(200)
Frog(300)

while frame():
    pass
