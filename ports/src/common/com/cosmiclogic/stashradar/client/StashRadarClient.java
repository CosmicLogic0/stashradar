package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.logiclib.platform.Services;
import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.search.Ids;
import com.cosmiclogic.stashradar.search.Pointed;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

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

    /** 1.8.0, both unbound at first: find what I hold or point at, and refill the hotbar. */
    public static final KeyMapping POINT = unbound("key.stashradar.point");
    public static final KeyMapping REFILL = unbound("key.stashradar.refill");

    /** 1.10.0, unbound at first: on to the next result. */
    public static final KeyMapping NEXT = unbound("key.stashradar.next");

    /** 1.11.0, unbound at first: everything stored nearby. */
    public static final KeyMapping STORAGE = unbound("key.stashradar.storage");

    /** 1.13.0, unbound at first: where does this go? */
    public static final KeyMapping PLACE = unbound("key.stashradar.place");

    /** Every key to register in Controls. */
    public static final KeyMapping[] KEYS = {KEY, REPEAT, POINT, REFILL, NEXT, STORAGE, PLACE};

    private static KeyMapping unbound(String name) {
        return new KeyMapping(name, InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(), CATEGORY);
    }

    private static final int MAX_RECENT = 8;
    private static List<String> recent;
    private static String lastSearch;
    /** "Where does this go?" was asked, so there is something to go on to. */
    private static boolean placed;

    private StashRadarClient() {
    }

    public static void onKeyInput() {
        Minecraft mc = Minecraft.getInstance();
        while (KEY.consumeClick()) {
            // After a search from an inventory the key is still down, and its repeats must not open the screen.
            if (screen(mc) == null && mc.player != null && !waitForRelease) {
                if (!mc.player.isShiftKeyDown() || !StashRadar.clientConfig().pointSearch || !findHeld(mc)) {
                    open(mc, new SearchScreen());
                }
            }
        }
        while (POINT.consumeClick()) {
            if (screen(mc) == null && mc.player != null && !waitForRelease && !findHeld(mc)) {
                open(mc, new SearchScreen());   // empty hands and nothing to look at: let them type it
            }
        }
        while (REFILL.consumeClick()) {
            if (screen(mc) == null && mc.player != null && !findRefill(mc)) {
                open(mc, new SearchScreen());
            }
        }
        while (NEXT.consumeClick()) {
            if (screen(mc) == null && mc.player != null && !findNext(mc)) {
                open(mc, new SearchScreen());   // nothing searched yet
            }
        }
        while (STORAGE.consumeClick()) {
            if (screen(mc) == null && mc.player != null) {
                open(mc, new StockScreen());
            }
        }
        while (PLACE.consumeClick()) {
            if (screen(mc) == null && mc.player != null && !waitForRelease) {
                findPlace(mc, mc.player.isShiftKeyDown() ? "all" : "");
            }
        }
        while (REPEAT.consumeClick()) {
            if (screen(mc) == null && mc.player != null) {
                if (lastSearch != null) {
                    SlotGlow.search(mc, lastSearch.substring(5));
                    send(mc, lastSearch);
                } else {
                    open(mc, new SearchScreen());   // nothing to repeat yet: let them search first
                }
            }
        }
    }

    // ---- 1.8.0: find what I hold or point at ----

    /** True from a search with a key in an inventory until that key is let go. */
    private static boolean waitForRelease;
    private static boolean wasDown;
    private static boolean pressed;
    /** It was the key for "Where does this go?". */
    private static boolean pressedPlace;

    /** Finds more of the item in my hand (or, with empty hands, of what I look at). False when there's nothing. */
    static boolean findHeld(Minecraft mc) {
        return findStack(mc, Pointed.held(mc.level, mc.player));
    }

    static boolean findStack(Minecraft mc, ItemStack stack) {
        if (stack.isEmpty() || !serverHasFind(mc)) {
            return false;
        }
        search(mc, query(mc, stack), SearchScreen.range());
        return true;
    }

    /** What to search for: the item, or for potions and the like (one item, many names) that exact name. */
    static String query(Minecraft mc, ItemStack stack) {
        String name = Pointed.name(stack).replace("\"", "");
        // A server names items in English, and Stash Radar Plugin doesn't know potion names.
        boolean sameNames = mc.getSingleplayerServer() != null || "Diamond".equals(Pointed.name(new ItemStack(Items.DIAMOND)));
        return sameNames && serverHas(mc, "held") && !name.equals(Pointed.name(new ItemStack(stack.getItem())).replace("\"", ""))
                ? "name \"" + name + "\"" : Ids.item(stack.getItem());
    }

    /** Searches for whatever my hotbar is running low on. False when nothing is. */
    static boolean findRefill(Minecraft mc) {
        String list = Pointed.refill(mc.player);
        if (list == null || !serverHasFind(mc) || !serverHasLists(mc)) {
            return false;
        }
        search(mc, list, SearchScreen.range());
        return true;
    }

    /** On to the next result of the last search (1.10.0). False when there was no search, or the server's version is older. */
    static boolean findNext(Minecraft mc) {
        if (lastSearch == null && !placed || !serverHasFind(mc) || !serverHasNext(mc)) {
            return false;
        }
        send(mc, "find next");
        return true;
    }

    /** "Where does this go?" (1.13.0) for the item in my hand (""), everything I carry ("all") or an item's id. False when the server's version is older. */
    static boolean findPlace(Minecraft mc, String what) {
        if (!serverHasFind(mc) || !serverHasPlace(mc)) {
            return false;
        }
        placed = true;
        SlotGlow.clear();
        send(mc, ("find place " + what).trim() + " " + SearchScreen.range());
        return true;
    }

    static boolean serverHasPlace(Minecraft mc) {
        return !serverHasSettings(mc) || serverHas(mc, "place");
    }

    /** Minecraft doesn't tell key mappings about keys while a screen is open, so inventories look for themselves, every frame. */
    static void watchKeys() {
        Minecraft mc = Minecraft.getInstance();
        boolean place = isDown(PLACE);
        boolean down = isDown(KEY) || isDown(POINT) || place;
        if (down && !wasDown && screen(mc) instanceof AbstractContainerScreen) {
            pressedPlace = place;
            pressed = true;   // handled in the next tick: a screen shouldn't be closed while it's being drawn
        }
        wasDown = down;
        waitForRelease &= down;
    }

    private static boolean isDown(KeyMapping key) {
        String name = key.saveString();
        if (!name.startsWith("key.keyboard.") || key.isUnbound()) {
            return false;   // a mouse button would click in the inventory too
        }
        int code = InputConstants.getKey(name).getValue();
        //#if MC >= 26.3
        return InputConstants.isKeyDown(code);
        //#elif MC >= 1.21.9
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), code);
        //#else
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), code);
        //#endif
    }

    /** The search key was pressed in an inventory: find more of the item under the mouse, and close it to show the results. */
    static boolean pointAt(Minecraft mc, Object screen) {
        if (!(screen instanceof AbstractContainerScreen) || !StashRadar.clientConfig().pointSearch || typing(screen)) {
            return false;
        }
        Slot slot = slotUnderMouse(screen);
        if (slot == null || !slot.hasItem() || !serverHasFind(mc)) {
            return false;
        }
        ItemStack stack = slot.getItem().copy();
        boolean place = pressedPlace;
        pressedPlace = false;
        if (place && !serverHasPlace(mc)) {
            return false;
        }
        waitForRelease = true;
        mc.player.closeContainer();
        return place ? findPlace(mc, Ids.item(stack.getItem())) : findStack(mc, stack);
    }

    //#if MC >= 26.4
    /** The slot under the mouse: since 26.4 the game looks it up when it needs it (a protected method). */
    static Slot slotUnderMouse(Object screen) {
        try {
            java.lang.reflect.Method m = AbstractContainerScreen.class.getDeclaredMethod("getHoveredSlot");
            m.setAccessible(true);
            Object widget = m.invoke(screen);
            return widget == null ? null : ((net.minecraft.client.gui.components.inventory.SlotWidget) widget).slot();
        } catch (Throwable t) {
            StashRadar.LOG.debug("Stash Radar can't read the slot under the mouse: {}", t.toString());
            return null;
        }
    }
    //#else
    /** The slot under the mouse: the only Slot field of an inventory screen that isn't private. */
    static java.lang.reflect.Field hoveredSlot() {
        for (java.lang.reflect.Field f : AbstractContainerScreen.class.getDeclaredFields()) {
            if (f.getType() == Slot.class && !java.lang.reflect.Modifier.isPrivate(f.getModifiers())) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    static Slot slotUnderMouse(Object screen) {
        try {
            java.lang.reflect.Field f = hoveredSlot();
            return f == null ? null : (Slot) f.get(screen);
        } catch (Throwable t) {
            StashRadar.LOG.debug("Stash Radar can't read the slot under the mouse: {}", t.toString());
            return null;
        }
    }
    //#endif

    /** True while the player types in a text box of this screen (creative search, anvil, recipe book): the key is a letter then. */
    static boolean typing(Object screen) {
        try {
            for (Class<?> c = screen.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    boolean box = EditBox.class.isAssignableFrom(f.getType());
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !box && !RecipeBookComponent.class.isAssignableFrom(f.getType())) {
                        continue;
                    }
                    f.setAccessible(true);
                    Object value = f.get(screen);
                    if (value != null && (box ? ((EditBox) value).canConsumeInput() : typing(value))) {
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            StashRadar.LOG.debug("Stash Radar can't check for text boxes: {}", t.toString());
        }
        // Text boxes of other mods' screens
        return screen instanceof Screen && ((Screen) screen).getFocused() instanceof EditBox && ((EditBox) ((Screen) screen).getFocused()).canConsumeInput();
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
        // A number after an enchantment is its level, so the range is "r16" there.
        lastSearch = "find " + query + (com.cosmiclogic.stashradar.search.Gear.parse(query) != null ? " r" : " ") + range;
        SlotGlow.search(mc, query);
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
    private static int seenEdits;

    /** Called by the loader's client tick hook (end of tick). */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Object connection = mc.getConnection();
        if (connection == null || mc.player == null) {
            syncedConnection = null;
            joinTicks = 0;
            pressed = false;
            Hud.clear();
            StockScreen.forget();
            SlotGlow.clear();
            ClientTest.tick(mc);
            return;
        }
        watchKeys();
        SlotGlow.tick(mc);
        if (pressed) {
            pressed = false;
            pointAt(mc, screen(mc));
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
        if (seenEdits != StashRadar.clientEdits) {
            seenEdits = StashRadar.clientEdits;
            sync(mc, true);   // the look was edited in the file: the server draws it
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

    /** False on a server whose Stash Radar mod is older than 1.10.0. */
    static boolean serverHasNext(Minecraft mc) {
        try {
            com.mojang.brigadier.tree.CommandNode<?> find = mc.getConnection() == null ? null : findCommand(mc);
            return find == null || find.getChild("settings") == null || find.getChild("next") != null;
        } catch (Throwable t) {
            return true;
        }
    }

    /** False on a server without /find, or whose Stash Radar mod is older than 1.11.0. Plugin servers can't be told apart: they answer or not. */
    static boolean serverHasStock(Minecraft mc) {
        return serverHasFind(mc) && (!serverHasSettings(mc) || serverHas(mc, "list"));
    }

    /** False on a server whose Stash Radar mod is older than 1.12.0 (enchantments and worn gear). */
    static boolean serverHasGear(Minecraft mc) {
        return !serverHasSettings(mc) || serverHas(mc, "enchanted");
    }

    /** True when the server's /find has this sub-command (servers with the mod; the plugin's can't be seen from here). */
    static boolean serverHas(Minecraft mc, String sub) {
        try {
            com.mojang.brigadier.tree.CommandNode<?> find = mc.getConnection() == null ? null : findCommand(mc);
            return find != null && find.getChild(sub) != null;
        } catch (Throwable t) {
            return false;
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
