package com.cosmiclogic.stashradar.command;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** The result sound, played for one player only (works without the mod). */
final class Sounds {

    private Sounds() {
    }

    static void ping(ServerPlayer player, float volume, float pitch) {
        //#if MC >= 1.21.2
        // ServerPlayer.playNotifySound is gone in newer versions: send the sound packet to this player only.
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.EXPERIENCE_ORB_PICKUP),
                SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
        //#else
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, volume, pitch);
        //#endif
    }
}
