# Catch the stars

Stars fall from the sky; you catch them in a basket with your finger. Miss three and the game is over. Eight steps, and the game works at the end of each one.

New in this lesson: movement, your finger, things that touch, points.

> Type each step's code yourself if you can, under the code of the step before (make a new project: Projects, +). Or tap **Run the program so far** to see it working, then change it.

## Step 1. The scene: sky and basket

Only a picture, as in lesson 1:

```
from nanogame import *

background("#0b1026")
basket = sprite("🧺", 200, 0, size=70)
basket.bottom = screen.height - 20
```

**You see:** a dark blue sky, a basket at the bottom.

- `basket = ...` gives the basket a name: we will move it by that name.
- `basket.bottom = screen.height - 20` puts its bottom 20 above the bottom of the screen.

**Try it:** make the basket a 🪣; put a half see-through moon in the sky.

@run step1.py

## Step 2. Move the basket with your finger

Add at the end:

```
while frame():
    if touch.down:
        basket.x = touch.x
```

**You see:** hold your finger on the screen and the basket follows it.

- `while frame():` is the game loop. The code inside runs 60 times a second. Every game has this line.
- `touch.down`: is a finger on the screen? `touch.x`: where is it?

**Try it:** let the basket go up and down too (`touch.y`). Then put it back.

@run step2.py

## Step 3. Rough and smooth

Tap far away from the basket: `basket.x = touch.x` makes it **jump** there in one frame. It looks rough.

Change that line to:

```
        basket.glide(touch.x, basket.y)
```

**You see:** the basket does not jump to your finger; it **glides** to it smoothly.

- `basket.x = touch.x`: there at once (rough).
- `basket.glide(x, y)`: goes there softly (in 0.3 seconds unless you say). You may call it every frame: each time it starts again from where it is.
- `basket.y`: we don't want `y` to change, so we give it the one it has.

**Try it:** `basket.glide(touch.x, basket.y, 0.1)` is quick, `0.6` heavy, as if it swims. Which one is nicer to play? And a kind of movement: `basket.glide(touch.x, basket.y, 0.4, ease=Ease.BACK)`. Type `Ease.` and the others show up; the sample "Every animation" shows them all side by side.

@run step3.py

## Step 4. One star falls

Make a star **before** the loop:

```
star = sprite("⭐", 200, 0, size=36)
```

And add **inside** the loop:

```
    star.y += 4
```

**You see:** the star falls, and goes off the screen.

- `star.y += 4`: 4 lower every frame. 60 frames a second: 240 a second.

**Try it:** make it fall slower; make it fall slanting (change `star.x` too).

@run step4.py

## Step 5. Catch the star

At the top, under `from nanogame import *`: `import random`. Inside the loop:

```
    if star.touches(basket):
        sound(Sound.COIN)
        star.y = 0
        star.x = random.randint(20, 380)
```

**You see:** when the star touches the basket, a "ding", and the star falls again from somewhere else at the top.

- `star.touches(basket)`: do they touch?
- `sound(Sound.COIN)` is a sound ready to use. Type `Sound.` and you see them all: `Sound.POP`, `Sound.JUMP`, `Sound.HIT`, `Sound.LASER`, `Sound.WIN`, `Sound.LOSE`…
- `random.randint(20, 380)`: a number from 20 to 380, by chance.

**Try it:** a missed star also starts again from the top (`if star.top > screen.height:`).

@run step5.py

## Step 6. Many stars

One star is boring. Take out the `star = ...` line; before the loop, write:

```
stars = group()
```

And change the star's code inside the loop to:

```
    if every(0.8):
        stars.add(sprite("⭐", random.randint(20, 380), -20, size=36))
    for star in stars:
        star.y += 4
        if star.touches(basket):
            star.remove()
            sound(Sound.COIN)
```

**You see:** a new star every 0.8 seconds; the ones you catch are gone.

- `group()` is a set of things of one kind. `stars.add(...)` puts one in.
- `every(0.8)` says "yes" once every 0.8 seconds.
- `for star in stars:` for each star.
- `star.remove()` takes it off the screen and out of the group.

**Try it:** stars more often; different emoji falling (`random.choice(["⭐", "🌟", "💎"])`).

@run step6.py

## Step 7. Points and lives

Before the loop:

```
points = 0
lives = 3
score = text("0", 200, 40, size=32)
hearts = text("❤️❤️❤️", 200, 80, size=20)
```

When a star is caught (under `star.remove()`):

```
            points += 1
            score.text = points
```

A star that is not caught (after the `if star.touches(...)` part, inside the `for`):

```
        elif star.top > screen.height:
            star.remove()
            lives -= 1
            hearts.text = "❤️" * lives
            sound(Sound.HIT)
```

At the end of the loop (outside the `for`, but inside the `while`):

```
    if lives == 0:
        break
```

And at the very end, after the loop, from the left edge:

```
sound(Sound.LOSE)
text("Game over", 200, 350, size=44)
```

**You see:** the points go up, the hearts go down; three stars missed and it is "Game over", with ↻ to play again.

- `score.text = points` changes the words.
- `"❤️" * lives` is the heart `lives` times.
- `break` leaves the loop: the game ends.

**A touch of life:** the score grows for a moment when you catch a star:

```
            score.size = 44
            score.animate(size=32, seconds=0.3, ease=Ease.BACK)
```

> **A rule.** `glide` and `animate` are for effects: a score that jumps, a menu, a basket that follows softly. The game's own movement (a star falling, a jump, a bounce) is done in the loop, with a speed (`star.y += 4`). An animation is a path drawn in advance: it does not stop for anything it meets on the way.

**Try it:** after 10 points the stars fall faster (with a `speed` variable).

@run step7.py

## Step 8. A start screen

Before the loop:

```
hello = text("Tap to start", 200, 350, size=28)
wait_tap()
hello.remove()
```

`wait_tap()` waits until the screen is tapped. Now the game starts when you are ready.

**Well done: your first game is ready.**

@run step8.py

## Add your own

No steps to follow now:

1. A 💣 falls too: catch it and you lose a life (`sound(Sound.EXPLODE)`, `vibrate()`).
2. Steer by tilting the phone: `basket.x += tilt.x * 10`.
3. The best score: "Best: …" at the end.
4. A tune when the game starts: `melody("C4 E4 G4 C5", tempo=240)`.

Next: lesson 3, gravity and jumping.
