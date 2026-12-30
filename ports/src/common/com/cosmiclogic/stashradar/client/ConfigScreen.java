package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSettings.Kind;
import com.cosmiclogic.stashradar.StashRadarSettings.Setting;
//#if MC >= 26.1
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 1.20
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Settings screen (1.2.0): Mods list → Stash Radar → Config, or "Settings" in the search screen. Pages for colors,
 * particles, the HUD, behavior and this world's server settings, a live preview on the right, and Reset to
 * defaults. Nothing is written until Save; a value that isn't valid is named and nothing is saved.
 *
 * <ul>
 *   <li>My look (colors, particles, sounds): sent to every server with Stash Radar; empty = the server's default</li>
 *   <li>HUD and recent searches: only on this game (config/stashradar-client.json)</li>
 *   <li>World pages: config/stashradar.json, used by single-player and LAN worlds (a server has its own)</li>
 * </ul>
 */
public class ConfigScreen extends Screen {

    enum Store { CLIENT, LOOK, SERVER, THEME, CONTROLS }

    /** One row: where its value lives and which setting it is. */
    static final class Row {
        final Store store;
        final Setting setting;

        Row(Store store, Setting setting) {
            this.store = store;
            this.setting = setting;
        }

        String key() {
            return setting == null ? store.name().toLowerCase(Locale.ROOT) : setting.key;
        }
    }

    /** The values being edited, as text, shared by every page until Save or Cancel. */
    public static final class Working {
        public final Map<String, String> client = new LinkedHashMap<>();
        public final Map<String, String> look = new LinkedHashMap<>();
        public final Map<String, String> server = new LinkedHashMap<>();
        String message;
        boolean messageIsProblem;
        int themeIndex = -1;

        static Working load() {
            Working w = new Working();
            StashRadarClientConfig c = StashRadar.clientConfig();
            for (Setting s : StashRadarSettings.CLIENT) {
                w.client.put(s.key, StashRadarSettings.getText(c, s));
            }
            for (Setting s : StashRadarSettings.LOOK) {
                String v = c.look.get(s.key);
                w.look.put(s.key, v == null ? "" : v);
            }
            StashRadarConfig sc = StashRadar.config();
            for (Setting s : StashRadarSettings.SERVER) {
                if (s.kind != Kind.LIST) {
                    w.server.put(s.key, StashRadarSettings.getText(sc, s));
                }
            }
            return w;
        }

        /** Reset to defaults: built-in defaults everywhere; my look goes back to "server default". */
        public void reset() {
            for (Setting s : StashRadarSettings.CLIENT) {
                client.put(s.key, s.def);
            }
            for (Setting s : StashRadarSettings.LOOK) {
                look.put(s.key, "");
            }
            for (Setting s : StashRadarSettings.SERVER) {
                if (s.kind != Kind.LIST) {
                    server.put(s.key, s.def);
                }
            }
            themeIndex = -1;
        }

        Map<String, String> map(Store store) {
            return store == Store.CLIENT ? client : store == Store.LOOK ? look : server;
        }

        /** The value the preview should show: my choice, else this world's default, else the built-in default. */
        String shown(String key) {
            String mine = look.get(key);
            if (mine != null && !mine.trim().isEmpty()) {
                Setting s = StashRadarSettings.find(StashRadarSettings.LOOK, key);
                String ok = s == null ? null : s.normalize(mine);
                if (ok != null) {
                    return ok;
                }
            }
            String world = server.get(key);
            Setting s = StashRadarSettings.find(StashRadarSettings.SERVER, key);
            String ok = s == null || world == null ? null : s.normalize(world);
            if (ok != null) {
                return ok;
            }
            Setting l = StashRadarSettings.find(StashRadarSettings.LOOK, key);
            return l != null ? l.def : s != null ? s.def : "";
        }

