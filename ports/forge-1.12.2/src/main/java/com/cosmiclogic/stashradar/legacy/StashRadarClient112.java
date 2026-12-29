package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.logiclib.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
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
    private static String lastSearch;
    private static List<String> recent;

    static void init() {
        key = new KeyBinding("key.stashradar.search", Keyboard.KEY_K, "key.categories.stashradar");
        repeat = new KeyBinding("key.stashradar.repeat", Keyboard.KEY_NONE, "key.categories.stashradar");
        ClientRegistry.registerKeyBinding(key);
        ClientRegistry.registerKeyBinding(repeat);
        MinecraftForge.EVENT_BUS.register(new StashRadarClient112());
    }

    private static Object syncedConnection;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || key == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        // 1.2.0: send my look once per connection to a server that has Stash Radar (Forge tells us its mod list).
        Object connection = mc.getConnection();
        if (connection == null) {
            syncedConnection = null;
            pluginServer = false;
            Hud112.current = null;
        } else if (connection != syncedConnection && mc.player != null) {
            syncedConnection = connection;
            sync(mc, false);
        } else if (pluginServer && !pluginSynced && mc.player != null) {
            pluginSynced = true;
            sync(mc, false);
        }
        ClientTest112.tick(mc);
        while (key.isPressed()) {
            if (mc.currentScreen == null && mc.player != null) {
                mc.displayGuiScreen(new SearchScreen112());
            }
        }
        while (repeat.isPressed()) {
            if (mc.currentScreen == null && mc.player != null) {
                if (lastSearch != null) {
                    mc.player.sendChatMessage("/" + lastSearch);
                } else {
                    mc.displayGuiScreen(new SearchScreen112());
                }
            }
        }
    }

    /** True if the server we're on has Stash Radar (its Forge mod list, sent when joining). */
    static boolean serverHasMod(Minecraft mc) {
        try {
            if (mc.isSingleplayer()) {
                return true;
            }
            net.minecraftforge.fml.common.network.handshake.NetworkDispatcher d =
                    net.minecraftforge.fml.common.network.handshake.NetworkDispatcher.get(mc.getConnection().getNetworkManager());
            return d != null && d.getModList() != null && d.getModList().containsKey("stashradar");
        } catch (Throwable t) {
            return false;
        }
    }

    /** True on a Paper server with Stash Radar Plugin 1.5.0+: it says so by listening on this channel. */
    private static volatile boolean pluginServer;
    private static boolean pluginSynced;

    @SubscribeEvent
    public void onChannels(net.minecraftforge.fml.common.network.FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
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

    /** {@code query} is what follows "/find " (an item id or name "text"). */
    static void search(Minecraft mc, String query, int range) {
        if (!com.cosmiclogic.stashradar.StashRadar.clientConfig().rememberSearches) {
            lastSearch = "find " + query + " " + range;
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
        lastSearch = "find " + query + " " + range;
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
