package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.logiclib.platform.Services;
import com.cosmiclogic.logiclib.client.LogicColorScreen;
import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarFiles;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSettings.Kind;
import com.cosmiclogic.stashradar.StashRadarSettings.Setting;
import com.cosmiclogic.stashradar.search.Highlighter;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client test (1.2.0), run by CI on every loader and version in a real game: only when
 * config/stashradar-clienttest.txt exists. It drives the settings screen (every page, a theme, Save, Reset),
 * checks every client setting (works, a bad value falls back to the default, reset), sends the player's look to
 * the built-in server and runs a real search to check the HUD data, the chosen particle and the glow color.
 * The screen stays open while it runs, so the runtime test waits for it. Ends with
 * "Stash Radar client test PASSED (n checks)" or "... FAILED: reasons" in the log.
 */
public final class ClientTest {

    private static int step = -1;
    private static int framesAtPage;
    private static int colorsPicked;
    private static int pagesDrawn;
    private static int wait;
    private static int checks;
    private static final List<String> failures = new ArrayList<>();
    private static ConfigScreen screen;
    private static BlockPos chest;
    private static StashRadarClientConfig before;

    private ClientTest() {
    }

    private static boolean enabled() {
        return Files.exists(Services.PLATFORM.getConfigDir().resolve("stashradar-clienttest.txt"));
    }

    static void tick(Minecraft mc) {
        if (step == -2 || mc.player == null) {
            return;
        }
        if (step == -1) {
            if (!enabled()) {
                step = -2;
                return;
            }
            if (mc.player.tickCount < 20 || mc.getSingleplayerServer() == null) {
                return;
            }
            step = 0;
        }
        try {
            run(mc);
        } catch (Throwable t) {
            fail("step " + step + " threw " + t);
            finish(mc);
        }
    }

    /** Puts the mouse on a slot. */
    private static void pointMouse(Minecraft mc, Object screen, net.minecraft.world.inventory.Slot slot) throws ReflectiveOperationException {
        //#if MC >= 26.4
        for (Object group : ((net.minecraft.client.gui.screens.Screen) screen).children()) {
            if (!(group instanceof net.minecraft.client.gui.components.inventory.SlotGroup)) {
                continue;
            }
            for (net.minecraft.client.gui.components.inventory.SlotWidget w : ((net.minecraft.client.gui.components.inventory.SlotGroup) group).children()) {
                if (w.slot() == slot) {
                    double size = mc.getWindow().getScreenWidth() / (double) mc.getWindow().getGuiScaledWidth();
                    mouse(mc, "xpos", (w.getX() + 9) * size);
                    mouse(mc, "ypos", (w.getY() + 9) * size);
                }
            }
        }
        //#else
        StashRadarClient.hoveredSlot().set(screen, slot);
        //#endif
    }

