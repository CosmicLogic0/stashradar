package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.logiclib.platform.Services;
import com.cosmiclogic.logiclib.client.LogicColorScreen;
import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSettings.Kind;
import com.cosmiclogic.stashradar.StashRadarSettings.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.12.2 client test (1.2.0), run by CI only when config/stashradar-clienttest.txt exists: every page of the
 * settings screen, a theme + Save, a bad value refused, my look sent to the built-in server, a real search
 * (HUD data hidden from chat, my particle and glow color used), Reset to defaults, and the server's copy cleared.
 */
final class ClientTest112 {

    private static int step = -1;
    private static int framesAtPage;
    private static int colorsPicked;
    private static int pagesDrawn;
    private static int wait;
    private static int checks;
    private static final List<String> failures = new ArrayList<>();
    private static BlockPos chest;

    private ClientTest112() {
    }

    static void tick(Minecraft mc) {
        if (step == -2 || mc.player == null) {
            return;
        }
        if (step == -1) {
            if (!Files.exists(Services.PLATFORM.getConfigDir().resolve("stashradar-clienttest.txt"))) {
                step = -2;
                return;
            }
            if (mc.player.ticksExisted < 20 || mc.getIntegratedServer() == null) {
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

    private static ConfigScreen112 screen(Minecraft mc) {
        return mc.currentScreen instanceof ConfigScreen112 ? (ConfigScreen112) mc.currentScreen : null;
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

    private static void run(Minecraft mc) throws Exception {
        switch (step) {
            case 0:
                for (Setting s : StashRadarSettings.CLIENT) {
                    StashRadarClientConfig c = new StashRadarClientConfig();
                    String good = s.kind == Kind.BOOL ? ("true".equals(s.def) ? "false" : "true")
                            : s.kind == Kind.COLOR ? "#FF8800" : s.kind == Kind.CHOICE ? s.choices.get(s.choices.size() - 1)
                            : s.kind == Kind.INT ? String.valueOf((long) s.min + 1) : StashRadarSettings.trimNumber(s.min + 0.25);
                    check(s.key + " takes " + good, StashRadarSettings.setText(c, s, good));
                    StashRadarSettings.reset(c, StashRadarSettings.CLIENT);
                    check(s.key + " reset", s.def.equals(StashRadarSettings.getText(c, s)));
                }
                favoriteChecks();
                if (StashRadarClient112.favorites().has("minecraft:diamond")) {
                    StashRadarClient112.favorites().toggle("minecraft:diamond");
                }
                StashRadarClient112.favorites().toggle("minecraft:diamond");
                SearchScreen112 search = new SearchScreen112();
                mc.displayGuiScreen(search);
                search.showStart();
                check("a favorite is on top of the empty search screen", "minecraft:diamond".equals(search.rowQuery(0)));
                search.clickRow(0, true);
                check("clicking the star unpins it", !StashRadarClient112.favorites().has("minecraft:diamond") && mc.currentScreen == search);
                framesAtPage = ConfigScreen112.previewFrames;
                mc.displayGuiScreen(new ConfigScreen112(null));
                step = 1;
                wait = 0;
                return;
            case 1: {
                ConfigScreen112 s = screen(mc);
                if (s == null) {
                    fail("settings screen didn't stay open");
                    finish(mc);
                    return;
                }
                if (ConfigScreen112.previewFrames > framesAtPage) {
                    pagesDrawn++;
                    framesAtPage = ConfigScreen112.previewFrames;
                    wait = 0;
                    if (s.page + 1 < ConfigScreen112.PAGES.size()) {
                        s.go(s.page + 1);
                    } else {
                        check("preview drawn on every page (" + pagesDrawn + ")", pagesDrawn == ConfigScreen112.PAGES.size());
                        s.go(0);
                        screen(mc).pickColor(ConfigScreen112.PAGES.get(0).get(1));
                        step = 10;
                    }
                } else if (++wait > 200) {
                    fail("page " + s.page + " never drew its preview");
                    finish(mc);
                }
                return;
            }
            case 10: {
                // The color picker (1.6.0), from the first page: Cancel changes nothing, Done keeps the color.
                if (!(mc.currentScreen instanceof LogicColorScreen)) {
                    fail("the color picker didn't stay open");
                    finish(mc);
                    return;
                }
                LogicColorScreen picker = (LogicColorScreen) mc.currentScreen;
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
                    ConfigScreen112 s = screen(mc);
                    check("Cancel in the picker keeps \"server default\"", s != null && "".equals(s.work.look.get("highlightColor")));
                    s.pickColor(ConfigScreen112.PAGES.get(0).get(4));
                } else {
                    picker.pressDone();
                    ConfigScreen112 s = screen(mc);
                    check("Done in the picker keeps the color", s != null && "#3366CC".equals(s.work.client.get("hudTextColor")));
                    step = 2;
                }
                return;
            }
            case 2: {
                // The theme button is on the page with the color boxes, which must follow it.
                for (int i = 0; i < StashRadarSettings.THEMES.size(); i++) {
                    screen(mc).pressTheme();
                    if ("#E69F00".equals(screen(mc).work.client.get("hudAccentColor"))) {
                        break;
                    }
                }
                ConfigScreen112 s = screen(mc);
                ConfigScreen112.Working w = s.work;
                w.look.put("particleType", "flame");
                w.look.put("outlineStyle", "lines");
                w.client.put("hudEnabled", "true");
                w.client.put("hudOpacity", "250");
                s.pressSave();
                check("Save refuses hudOpacity 250", w.problem && !StashRadar.clientConfig().hudEnabled);
                w.client.put("hudOpacity", "70");
                s.pressSave();
                StashRadarClientConfig c = StashRadar.clientConfig();
                check("Save wrote HUD settings", c.hudEnabled && c.hudOpacity == 70 && "#E69F00".equals(c.hudAccentColor));
                check("Save wrote my look", "#E69F00".equals(c.look.get("highlightColor")) && "flame".equals(c.look.get("particleType")));
                mc.displayGuiScreen(new ConfigScreen112(null));
                step = 3;
                wait = 0;
                return;
            }
            case 3:
                if ("#E69F00".equals(StashRadar.players().get(mc.player.getUniqueID()).get("highlightColor"))) {
                    check("server got my look", true);
                    placeChest(mc);
                    step = 4;
                    wait = 0;
                } else if (++wait > 100) {
                    fail("server never got my look");
                    finish(mc);
                }
                return;
            case 4:
                if (++wait == 10) {
                    Hud112.current = null;
                    // One click on a favorite searches for it.
                    StashRadarClient112.favorites().toggle("minecraft:diamond");
                    SearchScreen112 favorites = new SearchScreen112();
                    mc.displayGuiScreen(favorites);
                    favorites.showStart();
                    favorites.clickRow(0, false);
                    check("a click on a favorite closes the screen and searches", mc.currentScreen != favorites);
                    StashRadarClient112.favorites().toggle("minecraft:diamond");
                    mc.displayGuiScreen(new ConfigScreen112(null));
                    step = 5;
                    wait = 0;
                }
                return;
            case 5: {
                Hud112.Result r = Hud112.current;
                if (r != null && r.total > 0) {
                    check("HUD data arrived", r.total == 5 && r.spots.size() == 1);
                    check("HUD data was taken out of chat", Hud112.caught > 0);
                    EntityPlayerMP sp = serverPlayer(mc);
                    Highlighter112.Plan plan = sp == null ? null : Highlighter112.current(sp);
                    check("highlight uses my particle", plan != null && "flame".equals(plan.particle));
                    check("highlight uses lines", plan != null && plan.spacing == StashRadarSettings.LINE_SPACING);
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
                    Hud112.current = null;
                    SearchScreen112 lists = new SearchScreen112();
                    mc.displayGuiScreen(lists);
                    lists.pressClear();
                    check("Shift+click puts an item on the list", "all diamond,".equals(lists.shiftClick("diamond", "minecraft:diamond")));
                    check("the screen stays open meanwhile", mc.currentScreen == lists);
                    check("an amount can be typed in front", "all diamond, 64 emerald".equals(lists.shiftClick("64 emerald", "minecraft:emerald")));
                    lists.shiftClick("dirt", "minecraft:dirt");
                    check("Shift+click again takes it off", "all diamond, 64 emerald".equals(lists.shiftClick("dirt", "minecraft:dirt")));
                    lists.pressList();
                    check("searching the list closes the screen", mc.currentScreen != lists);
                    mc.displayGuiScreen(new ConfigScreen112(null));
                    step = 12;
                    wait = 0;
                }
                return;
            case 12: {
                Hud112.Result r = Hud112.current;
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
                    Hud112.current = null;
                    SearchScreen112 box = new SearchScreen112();
                    mc.displayGuiScreen(box);
                    check("typing in a text box is noticed", StashRadarClient112.typing(box));
                    check("enchantments are offered (1.12.0)", "enchanted mending".equals(box.firstFor("mendi")) && "enchanted sharpness IV".equals(box.firstFor("sharpness 4"))
                            && "damaged".equals(box.firstFor("worn out")));
                    box.showStart();
                    mc.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(mc.player));
                    net.minecraft.client.gui.inventory.GuiContainer inventory = (net.minecraft.client.gui.inventory.GuiContainer) mc.currentScreen;
                    net.minecraft.inventory.InventoryBasic one = new net.minecraft.inventory.InventoryBasic("test", false, 1);
                    net.minecraft.inventory.Slot slot = new net.minecraft.inventory.Slot(one, 0, 0, 0);
                    check("nothing under the mouse: nothing happens", !StashRadarClient112.pointAt(mc, inventory, null)
                            && !StashRadarClient112.pointAt(mc, inventory, slot) && mc.currentScreen == inventory);
                    one.setInventorySlotContents(0, new ItemStack(Items.DIAMOND));
                    StashRadar.clientConfig().pointSearch = false;
                    check("point and search can be turned off", !StashRadarClient112.pointAt(mc, inventory, slot) && mc.currentScreen == inventory);
                    StashRadar.clientConfig().pointSearch = true;
                    check("the key over an item searches for it", StashRadarClient112.pointAt(mc, inventory, slot));
                    check("the inventory closes to show the results", mc.currentScreen == null);
                    check("blue wool is searched by name", "name Blue Wool".equals(StashRadarClient112.query(new ItemStack(Blocks.WOOL, 1, 11))));
                    ItemStack old = mc.player.inventory.getStackInSlot(8);
                    mc.player.inventory.setInventorySlotContents(8, new ItemStack(Blocks.TORCH, 10));
                    String low = Pointed112.refill(mc.player, true);
                    check("the hotbar needs torches (" + low + ")", low != null && low.contains("64 torch"));
                    mc.player.inventory.setInventorySlotContents(8, old);
                    mc.displayGuiScreen(new ConfigScreen112(null));
                    step = 14;
                    wait = 0;
                }
                return;
            case 14: {
                Hud112.Result r = Hud112.current;
                if (r != null) {
                    check("the item under the mouse was found (" + r.total + " " + r.label + ")", r.total == 5);
                    // 1.9.0: open a chest with diamonds and dirt after the search for diamonds
                    net.minecraft.inventory.InventoryBasic box = new net.minecraft.inventory.InventoryBasic("Test chest", true, 27);
                    box.setInventorySlotContents(0, new ItemStack(Items.DIAMOND, 5));
                    box.setInventorySlotContents(1, new ItemStack(Blocks.DIRT, 10));
                    mc.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiChest(mc.player.inventory, box));
                    slotFrames = SlotGlow112.frames;
                    step = 15;
                    wait = 0;
                } else if (++wait > 100) {
                    fail("no HUD data after searching for the item under the mouse");
                    finish(mc);
                }
                return;
            }
            case 15:
                if (SlotGlow112.frames > slotFrames) {
                    check("the slot with diamonds is lit (" + SlotGlow112.lit + ")", SlotGlow112.lit == 1);
                    check("the line above the chest (" + SlotGlow112.text + ")", SlotGlow112.text.isEmpty() || SlotGlow112.text.equals("Diamond 5"));
                    SlotGlow112.search(mc, "all 1 diamond, 64 dirt 32");
                    slotFrames = SlotGlow112.frames;
                    step = 16;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("no slot lit up in the open chest");
                    finish(mc);
                }
                return;
            case 16:
                if (SlotGlow112.frames > slotFrames) {
                    check("a list lights up both (" + SlotGlow112.lit + ")", SlotGlow112.lit == 2);
                    net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.client.event.ClientChatEvent("/find dirt 16"));
                    check("a /find typed in chat counts (" + SlotGlow112.wanted() + ")", "[dirt]".equals(SlotGlow112.wanted()));
                    mc.displayGuiScreen(new ConfigScreen112(null));
                    // 1.10.0: on to the next result, and an edit of the settings file while the game runs
                    try {
                        java.nio.file.Path file = com.cosmiclogic.logiclib.platform.Services.PLATFORM.getConfigDir().resolve("stashradar-client.json");
                        String text = new String(java.nio.file.Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8);
                        java.nio.file.Files.write(file, text.replaceAll("\"hudOffsetX\": \\d+", "\"hudOffsetX\": 17").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    } catch (java.io.IOException e) {
                        fail("can't edit the settings file: " + e);
                    }
                    Guide112.lastBar = "";
                    Hud112.current = null;
                    check("on to the next result", StashRadarClient112.findNext(mc));
                    step = 17;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("the list lit no slots");
                    finish(mc);
                }
                return;
            case 17: {
                String bar = Guide112.lastBar;
                Hud112.Result r = Hud112.current;
                if (r != null && !bar.isEmpty() && StashRadar.clientConfig().hudOffsetX == 17) {
                    check("the edited settings file is used without a restart", true);
                    check("the HUD shows the next one (" + r.total + ")", r.total == 5 && r.spots.size() == 1);
                    check("the line above the hotbar (" + bar + ")", bar.endsWith(": 5 Diamond in Chest (last one)"));
                    final EntityPlayerMP sp = serverPlayer(mc);
                    check("only that chest is lit", sp != null && Highlighter112.shows(sp, chest) && Highlighter112.secondsLeft(sp) > 20);
                    // 1.11.0: the Storage screen, while the chest still has its diamonds
                    StockScreen112.frames = 0;
                    stockAnswers = StockScreen112.answers;
                    mc.displayGuiScreen(new StockScreen112());
                    step = 19;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("/find next: HUD " + (r != null) + ", line \"" + bar + "\", edited setting " + StashRadar.clientConfig().hudOffsetX);
                    finish(mc);
                }
                return;
            }
            case 19: {
                // (120 ticks: the server's wait between searches has to be over before the click at the end)
                if (++wait >= 120 && mc.currentScreen instanceof StockScreen112 && StockScreen112.answers > stockAnswers && StockScreen112.frames > 0) {
                    StockScreen112 storage = (StockScreen112) mc.currentScreen;
                    com.cosmiclogic.stashradar.StashRadarStock stock = StockScreen112.stock();
                    check("everything stored nearby arrived (" + stock.summary() + ")", stock.get("minecraft:diamond") != null
                            && stock.get("minecraft:diamond").count >= 5 && stock.containers >= 1 && stock.free < stock.slots);
                    check("the filter", storage.filter("DIAM").contains("Diamond") && storage.filter("no such thing").isEmpty());
                    com.cosmiclogic.stashradar.StashRadarStock.Sort was = storage.pressSort();
                    check("another order, and back again", storage.pressSort() != was && storage.pressSort() != was);
                    storage.filter("minecraft:diamond");
                    if (SearchScreen112.listed("minecraft:diamond")) {   // still there from the list test
                        SearchScreen112.toggleBasket("minecraft:diamond", 0);
                    }
                    storage.clickRow(0, true);
                    check("Shift+click puts it on the list", SearchScreen112.listed("minecraft:diamond") && mc.currentScreen == storage);
                    storage.clickRow(0, true);
                    check("and takes it off again", !SearchScreen112.listed("minecraft:diamond"));
                    Hud112.current = null;
                    storage.clickRow(0, false);
                    check("a click searches for it", !(mc.currentScreen instanceof StockScreen112) && StashRadarClient112.recent().contains("minecraft:diamond"));
                    mc.displayGuiScreen(new ConfigScreen112(null));
                    step = 20;
                    wait = 0;
                } else if (wait > 400) {
                    fail("the Storage screen: open " + (mc.currentScreen instanceof StockScreen112) + ", answers " + (StockScreen112.answers - stockAnswers) + ", frames " + StockScreen112.frames);
                    finish(mc);
                }
                return;
            }
            case 20:
                if (Hud112.current != null) {
                    check("and lights up where it is (" + Hud112.current.total + ")", Hud112.current.total == 5);
                    Guide112.lastBar = "";
                    StashRadarClient112.findNext(mc);
                    step = 21;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("no HUD data after a click in the Storage screen");
                    finish(mc);
                }
                return;
            case 21:
                if (!Guide112.lastBar.isEmpty()) {
                    final EntityPlayerMP mine = serverPlayer(mc);
                    final BlockPos at = chest;
                    mc.getIntegratedServer().addScheduledTask(() -> {
                        TileEntity te = mine.getServerWorld().getTileEntity(at);
                        if (te instanceof IInventory) {
                            ((IInventory) te).setInventorySlotContents(0, ItemStack.EMPTY);
                        }
                    });
                    step = 18;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("/find next after a click in the Storage screen");
                    finish(mc);
                }
                return;
            case 18: {
                // The chest was emptied: it goes on by itself, and this was the last one.
                EntityPlayerMP sp = serverPlayer(mc);
                if (sp != null && Highlighter112.current(sp) == null && Hud112.current == null) {
                    check("an empty chest goes dark by itself", Guide112.route(sp).full().isEmpty());
                    putAway(mc, 5, 10);
                    step = 22;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("the emptied chest is still lit");
                    finish(mc);
                }
                return;
            }
            // 1.13.0: where does this go? 10 diamonds in the inventory, 5 in the chest.
            case 22:
                if (++wait == 120) {   // the server's wait between searches
                    Guide112.lastBar = "";
                    Hud112.current = null;
                    check("where does this go", StashRadarClient112.findPlace(mc, "all"));
                } else if (wait > 120 && Hud112.current != null) {
                    check("10 diamonds belong in one chest (" + Hud112.current.total + ")", Hud112.current.total == 10 && Hud112.current.spots.size() == 1);
                    StashRadarClient112.findNext(mc);
                    step = 23;
                    wait = 0;
                } else if (wait > 400) {
                    fail("no answer to where things go");
                    finish(mc);
                }
                return;
            case 23: {
                String way = Guide112.lastBar;
                if (!way.isEmpty()) {
                    check("the way there (" + way + ")", way.endsWith(": put 10 Diamond in Chest (last one)"));
                    putAway(mc, 15, 0);
                    step = 24;
                    wait = 0;
                } else if (++wait > 200) {
                    fail("/find next to where things go");
                    finish(mc);
                }
                return;
            }
            case 24: {
                EntityPlayerMP sp = serverPlayer(mc);
                if (sp != null && Highlighter112.current(sp) == null && Hud112.current == null) {
                    check("put in: it goes dark by itself", Guide112.route(sp).putting && Guide112.route(sp).full().isEmpty());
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
                    check("HUD drawn (" + Hud112.frames + ")", Hud112.frames > 0);
                    ConfigScreen112 s = screen(mc);
                    s.pressReset();
                    screen(mc).pressSave();
                    StashRadarClientConfig c = StashRadar.clientConfig();
                    boolean ok = c.look.isEmpty();
                    for (Setting st : StashRadarSettings.CLIENT) {
                        ok &= st.def.equals(StashRadarSettings.getText(c, st));
                    }
                    check("Reset to defaults (client)", ok);
                    StashRadarConfig world = StashRadar.config();
                    boolean wok = true;
                    for (Setting st : StashRadarSettings.SERVER) {
                        wok &= st.kind == Kind.LIST || st.def.equals(StashRadarSettings.getText(world, st));
                    }
                    check("Reset to defaults (world)", wok);
                    mc.displayGuiScreen(new ConfigScreen112(null));
                    step = 7;
                    wait = 0;
                }
                return;
            case 7:
                if (StashRadar.players().get(mc.player.getUniqueID()).isEmpty()) {
                    check("server look cleared after reset", true);
                    finish(mc);
                } else if (++wait > 100) {
                    fail("server still has my look after reset");
                    finish(mc);
                }
                return;
            default:
        }
    }

    private static int stockAnswers;
    private static int slotFrames;

    private static EntityPlayerMP serverPlayer(Minecraft mc) {
        IntegratedServer server = mc.getIntegratedServer();
        return server == null ? null : server.getPlayerList().getPlayerByUUID(mc.player.getUniqueID());
    }

    private static void placeChest(Minecraft mc) {
        final EntityPlayerMP sp = serverPlayer(mc);
        if (sp == null) {
            fail("no built-in server player");
            return;
        }
        chest = sp.getPosition().add(3, 0, 3);
        final BlockPos pos = chest;
        mc.getIntegratedServer().addScheduledTask(() -> {
            WorldServer world = sp.getServerWorld();
            world.setBlockState(pos, Blocks.CHEST.getDefaultState(), 3);
            TileEntity te = world.getTileEntity(pos);
            if (te instanceof IInventory) {
                ((IInventory) te).setInventorySlotContents(0, new ItemStack(Items.DIAMOND, 5));
            }
        });
    }

    /** This many diamonds in the chest and in the first slot of the player's inventory (not the hotbar). */
    private static void putAway(Minecraft mc, int stored, int carried) {
        final EntityPlayerMP sp = serverPlayer(mc);
        final BlockPos pos = chest;
        mc.getIntegratedServer().addScheduledTask(() -> {
            TileEntity te = sp.getServerWorld().getTileEntity(pos);
            if (te instanceof IInventory) {
                ((IInventory) te).setInventorySlotContents(0, new ItemStack(net.minecraft.init.Items.DIAMOND, stored));
            }
            for (int i = 9; i < 36; i++) {
                sp.inventory.setInventorySlotContents(i, i == 9 ? new ItemStack(net.minecraft.init.Items.DIAMOND, carried) : ItemStack.EMPTY);
            }
        });
    }

    private static void finish(Minecraft mc) {
        step = 99;
        final EntityPlayerMP sp = serverPlayer(mc);
        if (sp != null && chest != null) {
            final BlockPos pos = chest;
            mc.getIntegratedServer().addScheduledTask(() -> {
                TileEntity te = sp.getServerWorld().getTileEntity(pos);
                if (te instanceof IInventory) {
                    ((IInventory) te).clear();
                }
                sp.getServerWorld().setBlockToAir(pos);
            });
        }
        check("the server said it has Stash Radar " + Tags.VERSION + " (" + StashRadarClient112.serverVersion + ")", Tags.VERSION.equals(StashRadarClient112.serverVersion));
        if (failures.isEmpty()) {
            StashRadar.LOG.info("Stash Radar client test PASSED ({} checks)", checks);
        } else {
            StashRadar.LOG.error("Stash Radar client test FAILED: {} of {} checks: {}", failures.size(), checks, failures);
        }
        mc.displayGuiScreen(null);
    }
}
