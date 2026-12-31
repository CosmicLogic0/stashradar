// Each player's own choices and the world's rules, saved with the world.
import { PlayerPermissionLevel, world } from "@minecraft/server";

export const COLORS = [
  { id: "green", name: "Radar green", rgb: [0.235, 1, 0.478], chat: "§a" },
  { id: "orange", name: "Orange (color-blind safe)", rgb: [0.902, 0.624, 0], chat: "§6" },
  { id: "sky", name: "Sky blue (color-blind safe)", rgb: [0.337, 0.706, 0.914], chat: "§b" },
  { id: "gold", name: "Gold", rgb: [1, 0.84, 0.2], chat: "§e" },
  { id: "red", name: "Red", rgb: [1, 0.3, 0.3], chat: "§c" },
  { id: "pink", name: "Pink", rgb: [1, 0.45, 0.8], chat: "§d" },
  { id: "white", name: "White", rgb: [1, 1, 1], chat: "§f" }
];

const num = (min, max) => (v) => typeof v === "number" && Number.isFinite(v) && v >= min && v <= max;
const bool = (v) => typeof v === "boolean";

export const PLAYER_RULES = {
  range: [16, num(4, 64)],
  seconds: [20, num(5, 60)],
  color: ["green", (v) => COLORS.some((c) => c.id === v)],
  outline: [true, bool],
  labels: [true, bool],
  sound: [true, bool]
};

export const WORLD_RULES = {
  maxRange: [32, num(8, 64)],
  cooldown: [2, num(0, 30)],
  opsOnly: [false, bool],
  machines: [true, bool],
  ground: [true, bool]
};

function load(holder, key) {
  try {
    const raw = holder.getDynamicProperty(key);
    return typeof raw === "string" ? JSON.parse(raw) : undefined;
  } catch {
    return undefined;
  }
}

function save(holder, key, value) {
  holder.setDynamicProperty(key, JSON.stringify(value));
}

// A missing or damaged value falls back to its default on its own.
export function clean(saved, rules) {
  const out = {};
  for (const [key, [fallback, ok]] of Object.entries(rules)) {
    const v = saved?.[key];
    out[key] = ok(v) ? v : fallback;
  }
  return out;
}

export const getPlayer = (p) => clean(load(p, "sr:look"), PLAYER_RULES);
export const setPlayer = (p, v) => save(p, "sr:look", clean(v, PLAYER_RULES));
export const getWorld = () => clean(load(world, "sr:rules"), WORLD_RULES);
export const setWorld = (v) => save(world, "sr:rules", clean(v, WORLD_RULES));
export const colorOf = (look) => COLORS.find((c) => c.id === look.color) ?? COLORS[0];

const strings = (v, max) => (Array.isArray(v) ? v.filter((s) => typeof s === "string" && s.length <= 200).slice(0, max) : []);
export const MAX_RECENT = 8;
export const MAX_FAVORITES = 20;
export const getRecent = (p) => strings(load(p, "sr:recent"), MAX_RECENT);
export const getFavorites = (p) => strings(load(p, "sr:favorites"), MAX_FAVORITES);

export function addRecent(p, text) {
  const rest = getRecent(p).filter((t) => t.toLowerCase() !== text.toLowerCase());
  save(p, "sr:recent", [text, ...rest].slice(0, MAX_RECENT));
}

/** Adds or removes a favorite. Returns "added", "removed" or "full". */
export function toggleFavorite(p, text) {
  const list = getFavorites(p);
  const rest = list.filter((t) => t.toLowerCase() !== text.toLowerCase());
  if (rest.length < list.length) {
    save(p, "sr:favorites", rest);
    return "removed";
  }
  if (list.length >= MAX_FAVORITES) return "full";
  save(p, "sr:favorites", [...list, text]);
  return "added";
}

export function isOperator(p) {
  return p.playerPermissionLevel === PlayerPermissionLevel.Operator || p.commandPermissionLevel >= 1;
}
