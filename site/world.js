// The land is a 128 x 128 block model of each real place, from terrain.js.
// Choosing a place sinks the land under the ship and raises the next one.
import * as THREE from "./three.module.min.js";

const PLACES = [
  { id: "fuji",   name: "Mount Fuji",     at: [35.36, 138.73] },
  { id: "canyon", name: "Grand Canyon",   at: [36.10, -112.10] },
  { id: "table",  name: "Table Mountain", at: [-33.96, 18.40] },
  { id: "esja",   name: "Esja, Iceland",  at: [64.24, -21.65] },
  { id: "alps",   name: "Matterhorn",     at: [45.98, 7.66] },
  { id: "machu",  name: "Machu Picchu",   at: [-13.16, -72.55] },
];
const blocksBetween = ([a, b], [c, d]) => {
  const r = Math.PI / 180;
  const h = Math.sin((c - a) * r / 2) ** 2 + Math.cos(a * r) * Math.cos(c * r) * Math.sin((d - b) * r / 2) ** 2;
  return Math.round(2 * 6371 * Math.asin(Math.sqrt(h))) * 1000;
};
const courseFor = p => `/warpcourse ${p.at[0].toFixed(2)} ${p.at[1].toFixed(2)}`;
document.addEventListener("click", async e => {
  const b = e.target.closest("[data-copy]");
  if (!b) return;
  const source = document.querySelector(b.dataset.copy);
  const label = b.dataset.label || (b.dataset.label = b.textContent);
  try { await navigator.clipboard.writeText(source.textContent.trim()); b.textContent = "Copied"; }
  catch { getSelection().selectAllChildren(source); b.textContent = "Selected"; }
  setTimeout(() => { b.textContent = label; }, 1600);
});

const N = 128, phone = matchMedia("(max-width: 760px)");
const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
const mix = (a, b, t) => a + (b - a) * t;
const ease = t => t < 0 ? 0 : t > 1 ? 1 : t * t * (3 - 2 * t);

// Page colours and a ground palette for each place. h is 0 to 1 from lowest to highest, s is steepness in blocks.
const LOOK = {
  fuji:   { bg: "#f2b8a0", ink: "#2a1526", tall: 34, snow: .72, sun: [-60, 62, 30],
            at: (h, s) => h > .72 ? "#f7f1f0" : h > .5 ? "#6f5459" : h > .36 ? "#7d6a50" : h > .1 ? "#4f7a43" : "#6c9a4c" },
  canyon: { bg: "#f0c46a", ink: "#3b140c", tall: 30, sun: [-60, 46, -20],
            at: (h, s, y) => h < .05 ? "#3f8f93" : h > .93 ? "#6f8a4a" : ["#b5482a", "#d9783f", "#e7a566", "#a33c26", "#cf6436", "#edc08a"][y % 6] },
  table:  { bg: "#8fd0e6", ink: "#0c2740", tall: 26, sea: 32, sun: [40, 70, 40],
            at: (h, s) => h > .8 ? "#9aa08c" : s > 2 ? "#8a8478" : h > .3 ? "#7f9a52" : "#93b25c" },
  esja:   { bg: "#26385f", ink: "#dcf3ea", tall: 24, sea: 9, sun: [-50, 40, 50],
            at: (h, s) => h > .55 ? "#eaf2fb" : h > .3 && s < 2 ? "#cfdcec" : s > 1 ? "#4a5163" : "#5f7060" },
  alps:   { bg: "#4f9be0", ink: "#06203f", tall: 44, sun: [-50, 64, 36],
            at: (h, s) => h > .5 && s < 4 ? "#ffffff" : h > .42 ? "#8d93a0" : h > .28 ? "#7b7f6c" : "#5f9a48" },
  machu:  { bg: "#cfdfae", ink: "#14301d", tall: 46, sun: [-60, 60, -10],
            at: (h, s) => h < .04 ? "#5b9fa0" : h > .8 ? "#9a9a7c" : s > 3 ? "#5d7350" : h > .4 ? "#3f8040" : "#2f6a3b" },
};