    //#if MC >= 26.4
    private static void mouse(Minecraft mc, String field, double at) throws ReflectiveOperationException {
        java.lang.reflect.Field f = net.minecraft.client.MouseHandler.class.getDeclaredField(field);
        f.setAccessible(true);
        f.setDouble(mc.mouseHandler, at);
    }
    //#endif

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            fail(what);
        }
    }

    private static void fail(String what) {
        failures.add(what);
        StashRadar.LOG.error("Stash Radar client test: FAILED check: {}", what);
    }

    private static void run(Minecraft mc) throws Exception {
        switch (step) {
            case 0:
                String key = StashRadarClient.KEY.getDefaultKey().getName();
                check("default search key is K (is " + key + ")", "key.keyboard.k".equals(key));
                // Press K the way Minecraft reports it: the search screen must open.
                net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.k"));
                StashRadarClient.open(mc, null);
                StashRadarClient.onKeyInput();
                check("K opens the search screen", StashRadarClient.screen(mc) instanceof SearchScreen);
                check("Enter is the game's own Enter key", SearchScreen.isEnter(com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.enter").getValue()) && !SearchScreen.isEnter(StashRadarClient.KEY.getDefaultKey().getValue()));
                favoriteChecks();
                check("no plugin sync command on a server with the mod", StashRadarClient.pluginSync(mc) == null);
                SearchScreen search = (SearchScreen) StashRadarClient.screen(mc);
                if (StashRadarClient.favorites().has("minecraft:diamond")) {
                    StashRadarClient.favorites().toggle("minecraft:diamond");
                }
                StashRadarClient.favorites().toggle("minecraft:diamond");
                search.showStart();
                check("a favorite is on top of the empty search screen", "minecraft:diamond".equals(search.rowQuery(0)));
                check("clicking the star unpins it", search.clickRow(0, true) && !StashRadarClient.favorites().has("minecraft:diamond")
                        && StashRadarClient.screen(mc) == search);
                check("enchantments are offered (1.12.0)", "enchanted mending".equals(search.firstFor("mendi")) && "enchanted sharpness IV".equals(search.firstFor("sharpness 4"))
                        && "damaged".equals(search.firstFor("worn out")));
                search.showStart();
                settingsChecks();
                fileChecks();
                before = copy(StashRadar.clientConfig());
                screen = new ConfigScreen(null);
                framesAtPage = ConfigScreen.previewFrames;
                StashRadarClient.open(mc, screen);
                step = 1;
                wait = 0;
                return;
            case 1: {
                // Show every page for a few frames (the preview draws on each).
                Object now = StashRadarClient.screen(mc);
                if (!(now instanceof ConfigScreen)) {
                    fail("settings screen didn't stay open");
                    finish(mc);
                    return;
                }
                ConfigScreen s = (ConfigScreen) now;
                screen = s;
                // Next page once this one has drawn its preview at least once (slow CI machines draw few frames).
                if (ConfigScreen.previewFrames > framesAtPage) {
                    pagesDrawn++;
                    framesAtPage = ConfigScreen.previewFrames;
                    wait = 0;
                    if (s.page() + 1 < ConfigScreen.PAGES.size()) {
                        s.go(s.page() + 1);
                    } else {
                        check("preview drawn on every page (" + pagesDrawn + " pages)", pagesDrawn == ConfigScreen.PAGES.size());
                        s.go(0);
                        screen().pickColor(ConfigScreen.PAGES.get(0).get(1));
                        step = 10;
                    }
                } else if (++wait > 200) {
                    fail("page " + s.page() + " never drew its preview");
                    finish(mc);
                }
                return;
            }
            case 10: {
                // The color picker (1.6.0), from the first page: Cancel changes nothing, Done keeps the color.
                if (!(StashRadarClient.screen(mc) instanceof LogicColorScreen)) {
                    fail("the color picker didn't stay open");
                    finish(mc);
                    return;
                }
                LogicColorScreen picker = (LogicColorScreen) StashRadarClient.screen(mc);
                if (picker.frames() == 0) {
                    if (++wait > 200) {
                        fail("the color picker was never drawn");
                        finish(mc);
                    }
                    return;
                }
                wait = 0;
                boolean first = colorsPicked++ == 0;
                check("the picker starts with the color in use", picker.color().equals(StashRadarSettings.color(first ? StashRadar.config().highlightColor : StashRadar.clientConfig().hudTextColor)));
                picker.pick("#3366CC");
                if (first) {
                    picker.onClose();
                    ConfigScreen s = screen();
                    check("Cancel in the picker keeps \"server default\"", s != null && "".equals(s.work.look.get("highlightColor")));
                    s.pickColor(ConfigScreen.PAGES.get(0).get(4));
                } else {
                    picker.pressDone();
                    ConfigScreen s = screen();
                    check("Done in the picker keeps the color", s != null && "#3366CC".equals(s.work.client.get("hudTextColor")));
                    step = 2;
                }
                return;
            }
            case 2: {
                // Pick a theme and some choices, then Save.
                // The theme button is on the page with the color boxes, which must follow it.
                for (int i = 0; i < StashRadarSettings.THEMES.size(); i++) {
                    screen().pressTheme();
                    if ("#E69F00".equals(screen().work.client.get("hudAccentColor"))) {
                        break;
                    }
                }
                ConfigScreen.Working w = screen().working();
                w.look.put("particleType", "flame");
                w.look.put("outlineStyle", "lines");
                w.client.put("hudEnabled", "true");
                w.client.put("hudCorner", "bottom_right");
                w.client.put("hudScale", "1.5");
                // A bad value must block Save and name the setting.
                w.client.put("hudOpacity", "250");
                screen().pressSave();
                check("Save refuses hudOpacity 250", w.message != null && StashRadar.clientConfig().hudEnabled == before.hudEnabled);
                w.client.put("hudOpacity", "70");
                screen().pressSave();
                StashRadarClientConfig c = StashRadar.clientConfig();
                check("Save wrote hudEnabled", c.hudEnabled);
                check("Save wrote hudCorner", "bottom_right".equals(c.hudCorner));
                check("Save wrote hudScale", c.hudScale == 1.5);
                check("Save wrote hudOpacity", c.hudOpacity == 70);
                check("theme wrote hudAccentColor", "#E69F00".equals(c.hudAccentColor));
                check("Save wrote my look", "#E69F00".equals(c.look.get("highlightColor")) && "flame".equals(c.look.get("particleType")));
                StashRadarClient.sync(mc, true);
                step = 3;
                wait = 0;
                // keep a screen up so the runtime test waits for us
                screen = new ConfigScreen(null);
                StashRadarClient.open(mc, screen);
                return;
            }
            case 3: {
                Map<String, String> onServer = StashRadar.players().get(mc.player.getUUID());
                if ("#E69F00".equals(onServer.get("highlightColor"))) {
                    check("server got my look", true);
                    placeChest(mc);
                    step = 4;
                    wait = 0;
                } else if (++wait > 100) {
                    fail("server never got my look (has: " + onServer + ")");
                    finish(mc);
                }
                return;
            }
            case 4:
                if (++wait == 10) {
                    Hud.clear();
                    // One click on a favorite searches for it.
                    StashRadarClient.favorites().toggle("minecraft:diamond");
                    SearchScreen favorites = new SearchScreen();
                    StashRadarClient.open(mc, favorites);
                    favorites.showStart();
                    favorites.clickRow(0, false);
                    check("a click on a favorite closes the screen and searches", !(StashRadarClient.screen(mc) instanceof SearchScreen));
                    StashRadarClient.favorites().toggle("minecraft:diamond");
                    screen = new ConfigScreen(null);
                    StashRadarClient.open(mc, screen);
                    wait = 0;
                    step = 5;
                }
                return;
            case 5: {
                Hud.Result r = Hud.current();
                if (r != null && r.total > 0) {
                    check("HUD data arrived (" + r.total + " " + r.label + ")", r.total == 5 && r.spots.size() == 1);
                    check("HUD data was taken out of chat", Hud.caught > 0);
                    ServerPlayer sp = serverPlayer(mc);
                    Highlighter.Plan plan = sp == null ? null : Highlighter.current(sp);
                    check("highlight uses my particle", plan != null && "flame".equals(plan.particle));
                    check("highlight uses lines spacing", plan != null && plan.spacing == StashRadarSettings.LINE_SPACING);
                    check("highlight glow color", plan != null && plan.glowColor == 0xFFAA00);
                    step = 11;
                    wait = 0;
                } else if (++wait > 100) {
                    fail("no HUD data after the search");
                    finish(mc);
                }
                return;
            }
            case 11:
                // 1.7.0: put a list together with Shift+click and search it, after the server's wait between searches.
                if (++wait == 120) {
                    Hud.clear();
                    SearchScreen lists = new SearchScreen();
                    StashRadarClient.open(mc, lists);
                    lists.pressClear();
                    check("Shift+click puts an item on the list", "all diamond,".equals(lists.shiftClick("diamond", "minecraft:diamond")));
                    check("the screen stays open meanwhile", StashRadarClient.screen(mc) == lists);
                    check("an amount can be typed in front", "all diamond, 64 emerald".equals(lists.shiftClick("64 emerald", "minecraft:emerald")));
                    lists.shiftClick("dirt", "minecraft:dirt");
                    check("Shift+click again takes it off", "all diamond, 64 emerald".equals(lists.shiftClick("dirt", "minecraft:dirt")));
                    lists.pressList();
                    check("searching the list closes the screen", StashRadarClient.screen(mc) != lists);
                    check("the list is in the recent searches", StashRadarClient.recent().contains("all diamond, 64 emerald"));
                    StashRadarClient.forgetRecent("all diamond, 64 emerald");
                    screen = new ConfigScreen(null);
                    StashRadarClient.open(mc, screen);
                    step = 12;
                    wait = 0;
                }
                return;
            case 12: {
                Hud.Result r = Hud.current();
                if (r != null) {
                    check("HUD shows the list (" + r.label + " " + r.list + ")", r.label.equals("1 of 2 items") && r.spots.size() == 1
                            && r.list.equals(java.util.Arrays.asList("Diamond x5", "Emerald 0/64")));
                    step = 13;
                    wait = 0;
                } else if (++wait > 100) {
                    fail("no HUD data after the list search");
                    finish(mc);
                }
                return;
            }
            case 13:
                // 1.8.0: the search key over an item in an inventory, after the server's wait between searches.
                if (++wait == 120) {
                    Hud.clear();
                    SearchScreen box = new SearchScreen();
                    StashRadarClient.open(mc, box);
                    check("typing in a text box is noticed", StashRadarClient.typing(box));
                    StashRadarClient.open(mc, new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
                    Object inventory = StashRadarClient.screen(mc);
                    check("an inventory without a text box", !StashRadarClient.typing(inventory));
                    check("nothing under the mouse: nothing happens", !StashRadarClient.pointAt(mc, inventory) && StashRadarClient.screen(mc) == inventory);
                    // a real slot of the inventory (the top left one), with a diamond in it only for this test
                    net.minecraft.world.inventory.Slot slot =
                            ((net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) inventory).getMenu().slots.get(9);
                    ItemStack was = slot.getItem();
                    slot.set(new ItemStack(Items.DIAMOND));
                    pointMouse(mc, inventory, slot);
                    check("the slot under the mouse is found", StashRadarClient.slotUnderMouse(inventory) == slot);
                    StashRadar.clientConfig().pointSearch = false;
                    check("point and search can be turned off", !StashRadarClient.pointAt(mc, inventory) && StashRadarClient.screen(mc) == inventory);
                    StashRadar.clientConfig().pointSearch = true;
                    StashRadarClient.forgetRecent("minecraft:diamond");
                    check("the key over an item searches for it", StashRadarClient.pointAt(mc, inventory));
                    slot.set(was);
                    check("the inventory closes to show the results", StashRadarClient.screen(mc) == null);
                    check("it's in the recent searches", StashRadarClient.recent().contains("minecraft:diamond"));
                    screen = new ConfigScreen(null);
                    StashRadarClient.open(mc, screen);
                    step = 14;
                    wait = 0;
                }
                return;
            case 14: {
                Hud.Result r = Hud.current();
                if (r != null) {
                    check("the item under the mouse was found (" + r.total + " " + r.label + ")", r.total == 5);
                    //#if MC >= 1.17
                    net.minecraft.world.entity.player.Inventory mine = mc.player.getInventory();
                    //#else
                    net.minecraft.world.entity.player.Inventory mine = mc.player.inventory;
                    //#endif
                    ItemStack old = mine.getItem(8);
                    mine.setItem(8, new ItemStack(Items.TORCH, 10));
                    String low = com.cosmiclogic.stashradar.search.Pointed.refill(mc.player);
                    check("the hotbar needs torches (" + low + ")", low != null && low.contains("64 torch"));
                    mine.setItem(8, old);
                    check("a plain item is searched by id", "minecraft:diamond".equals(StashRadarClient.query(mc, new ItemStack(Items.DIAMOND))));
                    openChest(mc);   // 1.9.0: the search above was for diamonds
                    slotFrames = SlotGlow.frames;
                    step = 15;
                    wait = 0;
                } else if (++wait > 100) {
                    fail("no HUD data after searching for the item under the mouse");
                    finish(mc);
                }
                return;
            }
            case 15:
                if (SlotGlow.frames > slotFrames) {
                    net.minecraft.client.gui.screens.Screen open = (net.minecraft.client.gui.screens.Screen) StashRadarClient.screen(mc);
                    check("the slot with diamonds is lit (" + SlotGlow.lit.size() + ")", SlotGlow.lit.size() == 1 && !SlotGlow.lit.get(0).inside);
                    int left = (open.width - 176) / 2 + 8, top = (open.height - 168) / 2 + 18;
                    check("in the right place (" + SlotGlow.lit.get(0).x + ", " + SlotGlow.lit.get(0).y + " for " + left + ", " + top + ")",
                            SlotGlow.lit.get(0).x == left && Math.abs(SlotGlow.lit.get(0).y - top) <= 1);
                    check("the line above the chest", SlotGlow.lines.size() == 1 && "Diamond 5".equals(SlotGlow.lines.get(0)[0]) || top < 30);
                    StashRadar.clientConfig().slotHighlight = false;
                    SlotGlow.tick(mc);
                    check("lit slots can be turned off", SlotGlow.lit.isEmpty() && SlotGlow.lines.isEmpty());
                    StashRadar.clientConfig().slotHighlight = true;
                    SlotGlow.search(mc, "all 1 diamond, 64 dirt 32");
                    SlotGlow.tick(mc);
                    check("a list lights up both, in two colors", SlotGlow.lit.size() == 2 && SlotGlow.lit.get(0).rgb != SlotGlow.lit.get(1).rgb);
                    //#if MC >= 1.17
                    net.minecraft.world.entity.player.Inventory bag = mc.player.getInventory();
                    //#else
                    net.minecraft.world.entity.player.Inventory bag = mc.player.inventory;
                    //#endif
                    ItemStack before8 = bag.getItem(8);
                    bag.setItem(8, new ItemStack(Items.DIAMOND, 1));
                    SlotGlow.tick(mc);
                    check("enough diamonds: their slot goes dark", SlotGlow.lit.size() == 1);
                    bag.setItem(8, before8);
                    // A /find typed in the chat counts too.
                    SlotGlow.search(mc, "minecraft:diamond");
                    //#if MC >= 1.21.9
                    net.minecraft.client.gui.screens.ChatScreen typed = new net.minecraft.client.gui.screens.ChatScreen("/find dirt 16", false);
                    //#else
                    net.minecraft.client.gui.screens.ChatScreen typed = new net.minecraft.client.gui.screens.ChatScreen("/find dirt 16");
                    //#endif
                    StashRadarClient.open(mc, typed);
                    SlotGlow.tick(mc);
                    screen = new ConfigScreen(null);
                    StashRadarClient.open(mc, screen);
                    SlotGlow.tick(mc);
                    check("a /find typed in chat counts", SlotGlow.wanted().size() == 1 && "Dirt".equals(SlotGlow.wanted().get(0).name));
                    // 1.10.0: on to the next result, and an edit of the settings file while the game runs
                    Path file = Services.PLATFORM.getConfigDir().resolve("stashradar-client.json");
                    String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                    Files.write(file, text.replaceAll("\"hudOffsetX\": \\d+", "\"hudOffsetX\": 17").getBytes(StandardCharsets.UTF_8));
                    com.cosmiclogic.stashradar.command.Guide.lastBar = "";
                    Hud.clear();
                    check("on to the next result", StashRadarClient.findNext(mc));
                    step = 16;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("no slot lit up in the open chest");
                    finish(mc);
                }
                return;
            case 16: {
                String bar = com.cosmiclogic.stashradar.command.Guide.lastBar;
                Hud.Result r = Hud.current();
                if (r != null && !bar.isEmpty() && StashRadar.clientConfig().hudOffsetX == 17) {
                    check("the edited settings file is used without a restart", true);
                    check("the HUD shows the next one (" + r.total + ")", r.total == 5 && r.spots.size() == 1);
                    check("the line above the hotbar (" + bar + ")", bar.endsWith(": 5 Diamond in Chest (last one)"));
                    ServerPlayer sp = serverPlayer(mc);
                    check("only that chest is lit", sp != null && Highlighter.shows(sp, chest) && Highlighter.secondsLeft(sp) > 20);
                    // 1.11.0: the Storage screen, while the chest still has its diamonds
                    StockScreen.frames = 0;
                    stockAnswers = StockScreen.answers;
                    StashRadarClient.open(mc, new StockScreen());
                    step = 18;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("/find next: HUD " + (r != null) + ", line \"" + bar + "\", edited setting " + StashRadar.clientConfig().hudOffsetX);
                    finish(mc);
                }
                return;
            }
            case 18: {
                Object open = StashRadarClient.screen(mc);
                // (120 ticks: the server's wait between searches has to be over before the click at the end)
                if (++wait >= 120 && open instanceof StockScreen && StockScreen.answers > stockAnswers && StockScreen.frames > 0) {
                    StockScreen storage = (StockScreen) open;
                    com.cosmiclogic.stashradar.StashRadarStock stock = StockScreen.stock();
                    check("everything stored nearby arrived (" + stock.summary() + ")", stock.get("minecraft:diamond") != null
                            && stock.get("minecraft:diamond").count >= 5 && stock.containers >= 1 && stock.free < stock.slots);
                    check("the filter", storage.filter("DIAM").contains("Diamond") && storage.filter("no such thing").isEmpty());
                    com.cosmiclogic.stashradar.StashRadarStock.Sort was = storage.pressSort();
                    check("another order, and back again", storage.pressSort() != was && storage.pressSort() != was);
                    storage.filter("minecraft:diamond");
                    if (SearchScreen.listed("minecraft:diamond")) {   // still there from the list test
                        SearchScreen.toggleBasket("minecraft:diamond", 0);
                    }
                    storage.clickRow(0, true);
                    check("Shift+click puts it on the list", SearchScreen.listed("minecraft:diamond") && StashRadarClient.screen(mc) == storage);
                    storage.clickRow(0, true);
                    check("and takes it off again", !SearchScreen.listed("minecraft:diamond"));
                    StashRadarClient.forgetRecent("minecraft:diamond");
                    Hud.clear();
                    storage.clickRow(0, false);
                    check("a click searches for it", !(StashRadarClient.screen(mc) instanceof StockScreen) && StashRadarClient.recent().contains("minecraft:diamond"));
                    screen = new ConfigScreen(null);
                    StashRadarClient.open(mc, screen);
                    step = 19;
                    wait = 0;
                } else if (wait > 400) {
                    fail("the Storage screen: open " + (open instanceof StockScreen) + ", answers " + (StockScreen.answers - stockAnswers) + ", frames " + StockScreen.frames);
                    finish(mc);
                }
                return;
            }
            case 19:
                if (Hud.current() != null) {
                    check("and lights up where it is (" + Hud.current().total + ")", Hud.current().total == 5);
                    com.cosmiclogic.stashradar.command.Guide.lastBar = "";
                    StashRadarClient.findNext(mc);
                    step = 20;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("no HUD data after a click in the Storage screen");
                    finish(mc);
                }
                return;
            case 20:
                if (!com.cosmiclogic.stashradar.command.Guide.lastBar.isEmpty()) {
                    empty(mc);
                    step = 17;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("/find next after a click in the Storage screen");
                    finish(mc);
                }
                return;
            case 17: {
                // The chest was emptied: it goes on by itself, and this was the last one.
                ServerPlayer sp = serverPlayer(mc);
                if (sp != null && Highlighter.current(sp) == null && Hud.current() == null) {
                    check("an empty chest goes dark by itself", com.cosmiclogic.stashradar.command.Guide.route(sp).full().isEmpty());
                    putAway(mc, 5, 10);
                    step = 21;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("the emptied chest is still lit");
                    finish(mc);
                }
                return;
            }
            // 1.13.0: where does this go? 10 diamonds in the inventory, 5 in the chest.
            case 21:
                if (++wait == 120) {   // the server's wait between searches
                    com.cosmiclogic.stashradar.command.Guide.lastBar = "";
                    Hud.clear();
                    check("where does this go", StashRadarClient.findPlace(mc, "all"));
                } else if (wait > 120 && Hud.current() != null) {
                    check("10 diamonds belong in one chest (" + Hud.current().total + ")", Hud.current().total == 10 && Hud.current().spots.size() == 1);
                    StashRadarClient.findNext(mc);
                    step = 22;
                    wait = 0;
                } else if (wait > 400) {
                    fail("no answer to where things go");
                    finish(mc);
                }
                return;
            case 22: {
                String way = com.cosmiclogic.stashradar.command.Guide.lastBar;
                if (!way.isEmpty()) {
                    check("the way there (" + way + ")", way.endsWith(": put 10 Diamond in Chest (last one)"));
                    putAway(mc, 15, 0);
                    step = 23;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("/find next to where things go");
                    finish(mc);
                }
                return;
            }
            case 23: {
                ServerPlayer sp = serverPlayer(mc);
                if (sp != null && Highlighter.current(sp) == null && Hud.current() == null) {
                    com.cosmiclogic.stashradar.StashRadarRoute route = com.cosmiclogic.stashradar.command.Guide.route(sp);
                    check("put in: it goes dark by itself", route.putting && route.full().isEmpty());
                    putAway(mc, 0, 0);
                    step = 6;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("the chest is still lit after everything was put in");
                    finish(mc);
                }
                return;
            }
            case 6:
                if (++wait >= 20) {
                    check("HUD drawn (" + Hud.frames + " frames)", Hud.frames > 0);
                    // Reset to defaults + Save: everything back, my look empty again on the server.
                    screen().pressReset();
                    ConfigScreen s = screen();
                    s.pressSave();
                    StashRadarClientConfig c = StashRadar.clientConfig();
                    boolean allDefault = true;
                    for (Setting st : StashRadarSettings.CLIENT) {
                        if (!st.def.equals(StashRadarSettings.getText(c, st))) {
                            allDefault = false;
                            fail("reset left " + st.key + " = " + StashRadarSettings.getText(c, st));
                        }
                    }
                    check("Reset to defaults (client)", allDefault);
                    check("Reset to defaults (my look empty)", c.look.isEmpty());
                    StashRadarConfig world = StashRadar.config();
                    boolean worldDefault = true;
                    for (Setting st : StashRadarSettings.SERVER) {
                        if (st.kind != Kind.LIST && !st.def.equals(StashRadarSettings.getText(world, st))) {
                            worldDefault = false;
                            fail("reset left world " + st.key + " = " + StashRadarSettings.getText(world, st));
                        }
                    }
                    check("Reset to defaults (world)", worldDefault);
                    StashRadarClient.sync(mc, true);
                    screen = new ConfigScreen(null);
                    StashRadarClient.open(mc, screen);
                    step = 7;
                    wait = 0;
                }
                return;
            case 7:
                if (StashRadar.players().get(mc.player.getUUID()).isEmpty()) {
                    check("server look cleared after reset", true);
                    finish(mc);
                } else if (++wait > 100) {
                    fail("server still has my look after reset");
                    finish(mc);
                }
                return;
            default:
                // done
        }
    }

    /** Pinned searches: the file keeps them in order, a second click unpins, a hand-edited file is cleaned up. */
    private static void favoriteChecks() throws java.io.IOException {
        java.nio.file.Path f = Services.PLATFORM.getConfigDir().resolve("stashradar-favorites-test.txt");
        Files.write(f, java.util.Arrays.asList("#minecraft:logs", "", " name \"ore box\" ", "#minecraft:logs"), java.nio.charset.StandardCharsets.UTF_8);
        com.cosmiclogic.stashradar.StashRadarFavorites fav = new com.cosmiclogic.stashradar.StashRadarFavorites(f);
        check("favorites file: read, trimmed, no doubles", fav.list().equals(java.util.Arrays.asList("#minecraft:logs", "name \"ore box\"")));
        check("favorite pinned", fav.toggle("minecraft:diamond") && fav.has("minecraft:diamond"));
        check("favorite unpinned", !fav.toggle("#minecraft:logs"));
        check("favorites kept after a restart", new com.cosmiclogic.stashradar.StashRadarFavorites(f).list()
                .equals(java.util.Arrays.asList("name \"ore box\"", "minecraft:diamond")));
        for (int i = 0; i < 100; i++) {
            fav.toggle("minecraft:test_" + i);
        }
        check("favorites limit", fav.list().size() == com.cosmiclogic.stashradar.StashRadarFavorites.MAX && !fav.toggle("minecraft:one_more"));
        Files.delete(f);
    }

    private static ConfigScreen screen() {
        Object now = StashRadarClient.screen(Minecraft.getInstance());
        if (now instanceof ConfigScreen) {
            screen = (ConfigScreen) now;
        }
        return screen;
    }

    /** Every client setting: a valid value is kept, a bad one falls back to the default with a warning, reset works. */
    private static void settingsChecks() {
        for (Setting s : StashRadarSettings.CLIENT) {
            StashRadarClientConfig c = new StashRadarClientConfig();
            String good = sample(s);
            check(s.key + " takes " + good, StashRadarSettings.setText(c, s, good) && good.equals(StashRadarSettings.getText(c, s)));
            if (forceBad(c, s)) {
                List<String> w = StashRadarSettings.validate(c, StashRadarSettings.CLIENT);
                check(s.key + " bad value falls back", s.def.equals(StashRadarSettings.getText(c, s)) && !w.isEmpty());
            }
            StashRadarSettings.setText(c, s, good);
            StashRadarSettings.reset(c, StashRadarSettings.CLIENT);
            check(s.key + " reset", s.def.equals(StashRadarSettings.getText(c, s)));
        }
        for (Setting s : StashRadarSettings.LOOK) {
            Map<String, String> look = new LinkedHashMap<>();
            look.put(s.key, sample(s));
            look.put("nonsense", "1");
            StashRadarSettings.cleanLook(look);
            check("my look keeps " + s.key, sample(s).equals(look.get(s.key)) && !look.containsKey("nonsense"));
            look.put(s.key, "???");
            List<String> w = StashRadarSettings.cleanLook(look);
            check("my look drops bad " + s.key, !look.containsKey(s.key) && !w.isEmpty());
        }
    }

    /** A wrong-typed value in the client file is fixed on load; the other values stay. */
    private static void fileChecks() throws Exception {
        Path tmp = Services.PLATFORM.getConfigDir().resolve("stashradar-clienttest-tmp.json");
        Files.write(tmp, "{ \"hudEnabled\": \"maybe\", \"hudScale\": \"big\", \"hudOffsetX\": 12, \"hudCorner\": 5, \"look\": [] }"
                .getBytes(StandardCharsets.UTF_8));
        List<String> w = StashRadarFiles.fixTypes(tmp, StashRadarClientConfig.class);
        String fixed = new String(Files.readAllBytes(tmp), StandardCharsets.UTF_8);
        check("client file: 3 bad types reported (" + w.size() + ")", w.size() == 3);
        check("client file: good value kept", fixed.contains("\"hudOffsetX\": 12") && !fixed.contains("maybe"));
        check("client file: number written as text is kept as text", fixed.contains("\"hudCorner\": \"5\""));
        Files.deleteIfExists(tmp);
    }

    private static String sample(Setting s) {
        switch (s.kind) {
            case INT:
                return String.valueOf((long) Math.min(s.max, s.min + 1));
            case DOUBLE:
                return StashRadarSettings.trimNumber(Math.min(s.max, s.min + 0.25));
            case BOOL:
                return "true".equals(s.def) ? "false" : "true";
            case COLOR:
                return "#FF8800";
            case CHOICE:
                return s.choices.get(s.choices.size() - 1);
            default:
                return s.def;
        }
    }

    /** Puts a bad value in the field; false for on/off settings (a loaded boolean can't be bad: the file check covers them). */
    private static boolean forceBad(Object c, Setting s) {
        try {
            java.lang.reflect.Field f = c.getClass().getField(s.key);
            Class<?> t = f.getType();
            if (t == int.class) {
                f.setInt(c, (int) s.max + 1000);
            } else if (t == double.class) {
                f.setDouble(c, s.max + 1000);
            } else if (t == String.class) {
                f.set(c, "not-a-" + s.kind.name().toLowerCase(java.util.Locale.ROOT));
            } else {
                return false;
            }
            return true;
        } catch (Exception e) {
            fail("couldn't set a bad " + s.key);
            return false;
        }
    }

    private static StashRadarClientConfig copy(StashRadarClientConfig c) {
        StashRadarClientConfig out = new StashRadarClientConfig();
        for (Setting s : StashRadarSettings.CLIENT) {
            StashRadarSettings.setText(out, s, StashRadarSettings.getText(c, s));
        }
        return out;
    }

    private static int slotFrames;
    private static int stockAnswers;

    /** A chest screen with diamonds in the first slot and dirt in the second (only on this side: nothing is clicked). */
    private static void openChest(Minecraft mc) {
        //#if MC >= 1.17
        net.minecraft.world.entity.player.Inventory mine = mc.player.getInventory();
        //#else
        net.minecraft.world.entity.player.Inventory mine = mc.player.inventory;
        //#endif
        net.minecraft.world.inventory.ChestMenu menu = net.minecraft.world.inventory.ChestMenu.threeRows(0, mine);
        menu.getSlot(0).set(new ItemStack(Items.DIAMOND, 5));
        menu.getSlot(1).set(new ItemStack(Items.DIRT, 10));
        StashRadarClient.open(mc, new net.minecraft.client.gui.screens.inventory.ContainerScreen(menu, mine, net.minecraft.network.chat.Component.nullToEmpty("Test chest")));
    }

    private static ServerPlayer serverPlayer(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        return server == null ? null : server.getPlayerList().getPlayer(mc.player.getUUID());
    }

    private static void placeChest(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        ServerPlayer sp = serverPlayer(mc);
        if (server == null || sp == null) {
            fail("no built-in server player");
            return;
        }
        chest = sp.blockPosition().offset(3, 0, 3);
        final BlockPos pos = chest;
        server.execute(() -> {
            ServerLevel level = com.cosmiclogic.stashradar.search.Players.level(sp);
            level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3);
            Object be = level.getBlockEntity(pos);
            if (be instanceof Container) {
                ((Container) be).setItem(0, new ItemStack(Items.DIAMOND, 5));
            }
        });
    }

    private static void empty(Minecraft mc) {
        ServerPlayer sp = serverPlayer(mc);
        final BlockPos pos = chest;
        mc.getSingleplayerServer().execute(() -> {
            Object be = com.cosmiclogic.stashradar.search.Players.level(sp).getBlockEntity(pos);
            if (be instanceof Container) {
                ((Container) be).setItem(0, ItemStack.EMPTY);
            }
        });
    }

    /** This many diamonds in the chest and in the first slot of the player's inventory (not the hotbar). */
    private static void putAway(Minecraft mc, int stored, int carried) {
        ServerPlayer sp = serverPlayer(mc);
        final BlockPos pos = chest;
        mc.getSingleplayerServer().execute(() -> {
            Object be = com.cosmiclogic.stashradar.search.Players.level(sp).getBlockEntity(pos);
            if (be instanceof Container) {
                ((Container) be).setItem(0, new ItemStack(Items.DIAMOND, stored));
            }
            //#if MC >= 1.17
            Container mine = sp.getInventory();
            //#else
            Container mine = sp.inventory;
            //#endif
            for (int i = 9; i < 36; i++) {
                mine.setItem(i, i == 9 ? new ItemStack(Items.DIAMOND, carried) : ItemStack.EMPTY);
            }
        });
    }

    private static void finish(Minecraft mc) {
        step = 99;
        MinecraftServer server = mc.getSingleplayerServer();
        ServerPlayer sp = serverPlayer(mc);
        if (server != null && sp != null && chest != null) {
            final BlockPos pos = chest;
            server.execute(() -> {
                ServerLevel level = com.cosmiclogic.stashradar.search.Players.level(sp);
                Object be = level.getBlockEntity(pos);
                if (be instanceof Container) {
                    ((Container) be).clearContent();
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            });
        }
        if (failures.isEmpty()) {
            StashRadar.LOG.info("Stash Radar client test PASSED ({} checks)", checks);
        } else {
            StashRadar.LOG.error("Stash Radar client test FAILED: {} of {} checks: {}", failures.size(), checks, failures);
        }
        StashRadarClient.open(mc, null);
    }
}
