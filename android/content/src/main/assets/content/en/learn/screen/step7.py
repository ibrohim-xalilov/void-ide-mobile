from nanogame import *

background("#87ceeb")
sun = circle(300, 200, 60, "#ffd700")
hill = circle(120, screen.height, 260, "#3cb043")
window = rect(120, 420, 40, 40, "#bde0fe")

wait(1)
sun.color = "#ff8c00"
wait(1)
background("#101030")
sun.hide()
sprite("🌙", 300, 120, size=80)
window.color = "#ffeb3b"
