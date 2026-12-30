package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarRoute;
import com.cosmiclogic.stashradar.StashRadarRoute.Stop;
import com.cosmiclogic.stashradar.StashRadarSettings;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.WorldServer;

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
public final class Guide112 {

    private static final class Walk {
        final WeakReference<WorldServer> level;
        final StashRadarRoute route;
        final Predicate<ItemStack> match;
        /** "/find place" (1.13.0): how many are left to put in. Null after a search. */
        ToIntFunction<Stop> left;
        int ticks;

        Walk(WorldServer level, StashRadarRoute route, Predicate<ItemStack> match) {
            this.level = new WeakReference<>(level);
            this.route = route;
            this.match = match;
        }
    }

    private static final Map<UUID, Walk> WALKS = new ConcurrentHashMap<>();
    /** The last line above the hotbar (self-test). */
    public static volatile String lastBar = "";

    private Guide112() {
    }

    /** Remembers what a search found, nearest first. */
    static void remember(EntityPlayerMP player, String what, List<ContainerSearch112.Hit> hits, Predicate<ItemStack> match) {
        long now = System.currentTimeMillis();
        WALKS.values().removeIf(w -> now - w.route.madeMillis > StashRadarRoute.KEEP_MILLIS || w.level.get() == null);
        List<Stop> stops = new ArrayList<>();
        for (ContainerSearch112.Hit h : hits) {
            stops.add(new Stop(h.pos.getX(), h.pos.getY(), h.pos.getZ(), h.blockId, h.count));
        }
        WALKS.put(player.getUniqueID(), new Walk(player.getServerWorld(), new StashRadarRoute(what, stops, now), match));
    }

    /** Remembers where the player's things belong (1.13.0): the stops count what is left to put in. */
    static void rememberPlaces(EntityPlayerMP player, List<Stop> stops, ToIntFunction<Stop> left) {
        remember(player, "to put away", Collections.<ContainerSearch112.Hit>emptyList(), stack -> false);
        StashRadarRoute route = new StashRadarRoute("to put away", stops, System.currentTimeMillis());
        route.putting = true;
        Walk w = new Walk(player.getServerWorld(), route, stack -> false);
        w.left = left;
        WALKS.put(player.getUniqueID(), w);
    }

    static void forget(EntityPlayerMP player) {
        WALKS.remove(player.getUniqueID());
    }

    /** What the player is walking, or null (also read by the tests). */
    public static StashRadarRoute route(EntityPlayerMP player) {
        Walk w = WALKS.get(player.getUniqueID());
        return w == null ? null : w.route;
    }

    /** "/find next" */
    static void next(EntityPlayerMP player) {
        Walk w = WALKS.get(player.getUniqueID());
        if (w == null || System.currentTimeMillis() - w.route.madeMillis > StashRadarRoute.KEEP_MILLIS) {
            say(player, "Search for something first, then /find next takes you from one container to the next.");
        } else if (w.level.get() != player.getServerWorld()) {
            say(player, "Your last search was in another dimension.");
        } else {
            go(player, w, Highlighter112.current(player) != null, "");
        }
    }

    /** "/find stop": nothing glows anymore. */
    static void stop(EntityPlayerMP player) {
        boolean lit = Highlighter112.current(player) != null;
        Highlighter112.stop(player);
        forget(player);
        hudOff(player);
        say(player, lit ? "Highlight turned off." : "Nothing is lit up right now.");
    }

    private static void say(EntityPlayerMP player, String text) {
        player.sendMessage(Text112.prefix(Text112.accent(look(player).chat)).appendSibling(Text112.of(text, TextFormatting.GRAY)));
    }

    private static void hudOff(EntityPlayerMP player) {
        if (StashRadar.players().isModded(player.connection)) {
            player.sendMessage(new net.minecraft.util.text.TextComponentTranslation(Settings112.HUD_KEY + "stop"));
        }
    }

