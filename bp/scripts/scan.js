// Looks through every container near a player. Only reads, never changes anything,
// and only in chunks that are already loaded.
import { BlockVolume } from "@minecraft/server";

const COLORS = ["white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan",
  "purple", "blue", "brown", "green", "red", "black"];
const COPPER = ["", "exposed_", "weathered_", "oxidized_"].flatMap((s) => [`${s}copper_chest`, `waxed_${s}copper_chest`]);

const mc = (names) => names.map((n) => `minecraft:${n}`);
export const STORAGE = mc(["chest", "trapped_chest", "barrel", "undyed_shulker_box",
  ...COLORS.map((c) => `${c}_shulker_box`), ...COPPER]);
export const MACHINES = mc(["hopper", "dropper", "dispenser"]);
const CARRIERS = new Set(mc(["chest_minecart", "hopper_minecart", "chest_boat", "donkey", "mule", "llama", "trader_llama"]));
const DOUBLE = 54;

function family(typeId) {
  return typeId.includes("copper_chest") ? "copper" : typeId;
}

// The direction a double chest's other half can be in.
function sideways(block) {
  const states = block.permutation.getAllStates();
  const facing = states["minecraft:cardinal_direction"] ?? states["facing_direction"];
  return facing === "north" || facing === "south" || facing === 2 || facing === 3 ? { x: 1, z: 0 } : { x: 0, z: 1 };
}

function safeBlock(dim, pos) {
  try {
    return dim.getBlock(pos);
  } catch {
    return undefined;
  }
}

function containerOf(block) {
  try {
    return block.getComponent("minecraft:inventory")?.container;
  } catch {
    return undefined;
  }
}

/**
 * Both halves of a double chest show the same 54 slots. Double chests in a row always
 * pair up from the start of the row, so counting along the row finds the right partner.
 */
export function doubleChestBox(block) {
  const dir = sideways(block);
  const same = (b) => !!b && family(b.typeId) === family(block.typeId) && containerOf(b)?.size === DOUBLE &&
    sideways(b).x === dir.x;
  const at = (n) => safeBlock(block.dimension, { x: block.x + dir.x * n, y: block.y, z: block.z + dir.z * n });
  let before = 0;
  while (before < 128 && same(at(-before - 1))) before++;
  const start = before % 2 === 0 ? 0 : -1;
  const min = { x: block.x + dir.x * start, y: block.y, z: block.z + dir.z * start };
  return { min, max: { x: min.x + 1 + dir.x, y: min.y + 1, z: min.z + 1 + dir.z } };
}

function* visitItem(item, depth, visit) {
  visit(item, depth);
  if (depth >= 2) return;
  let inner;
  try {
    inner = item.getComponent("minecraft:inventory")?.container; // shulker boxes and bundles
  } catch { /* nothing inside */ }
  if (inner) yield* visitItems(inner, depth + 1, visit);
}

function* visitItems(container, depth, visit) {
  for (let i = 0; i < container.size; i++) {
    let item;
    try {
      item = container.getItem(i);
    } catch {
      return; // the container was broken while we looked
    }
    if (item) yield* visitItem(item, depth, visit);
  }
}

export function center(box) {
  return { x: (box.min.x + box.max.x) / 2, y: (box.min.y + box.max.y) / 2, z: (box.min.z + box.max.z) / 2 };
}

export function distance(a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z);
}

function entityBox(e) {
  const l = e.location;
  const r = e.typeId === "minecraft:item" ? 0.25 : 0.6;
  return { min: { x: l.x - r, y: l.y, z: l.z - r }, max: { x: l.x + r, y: l.y + 2 * r, z: l.z + r } };
}

/**
 * Generator (run it with system.runJob). Calls onItem(place, item, depth) for every stack.
 * A place is { box, kind: "block" | "entity" | "ground", typeId, entity? }.
 */
export function* scan(dimension, origin, range, options, onItem) {
  const stats = { containers: 0, unloaded: false };
  const { min: low, max: high } = dimension.heightRange;
  const from = { x: Math.floor(origin.x) - range, y: Math.max(low, Math.floor(origin.y) - range), z: Math.floor(origin.z) - range };
  const to = { x: Math.floor(origin.x) + range, y: Math.min(high - 1, Math.floor(origin.y) + range), z: Math.floor(origin.z) + range };
  const includeTypes = options.machines ? [...STORAGE, ...MACHINES] : STORAGE;
  const seen = new Set();

  if (from.y <= to.y) {
    for (let cx = from.x >> 4; cx <= to.x >> 4; cx++) {
      for (let cz = from.z >> 4; cz <= to.z >> 4; cz++) {
        const a = { x: Math.max(from.x, cx * 16), y: from.y, z: Math.max(from.z, cz * 16) };
        const b = { x: Math.min(to.x, cx * 16 + 15), y: to.y, z: Math.min(to.z, cz * 16 + 15) };
        if (!dimension.isChunkLoaded(a)) {
          stats.unloaded = true;
          continue;
        }
        let found = [];
        try {
          found = [...dimension.getBlocks(new BlockVolume(a, b), { includeTypes }, true).getBlockLocationIterator()];
        } catch {
          stats.unloaded = true;
        }
        yield;
        for (const pos of found) {
          const block = safeBlock(dimension, pos);
          const container = block && containerOf(block);
          if (!container) continue;
          let box = { min: { ...pos }, max: { x: pos.x + 1, y: pos.y + 1, z: pos.z + 1 } };
          if (container.size === DOUBLE) box = doubleChestBox(block);
          const key = `${box.min.x},${box.min.y},${box.min.z}`;
          if (seen.has(key) || distance(center(box), origin) > range + 1) continue;
          seen.add(key);
          stats.containers++;
          const place = { box, kind: "block", typeId: block.typeId, pos: { ...pos } };
          yield* visitItems(container, 0, (item, depth) => onItem(place, item, depth));
          yield;
        }
      }
    }
  }

  let entities = [];
  try {
    entities = dimension.getEntities({ location: origin, maxDistance: range });
  } catch { /* nothing loaded here */ }
  for (const e of entities) {
    if (!e.isValid) continue;
    if (e.typeId === "minecraft:item") {
      if (!options.ground) continue;
      const item = e.getComponent("minecraft:item")?.itemStack;
      const place = { box: entityBox(e), kind: "ground", typeId: e.typeId, entity: e };
      if (item) yield* visitItem(item, 0, (it, depth) => onItem(place, it, depth));
    } else if (CARRIERS.has(e.typeId)) {
      const container = e.getComponent("minecraft:inventory")?.container;
      if (!container) continue;
      stats.containers++;
      const place = { box: entityBox(e), kind: "entity", typeId: e.typeId, entity: e };
      yield* visitItems(container, 0, (item, depth) => onItem(place, item, depth));
      yield;
    }
  }
  return stats;
}

export { entityBox };
