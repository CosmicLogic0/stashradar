package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;

import java.util.ArrayList;
import java.util.List;

/** The results HUD on 1.12.2 (1.2.0, off by default): same lines and settings as the other versions. */
final class Hud112 {

    static final class Result {
        String label = "";
        int total;
        long endMillis;
        final List<int[]> spots = new ArrayList<>();
        final List<String> list = new ArrayList<>();
    }

    static volatile Result current;
    static volatile int frames;
    static volatile int caught;

    private Hud112() {
    }

    static boolean accept(String key) {
        if (key == null || !key.startsWith(Settings112.HUD_KEY)) {
            return false;
        }
        caught++;
        if (key.equals(Settings112.HUD_KEY + "stop")) {   // 1.10.0: nothing is lit up anymore
            current = null;
            return true;
        }
        if (key.startsWith(com.cosmiclogic.stashradar.StashRadarStock.DATA, Settings112.HUD_KEY.length())) {   // 1.11.0: for the Storage screen
            StockScreen112.accept(key.substring(Settings112.HUD_KEY.length()));
            return true;
        }
        try {
            String[] parts = key.split("\\|", -1);
            Result r = new Result();
            r.label = parts[2];
            r.total = Integer.parseInt(parts[3]);
            r.endMillis = System.currentTimeMillis() + Math.max(3, Integer.parseInt(parts[4])) * 1000L;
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
        } catch (RuntimeException ignored) {
            // unreadable: ignore
        }
        return true;
    }

    static void render() {
        Minecraft mc = Minecraft.getMinecraft();
        StashRadarClientConfig c = StashRadar.clientConfig();
        Result r = current;
        if (!c.hudEnabled || r == null || mc.player == null || mc.gameSettings.hideGUI) {
            return;
        }
        long left = r.endMillis - System.currentTimeMillis();
        if (left <= 0) {
            current = null;
            return;
        }
        ScaledResolution sr = new ScaledResolution(mc);
        draw(mc.fontRenderer, c, lines(c, r, mc.player, left), sr.getScaledWidth(), sr.getScaledHeight());
        frames++;
    }

    static List<String[]> lines(StashRadarClientConfig c, Result r, EntityPlayer me, long millisLeft) {
        List<String[]> out = new ArrayList<>();
        String nearest = "";
        if (!r.spots.isEmpty() && me != null) {
            double best = Double.MAX_VALUE;
            int[] spot = null;
            for (int[] s : r.spots) {
                double d = me.getDistance(s[0] + 0.5, s[1] + 0.5, s[2] + 0.5);
                if (d < best) {
                    best = d;
                    spot = s;
                }
            }
            String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
            double angle = Math.toDegrees(Math.atan2(-(spot[0] + 0.5 - me.posX), spot[2] + 0.5 - me.posZ));
            nearest = Math.round(best) + "m " + names[(int) Math.floorMod(Math.round(angle / 45.0), 8L)];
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

    static void draw(FontRenderer font, StashRadarClientConfig c, List<String[]> lines, int screenW, int screenH) {
        if (lines.isEmpty()) {
            return;
        }
        float scale = (float) c.hudScale;
        int pad = 3, lineH = 10, w = 0;
        for (String[] l : lines) {
            w = Math.max(w, font.getStringWidth(l[0]));
        }
        int boxW = w + pad * 2, boxH = lines.size() * lineH + pad * 2 - 1;
        int sw = Math.round(boxW * scale), sh = Math.round(boxH * scale);
        boolean right = c.hudCorner.endsWith("right"), bottom = c.hudCorner.startsWith("bottom");
        int x = right ? screenW - c.hudOffsetX - sw : c.hudOffsetX;
        int y = bottom ? screenH - c.hudOffsetY - sh : c.hudOffsetY;
        x = Math.max(0, Math.min(x, Math.max(0, screenW - sw)));
        y = Math.max(0, Math.min(y, Math.max(0, screenH - sh)));
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(scale, scale, 1);
        if (c.hudBackground && c.hudOpacity > 0) {
            int alpha = Math.round(c.hudOpacity * 2.55f);
            Gui.drawRect(0, 0, boxW, boxH, (alpha << 24) | StashRadarSettings.rgb(c.hudBackgroundColor));
        }
        int text = StashRadarSettings.rgb(c.hudTextColor), accent = StashRadarSettings.rgb(c.hudAccentColor);
        for (int i = 0; i < lines.size(); i++) {
            font.drawStringWithShadow(lines.get(i)[0], pad, pad + i * lineH, lines.get(i)[1].isEmpty() ? text : accent);
        }
        GlStateManager.popMatrix();
    }
}
