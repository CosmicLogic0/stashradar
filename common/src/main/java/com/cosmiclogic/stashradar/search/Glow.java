package com.cosmiclogic.stashradar.search;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Shulker;

import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.phys.Vec3;


import net.minecraft.network.syncher.SynchedEntityData;


import java.util.ArrayList;
import java.util.List;

/**
 * A glowing outline that shows through walls, for one player only, on every client (no mod needed on the
 * player's side): the server tells just that player's game about an invisible, glowing shulker sitting in the
 * container's block. The shulker never exists in the world, so nobody else sees it and nothing is saved.
 * Glowing invisible shulkers draw as a block-sized outline. Because the player's game thinks something solid is
 * there, the Highlighter only shows it while the player is more than a few blocks away (so chests still open).
 */
public final class Glow {

    private Glow() {
    }

    /** One fake shulker: its entity id and the packets that make the player's game show it. */
    public static final class Ghost {
        public final int id;
        /** The fake shulker's UUID as text (what a team lists as its member). */
        public final String uuid;
        public final List<Packet<?>> spawn;

        Ghost(int id, String uuid, List<Packet<?>> spawn) {
            this.id = id;
            this.uuid = uuid;
            this.spawn = spawn;
        }
    }

    /** Team name used for colored glow. Only the searching player's game ever hears of it. */
    static final String TEAM = "stashradar_glow";

    /**
     * Colors the glow (1.2.0): puts the fake shulkers on a team with a color, in this player's game only. The
     * server's own scoreboard is never touched (the team is made on a throwaway scoreboard and only sent).
     *
     * @param chatColor 0-15, see StashRadarSettings.CHAT_COLORS
     */
    public static void color(ServerPlayer player, List<String> members, int chatColor) {
        player.connection.send(colorPacket(members, chatColor));
    }

    /** The team packet for {@link #color} (the self-test builds one on every version). */
    public static net.minecraft.network.protocol.Packet<?> colorPacket(List<String> members, int chatColor) {
        net.minecraft.world.scores.PlayerTeam team = team();
        team.getPlayers().addAll(members);



        team.setColor(net.minecraft.ChatFormatting.getById(chatColor & 15));


        return net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true);



    }

    /** True if the team in a packet built by {@link #colorPacket} got the color (self-test). */
    public static boolean colorWorks(int chatColor) {
        net.minecraft.world.scores.PlayerTeam team = team();








        team.setColor(net.minecraft.ChatFormatting.getById(chatColor));



















        return team.getColor() == net.minecraft.ChatFormatting.GOLD;


    }

    /** Removes the color team from the player's game again. */
    public static void uncolor(ServerPlayer player) {

        player.connection.send(net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket.createRemovePacket(team()));



    }





























    private static net.minecraft.world.scores.PlayerTeam team() {
        return new net.minecraft.world.scores.PlayerTeam(new net.minecraft.world.scores.Scoreboard(), TEAM);
    }

    /** Builds (but doesn't send) the fake glowing shulker for a block. */
    public static Ghost build(ServerLevel level, BlockPos pos) {
        EntityType<Shulker> type = shulkerType();
        Shulker shulker = new Shulker(type, level);
        shulker.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        shulker.setInvisible(true);
        shulker.setSilent(true);

        shulker.setGlowingTag(true);



        List<Packet<?>> packets = new ArrayList<>();

        packets.add(new ClientboundAddEntityPacket(shulker.getId(), shulker.getUUID(), shulker.getX(), shulker.getY(), shulker.getZ(),
                0f, 0f, type, 0, Vec3.ZERO, 0d));






        List<SynchedEntityData.DataValue<?>> data = shulker.getEntityData().getNonDefaultValues();
        if (data != null) {
            packets.add(new ClientboundSetEntityDataPacket(shulker.getId(), data));
        }



        return new Ghost(shulker.getId(), shulker.getUUID().toString(), packets);
    }

    @SuppressWarnings("unchecked")
    private static EntityType<Shulker> shulkerType() {









        return EntityType.SHULKER;

    }

    public static void show(ServerPlayer player, Ghost ghost) {
        for (Packet<?> p : ghost.spawn) {
            player.connection.send(p);
        }
    }

    public static void hide(ServerPlayer player, int... ids) {
        if (ids.length > 0) {
            player.connection.send(new ClientboundRemoveEntitiesPacket(ids));
        }
    }
}
