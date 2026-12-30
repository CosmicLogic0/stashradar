package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.logiclib.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.recipebook.GuiRecipeBook;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Client side for 1.12.2: K opens the search screen, an unbound key repeats the last search, recent searches. */
public final class StashRadarClient112 {

    static KeyBinding key;
    static KeyBinding repeat;
    /** 1.8.0, both unbound at first. */
    static KeyBinding point;
    static KeyBinding refill;
    /** 1.10.0, unbound at first: on to the next result. */
    static KeyBinding next;
    /** 1.11.0, unbound at first: everything stored nearby. */
    static KeyBinding storage;
    /** 1.13.0, unbound at first: where does this go? */
    static KeyBinding place;
    private static int seenEdits;
    private static String lastSearch;
    /** "Where does this go?" was asked, so there is something to go on to. */
    private static boolean placed;
    private static List<String> recent;

    static void init() {
        key = new KeyBinding("key.stashradar.search", Keyboard.KEY_K, "key.categories.stashradar");
        repeat = new KeyBinding("key.stashradar.repeat", Keyboard.KEY_NONE, "key.categories.stashradar");
        ClientRegistry.registerKeyBinding(key);
        ClientRegistry.registerKeyBinding(repeat);
        point = new KeyBinding("key.stashradar.point", Keyboard.KEY_NONE, "key.categories.stashradar");
        refill = new KeyBinding("key.stashradar.refill", Keyboard.KEY_NONE, "key.categories.stashradar");
        ClientRegistry.registerKeyBinding(point);
        ClientRegistry.registerKeyBinding(refill);
        next = new KeyBinding("key.stashradar.next", Keyboard.KEY_NONE, "key.categories.stashradar");
        ClientRegistry.registerKeyBinding(next);
        storage = new KeyBinding("key.stashradar.storage", Keyboard.KEY_NONE, "key.categories.stashradar");
        ClientRegistry.registerKeyBinding(storage);
        place = new KeyBinding("key.stashradar.place", Keyboard.KEY_NONE, "key.categories.stashradar");
        ClientRegistry.registerKeyBinding(place);
        MinecraftForge.EVENT_BUS.register(new StashRadarClient112());
        MinecraftForge.EVENT_BUS.register(new SlotGlow112());
    }

