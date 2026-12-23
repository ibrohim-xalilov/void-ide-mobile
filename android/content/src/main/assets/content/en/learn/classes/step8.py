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


class Enemy(Figure):
    def __init__(self, *parts):
        super().__init__(*parts)
        self.x = 440
        self.bottom = floor
        self.speed = 3

    def update(self):
        self.x -= self.speed
        if self.right < 0:
            self.remove()
        elif self.touches(hero) and not hero.dead:
            hero.hit()

    def on_tap(self):
        score.add(1)
        sound(Sound.POP)
        self.remove()


class Spike(Enemy):
    def __init__(self):
        super().__init__(polygon([(-20, 17), (0, -17), (20, 17)], "#e0e0e0"))


class Frog(Enemy):
    def __init__(self):
        super().__init__(
            circle(0, 0, 18, "#2ecc71"),
            circle(-7, -14, 6, "#ffffff"),
            circle(7, -14, 6, "#ffffff"),
            circle(-7, -14, 3, "#000000"),
            circle(7, -14, 3, "#000000"),
        )
        self.vy = 0

    def update(self):
        if self.bottom >= floor and every(1.2):
            self.vy = -10
        self.vy += 0.6
        self.y += self.vy
        if self.bottom > floor:
            self.bottom = floor
            self.vy = 0
        super().update()


class Bat(Enemy):
    def __init__(self):
        super().__init__(
            polygon([(-26, -6), (-10, -14), (0, -4), (10, -14), (26, -6), (0, 10)], "#8e44ad"),
            circle(-4, -2, 2, "#ff0000"),
            circle(4, -2, 2, "#ff0000"),
        )
        self.base = floor - random.randint(90, 160)
        self.t = 0
        self.speed = 2.5

    def update(self):
        self.t += 0.08
        self.y = self.base + math.sin(self.t) * 30
        super().update()


class Hero(Figure):
    def __init__(self):
        super().__init__(
            rect(0, 0, 40, 48, "#ffcc00", round=10),
            circle(9, -8, 5, "#ffffff"),
            circle(11, -8, 2, "#000000"),
        )
        self.x = 80
        self.bottom = floor
        self.vy = 0
        self.dead = False

    def update(self):
        if self.dead:
            return
        if keys.left and self.left > 0:
            self.x -= 4
            self.flip = True
        if keys.right and self.right < screen.width:
            self.x += 4
            self.flip = False
        if keys.a and self.bottom >= floor:
            self.vy = -13
            sound(Sound.JUMP)
        self.vy += 0.7
        self.y += self.vy
        if self.bottom > floor:
            self.bottom = floor
            self.vy = 0

    def hit(self):
        self.dead = True
        sound(Sound.LOSE)
        vibrate(0.3)
        self.animate(angle=90, opacity=0.4, seconds=0.5)


hero = Hero()
score = Score()
hello = text("arrows walk · A jumps · tap enemies", 200, 300, size=18)
wait_tap()
hello.remove()

while frame():
    if every(1.3):
        kind = random.choice([Spike, Frog, Bat])
        kind()
    if hero.dead:
        break

text("Game over", 200, 300, size=44)
