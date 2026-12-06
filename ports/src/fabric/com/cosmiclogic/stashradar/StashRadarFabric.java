package com.cosmiclogic.stashradar;

import com.cosmiclogic.stashradar.command.StashRadarCommands;
import net.fabricmc.api.ModInitializer;

/** Fabric entry point (1.2.0): the same Stash Radar as on Forge and NeoForge. Commands go through Fabric API. */
public class StashRadarFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        StashRadar.init();
        //#if MC >= 1.19
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register(
                (dispatcher, context, environment) -> StashRadarCommands.register(dispatcher, context));
        //#else
        net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback.EVENT.register(
                (dispatcher, dedicated) -> StashRadarCommands.register(dispatcher));
        //#endif
    }
}