const LANDS = {};
for (const id in LOOK) {
  const look = LOOK[id], raw = atob(LAND[id].h), y = new Uint8Array(N * N), colour = new Float32Array(N * N * 3), c = new THREE.Color();
  for (let i = 0; i < N * N; i++) y[i] = Math.max(1, Math.round(raw.charCodeAt(i) / 255 * look.tall));
  for (let i = 0; i < N * N; i++) {
    const x = i % N, near = [x ? y[i - 1] : y[i], x < N - 1 ? y[i + 1] : y[i], y[i - N] ?? y[i], y[i + N] ?? y[i]];
    if (raw.charCodeAt(i) < look.sea) { c.set(id === "esja" ? "#1d5f86" : "#1f86ad"); y[i] = 1; }
    else c.set(look.at(raw.charCodeAt(i) / 255, y[i] - Math.min(...near), y[i]));
    const r = ((Math.sin(i * 127.1) * 43758.5) % 1 + 1) % 1;
    c.multiplyScalar(.9 + .16 * r);
    if (c.g > c.r * 1.12 && c.g > c.b * 1.3 && r > .7) { y[i] += 1; c.multiplyScalar(.62); } // trees
    c.toArray(colour, i * 3);
  }
  LANDS[id] = { y, colour };
}

const canvas = document.getElementById("c"), box = document.getElementById("world");
let gl = null;
try {
  gl = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true });
  gl.shadowMap.enabled = true;
  gl.shadowMap.type = THREE.PCFShadowMap;
  gl.shadowMap.autoUpdate = false;
} catch { document.body.classList.add("flat"); } // the buttons and the command still work
const scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(26, 1, 1, 900);
const sun = new THREE.DirectionalLight("#fff3dc", 3.1);
sun.castShadow = true;
sun.shadow.mapSize.set(2048, 2048);
Object.assign(sun.shadow.camera, { left: -95, right: 95, top: 95, bottom: -95, near: 1, far: 300 });
sun.shadow.bias = -.0012;
scene.add(sun, new THREE.HemisphereLight("#ffffff", "#9a8fa8", 1.5));

const land = new THREE.InstancedMesh(new THREE.BoxGeometry(1, 1, 1).translate(0, .5, 0), new THREE.MeshLambertMaterial(), N * N);
land.castShadow = land.receiveShadow = true;
land.frustumCulled = false;
land.instanceColor = new THREE.InstancedBufferAttribute(new Float32Array(N * N * 3), 3);
// Show each block's edge in tall columns, so cliffs read as stacked blocks.
land.material.onBeforeCompile = s => {
  Object.assign(s.uniforms, rock);
  s.vertexShader = s.vertexShader.replace("#include <common>", "#include <common>\nvarying float vY; varying float vUp;")
    .replace("#include <begin_vertex>", "#include <begin_vertex>\nvY = position.y * instanceMatrix[1][1]; vUp = normal.y;");
  s.fragmentShader = s.fragmentShader.replace("#include <common>", "#include <common>\nvarying float vY; varying float vUp; uniform vec3 uRock; uniform float uBand; uniform vec3 uBands[6];")
    .replace("#include <color_fragment>", "#include <color_fragment>\nif (vUp < .5) { diffuseColor.rgb = uBand > .5 ? uBands[int(mod(floor(vY + .01), 6.))] : mix(diffuseColor.rgb, uRock, .6); diffuseColor.rgb *= .88 + .12 * mod(floor(vY), 2.); }");
};
const rock = { uRock: { value: new THREE.Color() }, uBand: { value: 0 }, uBands: { value: ["#b5482a", "#d9783f", "#e7a566", "#a33c26", "#cf6436", "#edc08a"].map(c => new THREE.Color(c)) } };
const world = new THREE.Group();
world.add(land);
scene.add(world);

