from nanogame import *
import random

background("#0b1026")
basket = sprite("🧺", 200, 0, size=70)
basket.bottom = screen.height - 20
stars = group()

while frame():
    if touch.down:
        basket.glide(touch.x, basket.y)
    if every(0.8):
        stars.add(sprite("⭐", random.randint(20, 380), -20, size=36))
    for star in stars:
        star.y += 4
        if star.touches(basket):
            star.remove()
            sound(Sound.COIN)
