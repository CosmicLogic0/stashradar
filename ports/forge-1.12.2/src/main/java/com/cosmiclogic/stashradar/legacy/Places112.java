package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarPlaces;
import com.cosmiclogic.stashradar.StashRadarPlaces.Box;
import com.cosmiclogic.stashradar.StashRadarPlaces.Drop;
import com.cosmiclogic.stashradar.StashRadarPlaces.Thing;
import com.cosmiclogic.stashradar.StashRadarRoute.Stop;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarSettings;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * "/find place [item | all] [range]" (1.13.0): lights up the containers where the item in the player's hand, or everything
 * in their inventory, belongs. "/find next" then goes from one to the next and moves on once the things are put in.
 */
final class Places112 {

    /** The first and last slot of the inventory without the hotbar. */
    static final int FIRST = 9;
    static final int LAST = 35;

    private Places112() {
    }

    static void run(EntityPlayerMP player, String typed) {
        StashRadarConfig config = StashRadar.config();
        StashRadarPlaces.Ask ask = StashRadarPlaces.ask(typed);
        List<Thing> things = new ArrayList<>();
        if (ask.all) {
            things = carriedThings(inventory(player), FIRST, LAST);
            if (things.isEmpty()) {
                player.sendMessage(Text112.prefix().appendSibling(Text112.of("Your inventory is empty (the hotbar doesn't count).", TextFormatting.GRAY)));
                return;
            }
        } else {
            ItemStack stack = ask.item.isEmpty() ? Pointed112.held(player) : item(inventory(player), ask.item);
            if (stack.isEmpty()) {
                player.sendMessage(Text112.prefix().appendSibling(Text112.of(ask.item.isEmpty() ? "Hold an item, or look at one, then try again."
                        : "No item called \"" + ask.item + "\".", TextFormatting.GRAY)));
                return;
            }
            int carried = count(inventory(player), ContainerSearch112.key(stack));
            things.add(new Thing(ContainerSearch112.key(stack), Pointed112.name(stack), carried > 0 ? carried : Math.max(1, stack.getCount()), stack.getMaxStackSize()));
        }
        if (FindCommand112.mustWait(player, config)) {
            return;
        }
        int range = StashRadarRules.range(ask.range, config);
        StashRadarSettings.Look look = StashRadarSettings.effective(config, StashRadar.players().get(player.getUniqueID()));
        TextFormatting accent = Text112.accent(look.chat);
        if (StashRadarRules.rangeWasLimited(ask.range, config)) {
            player.sendMessage(Text112.prefix(accent).appendSibling(Text112.of("This server searches at most " + range + " blocks, so that's what I used.", TextFormatting.GRAY)));
        }
        Vec3d eye = player.getPositionEyes(1.0f);
        WorldServer level = player.getServerWorld();
        StashRadarPlaces plan = StashRadarPlaces.plan(things, ContainerSearch112.boxes(level, eye, range, config.containers));
        List<BlockPos> shown = new ArrayList<>();
        List<ContainerSearch112.Hit> hits = new ArrayList<>();
        List<Stop> stops = new ArrayList<>();
        Map<Stop, Drop> of = new IdentityHashMap<>();
        for (Drop d : plan.drops) {
            BlockPos pos = new BlockPos(d.box.x, d.box.y, d.box.z);
            hits.add(new ContainerSearch112.Hit(pos, d.box.where, d.total(), d.box.distance));
            if (shown.size() < Math.max(1, config.maxHighlights)) {
                shown.add(pos);
            }
            Stop stop = new Stop(d.box.x, d.box.y, d.box.z, d.box.where, d.total());
            stop.what = d.what();
            stops.add(stop);
            of.put(stop, d);
        }
        if (shown.isEmpty()) {
            Highlighter112.stop(player);
            Guide112.forget(player);
        } else {
            Highlighter112.show(player, shown, Math.max(1, look.seconds), new Highlighter112.Plan(look, config.maxParticlesPerUpdate, config.updateMillis));
            Guide112.rememberPlaces(player, stops, stop -> left(level, player, stop, of.get(stop)));
        }
        Settings112.hud(player, "to put away", plan.total(), hits, hits.isEmpty() ? 0 : look.seconds);
        Settings112.sound(player, look, !shown.isEmpty());
        if (look.chatResults) {
            List<String> lines = lines(plan, eye, range);
            for (int i = 0; i < lines.size(); i++) {
                player.sendMessage(i == 0 ? Text112.prefix(accent).appendSibling(Text112.of(lines.get(0), accent)) : Text112.of(lines.get(i), TextFormatting.GRAY));
            }
            if (!shown.isEmpty()) {
                player.sendMessage(FindCommand112.guideButton(shown.size()));
            }
        }
        }

    static List<String> lines(StashRadarPlaces plan, Vec3d eye, int range) {
        return plan.lines(new StashRadarPlaces.Words() {
            @Override
            public String in(Box box) {
                return StashRadarRules.where(box.where);
            }

            @Override
            public String at(Box box) {
                return "at " + box.x + ", " + box.y + ", " + box.z + " (" + Math.round(box.distance) + " blocks "
                        + ContainerSearch112.direction(eye, new BlockPos(box.x, box.y, box.z)) + ")";
            }
        }, range, 3);
    }

    /** How many of its things still have to be put into a container; -1 if that can't be seen. */
    static int left(WorldServer level, EntityPlayerMP player, Stop stop, Drop drop) {
        return drop.left(key -> ContainerSearch112.countAt(level, new BlockPos(stop.x, stop.y, stop.z), stop.where, stack -> ContainerSearch112.key(stack).equals(key), false),
                key -> count(inventory(player), key));
    }

    /** What is in these slots, the same things put together. */
    static List<Thing> carriedThings(IInventory inventory, int first, int last) {
        List<Thing> out = new ArrayList<>();
        for (int i = first; i <= last && i < inventory.getSizeInventory(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                StashRadarPlaces.collect(out, ContainerSearch112.key(stack), Pointed112.name(stack), stack.getCount(), stack.getMaxStackSize());
            }
        }
        return out;
    }

    private static int count(IInventory inventory, String key) {
        return ContainerSearch112.count(inventory, stack -> ContainerSearch112.key(stack).equals(key), false);
    }

    private static IInventory inventory(EntityPlayerMP player) {
        return player.inventory;
    }

    /** The item with this name or id: the player's own one if they carry it (one item can be many potions). */
    static ItemStack item(IInventory inventory, String typed) {
        Item item = FindCommand112.item(typed);
        for (int i = 0; item != null && i < inventory.getSizeInventory(); i++) {
            if (inventory.getStackInSlot(i).getItem() == item) {
                return inventory.getStackInSlot(i);
            }
        }
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }
}
