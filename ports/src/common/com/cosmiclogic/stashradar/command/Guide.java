package com.cosmiclogic.stashradar.command;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarRoute;
import com.cosmiclogic.stashradar.StashRadarRoute.Stop;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.search.ContainerSearch;
import com.cosmiclogic.stashradar.search.Highlighter;
import com.cosmiclogic.stashradar.search.Players;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * "/find next" (1.10.0): from one result to the next. Only that container stays lit, the line above the hotbar points the
 * way, and once it's empty it goes on by itself. Everything happens on the server, so it works without the mod too.
 * After any search, containers that were emptied stop glowing.
 */
public final class Guide {

    private static final class Walk {
        final WeakReference<ServerLevel> level;
        final StashRadarRoute route;
        final Predicate<ItemStack> match;
        /** "/find place" (1.13.0): how many are left to put in. Null after a search. */
        ToIntFunction<Stop> left;
        int ticks;

        Walk(ServerLevel level, StashRadarRoute route, Predicate<ItemStack> match) {
            this.level = new WeakReference<>(level);
            this.route = route;
            this.match = match;
        }
    }

    private static final Map<UUID, Walk> WALKS = new ConcurrentHashMap<>();
    /** The last line above the hotbar (self-test). */
    public static volatile String lastBar = "";

    private Guide() {
    }

    /** Remembers what a search found, nearest first. */
    static void remember(ServerPlayer player, String what, List<ContainerSearch.Hit> hits, Predicate<ItemStack> match) {
        long now = System.currentTimeMillis();
        WALKS.values().removeIf(w -> now - w.route.madeMillis > StashRadarRoute.KEEP_MILLIS || w.level.get() == null);
        List<Stop> stops = new ArrayList<>();
        for (ContainerSearch.Hit h : hits) {
            stops.add(new Stop(h.pos().getX(), h.pos().getY(), h.pos().getZ(), h.blockId(), h.count()));
        }
        WALKS.put(player.getUUID(), new Walk(Players.level(player), new StashRadarRoute(what, stops, now), match));
        Highlighter.eachTick = Guide::tick;
    }

    /** Remembers where the player's things belong (1.13.0): the stops count what is left to put in. */
    static void rememberPlaces(ServerPlayer player, List<Stop> stops, ToIntFunction<Stop> left) {
        remember(player, "to put away", Collections.<ContainerSearch.Hit>emptyList(), stack -> false);
        StashRadarRoute route = new StashRadarRoute("to put away", stops, System.currentTimeMillis());
        route.putting = true;
        Walk w = new Walk(Players.level(player), route, stack -> false);
        w.left = left;
        WALKS.put(player.getUUID(), w);
    }

    static void forget(ServerPlayer player) {
        WALKS.remove(player.getUUID());
    }

    /** What the player is walking, or null (also read by the tests). */
    public static StashRadarRoute route(ServerPlayer player) {
        Walk w = WALKS.get(player.getUUID());
        return w == null ? null : w.route;
    }

