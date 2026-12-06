package com.cosmiclogic.stashradar.legacy;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;

/** Chat text helpers for 1.12.2 (same look as the other versions). */
final class Text112 {

    private Text112() {
    }

    static ITextComponent of(String s, TextFormatting color) {
        return new TextComponentString(s).setStyle(new Style().setColor(color));
    }

    static ITextComponent prefix() {
        return prefix(TextFormatting.GREEN);
    }

    static ITextComponent prefix(TextFormatting accent) {
        return of("[", TextFormatting.DARK_GRAY)
                .appendSibling(of("Stash Radar", accent))
                .appendSibling(of("] ", TextFormatting.DARK_GRAY));
    }

    /** 1.12.2 chat can only show the 16 chat colors: the nearest one to the player's chat color. */
    static TextFormatting accent(int rgb) {
        return TextFormatting.fromColorIndex(com.cosmiclogic.stashradar.StashRadarSettings.nearestChatColor(rgb));
    }

    /** Clickable text that runs a command (works for players without the mod). */
    static ITextComponent button(String label, String command, TextFormatting color) {
        ITextComponent c = of(label, color);
        c.getStyle().setClickEvent(new net.minecraft.util.text.event.ClickEvent(net.minecraft.util.text.event.ClickEvent.Action.RUN_COMMAND, command));
        return c;
    }

    static String itemName(Item item) {
        try {
            return new ItemStack(item).getDisplayName();
        } catch (Throwable t) {
            return ContainerSearch112.itemId(item);
        }
    }
}
