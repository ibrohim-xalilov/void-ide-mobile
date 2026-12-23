from nanogame import *

background("#87ceeb")
hill = circle(120, screen.height, 260, "#3cb043")
sun = circle(300, 200, 60, "#ffd700")
sun.layer = -1      # behind the hill, though it was made after it
