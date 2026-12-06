package com.cosmiclogic.stashradar;

import com.cosmiclogic.stashradar.client.ConfigScreen;
import com.cosmiclogic.stashradar.client.StashRadarClient;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.fml.ModLoadingContext;
//#if MC < 1.21.6
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
//#endif
//#if MC >= 1.19
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
//#elif MC >= 1.17
import net.minecraftforge.client.ClientRegistry;
import net.minecraftforge.client.ConfigGuiHandler;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
//#else
import net.minecraftforge.fml.ExtensionPoint;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
//#endif

/** Client-only half. Only loaded on the client (see StashRadarForge). */
final class StashRadarForgeClient {

    private StashRadarForgeClient() {
    }

    //#if MC >= 1.21.6
    static void init(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context) {
        //#if MC >= 26.1
        RegisterKeyMappingsEvent.BUS.addListener(e -> {
            for (KeyMapping key : StashRadarClient.KEYS) {
                e.register(key);
            }
        });
        //#else
        RegisterKeyMappingsEvent.getBus(context.getModBusGroup()).addListener(e -> {
            for (KeyMapping key : StashRadarClient.KEYS) {
                e.register(key);
            }
        });
        //#endif
        InputEvent.Key.BUS.addListener(e -> StashRadarClient.onKeyInput());
        // 1.2.0: per-tick work, hiding the HUD data from chat, and the results HUD layer
        net.minecraftforge.event.TickEvent.ClientTickEvent.Post.BUS.addListener(e -> StashRadarClient.tick());
        // returning true cancels: the HUD data never shows in chat
        net.minecraftforge.client.event.ClientChatReceivedEvent.BUS.addListener(
                (java.util.function.Predicate<net.minecraftforge.client.event.ClientChatReceivedEvent>) e -> StashRadarClient.onChat(e.getMessage()));
        // Forge 1.21+ sends server ("system") messages through their own event, not ClientChatReceivedEvent.
        net.minecraftforge.client.event.SystemMessageReceivedEvent.BUS.addListener(
                (java.util.function.Predicate<net.minecraftforge.client.event.SystemMessageReceivedEvent>) e -> StashRadarClient.onChat(e.getMessage()));
        //#if MC < 26.1
        net.minecraftforge.client.event.AddGuiOverlayLayersEvent.getBus(context.getModBusGroup()).addListener(e -> e.getLayeredDraw().add(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("stashradar", "hud"),
                (g, delta) -> com.cosmiclogic.stashradar.client.Hud.render(new com.cosmiclogic.stashradar.client.Draw(g))));
        //#else
        net.minecraftforge.client.event.AddGuiOverlayLayersEvent.BUS.addListener(e -> e.getLayeredDraw().add(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("stashradar", "hud"),
                (g, delta) -> com.cosmiclogic.stashradar.client.Hud.render(new com.cosmiclogic.stashradar.client.Draw(g))));
        //#endif
        // Mods list → Stash Radar → Config
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new ConfigScreen(parent)));
    }
    //#else
    static void init() {
        //#if MC >= 1.19
        FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterKeyMappingsEvent e) -> {
            for (KeyMapping key : StashRadarClient.KEYS) {
                e.register(key);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((InputEvent.Key e) -> StashRadarClient.onKeyInput());
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new ConfigScreen(parent)));
        commonHooks();
        //#if MC >= 1.21
        try {
            hudLayer();
        } catch (Throwable t) {
            // AddGuiOverlayLayersEvent arrived during Forge 52.1: on older 1.21.1 Forge everything but the HUD works.
            com.cosmiclogic.stashradar.StashRadar.LOG.info("Stash Radar: the results HUD needs a newer Forge for 1.21.1 ({})", t.toString());
        }
        //#elif MC >= 1.20
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderGuiEvent.Post e) ->
                com.cosmiclogic.stashradar.client.Hud.render(new com.cosmiclogic.stashradar.client.Draw(e.getGuiGraphics())));
        //#else
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderGuiEvent.Post e) ->
                com.cosmiclogic.stashradar.client.Hud.render(new com.cosmiclogic.stashradar.client.Draw(e.getPoseStack())));
        //#endif
        //#elif MC >= 1.17
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLClientSetupEvent e) -> {
            for (KeyMapping key : StashRadarClient.KEYS) {
                ClientRegistry.registerKeyBinding(key);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((InputEvent.KeyInputEvent e) -> StashRadarClient.onKeyInput());
        ModLoadingContext.get().registerExtensionPoint(ConfigGuiHandler.ConfigGuiFactory.class,
                () -> new ConfigGuiHandler.ConfigGuiFactory((mc, parent) -> new ConfigScreen(parent)));
        commonHooks();
        overlay();
        //#else
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLClientSetupEvent e) -> {
            for (KeyMapping key : StashRadarClient.KEYS) {
                ClientRegistry.registerKeyBinding(key);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((InputEvent.KeyInputEvent e) -> StashRadarClient.onKeyInput());
        ModLoadingContext.get().registerExtensionPoint(ExtensionPoint.CONFIGGUIFACTORY, () -> (mc, parent) -> new ConfigScreen(parent));
        commonHooks();
        overlay();
        //#endif
    }

    //#if MC >= 1.21
    private static void hudLayer() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((net.minecraftforge.client.event.AddGuiOverlayLayersEvent e) ->
                e.getLayeredDraw().add(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("stashradar", "hud"),
                        (g, delta) -> com.cosmiclogic.stashradar.client.Hud.render(new com.cosmiclogic.stashradar.client.Draw(g))));
    }
    //#endif

    /** Client tick and chat hooks (1.2.0), the same on Forge 1.16.5 - 1.21.1. */
    private static void commonHooks() {
        //#if MC >= 1.21
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent.Post e) -> StashRadarClient.tick());
        //#else
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent e) -> {
            if (e.phase == net.minecraftforge.event.TickEvent.Phase.END) {
                StashRadarClient.tick();
            }
        });
        //#endif
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientChatReceivedEvent e) -> {
            if (StashRadarClient.onChat(e.getMessage())) {
                e.setCanceled(true);
            }
        });
        //#if MC >= 1.21
        // Forge 1.21+: server ("system") messages have their own event.
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.SystemMessageReceivedEvent e) -> {
            if (StashRadarClient.onChat(e.getMessage())) {
                e.setCanceled(true);
            }
        });
        //#endif
    }

    //#if MC < 1.19
    /** The results HUD on 1.16.5 / 1.18.2. */
    private static void overlay() {
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.RenderGameOverlayEvent.Post e) -> {
            if (e.getType() == net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType.ALL) {
                com.cosmiclogic.stashradar.client.Hud.render(new com.cosmiclogic.stashradar.client.Draw(e.getMatrixStack()));
            }
        });
    }
    //#endif
    //#endif
}
