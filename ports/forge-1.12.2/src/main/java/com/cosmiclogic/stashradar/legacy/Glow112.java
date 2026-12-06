package com.cosmiclogic.stashradar.legacy;

import net.minecraft.entity.monster.EntityShulker;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.SPacketDestroyEntities;
import net.minecraft.network.play.server.SPacketEntityMetadata;
import net.minecraft.network.play.server.SPacketSpawnMob;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Glowing outline through walls for 1.12.2, seen only by the searching player and needing no mod on their
 * game: the server tells just that player's game about an invisible, glowing shulker in the container's block.
 * It never exists in the world. Same idea as the other versions' Glow class.
 */
final class Glow112 {

    private Glow112() {
    }

    static final class Ghost {
        final int id;
        final String uuid;
        final List<Packet<?>> spawn;

        Ghost(int id, String uuid, List<Packet<?>> spawn) {
            this.id = id;
            this.uuid = uuid;
            this.spawn = spawn;
        }
    }

    static final String TEAM = "stashradar_glow";

    /** Colored glow (1.2.0): a team only this player's game knows about; the server's scoreboard is untouched. */
    static void color(EntityPlayerMP player, List<String> members, int chatColor) {
        player.connection.sendPacket(colorPacket(members, chatColor));
    }

    static Packet<?> colorPacket(List<String> members, int chatColor) {
        net.minecraft.scoreboard.ScorePlayerTeam team = team();
        team.getMembershipCollection().addAll(members);
        team.setColor(net.minecraft.util.text.TextFormatting.fromColorIndex(chatColor & 15));
        return new net.minecraft.network.play.server.SPacketTeams(team, 0);
    }

    static void uncolor(EntityPlayerMP player) {
        player.connection.sendPacket(new net.minecraft.network.play.server.SPacketTeams(team(), 1));
    }

    private static net.minecraft.scoreboard.ScorePlayerTeam team() {
        return new net.minecraft.scoreboard.ScorePlayerTeam(new net.minecraft.scoreboard.Scoreboard(), TEAM);
    }

    static Ghost build(World world, BlockPos pos) {
        EntityShulker shulker = new EntityShulker(world);
        shulker.setPosition(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        shulker.setInvisible(true);
        shulker.setSilent(true);
        shulker.setGlowing(true);
        List<Packet<?>> packets = new ArrayList<>();
        packets.add(new SPacketSpawnMob(shulker));
        packets.add(new SPacketEntityMetadata(shulker.getEntityId(), shulker.getDataManager(), true));
        return new Ghost(shulker.getEntityId(), shulker.getUniqueID().toString(), packets);
    }

    static void show(EntityPlayerMP player, Ghost ghost) {
        for (Packet<?> p : ghost.spawn) {
            player.connection.sendPacket(p);
        }
    }

    static void hide(EntityPlayerMP player, int... ids) {
        if (ids.length > 0) {
            player.connection.sendPacket(new SPacketDestroyEntities(ids));
        }
    }
}
