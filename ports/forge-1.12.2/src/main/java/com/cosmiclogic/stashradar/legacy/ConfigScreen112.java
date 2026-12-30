package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSettings.Kind;
import com.cosmiclogic.stashradar.StashRadarSettings.Setting;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings screen for 1.2.0 on 1.12.2 (Mods → Stash Radar → Config, or the search screen): the same pages,
 * live preview and Reset to defaults as the other versions. Nothing is written until Save.
 */
public class ConfigScreen112 extends GuiScreen {

    enum Store { CLIENT, LOOK, SERVER, THEME, CONTROLS }

    static final class Row {
        final Store store;
        final Setting setting;

        Row(Store store, Setting setting) {
            this.store = store;
            this.setting = setting;
        }

        String key() {
            return setting == null ? store.name().toLowerCase() : setting.key;
        }
    }

    /** The values being edited (text), shared by all pages until Save or Cancel. */
    static final class Working {
        final Map<String, String> client = new LinkedHashMap<>();
        final Map<String, String> look = new LinkedHashMap<>();
        final Map<String, String> server = new LinkedHashMap<>();
        String message;
        boolean problem;
        int theme = -1;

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
            for (Setting s : StashRadarSettings.SERVER) {
                if (s.kind != Kind.LIST) {
                    w.server.put(s.key, StashRadarSettings.getText(StashRadar.config(), s));
                }
            }
            return w;
        }

        void reset() {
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
            theme = -1;
        }

        Map<String, String> map(Store s) {
            return s == Store.CLIENT ? client : s == Store.LOOK ? look : server;
        }

        String shown(String key) {
            Setting l = StashRadarSettings.find(StashRadarSettings.LOOK, key);
            String mine = l == null ? null : l.normalize(look.get(key));
            if (mine != null) {
                return mine;
            }
            Setting s = StashRadarSettings.find(StashRadarSettings.SERVER, key);
            String world = s == null ? null : s.normalize(server.get(key));
            return world != null ? world : l != null ? l.def : s != null ? s.def : "";
        }

        /** Null when saved, else what's wrong (and nothing is written). */
        String save() {
            StashRadarClientConfig probe = new StashRadarClientConfig();
            for (Setting s : StashRadarSettings.CLIENT) {
                if (!StashRadarSettings.setText(probe, s, client.get(s.key))) {
                    return bad(s, client.get(s.key));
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
                    return bad(s, v);
                }
                myLook.put(s.key, ok);
            }
            StashRadarConfig sprobe = new StashRadarConfig();
            for (Setting s : StashRadarSettings.SERVER) {
                if (s.kind != Kind.LIST && !StashRadarSettings.setText(sprobe, s, server.get(s.key))) {
                    return bad(s, server.get(s.key));
                }
            }
            StashRadarClientConfig live = StashRadar.clientConfig();
            for (Setting s : StashRadarSettings.CLIENT) {
                StashRadarSettings.setText(live, s, client.get(s.key));
            }
            live.look.clear();
            live.look.putAll(myLook);
            StashRadar.saveClientConfig();
            for (Setting s : StashRadarSettings.SERVER) {
                if (s.kind != Kind.LIST) {
                    StashRadarSettings.setText(StashRadar.config(), s, server.get(s.key));
                }
            }
            StashRadar.saveConfig();
            return null;
        }

