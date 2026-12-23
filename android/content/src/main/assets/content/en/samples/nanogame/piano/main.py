# Piano: tap the keys. Or let it play a song, or record your own and play it back.
# Try it: write a new song in SONGS (a note and how long it lasts, in beats).
from nanogame import *
import random

WHITE = ["C4", "D4", "E4", "F4", "G4", "A4", "B4", "C5"]
BLACK = {0: "C#4", 1: "D#4", 3: "F#4", 4: "G#4", 5: "A#4"}   # the black key after white key number …
RAINBOW = ["#ff5370", "#ff8a4c", "#ffcb47", "#7ee07e", "#4fc3f7", "#7c8cff", "#c77dff", "#ff5370"]
SONGS = {
    "Twinkle": [("C4", 1), ("C4", 1), ("G4", 1), ("G4", 1), ("A4", 1), ("A4", 1), ("G4", 2),
                ("F4", 1), ("F4", 1), ("E4", 1), ("E4", 1), ("D4", 1), ("D4", 1), ("C4", 2)],
    "Joy": [("E4", 1), ("E4", 1), ("F4", 1), ("G4", 1), ("G4", 1), ("F4", 1), ("E4", 1), ("D4", 1),
            ("C4", 1), ("C4", 1), ("D4", 1), ("E4", 1), ("E4", 1.5), ("D4", 0.5), ("D4", 2)],
}
BEAT = 20             # frames in one beat

background("#0e0c1c")
title = text("Piano", 200, 60, "#ffffff", size=40)
text("tap the keys", 200, 98, "#6f6a99", size=16)
notes = group()       # the ♪ that fly up


def button(words, x):
    return figure(rect(0, 0, 88, 40, "#25223d", round=20), text(words, 0, 0, "#d0cdf0", size=16), x=x, y=0)


twinkle = button("♪ Twinkle", 52)
joy = button("♪ Joy", 148)
rec = button("● Rec", 252)
play = button("► Play", 348)

keys = {}             # note -> its key
for i in range(8):
    keys[WHITE[i]] = rect(i * 50 + 25, 0, 48, 300, "#f5f5f5", round=6)
for i in BLACK:
    keys[BLACK[i]] = rect(i * 50 + 50, 0, 32, 180, "#1f1f28", round=5)
bars = []             # a light above each white key: it jumps when the key plays
for i in range(8):
    bars.append(rect(i * 50 + 25, 0, 30, 6, RAINBOW[i], round=3))
labels = []
for i in range(8):
    labels.append(text(WHITE[i][0], i * 50 + 25, 0, "#9e9e9e", size=16))


def layout():
    """The keys at the bottom of the screen, the buttons above them."""
    top = screen.height - 300
    for note in keys:
        keys[note].top = top
    for label in labels:
        label.y = screen.height - 24
    for b in [twinkle, joy, rec, play]:
        b.y = top - 40
    for bar in bars:
        bar.bottom = top - 80


layout()


def press(note):
    """Plays a note: its key lights up, a ♪ flies up."""
    tone(note, 0.5, volume=0.5)
    key = keys[note]
    if note in WHITE:
        color = RAINBOW[WHITE.index(note)]
        key.color = color
        key.animate(color="#f5f5f5", seconds=0.5)
        bar = bars[WHITE.index(note)]
        bottom = bar.bottom
        bar.height = random.randint(110, 160)
        bar.bottom = bottom
        bar.animate(height=6, y=bottom - 3, seconds=0.7)
    else:
        color = "#b388ff"
        key.color = color
        key.animate(color="#1f1f28", seconds=0.5)
    n = notes.add(text("♪", key.x, key.top - 70, color, size=random.randint(26, 40)))
    n.animate(y=random.randint(100, int(key.top) - 150), x=n.x + random.randint(-40, 40),
              opacity=0, angle=random.randint(-30, 30), seconds=1.6)


queue = []            # (note, beats) still to play
wait_frames = 0
recording = False
recorded = []         # (note, frames since the note before)
last_note_frame = 0

while frame():
    if screen.resized:
        layout()

    if touch.pressed:
        # Black keys first: they are on top of the white ones
        tapped = None
        for note in list(BLACK.values()) + WHITE:
            if keys[note].contains(touch.x, touch.y):
                tapped = note
                break
        if tapped:
            press(tapped)
            if recording:
                recorded.append((tapped, screen.frame - last_note_frame))
                last_note_frame = screen.frame

    if twinkle.tapped:
        queue = list(SONGS["Twinkle"])
    if joy.tapped:
        queue = list(SONGS["Joy"])
    if rec.tapped:
        recording = not recording
        rec.parts[0].color = "#c62828" if recording else "#25223d"
        if recording:
            recorded = []
            last_note_frame = screen.frame
    if play.tapped and recorded:
        recording = False
        rec.parts[0].color = "#25223d"
        # The first note at once; then each one as long after the one before as you played it
        queue = [(recorded[i][0], recorded[i + 1][1] / BEAT if i + 1 < len(recorded) else 1)
                 for i in range(len(recorded))]

    # A song plays: the next note when the one before has lasted long enough
    if wait_frames > 0:
        wait_frames -= 1
    elif queue:
        note, beats = queue.pop(0)
        press(note)
        wait_frames = int(beats * BEAT)

    if recording:
        rec.opacity = 0.6 if screen.frame % 40 < 20 else 1   # it blinks while it records

    for n in notes:
        if not n.moving:
            n.remove()
