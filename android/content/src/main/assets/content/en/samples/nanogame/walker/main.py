# A walk in the city: the arrows walk, A jumps. Tap someone and they jump; walk up to someone and you say hi.
# The Person class is the kind of thing you (or a friend, or an AI) write once and then just use:
# hero.walk(3), hero.jump(), hero.say("Hi!").
from nanogame import *
import math
import random

SKINS = ["#f1c27d", "#e0ac69", "#c68642", "#8d5524", "#ffdbac"]
HAIR = ["#2c1b10", "#6b3e26", "#e6b85c", "#1a1a1a", "#b5523b"]


class Person(Figure):
    """A person whose feet are at (x, y + 50). walk(speed), stop(), jump(), say(words)."""

    def __init__(self, x, y, shirt="#3498db", pants="#2c3e50"):
        skin = random.choice(SKINS)
        # Each arm and leg is a small figure whose (0, 0) is the joint: turning it swings it
        self.leg_back = figure(line(0, 0, 0, 40, pants, thick=9), rect(3, 44, 14, 7, "#222222", round=3), x=-4, y=6)
        self.leg_front = figure(line(0, 0, 0, 40, pants, thick=9), rect(3, 44, 14, 7, "#333333", round=3), x=4, y=6)
        self.arm_back = figure(line(0, 0, 0, 32, skin, thick=7), x=0, y=-34)
        self.arm_front = figure(line(0, 0, 0, 32, skin, thick=7), x=0, y=-34)
        super().__init__(
            self.arm_back,
            self.leg_back,
            self.leg_front,
            rect(0, -16, 26, 50, shirt, round=9),          # body
            circle(0, -58, 15, skin),                      # head
            circle(-4, -66, 13, random.choice(HAIR)),      # hair
            circle(6, -60, 2.5, "#000000"),                # eye
            line(4, -51, 10, -52, "#8d4a3a", thick=2),     # mouth
            self.arm_front,
        )
        self.x = x
        self.y = y
        self.speed = 0
        self.step = 0        # how far the legs are in their swing
        self.vy = 0          # speed up or down while jumping
        self.ground = y      # where the feet come back to
        self.bubble = None

    def walk(self, speed):
        self.speed = speed

    def stop(self):
        self.speed = 0

    def jump(self):
        if self.y >= self.ground:    # only from the ground
            self.vy = -11
            sound(Sound.JUMP, volume=0.3)

    def say(self, words):
        """A speech bubble over the head for a moment."""
        if self.bubble:
            self.bubble.remove()
        width = len(words) * 11 + 24
        self.bubble = figure(
            rect(0, 0, width, 34, "#ffffff", round=17),
            polygon([(-6, 15), (0, 26), (6, 15)], "#ffffff"),
            text(words, 0, 0, "#333333", size=17),
        )
        self.bubble.layer = 5
        self.bubble.scale = 0
        self.bubble.animate(scale=1, seconds=0.25, ease=Ease.BACK)
        self.talk_time = 90       # frames it stays

    def update(self):
        # Walking: look the right way, swing legs and arms
        self.x += self.speed
        if self.speed != 0:
            self.flip = self.speed < 0
            self.step += abs(self.speed) * 0.08
            swing = math.sin(self.step) * 30
        else:
            swing = self.leg_front.angle * 0.8      # legs come back together
        self.leg_front.angle = swing
        self.leg_back.angle = -swing
        self.arm_front.angle = -swing * 0.8
        self.arm_back.angle = swing * 0.8

        # Jumping: up, and back down to the ground
        if self.vy != 0 or self.y < self.ground:
            self.vy += 0.6
            self.y += self.vy
            if self.y >= self.ground:
                self.y = self.ground
                self.vy = 0

        # The bubble goes along over the head, then goes away
        if self.bubble:
            self.bubble.x = self.x
            self.bubble.y = self.top - 30
            self.talk_time -= 1
            if self.talk_time == 0:
                self.bubble.remove()
                self.bubble = None

    def on_tap(self):
        self.jump()
        self.say(random.choice(["Hey!", "Wheee!", "Hop!"]))


