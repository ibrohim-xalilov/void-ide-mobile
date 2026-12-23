from nanogame import *
import random

background("#101030")
for i in range(60):
    x = random.randint(0, 400)
    y = random.randint(0, 300)
    circle(x, y, random.choice([1, 1, 2, 3]), "#ffffff")

rect(70, 420, 100, 260, "#34495e")
for row in range(5):
    for col in range(2):
        rect(50 + col * 40, 330 + row * 45, 24, 30, "#ffeb3b")
