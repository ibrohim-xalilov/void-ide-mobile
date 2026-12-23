# Snake: swipe to turn. Eat the apples, don't hit the walls or yourself.
# The snake gets a little faster with every apple.
# Try it: change CELL to make the board bigger or smaller.
from nanogame import *
import random

CELL = 25
COLS = 400 // CELL
TOP = 80                              # room for the score above the board
ROWS = (screen.height - TOP - 20) // CELL

background("#1b2e1b")
for col in range(COLS):
    for row in range(ROWS):
        color = "#aad751" if (col + row) % 2 == 0 else "#a2d149"
        rect(col * CELL + CELL / 2, TOP + row * CELL + CELL / 2, CELL + 1, CELL + 1, color)   # +1: no gaps


def place(thing, cell):
    """Puts a thing in the middle of a cell (col, row)."""
    thing.x = cell[0] * CELL + CELL / 2
    thing.y = TOP + cell[1] * CELL + CELL / 2


score = text("0", 60, 40, size=34)
apple_icon = sprite("🍎", 25, 40, size=28)

apple = sprite("🍎", 0, 0, size=CELL)
head = figure(
    rect(0, 0, CELL, CELL - 2, "#4674e9", round=8),
    circle(5, -6, 4.5, "#ffffff"),
    circle(5, 6, 4.5, "#ffffff"),
    circle(7, -6, 2.2, "#111111"),
    circle(7, 6, 2.2, "#111111"),
)
head.layer = 2
body = []          # the cells of the snake, head first
segments = []      # one rounded square for each cell behind the head
sparks = group()


def new_apple():
    free = [(c, r) for c in range(COLS) for r in range(ROWS) if (c, r) not in body]
    place(apple, random.choice(free))
    apple.size = 0
    apple.animate(size=CELL + 4, seconds=0.4, ease=Ease.BACK)


def paint():
    """The body from blue behind the head to lighter at the tail."""
    n = len(segments)
    for i in range(n):
        light = 0x46 + int(i / max(1, n) * 0x50)
        segments[i].color = "#%02x%02xe9" % (light, light + 0x2e)


start = (COLS // 2, ROWS // 2)
body = [start, (start[0] - 1, start[1]), (start[0] - 2, start[1]), (start[0] - 3, start[1])]
place(head, body[0])
for cell in body[1:]:
    s = rect(0, 0, CELL - 2, CELL - 2, "#4674e9", round=7)
    place(s, cell)
    segments.append(s)
paint()
new_apple()

hint = text("swipe to turn · tap to start", 200, TOP + 60, "#2e4d1e", size=18)
wait_tap()
hint.remove()

direction = (1, 0)
turn = direction
delay = 9                 # frames between steps: less is faster
timer = 0
points = 0

while frame():
    # A swipe turns, but never straight back into itself
    if touch.swipe == Swipe.UP and direction != (0, 1):
        turn = (0, -1)
    if touch.swipe == Swipe.DOWN and direction != (0, -1):
        turn = (0, 1)
    if touch.swipe == Swipe.LEFT and direction != (1, 0):
        turn = (-1, 0)
    if touch.swipe == Swipe.RIGHT and direction != (-1, 0):
        turn = (1, 0)

    # The apple breathes
    if not apple.moving:
        apple.animate(size=CELL - 2 if apple.size > CELL else CELL + 4, seconds=0.5, ease=Ease.IN_OUT)

    timer += 1
    if timer < delay:
        continue
    timer = 0

    # One step
    direction = turn
    new = (body[0][0] + direction[0], body[0][1] + direction[1])
    if new[0] < 0 or new[0] >= COLS or new[1] < 0 or new[1] >= ROWS or new in body[:-1]:
        break
    eats = new == (int(apple.x // CELL), int((apple.y - TOP) // CELL))

    # The head moves on; where it was, a body square
    s = rect(head.x, head.y, CELL - 2, CELL - 2, "#4674e9", round=7)
    segments.insert(0, s)
    body.insert(0, new)
    place(head, new)
    head.angle = {(1, 0): 0, (0, 1): 90, (-1, 0): 180, (0, -1): 270}[direction]
    if eats:
        points += 1
        score.text = points
        score.size = 46
        score.animate(size=34, seconds=0.3, ease=Ease.BACK)
        tone(300 + points * 25, 0.1, volume=0.4)
        for i in range(10):
            spark = sparks.add(circle(apple.x, apple.y, 4, random.choice(["#e53935", "#ffeb3b", "#ffffff"])))
            spark.animate(x=apple.x + random.randint(-50, 50), y=apple.y + random.randint(-50, 50), r=0, seconds=0.5)
        new_apple()
        delay = max(4, 9 - points // 4)
    else:
        body.pop()
        segments.pop().remove()
    paint()

    for spark in sparks:
        if not spark.moving:
            spark.remove()

# Hit: the snake blinks, then the end
sound(Sound.HIT)
vibrate(0.2)
for i in range(3):
    head.opacity = 0.2
    for s in segments:
        s.opacity = 0.2
    wait(0.12)
    head.opacity = 1
    for s in segments:
        s.opacity = 1
    wait(0.12)
sound(Sound.LOSE)
panel = rect(200, screen.height / 2, 300, 150, "#1b2e1bdd", round=20)
text("Game over", 200, screen.height / 2 - 30, size=36)
text("length " + str(len(body)), 200, screen.height / 2 + 25, "#aad751", size=26)
