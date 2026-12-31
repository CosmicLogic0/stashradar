// The menus: made of Minecraft's own forms, so they work with touch, controller and mouse.
import { system } from "@minecraft/server";
import { ActionFormData, FormCancelationReason, ModalFormData } from "@minecraft/server-ui";
import { nameOf, queryForItem } from "./match.js";
import * as highlight from "./highlight.js";
import { listNearby, rangeFor, say, search, searchText } from "./search.js";
import * as settings from "./settings.js";

const PAGE = 30;

/** Shows a form. When the player still has chat open (after a command), waits for it to close. */
async function open(form, player) {
  for (let tries = 0; tries < 40; tries++) {
    if (!player.isValid) return undefined;
    const answer = await form.show(player);
    if (answer.cancelationReason !== FormCancelationReason.UserBusy) return answer.canceled ? undefined : answer;
    await system.waitTicks(5);
  }
  return undefined;
}

/** An ActionForm from [text, action] pairs. */
async function choose(player, title, body, buttons) {
  const form = new ActionFormData().title(title).body(body);
  for (const [text] of buttons) form.button(text);
  const answer = await open(form, player);
  if (answer) await buttons[answer.selection]?.[1]();
}

export function run(promise) {
  promise.catch((e) => console.warn(`Stash Radar: ${e}\n${e?.stack ?? ""}`));
}

export async function main(player) {
  const recent = settings.getRecent(player);
  const favorites = settings.getFavorites(player);
  const buttons = [
    ["Search for an item", () => searchForm(player)],
    ["What's stored nearby?", () => nearby(player)],
    ["Find more of an item I carry", () => carried(player)]
  ];
  if (recent.length) buttons.push([`Search again: ${recent[0]}`, () => searchText(player, recent[0])]);
  if (favorites.length) buttons.push([`Favorites (${favorites.length})`, () => saved(player, "Favorites", settings.getFavorites)]);
  if (recent.length) buttons.push(["Recent searches", () => saved(player, "Recent searches", settings.getRecent)]);
  buttons.push(["Hide the markers", async () => {
    say(player, highlight.clear(player.id) ? "Markers hidden." : "There are no markers right now.");
  }]);
  buttons.push(["My settings", () => mySettings(player)]);
  if (settings.isOperator(player)) buttons.push(["World settings", () => worldSettings(player)]);
  await choose(player, "Stash Radar", "Which item are you looking for?", buttons);
}

async function searchForm(player) {
  const max = settings.getWorld().maxRange;
  const form = new ModalFormData().title("Search")
    .textField("Item name\n§7One item, or a list: diamond, 64 oak planks\n§7Also finds renamed items, enchantments and #tags", "diamond")
    .slider("How far to look (blocks)", 4, max, { valueStep: 1, defaultValue: Math.max(4, rangeFor(player)) })
    .toggle("Also show similar names\n§7(diamond also finds diamond sword)", { defaultValue: false })
    .toggle("Save as a favorite", { defaultValue: false })
    .submitButton("Search");
  const answer = await open(form, player);
  if (!answer) return;
  const [text, range, similar, favorite] = answer.formValues;
  const clean = String(text ?? "").trim().slice(0, 200);
  if (favorite && clean && !settings.getFavorites(player).some((f) => f.toLowerCase() === clean.toLowerCase())) {
    if (settings.toggleFavorite(player, clean) === "full") say(player, `§eYou can keep up to ${settings.MAX_FAVORITES} favorites.`);
  }
  await searchText(player, clean, range, similar);
}

