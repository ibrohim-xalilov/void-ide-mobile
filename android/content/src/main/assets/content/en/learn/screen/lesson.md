# Things on the screen

Before a game, the screen: where things go, what shapes and colors they can be, and which one is drawn on top. No movement yet, only a picture. At the end you draw a scene of your own.

> **How to use a lesson.** Read a step, then tap **Run the program so far** under it: the program opens in the editor, ready to run with ▶. Change anything you like: it is then saved as your own project. Better still, make a new project (Projects, +) and type the code yourself: you learn more by typing than by reading.

## Step 1. The screen is a grid

```
from nanogame import *

circle(200, 300, 50, "#ffcc00")
```

**You see:** a yellow circle.

The screen is like squared paper:

- `x` goes from left to right: the left edge is `0`, the right edge `400` (`screen.width`).
- `y` goes **from the top down**: the top is `0`, the bottom is `screen.height` (about 720, it depends on the phone). It is the other way round from maths class: here a bigger `y` is lower.

**Try it:** put the circle in the middle of the screen (`200`, `screen.height / 2`). Then three circles, top, middle and bottom, like a traffic light.

@run step1.py

## Step 2. A thing is placed by its middle

```
circle(0, 0, 50, "#ff0000")
```

**You see:** only a quarter of a circle, in the top left corner.

`x, y` is the **middle** of a thing. With the circle's middle on the corner, the rest of it is off the screen. It is the same for everything: `circle`, `rect`, `text`, `sprite`.

**Try it:** `rect(200, 300, 100, 60, "#00aaff")`: where is its middle? At which `x` is its left edge? (Answer: `200 - 100 / 2 = 150`.)

@run step2.py

## Step 3. Edges: place things without sums

To put a thing in a corner or on the bottom, you don't have to count: say where its edge goes.

```
ball = circle(0, 0, 30, "#ff0000")
ball.left = 0
ball.top = 0

grass = rect(200, 0, 400, 120, "#2e8b57")
grass.bottom = screen.height
```

**You see:** the red circle fits in the corner; green grass at the bottom.

- `left`, `right`, `top`, `bottom` are the edges. You can read them and set them: `grass.bottom = screen.height` means "its bottom on the bottom of the screen".
- We gave them names (`ball = ...`) to tell them what to do later.

**Try it:** four circles in the four corners, with edges (`right = screen.width`, `bottom = screen.height`).

@run step3.py

## Step 4. Shapes

```
rect(310, 450, 120, 100, "#c0392b", round=6)                  # a wall, round corners
rect(310, 470, 30, 60, "#5d4037", outline=3)                  # a door, empty inside
polygon([(250, 400), (310, 340), (370, 400)], "#8b4513")      # a roof: its corners
line(60, 300, 60, 450, "#5d4037", thick=6)                    # a line: its two ends
text("My world", 200, 40, "#ffffff", size=30)                 # words
sprite("🌳", 100, 560, size=100)                              # an emoji
```

- `circle(x, y, r, color)`: its middle and its radius.
- `rect(x, y, width, height, color)`: its middle and size; `round=` rounds the corners, `outline=` leaves it empty inside.
- `polygon([(x1, y1), (x2, y2), …], color)`: its corners (three or more).
- `line(x1, y1, x2, y2, color, thick=)`: its two ends.
- `text("words", x, y, color, size=)`: **the words first**, then where.
- `sprite("🚀", x, y, size=)`: **the emoji first**, then where.

**Try it:** a snowman: three circles on top of each other, eyes, and a carrot nose (`polygon`).

@run step4.py

## Step 5. Colors

A color is `#` and six letters or digits: `"#RRGGBB"`, red, green and blue, each from `00` to `ff`.

