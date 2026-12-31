// Test build only (tools/bds_test.py adds it): runs the shipped code on a real Bedrock server.
import { BlockPermutation, EnchantmentType, ItemStack, system, world } from "@minecraft/server";
import * as highlight from "./highlight.js";
import { exactItem, matches, makeQuery, parseList, queryForItem } from "./match.js";
import { center, doubleChestBox, MACHINES, STORAGE } from "./scan.js";
import { listNearby, rangeFor, search, searchText, whereIs } from "./search.js";
import * as settings from "./settings.js";

let bad = 0, good = 0;
const log = (m) => console.warn(`[SRTEST] ${m}`);
function check(name, ok, detail = "") {
  if (ok) good++; else bad++;
  if (!ok) log(`FAIL ${name} ${detail}`);
}
const sorted = (v) => JSON.stringify(v, (_k, o) => (o && typeof o === "object" && !Array.isArray(o) ? Object.fromEntries(Object.entries(o).sort()) : o));
const eq = (name, a, b) => check(name, sorted(a) === sorted(b), `got ${JSON.stringify(a)}, wanted ${JSON.stringify(b)}`);

async function tests(p) {
  const dim = p.dimension;
  const o = { x: Math.floor(p.location.x), y: Math.floor(p.location.y), z: Math.floor(p.location.z) };
  const at = (x, y, z) => ({ x: o.x + x, y: o.y + y, z: o.z + z });
  const place = (pos, id, states) => {
    dim.setBlockPermutation(pos, BlockPermutation.resolve(id, states));
    return dim.getBlock(pos);
  };
  const inv = (pos) => dim.getBlock(pos).getComponent("minecraft:inventory")?.container;
  const find = async (text, range = 16, similar = false) => { const r = await searchText(p, text, range, similar); await system.waitTicks(2); return r; };
  settings.setWorld({ cooldown: 0 });

  log(`player op=${settings.isOperator(p)} at ${JSON.stringify(o)}`);

  // --- names
  for (const id of [...STORAGE, ...MACHINES]) {
    let ok = true;
    try { BlockPermutation.resolve(id); } catch { ok = false; }
    check(`block exists ${id}`, ok);
  }
  for (const [t, id] of [["Oak Log", "oak_log"], ["diamonds", "diamond"], ["Torches", "torch"], ["steak", "cooked_beef"],
    ["block of diamond", "diamond_block"], ["Bottle o' Enchanting", "experience_bottle"], ["Hay Bale", "hay_block"], ["cobweb", "web"],
    ["terracotta", "hardened_clay"], ["lily pad", "waterlily"], ["jack o'lantern", "lit_pumpkin"], ["melon slice", "melon_slice"], ["oak planks", "oak_planks"]])
    eq(`name ${t}`, exactItem(t), `minecraft:${id}`);
  for (const old of ["wool", "log", "planks", "shulker box", "bed", "sword"]) log(`"${old}" -> ${exactItem(old)}`);
  eq("nonsense name", exactItem("sword of doom!!"), undefined);
  const list = parseList("diamond, 64 oak planks, #logs, a,b,c,d,e,f,g");
  eq("list length", [list.queries.length, list.dropped], [9, 1]);
  eq("list amount", [list.queries[1].want, list.queries[1].id], [64, "minecraft:oak_planks"]);
  eq("list tag", list.queries[2].tag, "minecraft:logs");
  eq("directions", [whereIs({ x: 0, y: 0, z: 0 }, { x: 0, y: 0, z: -5 }), whereIs({ x: 0, y: 0, z: 0 }, { x: 5, y: 3, z: 0 }),
    whereIs({ x: 0, y: 0, z: 0 }, { x: -4, y: 0, z: 4 })], ["5 blocks north", "5 blocks east, 3 up", "6 blocks south-west"]);

  // --- containers
  const chest = (x, z, f = "north", id = "minecraft:chest") => place(at(x, 0, z), id, { "minecraft:cardinal_direction": f });
  chest(3, 3);
  inv(at(3, 0, 3)).setItem(0, new ItemStack("minecraft:diamond", 5));
  inv(at(3, 0, 3)).setItem(5, new ItemStack("minecraft:diamond_sword"));
  let r = await find("diamond");
  eq("single chest", [r.totals, r.hits.length, r.stats.containers], [[5], 1, 1]);
  eq("chest box", r.hits[0].box, { min: at(3, 0, 3), max: at(4, 1, 4) });
  r = await find("diamond", 16, true);
  eq("similar names", r.totals, [6]);

  // --- four double chests in a row
  for (let x = 0; x < 4; x++) chest(x, 6);
  await system.waitTicks(5);
  const sizes = [0, 1, 2, 3].map((x) => inv(at(x, 0, 6)).size);
  log(`row of 4 chests: sizes ${sizes}`);
  inv(at(0, 0, 6)).setItem(0, new ItemStack("minecraft:emerald", 10));
  const mirrored = [0, 1, 2, 3].map((x) => inv(at(x, 0, 6)).getItem(0)?.amount ?? 0);
  log(`items seen from each half: ${mirrored}`);
  r = await find("emerald");
  eq("double chest counted once", [r.totals, r.hits.length], [[10], 1]);
  if (sizes.every((s) => s === 54)) for (let x = 0; x < 4; x++) {
    const partner = mirrored[x] > 0 ? "A" : "B";
    const b = doubleChestBox(dim.getBlock(at(x, 0, 6)));
    eq(`partner of ${x} (${partner})`, b.min.x - o.x, x < 2 ? 0 : 2);
  }
  // the same, facing east
  for (let z = 8; z < 10; z++) chest(6, z, "east");
  await system.waitTicks(5);
  log(`east pair sizes ${[8, 9].map((z) => inv(at(6, 0, z)).size)}`);
  inv(at(6, 0, 9)).setItem(0, new ItemStack("minecraft:apple", 7));
  r = await find("apple");
  eq("east double chest", [r.totals, r.hits.length, r.hits[0]?.box], [[7], 1, { min: at(6, 0, 8), max: at(7, 1, 10) }]);

  // --- every container type
  let i = 0;
  for (const id of [...STORAGE, ...MACHINES]) {
    const pos = at(-14 + (i % 14) * 2, 3 + Math.floor(i / 14) * 2, -4);
    i++;
    place(pos, id);
    const c = inv(pos);
    check(`${id} can be read`, !!c);
    c?.setItem(0, new ItemStack("minecraft:gold_ingot", 2));
  }
  await system.waitTicks(3);
  r = await find("gold ingot", 24);
  eq("all container types", [r.totals[0], r.hits.length], [2 * i, i]);
  settings.setWorld({ cooldown: 0, machines: false });
  r = await find("gold ingot", 24);
  eq("machines off", r.hits.length, STORAGE.length);
  settings.setWorld({ cooldown: 0 });

  // --- special items
  const c = inv(at(3, 0, 3));
  const named = new ItemStack("minecraft:stick"); named.nameTag = "§bWand of Doom"; c.setItem(1, named);
  const book = new ItemStack("minecraft:enchanted_book");
  try { book.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType("mending"), level: 1 }); } catch (e) { log(`book: ${e}`); }
  c.setItem(2, book);
  c.setItem(3, new ItemStack("minecraft:oak_log", 12));
  const bundle = new ItemStack("minecraft:bundle");
  try { bundle.getComponent("minecraft:inventory").container.addItem(new ItemStack("minecraft:amethyst_shard", 4)); } catch (e) { log(`bundle: ${e}`); }
  c.setItem(4, bundle);
  eq("renamed item", (await find("wand of doom")).totals, [1]);
  eq("enchantment", (await find("mending")).totals, [1]);
  eq("tag", (await find("#logs")).totals, [12]);
  eq("inside a bundle", (await find("amethyst shard")).totals, [4]);
  eq("list search", (await find("diamond, 64 oak logs, emerald")).totals, [5, 12, 10]);
  r = await find("no such thing");
  eq("nothing found", [r.totals, r.hits.length], [[0], 0]);

  // shulker box item: what can a script see inside?
  const boxPos = at(-5, 0, 5);
  place(boxPos, "minecraft:undyed_shulker_box");
  inv(boxPos).setItem(0, new ItemStack("minecraft:nether_star", 3));
  dim.runCommand(`setblock ${boxPos.x} ${boxPos.y} ${boxPos.z} air destroy`);
  await system.waitTicks(5);
  const drop = dim.getEntities({ type: "minecraft:item", location: boxPos, maxDistance: 5 })[0];
  const boxItem = drop?.getComponent("minecraft:item")?.itemStack;
  log(`shulker item ${boxItem?.typeId}, inventory component: ${!!boxItem?.getComponent("minecraft:inventory")}`);
  const star = inv(at(3, 0, 3));
  star.setItem(10, boxItem);
  const lit = (it) => { const k = it?.getComponent("minecraft:inventory")?.container; return k ? `${k.size} slots, first ${k.getItem(0)?.typeId}` : "none"; };
  log(`box item: ground ${lit(drop.getComponent("minecraft:item").itemStack)}; saved stack ${lit(boxItem)}; in chest ${lit(star.getItem(10))}`);
  r = await find("nether star");
  log(`nether star: ${r.totals} in ${r.hits.map((h) => h.kind)}`);
  if (lit(boxItem) === "none") log("this version doesn't let scripts see inside shulker box items");
  else eq("inside shulker box items", [r.totals[0], r.hits.map((h) => h.kind).sort()], [6, ["block", "ground"]]);
  star.setItem(10, undefined);
  r = await find("shulker box");
  dim.spawnItem(new ItemStack("minecraft:undyed_shulker_box"), at(-5, 1, 8));
  r = await find("shulker box");
  check("shulker box on the ground", r.hits.some((h) => h.kind === "ground"));
  settings.setWorld({ cooldown: 0, ground: false });
  r = await find("shulker box");
  check("ground off", !r.hits.some((h) => h.kind === "ground"));
  settings.setWorld({ cooldown: 0 });

  // --- entities, ender chest, own items
  for (const id of ["chest_minecart", "hopper_minecart", "chest_boat"]) {
    const e = dim.spawnEntity(`minecraft:${id}`, at(-3, 0, -2));
    await system.waitTicks(2);
    const ec = e.getComponent("minecraft:inventory")?.container;
    check(`${id} can be read`, !!ec);
    ec?.setItem(0, new ItemStack("minecraft:lapis_lazuli", 1));
  }
  r = await find("lapis");
  eq("minecarts and boats", r.hits.filter((h) => h.kind === "entity").length, 3);
  p.getComponent("minecraft:ender_inventory")?.container.setItem(0, new ItemStack("minecraft:diamond", 9));
  p.getComponent("minecraft:inventory").container.setItem(3, new ItemStack("minecraft:diamond", 2));
  r = await find("diamond");
  eq("own and ender chest", [r.carried, r.ender], [[2], [9]]);
  const potion = c.getItem(0);
  eq("item I carry", (await search(p, [queryForItem(potion)])).totals, [5]);
  const nearby = await listNearby(p);
  check("nearby list", nearby.length >= 8 && nearby[0].total >= nearby[1].total, `${nearby.length}`);

  // --- markers
  settings.setPlayer(p, { seconds: 5 });
  await find("diamond");
  const shapes = world.primitiveShapesManager;
  log(`label limit ${shapes.maxShapes}`);
  await system.waitTicks(30);
  check("marker showing", highlight.clear(p.id) === true);
  check("marker gone", highlight.clear(p.id) === false);
  await find("diamond");
  await system.waitTicks(115);
  check("marker ends by itself", highlight.clear(p.id) === false);

  // --- settings
  settings.setPlayer(p, {});
  eq("defaults", settings.getPlayer(p), { range: 16, seconds: 20, color: "green", outline: true, labels: true, sound: true });
  p.setDynamicProperty("sr:look", "{broken");
  eq("broken settings", settings.getPlayer(p).range, 16);
  p.setDynamicProperty("sr:look", JSON.stringify({ range: "far", color: "sky" }));
  eq("one bad value", [settings.getPlayer(p).range, settings.getPlayer(p).color], [16, "sky"]);
  settings.setPlayer(p, {});
  eq("range limit", rangeFor(p, 500), 32);
  eq("favorites", [settings.toggleFavorite(p, "Diamond"), settings.getFavorites(p), settings.toggleFavorite(p, "diamond"), settings.getFavorites(p)],
    ["added", ["Diamond"], "removed", []]);
  check("recent", settings.getRecent(p)[0] === "diamond");

  // --- rules for players who aren't operators
  p.commandPermissionLevel = 0;
  if (!settings.isOperator(p)) {
    settings.setWorld({ opsOnly: true });
    eq("operators only", await searchText(p, "diamond"), undefined);
    settings.setWorld({ cooldown: 30 });
    await system.waitTicks(2);
    await searchText(p, "diamond");
    eq("cooldown", await searchText(p, "diamond"), undefined);
  } else log("player counts as operator, skipped the operator checks");
  settings.setWorld({ cooldown: 0 });

  // --- commands, as the player
  for (const cmd of ["find diamond", "find minecraft:diamond 20", "findname \"oak log\" 12", "stashradar:find diamond"]) {
    let n = -1;
    settings.setPlayer(p, {});
    highlight.clear(p.id);
    try { n = p.runCommand(cmd).successCount; } catch (e) { log(`${cmd}: ${e}`); }
    await system.waitTicks(20);
    eq(`/${cmd}`, [n, highlight.clear(p.id)], [1, true]);
  }

  // --- the radar item: sneak + use repeats the last search
  highlight.clear(p.id);
  dim.runCommand("scriptevent sr:use x");
  await system.waitTicks(20);
  check("radar item", highlight.clear(p.id));

  // --- speed: a full double chest wall at the longest range
  settings.setWorld({ cooldown: 0, maxRange: 64 });
  for (let x = 0; x < 16; x++) for (let y = 0; y < 8; y++) {
    const pos = at(-8 + x, 10 + y, 10);
    place(pos, "minecraft:barrel");
    const b = inv(pos);
    for (let s = 0; s < 27; s++) b.setItem(s, new ItemStack("minecraft:cobblestone", 64));
  }
  const t0 = Date.now(), k0 = system.currentTick;
  r = await find("cobblestone", 64);
  log(`128 full barrels, range 64: ${Date.now() - t0} ms, ${system.currentTick - k0} ticks`);
  eq("big search", r.totals, [128 * 27 * 64]);
  await system.waitTicks(40);

  // --- break a marked chest
  dim.setBlockType(at(3, 0, 3), "minecraft:air");
  await system.waitTicks(30);
  eq("broken chest: item now on the ground", (await find("diamond")).hits.map((h) => h.kind), ["ground"]);
}

system.runTimeout(async () => {
  try {
    let p;
    for (let n = 0; n < 30 && !(p = world.getAllPlayers()[0] ?? world.getDimension("overworld").getEntities({ type: "minecraft:player" })[0]); n++) await system.waitTicks(10);
    if (!p) throw new Error("no player joined");
    await system.waitTicks(40);
    await tests(p);
  } catch (e) {
    bad++;
    log(`FAIL crashed: ${e}\n${e?.stack}`);
  }
  log(`DONE good=${good} bad=${bad}`);
}, 40);
