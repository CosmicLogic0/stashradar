package com.cosmiclogic.stashradar.command;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarStock;
import com.cosmiclogic.stashradar.StashRadarStock.Kind;
import com.cosmiclogic.stashradar.StashRadarStock.Sort;
import com.cosmiclogic.stashradar.search.ContainerSearch;
import com.cosmiclogic.stashradar.search.Ids;
import com.cosmiclogic.stashradar.search.Players;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * "/find list [text] [by:name] [r32] [page]" (1.11.0): everything stored nearby, a page at a time, each line a click away
 * from a search. The mod's Storage screen asks with "data:" in front and gets the whole list as hidden data.
 */
final class StockList {

    static final List<String> SUGGESTIONS = Arrays.asList("by:count", "by:name", "by:places", "r8", "r16", "r32");

    private static final StashRadarStock.Memory<UUID> LAST = new StashRadarStock.Memory<>();
    /** Its own wait, so clicking an item right after opening the list isn't refused. */
    private static final StashRadarRules.Cooldowns COOLDOWNS = new StashRadarRules.Cooldowns();

    private StockList() {
    }

    static int run(CommandSourceStack source, String typed) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadarConfig config = StashRadar.config();
        if (!Text.op(source, config.permissionLevel)) {
            source.sendFailure(Text.prefix().append(Text.of("You aren't allowed to search on this server.", ChatFormatting.GRAY)));
            return 0;
        }
        StashRadarStock.Ask ask = StashRadarStock.ask(typed);
        int range = StashRadarRules.range(ask.range, config);
        long now = System.currentTimeMillis();
        StashRadarStock stock = LAST.get(player.getUUID(), range, now);
        if (stock == null || ask.page == 0) {
            long left = Text.op(source, 2) ? 0 : COOLDOWNS.tryUse(player.getUUID(), now, Math.max(0, config.cooldownSeconds) * 1000L);
            if (left > 0 && ask.data) {
                Text.ok(source, Text.data(PlayerSettings.HUD_KEY + StashRadarStock.waitData((left + 999) / 1000)), false);
                return 0;
            }
            if (left > 0 && stock == null) {
                source.sendFailure(Text.prefix().append(Text.of("Wait " + ((left + 999) / 1000) + "s before searching again.", ChatFormatting.GRAY)));
                return 0;
            }
            if (left <= 0) {
                //#if MC >= 1.17
                Vec3 eye = player.getEyePosition();
                //#else
                Vec3 eye = player.getEyePosition(1.0f);
                //#endif
                stock = ContainerSearch.stock(Players.level(player), eye, range, StashRadarCommands.options(config));
                LAST.put(player.getUUID(), stock, now);
            }
        }
        if (ask.data) {
            for (String piece : stock.encode()) {
                Text.ok(source, Text.data(PlayerSettings.HUD_KEY + piece), false);
            }
            return stock.size();
        }
        int accent = StashRadarSettings.effective(config, StashRadar.players().get(player.getUUID())).chat;
        if (StashRadarRules.rangeWasLimited(ask.range, config)) {
            Text.ok(source, Text.prefix(accent).append(Text.of("This server searches at most " + range + " blocks, so that's what I used.", ChatFormatting.GRAY)), false);
        }
        for (MutableComponent line : answer(stock, ask, accent)) {
            Text.ok(source, line, false);
        }
        return stock.size();
    }

    /** The chat answer, line by line. */
    static List<MutableComponent> answer(StashRadarStock stock, StashRadarStock.Ask ask, int accent) {
        List<MutableComponent> out = new java.util.ArrayList<>();
        out.add(Text.prefix(accent).append(Text.of("Within " + stock.range + " blocks: ", accent)).append(Text.of(stock.summary(), ChatFormatting.WHITE)).append(Text.of(".", accent)));
        if (stock.slots > 0) {
            out.add(Text.of(" " + stock.room(), stock.percent() < 10 ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        }
        List<Kind> all = stock.list(ask.text, ask.sort);
        if (all.isEmpty()) {
            out.add(Text.of(ask.text.isEmpty() ? " Nothing is stored here." : " Nothing with \"" + ask.text + "\" in its name.", ChatFormatting.GRAY));
            return out;
        }
        for (Kind k : StashRadarStock.page(all, ask.page)) {
            String find = "/find " + k.id + " " + stock.range;
            Item item = Ids.findItem(k.id);
            MutableComponent name = item == null ? Text.of(k.name, ChatFormatting.WHITE) : Text.itemName(item).withStyle(ChatFormatting.WHITE);
            out.add(Text.button(" " + StashRadarStock.number(k.count) + " ", find, ChatFormatting.WHITE).append(name)
                    .append(Text.of(" " + StashRadarStock.places(k.places), ChatFormatting.GRAY)));
        }
        int pages = StashRadarStock.pages(all.size());
        int page = Math.max(1, Math.min(ask.page, pages));
        MutableComponent bar = Text.of(" ", ChatFormatting.GRAY);
        if (pages > 1) {
            bar.append(page > 1 ? Text.button("[<]", ask.command(page - 1, ask.sort), ChatFormatting.AQUA) : Text.of("[<]", ChatFormatting.DARK_GRAY))
                    .append(Text.of(" " + page + "/" + pages + " ", ChatFormatting.WHITE))
                    .append(page < pages ? Text.button("[>]", ask.command(page + 1, ask.sort), ChatFormatting.AQUA) : Text.of("[>]", ChatFormatting.DARK_GRAY))
                    .append(Text.of("  ", ChatFormatting.GRAY));
        }
        for (Sort s : Sort.values()) {
            String label = s == Sort.COUNT ? "[Most]" : s == Sort.NAME ? "[A-Z]" : "[Most places]";
            bar.append(s == ask.sort ? Text.of(label, ChatFormatting.DARK_GRAY) : Text.button(label, ask.command(1, s), ChatFormatting.AQUA)).append(Text.of(" ", ChatFormatting.GRAY));
        }
        out.add(bar);
        out.add(Text.of(" Click an item to light up where it is.", ChatFormatting.DARK_GRAY));
        return out;
    }
}
