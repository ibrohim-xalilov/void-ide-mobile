from nanogame import *
import random

background("#1d2b53")
ground = rect(200, 0, 400, 120, "#5d4037")
ground.bottom = screen.height
grass = rect(200, 0, 400, 14, "#6ab04c")
grass.top = ground.top
floor = ground.top

hero = figure(
    rect(0, 0, 40, 48, "#ffcc00", round=10),   # body
    circle(9, -8, 5, "#ffffff"),               # eye
    circle(11, -8, 2, "#000000"),              # pupil
)
hero.x = 80
hero.bottom = floor

vy = 0
spikes = group()
speed = 4

while frame():
    if keys.left and hero.left > 0:
        hero.x -= 4
        hero.flip = True
    if keys.right and hero.right < screen.width:
        hero.x += 4
        hero.flip = False
    on_ground = hero.bottom >= floor
    if (keys.a or touch.pressed) and on_ground:
        vy = -13
        sound(Sound.JUMP)
    vy += 0.7
    hero.y += vy
    if hero.bottom > floor:
        hero.bottom = floor
        vy = 0
    if every(1.6):
        spikes.add(polygon([(420, floor), (440, floor - 34), (460, floor)], "#e0e0e0"))
    for s in spikes:
        s.x -= speed
        if s.right < 0:
            s.remove()
    if hero.touches(spikes):
        break
