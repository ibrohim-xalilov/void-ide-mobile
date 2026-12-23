from nanogame import *

background("#87ceeb")
grass = rect(200, 0, 400, 300, "#3cb043")
grass.bottom = screen.height


def house(x, y, wall):
    h = figure(
        rect(0, 0, 100, 80, wall),                                # wall
        polygon([(-60, -40), (0, -90), (60, -40)], "#8b4513"),    # roof
        rect(0, 20, 24, 40, "#5d4037"),                           # door
    )
    h.x = x
    h.y = y
    return h


house(90, 500, "#c0392b")
house(200, 520, "#2980b9")
small = house(310, 500, "#27ae60")
small.scale = 0.7
