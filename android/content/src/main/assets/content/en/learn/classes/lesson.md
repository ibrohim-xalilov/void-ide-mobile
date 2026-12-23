# Things that live: class

We add different enemies to the game of lesson 3: a spike, a frog that hops, a bat that flies in waves. Each looks its own way and moves its own way, and each one **runs itself**. The main loop shrinks to a few lines. Tap an enemy to zap it, for a point.

New in this lesson: **`class`**, a mould for things of your own; `self`; `update` and `on_tap` (the game calls them by itself); **inheritance** (`class Frog(Enemy)`).

## Step 1. The problem, and the idea

In lesson 3 each kind of thing had its own `for` inside the loop: one for spikes, one for coins. Add a frog and a bat: one more `for`, one more `if`, and how each one moves gets mixed up inside the loop.

The idea: **each thing runs itself.** For that we make a **mould** for the thing:

- a **`class`** is the mould (like a cake tin): how it looks, how it behaves.
- an **object** is a thing made with the mould: `Frog()` is one frog, `Frog()` again is a second one. One mould, as many frogs as you like, each in its own place with its own speed.

## Step 2. The first class: a frog

```
from nanogame import *
import math
import random

background("#1d2b53")
ground = rect(200, 0, 400, 120, "#5d4037")
ground.bottom = screen.height
floor = ground.top


class Frog(Figure):
    def __init__(self, x):
        super().__init__(
            circle(0, 0, 18, "#2ecc71"),
            circle(-7, -14, 6, "#ffffff"),
            circle(7, -14, 6, "#ffffff"),
            circle(-7, -14, 3, "#000000"),
            circle(7, -14, 3, "#000000"),
        )
        self.x = x
        self.bottom = floor


Frog(100)
Frog(200)
Frog(300)
```

**You see:** three frogs on the ground.

- `class Frog(Figure):` "a Frog is a figure": all a `figure` can do (`x`, `angle`, `touches`, `glide`…) a frog can do too.
- `def __init__(self, x):` is the code that runs when a frog is **born**. With `Frog(100)`, `x` comes in as 100.
- `self` means "me": **this** frog being born. `self.x = x`: "my x is this one".
- `super().__init__(...)` is the figure's own birth: we give it its parts (lesson 1, `figure`).

**Try it:** give the frog a mouth (`rect` or `line`); let `Frog(...)` take a color too: `def __init__(self, x, color):`.

@run step2.py

## Step 3. Behaviour: update

Inside the class (under `__init__`, indented the same), add:

```
    def update(self):
        self.x -= self.speed
        if self.right < 0:
            self.remove()
```

At the end of `__init__`: `self.speed = random.choice([1, 2, 3])`. And at the end of the file:

```
while frame():
    pass
```

**You see:** the frogs go left, each at its own speed, and are gone when they leave the screen.

- `def update(self):` is a special name: **the game calls it by itself every frame**, for each frog. You don't call it.
- `self.speed` is each frog's **own** speed. Three frogs, three speeds.
- `while frame(): pass`: the loop is empty; the frogs do the work.

**Try it:** make the frog hop, with gravity from lesson 3; only `vy` is now `self.vy` (and `self.vy = 0` in `__init__`):

```
        if self.bottom >= floor and every(1.2):
            self.vy = -10
        self.vy += 0.6
        self.y += self.vy
        if self.bottom > floor:
            self.bottom = floor
            self.vy = 0
```

Inside a class, `every` has a clock **for each frog**: each one hops in its own time.

@run step3.py

## Step 4. A tap: on_tap

Inside the class:

```
    def on_tap(self):
        sound(Sound.POP)
        self.remove()
```

**You see:** tap a frog: "pop", and it is gone.

- `on_tap` is another special name: the game calls it when the thing is tapped. If things lie on top of each other, only the top one.

**Try it:** instead of vanishing at once, it shrinks away: `self.animate(scale=0, seconds=0.2)` and `self.speed = 0` (instead of `remove`).

@run step4.py

## Step 5. The score is an object too

A tapped frog should give a point. A plain `points += 1` doesn't work inside a class: Python thinks it is the frog's own variable (and wants the word `global`). A better way: **the score is an object too**, and we tell it what to do:

```
class Score(Figure):
    def __init__(self):
        self.label = text("0", 0, 0, size=36)
        super().__init__(self.label)
        self.x = 200
        self.y = 50
        self.points = 0

    def add(self, n):
        self.points += n
        self.label.text = self.points
        self.scale = 1.4
        self.animate(scale=1, seconds=0.3, ease=Ease.BACK)


score = Score()
```

And in the frog's `on_tap`: `score.add(1)`.

- `def add(self, n):` is a **method** of our own (a command inside a class). `score.add(1)`: "score, add 1 to yourself".
- Why no `global`: we don't change the name `score`, we **tell** the `score` object to do something, and it changes itself. That is the main idea of objects.
- `self.label = text(...)` keeps the part by its own name, to change its words later.

@run step5.py

## Step 6. Inheritance: one mould for all enemies

A spike, a frog, a bat: they all come from the right, go away off the left, and die when tapped. We write that once, in `Enemy`. Each enemy **inherits** from it and writes only what is its own:

