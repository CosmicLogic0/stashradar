// Turns what a player types into a search, and checks items against it.
import { ItemStack, ItemTypes } from "@minecraft/server";

export const MAX_LIST = 9;

// Names players see in the game that differ from Bedrock's item ids.
const ALIASES = {
  steak: "cooked_beef", raw_beef: "beef", raw_chicken: "chicken", raw_porkchop: "porkchop", raw_mutton: "mutton",
  raw_rabbit: "rabbit", raw_cod: "cod", raw_salmon: "salmon", redstone_dust: "redstone", nether_quartz: "quartz",
  lapis: "lapis_lazuli", bottle_o_enchanting: "experience_bottle", slimeball: "slime_ball", eye_of_ender: "ender_eye",
  jack_olantern: "lit_pumpkin", jack_o_lantern: "lit_pumpkin", hay_bale: "hay_block", lily_pad: "waterlily", cobweb: "web", bricks: "brick_block",
  nether_bricks: "nether_brick", nether_brick_block: "nether_brick", terracotta: "hardened_clay", note_block: "noteblock",
  powered_rail: "golden_rail", dragons_breath: "dragon_breath", melon: "melon_block", glistering_melon: "glistering_melon_slice",
  dead_bush: "deadbush", snow_block: "snow", spawner: "mob_spawner", book_and_quill: "writable_book", gunpowder: "gunpowder",
  totem: "totem_of_undying", ender_pearls: "ender_pearl", gapple: "golden_apple", god_apple: "enchanted_golden_apple",
  notch_apple: "enchanted_golden_apple", firework: "firework_rocket", fireworks: "firework_rocket", exp_bottle: "experience_bottle",
  magma_block: "magma", slime_block: "slime", end_stone_bricks: "end_bricks", stone_brick: "stone_bricks",
  oak_door: "wooden_door", oak_button: "wooden_button", oak_pressure_plate: "wooden_pressure_plate", oak_trapdoor: "trapdoor",
  oak_fence_gate: "fence_gate", map: "filled_map"
};

/** "Oak Log" and "minecraft:oak_log" both become "oak_log". */
export function normalize(text) {
  return text.toLowerCase().replace(/§./g, "").replace(/^minecraft:/, "").replace(/['’]/g, "")
    .trim().replace(/[\s_-]+/g, "_");
}

function knownId(name) {
  const id = name.includes(":") ? name : `minecraft:${name}`;
  if (!/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(id)) return undefined;
  try {
    // Old group names such as "wool" are still accepted by the game but no item has them:
    // those are searched as part of a name instead.
    return ItemTypes.get(id) && new ItemStack(id).typeId === id ? id : undefined;
  } catch {
    return undefined;
  }
}

function singulars(name) {
  const out = [];
  if (name.endsWith("ies")) out.push(`${name.slice(0, -3)}y`);
  if (name.endsWith("es")) out.push(name.slice(0, -2));
  if (name.endsWith("s")) out.push(name.slice(0, -1));
  return out;
}

/** The exact item a player means, or undefined. */
export function exactItem(text) {
  const name = normalize(text);
  if (!name) return undefined;
  const tries = [name, ...singulars(name)];
  const blockOf = /^blocks?_of_(.+)$/.exec(name);
  if (blockOf) tries.push(`${blockOf[1]}_block`);
  for (const t of tries) {
    const id = (ALIASES[t] && knownId(ALIASES[t])) || knownId(t);
    if (id) return id;
  }
  return undefined;
}

/**
 * One search. kind "id" = exactly this item, "tag" = an item group,
 * "text" = part of a name, renamed item, enchantment or potion.
 */
export function makeQuery(raw, similar = false) {
  let text = raw.trim();
  let want;
  const amount = /^(\d{1,6})\s*x?\s+(.+)$/i.exec(text);
  if (amount) {
    want = Number(amount[1]) || undefined;
    text = amount[2].trim();
  }
  if (!text) return undefined;
  if (text.startsWith("#")) {
    const tag = text.slice(1).trim().toLowerCase().replace(/\s+/g, "_");
    if (!tag) return undefined;
    return { kind: "tag", tag: tag.includes(":") ? tag : `minecraft:${tag}`, label: `#${tag}`, want };
  }
  const id = similar ? undefined : exactItem(text);
  if (id) return { kind: "id", id, name: text.toLowerCase(), label: prettyId(id), want };
  const norm = normalize(text);
  if (!norm) return undefined;
  return { kind: "text", text: norm, words: [norm, ...singulars(norm)], label: `"${text}"`, want };
}

/** "diamond, 64 oak planks, #logs" becomes up to nine searches. */
export function parseList(raw, similar = false) {
  const parts = raw.split(/[,;\n]/).map((p) => p.trim()).filter(Boolean);
  const queries = [];
  for (const part of parts.slice(0, MAX_LIST)) {
    const q = makeQuery(part, similar);
    if (q) queries.push(q);
  }
  return { queries, dropped: Math.max(0, parts.length - MAX_LIST) };
}

/** Exactly the kind of item in this stack (a Potion of Healing, not every potion). */
export function queryForItem(item) {
  const loc = keyOf(item);
  return { kind: "key", id: item.typeId, loc, label: prettyId(item.typeId), show: { translate: loc } };
}

export function prettyId(id) {
  return id.replace(/^[^:]+:/, "").split("_").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(" ");
}

export function keyOf(item) {
  try {
    return item.localizationKey;
  } catch {
    return item.typeId;
  }
}

/** The item's name in the player's own language, or its custom name. */
export function nameOf(item) {
  return item.nameTag ? { text: item.nameTag } : { translate: keyOf(item) };
}

function extraWords(item) {
  const words = [];
  try {
    for (const e of item.getComponent("minecraft:enchantable")?.getEnchantments() ?? []) words.push(e.type.id);
  } catch { /* not enchantable */ }
  try {
    const potion = item.getComponent("minecraft:potion");
    if (potion) words.push(potion.potionEffectType.id);
  } catch { /* not a potion */ }
  return words.map(normalize);
}

export function matches(item, q) {
  switch (q.kind) {
    case "id":
      return item.typeId === q.id || (!!item.nameTag && normalize(item.nameTag) === normalize(q.name));
    case "key":
      return item.typeId === q.id && keyOf(item) === q.loc;
    case "tag":
      return item.hasTag(q.tag);
    default: {
      const id = normalize(item.typeId);
      if (q.words.some((w) => id.includes(w))) return true;
      if (item.nameTag && normalize(item.nameTag).includes(q.text)) return true;
      return extraWords(item).some((e) => q.words.some((w) => e.includes(w)));
    }
  }
}
