// A JavaScript program: console.log() prints, prompt() asks in the console.
//
// prompt() is real JavaScript: in a browser it shows a dialog, here it asks in
// the console. Node.js has no prompt(); there you read input with "readline".

const name = prompt("What is your name? ");
console.log(`Hello, ${name}!`);

const scores = [84, 62, 95, 71];
const best = Math.max(...scores);
const average = scores.reduce((sum, s) => sum + s, 0) / scores.length;

console.log("Scores:", scores.join(", "));
console.log("Best:", best);
console.log("Average:", average.toFixed(1));

// A function, and a loop over a list
function grade(score) {
  if (score >= 85) return "excellent";
  if (score >= 70) return "good";
  return "keep going";
}

for (const score of scores) {
  console.log(`${score}: ${grade(score)}`);
}

// Later, as a timer: the program ends when nothing is left to wait for
setTimeout(() => console.log("Done."), 500);
