# Jumper

A hero runs on the ground: jumps over spikes, picks up coins in the air, and the game slowly gets faster. Seven steps, and the game works at the end of each one.

New in this lesson: **speed and gravity**, **the on-screen buttons**, **"every few seconds"** (`every`), and **effects**.

> The buttons: ◀ ▶ and A show under the game by themselves when a program uses `keys`.

## Step 1. The scene and the hero

Ground, and a hero of our own (`figure`, lesson 1):

```
from nanogame import *
import random

background("#1d2b53")
ground = rect(200, 0, 400, 120, "#5d4037")
ground.bottom = screen.height
grass = rect(200, 0, 400, 14, "#6ab04c")
grass.top = ground.top
floor = ground.top

hero = figure(
    rect(0, 0, 40, 48, "#ffcc00", round=10),   # body
    circle(9, -8, 5, "#ffffff"),               # eye
    circle(11, -8, 2, "#000000"),              # pupil
)
hero.x = 80
hero.bottom = floor
```

**You see:** ground at night, and a yellow hero on it.

- `floor = ground.top` is the top of the ground. The hero lands on this line; we work it out once and use it by its name.
- `hero.bottom = floor`: its feet on the ground (lesson 1, edges).

**Try it:** give the hero a mouth or a hat (one more shape in the `figure`).

@run step1.py

## Step 2. Walking with the buttons

Add at the end:

```
while frame():
    if keys.left and hero.left > 0:
        hero.x -= 4
        hero.flip = True
    if keys.right and hero.right < screen.width:
        hero.x += 4
        hero.flip = False
```

**You see:** buttons under the game; with ◀ ▶ the hero walks, and looks the way it goes.

- `keys.left`, `keys.right`: is that button held down? You don't add the buttons yourself: when the program uses `keys.`, they show up.
- `hero.flip = True` mirrors it: its eye goes to the left.
- `and hero.left > 0`: so it doesn't walk off the screen.

**Try it:** run faster: while `keys.b` is held, a step is 8, not 4.

@run step2.py

## Step 3. Jumping: speed and gravity

The most important step of this lesson. The hero gets a **speed**, `vy` ("speed along y"): below zero is up, above zero is down.

Before the loop: `vy = 0`. Inside the loop:

```
    on_ground = hero.bottom >= floor
    if (keys.a or touch.pressed) and on_ground:
        vy = -13
        sound(Sound.JUMP)
    vy += 0.7
    hero.y += vy
    if hero.bottom > floor:
        hero.bottom = floor
        vy = 0
```

**You see:** A (or a tap on the screen) and the hero jumps, slows down at the top and falls back faster and faster. Just like a real ball.

Line by line:

1. `vy = -13`: the jump, a big speed upwards at once.
2. `vy += 0.7`: **gravity**. Every frame the speed grows a little downwards. Going up, the hero slows down, stops, then falls faster.
3. `hero.y += vy`: the speed moves it.
4. Gone through the ground? Put it on the ground, speed zero.
5. `on_ground`: it jumps only from the ground (not again in the air).

> **Why not `glide`?** `hero.glide(...)` is a path drawn in advance: it goes on the same way whatever happens. Speed and gravity are worked out every frame, so the game can answer anything. Movement is done with speed; `glide` and `animate` are for effects.

**Try it:** change `-13` to `-18` (a high jump); change `0.7` to `0.3` (as on the Moon). Which one is nicer to play?

@run step3.py

## Step 4. Spikes

Before the loop: `spikes = group()` and `speed = 4`. Inside the loop:

```
    if every(1.6):
        spikes.add(polygon([(420, floor), (440, floor - 34), (460, floor)], "#e0e0e0"))
    for s in spikes:
        s.x -= speed
        if s.right < 0:
            s.remove()
    if hero.touches(spikes):
        break
```

**You see:** spikes come from the right; touch one and the game stops.

- `every(1.6)`: once every 1.6 seconds, a new spike.
- A spike is made **outside** the right edge (`420`): it comes in, it doesn't just pop up.
- `s.right < 0`: gone off the left, so we take it away (or there would be more and more spikes no one sees).
- `speed` has a name: later we make the game faster.

**Try it:** spikes sometimes come in twos (`random.choice([1, 2])` and a `for`).

@run step4.py

## Step 5. Coins, and an effect

Before the loop:

```
coins = group()
points = 0
score = text("0", 200, 50, size=36)
```

Inside the loop:

```
    if every(1.1):
        coins.add(sprite("🪙", 430, floor - random.randint(60, 170), size=30))
    for c in coins:
        c.x -= speed
        if c.touches(hero):
            c.remove()
            points += 1
            score.text = points
            score.size = 52
            score.animate(size=36, seconds=0.3, ease=Ease.BACK)
            sound(Sound.COIN)
        elif c.right < 0:
            c.remove()
```

**You see:** coins in the air; jump and catch one: a "ding", and the score grows for a moment.

- `floor - random.randint(60, 170)`: a coin at a random height; for some of them you have to jump.
- `score.size = 52`, then `animate(size=36, …)`: an **effect**. It changes nothing in the game, it only makes it feel alive. This is just the right place for an animation.

**Try it:** a caught coin flies to the score instead of just going away: `sprite("🪙", c.x, c.y, size=30).animate(x=score.x, y=score.y, opacity=0, seconds=0.4)` (before `c.remove()`).

@run step5.py

## Step 6. Faster and faster

Inside the loop:

```
    if every(8):
        speed += 0.7
```

**You see:** every 8 seconds the spikes and coins come faster.

One line, and the game goes from boring to exciting. Game makers call it a **difficulty curve**: easy at first (to learn), harder later (to test you).

**Try it:** when it gets faster, show "Faster!" for a moment (`text(...)`, then `animate(opacity=0, …)`).

@run step6.py

## Step 7. A start and an end

Before the loop:

```
hello = text("arrows walk · A jumps · tap to start", 200, 300, size=20)
wait_tap()
hello.remove()
```

At the very end, after the loop, from the left edge:

```
sound(Sound.LOSE)
vibrate(0.3)
hero.animate(angle=90, opacity=0.4, seconds=0.5)
text("Game over", 200, 300, size=44)
```

**You see:** touch a spike and the hero falls over and fades; ↻ in the corner plays again.

- When the program ends, its last `animate` still plays to the end.

@run step7.py

## Next: one problem

The game is ready. Now imagine it needs **different enemies**: a frog that hops, a bat that flies, a slow turtle. Each looks different and moves its own way. Done like now, the loop gets a `for` and an `if` for each one, grows to a hundred lines, and you can't tell whose line is whose.

Lesson 4 solves exactly that: each enemy is **a class of its own**, its looks and its moves in one place (`class Frog(Figure)`), and the game just makes them.

## Add your own

1. A double jump: one more jump in the air (a `jumps` variable).
2. Lives: three hearts; a spike takes one and the hero blinks for a second (`hero.opacity`).
3. The best score: "Best: …" at the end.
4. Day to night: `every(20)` changes the background color.
