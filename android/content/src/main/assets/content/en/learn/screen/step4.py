from nanogame import *

rect(310, 450, 120, 100, "#c0392b", round=6)                  # a wall, round corners
rect(310, 470, 30, 60, "#5d4037", outline=3)                  # a door, empty inside
polygon([(250, 400), (310, 340), (370, 400)], "#8b4513")      # a roof: its corners
line(60, 300, 60, 450, "#5d4037", thick=6)                    # a line: its two ends
text("My world", 200, 40, "#ffffff", size=30)                 # words
sprite("🌳", 100, 560, size=100)                              # an emoji
