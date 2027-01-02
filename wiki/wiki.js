/* Item pages, recipe cards and search. The data is in data.json, which wiki/build.py makes from the installed pack. */
const $ = s => document.querySelector(s);
const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const main = $("main"), page = document.body.dataset.page;
let D, drawn;

const MODS = { minecraft: "Minecraft", create: "Create", aeronautics: "Create Aeronautics", simulated: "Create Simulated", offroad: "Create Offroad", aerowarptics: "Create: AeroWarptics", aeroclaims: "Create Aeronautics: Claims" };
// Type: [name, the item that does it, how it works]
const METHODS = {
  crafting_shaped: ["Crafting", "crafting_table", "Put the items in a crafting table in this pattern. Anything that fits in 2x2 also works in your inventory."],
  crafting_shapeless: ["Crafting, any order", "crafting_table", "Put the items anywhere in a crafting grid. A Mechanical Mixer over a Basin can do most of these too."],
  "create:mechanical_crafting": ["Mechanical crafting", "create:mechanical_crafter", "Build a wall of Mechanical Crafters in this shape, point each one's arrow along to the next, and turn them."],
  "create:sequenced_assembly": ["Sequenced assembly", "create:deployer", "Pass the item through each step in order, over and over, until it is finished."],
  "create:mixing": ["Mixing", "create:mechanical_mixer", "A Mechanical Mixer above a Basin. Heated recipes need a fed Blaze Burner under the Basin."],
  "create:compacting": ["Compacting", "create:mechanical_press", "A Mechanical Press above a Basin. Heated recipes need a fed Blaze Burner under the Basin."],
  "create:pressing": ["Pressing", "create:mechanical_press", "A Mechanical Press above a Depot or a belt."],
  "create:item_application": ["Used on a block", "create:andesite_casing", "Place the first block, then right-click it with the second item. A Deployer can do it too."],
  "create:deploying": ["Deploying", "create:deployer", "A Deployer holding the second item, above a Depot or a belt carrying the first."],
  "create:crushing": ["Crushing", "create:crushing_wheel", "Drop items between two Crushing Wheels that turn into each other."],
  "create:milling": ["Milling", "create:millstone", "Drop items into a turning Millstone. Crushing Wheels can mill too."],
  "create:cutting": ["Sawing", "create:mechanical_saw", "Run items over a Mechanical Saw that faces up."],
  "create:splashing": ["Washing", "create:encased_fan", "Blow an Encased Fan through water onto the items."],
  "create:haunting": ["Haunting", "create:encased_fan", "Blow an Encased Fan through soul fire onto the items."],
  "create:filling": ["Filling", "create:spout", "A Spout holding the fluid, above a Depot or a belt."],
  "create:emptying": ["Emptying", "create:item_drain", "Put the item on an Item Drain."],
  "create:sandpaper_polishing": ["Polishing", "create:sand_paper", "Hold Sand Paper in one hand and the item in the other, then hold right-click. A Deployer with Sand Paper does it too."],
  "aerowarptics:rifting": ["Rifting", "aerowarptics:rift_brazier", "Blow an Encased Fan through a lit Rift Brazier, an open Rift Gate or a Rift Fissure onto the items."],
  "aerowarptics:folding": ["Folding", "aerowarptics:collapse_cradle", "Put the item in the arms of a turning Collapse Cradle that holds Rift Essence, then press Begin."],
  "aerowarptics:agitating": ["Agitating", "aerowarptics:rift_collar", "Feed blocks into the top of a running Rift Wellhead. Rougher blocks strain it more."],
  smelting: ["Smelting", "furnace", "In a furnace, with any fuel. Blowing an Encased Fan through lava smelts too."],
  blasting: ["Blasting", "blast_furnace", "In a blast furnace, twice as fast as a furnace."],
  smoking: ["Smoking", "smoker", "In a smoker, twice as fast as a furnace. Blowing an Encased Fan through fire smokes food too."],
  campfire_cooking: ["Campfire", "campfire", "Right-click a campfire with the food. No fuel needed."],
  stonecutting: ["Stonecutting", "stonecutter", "In a stonecutter. A Mechanical Saw with its filter set does it too."],
  smithing_transform: ["Smithing", "smithing_table", "In a smithing table: template, item, then material. Enchantments stay."],
  smithing_trim: ["Armour trim", "smithing_table", "In a smithing table: template, armour, then material."],
  special: ["Crafting", "crafting_table", "In a crafting grid."],
};
const RANK = Object.keys(METHODS);