        /**
         * Checks every value and, if all are fine, writes them (client file, my look, world file).
         * Returns null when saved, else what is wrong.
         */
        public String save() {
            StashRadarClientConfig c = new StashRadarClientConfig();
            for (Setting s : StashRadarSettings.CLIENT) {
                if (!StashRadarSettings.setText(c, s, client.get(s.key))) {
                    return problem(s, client.get(s.key));
                }
            }
            Map<String, String> myLook = new LinkedHashMap<>();
            for (Setting s : StashRadarSettings.LOOK) {
                String v = look.get(s.key);
                if (v == null || v.trim().isEmpty()) {
                    continue;
                }
                String ok = s.normalize(v);
                if (ok == null) {
                    return problem(s, v);
                }
                myLook.put(s.key, ok);
            }
            StashRadarConfig probe = new StashRadarConfig();
            for (Setting s : StashRadarSettings.SERVER) {
                if (s.kind != Kind.LIST && !StashRadarSettings.setText(probe, s, server.get(s.key))) {
                    return problem(s, server.get(s.key));
                }
            }
            // All valid: copy into the live configs.
            StashRadarClientConfig live = StashRadar.clientConfig();
            for (Setting s : StashRadarSettings.CLIENT) {
                StashRadarSettings.setText(live, s, client.get(s.key));
            }
            live.look.clear();
            live.look.putAll(myLook);
            StashRadar.saveClientConfig();
            StashRadarConfig world = StashRadar.config();
            for (Setting s : StashRadarSettings.SERVER) {
                if (s.kind != Kind.LIST) {
                    StashRadarSettings.setText(world, s, server.get(s.key));
                }
            }
            StashRadar.saveConfig();
            return null;
        }

        private static String problem(Setting s, String value) {
            return SearchScreen.tr("screen.stashradar.config.badValue", SearchScreen.tr("config.stashradar." + s.key),
                    value == null ? "" : value, s.describe()).getString();
        }
    }

    /** The pages, in order. */
    static final List<List<Row>> PAGES = new ArrayList<>();
    static final List<String> PAGE_KEYS = Arrays.asList("colors", "particles", "hud", "hudLines", "slots", "behavior",
            "worldSearch", "worldLimits", "worldLook", "worldChat");

    static {
        PAGES.add(rows(new Row(Store.THEME, null), look("highlightColor"), look("glowColor"), look("chatColor"),
                client("hudTextColor"), client("hudAccentColor"), client("hudBackgroundColor")));
        PAGES.add(rows(look("outlineStyle"), look("particleType"), look("particleSize"), look("particleSpacing"),
                look("highlightSeconds"), look("glowThroughWalls")));
        PAGES.add(rows(client("hudEnabled"), client("hudCorner"), client("hudOffsetX"), client("hudOffsetY"),
                client("hudScale"), client("hudOpacity"), client("hudBackground")));
        PAGES.add(rows(client("hudCompact"), client("hudShowItem"), client("hudShowCount"), client("hudShowNearest"),
                client("hudShowTime")));
        PAGES.add(rows(client("slotHighlight"), client("slotStyle"), client("slotColor"), client("slotSeconds"),
                client("slotMine"), client("slotText")));
        PAGES.add(rows(look("chatResults"), look("soundOnResults"), look("soundVolume"), client("rememberSearches"),
                client("pointSearch"), look("guideBar"), look("autoNext"),
                new Row(Store.CONTROLS, null)));
        PAGES.add(rows(server("range"), server("maxRange"), server("maxHighlights"), server("searchDroppedItems"),
                server("searchInsideItems"), server("searchItemFrames"), server("searchEnderChest")));
        PAGES.add(rows(server("glowThroughWalls"), server("allowPlayerSettings"), server("updateMillis"),
                server("maxParticlesPerUpdate"), server("maxHighlightSeconds"), server("highlightSeconds"), server("addCreatorServer")));
        PAGES.add(rows(server("highlightColor"), server("glowColor"), server("chatColor"), server("outlineStyle"),
                server("particleType"), server("particleSize"), server("particleSpacing")));
        PAGES.add(rows(server("chatResults"), server("soundOnResults"), server("soundVolume"), server("permissionLevel"), server("cooldownSeconds"),
                server("guideBar"), server("autoNext")));
    }

