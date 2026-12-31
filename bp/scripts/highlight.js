// Outlines and floating labels that only the searching player sees.
import { MolangVariableMap, system, TextPrimitive, world } from "@minecraft/server";
import { center, distance, entityBox } from "./scan.js";
import { colorOf } from "./settings.js";

const active = new Map(); // player id -> highlight
const REDRAW = 10; // ticks
const MAX_SHOWN = 24;
const EDGES = ["x", "y", "z"].map((a) => `stashradar:edge_${a}`);

export function clear(playerId) {
  const h = active.get(playerId);
  if (!h) return false;
  active.delete(playerId);
  for (const s of h.shown) dropLabel(s);
  return true;
}

function dropLabel(s) {
  try {
    s.label?.remove();
  } catch { /* already gone */ }
  s.label = undefined;
}

function labelText(s, look, dist) {
  return { rawtext: [{ text: `${colorOf(look).chat}§l${s.hit.total}x §r§f` }, s.hit.name, { text: `\n§7${Math.round(dist)} blocks` }] };
}

/** Far labels are drawn bigger so they stay readable. */
export function labelScale(dist) {
  return Math.min(4, Math.max(0.8, dist / 10));
}

function addLabel(player, h, s) {
  const c = center(s.hit.box);
  const dist = distance(c, player.location);
  const [red, green, blue] = [1, 1, 1];
  const label = new TextPrimitive({ x: c.x, y: s.hit.box.max.y + 0.45, z: c.z }, labelText(s, h.look, dist));
  label.color = { red, green, blue, alpha: 1 };
  label.backgroundColorOverride = { red: 0.02, green: 0.08, blue: 0.05, alpha: 0.7 };
  label.depthTest = false; // readable through walls
  label.scale = labelScale(dist);
  label.visibleTo = [player];
  label.timeLeft = h.look.seconds + 1; // goes away by itself even if the script stops
  world.primitiveShapesManager.addText(label, h.dimension);
  s.label = label;
}

/** hits: [{ box, kind, typeId, pos?, entity?, total, name }], nearest first. */
export function show(player, hits, look) {
  clear(player.id);
  const h = {
    player, look, dimension: player.dimension, until: system.currentTick + look.seconds * 20,
    shown: hits.slice(0, MAX_SHOWN).map((hit) => ({ hit }))
  };
  active.set(player.id, h);
  if (look.labels) {
    for (const s of h.shown) {
      try {
        addLabel(player, h, s);
      } catch {
        break; // the world is at its label limit: outlines and chat still work
      }
    }
  }
  draw(h);
  return h;
}

function stillThere(h, s) {
  if (s.hit.entity) return s.hit.entity.isValid;
  try {
    const block = h.dimension.getBlock(s.hit.pos);
    return !block || block.typeId === s.hit.typeId;
  } catch {
    return true; // chunk unloaded
  }
}

function draw(h) {
  if (!h.look.outline || h.player.dimension.id !== h.dimension.id) return;
  const [red, green, blue] = colorOf(h.look).rgb;
  for (const s of h.shown) {
    const box = s.hit.box;
    const c = center(box);
    if (distance(c, h.player.location) > 64) continue;
    const vars = new MolangVariableMap();
    vars.setColorRGBA("variable.color", { red, green, blue, alpha: 1 });
    vars.setFloat("variable.hx", (box.max.x - box.min.x) / 2 + 0.02);
    vars.setFloat("variable.hy", (box.max.y - box.min.y) / 2 + 0.02);
    vars.setFloat("variable.hz", (box.max.z - box.min.z) / 2 + 0.02);
    for (const effect of EDGES) {
      try {
        h.player.spawnParticle(effect, c, vars);
      } catch { /* chunk unloaded */ }
    }
  }
}

function update(h) {
  const slow = (system.currentTick % 20) < REDRAW;
  for (const s of [...h.shown]) {
    if (s.hit.entity?.isValid) s.hit.box = entityBox(s.hit.entity);
    if (!slow) continue;
    if (!stillThere(h, s)) {
      dropLabel(s);
      h.shown.splice(h.shown.indexOf(s), 1);
      continue;
    }
    if (!s.label) continue;
    try {
      const c = center(s.hit.box);
      const dist = distance(c, h.player.location);
      if (s.hit.entity) s.label.setLocation({ x: c.x, y: s.hit.box.max.y + 0.45, z: c.z, dimension: h.dimension });
      s.label.scale = labelScale(dist);
      s.label.setText(labelText(s, h.look, dist));
    } catch {
      dropLabel(s);
    }
  }
}

export function start() {
  system.runInterval(() => {
    for (const [id, h] of [...active]) {
      if (!h.player.isValid || system.currentTick >= h.until || h.shown.length === 0) {
        clear(id);
        continue;
      }
      update(h);
      draw(h);
    }
  }, REDRAW);
  // A label without its player would be shown to everybody.
  world.beforeEvents.playerLeave.subscribe((ev) => {
    const id = ev.player.id;
    system.run(() => clear(id));
  });
}