// ---- lookups ----
const bare = s => s.startsWith("~") ? "~" + s.split(" ")[1] : s;
const options = s => s.startsWith("#") ? D.tags[s.slice(1)][1] : s.startsWith("~") ? [bare(s)] : s.split("|");
const nameOf = s => {
  if (s.startsWith("#")) return D.tags[s.slice(1)][0];
  if (s.startsWith("~")) { const [n, f] = s.slice(1).split(" "); return f ? `${n} mB ${D.fluids[f]}` : D.fluids[n]; }
  const o = s.split("|").map(i => D.items[i][0]);
  return o.length < 4 ? o.join(" or ") : o.slice(0, 2).join(", ") + ` or ${o.length - 2} others`;
};
const has = id => Object.hasOwn(D.items, id);
const linkTo = s => "item.html#" + (s.startsWith("#") ? "tag/" + s.slice(1) : s.startsWith("~") ? (b => has(b) ? b : "")(s.split(" ").pop().replace(/^~/, "").replace(/^c:/, "") + "_bucket") : s.split("|")[0]);
// The game's own icon. Fluids, and items without one, get a drawing from icons.js.
const icon = id => id.startsWith("~") || drawn.has(id) ? Icons(id) : `icons/${(id.includes(":") ? id : "minecraft:" + id).replace(":", "/")}.webp`;
const img = (s, size = "") => `<img src="${icon(s.startsWith("~") ? bare(s) : options(s)[0])}" alt="" loading="lazy"${size}>`;
const slotsOf = r => [...(r.in || []), ...(r.steps || []).flatMap(s => s.slice(1))].filter(Boolean);
let makes, uses;
function index() {
  makes = {}; uses = {};
  for (const r of D.recipes) {
    for (const o of new Set((r.out || []).map(o => bare(o[0])))) (makes[o] ||= []).push(r);
    for (const i of new Set(slotsOf(r).flatMap(options))) (uses[i] ||= []).push(r);
  }
}

// ---- recipe cards ----
const slot = (s, count = "") => {
  if (!s) return `<span class="slot"></span>`;
  const n = esc(nameOf(s)), many = s.startsWith("#") || s.includes("|"), to = linkTo(s);
  const inner = img(s) + (many ? "<i>any</i>" : "") + (count > 1 ? `<b>${count}</b>` : "");
  return to.endsWith("#") ? `<span class="slot" title="${n}">${inner}</span>` : `<a class="slot" href="${esc(to)}" title="${n}" aria-label="${n}">${inner}</a>`;
};
const pct = c => (c * 100).toFixed(c < .1 && c * 1000 % 10 ? 1 : 0) + "%";
const textLink = s => { const to = linkTo(s); return to.endsWith("#") ? esc(nameOf(s)) : `<a href="${esc(to)}">${esc(nameOf(s))}</a>`; };
function card(r) {
  const [title] = METHODS[r.t] || [r.t];
  const extra = [r.heat && (r.heat === "superheated" ? "Superheated: feed the burner a Blaze Cake" : "Heated: fed Blaze Burner"), r.s && `${r.s} s`, r.xp && `${r.xp} XP`, r.ours && "Changed by this pack"].filter(Boolean);
  const count = {};
  for (const s of (r.in || []).filter(Boolean)) count[s] = (count[s] || 0) + 1;
  const list = Object.entries(count);
  let left = "";
  if (r.w) left = `<div class="grid" style="grid-template-columns:repeat(${r.w},auto)">${r.in.map(s => slot(s)).join("")}</div>`;
  else if (list.length) left = `<div class="grid" style="grid-template-columns:repeat(${Math.min(list.length, 4)},auto)">${list.map(([s, n]) => slot(s, n)).join("")}</div>`;
  const outs = (r.out || []).map(([s, n, c]) => `<div>${slot(s, n)}<span>${textLink(s)}${c ? `<small>${pct(c)} chance</small>` : ""}</span></div>`).join("");
  const steps = r.steps ? `<ol class="steps">${r.steps.map(([t, ...x]) => `<li>${METHODS[t][0]}${x.length ? ": " + x.map(textLink).join(", ") : ""}</li>`).join("")}</ol>${r.loops > 1 ? `<p class="note">Repeat all the steps ${r.loops} times.</p>` : ""}` : "";
  const note = [r.note, r.keep && "The second item isn't used up."].filter(Boolean).map(esc).join(" ");
  return `<section class="card"><p class="how"><a href="recipes.html#${r.t}">${title}</a>${extra.length ? `<span>${extra.join(", ")}</span>` : ""}</p>
    <div class="make">${left}${left ? '<span class="arrow" role="img" aria-label="makes">→</span>' : ""}<div class="outs">${outs}</div></div>
    ${list.length ? `<ul class="need">${list.map(([s, n]) => `<li>${n > 1 || !s.startsWith("~") ? n + " " : ""}${textLink(s)}</li>`).join("")}</ul>` : ""}${steps}${note ? `<p class="note">${note}</p>` : ""}</section>`;
}
const chip = (s, small = "") => `<li><a href="${esc(linkTo(s))}">${img(s, ' loading="lazy"')}<span>${esc(nameOf(s))}${small ? ` <small>${small}</small>` : ""}</span></a></li>`;

