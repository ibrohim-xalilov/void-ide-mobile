from nanogame import *
import random

background("#0b1026")
basket = sprite("🧺", 200, 0, size=70)
basket.bottom = screen.height - 20
stars = group()
points = 0
lives = 3
score = text("0", 200, 40, size=32)
hearts = text("❤️❤️❤️", 200, 80, size=20)

hello = text("Tap to start", 200, 350, size=28)
wait_tap()
hello.remove()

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
            points += 1
            score.text = points
            score.size = 44
            score.animate(size=32, seconds=0.3, ease=Ease.BACK)
        elif star.top > screen.height:
            star.remove()
            lives -= 1
            hearts.text = "❤️" * lives
            sound(Sound.HIT)
    if lives == 0:
        break

sound(Sound.LOSE)
text("Game over", 200, 350, size=44)
