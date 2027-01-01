// The map is a plain latitude/longitude grid, one block per degree.
const $ = id => document.getElementById(id);
const map = $("map"), ship = $("ship"), command = $("command"), copy = $("copy");
let here = [41.89, 12.49]; // Rome

const spot = ([lat, lon]) => [lon + 180, 90 - lat];
function place(at) {
  const [x, y] = spot(at);
  ship.style.left = x / 3.6 + "%";
  ship.style.top = y / 1.8 + "%";
}

function metres([a, b], [c, d]) {
  const r = Math.PI / 180;
  const h = Math.sin((c - a) * r / 2) ** 2 + Math.cos(a * r) * Math.cos(c * r) * Math.sin((d - b) * r / 2) ** 2;
  return 2 * 6371000 * Math.asin(Math.sqrt(h));
}

function go(to) {
  const blocks = Math.round(metres(here, to) / 1000) * 1000;
  $("course").setAttribute("d", `M${spot(here)}L${spot(to)}`);
  command.textContent = `/warpcourse ${to[0].toFixed(2)} ${to[1].toFixed(2)}`;
  $("distance").textContent = `${blocks.toLocaleString("en")} blocks from the last stop, at one block to the metre.`;
  copy.textContent = "Copy";
  place(to);
  here = to;
}

map.addEventListener("click", e => {
  const box = map.getBoundingClientRect();
  const lat = 90 - (e.clientY - box.top) / box.height * 180;
  const lon = (e.clientX - box.left) / box.width * 360 - 180;
  go([lat, lon]);
});
$("places").addEventListener("click", e => {
  if (e.target.dataset.at) go(e.target.dataset.at.split(" ").map(Number));
});
copy.addEventListener("click", async () => {
  try {
    await navigator.clipboard.writeText(command.textContent);
    copy.textContent = "Copied";
  } catch {
    getSelection().selectAllChildren(command);
    copy.textContent = "Selected";
  }
});

place(here);
go([35.36, 138.73]); // Mount Fuji
// On a phone the map is wider than the screen. Start over Europe and Africa.
$("scroll").scrollLeft = (map.offsetWidth - $("scroll").clientWidth) * 0.55;