// The ship, built from blocks like a player would.
const ship = new THREE.Group();
{
  const cubes = [], put = (x, y, z, c) => cubes.push([x, y, z, c]);
  for (let x = -12; x <= 12; x++) for (let y = -5; y <= 5; y++) for (let z = -5; z <= 5; z++) {
    const r = (x / 12.6) ** 2 + (y / 5.3) ** 2 + (z / 5.3) ** 2;
    if (r <= 1 && r > .55) put(x, y + 9, z, Math.abs(x) % 6 === 0 || Math.abs(x) > 10 ? "#8a5a30" : y === 0 && Math.abs(z) > 3 ? "#c9913a" : (x + y) % 2 ? "#f2e6c6" : "#eaddb8");
  }
  for (let x = -8; x <= 9; x++) for (let y = -3; y <= 0; y++) {
    const w = (x > 6 ? 9 - x : 3) - (y < -1 ? -y - 1 : 0);
    for (let z = -w; z <= w; z++) if (y < 0 || Math.abs(z) === w) put(x, y, z, y === 0 ? "#5b3719" : (x + y) % 3 ? "#8a5a30" : "#7a4d27");
  }
  for (const x of [-6, 6]) for (const z of [-2, 2]) for (let y = 1; y < 5; y++) put(x, y, z, "#4b2d14");
  for (const x of [-1, 0, 1]) put(x, 1, 0, "#3b3b44"), put(x, 2, 0, "#ff9a2e");
  for (let y = -2; y <= 1; y++) put(-9, y, 0, "#8d8f99");
  const mesh = new THREE.InstancedMesh(new THREE.BoxGeometry(1, 1, 1), new THREE.MeshLambertMaterial(), cubes.length), m = new THREE.Matrix4(), c = new THREE.Color();
  cubes.forEach(([x, y, z, k], i) => { mesh.setMatrixAt(i, m.makeTranslation(x, y, z)); mesh.setColorAt(i, c.set(k)); });
  mesh.castShadow = true;
  ship.add(mesh);
}
const blade = new THREE.Mesh(new THREE.BoxGeometry(.7, 9, 1.2), new THREE.MeshLambertMaterial({ color: "#c9913a" }));
blade.position.set(-10.2, -1, 0);
ship.add(blade);
ship.scale.setScalar(1.75);
scene.add(ship);

// The rift is a ring of blocks the ship flies through.
const ring = new THREE.InstancedMesh(new THREE.BoxGeometry(2, 2, 2), new THREE.MeshBasicMaterial({ color: "#b25cff" }), 40);
ring.visible = false;
scene.add(ring);

let here = null, next = null, queued = null, tick = 0, began = 0, turn = -.62, drag = null;
const HIGH = 62, LONG = 2600;
const m = new THREE.Matrix4();
function raise(t) { // t from 0 to 1: first half sinks the old land, second half raises the new
  const a = LANDS[here], b = LANDS[next], down = t < .5, src = down ? a : b, out = land.instanceColor.array;
  for (let i = 0; i < N * N; i++) {
    const x = i % N - N / 2 + .5, z = (i / N | 0) - N / 2 + .5, d = Math.hypot(x, z) / 90;
    const k = down ? 1 - ease((t * 2 - d * .55) / .45) : ease(((t - .5) * 2 - d * .55) / .45);
    const h = Math.max(.6, Math.round(src.y[i] * k));
    m.makeScale(1, h, 1).setPosition(x, 0, z);
    land.setMatrixAt(i, m);
  }
  out.set(src.colour);
  land.instanceColor.needsUpdate = land.instanceMatrix.needsUpdate = true;
}

function paint(id) {
  const l = LOOK[id], r = document.documentElement.style;
  r.setProperty("--bg", l.bg); r.setProperty("--ink", l.ink); document.querySelector("meta[name=theme-color]").content = l.bg;
  sun.position.set(...l.sun);
  rock.uRock.value.set(l.rock || "#77614f"); rock.uBand.value = id === "canyon" ? 1 : 0;
}
const byId = id => PLACES.find(p => p.id === id), list = document.getElementById("list");
list.innerHTML = PLACES.map(p => `<button type="button" id="go-${p.id}" data-id="${p.id}">${p.name}</button>`).join("");
list.addEventListener("click", e => e.target.dataset.id && go(e.target.dataset.id));

function go(id) {
  for (const b of list.children) b.setAttribute("aria-pressed", b.dataset.id === id);
  if (next) { queued = id; return; } // finish this trip first
  if (id === here) return;
  const from = here;
  next = id; began = performance.now();
  document.getElementById("cmd").textContent = courseFor(byId(id));
  document.getElementById("far").textContent = `${blocksBetween(byId(from).at, byId(id).at).toLocaleString("en")} blocks from ${byId(from).name}`;
  const skip = still || !gl;
  setTimeout(() => paint(id), skip ? 0 : LONG * .42);
  if (skip) { raise(1); here = id; next = null; }
}

