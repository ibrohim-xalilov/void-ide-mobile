// What the page does: the button counts its taps.
const button = document.getElementById("count");
let taps = 0;

button.addEventListener("click", () => {
  taps++;
  button.textContent = `Tapped ${taps} times`;
  console.log("tap", taps);
});
