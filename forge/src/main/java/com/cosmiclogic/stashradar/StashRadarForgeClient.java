package com.cosmiclogic.stashradar;

import com.cosmiclogic.stashradar.client.ConfigScreen;
import com.cosmiclogic.stashradar.client.StashRadarClient;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.fml.ModLoadingContext;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;


import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;










/** Client-only half. Only loaded on the client (see StashRadarForge). */
final class StashRadarForgeClient {

    private StashRadarForgeClient() {
    }







































    static void init() {

        FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterKeyMappingsEvent e) -> {
            for (KeyMapping key : StashRadarClient.KEYS) {
                e.register(key);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((InputEvent.Key e) -> StashRadarClient.onKeyInput());
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new ConfigScreen(parent)));
        commonHooks();

        try {
            hudLayer();
        } catch (Throwable t) {
            // AddGuiOverlayLayersEvent arrived during Forge 52.1: on older 1.21.1 Forge everything but the HUD works.
            com.cosmiclogic.stashradar.StashRadar.LOG.info("Stash Radar: the results HUD needs a newer Forge for 1.21.1 ({})", t.toString());
        }





























    }


    private static void hudLayer() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((net.minecraftforge.client.event.AddGuiOverlayLayersEvent e) ->
                e.getLayeredDraw().add(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("stashradar", "hud"),
                        (g, delta) -> com.cosmiclogic.stashradar.client.Hud.render(new com.cosmiclogic.stashradar.client.Draw(g))));
    }


    /** Client tick and chat hooks (1.2.0), the same on Forge 1.16.5 - 1.21.1. */
    private static void commonHooks() {

        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent.Post e) -> StashRadarClient.tick());







        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientChatReceivedEvent e) -> {
            if (StashRadarClient.onChat(e.getMessage())) {
                e.setCanceled(true);
            }
        });

        // Forge 1.21+: server ("system") messages have their own event.
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.SystemMessageReceivedEvent e) -> {
            if (StashRadarClient.onChat(e.getMessage())) {
                e.setCanceled(true);
            }
        });

    }












}
