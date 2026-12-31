// Stash Radar for Bedrock, by CosmicLogic.
import { CommandPermissionLevel, CustomCommandParamType, CustomCommandStatus, Player, system, world } from "@minecraft/server";
import * as highlight from "./highlight.js";
import { makeQuery } from "./match.js";
import * as menu from "./menu.js";
import * as searches from "./search.js";
import { addRecent, getRecent } from "./settings.js";

const RADAR = "stashradar:radar";

/** Commands run where the world can't be changed yet, so the work starts one tick later. */
function forPlayer(action) {
  return (origin, ...args) => {
    const player = origin.sourceEntity;
    if (!(player instanceof Player)) return { status: CustomCommandStatus.Failure, message: "Only players can use Stash Radar." };
    system.run(() => menu.run(Promise.resolve(action(player, ...args))));
    return { status: CustomCommandStatus.Success };
  };
}

system.beforeEvents.startup.subscribe(({ customCommandRegistry: commands }) => {
  const base = { permissionLevel: CommandPermissionLevel.Any, cheatsRequired: false };
  const range = { name: "range", type: CustomCommandParamType.Integer };
  commands.registerCommand({
    ...base, name: "stashradar:stash", description: "Opens the Stash Radar menu"
  }, forPlayer((player) => menu.main(player)));
  commands.registerCommand({
    ...base, name: "stashradar:find", description: "Finds an item in the containers near you",
    mandatoryParameters: [{ name: "item", type: CustomCommandParamType.ItemType }], optionalParameters: [range]
  }, forPlayer((player, item, blocks) => {
    const q = makeQuery(item.id);
    addRecent(player, item.id.replace(/^minecraft:/, "").replace(/_/g, " "));
    return searches.search(player, [q], blocks);
  }));
  commands.registerCommand({
    ...base, name: "stashradar:findname", description: "Finds items by name, enchantment, #tag or a \"list, of, items\"",
    mandatoryParameters: [{ name: "text", type: CustomCommandParamType.String }], optionalParameters: [range]
  }, forPlayer((player, text, blocks) => searches.searchText(player, text, blocks)));
});

world.afterEvents.itemUse.subscribe(({ source, itemStack }) => {
  if (itemStack.typeId !== RADAR) return;
  const last = source.isSneaking ? getRecent(source)[0] : undefined;
  menu.run(last ? searches.searchText(source, last) : menu.main(source));
});

world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
  if (!initialSpawn || !player || player.getDynamicProperty("sr:welcomed")) return;
  player.setDynamicProperty("sr:welcomed", true);
  searches.say(player, "Lost an item? Type §a/stash§r, or craft a radar from a §acompass§r and a §achest§r.");
});

highlight.start();
searches.start();
