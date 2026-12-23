# Catch the stars: move the basket with your finger.
# ⭐ is 1 point, 🌟 is 5. Don't catch a 💣! Miss three stars and the night is over.
# Try it: make the stars fall faster, or add a new kind of thing that falls.
from nanogame import *
import random
import math

# The night sky: stripes from dark to a little lighter
SKY = ["#05061a", "#080a22", "#0c0f2b", "#111534", "#171b3e", "#1e2248", "#262a52", "#2f325c"]
for i in range(8):
    rect(200, i * 90 + 45, 400, 92, SKY[i])
twinkles = group()
for i in range(40):
    twinkles.add(circle(random.randint(0, 400), random.randint(0, 650), random.choice([1, 1, 1.5]), "#ffffff"))
hills = polygon([(-20, 0), (60, -50), (140, -20), (230, -70), (320, -25), (420, -60), (420, 400), (-20, 400)], "#0a0c1c")
hills.top = screen.height - 70

basket = sprite("🧺", 200, screen.height - 70, size=72)
falling = group()
effects = group()

score = text("0", 40, 40, "#ffd54f", size=34)
hearts = []
for i in range(3):
    hearts.append(sprite("❤️", 370 - i * 34, 40, size=26))

title = text("Catch the stars", 200, 240, "#ffd54f", size=40)
title_star = sprite("🌟", 200, 160, size=70)
info = text("drag the basket · tap to start", 200, 300, "#aab0d8", size=17)
wait_tap()
for thing in [title, title_star, info]:
    thing.animate(opacity=0, seconds=0.3)

points = 0
lives = 3

while frame():
    if screen.resized:
        basket.y = screen.height - 70
        hills.top = screen.height - 70

    if touch.down:
        basket.glide(touch.x, basket.y, 0.12)

    if every(0.15):
        random.choice(twinkles).animate(opacity=random.choice([0.2, 0.5, 1]), seconds=0.3)

    # Something new falls; the more points, the more often
    if random.random() < 0.02 + points / 4000:
        r = random.random()
        if r < 0.12:
            kind = "🌟"
        elif r < 0.3 and points > 5:
            kind = "💣"
        else:
            kind = "⭐"
        falling.add(sprite(kind, random.randint(30, 370), -30, size=40))

    speed = 3 + points / 20
    for thing in falling:
        thing.y += speed
        if thing.image == "🌟":
            thing.y += 1
            thing.x += math.sin(screen.time * 5) * 2
        thing.angle += 2

        if thing.touches(basket):
            thing.remove()
            if thing.image == "💣":
                lives -= 1
                sound(Sound.EXPLODE)
                vibrate(0.3)
                boom = effects.add(sprite("💥", thing.x, thing.y, size=40))
                boom.animate(size=140, opacity=0, seconds=0.5)
            else:
                gain = 5 if thing.image == "🌟" else 1
                points += gain
                sound(Sound.POWER if gain == 5 else Sound.COIN, volume=0.6)
                # The star flies to the score; the score jumps
                flyer = effects.add(sprite(thing.image, thing.x, thing.y, size=40))
                flyer.animate(x=score.x, y=score.y, size=16, seconds=0.5, ease=Ease.IN)
                plus = effects.add(text("+" + str(gain), thing.x, thing.y - 30, "#ffd54f", size=24))
                plus.animate(y=plus.y - 50, opacity=0, seconds=0.8)
                score.text = points
                score.size = 46
                score.animate(size=34, seconds=0.3, ease=Ease.BACK)
        elif thing.top > screen.height:
            thing.remove()
            if thing.image != "💣":
                lives -= 1
                sound(Sound.HIT)
                vibrate(0.1)

    # A heart goes for each life lost
    while len(hearts) > lives:
        heart = hearts.pop()
        heart.animate(size=0, y=heart.y + 30, seconds=0.4, ease=Ease.IN)
    if lives <= 0:
        break

    for e in effects:
        if not e.moving:
            e.remove()

# The end
sound(Sound.LOSE)
shade = rect(200, screen.height / 2, 400, screen.height, "#000000")
shade.opacity = 0
shade.animate(opacity=0.6, seconds=0.5)
over = text("The night is over", 200, screen.height / 2 - 40, size=34)
result = text(str(points) + " stars", 200, screen.height / 2 + 20, "#ffd54f", size=10)
result.animate(size=48, seconds=0.8, ease=Ease.ELASTIC)
