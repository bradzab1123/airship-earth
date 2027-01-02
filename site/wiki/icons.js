/* Draws an icon for every item: a shape and a pattern from its name, and for blocks the average colour that build.py measured.
   These are our own drawings. The textures of Minecraft, Create and Create Aeronautics may not be copied. */
const Icons = (() => {
  // First match wins, so longer names come first.
  const COLOURS = [
    ["light_blue", "#5fb8dc"], ["light_gray|light_weighted", "#a3a39c"], ["^white_|:white_", "#eceeee"], ["orange", "#ee8122"], ["magenta", "#bf4bb4"],
    ["yellow|dandelion|sunflower", "#f3c933"], ["lime", "#7cc122"], ["pink|brain_coral", "#ee90ad"], ["^gray|:gray", "#484e52"], ["cyan", "#178c93"], ["purple|purpur|chorus", "#8a4fae"],
    ["(^|:|waxed_)blue_|lapis|cornflower", "#3a51b0"], ["brown_|cocoa|chocolate", "#7d5231"], ["green_|cactus|emerald|slime|kelp", "#4fa23f"], ["(^|:)red_|redstone|poppy|apple|beet", "#b72c24"], ["(^|:)black_|coal|wither|ink_sac", "#26262b"],
    ["spruce", "#79573a"], ["birch", "#cdbd80"], ["jungle", "#a77a54"], ["acacia", "#b15e35"], ["dark_oak", "#4c321b"], ["mangrove", "#7b3a33"], ["cherry", "#e6b3ad"], ["bamboo", "#c5b04f"], ["crimson", "#7f3350"], ["warped", "#2f857e"],
    ["pearlescent", "#dba7e6"], ["rift|warp_|warp$|stabiliser|singularity|folded|astrolabe|berth|scar_|stormglass", "#8d55d6"], ["levitite", "#a9d8c4"],
    ["netherite", "#4b4347"], ["diamond", "#57d6cf"], ["gold|glowstone|honey|blaze|bell|wax|clock", "#f2bb36"], ["rose_quartz", "#dd5f6c"], ["brass|precision|goggles|electron|aviators", "#dba64c"],
    ["oxidized", "#55a287"], ["weathered", "#6a9b74"], ["exposed", "#a47e68"], ["copper|spout|drain|fluid|pump|diving|backtank|steam|hose", "#c9714b"], ["zinc", "#a9c4b2"],
    ["andesite|cogwheel|shaft|gearbox|clutch|mechanical|deployer|millstone|encased", "#8e958c"], ["industrial|railway|train|track|girder|sturdy", "#565a63"],
    ["iron|bucket|anvil|chain|hopper|shears|minecart|rail|cauldron", "#c9cbcb"], ["amethyst", "#a273d8"], ["prismarine|turtle|diamond|heart_of", "#62ab9c"], ["sculk|echo|ender|end_portal", "#15504f"],
    ["nether_brick|nether_wart", "#4a2028"], ["netherrack|magma|lava|fire", "#a3402c"], ["quartz|calcite|diorite|bone|paper|snow|sugar|egg|milk|skeleton", "#e8e5df"], ["end_|sandstone|sand|hay|wheat|dough|bread|straw|potato", "#dcca91"],
    ["blackstone|basalt|obsidian", "#37323f"], ["deepslate|scorchia", "#525257"], ["tuff|veridium", "#6b7568"], ["granite|brick|terracotta|crimsite|flower_pot|decorated_pot|sherd", "#a55c48"], ["scoria", "#54382f"], ["ochrum", "#c9a04b"], ["asurine", "#4d7898"],
    ["mud|dirt|podzol|farmland|mycelium|rooted|leather|rabbit_hide", "#7f5b40"], ["grass|moss|leaves|fern|vine|lily|sapling|azalea|dripleaf|melon|seeds", "#5d9a3c"], ["ice|glass|water", "#a9d6ea"], ["clay", "#a0a7b3"],
    ["beef|pork|mutton|rabbit|chicken|salmon|flesh|carrot|pumpkin", "#d5713f"], ["cod|fish|nautilus", "#c3a27a"], ["cardboard|package|pack", "#b98f5f"], ["tire", "#2e2e33"],
    ["stone|cobble|gravel|flint|furnace|dispenser|dropper|observer|smoker|piston|lever", "#84858a"],
    ["oak|stick|wood|planks|barrel|chest|crafting|lectern|loom|ladder|bow|book|boat|composter|crank|saddle|whisk|bracket", "#b18a54"], ["wool|string|feather|cobweb|sail|envelope|banner|bed", "#eceeee"],
  ].map(([r, c]) => [new RegExp(r), c]);

  const mix = (a, b, t) => "#" + [1, 3, 5].map(i => Math.round(parseInt(a.slice(i, i + 2), 16) * (1 - t) + parseInt(b.slice(i, i + 2), 16) * t).toString(16).padStart(2, "0")).join("");
  const light = (c, t = .28) => mix(c, "#ffffff", t), dark = (c, t = .28) => mix(c, "#10131c", t);

  // ---- flat things: 12x12 pixels. a base, l light, d dark, o outline, s and t stick, w white ----
  const S = {
    ingot: "............/............/.......ooo../.....oollao./...oollaaado/..ollaaaaado/.olaaaaaddo./.oaaaaaddo../.oaaaddo..../..oodoo...../............/............",
    nugget: "............/............/............/.....oo...../....ollo..../...olaaao.../..olaaaado../..oaaaaado../...oaaddo.../....oooo..../............/............",
    sheet: "............/............/......oooo../...ooolllao./.oolllaaaao./.olaaaaaaao./..oaaaaaado./..oaaaaaddo./..oaaaddoo../...oddoo..../....oo....../............",
    dust: "............/............/............/......l...../.....laa..../....laadd.../...l.aaad.../..laaadaad../.laadaaaadd./.aaaaadaaad./..dddddddd../............",
    gem: "............/......oo..../.....olao.../....ollao.../....olaado../...ollaado../...olaaado../...olaaddo../....oaado.../....oado..../.....oo...../............",
    ball: "............/............/....oooo..../...ollaao.../..olwlaaao../..ollaaaao../..oaaaaado../..oaaaaddo../...oaaddo.../....oooo..../............/............",
    rod: "............/.........oo./........ola./.......olao./......olao../.....olao.../....olao..../...olao...../..olao....../.olao......./.oao......../............",
    bucket: "............/............/..oooooooo../.owaaaaaaao./.owwwwwwwwo./..owwwwwwo../..owwwwwdo../..owwwwddo../...owwwdo.../...owwddo.../....oooo..../............",
    bottle: "............/.....oo...../....oddo..../.....ww...../....owwo..../...owwwwo.../..owaaaawo../..olaaaaao../..oaaaaado../...oaaddo.../....oooo..../............",
    food: "............/............/...oooooo.../..ollllaao../.ollaaaaaao./.olaaaaaaao./.oaaaaaaado./.oaaaaaaddo./..oaaaaddo../...oooooo.../............/............",
    meat: "............/....ooo...../...ollao..../..olaaaao.../..oaaaaaao../..oaaaaado../...oaaaado../....odddoo../.....ooowwo./........owwo/.........oo./............",
    fish: "............/............/....oooo..o./..oollaaooao/.olaaaaaaaao/.oowaaaaaado/.olaaaaaaddo/..oaaaddooao/...ooooo..o./............/............/............",
    plant: "............/......aa..../...a.ala.a../..alaaaalaa./..aaladaaad./...aaaaaad../....dasad.../......s...../.....ss...../.....st...../....dstd..../............",
    flower: "............/....aaa...../...aalaa..../...alwla..../...aalaa..../....aaa...../.....g....../...g.g.g..../...gggg...../.....g....../.....g....../............",
    grass: "............/............/..a......a../..aa.a..aa../...a.aa.a.../.a.aalaaa.a./.aa.alaa.aa./..aaalaaaa../...aaaadaa../...aadadad../....ad.da.../............",
    seeds: "............/............/...oo......./..olao..oo../...oo..olao./......o.oo../..oo..ola.../.olao..oo.../..oo......../.....olao.../......oo..../............",
    disc: "............/...oooooo.../..oddddddo../.odlddddddo./.oddoaaoddo./.oddaawaddo./.oddaawaddo./.oddoaaoddo./.oddddddldo./..oddddddo../...oooooo.../............",
    sword: "............/.........ooo/........olao/.......olao./......olao../.....olao.../.oo.olao..../.oaolao...../..oado....../..ostoo...../.oso.oo...../.oo.........",
    pickaxe: "............/...ooooo..../..olllaao.../...ooooaao../......soaao./.....sto.ao./....sto..ao./...sto...ao./..sto.....o./.sto......../.oo........./............",
    axe: "............/.....oo...../....ollo..../...ollaaoo../...olaasto../....oasto.../.....stoo.../....sto...../...sto....../..sto......./..oo......../............",
    shovel: "............/........ooo./.......olao./......olaao./......oaao../.....stoo.../....sto...../...sto....../..sto......./.sto......../.oo........./............",
    hoe: "............/...oooo...../..ollaao..../...oooasto../......sto.../.....sto..../....sto...../...sto....../..sto......./.sto......../.oo........./............",
    helmet: "............/............/...oooooo.../..ollllaao../.ollaaaaaao./.olaaaaaado./.oaaooooado./.oado..oado./.oddo..oddo./..oo....oo../............/............",
    chestplate: "............/.ooo....ooo./.olao..olao./.olaaooaaao./.oaaaaaaado./.ooaaaaadoo./..olaaaado../..olaaaado../..oaaaaado../..oaaaaddo../...oooooo.../............",
    leggings: "............/..oooooooo../..olllaaao../..olaaaaao../..oaaooaao../..olao.oado./..olao.oado./..olao.oado./..oaao.oado./..oado.oddo./...oo...oo../............",
    boots: "............/............/..ooo..ooo../..olo..olo../..oao..oao../..oao..oao../.oaao..oaao./olaao..oaalo/oaado..odaao/.ooo....ooo./............/............",
    bow: "............/....oooo..../...osssto.../..oso..oto../.....w..ost./......w..so./.......w.so./........wto./.........so./........oto./.......ooo../............",
    arrow: "............/.........oo./.......olao./.......oaao./.......soo../......s...../.....s....../....s......./..os......../..los......./...l......../............",
    book: "............/...oooooo.../..olaaaaado./..olaaaaado./..olawwaado./..olaaaaado./..olaaaaado./..olaaaaado./..oowwwwwwo./..owwwwwwo../...oooooo.../............",
    paper: "............/...oooooo.../..owwwwwlo../..owddddwo../..owwwwwwo../..owdddwwo../..owwwwwwo../..owddddwo../..owwwwwwo../..olwwwwlo../...oooooo.../............",
    boat: "............/............/............/............/.o........o./.oao....oao./.olaooooaao./.olllaaaaao./..oaaaaado../...oddddo.../....oooo..../............",
    cart: "............/............/............/.o........o./.oao....oao./.olaaaaaaao./.olaaaaaado./..oaaaaado../..odddddoo../..ooo.ooo.../...o...o..../............",
    key: "............/...ooo....../..olaao...../..oao.ao..../..oaaaao..../...oaaoo..../....oo.ao.../......oao.../.......oaao./.......oao../........oo../............",
    star: "............/.....oo...../.....ol...../....olao..../.ooollaooo../..olaaaaao../...oaaaao.../...oaaado.../..olaodado../..oao..oao../..oo....oo../............",
    template: "............/..oooooooo../..olaaaaao../..oaowwoao../..oawaawao../..oawaawao../..oaowwoao../..oaaaaado../...oaaado.../....oado..../.....oo...../............",
    egg: "............/.....oo...../....ollo..../...ollaao.../...olaaao.../..olaaaaao../..oaaaaado../..oaaaaado../...oaaddo.../....oooo..../............/............",
    ring: "............/....oooo..../..oollaaoo../..olo..oao../.olo.ww.oao./.olowaawodo./.oaowaawodo./.oao.ww.odo./..oao..odo../..ooaaddoo../....oooo..../............",
    lens: "............/....dddd..../..ddllladd../..dlwwllad../.dlwwlllaad./.dlwllllaad./.dllllllaad./.dalllllaad./..daallaad../..ddaaaadd../....dddd..../............",
    core: ".....oo...../....odao..../...oowwoo.../..oaowwoao../.oalawwalao./odawwwwwwado/odawwwwwwado/.oalawwalao./..oaowwoao../...oowwoo.../....oado..../.....oo.....",
    goggles: "............/............/............/.oooo..oooo./olaaooooaado/oawwaaaawwao/oawwao.oawwo/oaaado.oaado/.oooo...ooo./............/............/............",
    wrench: "............/.......oo.../......ola.o./......oaooao/......olaaao/.....olaaoo./....olao..../...olao...../..olao....../.olao......./.oao......../..o.........",
    mechanism: "............/..ooo.ooo.../..olo.olo.../.oolaaalaoo./.olaaoooaao./..oaowwoao../.ooaowwoaoo./.olaaoooaao./.ooaaaaadoo./..oao.oao.../..ooo.ooo.../............",
    feather: "............/.........oo./.......owlo./......owwlo./.....owwlo../....owwlo.../...owwlo..../...owlo...../..o.oo....../.o........../............/............",
    string: "............/..ww......../....ww....../......w...../.....w....../...ww......./..w........./...www....../......ww..../........w.../.......w..../............",
    dye: "............/............/............/....oooo..../..oolaaaoo../.olaaaaaaao./.oaaalaaado./..oooooooo../..otttttto../...otttto.../....oooo..../............",
    tire: "............/...oooooo.../..olaaaaao../.olaooooaao./.oaowwwwoao./.oaowddwoao./.oaowddwoao./.oaowwwwodo./.oaaooooado./..oaaaaddo../...oooooo.../............",
    lever: "............/........oo../.......oao../......so..../.....st...../.....st...../....st....../..oooooooo../..olaaaaao../..oaaaaado../..oooooooo../............",
  };
  const FLAT = [
    ["_ingot$|andesite_alloy$|^brick$|nether_brick$|:?shadow_steel$", "ingot"], ["nugget", "nugget"], ["sheet$|cardboard$|saddle|bundle|^shield$|honeycomb$|phantom_membrane|leather$|hide$|scute|banner_pattern", "sheet"],
    ["bucket", "bucket"], ["potion|bottle|tea$|brewing_stand|stormglass|dragon_breath", "bottle"], ["_dye$", "dye"], ["(?<!in)dust|powder|sugar$|redstone$|flour|meal|pulp|gunpowder|fertilizer", "dust"],
    ["_boat$|raft$", "boat"], ["minecart", "cart"], ["helmet|turtle_helmet", "helmet"], ["chestplate|elytra|backtank|tunic|horse_armor|wolf_armor", "chestplate"], ["leggings", "leggings"], ["boots", "boots"],
    ["sword|trident|mace", "sword"], ["pickaxe", "pickaxe"], ["_axe$", "axe"], ["shovel|brush", "shovel"], ["_hoe$", "hoe"], ["bow$|launcher|cannon$", "bow"], ["arrow", "arrow"],
    ["^(?!.*shelf).*book$|handbook|clipboard", "book"], ["paper$|map$|blueprint|schedule|schematic|filter|diagram|chart$|name_tag", "paper"], ["template", "template"], ["key$|lead$", "key"], ["nether_star|firework", "star"],
    ["music_disc|disc_fragment", "disc"], ["goggles|spyglass", "goggles"], ["wrench|shears|flint_and_steel", "wrench"], ["mechanism|^transmitter$|assembly$|brass_hand|electron_tube|whisk|propeller$|extendo|linked_controller|compound|radiance", "mechanism"],
    ["tire$", "tire"], ["lens$", "lens"], ["_core$", "core"], ["compass|clock$|ring$|armillary|totem|bell$|recovery", "ring"], ["shard|crystals?$|^pointed_|diamond$|scrap$|emerald$|quartz$|lapis|coal$|flint$|raw_\\w+$(?<!block)|amethyst_bud|amethyst_cluster|sherd|charcoal|heart$|coupling|glue$", "gem"],
    ["valve_handle$|_handle$", "rod"], ["pearl|slime_ball|snowball|ball$|shell$|frogspawn|cream|ender_eye|eye$|charge|heart_of|magma_cream|ink_sac|wart$|apple|tear", "ball"], ["rod$|^stick$|bone$|blaze_rod|candle$|torch$|armor_stand|wand|staff|sand_paper|spring$|handle$", "rod"],
    ["feather|foot$|horn$", "feather"], ["string|belt_connector|cobweb|vine|sculk_vein|lichen|hook|lead", "string"], ["egg$", "egg"], ["_seeds$|beans$|^wheat$", "seeds"],
    ["beef|pork|mutton|chicken|rabbit$|flesh", "meat"], ["cod$|salmon$|tropical_fish|pufferfish", "fish"], ["bread|cookie|cake$|cake_base|pie|stew|soup|potato|carrot|beetroot$|dough|roll$|berries|melon_slice|chocolate$|kelp$|fruit$|bowl", "food"],
    ["sapling|fungus|propagule|mushroom$|azalea|bamboo$|_roots|pitcher_pod|sugar_cane|pickle|coral_fan", "plant"], ["tulip|orchid|allium|bluet|daisy|poppy|dandelion|rose$|rose_bush|lily|lilac|peony|sunflower|torchflower|cornflower|blossom|petals|pitcher_plant", "flower"],
    ["short_grass|fern|seagrass|dead_bush|sprouts|tall_grass|coral$", "grass"], ["lever$|throttle", "lever"],
  ].map(([r, s]) => [new RegExp(r), s]);

  function pixels(map, c) {
    const P = { a: c, l: light(c, .38), d: dark(c, .25), o: dark(c, .62), s: "#96703e", t: "#5f4424", w: light(c, .78), g: "#4c8a35" };
    let out = "";
    map.split("/").forEach((row, y) => { for (let x = 0; x < 12;) { const k = row[x]; let n = 1; while (x + n < 12 && row[x + n] === k) n++; if (P[k]) out += `<path fill="${P[k]}" d="M${x} ${y}h${n}v1h-${n}z"/>`; x += n; } });
    return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 12 12" width="96" height="96" shape-rendering="crispEdges">${out}</svg>`;
  }

  // ---- block patterns: 16x16 pixels, 0 dark to 4 light with 2 the block's own colour, 5 and up from `extra` ----
  const WOODS = "oak|spruce|birch|jungle|acacia|mangrove|cherry|bamboo|crimson|warped";
  const PATTERNS = [
    ["_ore$|debris", "ore"], ["casing$|encased_(shaft|cogwheel|large_cogwheel|chain_drive)|gearbox|gearshift|clutch|transmission|rotation_speed|adjustable_chain", "casing"], ["glazed_terracotta", "glazed"], ["concrete$|snow|smooth_quartz|froglight", "plain"],
    ["leaves|azalea", "leaves"], ["wool$|carpet$|_bed$|_seat$|sail", "weave"], ["bookshelf|glass|window|lamp$", "plain"],
    ["stripped.*(log|wood|stem|hyphae|block)$", "stripped"], ["_log$|_wood$|[nd]_stem$|hyphae$|bamboo_block|basalt$", "bark"],
    [`(${WOODS})_|planks|^barrel|chest$|crafting|composter|loom|_table$|note_block|jukebox`, "planks"],
    ["small_.*(brick|tile)|^bricks?(_|$)|nether_brick|mud_brick", "smallBricks"], ["brick|shingle", "bricks"], ["tile|cut_copper", "tiles"],
    ["pillar|hay_|pumpkin|jack_o|melon|bone_block", "pillar"], ["layered", "layers"], ["chiseled|lodestone|purpur", "chiseled"],
    ["polished|smooth_stone|quartz_block$|^cut_|:cut_", "cut"], ["cobble", "cobble"],
    ["(iron|gold|diamond|emerald|netherite|brass|zinc|copper|lapis|redstone|alloy)(_block)?$|copper_bulb|(copper|iron)_(slab|stairs|wall|door|trapdoor)|resin_block", "metal"],
    ["terracotta|clay|sandstone|sand$|gravel|dirt|mud|soul_|levitite|sponge", "soft"], ["tnt|envelope|shulker_box", "plain"],
    ["stone|andesite$|diorite|granite|tuff|deepslate|calcite|asurine|crimsite|ochrum|scor(i|chi)a|veridium|andesite_(slab|stairs|wall)|netherrack|obsidian|bedrock|prismarine|coral|sculk|magma|ice$|moss|wart|mushroom|amethyst|glowstone|shroomlight|slime|honey|experience|raw_|ancient|root|kelp|target", "stone"],
  ].map(([r, s]) => [new RegExp(r), s]);

  /** The pattern as a function of pixel (x, y), y down from the top. */
  function pattern(kind, seed, top) {
    const rnd = (x, y, k = 0) => { let h = Math.imul(x + 31 * k + 7, 374761393) ^ Math.imul(y + 17 * k + 3, 668265263) ^ Math.imul(seed + k, 1274126177); h = Math.imul(h ^ h >>> 13, 1103515245); return ((h ^ h >>> 16) >>> 0) / 4294967296; };
    const blur = (x, y, w, h, k) => { // smooth patches w by h pixels in size, which repeat every 16
      const X = x / w, Y = y / h, i = Math.floor(X), j = Math.floor(Y), u = X - i, v = Y - j, nx = 16 / w, ny = 16 / h, at = (a, b) => rnd(a % nx, b % ny, k);
      return (at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v;
    };
    const shade = (n, spread = 1) => { const t = (n - .5) * spread; return t < -.3 ? 0 : t < -.11 ? 1 : t > .3 ? 4 : t > .11 ? 3 : 2; };
    const stone = (x, y) => shade(blur(x, y, 4, 2, 1) * .65 + rnd(x, y, 2) * .35);
    const faint = (x, y) => shade(blur(x, y, 4, 4, 1) * .5 + rnd(x, y, 2) * .5, .55);
    const edge = (x, y, n = 0, far = 15 - n) => x === far || y === far ? 0 : x === n || y === n ? 4 : 0;
    const onEdge = (x, y, n = 0, far = 15 - n) => (x === n || y === n || x === far || y === far) && x >= n && y >= n && x <= far && y <= far;
    const bricks = (w, h) => (x, y) => { const row = Math.floor(y / h), at = (x + row % 2 * w / 2) % w; return y % h === h - 1 || at === w - 1 ? 0 : y % h === 0 || at === 0 ? 3 : faint(x, y); };
    const tiles = n => (x, y) => x % n === n - 1 || y % n === n - 1 ? 0 : x % n === 0 || y % n === 0 ? 3 : faint(x, y);
    const rings = (x, y) => { const r = Math.max(Math.abs(x - 7.5), Math.abs(y - 7.5)) | 0; return r === 7 ? 0 : r % 2 ? 1 : 3; };
    const planks = (x, y) => { const row = y >> 2, joint = [3, 11, 6, 14][row]; return y % 4 === 3 || x === joint ? 0 : shade(blur(x, y, 8, 1, 1) * .7 + rnd(x, y, 2) * .3, .9); };
    return {
      stone, planks, soft: faint, plain: () => 2, bricks: bricks(16, 8), smallBricks: bricks(8, 4), tiles: tiles(8),
      weave: (x, y) => (x + y) % 4 === 0 ? 1 : (x - y + 16) % 4 === 1 ? 3 : 2,
      leaves: (x, y) => shade(rnd(x, y, 2) * .7 + blur(x, y, 2, 2, 1) * .3, 1.3),
      bark: top ? (x, y) => onEdge(x, y) ? 5 : rings(x, y) : (x, y) => shade(blur(x, y, 1, 8, 1), 1.1),
      stripped: top ? rings : (x, y) => shade(blur(x, y, 1, 8, 1), .6),
      pillar: top ? rings : (x, y) => y === 0 || y === 15 ? 3 : [0, 3, 2, 1][x % 4],
      layers: top ? faint : (x, y) => [3, 2, 2, 0, 3, 2, 1, 0][y % 8] || (rnd(x, y, 2) > .8 ? 1 : 0),
      chiseled: (x, y) => onEdge(x, y) ? edge(x, y) : onEdge(x, y, 3) ? 4 - edge(x, y, 3) : onEdge(x, y, 6) ? edge(x, y, 6) : faint(x, y),
      cut: (x, y) => onEdge(x, y) ? edge(x, y) : faint(x, y),
      machine: (x, y) => onEdge(x, y) ? edge(x, y) : onEdge(x, y, 2) ? 1 : (x === 4 || x === 11) && (y === 4 || y === 11) ? 4 : faint(x, y),
      metal: (x, y) => onEdge(x, y) ? edge(x, y) : y % 5 === 0 ? 1 : y % 5 === 1 ? 3 : 2,
      cobble: (x, y) => { // rounded stones, each around a point that is nudged off a grid
        let a = 99, b = 99, near = 0;
        for (let i = -1; i < 5; i++) for (let j = -1; j < 5; j++) {
          const p = i & 3, q = j & 3, d = Math.hypot(x - i * 4 - rnd(p, q, 3) * 4, y - j * 4 - rnd(p, q, 4) * 4);
          if (d < a) { b = a; a = d; near = rnd(p, q, 5); } else if (d < b) b = d;
        }
        return b - a < .9 ? 0 : near < .3 ? 1 : near > .7 ? 3 : 2;
      },
      glazed: (x, y) => { const u = Math.min(x, 15 - x), v = Math.min(y, 15 - y); return u === v ? 4 : (u + v) % 7 < 2 ? 5 : u > v ? 2 : 1; },
      ore: (x, y) => { // five lumps
        for (const [a, b] of [[3, 3], [10, 2], [6, 8], [12, 10], [3, 12]]) { const d = Math.abs(x - a) + Math.abs(y - b) * 1.2; if (d < 2.3 + rnd(a, b, 6) * .6) return y < b || x < a ? 7 : d > 1.5 ? 5 : 6; }
        return stone(x, y);
      },
      casing: (x, y) => onEdge(x, y) ? edge(x, y) : onEdge(x, y, 1) ? 2 : onEdge(x, y, 2) ? 0 : (x < 4 || x > 11) && (y < 4 || y > 11) ? 3 : x % 4 === 3 ? 5 : rnd(x, y >> 2, 2) > .6 ? 7 : 6,
    }[kind];
  }
  /** What a colour is painted with: 16 rows of pixels for the sides and for the top. */
  function skin(c, top, kind, seed, extra = []) {
    const face = (base, isTop) => { const f = pattern(kind, seed, isTop); return { tones: [dark(base, .3), dark(base, .14), base, light(base, .12), light(base, .26), ...extra], rows: [...Array(16)].map((_, y) => [...Array(16)].map((_, x) => f(x, y))) }; };
    return { side: face(c, false), top: face(top, true) };
  }
  let skins = {}; // {colour: skin}, for the icon being drawn. Boxes in other colours stay plain

  // ---- solid things: boxes in a 16-unit cube, listed back to front ----
  const px = (x, y, z) => `${(16 + (x - z) * .84).toFixed(1)} ${(17.2 + (x + z) * .44 - y * .88).toFixed(1)}`;
  const quad = (pts, c) => `<path fill="${c}" d="M${pts.map(p => px(...p)).join("L")}z"/>`;
  /** The part of a pattern from (u0, v0) to (u1, v1), on the plane that `matrix` describes. */
  function paint({ tones, rows }, u0, v0, u1, v1, matrix, shadow) {
    const d = {};
    for (let y = Math.floor(v0); y < v1; y++) {
      const row = rows[y & 15], a = Math.max(y, v0), h = Math.min(y + 1, v1) - a;
      for (let x = Math.floor(u0); x < u1;) {
        const k = row[x & 15]; let end = x + 1;
        while (end < u1 && row[end & 15] === k) end++;
        const from = Math.max(x, u0), w = Math.min(end, u1) - from;
        if (k !== 2) d[k] = (d[k] || "") + `M${from} ${a}h${w}v${h}h${-w}z`;
        x = end;
      }
    }
    return `<g transform="matrix(${matrix.map(n => +n.toFixed(2)).join(" ")})">${Object.entries(d).map(([k, p]) => `<path fill="${dark(tones[k], shadow)}" d="${p}"/>`).join("")}</g>`;
  }
  function box([x0, y0, z0, x1, y1, z1, c]) {
    const s = skins[c], up = s ? s.top.tones[2] : light(c, .12);
    let top = quad([[x0, y1, z0], [x1, y1, z0], [x1, y1, z1], [x0, y1, z1]], up), left = quad([[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], dark(c, .12)), right = quad([[x1, y0, z0], [x1, y0, z1], [x1, y1, z1], [x1, y1, z0]], dark(c, .34));
    if (s) {
      top += paint(s.top, x0, z0, x1, z1, [.84, .44, -.84, .44, 16, 17.2 - y1 * .88], 0);
      left += paint(s.side, x0, 16 - y1, x1, 16 - y0, [.84, .44, 0, .88, 16 - z1 * .84, 17.2 + z1 * .44 - 14.08], .12);
      right += paint(s.side, 16 - z1, 16 - y1, 16 - z0, 16 - y0, [.84, -.44, 0, .88, 16 + x1 * .84 - 13.44, 17.2 + x1 * .44 + 7.04 - 14.08], .34);
    }
    return top + left + right;
  }
  /** Rectangles drawn on the three faces you see: [across, up, width, height, colour]. */
  const onFaces = (marks, sides = "tfr") => marks.map(([u, v, w, h, c]) =>
    (sides.includes("t") ? quad([[u, 16, v], [u + w, 16, v], [u + w, 16, v + h], [u, 16, v + h]], light(c, .12)) : "") +
    (sides.includes("f") ? quad([[u, v, 16], [u + w, v, 16], [u + w, v + h, 16], [u, v + h, 16]], c) : "") +
    (sides.includes("r") ? quad([[16, v, u], [16, v, u + w], [16, v + h, u + w], [16, v + h, u]], dark(c, .28)) : "")).join("");
  const cube = c => box([0, 0, 0, 16, 16, 16, c]);
  const cog = (c, r) => { // a toothed wheel lying flat
    let d = ""; const n = 12;
    for (const [h, tone] of [[5, dark(c, .35)], [8, light(c, .15)]]) d += quad([...Array(n * 4)].map((_, i) => { const a = i / (n * 4) * 2 * Math.PI, q = i % 4 < 2 ? r : r * .78; return [8 + Math.cos(a) * q, h, 8 + Math.sin(a) * q]; }), tone);
    return box([6.5, 0, 6.5, 9.5, 5, 9.5, "#8e958c"]) + d + box([6.5, 8, 6.5, 9.5, 15, 9.5, "#8e958c"]);
  };
  const WOOD = "#b18a54", ALLOY = "#8e958c", BRASS = "#dba64c";
  const casing = (c, inner) => cube(c) + onFaces([[2.5, 2.5, 11, 11, inner || dark(c, .3)], [4, 4, 8, 8, inner ? light(inner, .1) : dark(c, .14)]]);

  const SOLID = [
    ["_slab$|_carpet$|pressure_plate|_panel$|depot$|daylight|cloth$", (c, id) => box([0, 0, 0, 16, /carpet|plate$|cloth/.test(id) ? 2 : /panel/.test(id) ? 4 : 8, 16, c])],
    ["_seat$", c => box([1, 0, 1, 15, 5, 15, "#8a6a3f"]) + box([0, 5, 0, 16, 8, 16, c])],
    ["_stairs$|_step$", c => box([0, 0, 0, 16, 8, 16, c]) + box([0, 8, 0, 16, 16, 8, c])],
    ["fence_gate$", c => box([0, 2, 7, 2, 15, 9, c]) + box([2, 4, 7, 14, 7, 9, c]) + box([2, 10, 7, 14, 13, 9, c]) + box([14, 2, 7, 16, 15, 9, c])],
    ["fence$|girder", c => box([6, 0, 0, 10, 16, 4, c]) + box([7, 5, 4, 9, 8, 12, c]) + box([7, 11, 4, 9, 14, 12, c]) + box([6, 0, 12, 10, 16, 16, c])],
    ["_wall$", c => box([5, 0, 0, 11, 13, 16, c]) + box([4, 0, 5, 12, 16, 11, c])],
    ["_pane$|_bars$|ladder$|scaffolding", c => box([0, 0, 7, 16, 16, 9, c]) + [3, 7, 11].map(x => quad([[x, 1, 9], [x + 1.6, 1, 9], [x + 1.6, 15, 9], [x, 15, 9]], dark(c, .35))).join("")],
    ["trapdoor$", c => box([0, 0, 0, 16, 3, 16, c]) + [3, 9].map(x => quad([[x, 3, 3], [x + 4, 3, 3], [x + 4, 3, 13], [x, 3, 13]], dark(c, .3))).join("")],
    ["_door$", c => box([3, 0, 6, 13, 16, 9, c]) + quad([[5, 9, 9], [11, 9, 9], [11, 14, 9], [5, 14, 9]], light(c, .55)) + quad([[11, 6, 9], [12, 6, 9], [12, 8, 9], [11, 8, 9]], dark(c, .6))],
    ["button$", c => box([4, 0, 5, 12, 4, 11, c])],
    ["sign$|placard|nameplate|_banner$|^painting|item_frame", c => box([7, 0, 7, 9, 8, 9, "#7b5a34"]) + box([0, 6, 7, 16, 16, 9, c])],
    ["_bed$", c => box([0, 3, 0, 16, 8, 16, c]) + box([0, 8, 0, 16, 9, 5, "#eceeee"])],
    ["bookshelf", () => cube(WOOD) + onFaces([[1.5, 2, 3, 5, "#b72c24"], [5, 2, 3, 5, "#3a51b0"], [9, 2, 5, 5, "#4fa23f"], [1.5, 9, 5, 5, "#dba64c"], [7.5, 9, 3, 5, "#8a4fae"], [11, 9, 3, 5, "#b72c24"]], "fr")],
    ["glass$|window$|lamp$|^ice$|froglight|(?<!o_)lantern$|beacon$|spawner|vault$", c => cube(mix(c, "#ffffff", .25)) + onFaces([[1.5, 1.5, 13, 13, light(c, .5)], [3, 9, 2, 4, "#ffffff"], [5.5, 11, 2, 2, "#ffffff"]])],
    ["grass_block|podzol|mycelium|nylium|dirt_path", (c, id) => { // soil, with a thin layer of something else on it
      const soil = /nylium/.test(id) ? "#6b2a2a" : "#866043", turf = /grass/.test(id) ? "#6f9f44" : (skins[c] || { top: { tones: [0, 0, c] } }).top.tones[2];
      skins = { [soil]: skin(soil, soil, "stone", 5), [turf]: skin(turf, turf, "leaves", 9) };
      return box([0, 0, 0, 16, 13, 16, soil]) + box([0, 13, 0, 16, 16, 16, turf]);
    }],
    ["large_cogwheel$", () => cog(WOOD, 8.5)], ["cogwheel$|auger_cog|flywheel", (c, id) => cog(/flywheel/.test(id) ? BRASS : WOOD, /flywheel/.test(id) ? 8.5 : 6.5)],
    ["water_wheel|tunnel_wheel|cutting_wheel|crushing_wheel", (c, id) => { const k = /water/.test(id) ? WOOD : "#6c7070"; return box([6, 6, 0, 10, 10, 2, ALLOY]) + box([1, 4, 2, 15, 12, 13, k]) + box([4, 1, 2, 12, 15, 13, k]) + box([2.5, 2.5, 2, 13.5, 13.5, 14, light(k, .1)]) + box([6, 6, 14, 10, 10, 17, ALLOY]); }],
    ["(^|:)shaft$|auger_shaft|extension_pole|bracket$|end_rod|lightning_rod|(^|:)chain$", c => box([6, 0, 6, 10, 16, 10, c])],
    ["fluid_pipe|valve$|chute$|nozzle", c => box([4, 0, 4, 12, 16, 12, c]) + box([3, 12, 3, 13, 15, 13, dark(c, .12)]) + box([3, 1, 3, 13, 4, 13, dark(c, .12)])],
    ["fluid_tank|item_vault|backtank", (c, id) => cube(c) + onFaces([[3, 3, 10, 10, /vault/.test(id) ? dark(c, .15) : "#a9d6ea"]], "fr")],
    ["mechanical_press$|mechanical_mixer$|deployer$|spout$|mechanical_drill$|mechanical_saw$", (c, id) => box([6, 0, 6, 10, 7, 10, "#c9cbcb"]) + box([4, 0, 4, 12, 3, 12, /spout/.test(id) ? "#c9714b" : "#6c7070"]) + box([0, 6, 0, 16, 16, 16, /spout/.test(id) ? "#c9714b" : ALLOY]) + quad([[3, 8, 16], [13, 8, 16], [13, 14, 16], [3, 14, 16]], "#5d6460") + quad([[16, 8, 3], [16, 8, 13], [16, 14, 13], [16, 14, 3]], "#474d4b")],
    ["basin|flower_pot|cauldron|hopper|composter", c => box([0, 0, 0, 16, 11, 16, c]) + quad([[2, 11, 2], [14, 11, 2], [14, 11, 14], [2, 11, 14]], dark(c, .55))],
    ["millstone", () => box([0, 0, 0, 16, 7, 16, ALLOY]) + box([1, 7, 1, 15, 14, 15, "#a4a6a3"]) + quad([[5, 14, 5], [11, 14, 5], [11, 14, 11], [5, 14, 11]], "#474d4b")],
    ["blaze_burner|brazier|campfire|adjustable_burner", (c, id) => box([1, 0, 1, 15, 8, 15, "#565a63"]) + (/empty/.test(id) ? "" : box([4, 8, 4, 12, 15, 12, /soul|rift/.test(id) ? "#8d55d6" : "#f2a02c"]))],
    ["encased_fan|steam_vent|cooling_vent", c => casing(c, "#474d4b") + onFaces([[7, 3, 2, 10, "#c9cbcb"], [3, 7, 10, 2, "#c9cbcb"]], "fr")],
    ["propeller", c => box([7, 0, 7, 9, 9, 9, ALLOY]) + quad([[0, 10, 6.5], [16, 10, 6.5], [16, 10, 9.5], [0, 10, 9.5]], c) + quad([[6.5, 10, 0], [9.5, 10, 0], [9.5, 10, 16], [6.5, 10, 16]], light(c, .2)) + box([6, 9, 6, 10, 12, 10, ALLOY])],
    ["portable_engine", c => box([0, 0, 0, 16, 10, 16, "#565a63"]) + box([2, 10, 2, 14, 16, 14, c]) + quad([[4, 2, 16], [12, 2, 16], [12, 7, 16], [4, 7, 16]], "#f2a02c")],
    ["steering_wheel|hand_crank|valve_handle|ship_compass", c => box([7, 0, 7, 9, 9, 9, ALLOY]) + [[0, 0, 16, 3], [0, 13, 16, 16], [0, 3, 3, 13], [13, 3, 16, 13], [3, 7, 13, 9], [7, 3, 9, 13]].map(([a, b, d, e]) => quad([[a, 10, b], [d, 10, b], [d, 10, e], [a, 10, e]], WOOD)).join("")],
    ["physics_assembler|contraption_controls", () => casing(ALLOY) + box([6, 16, 6, 10, 18, 10, "#565a63"]) + box([7, 17, 7, 9, 23, 9, WOOD])],
    ["_bearing$|piston$", c => cube(c) + box([0, 13, 0, 16, 16, 16, WOOD]) + box([5, 16, 5, 11, 18, 11, ALLOY])],
    ["symmetric_sail|sail$|sail_frame", c => box([0, 0, 6, 16, 16, 10, WOOD]) + quad([[1.5, 1.5, 10], [14.5, 1.5, 10], [14.5, 14.5, 10], [1.5, 14.5, 10]], c)],
    ["envelope", c => cube(c) + onFaces([[0, 0, 16, 1.2, dark(c, .2)], [0, 7.4, 16, 1.2, dark(c, .2)], [7.4, 0, 1.2, 16, dark(c, .2)]])],
    ["rift_drive", (c, id) => casing(BRASS, "#2a1b4a") + onFaces([[5, 5, 6, 6, /singularity/.test(id) ? "#f2e7ff" : "#9b5cf0"], ...[0, 1, 2].slice(0, /iii/.test(id) ? 3 : /ii/.test(id) ? 2 : /mk_i/.test(id) ? 1 : 0).map(i => [3.5 + i * 3.4, 1, 2, 1.3, "#ffffff"])])],
    ["casing$", cube], ["gearbox|gearshift|clutch|transmission|encased_shaft|encased_chain_drive|rotation_speed|adjustable_chain", c => cube(c) + onFaces([[5, 5, 6, 6, "#33363a"], [6.5, 6.5, 3, 3, "#a9afa8"]])],
    ["furnace$|smoker|dispenser|dropper|observer", c => cube(c) + quad([[4, 2, 16], [12, 2, 16], [12, 8, 16], [4, 8, 16]], "#26262b") + quad([[4, 10, 16], [12, 10, 16], [12, 13, 16], [4, 13, 16]], dark(c, .4))],
    ["crafting_table|crafter$|table$|loom|lectern", c => cube(c) + onFaces([[2, 2, 5, 5, dark(c, .35)], [9, 2, 5, 5, dark(c, .35)], [2, 9, 5, 5, dark(c, .35)], [9, 9, 5, 5, dark(c, .35)]], "t") + onFaces([[3, 4, 10, 7, dark(c, .25)]], "fr")],
    ["chest$|barrel$|toolbox|shulker_box", c => box([1, 0, 1, 15, 9, 15, c]) + box([1, 9, 1, 15, 14, 15, light(c, .1)]) + quad([[7, 7, 15], [9, 7, 15], [9, 11, 15], [7, 11, 15]], "#e9e9e9")],
    ["tnt$", () => cube("#c8362c") + onFaces([[0, 5.5, 16, 5, "#eceeee"]], "fr")],
    ["head$|skull$", c => box([3, 0, 3, 13, 10, 13, c]) + quad([[4.5, 4, 13], [7, 4, 13], [7, 6, 13], [4.5, 6, 13]], "#15181f") + quad([[9, 4, 13], [11.5, 4, 13], [11.5, 6, 13], [9, 6, 13]], "#15181f")],
    ["rail$|track$", () => box([2, 0, 0, 14, 1, 3, WOOD]) + box([2, 0, 6, 14, 1, 9, WOOD]) + box([2, 0, 12, 14, 1, 15, WOOD]) + box([3, 1, 0, 5, 3, 16, "#c9cbcb"]) + box([11, 1, 0, 13, 3, 16, "#c9cbcb"])],
    ["anvil", c => box([2, 0, 2, 14, 4, 14, c]) + box([5, 4, 5, 11, 9, 11, c]) + box([1, 9, 3, 15, 15, 13, c])],
    ["comparator|repeater|_link$|sensor$|receiver|gauge|meter$|inductor|accumulator|pulse_|contact|observer", c => box([0, 0, 0, 16, 3, 16, c]) + box([3, 3, 3, 6, 8, 6, "#b72c24"]) + box([10, 3, 10, 13, 8, 13, "#b72c24"])],
  ].map(([r, f]) => [new RegExp(r), f]);

  const cache = {};
  function svg(id) {
    if (id.startsWith("~")) { // a fluid
      const f = id.slice(1), c = /lava/.test(f) ? "#ee6b1f" : /rift/.test(f) ? "#8d55d6" : /honey/.test(f) ? "#f2a02c" : /milk/.test(f) ? "#f4f4f0" : /choc/.test(f) ? "#7d5231" : /tea/.test(f) ? "#c98a4f" : /levit/.test(f) ? "#a9d8c4" : /potion/.test(f) ? "#c0459b" : "#3f76e4";
      return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="96" height="96"><path fill="${dark(c, .5)}" d="M12 1C8 8 4 11 4 16a8 7.500 0 0 0 16 0c0-5-4-8-8-15z"/><path fill="${c}" d="M12 4c-3 5-6.500 8-6.500 12a6.500 6 0 0 0 13 0c0-4-3.500-7-6.500-12z"/><path fill="${light(c, .6)}" d="M8 15c0-2 1-3.500 2-5 .5 2-1 5 0 7-1 .5-2-.5-2-2z"/></svg>`;
    }
    const name = id.split(":").pop();
    const named = (COLOURS.find(([r]) => r.test(name)) || COLOURS.find(([r]) => r.test(id)) || [0, "#9a8f86"])[1];
    const block = /_block$|_ore$|_leaves$|casing$|_bearing$|burner$|_bricks$|_wall$|_stairs$|_slab$|_step$|_panel$|_button$|water_wheel|_pane$|envelope|_cauldron$|_table$|crafter$|powder_snow$|concrete|glazed_terracotta|_candle_cake|jack|_coral_block|hay_|_lamp$|_lantern$|_sensor$|_pipe$|_pot$|_shelf|_anvil$|_bars$|_ladder$|rift_core_|_smart_propeller|wooden_propeller|andesite_propeller|smart_propeller/.test(name);
    const flat = !block && FLAT.find(([r]) => r.test(name));
    if (flat) return pixels(S[flat[1]], /^(?!cherry).*(sapling|propagule|azalea|^bamboo$|pitcher_pod)/.test(name) ? "#5d9a3c" : named);
    const solid = SOLID.find(([r]) => r.test(name));
    // The game tints these grey textures green as it draws them.
    const tint = /^(oak|dark_oak|jungle|acacia|mangrove)_leaves/.test(name) ? "#4f8a30" : /^birch_leaves/.test(name) ? "#6f8f4a" : /^spruce_leaves/.test(name) ? "#4f7550" : 0;
    const [side, top = side] = tint ? [tint] : (api.colours[id] || "").split(" ").filter(Boolean).map(x => "#" + x);
    const kind = (PATTERNS.find(([r]) => r.test(name)) || [0, "machine"])[1];
    let c = side || named, cap = top || c, extra = [dark(named, .2), named, light(named, .35)];
    if (kind === "ore") c = cap = /deepslate/.test(name) ? "#505052" : /^nether_/.test(name) ? "#612626" : /debris/.test(name) ? c : "#7d7d7d";
    if (kind === "casing") { c = cap = named; extra = ["#4f3a22", "#745430", "#82613a"]; }
    if (/_(seat|toolbox)$/.test(name)) c = cap = named; // their first texture is the wooden part
    if (kind === "bark") extra = [dark(c, .1)];
    // Slabs, stairs and walls get the same pattern as the block they are cut from.
    const seed = [...name.replace(/s?_(slab|stairs|wall)$/, "").replace(/s$/, "")].reduce((h, x) => (h * 31 + x.charCodeAt(0)) >>> 0, 7);
    skins = { [c]: skin(c, cap, kind, seed, extra) };
    const body = solid ? solid[1](c, name) : cube(c);
    return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="1 1 30 32" width="96" height="96">${body}</svg>`;
  }
  const api = id => cache[id] ||= "data:image/svg+xml," + encodeURIComponent(svg(id));
  api.colours = {}; // from data.json
  return api;
})();