/** Shows a long list a part at a time. */
function parts(box, all, draw, first, step = first) {
  let shown = 0;
  const more = document.createElement("button");
  more.className = "more"; more.type = "button";
  const add = n => {
    box.insertAdjacentHTML("beforeend", all.slice(shown, shown + n).map(draw).join(""));
    shown += n;
    if (shown < all.length) { more.textContent = `Show ${Math.min(step, all.length - shown)} more of ${all.length - shown}`; box.after(more); } else more.remove();
  };
  more.onclick = () => add(step);
  add(first);
  return more;
}

// ---- pages ----
function showItem(id = decodeURIComponent(location.hash.slice(1))) {
  if (id.startsWith("tag/")) return showTag(id.slice(4));
  if (!has(id)) {
    main.innerHTML = `<h1>${id ? "No item has that name" : "Look up an item"}</h1><p>Search at the top, or see <a href="items.html">all items</a>.</p>`;
    return;
  }
  const [name, weight, fragile] = D.items[id], mod = id.includes(":") ? id.split(":")[0] : "minecraft";
  document.title = `${name} - Airship Earth Wiki`;
  const fluid = id.endsWith("_bucket") ? Object.keys(D.fluids).find(f => f.replace(/^c:/, "") + "_bucket" === id) : null;
  const made = [...new Set([...(makes[id] || []), ...(fluid ? makes["~" + fluid] || [] : [])])];
  const isMain = r => bare(r.out[0][0]) === id || fluid && bare(r.out[0][0]) === "~" + fluid;
  const order = r => (isMain(r) ? 0 : 100) + RANK.indexOf(r.t);
  made.sort((a, b) => order(a) - order(b));
  const used = [...new Set([...(uses[id] || []), ...(fluid ? uses["~" + fluid] || [] : [])])];
  const found = D.found[id] || [];
  const WORD = { 0: "weightless", .25: "very light", .5: "light", 1: "normal", 2: "heavy", 4: "very heavy" };
  const SOURCES = { mine: "Breaking", mob: "Dropped by", chest: "Chest loot", brush: "Brushing", play: "Other ways", shear: "Shearing" };

  main.innerHTML = `<div class="title"><img src="${icon(id)}" alt=""><h1>${esc(name)}</h1></div>
    ${D.notes[id] ? `<p class="lead">${esc(D.notes[id])}</p>` : ""}
    <div class="scroll"><table class="facts"><tbody><tr><th scope="row">From</th><td>${MODS[mod] || mod}</td></tr><tr><th scope="row">Game ID</th><td><code>${esc(id.includes(":") ? id : "minecraft:" + id)}</code></td></tr>
    ${weight != null ? `<tr><th scope="row">Weight on a ship</th><td>${weight} (${WORD[weight]})</td></tr>` : ""}${fragile ? `<tr><th scope="row">Fragile</th><td>Breaks when a ship hits something</td></tr>` : ""}</tbody></table></div>
    <h2 id="make">How to get it</h2><div class="cards" id="made"></div><div id="found"></div><h2 id="uses">Used in</h2><div id="used"></div>`;

  if (made.length) parts($("#made"), made, card, 6, 20);
  else $("#made").remove();
  const groups = {};
  for (const [k, v] of found) (groups[k] ||= []).push(v);
  if (!found.length && D.self.includes(id) && !made.length) groups.self = [];
  $("#found").innerHTML = Object.entries(groups).map(([k, v]) => k === "self" ? "<p>Break the block where you find it. Some blocks need the right tool or Silk Touch.</p>"
    : `<h3>${SOURCES[k]}</h3><p>${v.map(x => k !== "mine" ? esc(x) : x[0] === "=" ? esc(x.slice(1)) : textLink(x)).join(", ")}</p>${k === "chest" ? "<p><small>From the game's own list. Not every structure exists on Earth.</small></p>" : ""}`).join("")
    || (made.length ? "" : `<p>${D.notes[id] ? "No recipe makes this." : "No recipe in this pack makes this, and nothing drops it."}</p>`);

  const by = {};
  for (const r of used) (by[r.t] ||= new Map()).set(r.out?.[0]?.[0] && bare(r.out[0][0]) || r.i, r);
  if (!used.length) $("#used").innerHTML = "<p>Not an ingredient in any recipe.</p>";
  for (const t of Object.keys(by).sort((a, b) => RANK.indexOf(a) - RANK.indexOf(b))) {
    const all = [...by[t].values()], h = document.createElement("h3"), ul = document.createElement("ul");
    h.textContent = `${METHODS[t][0]} (${all.length})`; ul.className = "chips";
    $("#used").append(h, ul);
    parts(ul, all, r => r.out ? chip(r.out[0][0]) : chip(r.in[0]), 24, 120);
  }
  const tags = Object.entries(D.tags).filter(([, [, m]]) => m.includes(id));
  if (tags.length) $("#used").insertAdjacentHTML("beforeend", `<h3>Counts as</h3><p>${tags.map(([t]) => textLink("#" + t)).join(", ")}</p>`);
}
function showTag(t) {
  const tag = Object.hasOwn(D.tags, t) && D.tags[t];
  if (!tag) { main.innerHTML = `<h1>No group has that name</h1><p>See <a href="items.html">all items</a>.</p>`; return; }
  document.title = `${tag[0]} - Airship Earth Wiki`;
  main.innerHTML = `<h1>${esc(tag[0])}</h1><p class="lead">A recipe that asks for this takes any of these ${tag[1].length} items.</p><ul class="chips">${tag[1].map(i => chip(i)).join("")}</ul>`;
}