        private static String bad(Setting s, String v) {
            return I18n.format("screen.stashradar.config.badValue", I18n.format("config.stashradar." + s.key), v == null ? "" : v, s.describe());
        }
    }

    static final List<List<Row>> PAGES = new ArrayList<>();
    static final List<String> PAGE_KEYS = Arrays.asList("colors", "particles", "hud", "hudLines", "slots", "behavior",
            "worldSearch", "worldLimits", "worldLook", "worldChat");

    static {
        PAGES.add(Arrays.asList(new Row(Store.THEME, null), look("highlightColor"), look("glowColor"), look("chatColor"),
                client("hudTextColor"), client("hudAccentColor"), client("hudBackgroundColor")));
        PAGES.add(Arrays.asList(look("outlineStyle"), look("particleType"), look("particleSpacing"),
                look("highlightSeconds"), look("glowThroughWalls")));
        PAGES.add(Arrays.asList(client("hudEnabled"), client("hudCorner"), client("hudOffsetX"), client("hudOffsetY"),
                client("hudScale"), client("hudOpacity"), client("hudBackground")));
        PAGES.add(Arrays.asList(client("hudCompact"), client("hudShowItem"), client("hudShowCount"), client("hudShowNearest"),
                client("hudShowTime")));
        PAGES.add(Arrays.asList(client("slotHighlight"), client("slotStyle"), client("slotColor"), client("slotSeconds"),
                client("slotMine"), client("slotText")));
        PAGES.add(Arrays.asList(look("chatResults"), look("soundOnResults"), look("soundVolume"), client("rememberSearches"),
                client("pointSearch"), look("guideBar"), look("autoNext"),
                new Row(Store.CONTROLS, null)));
        PAGES.add(Arrays.asList(server("range"), server("maxRange"), server("maxHighlights"), server("searchDroppedItems"),
                server("searchInsideItems"), server("searchItemFrames"), server("searchEnderChest")));
        PAGES.add(Arrays.asList(server("glowThroughWalls"), server("allowPlayerSettings"), server("updateMillis"),
                server("maxParticlesPerUpdate"), server("maxHighlightSeconds"), server("highlightSeconds"), server("addCreatorServer")));
        PAGES.add(Arrays.asList(server("highlightColor"), server("glowColor"), server("chatColor"), server("outlineStyle"),
                server("particleType"), server("particleSpacing")));
        PAGES.add(Arrays.asList(server("chatResults"), server("soundOnResults"), server("soundVolume"), server("permissionLevel"), server("cooldownSeconds"),
                server("guideBar"), server("autoNext")));
    }

    private static Row look(String k) {
        return new Row(Store.LOOK, StashRadarSettings.find(StashRadarSettings.LOOK, k));
    }

    private static Row client(String k) {
        return new Row(Store.CLIENT, StashRadarSettings.find(StashRadarSettings.CLIENT, k));
    }

    private static Row server(String k) {
        return new Row(Store.SERVER, StashRadarSettings.find(StashRadarSettings.SERVER, k));
    }

    private static final int ROW_H = 21, LABEL_W = 118, FIELD_W = 92;
    private static final int PICK = 200, PREV = 900, NEXT = 901, RESET = 902, SAVE = 903, CANCEL = 904;
    static volatile int previewFrames;

    private final GuiScreen parent;
    final Working work;
    final int page;
    private final List<GuiTextField> boxes = new ArrayList<>();
    private final List<Row> boxRows = new ArrayList<>();

    public ConfigScreen112(GuiScreen parent) {
        this(parent, Working.load(), 0);
    }

    ConfigScreen112(GuiScreen parent, Working work, int page) {
        this.parent = parent;
        this.work = work;
        this.page = Math.floorMod(page, PAGES.size());
    }

    private int left() {
        return Math.max(4, width / 2 - LABEL_W - FIELD_W - 4);
    }

    @Override
    public void initGui() {
        buttonList.clear();
        boxes.clear();
        boxRows.clear();
        int x = left() + LABEL_W, y = 42, i = 0;
        for (Row row : PAGES.get(page)) {
            if (row.store == Store.THEME || row.store == Store.CONTROLS || row.setting.kind == Kind.BOOL || row.setting.kind == Kind.CHOICE) {
                buttonList.add(new GuiButton(i, x, y, FIELD_W, 18, label(row)));
            } else {
                boolean color = row.setting.kind == Kind.COLOR;
                if (color) {
                    buttonList.add(new GuiButton(PICK + i, x + FIELD_W - 20, y, 20, 18, "..."));
                }
                GuiTextField box = new GuiTextField(100 + i, fontRenderer, x + 1, y, FIELD_W - (color ? 24 : 2), 18);
                box.setMaxStringLength(12);
                String v = work.map(row.store).get(row.setting.key);
                box.setText(v == null ? "" : v);
                boxes.add(box);
                boxRows.add(row);
            }
            y += ROW_H;
            i++;
        }
        buttonList.add(new GuiButton(PREV, width / 2 - 110, 18, 20, 18, "<"));
        buttonList.add(new GuiButton(NEXT, width / 2 + 90, 18, 20, 18, ">"));
        int bw = Math.min(100, (width - 24) / 3);
        buttonList.add(new GuiButton(RESET, width / 2 - bw * 3 / 2 - 4, height - 26, bw, 20, I18n.format("screen.stashradar.config.reset")));
        buttonList.add(new GuiButton(SAVE, width / 2 - bw / 2, height - 26, bw, 20, I18n.format("screen.stashradar.config.save")));
        buttonList.add(new GuiButton(CANCEL, width / 2 + bw / 2 + 4, height - 26, bw, 20, I18n.format("screen.stashradar.config.cancel")));
    }

    private String label(Row row) {
        if (row.store == Store.THEME) {
            int i = work.theme >= 0 ? work.theme : matchingTheme(work);
            return i < 0 ? I18n.format("config.stashradar.theme.pick")
                    : I18n.format("config.stashradar.theme." + StashRadarSettings.THEMES.get(i).id);
        }
        if (row.store == Store.CONTROLS) {
            return I18n.format("config.stashradar.controls.open");
        }
        String v = work.map(row.store).get(row.setting.key);
        if (v == null || v.trim().isEmpty()) {
            return I18n.format("config.stashradar.serverDefault");
        }
        if (row.setting.kind == Kind.BOOL) {
            return I18n.format("true".equals(row.setting.normalize(v)) ? "options.on" : "options.off");
        }
        return I18n.format("config.stashradar.choice." + v);
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        capture();
        if (b.id == PREV || b.id == NEXT) {
            go(page + (b.id == NEXT ? 1 : -1));
        } else if (b.id == RESET) {
            pressReset();
        } else if (b.id == SAVE) {
            pressSave();
        } else if (b.id == CANCEL) {
            mc.displayGuiScreen(parent);
        } else if (b.id >= PICK && b.id < PREV) {
            pickColor(PAGES.get(page).get(b.id - PICK));
        } else if (b.id < PAGES.get(page).size()) {
            Row row = PAGES.get(page).get(b.id);
            if (row.store == Store.THEME) {
                pressTheme();
                return;
            } else if (row.store == Store.CONTROLS) {
                mc.displayGuiScreen(new net.minecraft.client.gui.GuiControls(this, mc.gameSettings));
                return;
            } else {
                Map<String, String> values = work.map(row.store);
                List<String> options = new ArrayList<>();
                if (row.store == Store.LOOK) {
                    options.add("");
                }
                if (row.setting.kind == Kind.BOOL) {
                    options.addAll(Arrays.asList("true", "false"));
                } else {
                    for (String c : row.setting.choices) {
                        if (!row.key().equals("particleType") || Highlighter112.available(c).equals(c)) {
                            options.add(c);
                        }
                    }
                }
                String now = row.setting.normalize(values.get(row.setting.key));
                int i = options.indexOf(now == null ? "" : now);
                values.put(row.setting.key, options.get((i + 1) % options.size()));
            }
            b.displayString = label(row);
        }
    }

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

    static void applyTheme(Working w, StashRadarSettings.Theme t) {
        w.look.put("highlightColor", t.outline);
        w.look.put("glowColor", t.glow);
        w.look.put("chatColor", t.chat);
        w.client.put("hudTextColor", t.hudText);
        w.client.put("hudAccentColor", t.hudAccent);
        w.client.put("hudBackgroundColor", t.hudBackground);
    }

    /** The next color theme. Opens the page again without capture(): its color boxes still hold the old colors. */
    void pressTheme() {
        capture();
        int now = work.theme >= 0 ? work.theme : matchingTheme(work);
        work.theme = (now + 1) % StashRadarSettings.THEMES.size();
        applyTheme(work, StashRadarSettings.THEMES.get(work.theme));
        mc.displayGuiScreen(new ConfigScreen112(parent, work, page));
    }

    /** The color picker for one color; the preview follows every color tried there. Cancel brings the old value back. */
    void pickColor(Row row) {
        capture();
        Map<String, String> values = work.map(row.store);
        String key = row.setting.key, before = values.get(key);
        String start = StashRadarSettings.color(row.store == Store.LOOK ? work.shown(key) : before);
        String shown = start == null ? row.setting.def : start;
        com.cosmiclogic.logiclib.client.LogicColorScreen.open(new ConfigScreen112(parent, work, page), I18n.format("config.stashradar." + key), shown,
                color -> values.put(key, color.equals(shown) ? before : color), (d, x0, y0, x1, y1) -> preview());
    }

    private void capture() {
        for (int i = 0; i < boxes.size(); i++) {
            Row row = boxRows.get(i);
            work.map(row.store).put(row.setting.key, boxes.get(i).getText());
        }
    }

    void go(int target) {
        capture();
        mc.displayGuiScreen(new ConfigScreen112(parent, work, target));
    }

    void pressReset() {
        work.reset();   // (not capture(): the boxes still hold the old values)
        work.message = I18n.format("screen.stashradar.config.wasReset");
        work.problem = false;
        mc.displayGuiScreen(new ConfigScreen112(parent, work, page));
    }

    void pressSave() {
        capture();
        String problem = work.save();
        if (problem != null) {
            work.message = problem;
            work.problem = true;
            return;
        }
        StashRadarClient112.sync(mc, true);
        mc.displayGuiScreen(parent);
    }

    @Override
    protected void keyTyped(char c, int key) throws IOException {
        for (GuiTextField b : boxes) {
            b.textboxKeyTyped(c, key);
        }
        super.keyTyped(c, key);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) throws IOException {
        super.mouseClicked(x, y, button);
        for (GuiTextField b : boxes) {
            b.mouseClicked(x, y, button);
        }
    }

    @Override
    public void updateScreen() {
        for (GuiTextField b : boxes) {
            b.updateCursorCounter();
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        capture();
        drawCenteredString(fontRenderer, I18n.format("screen.stashradar.config.title"), width / 2, 5, 0xFFFFFF);
        drawCenteredString(fontRenderer, I18n.format("config.stashradar.page." + PAGE_KEYS.get(page)) + "  (" + (page + 1) + "/" + PAGES.size() + ")",
                width / 2, 23, 0xFFE08A);
        int y = 42;
        String hovered = null;
        for (Row row : PAGES.get(page)) {
            drawString(fontRenderer, I18n.format("config.stashradar." + row.key()), left(), y + 5, 0xFFFFFF);
            if (row.setting != null && row.setting.kind == Kind.COLOR) {
                String c = StashRadarSettings.color(row.store == Store.LOOK ? work.shown(row.setting.key) : work.map(row.store).get(row.setting.key));
                int sx = left() + LABEL_W - 14;
                drawRect(sx - 1, y + 3, sx + 11, y + 15, 0xFF000000);
                if (c != null) {
                    drawRect(sx, y + 4, sx + 10, y + 14, 0xFF000000 | StashRadarSettings.rgb(c));
                }
            }
            if (mouseX >= left() && mouseX < left() + LABEL_W + FIELD_W && mouseY >= y && mouseY < y + ROW_H - 2) {
                hovered = row.key();
            }
            y += ROW_H;
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (int i = 0; i < boxes.size(); i++) {
            boxes.get(i).drawTextBox();
            Row row = boxRows.get(i);
            if (row.store == Store.LOOK && boxes.get(i).getText().isEmpty()) {
                drawString(fontRenderer, I18n.format("config.stashradar.serverDefault"), boxes.get(i).x + 4, boxes.get(i).y + 5, 0x707070);
            }
        }
        if (page >= 5) {
            drawCenteredString(fontRenderer, I18n.format("screen.stashradar.config.where"), width / 2, 33, 0x909090);
        }
        preview();
        String bottom = work.message != null ? work.message
                : hovered != null ? I18n.format("config.stashradar." + hovered + ".tip") : I18n.format("screen.stashradar.config.hover");
        drawCenteredString(fontRenderer, bottom, width / 2, height - 40,
                work.message != null ? (work.problem ? 0xFF6060 : 0x80FF80) : hovered != null ? 0xC0C0C0 : 0x808080);
    }

    private void preview() {
        int x0 = width / 2 + 8, x1 = Math.min(width - 4, x0 + 200), y0 = 42, y1 = Math.min(height - 48, 42 + 7 * ROW_H);
        if (x1 - x0 < 120) {
            return;
        }
        drawRect(x0, y0, x1, y1, 0xA0101010);
        drawString(fontRenderer, I18n.format("screen.stashradar.config.preview"), x0 + 4, y0 + 4, 0xA0A0A0);
        String style = work.shown("outlineStyle");
        String type = Highlighter112.available(work.shown("particleType"));
        int outline = StashRadarSettings.rgb(work.shown("highlightColor"));
        double spacing = Double.parseDouble(work.shown("particleSpacing"));
        boolean glow = Boolean.parseBoolean(work.shown("glowThroughWalls")) && !"false".equals(work.server.get("glowThroughWalls"));
        int glowColor = StashRadarSettings.CHAT_COLORS[StashRadarSettings.nearestChatColor(StashRadarSettings.rgb(work.shown("glowColor")))];
        int s = 44, bx = x0 + 22, by = y0 + 30, ox = 14, oy = -10;
        if (glow) {
            int gc = 0xFF000000 | glowColor;
            drawRect(bx - 2, by + oy - 2, bx + s + ox + 2, by + oy - 1, gc);
            drawRect(bx - 2, by + s + 1, bx + s + ox + 2, by + s + 2, gc);
            drawRect(bx - 2, by + oy - 2, bx - 1, by + s + 2, gc);
            drawRect(bx + s + ox + 1, by + oy - 2, bx + s + ox + 2, by + s + 2, gc);
        }
        if (!"off".equals(style)) {
            boolean lines = "lines".equals(style);
            double gap = lines ? StashRadarSettings.LINE_SPACING : spacing;
            int dot = lines ? 1 : 2;
            int color = "dust".equals(type) ? 0xFF000000 | outline
                    : "flame".equals(type) ? 0xFFFF9A2E : "happy_villager".equals(type) ? 0xFF4ACF4A : 0xFFF0F0F0;
            int[][] c = {{bx, by}, {bx + s, by}, {bx + s, by + s}, {bx, by + s}};
            for (int i = 0; i < 4; i++) {
                int[] a = c[i], b = c[(i + 1) % 4];
                edge(a[0], a[1], b[0], b[1], gap, s, dot, color);
                edge(a[0] + ox, a[1] + oy, b[0] + ox, b[1] + oy, gap, s, dot, color);
                edge(a[0], a[1], a[0] + ox, a[1] + oy, gap, s, dot, color);
            }
        } else {
            drawString(fontRenderer, I18n.format("screen.stashradar.config.noOutline"), bx, by + s / 2 - 4, 0x808080);
        }
        drawString(fontRenderer, I18n.format("config.stashradar.choice." + style)
                + ("off".equals(style) ? "" : " · " + I18n.format("config.stashradar.choice." + type)), x0 + 4, by + s + 8, 0xC0C0C0);
        int cy = by + s + 32;
        if (Boolean.parseBoolean(work.shown("chatResults"))) {
            int chat = StashRadarSettings.CHAT_COLORS[StashRadarSettings.nearestChatColor(StashRadarSettings.rgb(work.shown("chatColor")))];
            int cx = x0 + 4;
            fontRenderer.drawStringWithShadow("[", cx, cy, 0x555555);
            cx += fontRenderer.getStringWidth("[");
            fontRenderer.drawStringWithShadow("Stash Radar", cx, cy, chat);
            cx += fontRenderer.getStringWidth("Stash Radar");
            fontRenderer.drawStringWithShadow("] Found ", cx, cy, chat);
            cx += fontRenderer.getStringWidth("] Found ");
            fontRenderer.drawStringWithShadow("37 Diamond", cx, cy, 0xFFFFFF);
        } else {
            drawString(fontRenderer, I18n.format("screen.stashradar.config.noChat"), x0 + 4, cy, 0x808080);
        }
        StashRadarClientConfig hud = new StashRadarClientConfig();
        for (Setting st : StashRadarSettings.CLIENT) {
            StashRadarSettings.setText(hud, st, work.client.get(st.key));
        }
        if ((page == 2 || page == 3)) {
            if (hud.hudEnabled) {
                Hud112.Result r = new Hud112.Result();
                r.label = "Diamond";
                r.total = 37;
                r.spots.add(new int[]{0, 0, 0, 20});
                r.spots.add(new int[]{0, 0, 0, 17});
                Hud112.draw(fontRenderer, hud, Hud112.lines(hud, r, null, 9000), width, height);
            } else {
                drawString(fontRenderer, I18n.format("screen.stashradar.config.hudOff"), x0 + 4, y1 - 12, 0x808080);
            }
        }
        previewFrames++;
    }

    private static void edge(int ax, int ay, int bx, int by, double gap, int s, int dot, int color) {
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay));
        int n = (int) Math.max(1, Math.round(len / Math.max(1.0, gap * s)));
        for (int i = 0; i <= n; i++) {
            int x = (int) Math.round(ax + (bx - ax) * (double) i / n), y = (int) Math.round(ay + (by - ay) * (double) i / n);
            drawRect(x - dot / 2, y - dot / 2, x - dot / 2 + dot, y - dot / 2 + dot, color);
        }
    }
}