    private static List<Row> rows(Row... rows) {
        return Arrays.asList(rows);
    }

    private static Row look(String key) {
        return new Row(Store.LOOK, StashRadarSettings.find(StashRadarSettings.LOOK, key));
    }

    private static Row client(String key) {
        return new Row(Store.CLIENT, StashRadarSettings.find(StashRadarSettings.CLIENT, key));
    }

    private static Row server(String key) {
        return new Row(Store.SERVER, StashRadarSettings.find(StashRadarSettings.SERVER, key));
    }

    private static final int ROW_H = 21;
    private static final int LABEL_W = 118;
    private static final int FIELD_W = 92;
    /** Frames drawn with the preview (client test). */
    public static volatile int previewFrames;

    private final Screen parent;
    final Working work;
    private final int page;
    private final List<Object[]> boxes = new ArrayList<>();      // {Row, EditBox}
    private final List<Object[]> rowWidgets = new ArrayList<>(); // {Row, AbstractWidget}

    public ConfigScreen(Screen parent) {
        this(parent, Working.load(), 0);
    }

    ConfigScreen(Screen parent, Working work, int page) {
        super(SearchScreen.tr("screen.stashradar.config.title"));
        this.parent = parent;
        this.work = work;
        this.page = Math.floorMod(page, PAGES.size());
    }

    public Working working() {
        return work;
    }

    public int page() {
        return page;
    }

    private int formLeft() {
        return Math.max(4, width / 2 - LABEL_W - FIELD_W - 4);
    }

    @Override
    protected void init() {
        boxes.clear();
        rowWidgets.clear();
        int x = formLeft() + LABEL_W;
        int y = 42;
        for (Row row : PAGES.get(page)) {
            AbstractWidget w = widget(row, x, y);
            add(w);
            rowWidgets.add(new Object[]{row, w});
            y += ROW_H;
        }
        add(SearchScreen.button(width / 2 - 110, 18, 20, 18, Component.nullToEmpty("<"), () -> go(page - 1), null));
        add(SearchScreen.button(width / 2 + 90, 18, 20, 18, Component.nullToEmpty(">"), () -> go(page + 1), null));
        int bw = Math.min(100, (width - 24) / 3);
        add(SearchScreen.button(width / 2 - bw * 3 / 2 - 4, height - 26, bw, 20, SearchScreen.tr("screen.stashradar.config.reset"), this::pressReset, null));
        add(SearchScreen.button(width / 2 - bw / 2, height - 26, bw, 20, SearchScreen.tr("screen.stashradar.config.save"), this::pressSave, null));
        add(SearchScreen.button(width / 2 + bw / 2 + 4, height - 26, bw, 20, SearchScreen.tr("screen.stashradar.config.cancel"), this::onClose, null));
    }

    private AbstractWidget widget(Row row, int x, int y) {
        if (row.store == Store.THEME) {
            return SearchScreen.button(x, y, FIELD_W, 18, themeLabel(), this::pressTheme, "config.stashradar.theme.tip");
        }
        if (row.store == Store.CONTROLS) {
            return SearchScreen.button(x, y, FIELD_W, 18, SearchScreen.tr("config.stashradar.controls.open"), () -> {
                capture();
                StashRadarClient.open(minecraft, controls(this));
            }, "config.stashradar.controls.tip");
        }
        Setting s = row.setting;
        Map<String, String> values = work.map(row.store);
        if (s.kind == Kind.BOOL || s.kind == Kind.CHOICE) {
            final Button[] b = new Button[1];
            b[0] = SearchScreen.button(x, y, FIELD_W, 18, valueLabel(row, values.get(s.key)), () -> {
                values.put(s.key, next(row, values.get(s.key)));
                b[0].setMessage(valueLabel(row, values.get(s.key)));
            }, null);
            return b[0];
        }
        boolean color = s.kind == Kind.COLOR;
        if (color) {
            add(SearchScreen.button(x + FIELD_W - 20, y, 20, 18, Component.nullToEmpty("..."), () -> pickColor(row), null));
        }
        EditBox box = new EditBox(font, x + 1, y, FIELD_W - (color ? 24 : 2), 18, SearchScreen.tr("config.stashradar." + s.key));
        box.setMaxLength(12);
        box.setValue(values.get(s.key) == null ? "" : values.get(s.key));
        box.setResponder(v -> values.put(s.key, v));
        boxes.add(new Object[]{row, box});
        return box;
    }

