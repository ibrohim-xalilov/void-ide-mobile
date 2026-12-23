# Flappy bird: tap to flap, fly through the gaps between the pipes.
# Try it: make the GAP bigger, or GRAVITY smaller, and it gets easy.
from nanogame import *
import random
import math

GRAVITY = 0.4
FLAP = -7
GAP = 170
SPEED = 2.6

# Sky and far away city (it moves slowly: it is far)
SKY = ["#4ec0ca", "#5ec7d0", "#70ced6", "#84d5dc", "#99dce2", "#aee3e8"]
background(SKY[-1])
for i in range(6):
    rect(200, i * 80 + 40, 400, 82, SKY[i])
clouds = group()
for i in range(5):
    clouds.add(figure(circle(-20, 0, 18), circle(5, -8, 24), circle(28, 2, 16), x=i * 100, y=random.randint(60, 260)))
city = group()
for i in range(12):
    h = random.randint(60, 170)
    city.add(rect(i * 40 + 20, 0, 38, h, "#9fd8c8"))

ground = rect(200, 0, 400, 400, "#ded895")
stripes = group()
for i in range(12):
    stripes.add(rect(i * 40, 0, 20, 16, "#73bf2e"))
grass = rect(200, 0, 400, 16, "#5aa020")


def place_ground():
    ground.top = screen.height - 90
    grass.top = ground.top
    for s in stripes:
        s.top = ground.top
    for b in city:
        b.bottom = ground.top


place_ground()
# The ground in front of the pipes (a bigger layer is on top)
for thing in [ground, grass] + list(stripes):
    thing.layer = 1

# The bird: its wing has a name of its own, to flap it
wing = rect(-6, 4, 20, 12, "#f5f5f5", round=6)
bird = figure(
    circle(0, 0, 17, "#fdd835"),                          # body
    circle(4, 7, 10, "#ffb300"),                           # belly
    circle(8, -6, 6.5, "#ffffff"),                         # eye
    circle(10, -6, 3, "#212121"),                          # pupil
    polygon([(13, 0), (27, 4), (13, 9)], "#ff7043"),       # beak
    wing,
    x=110, y=300,
)
bird.layer = 2
pipes = group()
gates = []                  # the top pipe of each pair: passing it scores


def add_pipes(x):
    middle = random.randint(170, int(ground.top) - 150)
    top = rect(x, 0, 60, 1000, "#73bf2e")
    top.bottom = middle - GAP / 2
    bottom = rect(x, 0, 60, 1000, "#73bf2e")
    bottom.top = middle + GAP / 2
    pipes.add(top)
    pipes.add(bottom)
    for body in [top, bottom]:
        pipes.add(rect(x - 14, body.y, 8, 1000, "#9ce659"))     # light stripe
    pipes.add(rect(x, top.bottom - 12, 72, 26, "#5ea024", round=4))    # caps
    pipes.add(rect(x, bottom.top + 12, 72, 26, "#5ea024", round=4))
    gates.append(top)


shadow = text("0", 202, 82, "#00000050", size=56)
score = text("0", 200, 80, size=56)
shadow.layer = 3
score.layer = 3
title = text("Flappy", 200, 190, "#ffffff", size=56)
info = text("tap to flap", 200, 450, "#ffffff", size=22)

# Waiting: the bird bobs up and down
while not touch.pressed:
    frame()
    bird.y = 300 + math.sin(screen.time * 4) * 10
    wing.angle = math.sin(screen.time * 20) * 30
title.animate(opacity=0, y=150, seconds=0.3)
info.animate(opacity=0, seconds=0.3)

dy = 0
points = 0
add_pipes(480)
add_pipes(480 + 220)

while frame():
    if screen.resized:
        place_ground()

    if touch.pressed:
        dy = FLAP
        sound(Sound.JUMP, volume=0.4)
        wing.angle = -50
        wing.animate(angle=30, seconds=0.25)
    dy += GRAVITY
    bird.y += dy
    bird.angle = max(-25, min(70, dy * 6))     # nose up when going up, down when falling

    # Everything moves left; far things slower
    pipes.move(-SPEED, 0)
    stripes.move(-SPEED, 0)
    city.move(-0.5, 0)
    clouds.move(-0.25, 0)
    for s in stripes:
        if s.right < 0:
            s.x += 480
    for b in city:
        if b.right < 0:
            b.x += 480
    for c in clouds:
        if c.right < 0:
            c.left = 400

    for p in pipes:
        if p.right < -40:
            p.remove()
    if gates[-1].x < 400 - 220 + 60:
        add_pipes(gates[-1].x + 220)
    if gates[0].right < bird.left:
        gates.pop(0)
        points += 1
        score.text = points
        shadow.text = points
        score.size = 70
        score.animate(size=56, seconds=0.2)
        tone("E6", 0.08, volume=0.3)

    if bird.touches(pipes) or bird.bottom > ground.top or bird.top < -60:
        break

# Crash: a white flash, the bird falls to the ground
sound(Sound.HIT)
vibrate(0.2)
flash = rect(200, screen.height / 2, 400, screen.height, "#ffffff")
flash.animate(opacity=0, seconds=0.4)
while bird.bottom < ground.top:
    frame()
    dy = max(dy, 0) + GRAVITY * 2
    bird.y += dy
    bird.angle = min(90, bird.angle + 8)
bird.bottom = ground.top
sound(Sound.LOSE)

if points >= 30:
    medal = "🥇"
elif points >= 15:
    medal = "🥈"
elif points >= 5:
    medal = "🥉"
else:
    medal = "🐣"
panel = figure(
    rect(0, 0, 260, 180, "#ded895", round=16),
    rect(0, 0, 244, 164, "#f5f0c0", round=12),
    text("Game over", 0, -50, "#e07b39", size=34),
    sprite(medal, -60, 25, size=64),
    text(str(points), 50, 25, "#5d4037", size=48),
    x=200, y=screen.height + 120,
)
panel.glide(200, screen.height / 2 - 40, 0.6, ease=Ease.BACK)
