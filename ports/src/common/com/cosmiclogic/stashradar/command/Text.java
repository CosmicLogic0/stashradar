package com.cosmiclogic.stashradar.command;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
//#if MC < 1.19
import net.minecraft.network.chat.TextComponent;
//#endif

/** Chat text helpers that work on every version. */
final class Text {

    private Text() {
    }

    static MutableComponent of(String s, ChatFormatting color) {
        //#if MC >= 1.19
        return Component.literal(s).withStyle(color);
        //#else
        return new TextComponent(s).withStyle(color);
        //#endif
    }

    /** An item's display name. Item.getDescription() is gone from 1.21.11. */
    /**
     * The item's name. Through an ItemStack on every version: Item.getDescription() is client-only on 1.16.5, so a
     * dedicated 1.16.5 server failed on it (found by the 1.1.0 self-test).
     */
    static MutableComponent itemName(net.minecraft.world.item.Item item) {
        return new net.minecraft.world.item.ItemStack(item).getHoverName().copy();
    }

    static MutableComponent prefix() {
        return prefix(0x55FF55);
    }

    /** "[Stash Radar] " with the name in the player's chat color. */
    static MutableComponent prefix(int accent) {
        return of("[", ChatFormatting.DARK_GRAY)
                .append(of("Stash Radar", accent))
                .append(of("] ", ChatFormatting.DARK_GRAY));
    }

    /** Text in any RGB color. The default green is sent as the named color, exactly like 1.1.0. */
    static MutableComponent of(String s, int rgb) {
        if ((rgb & 0xFFFFFF) == 0x55FF55) {
            return of(s, ChatFormatting.GREEN);
        }
        final net.minecraft.network.chat.TextColor color = net.minecraft.network.chat.TextColor.fromRgb(rgb & 0xFFFFFF);
        return of(s, ChatFormatting.WHITE).withStyle(st -> st.withColor(color));
    }

    /** Clickable text that runs a command (works for players without the mod). */
    static MutableComponent button(String label, String command, ChatFormatting color) {
        //#if MC >= 1.21.5
        final net.minecraft.network.chat.ClickEvent click = new net.minecraft.network.chat.ClickEvent.RunCommand(command);
        //#else
        final net.minecraft.network.chat.ClickEvent click = new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, command);
        //#endif
        return of(label, color).withStyle(st -> st.withClickEvent(click));
    }

    /**
     * Hidden HUD data for players whose game has the mod: a translation key the mod's chat hook catches and
     * removes before it is shown. Only sent to games that told the server they have the mod.
     */
    static MutableComponent data(String key) {
        //#if MC >= 1.19
        return Component.translatable(key);
        //#else
        return new net.minecraft.network.chat.TranslatableComponent(key);
        //#endif
    }

    /** Straight to one player, without a command behind it (1.10.0). */
    static void tell(net.minecraft.server.level.ServerPlayer player, Component message) {
        //#if MC >= 1.19
        player.sendSystemMessage(message);
        //#else
        player.sendMessage(message, net.minecraft.Util.NIL_UUID);
        //#endif
    }

    /** Permission level check (0 everyone ... 4 console). 1.21.11 replaced levels with permission sets. */
    static boolean op(CommandSourceStack s, int level) {
        //#if MC >= 1.21.11
        return s.permissions().hasPermission(new net.minecraft.server.permissions.Permission.HasCommandLevel(
                net.minecraft.server.permissions.PermissionLevel.byId(level)));
        //#else
        return s.hasPermission(level);
        //#endif
    }

    static void ok(CommandSourceStack source, Component message, boolean toOps) {
        //#if MC >= 1.20
        source.sendSuccess(() -> message, toOps);
        //#else
        source.sendSuccess(message, toOps);
        //#endif
    }
}
