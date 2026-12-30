package com.cosmiclogic.stashradar.command;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarGear;
import com.cosmiclogic.stashradar.StashRadarLists;
import com.cosmiclogic.stashradar.StashRadarLists.Place;
import com.cosmiclogic.stashradar.StashRadarLists.Want;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.search.ContainerSearch;
import com.cosmiclogic.stashradar.search.Gear;
import com.cosmiclogic.stashradar.search.Highlighter;
import com.cosmiclogic.stashradar.search.Ids;
import com.cosmiclogic.stashradar.search.Players;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.ItemPredicateArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** "/find all diamond, 64 oak planks, #logs 32" (1.7.0): several items in one search, and what's still missing. */
final class ListSearch {

    /** One entry of the list, ready to search for. */
    static final class Entry {
        final MutableComponent name;
        final Predicate<ItemStack> match;
        final int amount;

        Entry(MutableComponent name, Predicate<ItemStack> match, int amount) {
            this.name = name;
            this.match = match;
            this.amount = amount;
        }
    }

    private ListSearch() {
    }

    static StashRadarLists.Parsed parse(String typed) {
        return StashRadarLists.parse(typed, words -> item(words) != null || Gear.parse(words) != null);
    }

    private static Item item(String words) {
        return Ids.findItem(words.trim().toLowerCase(Locale.ROOT).replace(' ', '_'));
    }

    /** An item, a #tag (or item[data]), or else a name search. Null when a tag doesn't exist. */
    static Entry entry(CommandSourceStack source, Want want) {
        Item item = item(want.text);
        if (item != null) {
            return new Entry(Text.itemName(item).withStyle(ChatFormatting.WHITE), ContainerSearch.of(item), want.amount);
        }
        StashRadarGear gear = Gear.parse(want.text);   // 1.12.0: "enchanted mending"
        if (gear != null) {
            return new Entry(Text.of(gear.shortTitle(), ChatFormatting.WHITE), Gear.of(gear), want.amount);
        }
        if (want.text.startsWith("#") || want.text.indexOf('[') > 0 || want.text.indexOf('{') > 0) {
            String typed = want.text.startsWith("#") ? want.text.toLowerCase(Locale.ROOT).replace(' ', '_') : want.text;
            try {
                return new Entry(StashRadarCommands.label(typed), itemArgument(source, typed), want.amount);
            } catch (Exception e) {
                return null;
            }
        }
        return new Entry(Text.of("\"" + want.text + "\"", ChatFormatting.WHITE), ContainerSearch.named(want.text), want.amount);
    }

    /** Reads an item or #tag with the game's own /find argument, so lists take the same things as a single search. */
    private static Predicate<ItemStack> itemArgument(CommandSourceStack source, String typed) throws CommandSyntaxException {
        String command = "find " + typed;
        //#if MC >= 26.4
        CommandContext<CommandSourceStack> ctx = source.getServer().getCommands().parseBox().parse(command,
                net.minecraft.commands.ParseContext.of(source)).unpack().getTopContext();
        //#else
        com.mojang.brigadier.ParseResults<CommandSourceStack> pr = source.getServer().getCommands().getDispatcher().parse(command, source);
        if (pr.getReader().canRead()) {
            throw com.mojang.brigadier.exceptions.CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().create();
        }
        CommandContext<CommandSourceStack> ctx = pr.getContext().build(command);
        //#endif
        return ItemPredicateArgument.getItemPredicate(ctx, "item");
    }

    static StashRadarLists.Results search(ServerLevel level, Vec3 eye, List<Entry> list, int range, ContainerSearch.Options options) {
        StashRadarLists.Results results = new StashRadarLists.Results(list.size());
        for (int i = 0; i < list.size(); i++) {
            for (ContainerSearch.Hit hit : ContainerSearch.search(level, eye, list.get(i).match, range, options)) {
                BlockPos p = hit.pos();
                results.add(i, p.getX(), p.getY(), p.getZ(), hit.blockId(), hit.count(), hit.distance());
            }
        }
        return results;
    }

