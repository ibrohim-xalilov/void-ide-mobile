# Jumper: the hero runs by itself. Tap to jump, tap again in the air to jump once more.
# Jump over the spikes, catch the coins. It gets faster and faster.
# Try it: change JUMP and GRAVITY, or give the hero another color.
from nanogame import *
import random
import math

GRAVITY = 0.65
JUMP = -12

# Sunset sky, sun, mountains far away and nearer
SKY = ["#2b1055", "#4a1a6b", "#75267a", "#a33a7f", "#d0587e", "#f07f72", "#fba66d", "#fdc877"]
background(SKY[-1])
for i in range(8):
    rect(200, i * 60 + 30, 400, 62, SKY[i])
sun = circle(200, 390, 70, "#ffe29a")


def mountains(color, top, low, count):
    g = group()
    for i in range(count):
        w = random.randint(160, 260)
        h = random.randint(low, top)
        x = i * 520 / count
        g.add(polygon([(x - w / 2, 0), (x, -h), (x + w / 2, 0)], color))
    return g


far = mountains("#7a3b7d", 240, 150, 5)
near = mountains("#4b2560", 170, 90, 6)
ground = rect(200, 0, 400, 400, "#2d1b3d")
grass = rect(200, 0, 400, 10, "#8bd17c")
tiles = group()
for i in range(11):
    tiles.add(rect(i * 40, 0, 20, 6, "#40285a"))


def place():
    """Everything that stands on the ground, at the bottom of the screen."""
    global floor
    floor = screen.height - 120
    ground.top = floor
    grass.top = floor
    for t in tiles:
        t.y = floor + 30
    for m in far:
        m.bottom = floor
    for m in near:
        m.bottom = floor


place()

# The hero: a little blob with eyes and feet (the feet have names: they run)
foot_back = rect(-8, 22, 12, 8, "#c2185b", round=4)
foot_front = rect(8, 22, 12, 8, "#c2185b", round=4)
hero = figure(
    foot_back,
    foot_front,
    rect(0, 0, 40, 42, "#ff4081", round=14),
    rect(0, 8, 26, 14, "#ff80ab", round=7),      # tummy
    circle(7, -6, 6, "#ffffff"),
    circle(9, -6, 3, "#1a1a2e"),
    x=90,
)
hero.bottom = floor
hero.layer = 2

spikes = group()
coins = group()
dust = group()
score = text("0", 50, 45, "#ffe29a", size=34)
coin_icon = sprite("🪙", 20, 46, size=22)
meters = text("0 m", 340, 45, "#ffffff", size=20)

title = text("JUMPER", 200, 180, "#ffffff", size=56)
info = text("tap to jump · tap again in the air", 200, 230, "#ffe0f0", size=18)
while not touch.pressed:          # the hero waits, breathing
    frame()
    hero.scale = 1 + math.sin(screen.time * 4) * 0.04
hero.scale = 1
title.animate(opacity=0, y=140, seconds=0.4)
info.animate(opacity=0, seconds=0.4)

vy = 0
jumps = 0               # jumps since it left the ground: two at most
speed = 4.5
points = 0
distance = 0
next_thing = 60         # frames until the next spike or coins

while frame():
    if screen.resized:
        place()
        hero.bottom = min(hero.bottom, floor)

    # Jump, and a second jump in the air: it spins
    if touch.pressed and jumps < 2:
        vy = JUMP
        jumps += 1
        sound(Sound.JUMP, volume=0.5)
        if jumps == 2:
            hero.angle = 0
            hero.animate(angle=-360, seconds=0.45)
    vy += GRAVITY
    hero.y += vy
    if hero.bottom >= floor:
        if vy > 6:
            # Landing: a puff of dust under the feet
            for side in [-1, 1]:
                puff = dust.add(circle(hero.x + side * 10, floor - 4, 6, "#ffffff80"))
                puff.animate(x=puff.x + side * 30, r=14, opacity=0, seconds=0.4)
        hero.bottom = floor
        vy = 0
        jumps = 0
        hero.angle = 0

    # Running feet; in the air they are still
    if jumps == 0:
        step = math.sin(screen.time * 18) * 6
        foot_back.x = -8 + step
        foot_front.x = 8 - step

    # The world goes by: near things fast, far things slow
    far.move(-speed * 0.1, 0)
    near.move(-speed * 0.3, 0)
    tiles.move(-speed, 0)
    for m in list(far) + list(near):
        if m.right < 0:
            m.x += 520
    for t in tiles:
        if t.right < 0:
            t.x += 440

    # What comes next: a spike, two spikes, or an arc of coins
    next_thing -= 1
    if next_thing <= 0:
        kind = random.choice(["spike", "spike", "two", "coins"])
        if kind == "coins":
            for i in range(5):
                coins.add(sprite("🪙", 430 + i * 32, floor - 60 - math.sin(i / 4 * 3.14) * 90, size=26))
        else:
            for i in range(2 if kind == "two" else 1):
                spikes.add(polygon([(420 + i * 26, floor), (433 + i * 26, floor - 30), (446 + i * 26, floor)], "#e8e8f0"))
        next_thing = random.randint(55, 100) - int(speed * 3)

    spikes.move(-speed, 0)
    coins.move(-speed, 0)
    for s in spikes:
        if s.right < 0:
            s.remove()
    for c in coins:
        if c.right < 0:
            c.remove()
        elif c.touches(hero):
            c.remove()
            points += 1
            score.text = points
            score.size = 46
            score.animate(size=34, seconds=0.25, ease=Ease.BACK)
            tone(988 + points % 5 * 110, 0.07, volume=0.3)
            shine = dust.add(circle(c.x, c.y, 6, "#ffe29a"))
            shine.animate(r=24, opacity=0, seconds=0.3)

    if hero.touches(spikes):
        break

    distance += speed / 30
    meters.text = str(int(distance)) + " m"
    speed += 0.002          # a little faster all the time

    for d in dust:
        if not d.moving:
            d.remove()

# Ouch: the hero jumps up and falls off the screen
sound(Sound.HIT)
vibrate(0.3)
vy = -12
while hero.top < screen.height:
    frame()
    vy += GRAVITY
    hero.y += vy
    hero.angle += 8
sound(Sound.LOSE)
panel = figure(
    rect(0, 0, 280, 170, "#2b1055e0", round=20),
    text("Ouch!", 0, -45, "#ff80ab", size=40),
    text(str(int(distance)) + " m", 0, 10, "#ffffff", size=30),
    text(str(points) + " coins", 0, 50, "#ffe29a", size=20),
    x=200, y=-100,
)
panel.glide(200, screen.height / 2 - 60, 0.6, ease=Ease.BACK)