function showItems() {
  const box = $("#list"), q = $("#filter"), mod = $("#mod"), ids = Object.keys(D.items).sort((a, b) => D.items[a][0].localeCompare(D.items[b][0]));
  mod.insertAdjacentHTML("beforeend", Object.entries(MODS).map(([k, v]) => `<option value="${k}">${v}</option>`).join(""));
  let more;
  const draw = () => {
    const words = q.value.toLowerCase().split(/\s+/).filter(Boolean);
    const all = ids.filter(i => (!mod.value || (i.includes(":") ? i.split(":")[0] : "minecraft") === mod.value) && words.every(w => D.items[i][0].toLowerCase().includes(w)));
    box.innerHTML = ""; more?.remove();
    $("#count").textContent = all.length ? `${all.length.toLocaleString("en")} items` : "No items match. Try fewer letters.";
    more = parts(box, all, i => chip(i), 120, 240);
  };
  const fromHash = () => { const m = location.hash.slice(1); if (m in MODS) mod.value = m; draw(); };
  q.oninput = draw; mod.onchange = () => { history.replaceState(0, "", mod.value ? "#" + mod.value : location.pathname); draw(); };
  addEventListener("hashchange", fromHash); fromHash();
}

function showMethods() {
  const t = decodeURIComponent(location.hash.slice(1)), box = $("#methods"), count = {};
  for (const r of D.recipes) count[r.t] = (count[r.t] || 0) + 1;
  if (!(t in METHODS)) {
    document.title = "Recipes by machine - Airship Earth Wiki";
    box.innerHTML = `<h1>Recipes by machine</h1><p class="lead">Pick a machine or a way of making things to see all it can do.</p><ul class="guides">${RANK.filter(k => count[k]).map(k => `<li><a href="#${k}">${METHODS[k][0]}${k === "special" ? ", special" : ""} (${count[k]})</a>${METHODS[k][2]}</li>`).join("")}</ul>`;
    return;
  }
  const [name, machine, how] = METHODS[t], all = D.recipes.filter(r => r.t === t);
  document.title = `${name} - Airship Earth Wiki`;
  box.innerHTML = `<p><a href="#">All machines</a></p><div class="title"><img src="${icon(machine)}" alt=""><h1>${name}</h1></div><p class="lead">${how}</p><p>Done with: ${textLink(machine)}</p>
    <div class="tools"><label>Filter <input id="rf" type="search" placeholder="Ingredient or result"></label></div><p id="rn" aria-live="polite"></p><div class="cards" id="rl"></div>`;
  let more;
  const text = new Map(all.map(r => [r, [...(r.out || []).map(o => o[0]), ...slotsOf(r)].map(nameOf).join(" ").toLowerCase()]));
  const draw = () => {
    const words = $("#rf").value.toLowerCase().split(/\s+/).filter(Boolean), some = all.filter(r => words.every(w => text.get(r).includes(w)));
    $("#rl").innerHTML = ""; more?.remove();
    $("#rn").textContent = some.length ? `${some.length} recipes` : "No recipes match.";
    more = parts($("#rl"), some, card, 24, 48);
  };
  $("#rf").oninput = draw; draw();
}

