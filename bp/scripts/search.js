// Runs a search for one player and tells them what was found.
import { system, world } from "@minecraft/server";
import { matches, nameOf, parseList, prettyId } from "./match.js";
import { center, distance, scan } from "./scan.js";
import * as highlight from "./highlight.js";
import { addRecent, colorOf, getPlayer, getWorld, isOperator } from "./settings.js";

const busy = new Set();
const lastSearch = new Map(); // player id -> tick
const LISTED = 3;

export const say = (player, parts) => player.sendMessage([{ text: "§2[§aStash Radar§2]§r " }, ...[parts].flat()]
  .map((p) => (typeof p === "string" ? { text: p } : p)));

const DIRS = ["south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"];

/** "6 blocks north-east, 3 up" */
export function whereIs(from, to) {
  const dx = to.x - from.x;
  const dy = Math.round(to.y - from.y);
  const dz = to.z - from.z;
  const flat = Math.round(Math.hypot(dx, dz));
  const parts = [];
  if (flat > 0) {
    const dir = DIRS[Math.round(Math.atan2(-dx, dz) / (Math.PI / 4) + 8) % 8];
    parts.push(`${flat} ${flat === 1 ? "block" : "blocks"} ${dir}`);
  }
  if (Math.abs(dy) > 1) parts.push(`${Math.abs(dy)} ${dy > 0 ? "up" : "down"}`);
  return parts.join(", ") || "right next to you";
}

/** Why this player can't search right now, or undefined. Starts the cooldown when they can. */
function refusal(player, rules) {
  if (rules.opsOnly && !isOperator(player)) return "§cOnly operators can use Stash Radar in this world.";
  if (busy.has(player.id)) return "§eStill looking, one moment.";
  if (!isOperator(player)) {
    const wait = Math.ceil(rules.cooldown - (system.currentTick - (lastSearch.get(player.id) ?? -1e9)) / 20);
    if (wait > 0) return `§eWait ${wait} more second${wait === 1 ? "" : "s"}.`;
  }
  lastSearch.set(player.id, system.currentTick);
  return undefined;
}

export function rangeFor(player, asked) {
  const max = getWorld().maxRange;
  return Math.max(1, Math.min(max, Math.round(asked ?? getPlayer(player).range)));
}

function runScan(player, range, onItem) {
  const rules = getWorld();
  const origin = player.location;
  const dimension = player.dimension;
  busy.add(player.id);
  return new Promise((resolve) => {
    system.runJob((function* () {
      let stats;
      try {
        stats = yield* scan(dimension, origin, range, rules, onItem);
      } catch (e) {
        console.warn(`Stash Radar: search stopped: ${e}`);
      } finally {
        busy.delete(player.id);
      }
      resolve(stats && player.isValid ? { stats, origin } : undefined);
    })());
  });
}

function countIn(container, queries) {
  const counts = queries.map(() => 0);
  for (let i = 0; container && i < container.size; i++) {
    const item = container.getItem(i);
    if (item) queries.forEach((q, n) => { if (matches(item, q)) counts[n] += item.amount; });
  }
  return counts;
}

function own(player, component, queries) {
  try {
    return countIn(player.getComponent(component)?.container, queries);
  } catch {
    return queries.map(() => 0);
  }
}

/** Searches for these queries. Resolves to the result, or undefined if it couldn't run. */
export async function search(player, queries, askedRange) {
  const no = refusal(player, getWorld());
  if (no) {
    say(player, no);
    return undefined;
  }
  const range = rangeFor(player, askedRange);
  if (askedRange && askedRange > range) say(player, `§eThe farthest you can search in this world is ${range} blocks.`);

  const places = new Map();
  const totals = queries.map(() => 0);
  const names = queries.map((q) => q.show);
  const kinds = queries.map(() => new Set());
  const done = await runScan(player, range, (place, item) => {
    queries.forEach((q, n) => {
      if (!matches(item, q)) return;
      totals[n] += item.amount;
      kinds[n].add(item.nameTag ?? item.typeId);
      names[n] ??= nameOf(item);
      let hit = places.get(place);
      if (!hit) places.set(place, hit = { ...place, total: 0, name: nameOf(item), counted: undefined });
      if (hit.counted !== item) hit.total += item.amount; // one stack can match two searches
      hit.counted = item;
    });
  });
  if (!done) return undefined;

  const hits = [...places.values()];
  for (const h of hits) h.dist = distance(center(h.box), done.origin);
  hits.sort((a, b) => a.dist - b.dist);
  const result = {
    hits, totals, range, stats: done.stats, origin: done.origin,
    names: queries.map((q, n) => (kinds[n].size === 1 ? names[n] : q.show ?? { text: q.label })),
    carried: own(player, "minecraft:inventory", queries),
    ender: own(player, "minecraft:ender_inventory", queries)
  };
  report(player, queries, result);
  return result;
}