    private static Object syncedConnection;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || key == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        // 1.2.0: send my look once per connection to a server that has Stash Radar (it says so when we join).
        Object connection = mc.getConnection();
        if (connection == null) {
            syncedConnection = null;
            pluginServer = false;
            Hud112.current = null;
            StockScreen112.forget();
            SlotGlow112.clear();
        } else if (connection != syncedConnection && mc.player != null) {
            syncedConnection = connection;
            sync(mc, false);
        } else if (pluginServer && !pluginSynced && mc.player != null) {
            pluginSynced = true;
            sync(mc, false);
        }
        if (seenEdits != com.cosmiclogic.stashradar.StashRadar.clientEdits) {
            seenEdits = com.cosmiclogic.stashradar.StashRadar.clientEdits;
            sync(mc, true);   // the look was edited in the file: the server draws it
        }
        ClientTest112.tick(mc);
        while (key.isPressed()) {
            if (mc.currentScreen == null && mc.player != null
                    && (!mc.player.isSneaking() || !com.cosmiclogic.stashradar.StashRadar.clientConfig().pointSearch || !findHeld(mc))) {
                mc.displayGuiScreen(new SearchScreen112());
            }
        }
        while (point.isPressed()) {
            if (mc.currentScreen == null && mc.player != null && !findHeld(mc)) {
                mc.displayGuiScreen(new SearchScreen112());   // empty hands and nothing to look at: let them type it
            }
        }
        while (refill.isPressed()) {
            if (mc.currentScreen == null && mc.player != null && !findRefill(mc)) {
                mc.displayGuiScreen(new SearchScreen112());
            }
        }
        while (next.isPressed()) {
            if (mc.currentScreen == null && mc.player != null && !findNext(mc)) {
                mc.displayGuiScreen(new SearchScreen112());   // nothing searched yet
            }
        }
        while (storage.isPressed()) {
            if (mc.currentScreen == null && mc.player != null) {
                mc.displayGuiScreen(new StockScreen112());
            }
        }
        while (place.isPressed()) {
            if (mc.currentScreen == null && mc.player != null) {
                findPlace(mc, mc.player.isSneaking() ? "all" : "");
            }
        }
        while (repeat.isPressed()) {
            if (mc.currentScreen == null && mc.player != null) {
                if (lastSearch != null) {
                    SlotGlow112.search(mc, lastSearch.substring(5));
                    mc.player.sendChatMessage("/" + lastSearch);
                } else {
                    mc.displayGuiScreen(new SearchScreen112());
                }
            }
        }
    }

    // ---- 1.8.0: find what I hold or point at ----

    /** Finds more of the item in my hand (or, with empty hands, of what I look at). False when there's nothing. */
    static boolean findHeld(Minecraft mc) {
        ItemStack stack = Pointed112.held(mc.player);
        if (stack.isEmpty()) {
            return false;
        }
        search(mc, query(stack), SearchScreen112.range());
        return true;
    }

    /** On to the next result of the last search (1.10.0). False when there was no search, or the server's version is older. */
    static boolean findNext(Minecraft mc) {
        if (lastSearch == null && !placed || !serverIsAtLeast(mc, "1.10.0")) {
            return false;
        }
        mc.player.sendChatMessage("/find next");
        return true;
    }

    /** "Where does this go?" (1.13.0) for the item in my hand (""), everything I carry ("all") or an item's id. False when the server's version is older. */
    static boolean findPlace(Minecraft mc, String what) {
        if (!serverIsAtLeast(mc, "1.13.0")) {
            return false;
        }
        placed = true;
        SlotGlow112.clear();
        mc.player.sendChatMessage(("/find place " + what).trim() + " " + SearchScreen112.range());
        return true;
    }

    /** False on a server whose Stash Radar mod is older than this. */
    static boolean serverIsAtLeast(Minecraft mc, String needed) {
        try {
            if (mc.isSingleplayer() || !serverHasMod(mc)) {
                return true;
            }
<<<<<<< HEAD
            String version = net.minecraftforge.fml.common.network.handshake.NetworkDispatcher.get(mc.getConnection().getNetworkManager())
                    .getModList().get("stashradar");
            return new net.minecraftforge.fml.common.versioning.ComparableVersion(version)
                    .compareTo(new net.minecraftforge.fml.common.versioning.ComparableVersion(needed)) >= 0;
=======
            return new net.minecraftforge.fml.common.versioning.ComparableVersion(serverVersion)
                    .compareTo(new net.minecraftforge.fml.common.versioning.ComparableVersion("1.10.0")) >= 0;
>>>>>>> update/1.10.0
        } catch (Throwable t) {
            return true;
        }
    }

    /** The item's id, or its name when one id is many things (wool, planks, potions). The plugin only knows ids. */
    static String query(ItemStack stack) {
        return pluginServer || !Pointed112.needsName(stack) ? ContainerSearch112.itemId(stack.getItem())
                : "name " + Pointed112.name(stack).replace("\"", "");
    }

    /** Searches for whatever my hotbar is running low on. False when nothing is. */
    static boolean findRefill(Minecraft mc) {
        String list = Pointed112.refill(mc.player, !pluginServer);
        if (list == null) {
            return false;
        }
        search(mc, list, SearchScreen112.range());
        return true;
    }

    @SubscribeEvent
    public void onScreenKey(net.minecraftforge.client.event.GuiScreenEvent.KeyboardInputEvent.Pre event) {
        int code = Keyboard.getEventKey();
        if (Keyboard.getEventKeyState() && code != Keyboard.KEY_NONE && code == place.getKeyCode() && event.getGui() instanceof GuiContainer) {
            Slot slot = ((GuiContainer) event.getGui()).getSlotUnderMouse();
            Minecraft mc = Minecraft.getMinecraft();
            if (slot != null && slot.getHasStack() && !typing((GuiContainer) event.getGui()) && serverIsAtLeast(mc, "1.13.0")) {
                String id = ContainerSearch112.itemId(slot.getStack().getItem());
                mc.player.closeScreen();
                findPlace(mc, id);
                event.setCanceled(true);
            }
            return;
        }
        if (Keyboard.getEventKeyState() && code != Keyboard.KEY_NONE && (code == key.getKeyCode() || code == point.getKeyCode())
                && event.getGui() instanceof GuiContainer
                && pointAt(Minecraft.getMinecraft(), (GuiContainer) event.getGui(), ((GuiContainer) event.getGui()).getSlotUnderMouse())) {
            event.setCanceled(true);
        }
    }

    /** The search key was pressed in an inventory: find more of the item under the mouse, and close it to show the results. */
    static boolean pointAt(Minecraft mc, GuiContainer screen, Slot slot) {
        if (slot == null || !slot.getHasStack() || !com.cosmiclogic.stashradar.StashRadar.clientConfig().pointSearch || typing(screen)) {
            return false;
        }
        String query = query(slot.getStack());
        mc.player.closeScreen();
        search(mc, query, SearchScreen112.range());
        return true;
    }

    /** True while the player types in a text box of this screen (creative search, anvil, recipe book): the key is a letter then. */
    static boolean typing(Object screen) {
        try {
            for (Class<?> c = screen.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    boolean box = GuiTextField.class.isAssignableFrom(f.getType());
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !box && !GuiRecipeBook.class.isAssignableFrom(f.getType())) {
                        continue;
                    }
                    f.setAccessible(true);
                    Object value = f.get(screen);
                    if (value != null && (box ? ((GuiTextField) value).isFocused() && ((GuiTextField) value).getVisible() : typing(value))) {
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            com.cosmiclogic.stashradar.StashRadar.LOG.debug("Stash Radar can't check for text boxes: {}", t.toString());
        }
        return false;
    }

    /** True if the server we're on has Stash Radar (it says so when we join). */
    static boolean serverHasMod(Minecraft mc) {
        try {
            if (mc.isSingleplayer()) {
                return true;
            }
            return server.get() != null && server.get() == mc.getConnection().getNetworkManager();
        } catch (Throwable t) {
            return false;
        }
    }

    /** The connection to a Forge server with Stash Radar 1.8.0 or newer, and its version. */
    private static volatile java.lang.ref.WeakReference<net.minecraft.network.NetworkManager> server =
            new java.lang.ref.WeakReference<net.minecraft.network.NetworkManager>(null);
    static volatile String serverVersion = "";

    /** True on a Paper server with Stash Radar Plugin 1.5.0+: it says so by listening on this channel. */
    private static volatile boolean pluginServer;
    private static boolean pluginSynced;

    @SubscribeEvent
    public void onChannels(net.minecraftforge.fml.common.network.FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        for (String channel : event.getRegistrations()) {
            if (event.getSide().isClient() && event.getOperation().equals("REGISTER") && channel.startsWith(StashRadar112.CHANNEL)) {
                serverVersion = channel.substring(StashRadar112.CHANNEL.length());
                server = new java.lang.ref.WeakReference<net.minecraft.network.NetworkManager>(event.getManager());
            }
        }
        if (event.getSide().isClient() && event.getOperation().equals("REGISTER") && event.getRegistrations().contains("stashradar:sync")) {
            pluginSynced = false;
            pluginServer = true;
        }
    }

    /**
     * Sends my look to the server (silent); also tells it this game can show the HUD. After Save ({@code saved}) an
     * empty look really means "use the server's default".
     */
    static void sync(Minecraft mc, boolean saved) {
        if (mc.player == null || !(pluginServer || serverHasMod(mc))) {
            return;
        }
        String data = com.cosmiclogic.stashradar.StashRadarSettings.encode(com.cosmiclogic.stashradar.StashRadar.clientConfig().look);
        mc.player.sendChatMessage((pluginServer ? "/stashsync " : "/find settings sync ") + (!data.isEmpty() ? data : saved ? "reset" : "-"));
    }

    @SubscribeEvent
    public void onChat(net.minecraftforge.client.event.ClientChatReceivedEvent event) {
        if (event.getMessage() instanceof net.minecraft.util.text.TextComponentTranslation
                && Hud112.accept(((net.minecraft.util.text.TextComponentTranslation) event.getMessage()).getKey())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onOverlay(net.minecraftforge.client.event.RenderGameOverlayEvent.Post event) {
        if (event.getType() == net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType.ALL) {
            Hud112.render();
        }
    }

    /** A number after an enchantment is its level, so the range is "r16" there (1.12.0). */
    private static String command(String query, int range) {
        return "find " + query + (Gear112.parse(query) != null ? " r" : " ") + range;
    }

    /** {@code query} is what follows "/find " (an item id or name "text"). */
    static void search(Minecraft mc, String query, int range) {
        if (mc.player != null) {
            SlotGlow112.search(mc, query);
        }
        if (!com.cosmiclogic.stashradar.StashRadar.clientConfig().rememberSearches) {
            lastSearch = command(query, range);
            if (mc.player != null) {
                mc.player.sendChatMessage("/" + lastSearch);
            }
            return;
        }
        List<String> list = recent();
        list.remove(query);
        list.add(0, query);
        while (list.size() > 8) {
            list.remove(list.size() - 1);
        }
        save();
        lastSearch = command(query, range);
        if (mc.player != null) {
            mc.player.sendChatMessage("/" + lastSearch);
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

    static void forget(String query) {
        recent().remove(query);
        save();
    }

    static List<String> recent() {
        if (!com.cosmiclogic.stashradar.StashRadar.clientConfig().rememberSearches) {
            return new ArrayList<>();
        }
        if (recent == null) {
            recent = new ArrayList<>();
            try {
                Path file = file();
                if (Files.exists(file)) {
                    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                        if (!line.trim().isEmpty() && recent.size() < 8) {
                            recent.add(line.trim());
                        }
                    }
                }
            } catch (Exception ignored) {
                // starts empty
            }
        }
        return recent;
    }

    private static void save() {
        if (!com.cosmiclogic.stashradar.StashRadar.clientConfig().rememberSearches) {
            return;
        }
        try {
            Files.write(file(), recent(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // not worth bothering the player about
        }
    }

    private static Path file() {
        return Services.PLATFORM.getConfigDir().resolve("stashradar-recent.txt");
    }
}
