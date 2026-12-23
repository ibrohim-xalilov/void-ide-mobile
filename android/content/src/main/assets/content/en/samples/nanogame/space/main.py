# Space shooter: fly with the arrows (or drag your finger), shoot with A (a finger shoots too).
# 👾 zigzag, 🛸 shoot back and take two hits, ☄️ just fly at you. Three hits and you're out.
# Try it: shoot faster (change 0.18), or give the ship three guns.
from nanogame import *
import random
import math

background("#03030b")

# Stars in three layers: the far ones are small and slow, the near ones big and fast
layers = []
for speed, size, count in [(0.4, 1, 30), (1, 1.5, 18), (2.2, 2, 8)]:
    stars = group()
    for i in range(count):
        stars.add(circle(random.randint(0, 400), random.randint(0, 900), size, "#ffffff"))
        stars[-1].opacity = speed / 2.5
    layers.append((stars, speed))
planet = figure(circle(0, 0, 70, "#3b2a6b"), circle(-20, -18, 52, "#4b3a84"), circle(10, 20, 14, "#32245c"), x=320, y=200)

flame = figure(polygon([(-7, 0), (0, 18), (7, 0)], "#ffb300"), polygon([(-4, 0), (0, 10), (4, 0)], "#fff59d"), y=10)
ship = figure(
    flame,
    polygon([(0, -30), (12, 6), (0, 0), (-12, 6)], "#e0e6ff"),       # body
    polygon([(-10, -2), (-28, 14), (-10, 10)], "#5c6bc0"),            # wings
    polygon([(10, -2), (28, 14), (10, 10)], "#5c6bc0"),
    circle(0, -10, 4.5, "#4fc3f7"),                                    # window
)
ship.x = 200
ship.y = screen.height - 120
ship.layer = 2

bullets = group()
enemy_bullets = group()
enemies = group()
effects = group()     # flashes and +points: gone when their animation ends
score = text("0", 200, 40, size=30)
hearts = []
for i in range(3):
    hearts.append(sprite("💙", 375 - i * 28, 40, size=22))


class Spark(Figure):
    def __init__(self, x, y, color):
        super().__init__(circle(0, 0, random.uniform(1.5, 4), color))
        self.x = x
        self.y = y
        angle = random.uniform(0, 6.28)
        speed = random.uniform(1, 6)
        self.dx = math.cos(angle) * speed
        self.dy = math.sin(angle) * speed

    def update(self):
        self.x += self.dx
        self.y += self.dy
        self.dx *= 0.94
        self.dy *= 0.94
        self.opacity -= 0.03
        if self.opacity <= 0:
            self.remove()


def explode(x, y, big):
    for i in range(24 if big else 10):
        Spark(x, y, random.choice(["#ffeb3b", "#ff9800", "#ff5252", "#ffffff"]))
    flash = effects.add(sprite("💥", x, y, size=30))
    flash.animate(size=110 if big else 60, opacity=0, seconds=0.35)


class Alien(Figure):
    """👾 comes down in a zigzag."""
    points = 10

    def __init__(self):
        super().__init__(sprite("👾", 0, 0, size=38))
        self.x = random.randint(40, 360)
        self.y = -30
        self.lives = 1
        self.start = self.x
        self.speed = 1.2 + level * 0.25

    def update(self):
        self.y += self.speed
        self.x = self.start + math.sin(self.y / 40) * 50
        if self.top > screen.height:
            self.remove()


class Saucer(Alien):
    """🛸 floats from side to side and shoots."""
    points = 30

    def __init__(self):
        super().__init__()
        self.parts[0].image = "🛸"
        self.parts[0].size = 48
        self.lives = 2
        self.dx = random.choice([-1.5, 1.5])

    def update(self):
        if self.y < 140:
            self.y += 1.5
        self.x += self.dx
        if self.left < 0:
            self.dx = abs(self.dx)
        if self.right > screen.width:
            self.dx = -abs(self.dx)
        if every(1.2):
            enemy_bullets.add(circle(self.x, self.bottom, 5, "#ff5252"))