    /** Lights up the next stop and says where it is. False after the last one. */
    private static boolean go(EntityPlayerMP player, Walk w, boolean lit, String before) {
        StashRadarConfig config = StashRadar.config();
        StashRadarSettings.Look look = look(player);
        double x = player.posX, y = player.posY + 1, z = player.posZ;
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
            Highlighter112.stop(player);
            hud(player, w, Collections.<Stop>emptyList(), 0);
            player.sendMessage(Text112.prefix(Text112.accent(look.chat)).appendSibling(Text112.of(before + w.route.done(), TextFormatting.GRAY)));
            return false;
        }
        int seconds = Math.min(Math.max(look.seconds, StashRadarRoute.LIT_SECONDS), Math.max(look.seconds, config.maxHighlightSeconds));
        BlockPos pos = new BlockPos(stop.x, stop.y, stop.z);
        Highlighter112.show(player, Collections.singletonList(pos), seconds, new Highlighter112.Plan(look, config.maxParticlesPerUpdate, config.updateMillis));
        hud(player, w, Collections.singletonList(stop), seconds);
        Settings112.sound(player, look, true);
        if (look.chatResults || !look.guideBar) {
            ITextComponent line = Text112.prefix(Text112.accent(look.chat)).appendSibling(Text112.of(before + "Next: ", Text112.accent(look.chat)))
                    .appendSibling(Text112.of(w.route.stopText(), TextFormatting.WHITE))
                    .appendSibling(Text112.of(", " + Math.round(stop.distance(x, y, z)) + " blocks " + ContainerSearch112.direction(new Vec3d(x, y, z), pos) + w.route.more(), TextFormatting.GRAY));
            if (w.route.left() > 0) {
                line.appendSibling(Text112.button(" [Next]", "/find next", TextFormatting.AQUA));
            }
            player.sendMessage(line);
        }
        bar(player, w, look);
        return true;
    }

    /** Four times a second while something is lit up for this player. */
    static void tick(EntityPlayerMP player) {
        Walk w = WALKS.get(player.getUniqueID());
        if (w == null || w.level.get() != player.getServerWorld()) {
            return;
        }
        double x = player.posX, y = player.posY + 1, z = player.posZ;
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
                    Highlighter112.remove(player, new BlockPos(stop.x, stop.y, stop.z));
                    if (stop == w.route.target()) {
                        if (look.autoNext) {
                            go(player, w, true, w.route.finished());
                            return;
                        }
                        Highlighter112.stop(player);
                        return;
                    }
                }
            }
            if (changed && w.route.target() == null) {
                int seconds = Highlighter112.secondsLeft(player);
                hud(player, w, seconds > 0 ? w.route.full() : Collections.<Stop>emptyList(), seconds);
            }
        }
        bar(player, w, look);
    }

    private static void bar(EntityPlayerMP player, Walk w, StashRadarSettings.Look look) {
        if (!look.guideBar || w.route.target() == null) {
            return;
        }
        lastBar = w.route.bar(player.posX, player.posY + 1, player.posZ, player.rotationYaw);
        ITextComponent line = Text112.of(lastBar, Text112.accent(look.chat));
        player.sendStatusMessage(line, true);
    }

    /** How many are there right now; -1 if that can't be seen. */
    private static int count(Walk w, Stop stop, StashRadarConfig config) {
        if (w.left != null) {
            return w.left.applyAsInt(stop);
        }
        WorldServer level = w.level.get();
        return level == null ? -1 : ContainerSearch112.countAt(level, new BlockPos(stop.x, stop.y, stop.z), stop.where, w.match, config.searchInsideItems);
    }

    private static void hud(EntityPlayerMP player, Walk w, List<Stop> stops, int seconds) {
        if (!StashRadar.players().isModded(player.connection)) {
            return;
        }
        if (stops.isEmpty()) {
            hudOff(player);
            return;
        }
        int total = 0;
        List<ContainerSearch112.Hit> hits = new ArrayList<>();
        for (Stop s : stops) {
            total += s.count;
            hits.add(new ContainerSearch112.Hit(new BlockPos(s.x, s.y, s.z), s.where, s.count, 0));
        }
        Settings112.hud(player, w.route.what, total, hits, seconds);
    }

    private static StashRadarSettings.Look look(EntityPlayerMP player) {
        return StashRadarSettings.effective(StashRadar.config(), StashRadar.players().get(player.getUniqueID()));
    }
}
