package com.cosmiclogic.stashradar.command;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** The result sound, played for one player only (works without the mod). */
final class Sounds {

    private Sounds() {
    }

    static void ping(ServerPlayer player, float volume, float pitch) {






        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, volume, pitch);

    }
}
