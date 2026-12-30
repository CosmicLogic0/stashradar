package com.cosmiclogic.stashradar.pageshots;

import com.cosmiclogic.stashradar.client.SearchScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** Touches Stash Radar's own classes; only loaded in mode "mod" (the plugin run has no Stash Radar mod). */
final class ModOnly {

    private static double guiX, guiY;

    private ModOnly() {
    }

    /** Opens the real Storage screen (1.11.0). */
    static void openStorage() {
        Minecraft.getInstance().setScreen(new com.cosmiclogic.stashradar.client.StockScreen());
    }

    /** The names on the open Storage screen. */
    static String stored() {
        try {
            Field f = com.cosmiclogic.stashradar.client.StockScreen.class.getDeclaredField("rows");
            f.setAccessible(true);
            StringBuilder sb = new StringBuilder();
            for (Object kind : (List<?>) f.get(Minecraft.getInstance().screen)) {
                sb.append(kind.getClass().getField("name").get(kind)).append(' ').append(kind.getClass().getField("count").get(kind)).append(", ");
            }
            return sb.toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "not readable: " + e;
        }
    }

    /** Opens the real search screen (what the K key opens) with this text typed in. */
    static void openSearch(String query, int range) {
        try {
            Field q = SearchScreen.class.getDeclaredField("lastQuery");
            q.setAccessible(true);
            q.set(null, query);
            Field r = SearchScreen.class.getDeclaredField("lastRange");
            r.setAccessible(true);
            r.setInt(null, range);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        Minecraft.getInstance().setScreen(new SearchScreen());
        PageShots.LOG.info("SRSHOT search screen '{}' range {}", query, range);
    }

    /** Moves the real mouse pointer over the suggestion row with this name (the row lights up). */
    static void hover(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof SearchScreen screen)) {
            throw new IllegalStateException("search screen not open");
        }
        try {
            Field f = SearchScreen.class.getDeclaredField("results");
            f.setAccessible(true);
            List<?> results = (List<?>) f.get(screen);
            int row = -1;
            for (int i = 0; i < results.size(); i++) {
                Object e = results.get(i);
                Field n = e.getClass().getDeclaredField("name");
                n.setAccessible(true);
                if (name.equals(n.get(e))) {
                    row = i;
                    break;
                }
            }
            if (row < 0) {
                throw new IllegalStateException("no row named " + name);
            }
            Method top = SearchScreen.class.getDeclaredMethod("listTop");
            top.setAccessible(true);
            int listTop = (int) top.invoke(screen);
            guiX = screen.width / 2.0 - 60;
            guiY = listTop + row * 20 + 10;
            double scale = mc.getWindow().getGuiScale();
            GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), guiX * scale, guiY * scale);
            for (String fn : new String[]{"xpos", "ypos"}) {
                Field mf = MouseHandler.class.getDeclaredField(fn);
                mf.setAccessible(true);
                mf.setDouble(mc.mouseHandler, fn.equals("xpos") ? guiX * scale : guiY * scale);
            }
            PageShots.LOG.info("SRSHOT mouse over row {} '{}'", row, name);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** False when the open search screen says the server has no Stash Radar. */
    static boolean searchAvailable() {
        try {
            Field f = SearchScreen.class.getDeclaredField("available");
            f.setAccessible(true);
            return f.getBoolean(Minecraft.getInstance().screen);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Mouse over the "Search item names for ..." button under the search box. */
    static void hoverTextButton() {
        Minecraft mc = Minecraft.getInstance();
        moveMouse(mc.screen.width / 2.0, 66);
    }

    /** Mouse over the "Glow through walls" setting (right column, 4th row). */
    static void hoverGlowSetting() {
        Minecraft mc = Minecraft.getInstance();
        moveMouse(mc.screen.width / 2.0 + 85, 130);
    }

    private static void moveMouse(double x, double y) {
        Minecraft mc = Minecraft.getInstance();
        guiX = x;
        guiY = y;
        double scale = mc.getWindow().getGuiScale();
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), x * scale, y * scale);
        try {
            for (String fn : new String[]{"xpos", "ypos"}) {
                Field mf = MouseHandler.class.getDeclaredField(fn);
                mf.setAccessible(true);
                mf.setDouble(mc.mouseHandler, fn.equals("xpos") ? x * scale : y * scale);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Opens the settings screen on a page, with a theme picked and some choices made (nothing is saved). */
    static void openSettingsPage(int page, String theme, boolean hud) {
        com.cosmiclogic.stashradar.client.ConfigScreen screen = new com.cosmiclogic.stashradar.client.ConfigScreen(null);
        com.cosmiclogic.stashradar.client.ConfigScreen.Working w = screen.working();
        com.cosmiclogic.stashradar.client.ConfigScreen.applyTheme(w, com.cosmiclogic.stashradar.StashRadarSettings.theme(theme));
        if (page == 1) {
            // Outline page: bigger, denser dust, so the preview visibly differs from the Colors page shot
            w.look.put("particleSize", "2.0");
            w.look.put("particleSpacing", "0.1");
        }
        if (hud) {
            w.client.put("hudEnabled", "true");
            w.client.put("hudCorner", "top_right");
            w.client.put("hudOffsetX", "8");
            w.client.put("hudOffsetY", "8");
            w.client.put("hudScale", "1.0");
            w.client.put("hudOpacity", "60");
        }
        Minecraft.getInstance().setScreen(screen);
        screen.go(page);
        PageShots.LOG.info("SRSHOT settings page {} theme {}", page, theme);
    }

    /** Mouse over a settings row's label (its explanation shows at the bottom). */
    static void hoverSettingRow(int row) {
        Minecraft mc = Minecraft.getInstance();
        int left = Math.max(4, mc.screen.width / 2 - 118 - 92 - 4);
        moveMouse(left + 30, 42 + row * 21 + 8);
    }

    /** Turns the HUD on and picks an outline color and particle, like a player who used the settings screen before. */
    static void myLook() {
        com.cosmiclogic.stashradar.StashRadarClientConfig c = com.cosmiclogic.stashradar.StashRadar.clientConfig();
        c.hudEnabled = true;
        c.look.put("highlightColor", "#FF8800");
        c.look.put("particleType", "flame");
        com.cosmiclogic.stashradar.StashRadar.saveClientConfig();
    }

    /** What Save does: sends the look to the server. */
    static void sendLook() {
        call(com.cosmiclogic.stashradar.client.StashRadarClient.class, "sync", null,
                new Class<?>[]{Minecraft.class, boolean.class}, Minecraft.getInstance(), true);
    }

    private static void call(Class<?> owner, String name, Object on, Class<?>[] types, Object... args) {
        try {
            Method m = owner.getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(on, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hud() {
        com.cosmiclogic.stashradar.client.Hud.Result r = com.cosmiclogic.stashradar.client.Hud.current();
        return r == null ? "nothing" : r.total + " " + r.label + " in " + r.spots.size() + " spots";
    }

    static boolean hudHasResults(String label) {
        com.cosmiclogic.stashradar.client.Hud.Result r = com.cosmiclogic.stashradar.client.Hud.current();
        return r != null && r.total > 0 && r.spots.size() > 0 && r.label.equals(label);
    }

    static int hudFrames() {
        return com.cosmiclogic.stashradar.client.Hud.frames;
    }

    static void openSettings() {
        Minecraft.getInstance().setScreen(new com.cosmiclogic.stashradar.client.ConfigScreen(null));
    }

    static boolean settingsOpen() {
        return Minecraft.getInstance().screen instanceof com.cosmiclogic.stashradar.client.ConfigScreen;
    }

    /** Left click where the mouse is (after hover): the search screen picks that row and sends /find. */
    static void click() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            mc.screen.mouseClicked(guiX, guiY, 0);
            PageShots.LOG.info("SRSHOT clicked at {} {}", guiX, guiY);
        }
    }
}