    /** "/find next" */
    static int next(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!Text.op(source, StashRadar.config().permissionLevel)) {
            source.sendFailure(Text.prefix().append(Text.of("You aren't allowed to search on this server.", ChatFormatting.GRAY)));
            return 0;
        }
        Walk w = WALKS.get(player.getUUID());
        if (w == null || System.currentTimeMillis() - w.route.madeMillis > StashRadarRoute.KEEP_MILLIS) {
            source.sendFailure(Text.prefix().append(Text.of("Search for something first, then /find next takes you from one container to the next.", ChatFormatting.GRAY)));
            return 0;
        }
        if (w.level.get() != Players.level(player)) {
            source.sendFailure(Text.prefix().append(Text.of("Your last search was in another dimension.", ChatFormatting.GRAY)));
            return 0;
        }
        return go(player, w, Highlighter.current(player) != null, "") ? 1 : 0;
    }

    /** "/find stop": nothing glows anymore. */
    static int stop(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        boolean lit = Highlighter.current(player) != null;
        Highlighter.stop(player);
        forget(player);
        if (StashRadar.players().isModded(player.connection)) {
            Text.tell(player, Text.data(PlayerSettings.HUD_KEY + "stop"));
        }
        Text.ok(source, Text.prefix(look(player).chat).append(Text.of(lit ? "Highlight turned off." : "Nothing is lit up right now.", ChatFormatting.GRAY)), false);
        return lit ? 1 : 0;
    }

    /** Lights up the next stop and says where it is. False after the last one. */
    private static boolean go(ServerPlayer player, Walk w, boolean lit, String before) {
        StashRadarConfig config = StashRadar.config();
        StashRadarSettings.Look look = look(player);
        double x = player.getX(), y = player.getY() + 1, z = player.getZ();
        Stop stop;
        while ((stop = w.route.next(x, y, z, lit)) != null) {
            int now = count(w, stop, config);
            if (now != 0) {
                stop.count = now > 0 ? now : stop.count;   // -1: that chunk isn't loaded, so nobody can have taken it
                break;
            }
            stop.count = 0;
            lit = true;
        }
        if (stop == null) {
            Highlighter.stop(player);
            hud(player, w, Collections.<Stop>emptyList(), 0);
            Text.tell(player, Text.prefix(look.chat).append(Text.of(before + w.route.done(), ChatFormatting.GRAY)));
            return false;
        }
        int seconds = Math.min(Math.max(look.seconds, StashRadarRoute.LIT_SECONDS), Math.max(look.seconds, config.maxHighlightSeconds));
        BlockPos pos = new BlockPos(stop.x, stop.y, stop.z);
        Highlighter.show(player, Collections.singletonList(pos), seconds, new Highlighter.Plan(look, config.maxParticlesPerUpdate, config.updateMillis));
        hud(player, w, Collections.singletonList(stop), seconds);
        StashRadarCommands.sound(player, look, true);
        if (look.chatResults || !look.guideBar) {
            MutableComponent line = Text.prefix(look.chat).append(Text.of(before + "Next: ", look.chat))
                    .append(Text.of(w.route.stopText(), ChatFormatting.WHITE))
                    .append(Text.of(", " + Math.round(stop.distance(x, y, z)) + " blocks " + ContainerSearch.direction(new Vec3(x, y, z), pos) + w.route.more(), ChatFormatting.GRAY));
            if (w.route.left() > 0) {
                line.append(Text.button(" [Next]", "/find next", ChatFormatting.AQUA));
            }
            Text.tell(player, line);
        }
        bar(player, w, look);
        return true;
    }

    /** Four times a second while something is lit up for this player. */
    static void tick(ServerPlayer player) {
        Walk w = WALKS.get(player.getUUID());
        if (w == null || w.level.get() != Players.level(player)) {
            return;
        }
        double x = player.getX(), y = player.getY() + 1, z = player.getZ();
        w.route.walk(x, y, z);
        StashRadarSettings.Look look = look(player);
        if (++w.ticks % 2 == 0) {
            StashRadarConfig config = StashRadar.config();
            boolean changed = false;
            for (Stop stop : w.route.near(x, y, z)) {
                int now = count(w, stop, config);
                if (now < 0 || now == stop.count) {
                    continue;
                }
                stop.count = now;
                changed = true;
                if (now == 0) {
                    Highlighter.remove(player, new BlockPos(stop.x, stop.y, stop.z));
                    if (stop == w.route.target()) {
                        if (look.autoNext) {
                            go(player, w, true, w.route.finished());
                            return;
                        }
                        Highlighter.stop(player);
                        return;
                    }
                }
            }
            if (changed && w.route.target() == null) {
                int seconds = Highlighter.secondsLeft(player);
                hud(player, w, seconds > 0 ? w.route.full() : Collections.<Stop>emptyList(), seconds);
            }
        }
        bar(player, w, look);
    }

    private static void bar(ServerPlayer player, Walk w, StashRadarSettings.Look look) {
        if (!look.guideBar || w.route.target() == null) {
            return;
        }
        lastBar = w.route.bar(player.getX(), player.getY() + 1, player.getZ(), yaw(player));
        MutableComponent line = Text.of(lastBar, look.chat);
        //#if MC >= 26.1
        player.sendOverlayMessage(line);
        //#else
        player.displayClientMessage(line, true);
        //#endif
    }

    private static float yaw(ServerPlayer player) {
        //#if MC >= 1.17
        return player.getYRot();
        //#else
        return player.yRot;
        //#endif
    }

    /** How many are there right now; -1 if that can't be seen. */
    private static int count(Walk w, Stop stop, StashRadarConfig config) {
        if (w.left != null) {
            return w.left.applyAsInt(stop);
        }
        ServerLevel level = w.level.get();
        return level == null ? -1 : ContainerSearch.countAt(level, new BlockPos(stop.x, stop.y, stop.z), stop.where, w.match, config.searchInsideItems);
    }

    private static void hud(ServerPlayer player, Walk w, List<Stop> stops, int seconds) {
        if (!StashRadar.players().isModded(player.connection)) {
            return;
        }
        if (stops.isEmpty()) {
            Text.tell(player, Text.data(PlayerSettings.HUD_KEY + "stop"));
            return;
        }
        int total = 0;
        List<ContainerSearch.Hit> hits = new ArrayList<>();
        for (Stop s : stops) {
            total += s.count;
            hits.add(new ContainerSearch.Hit(new BlockPos(s.x, s.y, s.z), s.where, s.count, 0));
        }
        Text.tell(player, Text.data(StashRadarCommands.hudData(w.route.what, total, hits, seconds, "")));
    }

    private static StashRadarSettings.Look look(ServerPlayer player) {
        return StashRadarSettings.effective(StashRadar.config(), StashRadar.players().get(player.getUUID()));
    }
}
