package com.cosmiclogic.stashradar.search;

import com.cosmiclogic.stashradar.StashRadarSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Outlines the found containers with particles (the player's chosen type) that only the searching player receives, so it
 * works for players without the mod too. Far-away results also get a glowing outline through walls
 * (see {@link Glow}). A tiny timer thread asks the server thread to redraw every half second until the
 * highlight time runs out (no loader-specific tick events needed).
 */
public final class Highlighter {

    /** Within this distance (blocks) the glow is taken away again, so the player can open the container. */
    static final double GLOW_MIN_DISTANCE = 5.5;
    /** How a highlight is drawn, worked out once from the player's look (also read by the self-test). */
    public static final class Plan {
        public final String style;
        public final String particle;
        public final int rgb;
        public final float size;
        public final double spacing;
        public final int budget;
        public final long everyMillis;
        public final boolean glow;
        public final int glowColor;
        final ParticleOptions options;
        /** Particles sent in the last redraw (self-test). */
        public volatile int lastPoints;
        public volatile int draws;

        public Plan(StashRadarSettings.Look look, int budget, long everyMillis) {
            this.style = look.style;
            this.particle = Particles.available(look.particle);
            boolean lines = "lines".equals(look.style);
            this.rgb = look.outline;
            this.size = (float) (lines && "dust".equals(particle) ? StashRadarSettings.LINE_SIZE : look.size);
            this.spacing = lines ? StashRadarSettings.LINE_SPACING : look.spacing;
            this.budget = budget;
            this.everyMillis = everyMillis;
            this.glow = look.glowThroughWalls;
            this.glowColor = look.glow;
            this.options = "off".equals(look.style) ? null : Particles.of(particle, rgb, size);
        }
    }

    private static final class Highlight {
        final MinecraftServer server;
        final ServerLevel level;
        final List<BlockPos> positions;
        final Plan plan;
        final long endMillis;
        long nextDraw;
        final Map<BlockPos, Glow.Ghost> ghosts = new HashMap<>();
        final Set<BlockPos> shown = new HashSet<>();
        boolean teamSent;

        Highlight(MinecraftServer server, ServerLevel level, List<BlockPos> positions, Plan plan, long endMillis) {
            this.server = server;
            this.level = level;
            this.positions = positions;
            this.plan = plan;
            this.endMillis = endMillis;
        }
    }

    /** The timer checks every quarter second; each highlight redraws at its own pace (updateMillis). */
    static final long TICK_MILLIS = 250;

    /** Called on the server thread every tick of the timer for each player with a highlight (1.10.0, see Guide). */
    public static volatile java.util.function.Consumer<ServerPlayer> eachTick;

    private static final Map<UUID, Highlight> ACTIVE = new ConcurrentHashMap<>();
    private static ScheduledExecutorService timer;

    private Highlighter() {
    }

    /** Runs on the server thread. Replaces the player's previous highlight. */
    public static Plan show(ServerPlayer player, List<BlockPos> positions, int seconds, Plan plan) {
        stop(player);
        if (positions.isEmpty()) {
            return plan;
        }
        Highlight h = new Highlight(Players.server(player), Players.level(player), new ArrayList<>(positions),
                plan, System.currentTimeMillis() + seconds * 1000L);
        h.nextDraw = System.currentTimeMillis() + plan.everyMillis - TICK_MILLIS / 2;
        ACTIVE.put(player.getUUID(), h);
        draw(player.getUUID());
        startTimer();
        return plan;
    }

    /** The plan of the player's current highlight, or null (self-test). */
    public static Plan current(ServerPlayer player) {
        Highlight h = ACTIVE.get(player.getUUID());
        return h == null ? null : h.plan;
    }

    /** How many players have a highlight right now (used by the self-test). */
    public static int activeCount() {
        return ACTIVE.size();
    }

    /** Runs on the server thread: ends the player's highlight and takes the glow away. */
    public static void stop(ServerPlayer player) {
        Highlight h = ACTIVE.remove(player.getUUID());
        if (h != null) {
            hideAll(player, h);
        }
    }

    /** Seconds until the player's highlight ends, 0 without one. */
    public static int secondsLeft(ServerPlayer player) {
        Highlight h = ACTIVE.get(player.getUUID());
        return h == null ? 0 : (int) Math.max(0, (h.endMillis - System.currentTimeMillis() + 999) / 1000);
    }

    /** Runs on the server thread: this container stops glowing, the others stay (1.10.0). */
    public static void remove(ServerPlayer player, BlockPos pos) {
        Highlight h = ACTIVE.get(player.getUUID());
        if (h == null || !h.positions.remove(pos)) {
            return;
        }
        if (h.positions.isEmpty()) {
            stop(player);
        } else if (h.shown.remove(pos)) {
            Glow.hide(player, h.ghosts.get(pos).id);
        }
    }

    /** Is this container lit up for the player? (self-test) */
    public static boolean shows(ServerPlayer player, BlockPos pos) {
        Highlight h = ACTIVE.get(player.getUUID());
        return h != null && h.positions.contains(pos);
    }

    private static void hideAll(ServerPlayer player, Highlight h) {
        int[] ids = new int[h.shown.size()];
        int i = 0;
        for (BlockPos pos : h.shown) {
            ids[i++] = h.ghosts.get(pos).id;
        }
        h.shown.clear();
        try {
            Glow.hide(player, ids);
            if (h.teamSent) {
                Glow.uncolor(player);
            }
        } catch (Throwable ignored) {
            // the player just left
        }
    }

    private static synchronized void startTimer() {
        if (timer != null) {
            return;
        }
        timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Stash Radar highlighter");
            t.setDaemon(true);
            return t;
        });
        timer.scheduleAtFixedRate(Highlighter::tick, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS);
    }

    private static void tick() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Highlight> e : ACTIVE.entrySet()) {
            final Highlight h = e.getValue();
            final UUID id = e.getKey();
            if (!h.server.isRunning()) {
                ACTIVE.remove(id, h);
                continue;
            }
            if (now > h.endMillis) {
                h.server.execute(() -> {
                    if (ACTIVE.remove(id, h)) {
                        ServerPlayer player = h.server.getPlayerList().getPlayer(id);
                        if (player != null) {
                            hideAll(player, h);
                        }
                    }
                });
                continue;
            }
            final java.util.function.Consumer<ServerPlayer> each = eachTick;
            if (each != null) {
                h.server.execute(() -> {
                    ServerPlayer player = ACTIVE.get(id) == h ? h.server.getPlayerList().getPlayer(id) : null;
                    if (player != null) {
                        each.accept(player);
                    }
                });
            }
            if (now >= h.nextDraw) {
                h.nextDraw = now + h.plan.everyMillis - TICK_MILLIS / 2;
                h.server.execute(() -> draw(id));
            }
        }
    }

    /** Runs on the server thread. */
    private static void draw(UUID id) {
        Highlight h = ACTIVE.get(id);
        if (h == null) {
            return;
        }
        ServerPlayer player = h.server.getPlayerList().getPlayer(id);
        if (player == null || Players.level(player) != h.level) {
            ACTIVE.remove(id, h);   // left or changed dimension: their game already forgot the glow
            return;
        }
        Plan plan = h.plan;
        int points = 0;
        if (plan.options != null) {
            int perEdge = StashRadarSettings.perEdge(plan.spacing, h.positions.size(), plan.budget);
            for (BlockPos pos : h.positions) {
                points += box(player, h.level, plan.options, pos, perEdge);
            }
        }
        if (plan.glow) {
            for (BlockPos pos : h.positions) {
                glow(player, h, pos);
            }
        }
        plan.lastPoints = points;
        plan.draws++;
    }

    private static void glow(ServerPlayer player, Highlight h, BlockPos pos) {
        double far = GLOW_MIN_DISTANCE * GLOW_MIN_DISTANCE;
        boolean wanted = player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > far;
        try {
            if (wanted && !h.shown.contains(pos)) {
                Glow.Ghost ghost = h.ghosts.get(pos);
                if (ghost == null) {
                    ghost = Glow.build(h.level, pos);
                    h.ghosts.put(pos, ghost);
                }
                if (!h.teamSent && h.plan.glowColor != 0xFFFFFF) {
                    // Colored glow: a team that only this player's game knows about (white needs no team).
                    List<String> members = new ArrayList<>();
                    for (BlockPos p : h.positions) {
                        Glow.Ghost g = h.ghosts.get(p);
                        if (g == null) {
                            g = Glow.build(h.level, p);
                            h.ghosts.put(p, g);
                        }
                        members.add(g.uuid);
                    }
                    Glow.color(player, members, StashRadarSettings.nearestChatColor(h.plan.glowColor));
                    h.teamSent = true;
                }
                Glow.show(player, ghost);
                h.shown.add(pos);
            } else if (!wanted && h.shown.remove(pos)) {
                Glow.hide(player, h.ghosts.get(pos).id);
            }
        } catch (Throwable t) {
            // Never let the extra outline break the search; particles still work.
            com.cosmiclogic.stashradar.StashRadar.LOG.debug("Stash Radar glow skipped: {}", t.toString());
        }
    }

    /**
     * The 8 corners plus {@code perEdge} evenly spaced points on each of the 12 edges. Few results get a dense
     * outline; many results share the same particle budget, so a big search never floods the connection.
     */
    public static List<double[]> outline(BlockPos pos, int perEdge) {
        double x0 = pos.getX() - 0.02, y0 = pos.getY() - 0.02, z0 = pos.getZ() - 0.02;
        double x1 = pos.getX() + 1.02, y1 = pos.getY() + 1.02, z1 = pos.getZ() + 1.02;
        List<double[]> points = new ArrayList<>();
        double[] xs = {x0, x1}, ys = {y0, y1}, zs = {z0, z1};
        for (double x : xs) for (double y : ys) for (double z : zs) points.add(new double[]{x, y, z});
        for (int i = 1; i <= perEdge; i++) {
            double t = i / (double) (perEdge + 1);
            double x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t, z = z0 + (z1 - z0) * t;
            for (double a : ys) for (double b : zs) points.add(new double[]{x, a, b});
            for (double a : xs) for (double b : zs) points.add(new double[]{a, y, b});
            for (double a : xs) for (double b : ys) points.add(new double[]{a, b, z});
        }
        return points;
    }

    private static int box(ServerPlayer player, ServerLevel level, ParticleOptions particle, BlockPos pos, int perEdge) {
        List<double[]> points = outline(pos, perEdge);
        for (double[] p : points) {
            //#if MC >= 1.21.4
            level.sendParticles(player, particle, true, true, p[0], p[1], p[2], 1, 0, 0, 0, 0);
            //#else
            level.sendParticles(player, particle, true, p[0], p[1], p[2], 1, 0, 0, 0, 0);
            //#endif
        }
        return points.size();
    }

    public static int parseColor(String hex, int fallback) {
        try {
            String h = hex.trim();
            if (h.startsWith("#")) {
                h = h.substring(1);
            }
            return Integer.parseInt(h, 16) & 0xFFFFFF;
        } catch (Exception e) {
            return fallback;
        }
    }
}
