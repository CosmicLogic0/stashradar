package com.cosmiclogic.stashradar;

import com.cosmiclogic.stashradar.client.Draw;
import com.cosmiclogic.stashradar.client.Hud;
import com.cosmiclogic.stashradar.client.StashRadarClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;

/**
 * Fabric client entry point (1.2.0): keys (Controls → Stash Radar), the per-tick work, the results HUD and
 * hiding the HUD data from chat. The settings screen opens from Mod Menu (see StashRadarModMenu).
 */
public class StashRadarFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        for (KeyMapping key : StashRadarClient.KEYS) {
            //#if MC >= 26.1
            net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(key);
            //#else
            net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(key);
            //#endif
        }
        // Fabric has no key event: the keys are read once per tick, like vanilla does for its own keys.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            StashRadarClient.onKeyInput();
            StashRadarClient.tick();
        });

        //#if MC >= 26.4
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("stashradar", "hud"),
                g -> Hud.render(new Draw(g)));
        //#elif MC >= 26.1
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("stashradar", "hud"),
                (g, delta) -> Hud.render(new Draw(g)));
        //#elif MC >= 1.21.6
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("stashradar", "hud"),
                (g, delta) -> Hud.render(new Draw(g)));
        //#else
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((g, delta) -> Hud.render(new Draw(g)));
        //#endif

        //#if MC >= 1.19.3
        // false = don't show it: Stash Radar's hidden HUD data
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_GAME.register(
                (message, overlay) -> !StashRadarClient.onChat(message));
        //#endif
        // (1.16.5 / 1.18.2 / 1.19.2: a small mixin does the same, see mixin/ChatComponentMixin)
    }
}