here = next = "fuji"; raise(1); next = null; paint("fuji");
document.getElementById("go-fuji").setAttribute("aria-pressed", true);
document.getElementById("cmd").textContent = courseFor(byId("fuji"));
document.getElementById("far").textContent = "You are here. Pick another place.";

canvas.addEventListener("pointerdown", e => { drag = [e.clientX, turn]; canvas.setPointerCapture(e.pointerId); });
canvas.addEventListener("pointermove", e => { if (drag) turn = drag[1] - (e.clientX - drag[0]) * .006; });
canvas.addEventListener("pointerup", () => { drag = null; });
canvas.addEventListener("pointercancel", () => { drag = null; });

// Reading on takes the ship to the next place, until the visitor picks one.
let steered = false;
list.addEventListener("click", () => { steered = true; });
const reading = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting && !steered) go(e.target.dataset.place); }), { rootMargin: phone.matches ? "-70% 0px -25% 0px" : "-50% 0px -45% 0px" });
document.querySelectorAll("[data-place]").forEach(s => reading.observe(s));

const sizer = new ResizeObserver(() => {
  if (!gl) return;
  // The canvas covers the whole width so nothing is cut off, with the land centred in the right part.
  const wide = !phone.matches, w = wide ? document.documentElement.clientWidth : box.clientWidth, h = box.clientHeight;
  canvas.style.width = w + "px"; canvas.style.left = wide ? -box.offsetLeft + "px" : 0;
  gl.setPixelRatio(Math.min(devicePixelRatio, 2));
  gl.setSize(w, h, false);
  camera.aspect = w / h;
  if (wide) camera.setViewOffset(w, h, -w * .215, 0, w, h); else camera.setViewOffset(w, h, 0, 34, w, h); // leave room for the command line
  camera.updateProjectionMatrix();
});
sizer.observe(box);

function frame(now) {
  requestAnimationFrame(frame);
  if (box.getBoundingClientRect().bottom < 0) return; // scrolled past
  let p = 0;
  if (next) {
    p = (now - began) / LONG;
    if (p >= 1) { raise(1); here = next; next = null; p = 0; if (queued) { const id = queued; queued = null; go(id); } } else raise(Math.max(0, p));
  }
  const t = now / 1000, a = turn + (still ? 0 : Math.sin(t * .12) * .1);
  const far = (phone.matches ? 430 / Math.min(1, camera.aspect) : 455 / Math.min(1, camera.aspect * .57 / .95));
  camera.position.set(Math.sin(a) * far * .8, far * .5, Math.cos(a) * far * .8);
  camera.lookAt(0, phone.matches ? 14 : 9, 0);
  // Through the ring at half time. The ship leaves the near side and comes out of the far side.
  const leap = p ? (p < .5 ? ease((p - .1) / .4) * 46 : -46 + ease((p - .5) / .4) * 46) : 0;
  ship.position.set(leap, HIGH + (still ? 0 : Math.sin(t * 1.1) * 1.2) + (p ? Math.sin(p * Math.PI) * 5 : 0), 0);
  ship.rotation.z = still ? 0 : Math.sin(t * .8) * .025 + (p ? .12 * Math.sin(p * Math.PI * 2) : 0);
  const open = p ? ease(Math.min(p / .25, (1 - p) / .25)) : 0;
  ship.scale.setScalar(1.75 * (p > .4 && p < .6 ? Math.max(.02, Math.abs(p - .5) * 10) : 1));
  blade.rotation.x = still ? .5 : t * (p ? 26 : 7);
  ring.visible = open > .01;
  if (open > .01) for (let i = 0; i < 40; i++) {
    const q = i / 40 * Math.PI * 2 + t * 2, r = 19 * open;
    m.makeRotationX(q).setPosition(p < .5 ? 40 : -40, HIGH + 4 + Math.round(Math.sin(q) * r), Math.round(Math.cos(q) * r));
    ring.setMatrixAt(i, m);
  }
  ring.instanceMatrix.needsUpdate = true;
  // Shadows cost as much as the picture, so redraw them less often while the ship only hovers.
  gl.shadowMap.needsUpdate = p > 0 || tick++ % 4 === 0;
  gl.render(scene, camera);
}
if (gl) requestAnimationFrame(frame);
