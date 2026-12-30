package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * The results panel (1.2.0, off by default). It shows what the server found for the last search: the item, how
 * many and where, distance and direction to the nearest one, and the time left. The server sends the data only
 * to games that have the mod (see PlayerSettings.HUD_KEY).
 */
public final class Hud {

    /** One search result as the HUD knows it. */
    public static final class Result {
        public String label = "";
        public int total;
        public long endMillis;
        public final List<int[]> spots = new ArrayList<>();   // x, y, z, count
        /** After a list search (1.7.0): "Diamond x12", "Oak Planks 40/64". */
        public final List<String> list = new ArrayList<>();
    }

    private static volatile Result current;
    /** How many HUD frames were drawn (client test). */
    public static volatile int frames;
    /** How many HUD data messages were caught and hidden from chat (client test). */
    public static volatile int caught;

    private Hud() {
    }

    public static Result current() {
        return current;
    }

    /** Reads a HUD data message ("stashradar.hud|v1|label|total|seconds|x,y,z,n;..."). False if it isn't one. */
    public static boolean accept(String key) {
        if (key == null || !key.startsWith("stashradar.hud|")) {
            return false;
        }
        caught++;
        if (key.equals("stashradar.hud|stop")) {   // 1.10.0: nothing is lit up anymore
            current = null;
            return true;
        }
        if (key.startsWith("list|", 15)) {   // 1.11.0: for the Storage screen
            StockScreen.accept(key.substring(15));
            return true;
        }
        try {
            String[] parts = key.split("\\|", -1);
            Result r = new Result();
            r.label = parts[2];
            r.total = Integer.parseInt(parts[3]);
            int seconds = Integer.parseInt(parts[4]);
            r.endMillis = System.currentTimeMillis() + Math.max(3, seconds) * 1000L;
            if (parts.length > 5 && !parts[5].isEmpty()) {
                for (String spot : parts[5].split(";")) {
                    String[] n = spot.split(",");
                    r.spots.add(new int[]{Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]), Integer.parseInt(n[3])});
                }
            }
            if (parts.length > 6) {
                r.list.addAll(com.cosmiclogic.stashradar.StashRadarLists.hudLines(parts[6]));
            }
            current = r;
        } catch (RuntimeException bad) {
            StashRadar.LOG.debug("Stash Radar HUD: unreadable data {}", key);
        }
        return true;
    }

    public static void clear() {
        current = null;
    }

    /** Called by the loader's HUD hook every frame. */
    public static void render(Draw d) {
        StashRadarClient.watchKeys();
        Minecraft mc = Minecraft.getInstance();
        StashRadarClientConfig c = StashRadar.clientConfig();
        Result r = current;
        //#if MC >= 26.2
        // (26.2+: the loader only draws HUD layers while the GUI is shown, F1 included)
        if (!c.hudEnabled || r == null || mc.player == null) {
        //#else
        if (!c.hudEnabled || r == null || mc.player == null || mc.options.hideGui) {
        //#endif
            return;
        }
        long left = r.endMillis - System.currentTimeMillis();
        if (left <= 0) {
            current = null;
            return;
        }
        draw(d, c, lines(c, r, mc.player, left), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        frames++;
    }

    /** The text lines for a result (also used by the settings preview with sample data). */
    public static List<String[]> lines(StashRadarClientConfig c, Result r, Player me, long millisLeft) {
        List<String[]> out = new ArrayList<>();   // {text, "accent" or ""}
        String nearest = "";
        if (!r.spots.isEmpty() && me != null) {
            int[] best = null;
            double bestD = Double.MAX_VALUE;
            for (int[] s : r.spots) {
                double dx = s[0] + 0.5 - me.getX(), dz = s[2] + 0.5 - me.getZ(), dy = s[1] + 0.5 - me.getY();
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist < bestD) {
                    bestD = dist;
                    best = s;
                }
            }
            nearest = Math.round(bestD) + "m " + direction(best[0] + 0.5 - me.getX(), best[2] + 0.5 - me.getZ());
        } else if (!r.spots.isEmpty()) {
            nearest = "6m NE";
        }
        String time = Math.max(0, (millisLeft + 999) / 1000) + "s";
        if (r.total == 0 && r.list.isEmpty()) {
            out.add(new String[]{"No " + r.label + " nearby", "accent"});
            return out;
        }
        if (c.hudCompact) {
            StringBuilder sb = new StringBuilder();
            if (c.hudShowItem) {
                sb.append(r.label);
            }
            if (c.hudShowCount) {
                sb.append(sb.length() > 0 ? " x" : "x").append(r.total);
            }
            if (c.hudShowNearest && !nearest.isEmpty()) {
                sb.append(sb.length() > 0 ? " · " : "").append(nearest);
            }
            if (c.hudShowTime) {
                sb.append(sb.length() > 0 ? " · " : "").append(time);
            }
            if (sb.length() > 0) {
                out.add(new String[]{sb.toString(), "accent"});
            }
            return out;
        }
        if (c.hudShowItem) {
            out.add(new String[]{r.label, "accent"});
            for (String entry : r.list) {
                out.add(new String[]{" " + entry, ""});   // a list search (1.7.0)
            }
        }
        if (c.hudShowCount && r.total > 0) {
            out.add(new String[]{r.total + " in " + r.spots.size() + (r.spots.size() == 1 ? " container" : " containers"), ""});
        }
        if (c.hudShowNearest && !nearest.isEmpty()) {
            out.add(new String[]{"Nearest: " + nearest, ""});
        }
        if (c.hudShowTime) {
            out.add(new String[]{time + " left", ""});
        }
        return out;
    }

    /** Draws the panel in its corner. Returns {x0, y0, x1, y1} in screen pixels (for the preview and tests). */
    public static int[] draw(Draw d, StashRadarClientConfig c, List<String[]> lines, int screenW, int screenH) {
        if (lines.isEmpty()) {
            return new int[4];
        }
        float scale = (float) c.hudScale;
        int pad = 3, lineH = 10;
        int w = 0;
        for (String[] l : lines) {
            w = Math.max(w, d.width(l[0]));
        }
        int boxW = w + pad * 2, boxH = lines.size() * lineH + pad * 2 - 1;
        int sw = Math.round(boxW * scale), sh = Math.round(boxH * scale);
        boolean right = c.hudCorner.endsWith("right"), bottom = c.hudCorner.startsWith("bottom");
        int x = right ? screenW - c.hudOffsetX - sw : c.hudOffsetX;
        int y = bottom ? screenH - c.hudOffsetY - sh : c.hudOffsetY;
        x = Math.max(0, Math.min(x, Math.max(0, screenW - sw)));
        y = Math.max(0, Math.min(y, Math.max(0, screenH - sh)));
        int text = StashRadarSettings.rgb(c.hudTextColor), accent = StashRadarSettings.rgb(c.hudAccentColor);
        d.push(x, y, scale);
        if (c.hudBackground && c.hudOpacity > 0) {
            int alpha = Math.round(c.hudOpacity * 2.55f);
            d.fill(0, 0, boxW, boxH, (alpha << 24) | StashRadarSettings.rgb(c.hudBackgroundColor));
        }
        for (int i = 0; i < lines.size(); i++) {
            String[] l = lines.get(i);
            d.text(l[0], pad, pad + i * lineH, l[1].isEmpty() ? text : accent, true);
        }
        d.pop();
        return new int[]{x, y, x + sw, y + sh};
    }

    static String direction(double dx, double dz) {
        String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        double angle = Math.toDegrees(Math.atan2(-dx, dz));   // 0 = south, like Minecraft's yaw
        int i = (int) Math.floorMod(Math.round(angle / 45.0), 8L);
        return names[i];
    }
}
