package com.cosmiclogic.stashradar.command;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarPlaces;
import com.cosmiclogic.stashradar.StashRadarPlaces.Box;
import com.cosmiclogic.stashradar.StashRadarPlaces.Drop;
import com.cosmiclogic.stashradar.StashRadarPlaces.Thing;
import com.cosmiclogic.stashradar.StashRadarRoute.Stop;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.search.ContainerSearch;
import com.cosmiclogic.stashradar.search.Highlighter;
import com.cosmiclogic.stashradar.search.Ids;
import com.cosmiclogic.stashradar.search.Players;
import com.cosmiclogic.stashradar.search.Pointed;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * "/find place [item | all] [range]" (1.13.0): lights up the containers where the item in the player's hand, or everything
 * in their inventory, belongs. "/find next" then goes from one to the next and moves on once the things are put in.
 */
final class Places {

    static final List<String> SUGGESTIONS = Arrays.asList("all", "held");
    /** The first and last slot of the inventory without the hotbar. */
    static final int FIRST = 9;
    static final int LAST = 35;

    private Places() {
    }

    static int run(CommandSourceStack source, String typed) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadarConfig config = StashRadar.config();
        StashRadarPlaces.Ask ask = StashRadarPlaces.ask(typed);
        List<Thing> things = new ArrayList<>();
        if (ask.all) {
            things = carriedThings(inventory(player), FIRST, LAST);
            if (things.isEmpty()) {
                source.sendFailure(Text.prefix().append(Text.of("Your inventory is empty (the hotbar doesn't count).", ChatFormatting.GRAY)));
                return 0;
            }
        } else {
            ItemStack stack = ask.item.isEmpty() ? Pointed.held(Players.level(player), player) : item(inventory(player), ask.item);
            if (stack.isEmpty()) {
                source.sendFailure(Text.prefix().append(Text.of(ask.item.isEmpty() ? "Hold an item, or look at one, then try again."
                        : "No item called \"" + ask.item + "\".", ChatFormatting.GRAY)));
                return 0;
            }
            int carried = count(inventory(player), ContainerSearch.key(stack));
            things.add(new Thing(ContainerSearch.key(stack), Pointed.name(stack), carried > 0 ? carried : Math.max(1, stack.getCount()), stack.getMaxStackSize()));
        }
        if (!StashRadarCommands.maySearch(source, player)) {
            return 0;
        }
        int range = StashRadarRules.range(ask.range, config);
        StashRadarSettings.Look look = StashRadarSettings.effective(config, StashRadar.players().get(player.getUUID()));
        if (StashRadarRules.rangeWasLimited(ask.range, config)) {
            Text.ok(source, Text.prefix(look.chat).append(Text.of("This server searches at most " + range + " blocks, so that's what I used.", ChatFormatting.GRAY)), false);
        }
        //#if MC >= 1.17
        Vec3 eye = player.getEyePosition();
        //#else
        Vec3 eye = player.getEyePosition(1.0f);
        //#endif
        ServerLevel level = Players.level(player);
        StashRadarPlaces plan = StashRadarPlaces.plan(things, ContainerSearch.boxes(level, eye, range, StashRadarCommands.options(config)));
        List<BlockPos> shown = new ArrayList<>();
        List<ContainerSearch.Hit> hits = new ArrayList<>();
        List<Stop> stops = new ArrayList<>();
        Map<Stop, Drop> of = new IdentityHashMap<>();
        for (Drop d : plan.drops) {
            BlockPos pos = new BlockPos(d.box.x, d.box.y, d.box.z);
            hits.add(new ContainerSearch.Hit(pos, d.box.where, d.total(), d.box.distance));
            if (shown.size() < Math.max(1, config.maxHighlights)) {
                shown.add(pos);
            }
            Stop stop = new Stop(d.box.x, d.box.y, d.box.z, d.box.where, d.total());
            stop.what = d.what();
            stops.add(stop);
            of.put(stop, d);
        }
        if (shown.isEmpty()) {
            Highlighter.stop(player);
            Guide.forget(player);
        } else {
            Highlighter.show(player, shown, Math.max(1, look.seconds), new Highlighter.Plan(look, config.maxParticlesPerUpdate, config.updateMillis));
            Guide.rememberPlaces(player, stops, stop -> left(level, player, stop, of.get(stop)));
        }
        StashRadarCommands.sendHud(source, player, Text.of("to put away", ChatFormatting.WHITE), plan.total(), hits, eye, hits.isEmpty() ? 0 : look.seconds);
        StashRadarCommands.sound(player, look, !shown.isEmpty());
        if (look.chatResults) {
            List<String> lines = lines(plan, eye, range);
            for (int i = 0; i < lines.size(); i++) {
                Text.ok(source, i == 0 ? Text.prefix(look.chat).append(Text.of(lines.get(0), look.chat)) : Text.of(lines.get(i), ChatFormatting.GRAY), false);
            }
            if (!shown.isEmpty()) {
                Text.ok(source, StashRadarCommands.guideButton(shown.size()), false);
            }
        }
        return shown.size();
    }

    static List<String> lines(StashRadarPlaces plan, Vec3 eye, int range) {
        return plan.lines(new StashRadarPlaces.Words() {
            @Override
            public String in(Box box) {
                return StashRadarRules.where(box.where);
            }

            @Override
            public String at(Box box) {
                return "at " + box.x + ", " + box.y + ", " + box.z + " (" + Math.round(box.distance) + " blocks "
                        + ContainerSearch.direction(eye, new BlockPos(box.x, box.y, box.z)) + ")";
            }
        }, range, StashRadarCommands.LISTED);
    }

    /** How many of its things still have to be put into a container; -1 if that can't be seen. */
    static int left(ServerLevel level, ServerPlayer player, Stop stop, Drop drop) {
        return drop.left(key -> ContainerSearch.countAt(level, new BlockPos(stop.x, stop.y, stop.z), stop.where, stack -> ContainerSearch.key(stack).equals(key), false),
                key -> count(inventory(player), key));
    }

    /** What is in these slots, the same things put together. */
    static List<Thing> carriedThings(Container inventory, int first, int last) {
        List<Thing> out = new ArrayList<>();
        for (int i = first; i <= last && i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                StashRadarPlaces.collect(out, ContainerSearch.key(stack), Pointed.name(stack), stack.getCount(), stack.getMaxStackSize());
            }
        }
        return out;
    }

    private static int count(Container inventory, String key) {
        return ContainerSearch.count(inventory, stack -> ContainerSearch.key(stack).equals(key), false);
    }

    private static Container inventory(ServerPlayer player) {
        //#if MC >= 1.17
        return player.getInventory();
        //#else
        return player.inventory;
        //#endif
    }

    /** The item with this name or id: the player's own one if they carry it (one item can be many potions). */
    static ItemStack item(Container inventory, String typed) {
        Item item = Ids.findItem(typed.toLowerCase(java.util.Locale.ROOT).replace(' ', '_'));
        for (int i = 0; item != null && i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).getItem() == item) {
                return inventory.getItem(i);
            }
        }
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }
}