async function nearby(player, list, page = 0) {
  const items = list ?? await listNearby(player);
  if (!items) return;
  if (!items.length) {
    say(player, `§eNothing is stored within ${rangeFor(player)} blocks.`);
    return;
  }
  const buttons = items.slice(page * PAGE, (page + 1) * PAGE).map(({ item, total }) => [
    { rawtext: [nameOf({ typeId: item.typeId, localizationKey: item.localizationKey }), { text: `\n§8${total}x` }] },
    () => search(player, [queryForItem(item)])
  ]);
  if ((page + 1) * PAGE < items.length) buttons.push(["Next page", () => nearby(player, items, page + 1)]);
  if (page > 0) buttons.push(["Previous page", () => nearby(player, items, page - 1)]);
  await choose(player, "Stored nearby", `${items.length} different items within ${rangeFor(player)} blocks. Pick one to see where it is.`, buttons);
}

async function carried(player) {
  const container = player.getComponent("minecraft:inventory")?.container;
  const seen = new Map();
  for (let i = 0; container && i < container.size; i++) {
    const item = container.getItem(i);
    if (item) seen.set(`${item.typeId}|${item.localizationKey}`, item);
  }
  if (!seen.size) {
    say(player, "§eYou aren't carrying anything.");
    return;
  }
  await choose(player, "Find more of", "Pick an item you carry to find more of it.", [...seen.values()].map((item) => [
    { rawtext: [{ translate: item.localizationKey }] }, () => search(player, [queryForItem(item)])
  ]));
}

async function saved(player, title, read) {
  await choose(player, title, "Pick one to search again.", read(player).map((text) => [text, () => savedEntry(player, text)]));
}

async function savedEntry(player, text) {
  const isFavorite = settings.getFavorites(player).some((f) => f.toLowerCase() === text.toLowerCase());
  await choose(player, text, "", [
    ["Search now", () => searchText(player, text)],
    [isFavorite ? "Remove from favorites" : "Add to favorites", async () => {
      const did = settings.toggleFavorite(player, text);
      say(player, did === "full" ? `§eYou can keep up to ${settings.MAX_FAVORITES} favorites.`
        : did === "added" ? `Added to favorites: ${text}` : `Removed from favorites: ${text}`);
    }]
  ]);
}

async function mySettings(player) {
  const look = settings.getPlayer(player);
  const max = settings.getWorld().maxRange;
  const answer = await open(new ModalFormData().title("My settings")
    .slider("How far to look (blocks)", 4, max, { valueStep: 1, defaultValue: Math.min(max, look.range) })
    .slider("How long markers stay (seconds)", 5, 60, { valueStep: 5, defaultValue: look.seconds })
    .dropdown("Color", settings.COLORS.map((c) => c.chat + c.name), { defaultValueIndex: settings.COLORS.indexOf(settings.colorOf(look)) })
    .toggle("Outlines around containers", { defaultValue: look.outline })
    .toggle("Labels you can see through walls", { defaultValue: look.labels })
    .toggle("Sound", { defaultValue: look.sound })
    .toggle("§cReset to defaults", { defaultValue: false })
    .submitButton("Save"), player);
  if (!answer) return;
  const [range, seconds, color, outline, labels, sound, reset] = answer.formValues;
  settings.setPlayer(player, reset ? {} : { range, seconds, color: settings.COLORS[color].id, outline, labels, sound });
  say(player, reset ? "Your settings are back to the defaults." : "Settings saved.");
}

async function worldSettings(player) {
  const rules = settings.getWorld();
  const answer = await open(new ModalFormData().title("World settings")
    .slider("Farthest anyone can search (blocks)", 8, 64, { valueStep: 1, defaultValue: rules.maxRange })
    .slider("Wait between searches (seconds, not for operators)", 0, 30, { valueStep: 1, defaultValue: rules.cooldown })
    .toggle("Only operators can use Stash Radar", { defaultValue: rules.opsOnly })
    .toggle("Search hoppers, droppers and dispensers", { defaultValue: rules.machines })
    .toggle("Find items on the ground", { defaultValue: rules.ground })
    .submitButton("Save"), player);
  if (!answer || !settings.isOperator(player)) return;
  const [maxRange, cooldown, opsOnly, machines, ground] = answer.formValues;
  settings.setWorld({ maxRange, cooldown, opsOnly, machines, ground });
  say(player, "World settings saved.");
}
