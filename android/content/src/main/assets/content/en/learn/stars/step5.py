from nanogame import *
import random

background("#0b1026")
basket = sprite("🧺", 200, 0, size=70)
basket.bottom = screen.height - 20
star = sprite("⭐", 200, 0, size=36)

while frame():
    if touch.down:
        basket.glide(touch.x, basket.y)
    star.y += 4
    if star.touches(basket):
        sound(Sound.COIN)
        star.y = 0
        star.x = random.randint(20, 380)