    /** Applies a theme to my look and to the HUD colors. */
    public static void applyTheme(Working w, StashRadarSettings.Theme t) {
        w.look.put("highlightColor", t.outline);
        w.look.put("glowColor", t.glow);
        w.look.put("chatColor", t.chat);
        w.client.put("hudTextColor", t.hudText);
        w.client.put("hudAccentColor", t.hudAccent);
        w.client.put("hudBackgroundColor", t.hudBackground);
    }

    private Component themeLabel() {
        int i = work.themeIndex >= 0 ? work.themeIndex : matchingTheme(work);
        return i < 0 ? SearchScreen.tr("config.stashradar.theme.pick")
                : SearchScreen.tr("config.stashradar.theme." + StashRadarSettings.THEMES.get(i).id);
    }

    /** The theme whose outline, glow and chat colors are the ones being edited, or -1. */
    static int matchingTheme(Working w) {
        for (int i = 0; i < StashRadarSettings.THEMES.size(); i++) {
            StashRadarSettings.Theme t = StashRadarSettings.THEMES.get(i);
            if (t.outline.equals(StashRadarSettings.color(w.look.get("highlightColor")))
                    && t.glow.equals(StashRadarSettings.color(w.look.get("glowColor")))
                    && t.chat.equals(StashRadarSettings.color(w.look.get("chatColor")))) {
                return i;
            }
        }
        return -1;
    }

    /** The next value of an on/off or choice setting. My-look rows include "server default" (empty). */
    static String next(Row row, String current) {
        List<String> options = new ArrayList<>();
        if (row.store == Store.LOOK) {
            options.add("");
        }
        if (row.setting.kind == Kind.BOOL) {
            options.add("true");
            options.add("false");
        } else {
            options.addAll(row.setting.choices);
        }
        String now = row.setting.normalize(current);
        int i = options.indexOf(now == null ? "" : now);
        return options.get((i + 1) % options.size());
    }

