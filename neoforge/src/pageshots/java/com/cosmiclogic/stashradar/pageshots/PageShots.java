package com.cosmiclogic.stashradar.pageshots;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * CI only, never released: when the game is started with -Dstashradar.pageshots=mod|plugin it joins the local
 * Superflat test server, sets noon + clear weather, builds a small storage scene with ordinary commands, runs real
 * searches and saves 1920x1080 screenshots for the CurseForge gallery. Nothing is drawn or faked: every picture is
 * the real game with the real mod (mode "mod", NeoForge server) or the real plugin (mode "plugin", Paper server).
 */
@Mod(value = "stashradar_pageshots", dist = Dist.CLIENT)
public final class PageShots {

    static final Logger LOG = LogManager.getLogger("SRSHOT");
    private static final String MODE = System.getProperty("stashradar.pageshots", "");
    private static final String SERVER = System.getProperty("stashradar.pageshots.server", "127.0.0.1:25565");

    /** A step: wait this many ticks, then run. */
    private record Step(int delay, Runnable run) {
    }

    private final Deque<Step> steps = new ArrayDeque<>();
    /** Every chat/system line the client received (e2e modes check them). */
    private final List<String> chat = new java.util.concurrent.CopyOnWriteArrayList<>();
    private int failures;
    private int waiting;
    private boolean connected;
    private int inWorldTicks;