- `"#ff0000"` red, `"#00ff00"` green, `"#0000ff"` blue, `"#ffffff"` white, `"#000000"` black.
- Two more at the end make it see-through: `"#ffffff80"` is half see-through white (`ff` you see it all, `00` you don't see it at all).
- The background: `background("#87ceeb")`, the color of the sky.

```
background("#87ceeb")
circle(200, 300, 60, "#ffffff80")
```

**You see:** the sky shows through the circle.

**Try it:** two half see-through circles over each other: what color is the part they share?

@run step5.py

## Step 6. Which one is on top?

**What is made later is drawn on top.** As on paper: the last thing you draw covers what was there.

```
hill = circle(120, screen.height, 260, "#3cb043")
sun = circle(300, 200, 60, "#ffd700")
```

The sun was made after the hill, so it is **in front of** it. To have the sun come up **behind** the hill, there are two ways:

1. Swap the lines: the sun first, then the hill.
2. Or give it a layer: `sun.layer = -1`. A bigger `layer` is on top; it is `0` unless you change it. In the same layer, the one made later is on top.

You need `layer` when you make a thing **later** (while the game runs) and it must stay behind: a new cloud is always in the sky, behind the bird.

**Try it:** make the sun peek out from behind the hill (a bigger `y`).

@run step6.py

## Step 7. Changing things later

Once a thing is made, you can change it, by its name:

```
sun.color = "#ff8c00"     # its color
sun.r = 80                # its radius
sun.x = 100               # where it is
sun.hide()                # hide it (show() brings it back)
sun.remove()              # take it away for good
```

`wait(1)` waits one second. With it, the day turns into night:

```
wait(1)
sun.color = "#ff8c00"
wait(1)
background("#101030")
sun.hide()
sprite("🌙", 300, 120, size=80)
```

**You see:** the sun turns orange, then night comes and the moon is out.

**Try it:** at night, a light in the window (`window.color = "#ffeb3b"`).

@run step7.py

## Step 8. Many things: loops and chance

You can't write 60 stars one by one. Let the computer **repeat** it (`for`) and pick the places **by chance** (`random`):

```
import random

background("#101030")
for i in range(60):
    x = random.randint(0, 400)
    y = random.randint(0, 300)
    circle(x, y, random.choice([1, 1, 2, 3]), "#ffffff")
```

**You see:** a sky full of stars, different each time you run it.

- `for i in range(60):` runs the code inside 60 times.
- `random.randint(0, 400)` is a whole number from 0 to 400, by chance.
- `random.choice([1, 1, 2, 3])` is one of the list, by chance. `1` is there twice, so small stars come more often.

**A pattern: a loop inside a loop.** The windows of a building, in rows and columns:

```
rect(70, 420, 100, 260, "#34495e")
for row in range(5):
    for col in range(2):
        rect(50 + col * 40, 330 + row * 45, 24, 30, "#ffeb3b")
```

`col * 40`: each column 40 further right; `row * 45`: each row 45 lower.

**Try it:** some windows dark (`random.choice(["#ffeb3b", "#2c3e50"])`); a forest of trees of different sizes (`sprite("🌲", …, size=random.randint(40, 90))`).

@run step8.py

## Step 9. Your own shape: figure and def

A house is four shapes. Three houses: copy twelve lines? No: make the house **one thing**.

```
house = figure(
    rect(0, 0, 100, 80, "#c0392b"),                         # wall
    polygon([(-60, -40), (0, -90), (60, -40)], "#8b4513"),  # roof
    rect(0, 20, 24, 40, "#5d4037"),                         # door
)
house.x = 120
house.y = 500
```

- `figure(...)` is one thing made of parts. The parts' `x, y` count **from the middle of the house**: `(0, 0)` is the house's middle, not the corner of the screen.
- Now the house is one thing: `house.x`, `house.angle = -8` (it leans, roof and all), `house.scale = 0.5` (half the size), `house.hide()`.
- `house.copy(x=300)` is a second house just like it.

**Houses that differ: a command of your own (`def`).**

```
def house(x, y, wall):
    h = figure(
        rect(0, 0, 100, 80, wall),
        polygon([(-60, -40), (0, -90), (60, -40)], "#8b4513"),
        rect(0, 20, 24, 40, "#5d4037"),
    )
    h.x = x
    h.y = y
    return h


house(90, 500, "#c0392b")
house(200, 520, "#2980b9")
house(310, 500, "#27ae60")
```

- `def house(x, y, wall):` makes a new command, like `circle`, but yours.
- `x, y, wall` are what the command is given; inside, they are used by these names.
- `return h` gives back the house it made: with `mine = house(…)` you can change `mine.x` later.

**Try it:** a village with `for`: five houses of random colors; give the far ones a smaller `scale`.

@run step9.py

## Step 10. A scene of your own

No code to copy now. Draw your own: "my yard", "space", "under the sea". It should have:

- at least four kinds of shapes (`circle`, `rect`, `polygon`, `text`, `sprite`…);
- at least one thing placed by its edge (like `bottom = screen.height`);
- at least one half see-through color;
- at least one thing behind another (`layer`, or the order you make them);
- many things made with `for` (stars, trees, windows…);
- at least one shape of your own, with `def` and `figure`, on the screen more than once;
- at the end, one change after a `wait` (day to night, a light goes on…).

Ready? Lesson 2: movement, and your first game.