// ---- search ----
function search() {
  const q = $("#q"), hits = $("#hits"), guides = [...document.querySelectorAll(".side a")].map(a => [a.textContent, a.getAttribute("href")]);
  let at = -1;
  const close = () => { hits.hidden = true; q.setAttribute("aria-expanded", "false"); q.removeAttribute("aria-activedescendant"); at = -1; };
  const move = n => {
    const a = [...hits.querySelectorAll("a")];
    if (!a.length) return;
    a[at]?.setAttribute("aria-selected", "false");
    at = (n + a.length) % a.length;
    a[at].setAttribute("aria-selected", "true"); a[at].scrollIntoView({ block: "nearest" });
    q.setAttribute("aria-activedescendant", a[at].id);
  };
  const draw = () => {
    const text = q.value.trim().toLowerCase(), words = text.split(/\s+/);
    if (!text || !D) return close();
    const score = n => n === text ? 0 : n.startsWith(text) ? 1 : n.includes(" " + text) ? 2 : 3;
    const found = Object.entries(D.items).map(([i, [n]]) => [i, n, n.toLowerCase()]).filter(([, , n]) => words.every(w => n.includes(w)))
      .sort((a, b) => score(a[2]) - score(b[2]) || a[1].length - b[1].length || a[1].localeCompare(b[1])).slice(0, 12);
    const pages = guides.filter(([n]) => words.every(w => n.toLowerCase().includes(w)));
    let k = 0;
    hits.innerHTML = pages.map(([n, h]) => `<a role="option" id="h${k++}" tabindex="-1" href="${h}">${esc(n)}<small>Guide</small></a>`).join("")
      + found.map(([i, n]) => `<a role="option" id="h${k++}" tabindex="-1" href="item.html#${esc(i)}">${img(i)}${esc(n)}<small>${MODS[i.includes(":") ? i.split(":")[0] : "minecraft"]}</small></a>`).join("")
      || "<p>Nothing found. Check the spelling, or try one word.</p>";
    hits.hidden = false; q.setAttribute("aria-expanded", "true"); at = -1;
  };
  q.oninput = draw; q.onfocus = draw;
  q.onkeydown = e => {
    if (e.key === "ArrowDown") { e.preventDefault(); move(at + 1); }
    else if (e.key === "ArrowUp") { e.preventDefault(); move(at - 1); }
    else if (e.key === "Escape") close();
  };
  $(".find").onsubmit = e => { e.preventDefault(); const a = hits.querySelectorAll("a"); (a[at] || a[0])?.click(); };
  hits.onclick = e => { if (e.target.closest("a")) { close(); q.value = ""; q.blur(); } };
  document.addEventListener("click", e => { if (!e.target.closest(".find")) close(); });
  document.addEventListener("keydown", e => { if (e.key === "/" && !/INPUT|SELECT|TEXTAREA/.test(document.activeElement.tagName)) { e.preventDefault(); q.focus(); } });
  draw();
}

if (matchMedia("(max-width: 820px)").matches) $(".side").open = false;
fetch("data.json").then(r => { if (!r.ok) throw new Error(r.status); return r.json(); }).then(d => {
  D = d; drawn = new Set(D.drawn); Icons.colours = D.colours; index(); search();
  const byId = new Map(D.recipes.map(r => [r.i, r]));
  for (const e of document.querySelectorAll("[data-recipe]")) e.innerHTML = card(byId.get(e.dataset.recipe));
  const view = { item: showItem, recipes: showMethods }[page];
  if (view) { view(); addEventListener("hashchange", () => { view(); scrollTo(0, 0); }); }
  if (page === "items") showItems();
  if (location.hash && !view && page !== "items") document.getElementById(location.hash.slice(1))?.scrollIntoView();
}).catch(e => {
  console.error(e);
  const where = $("#methods") || $("#list") || (page === "item" ? main : null);
  if (where) where.innerHTML = "<p>The recipe list didn't load. Check your connection and reload the page.</p>";
});
