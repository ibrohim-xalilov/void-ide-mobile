from nanogame import *
import math
import random

background("#1d2b53")
ground = rect(200, 0, 400, 120, "#5d4037")
ground.bottom = screen.height
floor = ground.top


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
        sound(Sound.POP)
        self.remove()


Frog(100)
Frog(200)
Frog(300)

while frame():
    pass