    private static Component valueLabel(Row row, String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            return SearchScreen.tr("config.stashradar.serverDefault");
        }
        if (row.setting.kind == Kind.BOOL) {
            return SearchScreen.tr("true".equals(row.setting.normalize(v)) ? "options.on" : "options.off");
        }
        return SearchScreen.tr("config.stashradar.choice." + v);
    }

    private static Screen controls(Screen parent) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        //#if MC >= 1.20.5
        return new net.minecraft.client.gui.screens.options.controls.ControlsScreen(parent, mc.options);
        //#else
        return new net.minecraft.client.gui.screens.controls.ControlsScreen(parent, mc.options);
        //#endif
    }

    /** The next color theme. show(), not go(): the color boxes on this page still hold the old colors. */
    void pressTheme() {
        capture();
        int now = work.themeIndex >= 0 ? work.themeIndex : matchingTheme(work);
        work.themeIndex = (now + 1) % StashRadarSettings.THEMES.size();
        applyTheme(work, StashRadarSettings.THEMES.get(work.themeIndex));
        show(page);
    }

    /** The color picker for one color; the preview follows every color tried there. Cancel brings the old value back. */
    void pickColor(Row row) {
        capture();
        Map<String, String> values = work.map(row.store);
        String key = row.setting.key, before = values.get(key);
        String start = StashRadarSettings.color(row.store == Store.LOOK ? work.shown(key) : before);
        String shown = start == null ? row.setting.def : start;
        com.cosmiclogic.logiclib.client.LogicColorScreen.open(new ConfigScreen(parent, work, page), SearchScreen.tr("config.stashradar." + key).getString(), shown,
                color -> values.put(key, color.equals(shown) ? before : color), (d, x0, y0, x1, y1) -> preview(new Draw(d.g)));
    }

    private void capture() {
        for (Object[] o : boxes) {
            Row row = (Row) o[0];
            work.map(row.store).put(row.setting.key, ((EditBox) o[1]).getValue());
        }
    }

    /** Shows a page (rebuilds the screen with the same values being edited). */
    public void go(int target) {
        capture();
        show(target);
    }

    private void show(int target) {
        if (minecraft != null) {
            StashRadarClient.open(minecraft, new ConfigScreen(parent, work, target));
        }
    }

    public void pressReset() {
        work.reset();   // (not capture(): the boxes still hold the old values)
        work.message = SearchScreen.tr("screen.stashradar.config.wasReset").getString();
        work.messageIsProblem = false;
        show(page);
    }

    public void pressSave() {
        capture();
        String problem = work.save();
        if (problem != null) {
            work.message = problem;
            work.messageIsProblem = true;
            return;
        }
        if (minecraft != null && minecraft.player != null) {
            StashRadarClient.sync(minecraft, true);
        }
        onClose();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            StashRadarClient.open(minecraft, parent);
        }
    }

    /** The setting under the mouse (its description is shown at the bottom). */
    private String hovered(int mouseX, int mouseY) {
        int y = 42;
        for (Row row : PAGES.get(page)) {
            if (mouseX >= formLeft() && mouseX < formLeft() + LABEL_W + FIELD_W && mouseY >= y && mouseY < y + ROW_H - 2) {
                return row.key();
            }
            y += ROW_H;
        }
        return null;
    }

    @Override
    //#if MC >= 26.4
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int mouseX = g.mouseX(), mouseY = g.mouseY();
    //#elif MC >= 26.1
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    //#elif MC >= 1.20
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        //#if MC < 1.20.2
        renderBackground(g);
        //#endif
        super.render(g, mouseX, mouseY, partialTick);
    //#else
    public void render(PoseStack g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    //#endif
        Draw d = new Draw(g);
        centered(d, title.getString(), width / 2, 5, 0xFFFFFF);
        centered(d, SearchScreen.tr("config.stashradar.page." + PAGE_KEYS.get(page)).getString() + "  (" + (page + 1) + "/" + PAGES.size() + ")",
                width / 2, 23, 0xFFE08A);
        int y = 42;
        for (Row row : PAGES.get(page)) {
            d.text(SearchScreen.tr("config.stashradar." + row.key()).getString(), formLeft(), y + 5, 0xFFFFFF, true);
            if (row.setting != null && row.setting.kind == Kind.COLOR) {
                String c = row.store == Store.LOOK ? work.shown(row.setting.key) : work.map(row.store).get(row.setting.key);
                String ok = StashRadarSettings.color(c);
                int sx = formLeft() + LABEL_W - 14;
                d.fill(sx - 1, y + 3, sx + 11, y + 15, 0xFF000000);
                if (ok != null) {
                    d.fill(sx, y + 4, sx + 10, y + 14, 0xFF000000 | StashRadarSettings.rgb(ok));
                }
            }
            if (row.store == Store.LOOK && row.setting != null && row.setting.kind != Kind.BOOL && row.setting.kind != Kind.CHOICE) {
                String v = work.look.get(row.setting.key);
                if (v == null || v.isEmpty()) {
                    d.text(SearchScreen.tr("config.stashradar.serverDefault").getString(), formLeft() + LABEL_W + 5, y + 5, 0x707070, false);
                }
            }
            y += ROW_H;
        }
        if (page >= 5) {
            centered(d, SearchScreen.tr("screen.stashradar.config.where").getString(), width / 2, 33, 0x909090);
        }
        preview(d);
        String key = hovered(mouseX, mouseY);
        if (work.message != null) {
            centered(d, work.message, width / 2, height - 40, work.messageIsProblem ? 0xFF6060 : 0x80FF80);
        } else if (key != null) {
            centered(d, SearchScreen.tr("config.stashradar." + key + ".tip").getString(), width / 2, height - 40, 0xC0C0C0);
        } else {
            centered(d, SearchScreen.tr("screen.stashradar.config.hover").getString(), width / 2, height - 40, 0x808080);
        }
    }

    private void centered(Draw d, String s, int x, int y, int rgb) {
        d.text(s, x - d.width(s) / 2, y, rgb, true);
    }

    // ------------------------------------------------------------------ live preview

    /** Particle colors used to show non-dust types in the preview (they have their own color in game). */
    private static int particleColor(String type, int outline) {
        switch (type) {
            case "end_rod": return 0xFFFFF4E0;
            case "flame": return 0xFFFF9A2E;
            case "soul_fire_flame": return 0xFF3FD7E8;
            case "happy_villager": return 0xFF4ACF4A;
            case "crit": return 0xFFE0E0E0;
            case "glow": return 0xFF6BFFC8;
            case "electric_spark": return 0xFF9FD0FF;
            default: return 0xFF000000 | outline;
        }
    }

    private void preview(Draw d) {
        int x0 = width / 2 + 8, x1 = Math.min(width - 4, x0 + 200), y0 = 42, y1 = Math.min(height - 48, 42 + 7 * ROW_H);
        if (x1 - x0 < 120) {
            return;
        }
        d.fill(x0, y0, x1, y1, 0xA0101010);
        d.frame(x0, y0, x1, y1, 0xFF404040);
        d.text(SearchScreen.tr("screen.stashradar.config.preview").getString(), x0 + 4, y0 + 4, 0xA0A0A0, false);

        String style = work.shown("outlineStyle");
        String type = com.cosmiclogic.stashradar.search.Particles.available(work.shown("particleType"));
        int outline = StashRadarSettings.rgb(work.shown("highlightColor"));
        double size = Double.parseDouble(work.shown("particleSize"));
        double spacing = Double.parseDouble(work.shown("particleSpacing"));
        boolean glow = Boolean.parseBoolean(work.shown("glowThroughWalls")) && !"false".equals(work.server.get("glowThroughWalls"));
        int glowColor = StashRadarSettings.CHAT_COLORS[StashRadarSettings.nearestChatColor(StashRadarSettings.rgb(work.shown("glowColor")))];

        // A chest-sized box seen from the front-right: front square plus a back square, joined at the corners.
        int s = 44, bx = x0 + 22, by = y0 + 30, ox = 14, oy = -10;
        int[][] corners = {{bx, by}, {bx + s, by}, {bx + s, by + s}, {bx, by + s}};
        if (glow) {
            int gc = 0xFF000000 | glowColor;
            d.frame(bx - 2, by + oy - 2, bx + s + ox + 2, by + s + 2, gc);
        }
        if (!"off".equals(style)) {
            boolean lines = "lines".equals(style);
            double gap = lines ? StashRadarSettings.LINE_SPACING : spacing;
            int dot = lines ? 1 : Math.max(1, (int) Math.round(("dust".equals(type) ? size : 1.0) * 1.6));
            int color = particleColor(type, outline);
            for (int i = 0; i < 4; i++) {
                int[] a = corners[i], b = corners[(i + 1) % 4];
                edge(d, a[0], a[1], b[0], b[1], gap, s, dot, color);
                edge(d, a[0] + ox, a[1] + oy, b[0] + ox, b[1] + oy, gap, s, dot, color);
                edge(d, a[0], a[1], a[0] + ox, a[1] + oy, gap, s, dot, color);
            }
        } else {
            d.text(SearchScreen.tr("screen.stashradar.config.noOutline").getString(), bx, by + s / 2 - 4, 0x808080, false);
        }
        String desc = SearchScreen.tr("config.stashradar.choice." + style).getString()
                + ("off".equals(style) ? "" : " · " + SearchScreen.tr("config.stashradar.choice." + type).getString());
        d.text(desc, x0 + 4, by + s + 8, 0xC0C0C0, false);
        String secs = work.shown("highlightSeconds") + "s";
        d.text(SearchScreen.tr("config.stashradar.highlightSeconds").getString() + ": " + secs, x0 + 4, by + s + 18, 0x909090, false);

        // Chat answer sample in my chat color.
        int chat = StashRadarSettings.rgb(work.shown("chatColor"));
        int cy = by + s + 32;
        if (Boolean.parseBoolean(work.shown("chatResults"))) {
            int cx = x0 + 4;
            d.text("[", cx, cy, 0x555555, true);
            cx += d.width("[");
            d.text("Stash Radar", cx, cy, chat, true);
            cx += d.width("Stash Radar");
            d.text("] ", cx, cy, 0x555555, true);
            cx += d.width("] ");
            d.text("Found ", cx, cy, chat, true);
            cx += d.width("Found ");
            d.text("37 Diamond", cx, cy, 0xFFFFFF, true);
        } else {
            d.text(SearchScreen.tr("screen.stashradar.config.noChat").getString(), x0 + 4, cy, 0x808080, false);
        }
        if (Boolean.parseBoolean(work.shown("soundOnResults"))) {
            d.text("♪ " + work.shown("soundVolume") + "%", x1 - 30, y0 + 4, chat, false);
        }

        // HUD: on the HUD pages it is drawn where it will really be on screen; elsewhere a small copy here.
        StashRadarClientConfig hudLook = new StashRadarClientConfig();
        for (Setting st : StashRadarSettings.CLIENT) {
            StashRadarSettings.setText(hudLook, st, work.client.get(st.key));   // invalid text keeps the default
        }
        Hud.Result sample = new Hud.Result();
        sample.label = "Diamond";
        sample.total = 37;
        sample.spots.add(new int[]{0, 0, 0, 20});
        sample.spots.add(new int[]{0, 0, 0, 12});
        sample.spots.add(new int[]{0, 0, 0, 5});
        List<String[]> lines = Hud.lines(hudLook, sample, null, 9000);
        if (page == 2 || page == 3) {
            if (hudLook.hudEnabled) {
                Hud.draw(d, hudLook, lines, width, height);
            } else {
                d.text(SearchScreen.tr("screen.stashradar.config.hudOff").getString(), x0 + 4, y1 - 12, 0x808080, false);
            }
        } else if (hudLook.hudEnabled) {
            StashRadarClientConfig small = hudLook;
            float keep = (float) small.hudScale;
            small.hudScale = Math.min(1.0, keep);
            int ox0 = small.hudOffsetX, oy0 = small.hudOffsetY;
            small.hudOffsetX = 4;
            small.hudOffsetY = 4;
            d.push(x0, y1 - 46, 1f);
            Hud.draw(d, small, lines, x1 - x0, 44);
            d.pop();
            small.hudOffsetX = ox0;
            small.hudOffsetY = oy0;
            small.hudScale = keep;
        }
        previewFrames++;
    }

    /** Dots (or a solid line) along one box edge, spaced like the real particles (the box is 1 block = s pixels). */
    private static void edge(Draw d, int ax, int ay, int bx, int by, double gapBlocks, int s, int dot, int color) {
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay));
        double step = Math.max(1.0, gapBlocks * s);
        int n = (int) Math.max(1, Math.round(len / step));
        for (int i = 0; i <= n; i++) {
            int x = (int) Math.round(ax + (bx - ax) * (double) i / n);
            int y = (int) Math.round(ay + (by - ay) * (double) i / n);
            d.fill(x - dot / 2, y - dot / 2, x - dot / 2 + dot, y - dot / 2 + dot, color);
        }
    }

    private void add(AbstractWidget w) {
        //#if MC >= 1.17
        addRenderableWidget(w);
        //#else
        addButton(w);
        //#endif
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
