# Every kind of animation (Ease) side by side.
# Tap a row: its ball glides to the other side, and the big star shows the same, bigger.
# Tap "all at once": every ball goes, each its own way.
# Try it: use one of these in a game of yours, like  score.animate(size=48, ease=Ease.BACK)
from nanogame import *

COLORS = ["#ff5370", "#ff8a4c", "#ffcb47", "#7ee07e", "#4fc3f7", "#7c8cff", "#c77dff"]
TOP = 230

background("#100f1c")
stage = rect(200, 110, 370, 170, "#1b1930", round=20)
star = sprite("⭐", 70, 110, size=60)
star_name = text("tap a row", 200, 180, "#6f6a99", size=16)

rows = []
for i, ease in enumerate(Ease):
    y = TOP + i * 58
    color = COLORS[i % len(COLORS)]
    text(ease.name, 200, y - 22, color, size=14)
    line(40, y, 360, y, "#26233d", thick=4)
    ball = circle(40, y, 12, color)
    rows.append((ball, ease, color))

all_button = figure(rect(0, 0, 170, 40, "#26233d", round=20), text("► all at once", 0, 0, "#d0cdf0", size=17))
all_button.x = 200
all_button.y = TOP + len(rows) * 58
trail = group()


def go_across(ball, ease):
    """To the other end of its line, growing on the way to the right."""
    right = ball.x < 200
    ball.glide(360 if right else 40, ball.y, 1.2, ease=ease)
    ball.animate(r=16 if right else 12, seconds=1.2, ease=ease)


while frame():
    if all_button.tapped:
        for ball, ease, color in rows:
            go_across(ball, ease)
        sound(Sound.CLICK)
    elif touch.pressed:
        row = None
        for ball, ease, color in rows:
            if abs(touch.y - ball.y) < 28:
                row = (ball, ease, color)
        if row:
            # One row: its ball goes, and the star shows it, big
            ball, ease, color = row
            go_across(ball, ease)
            star_name.text = "Ease." + ease.name
            star_name.color = color
            star.x = 70
            star.size = 40
            star.angle = 0
            star.animate(x=330, size=80, angle=360, seconds=1.2, ease=ease)
            tone(523, 0.08, volume=0.3)

    # A fading dot where each moving ball is: you see the path it took
    for ball, ease, color in rows:
        if ball.moving:
            dot = trail.add(circle(ball.x, ball.y, 4, color))
            dot.animate(opacity=0, r=1, seconds=0.6)
    if star.moving and every(0.04):
        dot = trail.add(circle(star.x, star.y, 3, "#ffcb47"))
        dot.animate(opacity=0, seconds=0.5)

    for dot in trail:
        if not dot.moving:
            dot.remove()