    public PageShots(IEventBus modBus) {
        if (MODE.isEmpty()) {
            return;
        }
        LOG.info("SRSHOT mode {} server {}", MODE, SERVER);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> tick());
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientChatReceivedEvent.class, e -> {
            String line = e.getMessage().getString();
            chat.add(line);
            LOG.info("SRCHAT {}", line);
        });
    }

    private void tick() {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (!connected) {
                if (mc.screen instanceof TitleScreen title) {
                    connected = true;
                    LOG.info("SRSHOT connecting");
                    ConnectScreen.startConnecting(title, mc, ServerAddress.parseString(SERVER),
                            new ServerData("Gallery", SERVER, ServerData.Type.OTHER), false, null);
                }
                return;
            }
            if (mc.player == null || mc.level == null) {
                return;
            }
            if (inWorldTicks++ == 0) {
                LOG.info("SRSHOT in world");
                plan();
            }
            if (waiting > 0) {
                waiting--;
                return;
            }
            Step s = steps.poll();
            if (s == null) {
                return;
            }
            s.run().run();
            Step next = steps.peek();
            waiting = next == null ? 0 : next.delay();
        } catch (Throwable t) {
            LOG.error("SRSHOT failed", t);
            steps.clear();
            LOG.info("SRSHOT done (with an error)");
        }
    }

    // ------------------------------------------------------------------ helpers used by the plan

    private void then(int wait, Runnable r) {
        if (steps.isEmpty()) {
            waiting = wait;
        }
        steps.add(new Step(wait, r));
    }

    private void cmd(String c) {
        then(2, () -> {
            LOG.info("SRSHOT /{}", c);
            Minecraft.getInstance().player.connection.sendCommand(c);
        });
    }

    private void cmds(List<String> list) {
        for (String c : list) {
            cmd(c);
        }
    }

    /** HUD on (only for shots about the chat or the HUD) or off (F1). The hand is never drawn. */
    private void hud(boolean on) {
        then(1, () -> {
            Minecraft mc = Minecraft.getInstance();
            mc.options.hideGui = !on;
            mc.gameRenderer.setRenderHand(false);
        });
    }

    private void gui(int scale) {
        then(1, () -> {
            Minecraft mc = Minecraft.getInstance();
            mc.options.guiScale().set(scale);
            mc.resizeDisplay();
        });
    }

    /** Eye at (ex, ey, ez), looking at the point (tx, ty, tz). */
    private void look(double ex, double ey, double ez, double tx, double ty, double tz) {
        double dx = tx - ex, dy = ty - ey, dz = tz - ez;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        cmd(String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f %.1f %.1f", ex, ey - 1.62, ez, yaw, pitch));
    }

    private void shot(int wait, String name) {
        then(wait, () -> {
            Minecraft mc = Minecraft.getInstance();
            Window w = mc.getWindow();
            LOG.info("SRSHOT framebuffer {}x{} for {}", w.getWidth(), w.getHeight(), name);
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(),
                    msg -> LOG.info("SRSHOT saved {}", name));
        });
    }

    /** World shots are taken in spectator mode: no gravity, no hand, the camera stays exactly where it is put. */
    private void spectator(boolean on) {
        cmd(on ? "gamemode spectator" : "gamemode creative");
        if (!on) {
            then(2, () -> {
                Minecraft m = Minecraft.getInstance();
                m.player.getAbilities().flying = true;
                m.player.onUpdateAbilities();
                m.player.getInventory().selected = 8;
            });
        }
    }

    private void noToasts() {
        then(1, () -> Minecraft.getInstance().getToasts().clear());
    }

    /**
     * Six real frames, 3 ticks apart. The outline is made of short-lived dust particles redrawn twice a second, so
     * single frames catch it half-drawn; the gallery uses the frame where most of it is on screen (picked offline by
     * counting outline-green pixels; every frame is a real, unedited screenshot).
     */
    private void burst(int wait, String name) {
        for (int i = 1; i <= 6; i++) {
            shot(i == 1 ? wait : 3, name + "-f" + i);
        }
    }

    private void closeScreen() {
        then(1, () -> Minecraft.getInstance().setScreen(null));
    }

    private void clearChat() {
        then(2, () -> Minecraft.getInstance().gui.getChat().clearMessages(false));
    }

    // ------------------------------------------------------------------ the tour

    private void plan() {
        Minecraft mc = Minecraft.getInstance();
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1920, 1080);
        if (MODE.equals("e2e-vanilla")) {
            e2eVanillaClient();
            return;
        }
        if (MODE.equals("e2e-paper")) {
            e2ePaperServer();
            return;
        }
        if (MODE.equals("e2e-noserver")) {
            e2eServerWithoutMod();
            return;
        }
        boolean plugin = MODE.equals("plugin");
        String p = plugin ? "plugin-" : "mod-";
        String diamond = plugin ? "diamond" : "minecraft:diamond";
        String emerald = plugin ? "emerald" : "minecraft:emerald";
        String iron = plugin ? "iron_ingot" : "minecraft:iron_ingot";
        double yx = Scene.YX + 0.5, yz = Scene.YZ + 0.5;

        // world: noon, clear, nothing moving
        then(100, () -> LOG.info("SRSHOT setting up"));
        cmds(List.of("gamemode creative", "gamerule doDaylightCycle false", "time set 6000", "weather clear 1000000",
                "gamerule doWeatherCycle false", "gamerule doMobSpawning false", "gamerule doFireTick false",
                "kill @e[type=!player]"));
        cmds(Scene.build());
        cmds(Scene.hotbar());
        then(1, () -> {
            Minecraft m = Minecraft.getInstance();
            m.player.getAbilities().flying = true;
            m.player.onUpdateAbilities();
            m.player.getInventory().selected = 8;   // empty slot: nothing in the hand
        });
        gui(4);
        hud(false);
        spectator(true);

        // 1. The storage wall: /find diamond outlines the 4 containers that hold diamonds
        look(7.5, -58.9, 5.0, 7.5, -59.0, 10.5);
        then(40, () -> LOG.info("SRSHOT chunks settled"));
        cmd("find " + diamond);
        burst(45, p + "01-storage-wall");

        // 2. Close-up at chest height: the outlined chest and purple shulker box, plain neighbours around them
        look(5.9, -59.0, 7.9, 5.9, -59.0, 10.5);
        cmd("find " + diamond);
        burst(45, p + "02-closeup");

        // 3. Emeralds: only the chest holding a shulker box ITEM full of emeralds lights up
        look(2.5, -59.0, 7.6, 2.5, -59.4, 10.5);
        cmd("find " + emerald);
        burst(45, p + "03-inside-shulker-item");

        // 4./5. The yard: same search with range 8 and range 24, searched from the middle of the field
        for (int r : new int[]{8, 24}) {
            look(yx, -58.4, yz, yx, -58.4, yz + 5);
            cmd("find " + iron + " " + r);
            look(yx, -55.0, yz - 11, yx, -60, yz + 4);
            burst(40, p + (r == 8 ? "04-yard-range-8" : "05-yard-range-24"));
        }

        // 15. Glow through walls (1.1.0): a stone wall between the player and the storage; far results glow through it
        cmd("fill 0 -60 3 14 -55 3 minecraft:stone_bricks");
        look(7.5, -58.0, -5.5, 7.5, -59.0, 10.5);
        then(40, () -> LOG.info("SRSHOT wall up"));
        cmd("find " + diamond + " 32");
        burst(40, p + "15-glow-walls");
        cmd("fill 0 -60 3 14 -55 3 minecraft:air");

        if (!plugin) {
            // 16. Search by name (1.1.0): "ore" typed, the button under the box searches every item name with "ore"
            then(5, () -> ModOnly.openSearch("ore", 24));
            then(10, ModOnly::hoverTextButton);
            shot(30, "mod-16-name-search");
            closeScreen();
            // 17. Settings screen (1.2.0): Colors page with the color-blind safe theme picked (not saved), mouse on Theme
            then(5, () -> ModOnly.openSettingsPage(0, "colorblind", false));
            then(10, () -> ModOnly.hoverSettingRow(0));
            shot(30, "mod-17-settings");
            // 19. Outline page: bigger, denser dust; the preview shows it right away
            then(5, () -> ModOnly.openSettingsPage(1, "colorblind", false));
            then(10, () -> ModOnly.hoverSettingRow(2));
            shot(30, "mod-19-settings-outline");
            // 20. HUD page: the results HUD drawn where it will really be (top right), with its preview
            then(5, () -> ModOnly.openSettingsPage(2, "colorblind", true));
            then(10, () -> ModOnly.hoverSettingRow(1));
            shot(30, "mod-20-settings-hud");
            closeScreen();
        }

        if (!plugin) {
            // 6./7. The search screen (key K): suggestions with icons, range button, mouse over a row
            then(5, () -> ModOnly.openSearch("diamond", 16));
            then(10, () -> ModOnly.hover("Diamond"));
            shot(30, "mod-06-search-screen");
            closeScreen();
            then(5, () -> ModOnly.openSearch("shulker box", 24));
            then(10, () -> ModOnly.hover("Lime Shulker Box"));
            shot(30, "mod-07-search-shulker");
            closeScreen();
        }

        // 8. Chat close-up (HUD on, big GUI): the summary line, the 3 nearest containers, the ender chest line
        cmd("item replace entity @s enderchest.0 with " + diamond + " 6");
        spectator(false);
        hud(true);
        look(7.5, -58.38, 4.5, 7.5, -59.0, 10.5);
        noToasts();
        clearChat();
        if (!plugin) {
            // picked in the search screen with a click on the "Diamond" row, exactly like a player does
            then(5, () -> ModOnly.openSearch("diamond", 16));
            then(10, () -> ModOnly.hover("Diamond"));
            then(10, ModOnly::click);
        } else {
            cmd("find " + diamond);
        }
        noToasts();
        shot(40, p + "08-chat-result");

        // 9. /find tab-complete (Tab shows the matching items)
        clearChat();
        then(5, () -> Minecraft.getInstance().setScreen(new ChatScreen(plugin ? "/find dia" : "/find minecraft:dia")));
        then(20, () -> {
            Minecraft m = Minecraft.getInstance();
            if (m.screen != null) {
                m.screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
            }
        });
        shot(30, p + "09-tab-complete");
        closeScreen();

        // 10. Nothing found: the plain answer, no outlines
        clearChat();
        cmd("find " + (plugin ? "netherite_ingot" : "minecraft:netherite_ingot"));
        shot(30, p + "10-chat-nothing");

        // 18. /find help (1.1.0)
        clearChat();
        cmd("find help");
        shot(30, p + "18-help");

        // 19. Plugin 1.2.0: /find settings opens the chest menu (each player's own look)
        if (plugin) {
            cmd("find settings theme colorblind");
            cmd("find settings particleType flame");
            then(10, () -> LOG.info("SRSHOT settings chosen"));
            cmd("find settings");
            then(30, () -> hoverSlot(1));   // the color-blind safe theme: its tooltip shows
            shot(20, "plugin-19-settings-menu");
            closeScreen();
        }

        // (No cooldown shot: after a deop, Paper's spam limit kicked the client and the job hung. The gallery
        // doesn't use it.)

        then(10, () -> {
            Minecraft.getInstance().options.hideGui = false;
            LOG.info("SRSHOT done");
        });
    }

    /** Mouse over a slot of the open chest screen (top-left slot = 0). */
    private static void hoverSlot(int slot) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen)) {
            LOG.info("SRSHOT no chest screen to hover");
            return;
        }
        try {
            java.lang.reflect.Field l = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("leftPos");
            java.lang.reflect.Field t = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("topPos");
            l.setAccessible(true);
            t.setAccessible(true);
            double x = l.getInt(screen) + 8 + (slot % 9) * 18 + 8, y = t.getInt(screen) + 18 + (slot / 9) * 18 + 8;
            double scale = mc.getWindow().getGuiScale();
            org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), x * scale, y * scale);
            for (String fn : new String[]{"xpos", "ypos"}) {
                java.lang.reflect.Field mf = net.minecraft.client.MouseHandler.class.getDeclaredField(fn);
                mf.setAccessible(true);
                mf.setDouble(mc.mouseHandler, fn.equals("xpos") ? x * scale : y * scale);
            }
        } catch (ReflectiveOperationException e) {
            LOG.info("SRSHOT hover failed {}", e.toString());
        }
    }

    // ------------------------------------------------------------------ end-to-end tests (not screenshots)

    private void check(String name, boolean ok) {
        if (!ok) {
            failures++;
        }
        LOG.info("SRTEST {} {}", ok ? "pass" : "FAIL", name);
    }

    private boolean chatHas(String text) {
        for (String line : chat) {
            if (line.contains(text)) {
                return true;
            }
        }
        return false;
    }

    /** Glowing, invisible shulkers the server sent to this client: Stash Radar's glow through walls. */
    private static int glows(double within) {
        Minecraft mc = Minecraft.getInstance();
        int n = 0;
        for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof net.minecraft.world.entity.monster.Shulker && e.isInvisible() && e.isCurrentlyGlowing()
                    && e.distanceTo(mc.player) <= within) {
                n++;
            }
        }
        return n;
    }

    private void finish() {
        then(10, () -> {
            LOG.info("SRTEST {} failure(s)", failures);
            LOG.info(failures == 0 ? "SRSHOT done" : "SRSHOT done (with an error)");
        });
    }

    /** A player WITHOUT the mod on a server WITH it: /find, chat answers, glow through walls, help, names, tags. */
    private void e2eVanillaClient() {
        then(100, () -> LOG.info("SRSHOT setting up"));
        cmds(List.of("gamemode creative", "gamerule doDaylightCycle false", "time set 6000", "weather clear 1000000",
                "gamerule doMobSpawning false", "kill @e[type=!player]"));
        cmds(Scene.build());
        look(7.5, -58.9, -8.0, 7.5, -59.0, 10.5);
        then(60, () -> chat.clear());
        cmd("find minecraft:diamond 32");
        then(40, () -> {
            check("the answer arrives in chat", chatHas("Found"));
            check("nearest containers are listed with coordinates", chatHas(" at ") && chatHas("blocks"));
            check("far results glow through walls (fake shulkers sent to this player)", glows(64) > 0);
        });
        look(5.5, -58.4, 8.5, 5.5, -59.5, 10.5);
        then(40, () -> check("no glow right next to the player (chests can be opened)", glows(5.4) == 0));
        cmd("find help");
        then(20, () -> check("/find help", chatHas("/find name")));
        cmd("find name \"shulker\" 32");
        then(20, () -> check("/find name", chatHas("items named \"shulker\"")));
        cmd("find #minecraft:logs 32");
        then(20, () -> check("/find #tag", chatHas("#logs")));
        cmd("find minecraft:diamond 100");
        then(20, () -> check("range above the server's limit is explained", chatHas("searches at most")));
        next(false);
        storage(false);
        finish();
    }

    /** 1.11.0: everything stored nearby, in chat and (with the mod) on the Storage screen. */
    private void storage(boolean mod) {
        then(20, () -> chat.clear());
        cmd("find list diamond");
        then(30, () -> {
            check("/find list says how much is stored", chatHas("Within ") && chatHas(" kinds, ") && chatHas("slots are free"));
            check("/find list diamond lists the diamonds", chatHas(" Diamond in "));
            check("and nothing else", !chatHas(" Emerald in "));
        });
        if (mod) {
            then(5, ModOnly::openStorage);
            // (the server may ask for a few seconds between two lists; the screen asks again by itself)
            then(200, () -> check("the Storage screen got the list: " + ModOnly.stored(), ModOnly.stored().contains("Diamond")));
            shot(5, "e2e-paper-storage");
            then(5, () -> check("the list isn't shown in chat", !chatHas("stashradar.hud")));
            then(5, () -> net.minecraft.client.Minecraft.getInstance().setScreen(null));
        }
    }

    /** 1.10.0: after a search for diamonds, from one container to the next, and on by itself once one is empty. */
    private void next(boolean hud) {
        look(5.5, -58.4, 8.5, 5.5, -59.5, 10.5);
        then(20, () -> chat.clear());
        cmd("find next");
        then(30, () -> {
            check("/find next names the nearest one", chatHas("Next: 12 Diamond in Chest"));
            check("the line above the hotbar shows the way", chatHas("Here: 12 Diamond in Chest"));
            check("the HUD shows only that one", !hud || ModOnly.hud().equals("12 Diamond in 1 spots"));
        });
        if (hud) {
            shot(5, "e2e-paper-next");
        }
        cmd("item replace block 5 " + Scene.Y + " 10 container.0 with minecraft:air");
        then(40, () -> {
            check("it goes on once that one is empty", chatHas("That one is empty. Next: 9 Diamond in "));
            check("the HUD goes on too", !hud || ModOnly.hud().equals("9 Diamond in 1 spots"));
        });
        cmd("find stop");
        then(20, () -> {
            check("/find stop", chatHas("Highlight turned off."));
            check("the HUD is gone", !hud || ModOnly.hud().equals("nothing"));
        });
    }

    /** A player WITH the mod on a Paper server with the plugin: the results HUD and the player's own look (1.5.0). */
    private void e2ePaperServer() {
        then(5, ModOnly::myLook);
        then(100, () -> LOG.info("SRSHOT setting up"));
        cmds(List.of("gamemode creative", "gamerule doDaylightCycle false", "time set 6000", "weather clear 1000000",
                "gamerule doMobSpawning false", "kill @e[type=!player]"));
        cmds(Scene.build());
        look(7.5, -58.9, -8.0, 7.5, -59.0, 10.5);
        then(20, ModOnly::sendLook);
        then(40, () -> chat.clear());
        cmd("find diamond 32");
        then(60, () -> {
            check("the plugin's answer arrives in chat", chatHas("Found"));
            check("the HUD got the results: " + ModOnly.hud(), ModOnly.hudHasResults("Diamond"));
            check("the HUD is on screen", ModOnly.hudFrames() > 0);
            check("the HUD data isn't shown in chat", !chatHas("stashradar.hud"));
        });
        shot(5, "e2e-paper-hud");
        next(true);
        storage(true);
        cmd("find barrier 8");
        then(40, () -> check("nothing found is shown on the HUD too: " + ModOnly.hud(), ModOnly.hud().startsWith("0 ")));
        then(5, () -> check("no error in chat", !chatHas("isn't a valid") && !chatHas("Unknown")));
        finish();
    }

    /** A player WITH the mod on a server WITHOUT it: the screen says so, settings still open. */
    private void e2eServerWithoutMod() {
        then(100, () -> LOG.info("SRSHOT setting up"));
        then(20, () -> check("this server has no /find", Minecraft.getInstance().getConnection().getCommands().getRoot().getChild("find") == null));
        then(5, () -> ModOnly.openSearch("diamond", 16));
        then(20, () -> check("the search screen says the server doesn't have Stash Radar", !ModOnly.searchAvailable()));
        shot(5, "e2e-noserver-search");
        then(5, ModOnly::openSettings);
        then(20, () -> check("the settings screen opens", ModOnly.settingsOpen()));
        shot(5, "e2e-noserver-settings");
        closeScreen();
        finish();
    }

    static List<String> list(String... s) {
        return new ArrayList<>(List.of(s));
    }
}