class Wanderer(Person):
    """A person who walks along by themselves: off one side, back in from the other."""

    def __init__(self, x, y, shirt, pants):
        super().__init__(x, y, shirt, pants)
        self.walk(random.choice([-1.6, -1.2, 1.2, 1.6]))
        self.met = False      # said hi to the hero already

    def update(self):
        if self.x < -80:
            self.x = screen.width + 80
        if self.x > screen.width + 80:
            self.x = -80
        if random.randint(1, 400) == 1:
            self.jump()
        super().update()


# The city: sky, buildings with windows (lit at random), a street
background("#ffd9a8")
for i, color in enumerate(["#9ad0ec", "#aed9ee", "#c2e2f0", "#d6eaf1", "#ebeee9"]):
    rect(200, i * 80 + 40, 400, 82, color)
city = group()        # it moves when the hero walks off the side: the camera follows the hero
for i in range(8):
    w = random.randint(70, 100)
    h = random.randint(160, 300)
    x = i * 90 + 40
    color = random.choice(["#5c6b8a", "#6d5c7e", "#4f6d7a", "#7a6a5c"])
    parts = [rect(0, 0, w, h, color, round=4)]
    for wy in range(-h // 2 + 30, h // 2 - 30, 36):
        for wx in [-w / 4, w / 4]:
            lit = random.random() < 0.3
            parts.append(rect(wx, wy, 14, 18, "#ffe082" if lit else "#3d4a63", round=2))
    city.add(figure(parts, x=x))
street = rect(200, 0, 400, 400, "#5a5a66")
sidewalk = rect(200, 0, 400, 26, "#b0aab0")
lamps = group()
for i in range(3):
    lamps.add(figure(rect(0, 0, 6, 150, "#37474f"), circle(0, -78, 10, "#fff59d"), circle(0, -78, 22, "#fff59d40"), x=i * 160 + 60))

people = []
for shirt, pants in [("#e74c3c", "#34495e"), ("#9b59b6", "#2c3e50"), ("#16a085", "#4e342e")]:
    people.append(Wanderer(random.randint(20, 380), 0, shirt, pants))
hero = Person(200, 0, "#f39c12", "#1e3a5f")
hero.layer = 1
text("arrows walk · A jumps · tap someone", 200, 36, "#5d4037", size=17)


def place():
    """The street at the bottom; buildings and people stand on it."""
    floor = screen.height - 120
    street.top = floor
    sidewalk.top = floor
    for building in city:
        building.bottom = floor
    for lamp in lamps:
        lamp.y = floor - 75
    for p in people + [hero]:
        p.ground = floor - 50
        p.y = p.ground


place()

while frame():
    if screen.resized:
        place()

    if keys.left:
        hero.walk(-3)
    elif keys.right:
        hero.walk(3)
    else:
        hero.stop()
    if keys.a:
        hero.jump()

    # The camera: the hero stays in the middle part, the city moves the other way
    shift = 0
    if hero.x > 260:
        shift = hero.x - 260
    if hero.x < 140:
        shift = hero.x - 140
    if shift != 0:
        hero.x -= shift
        city.move(-shift * 0.6, 0)        # buildings are a bit further away: they move less
        lamps.move(-shift, 0)
        for p in people:
            p.x -= shift
        for thing in list(city) + list(lamps):
            if thing.right < -60:
                thing.x += 720 if thing in city else 480
            if thing.left > 460:
                thing.x -= 720 if thing in city else 480

    # Walk up to someone: you both say hi (once, until you walk away)
    for p in people:
        near = abs(p.x - hero.x) < 50
        if near and not p.met:
            p.met = True
            hero.say("Hi!")
            p.say(random.choice(["Hello!", "Hi there!", "Nice day!"]))
            tone("G5", 0.08, volume=0.2)
        if not near and abs(p.x - hero.x) > 150:
            p.met = False