    static int run(CommandSourceStack source, String typed) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadarConfig config = StashRadar.config();
        StashRadarLists.Parsed parsed = parse(typed);
        List<Entry> list = new ArrayList<>();
        for (Want want : parsed.wants) {
            Entry e = entry(source, want);
            if (e == null) {
                source.sendFailure(Text.prefix().append(Text.of("No item tag called " + want.text + ".", ChatFormatting.GRAY)));
                return 0;
            }
            list.add(e);
        }
        if (list.isEmpty()) {
            return StashRadarCommands.help(source);
        }
        if (!StashRadarCommands.maySearch(source, player)) {
            return 0;
        }
        int range = StashRadarRules.range(parsed.range, config);
        StashRadarSettings.Look look = StashRadarSettings.effective(config, StashRadar.players().get(player.getUUID()));
        int accent = look.chat;
        if (StashRadarRules.rangeWasLimited(parsed.range, config)) {
            Text.ok(source, Text.prefix(accent).append(Text.of("This server searches at most " + range + " blocks, so that's what I used.", ChatFormatting.GRAY)), false);
        }
        if (parsed.tooMany) {
            Text.ok(source, Text.prefix(accent).append(Text.of("A list can have " + StashRadarLists.MAX + " items, so I used the first " + StashRadarLists.MAX + ".", ChatFormatting.GRAY)), false);
        }
        //#if MC >= 1.17
        Vec3 eye = player.getEyePosition();
        //#else
        Vec3 eye = player.getEyePosition(1.0f);
        //#endif
        StashRadarLists.Results results = search(Players.level(player), eye, list, range, StashRadarCommands.options(config));
        List<Place> places = results.best();

        int found = 0;
        int total = 0;
        int[] mine = new int[list.size()];
        StringBuilder hud = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            mine[i] = StashRadarCommands.carried(player, e.match, config);
            int stored = results.stored(i);
            total += stored;
            found += StashRadarLists.enough(e.amount, stored, mine[i]) ? 1 : 0;
            hud.append(i > 0 ? ";" : "").append(StashRadarLists.hud(e.name.getString(), e.amount > 0 ? stored + mine[i] : stored, e.amount));
        }
        MutableComponent what = Text.of(found + " of " + list.size() + " items", ChatFormatting.WHITE);

        if (places.isEmpty()) {
            Highlighter.stop(player);
            Guide.forget(player);
        } else {
            List<BlockPos> shown = new ArrayList<>();
            for (Place p : places) {
                if (shown.size() < Math.max(1, config.maxHighlights)) {
                    shown.add(new BlockPos(p.x, p.y, p.z));
                }
            }
            Highlighter.show(player, shown, Math.max(1, look.seconds), new Highlighter.Plan(look, config.maxParticlesPerUpdate, config.updateMillis));
        }
        List<ContainerSearch.Hit> hits = new ArrayList<>();
        int ground = 0;
        for (Place p : places) {
            hits.add(new ContainerSearch.Hit(new BlockPos(p.x, p.y, p.z), p.where, p.total(), p.distance));
            ground += StashRadarRules.GROUND.equals(p.where) ? 1 : 0;
        }
        if (!hits.isEmpty()) {
            Guide.remember(player, what.getString(), hits, stack -> {
                for (Entry e : list) {
                    if (e.match.test(stack)) {
                        return true;
                    }
                }
                return false;
            });
        }
        StashRadarCommands.sendHud(source, player, what, total, hits, eye, look.seconds, hud.toString());
        StashRadarCommands.sound(player, look, !places.isEmpty());
        if (!look.chatResults) {
            return places.size();
        }

        MutableComponent msg = Text.prefix(accent).append(Text.of("Found ", accent)).append(what);
        msg.append(places.isEmpty() ? Text.of(", nothing within " + range + " blocks.", ChatFormatting.GRAY)
                : Text.of(", in ", accent).append(Text.of(StashRadarRules.places(places.size() - ground, ground), ChatFormatting.WHITE)).append(Text.of(".", accent)));
        Text.ok(source, msg, false);
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            int stored = results.stored(i);
            boolean ok = StashRadarLists.enough(e.amount, stored, mine[i]);
            MutableComponent line = Text.of(ok ? " + " : " - ", ok ? ChatFormatting.GREEN : ChatFormatting.RED).append(e.name)
                    .append(Text.of(": " + StashRadarLists.status(e.amount, stored, mine[i]), ChatFormatting.GRAY));
            Place near = results.nearest(i);
            if (near != null) {
                line.append(Text.of(" (nearest " + Math.round(near.distance) + " blocks " + ContainerSearch.direction(eye, new BlockPos(near.x, near.y, near.z)) + ")", ChatFormatting.DARK_GRAY));
            }
            Text.ok(source, line, false);
        }
        // Only worth a line when one place has several of them.
        if (!places.isEmpty() && places.get(0).kinds() > 1) {
            Place best = places.get(0);
            Text.ok(source, Text.of(" Start ", accent)
                    .append(Text.of(StashRadarRules.where(best.where) + " at " + best.x + ", " + best.y + ", " + best.z, ChatFormatting.WHITE))
                    .append(Text.of(": it has " + best.kinds() + " of them.", accent)), false);
        }
        if (!places.isEmpty()) {
            Text.ok(source, StashRadarCommands.guideButton(places.size()), false);
        }
        return places.size();
    }
}
