package com.cosmiclogic.stashradar.search;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Shulker;
//#if MC >= 1.19
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.phys.Vec3;
//#endif
//#if MC >= 1.19.3
import net.minecraft.network.syncher.SynchedEntityData;
//#endif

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
        //#if MC >= 26.1
        setColor26(team, chatColor & 15);
        //#else
        team.setColor(net.minecraft.ChatFormatting.getById(chatColor & 15));
        //#endif
        //#if MC >= 1.17
        return net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true);
        //#else
        return new net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket(team, 0);
        //#endif
    }

    /** True if the team in a packet built by {@link #colorPacket} got the color (self-test). */
    public static boolean colorWorks(int chatColor) {
        net.minecraft.world.scores.PlayerTeam team = team();
        //#if MC >= 26.1
        setColor26(team, chatColor);
        Object c = team.getColor();
        if (c instanceof java.util.Optional) {
            c = ((java.util.Optional<?>) c).orElse(null);
        }
        return c instanceof Enum && ((Enum<?>) c).name().equals("GOLD");
        //#else
        team.setColor(net.minecraft.ChatFormatting.getById(chatColor));
        //#if MC < 1.17
        //#if FABRIC
        // Fabric removes client-only methods from the server; PlayerTeam.getColor() is one of them before 1.17.
        Object color = null;
        for (java.lang.reflect.Field f : net.minecraft.world.scores.PlayerTeam.class.getDeclaredFields()) {
            if (f.getType() == net.minecraft.ChatFormatting.class) {
                try {
                    f.setAccessible(true);
                    color = f.get(team);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return false;
                }
            }
        }
        return color == net.minecraft.ChatFormatting.GOLD;
        //#else
        return team.getColor() == net.minecraft.ChatFormatting.GOLD;
        //#endif
        //#else
        return team.getColor() == net.minecraft.ChatFormatting.GOLD;
        //#endif
        //#endif
    }

    /** Removes the color team from the player's game again. */
    public static void uncolor(ServerPlayer player) {
        //#if MC >= 1.17
        player.connection.send(net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket.createRemovePacket(team()));
        //#else
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket(team(), 1));
        //#endif
    }

    //#if MC >= 26.1
    /**
     * 26.1 and 26.2 take a ChatFormatting, 26.3 an Optional of the new TeamColor (same 16 colors, same order).
     * 26.x runs with readable names, so one reflective call covers all three.
     */
    private static void setColor26(net.minecraft.world.scores.PlayerTeam team, int index) {
        try {
            for (java.lang.reflect.Method m : team.getClass().getMethods()) {
                if (!m.getName().equals("setColor") || m.getParameterCount() != 1) {
                    continue;
                }
                Class<?> p = m.getParameterTypes()[0];
                if (p == java.util.Optional.class) {
                    Object[] colors = Class.forName("net.minecraft.world.scores.TeamColor").getEnumConstants();
                    m.invoke(team, java.util.Optional.of(colors[index]));
                    return;
                }
                if (p == net.minecraft.ChatFormatting.class) {
                    m.invoke(team, net.minecraft.ChatFormatting.values()[index]);   // the 16 colors come first, in id order
                    return;
                }
            }
        } catch (ReflectiveOperationException e) {
            com.cosmiclogic.stashradar.StashRadar.LOG.debug("Stash Radar: glow color not set ({})", e.toString());
        }
    }
    //#endif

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
        //#if MC >= 1.17
        shulker.setGlowingTag(true);
        //#else
        shulker.setGlowing(true);
        //#endif
        List<Packet<?>> packets = new ArrayList<>();
        //#if MC >= 1.20.5
        packets.add(new ClientboundAddEntityPacket(shulker.getId(), shulker.getUUID(), shulker.getX(), shulker.getY(), shulker.getZ(),
                0f, 0f, type, 0, Vec3.ZERO, 0d));
        //#elif MC >= 1.19
        packets.add(new ClientboundAddEntityPacket(shulker));
        //#else
        packets.add(shulker.getAddEntityPacket());
        //#endif
        //#if MC >= 1.19.3
        List<SynchedEntityData.DataValue<?>> data = shulker.getEntityData().getNonDefaultValues();
        if (data != null) {
            packets.add(new ClientboundSetEntityDataPacket(shulker.getId(), data));
        }
        //#else
        packets.add(new ClientboundSetEntityDataPacket(shulker.getId(), shulker.getEntityData(), true));
        //#endif
        return new Ghost(shulker.getId(), shulker.getUUID().toString(), packets);
    }

    @SuppressWarnings("unchecked")
    private static EntityType<Shulker> shulkerType() {
        //#if MC >= 26.1
        // 26.x moved the EntityType constants; the registry has it under the same id.
        for (EntityType<?> t : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE) {
            if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(t).toString().equals("minecraft:shulker")) {
                return (EntityType<Shulker>) t;
            }
        }
        throw new IllegalStateException("no shulker entity type");
        //#else
        return EntityType.SHULKER;
        //#endif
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