function report(player, queries, r) {
  const look = getPlayer(player);
  const color = colorOf(look).chat;
  const containers = r.hits.filter((h) => h.kind !== "ground").length;
  const ground = r.hits.length - containers;

  if (queries.length === 1) {
    const extra = [];
    if (r.carried[0]) extra.push(`you carry ${r.carried[0]}`);
    if (r.ender[0]) extra.push(`${r.ender[0]} in your ender chest`);
    if (!r.hits.length) {
      say(player, ["§eNo ", r.names[0], `§e found within ${r.range} blocks (${r.stats.containers} containers checked).`]);
    } else {
      const spots = [];
      if (containers) spots.push(`${containers} container${containers === 1 ? "" : "s"}`);
      if (ground) spots.push(`${ground} spot${ground === 1 ? "" : "s"} on the ground`);
      say(player, [`${color}${r.totals[0]}x §r`, r.names[0], `§r in ${spots.join(" and ")}.`]);
    }
    if (extra.length) say(player, `§7Also: ${extra.join(", ")}.`);
  } else {
    say(player, `Your list, within ${r.range} blocks:`);
  }
  queries.forEach((q, n) => {
    if (queries.length === 1 && !q.want) return;
    const have = r.totals[n] + r.carried[n] + r.ender[n];
    const missing = q.want ? Math.max(0, q.want - have) : 0;
    const state = !q.want ? "" : missing ? `, §c${missing} of ${q.want} missing` : `, §ayou have all ${q.want}`;
    const mine = r.carried[n] + r.ender[n];
    player.sendMessage([{ text: `§8- ${r.totals[n] ? color : "§c"}${r.totals[n]}x §r` }, r.names[n],
      { text: `§7 nearby${mine ? `, ${mine} on you` : ""}${state}` }]);
  });
  for (const h of r.hits.slice(0, LISTED)) {
    const p = h.pos ?? h.entity?.location ?? center(h.box);
    const place = h.kind === "ground" ? "On the ground" : prettyId(h.typeId).replace("Undyed ", "");
    player.sendMessage({ text: `§8- §f${place}§7 at ${Math.floor(p.x)} ${Math.floor(p.y)} ${Math.floor(p.z)} (${whereIs(r.origin, center(h.box))})` });
  }
  if (r.hits.length > LISTED) player.sendMessage({ text: `§8- §7and ${r.hits.length - LISTED} more, marked in the world` });
  if (r.stats.unloaded) player.sendMessage({ text: "§7Some of that area isn't loaded, so it wasn't searched." });

  if (r.hits.length) highlight.show(player, r.hits, look);
  else highlight.clear(player.id);
  if (look.sound) player.playSound(r.hits.length ? "random.orb" : "note.bass", { volume: 0.6 });
}

/** Searches for text the player typed. */
export async function searchText(player, text, range, similar = false) {
  const { queries, dropped } = parseList(text, similar);
  if (!queries.length) {
    say(player, "§eType an item to look for, like §fdiamond§e.");
    return undefined;
  }
  if (dropped) say(player, "§eA list can have up to 9 items, so the rest was left out.");
  addRecent(player, text.trim().slice(0, 200));
  return search(player, queries, range);
}

/** Everything stored nearby: [{ item, total }], biggest pile first. */
export async function listNearby(player) {
  const no = refusal(player, getWorld());
  if (no) {
    say(player, no);
    return undefined;
  }
  const all = new Map();
  const done = await runScan(player, rangeFor(player), (_place, item) => {
    const key = `${item.typeId}|${item.localizationKey}`;
    const entry = all.get(key);
    if (entry) entry.total += item.amount;
    else all.set(key, { item, total: item.amount });
  });
  // Picking from the list is the same search going on, so it doesn't wait again.
  lastSearch.delete(player.id);
  return done && [...all.values()].sort((a, b) => b.total - a.total);
}

export function forget(playerId) {
  busy.delete(playerId);
  lastSearch.delete(playerId);
}

export function start() {
  world.afterEvents.playerLeave.subscribe((ev) => forget(ev.playerId));
}
