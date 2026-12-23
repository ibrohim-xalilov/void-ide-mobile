# Day and night: a picture made of shapes. Tap the screen and the day turns to night.
# Try it: change the colors (#RRGGBB), move the house, add a second tree.
from nanogame import *
import random

# The sky: stripes, a little lighter towards the ground
DAY = ["#3d8fe0", "#4a9ae4", "#58a5e8", "#67b0eb", "#77bbee", "#88c6f1", "#9bd0f3", "#afdaf5", "#c3e4f7", "#d6edf9"]
NIGHT = ["#070b26", "#0b102e", "#0f1536", "#141b3e", "#1a2147", "#20284f", "#272f58", "#2f3761", "#383f69", "#424872"]
sky = []
for i in range(10):
    sky.append(rect(200, i * 50 + 25, 400, 52, DAY[i]))   # 52, not 50: no gaps between

# Stars: there all day, you only see them at night
stars = group()
for i in range(45):
    star = circle(random.randint(5, 395), random.randint(5, 380), random.choice([1, 1, 1.5, 2]))
    star.opacity = 0
    stars.add(star)

sun_glow = circle(320, 110, 70, "#fff3a040")
sun = circle(320, 110, 42, "#ffe066")
moon = figure(
    circle(0, 0, 34, "#f4f1de"),
    circle(-10, -8, 6, "#d9d4bd"),
    circle(12, 10, 8, "#d9d4bd"),
)
moon.x = 90
moon.y = 560   # behind the hills for now

# Clouds: a few circles each
clouds = []
for x, y in [(80, 90), (260, 170), (420, 60)]:
    cloud = figure(
        circle(-28, 6, 22),
        circle(0, -8, 28),
        circle(30, 4, 22),
        rect(0, 14, 90, 20, "#ffffff", round=10),
    )
    cloud.x = x
    cloud.y = y
    clouds.append(cloud)

# Hills and grass (the grass goes on far down: a taller screen still has ground)
far_hill = polygon([(-60, 520), (90, 400), (230, 520)], "#6fbf73")
near_hill = polygon([(120, 520), (300, 380), (470, 520)], "#5aad5e")
grass = rect(200, 520 + 500, 400, 1000, "#4caf50")
path = polygon([(140, 520), (180, 520), (230, 900), (110, 900)], "#d7b98e")

# The windows' light on the grass at night (made before the house: it is behind it)
glow = circle(160, 520, 120, "#ffd16614")
glow.opacity = 0

# The house (its windows have names of their own: they light up at night)
window_left = rect(-46, -8, 34, 34, "#bde0fe", round=3)
window_right = rect(46, -8, 34, 34, "#bde0fe", round=3)
house = figure(
    rect(0, 0, 150, 110, "#e76f51"),                              # wall
    polygon([(-92, -50), (0, -125), (92, -50)], "#7b3f2b"),        # roof
    rect(48, -96, 22, 44, "#5c3a2e"),                             # chimney
    rect(0, 25, 34, 60, "#6d4c41", round=4),                      # door
    circle(10, 28, 3, "#ffd166"),                                 # door knob
    window_left,
    window_right,
)
house.x = 160
house.y = 468

# A tree
tree = figure(
    rect(0, 40, 18, 70, "#8d5a3b", round=4),
    circle(0, -10, 40, "#2e7d32"),
    circle(-28, 12, 28, "#388e3c"),
    circle(28, 12, 28, "#388e3c"),
)
tree.x = 330
tree.y = 450

hint_box = rect(200, 610, 260, 44, "#00000040", round=22)
hint = text("Tap to make it night", 200, 610, "#ffffff", size=20)

# What changes color at night: each thing with its day color and its night color
paint = [
    (far_hill, "#6fbf73", "#24452f"),
    (near_hill, "#5aad5e", "#1e3d29"),
    (grass, "#4caf50", "#1b3a24"),
    (path, "#d7b98e", "#4a4152"),
    (tree.parts[0], "#8d5a3b", "#3e2a22"),
    (tree.parts[1], "#2e7d32", "#163a22"),
    (tree.parts[2], "#388e3c", "#1a4428"),
    (tree.parts[3], "#388e3c", "#1a4428"),
    (house.parts[0], "#e76f51", "#8a4a3e"),
    (window_left, "#bde0fe", "#ffd166"),
    (window_right, "#bde0fe", "#ffd166"),
]
smoke = group()
night = False

while frame():
    # Clouds drift; one that leaves on the right comes back on the left
    for cloud in clouds:
        cloud.x += 0.3
        if cloud.left > 400:
            cloud.right = 0

    # Smoke from the chimney: a puff rises, grows and fades away
    if every(0.5):
        puff = smoke.add(circle(house.x + 48, house.y - 125, 8, "#ffffff90"))
        puff.animate(seconds=3, y=puff.y - 120, x=puff.x + 30, r=24, opacity=0)
    for puff in smoke:
        if not puff.moving:
            puff.remove()

    # At night the stars twinkle
    if night and every(0.08):
        star = random.choice(stars)
        star.animate(seconds=0.4, opacity=random.choice([0.3, 0.6, 1]))

    if touch.pressed:
        night = not night
        sound(Sound.POP)
        sky_colors = NIGHT if night else DAY
        for i in range(10):
            sky[i].animate(seconds=1.5, color=sky_colors[i])
        for thing, day_color, night_color in paint:
            thing.animate(seconds=1.5, color=night_color if night else day_color)
        if night:
            sun.animate(seconds=1.5, y=560, ease=Ease.IN)
            sun_glow.animate(seconds=1.5, y=560, opacity=0, ease=Ease.IN)
            moon.animate(seconds=2, y=120, ease=Ease.OUT)
            glow.animate(seconds=1.5, opacity=1)
            for star in stars:
                star.animate(seconds=2, opacity=random.choice([0.4, 0.7, 1]))
            for cloud in clouds:
                cloud.animate(seconds=1.5, opacity=0.25)
            hint.text = "Tap to make it day"
        else:
            sun.animate(seconds=1.5, y=110, ease=Ease.OUT)
            sun_glow.animate(seconds=1.5, y=110, opacity=1, ease=Ease.OUT)
            moon.animate(seconds=1.5, y=560, ease=Ease.IN)
            glow.animate(seconds=1, opacity=0)
            for star in stars:
                star.animate(seconds=1, opacity=0)
            for cloud in clouds:
                cloud.animate(seconds=1.5, opacity=1)
            hint.text = "Tap to make it night"