class Rock(Alien):
    """☄️ falls fast, straight at you."""
    points = 20

    def __init__(self):
        super().__init__()
        self.parts[0].image = "☄️"
        self.dx = (ship.x - self.x) / 160
        self.speed = 3.5 + level * 0.3

    def update(self):
        self.y += self.speed
        self.x += self.dx
        if self.top > screen.height:
            self.remove()


title = text("SPACE", 200, screen.height / 2 - 60, "#4fc3f7", size=60)
info = text("arrows fly · A shoots · tap to start", 200, screen.height / 2, "#8a8fb8", size=17)
wait_tap()
title.animate(opacity=0, y=title.y - 40, seconds=0.4)
info.animate(opacity=0, seconds=0.4)

points = 0
lives = 3
level = 1
safe_until = 0      # after a hit the ship blinks: nothing hurts it for a moment

while frame():
    if screen.resized:
        ship.y = screen.height - 120

    # The stars and the planet fly by
    for stars, speed in layers:
        stars.move(0, speed)
        for s in stars:
            if s.y > screen.height:
                s.y = -5
                s.x = random.randint(0, 400)
    planet.y += 0.15
    if planet.top > screen.height:
        planet.bottom = 0

    # Fly
    if keys.left:
        ship.x -= 5
    if keys.right:
        ship.x += 5
    if touch.down:
        ship.glide(touch.x, ship.y, 0.1)
    if ship.left < 0:
        ship.left = 0
    if ship.right > screen.width:
        ship.right = screen.width
    ship.angle = -12 if keys.left else 12 if keys.right else 0
    flame.scale = random.uniform(0.7, 1.3)

    # Shoot
    if (keys.a or touch.down) and every(0.18):
        bullets.add(rect(ship.x, ship.top, 4, 16, "#80deea", round=2))
        sound(Sound.LASER, volume=0.25)

    for b in bullets:
        b.y -= 11
        if b.bottom < 0:
            b.remove()
            continue
        hit = b.touches(enemies)
        if hit:
            b.remove()
            hit.lives -= 1
            hit.opacity = 0.4
            hit.animate(opacity=1, seconds=0.15)
            if hit.lives == 0:
                hit.remove()
                explode(hit.x, hit.y, hit.points > 10)
                sound(Sound.EXPLODE, volume=0.5)
                points += hit.points
                score.text = points
                plus = effects.add(text("+" + str(hit.points), hit.x, hit.y, "#ffeb3b", size=20))
                plus.animate(y=hit.y - 40, opacity=0, seconds=0.6)
                level = 1 + points // 200

    # New enemies, more of them as the level goes up
    if random.random() < 0.012 + level * 0.004:
        enemies.add(Alien())
    if random.random() < 0.002 * level and len(enemies) < 8:
        enemies.add(Saucer())
    if level > 1 and random.random() < 0.003 * level:
        enemies.add(Rock())

    for b in enemy_bullets:
        b.y += 5
        if b.top > screen.height:
            b.remove()

    # Hit by an enemy or its shot
    hit = ship.touches(enemies) or ship.touches(enemy_bullets)
    if hit and screen.time > safe_until:
        hit.remove()
        explode(ship.x, ship.y, False)
        sound(Sound.HIT)
        vibrate(0.3)
        lives -= 1
        hearts.pop().animate(size=0, seconds=0.3)
        safe_until = screen.time + 1.5
        ship.opacity = 0.2
        ship.animate(opacity=1, seconds=1.5, ease=Ease.IN)
        if lives == 0:
            break

    for e in effects:
        if not e.moving:
            e.remove()

explode(ship.x, ship.y, True)
ship.remove()
sound(Sound.EXPLODE)
sound(Sound.LOSE)
text("GAME OVER", 200, screen.height / 2 - 30, "#ff5252", size=10).animate(size=48, seconds=0.8, ease=Ease.ELASTIC)
text(str(points) + " points", 200, screen.height / 2 + 25, "#8a8fb8", size=22)
wait(1.5)