```
class Enemy(Figure):
    def __init__(self, *parts):
        super().__init__(*parts)
        self.x = 440
        self.bottom = floor
        self.speed = 3

    def update(self):
        self.x -= self.speed
        if self.right < 0:
            self.remove()
        elif self.touches(hero) and not hero.dead:
            hero.hit()

    def on_tap(self):
        score.add(1)
        sound(Sound.POP)
        self.remove()


class Spike(Enemy):
    def __init__(self):
        super().__init__(polygon([(-20, 17), (0, -17), (20, 17)], "#e0e0e0"))


class Frog(Enemy):
    def __init__(self):
        super().__init__(
            circle(0, 0, 18, "#2ecc71"),
            circle(-7, -14, 6, "#ffffff"),
            circle(7, -14, 6, "#ffffff"),
            circle(-7, -14, 3, "#000000"),
            circle(7, -14, 3, "#000000"),
        )
        self.vy = 0

    def update(self):
        if self.bottom >= floor and every(1.2):
            self.vy = -10
        self.vy += 0.6
        self.y += self.vy
        if self.bottom > floor:
            self.bottom = floor
            self.vy = 0
        super().update()


class Bat(Enemy):
    def __init__(self):
        super().__init__(
            polygon([(-26, -6), (-10, -14), (0, -4), (10, -14), (26, -6), (0, 10)], "#8e44ad"),
            circle(-4, -2, 2, "#ff0000"),
            circle(4, -2, 2, "#ff0000"),
        )
        self.base = floor - random.randint(90, 160)
        self.t = 0
        self.speed = 2.5

    def update(self):
        self.t += 0.08
        self.y = self.base + math.sin(self.t) * 30
        super().update()
```

- `class Frog(Enemy):` "a frog is an enemy": all of `Enemy` (walking, dying, being tapped) a frog has too.
- `def __init__(self, *parts):` `*parts` means "all the parts it is given, however many".
- The frog has its own `update`: it **replaces** the one of `Enemy`. `super().update()` means "now do my parent's `update` too" (walking and dying). The spike has no `update`: it takes the one of `Enemy` as it is.
- `Bat` makes a wave with `math.sin`: as `self.t` grows, `y` swings up and down.
- There is no `hero` yet: next step.

## Step 7. The hero is a class too

The hero of lesson 3, now in a class of its own:

```
class Hero(Figure):
    def __init__(self):
        super().__init__(
            rect(0, 0, 40, 48, "#ffcc00", round=10),
            circle(9, -8, 5, "#ffffff"),
            circle(11, -8, 2, "#000000"),
        )
        self.x = 80
        self.bottom = floor
        self.vy = 0
        self.dead = False

    def update(self):
        if self.dead:
            return
        if keys.left and self.left > 0:
            self.x -= 4
            self.flip = True
        if keys.right and self.right < screen.width:
            self.x += 4
            self.flip = False
        if keys.a and self.bottom >= floor:
            self.vy = -13
            sound(Sound.JUMP)
        self.vy += 0.7
        self.y += self.vy
        if self.bottom > floor:
            self.bottom = floor
            self.vy = 0

    def hit(self):
        self.dead = True
        sound(Sound.LOSE)
        vibrate(0.3)
        self.animate(angle=90, opacity=0.4, seconds=0.5)
```

- `self.dead` is how the hero is: dead or not. `return`: when it is dead, `update` stops there (you can't move it).
- `def hit(self):` an enemy that touches the hero calls it: `hero.hit()`. What happens when the hero dies, **the hero itself** knows.
- Jumping is only A (`keys.a`) now: a tap is for zapping enemies.

## Step 8. Putting the game together

After the classes, at the end of the file:

```
hero = Hero()
score = Score()
hello = text("arrows walk · A jumps · tap enemies", 200, 300, size=18)
wait_tap()
hello.remove()

while frame():
    if every(1.3):
        kind = random.choice([Spike, Frog, Bat])
        kind()
    if hero.dead:
        break

text("Game over", 200, 300, size=44)
```

**You see:** the whole game: different enemies come; tap them away or jump over them; one touches you and the game is over.

- **The main loop is four lines.** All the work is in the classes.
- `random.choice([Spike, Frog, Bat])` picks a **class** from the list (the mould itself); `kind()` makes a new enemy with it. A new kind of enemy is one more name in this list.

@run step8.py

## Add your own

1. **A new enemy**: `class Rocket(Enemy)`, fast (`self.speed = 7`), in the air, tilted with `angle`. Add it to the list: `[Spike, Frog, Bat, Rocket]`.
2. **A coin**: `class Coin(Figure)`, comes from the right; touching the hero gives `score.add(5)` (not an enemy: it does not inherit from `Enemy`!).
3. **An enemy you can't tap**: give `Spike` its own `on_tap` that does nothing (`pass`), or only `sound(Sound.CLICK)`.
4. **A boss with three lives**: `self.hp = 3`; in `on_tap`, `self.hp -= 1`, and `remove()` at zero.
5. Write the star game of lesson 2 again, with classes: `Star`, and `Bomb(Star)`.

See the samples "Monster night" and "Space shooter": they are made just this way.
