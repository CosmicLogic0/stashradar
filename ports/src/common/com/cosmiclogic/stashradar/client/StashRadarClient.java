package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.logiclib.platform.Services;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Client side: the keys (open the search screen, repeat the last search), sending searches and the list of
 * recent searches. Loader entrypoints register {@link #KEYS} and call {@link #onKeyInput()}.
 */
public final class StashRadarClient {

    /** The K key. 26.3 numbers keys differently (75 is Page Up there), so 26.x uses Minecraft's own constant. */
    //#if MC >= 26.1
    private static final int KEY_K = InputConstants.KEY_K;
    //#else
    private static final int KEY_K = 75;
    //#endif
    // "Repeat last search" starts unbound: Minecraft's own UNKNOWN key. A plain -1 key crashes 26.3 when a world
    // loads (KeyMapping.setAll reads key -1 from the keyboard state); found by the 26.3 client test.

    //#if MC >= 26.1
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("stashradar", "main"));
    // values()[0] is KEYSYM up to 26.2 and KEYBOARD from 26.3: the keyboard either way.
    public static final KeyMapping KEY = new KeyMapping("key.stashradar.search", InputConstants.Type.values()[0], KEY_K, CATEGORY);
    public static final KeyMapping REPEAT = new KeyMapping("key.stashradar.repeat", InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(), CATEGORY);
    //#elif MC >= 1.21.11
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("stashradar", "main"));
    public static final KeyMapping KEY = new KeyMapping("key.stashradar.search", InputConstants.Type.KEYSYM, KEY_K, CATEGORY);
    public static final KeyMapping REPEAT = new KeyMapping("key.stashradar.repeat", InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(), CATEGORY);
    //#elif MC >= 1.21.9
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("stashradar", "main"));
    public static final KeyMapping KEY = new KeyMapping("key.stashradar.search", InputConstants.Type.KEYSYM, KEY_K, CATEGORY);
    public static final KeyMapping REPEAT = new KeyMapping("key.stashradar.repeat", InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(), CATEGORY);
    //#else
    public static final String CATEGORY = "key.categories.stashradar";
    public static final KeyMapping KEY = new KeyMapping("key.stashradar.search", InputConstants.Type.KEYSYM, KEY_K, CATEGORY);
    public static final KeyMapping REPEAT = new KeyMapping("key.stashradar.repeat", InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(), CATEGORY);
    //#endif

    /** Every key to register in Controls. */
    public static final KeyMapping[] KEYS = {KEY, REPEAT};

    private static final int MAX_RECENT = 8;
    private static List<String> recent;
    private static String lastSearch;

    private StashRadarClient() {
    }

    public static void onKeyInput() {
        Minecraft mc = Minecraft.getInstance();
        while (KEY.consumeClick()) {
            if (screen(mc) == null && mc.player != null) {
                open(mc, new SearchScreen());
            }
        }
        while (REPEAT.consumeClick()) {
            if (screen(mc) == null && mc.player != null) {
                if (lastSearch != null) {
                    send(mc, lastSearch);
                } else {
                    open(mc, new SearchScreen());   // nothing to repeat yet: let them search first
                }
            }
        }
    }

    static Object screen(Minecraft mc) {
        //#if MC >= 26.2
        return mc.gui.screen();
        //#else
        return mc.screen;
        //#endif
    }

    static void open(Minecraft mc, net.minecraft.client.gui.screens.Screen screen) {
        //#if MC >= 26.2
        mc.gui.setScreen(screen);
        //#else
        mc.setScreen(screen);
        //#endif
    }

    /** Asks the server to search: {@code query} is what follows "/find " (an item id, "#tag" or name "text"). */
    static void search(Minecraft mc, String query, int range) {
        rememberRecent(query);
        lastSearch = "find " + query + " " + range;
        send(mc, lastSearch);
    }

    static void send(Minecraft mc, String command) {
        if (mc.player == null) {
            return;
        }
        //#if MC >= 1.19.3
        mc.player.connection.sendCommand(command);
        //#elif MC >= 1.19
        mc.player.commandUnsigned(command);
        //#else
        mc.player.chat("/" + command);
        //#endif
    }

    // ---- 1.2.0: per-tick work, HUD data and sending the player's look ----

    private static Object syncedConnection;
    private static int joinTicks;

    /** Called by the loader's client tick hook (end of tick). */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Object connection = mc.getConnection();
        if (connection == null || mc.player == null) {
            syncedConnection = null;
            joinTicks = 0;
            Hud.clear();
            ClientTest.tick(mc);
            return;
        }
        if (connection != syncedConnection) {
            // Send my look once the server's command list says it has Stash Radar 1.2.0+, or Stash Radar Plugin 1.5.0+
            // (the list arrives just after joining).
            joinTicks++;
            if (serverHasSettings(mc) || pluginSync(mc) != null) {
                sync(mc, false);
                syncedConnection = connection;
            } else if (joinTicks > 200) {
                syncedConnection = connection;   // a server without Stash Radar (or an older one): nothing to send
            }
        }
        ClientTest.tick(mc);
    }

    /**
     * Sends the player's own look to the server (silent). Also tells the server this game can show the HUD.
     *
     * @param saved true after Save in the settings screen: an empty look then really means "use the server's default"
     */
    static void sync(Minecraft mc, boolean saved) {
        String plugin = pluginSync(mc);
        if (plugin == null && !serverHasSettings(mc)) {
            return;
        }
        String data = com.cosmiclogic.stashradar.StashRadarSettings.encode(com.cosmiclogic.stashradar.StashRadar.clientConfig().look);
        send(mc, (plugin != null ? plugin : "find settings sync") + " " + (!data.isEmpty() ? data : saved ? "reset" : "-"));
    }

    /**
     * The command Stash Radar Plugin 1.5.0+ (Paper servers) listens on for {@link #sync}, or null. Older plugins and
     * other servers don't have it, so nothing is sent to them.
     */
    static String pluginSync(Minecraft mc) {
        try {
            for (String name : new String[]{"stashradar:stashsync", "stashsync"}) {
                if (mc.getConnection() != null && command(mc, name) != null) {
                    return name;
                }
            }
        } catch (Throwable t) {
            // can't tell: a server without it
        }
        return null;
    }

    /** /find in the command list the server sent, or null. */
    private static com.mojang.brigadier.tree.CommandNode<?> findCommand(Minecraft mc) {
        return command(mc, "find");
    }

    private static com.mojang.brigadier.tree.CommandNode<?> command(Minecraft mc, String name) {
        //#if MC >= 26.4
        // The game no longer hands out the list itself, but every parsed command knows its root.
        return mc.getConnection().commandSuggestions().parse("find", mc.getConnection().getSuggestionsProvider())
                .parseResults().getContext().getRootNode().getChild(name);
        //#else
        return mc.getConnection().getCommands().getRoot().getChild(name);
        //#endif
    }

    static boolean serverHasSettings(Minecraft mc) {
        try {
            com.mojang.brigadier.tree.CommandNode<?> find = mc.getConnection() == null ? null : findCommand(mc);
            return find != null && find.getChild("settings") != null && find.getChild("settings").getChild("sync") != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** False on a server whose Stash Radar mod is older than 1.7.0. Plugin servers can't be told apart: they answer themselves. */
    static boolean serverHasLists(Minecraft mc) {
        try {
            com.mojang.brigadier.tree.CommandNode<?> find = mc.getConnection() == null ? null : findCommand(mc);
            return find == null || find.getChild("settings") == null || find.getChild("all") != null;
        } catch (Throwable t) {
            return true;
        }
    }

    /** Called by the loader's chat hook. True = it was Stash Radar's hidden HUD data: hide it from chat. */
    public static boolean onChat(net.minecraft.network.chat.Component message) {
        if (message == null) {
            return false;
        }
        String key = null;
        //#if MC >= 1.19
        if (message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents) {
            key = ((net.minecraft.network.chat.contents.TranslatableContents) message.getContents()).getKey();
        }
        //#else
        if (message instanceof net.minecraft.network.chat.TranslatableComponent) {
            key = ((net.minecraft.network.chat.TranslatableComponent) message).getKey();
        }
        //#endif
        return Hud.accept(key);
    }

    /** True when the server lets this player use /find (it has Stash Radar and allows it). */
    static boolean serverHasFind(Minecraft mc) {
        try {
            return mc.getConnection() == null || findCommand(mc) != null;
        } catch (Throwable t) {
            return true;   // can't tell: let the server answer
        }
    }

    // ---- pinned searches (1.4.0), kept in config/stashradar-favorites.txt ----

    private static com.cosmiclogic.stashradar.StashRadarFavorites favorites;

    static com.cosmiclogic.stashradar.StashRadarFavorites favorites() {
        if (favorites == null) {
            favorites = new com.cosmiclogic.stashradar.StashRadarFavorites(Services.PLATFORM.getConfigDir().resolve("stashradar-favorites.txt"));
        }
        return favorites;
    }

    // ---- recent searches, kept in config/stashradar-recent.txt ----

    static List<String> recent() {
        if (!com.cosmiclogic.stashradar.StashRadar.clientConfig().rememberSearches) {
            return new ArrayList<>();
        }
        if (recent == null) {
            recent = new ArrayList<>();
            try {
                Path file = recentFile();
                if (Files.exists(file)) {
                    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                        if (!line.trim().isEmpty() && recent.size() < MAX_RECENT) {
                            recent.add(line.trim());
                        }
                    }
                }
            } catch (Exception ignored) {
                // an unreadable list just starts empty
            }
        }
        return recent;
    }

    static void forgetRecent(String query) {
        recent().remove(query);
        saveRecent();
    }

    private static void rememberRecent(String query) {
        if (!com.cosmiclogic.stashradar.StashRadar.clientConfig().rememberSearches) {
            return;
        }
        List<String> list = recent();
        list.remove(query);
        list.add(0, query);
        while (list.size() > MAX_RECENT) {
            list.remove(list.size() - 1);
        }
        saveRecent();
    }

    private static void saveRecent() {
        if (!com.cosmiclogic.stashradar.StashRadar.clientConfig().rememberSearches) {
            return;   // keep the old list on disk untouched while the feature is off
        }
        try {
            Files.write(recentFile(), recent(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // not worth bothering the player about
        }
    }

    private static Path recentFile() {
        return Services.PLATFORM.getConfigDir().resolve("stashradar-recent.txt");
    }
}
