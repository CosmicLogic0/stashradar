package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarLists;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lights up the matching slots when a chest is opened after a search (1.9.0), for 1.12.2. The game draws a screen's
 * buttons after its background and before the items, so the colors come from a button that can't be clicked.
 */
public final class SlotGlow112 {

    private static List<StashRadarLists.Want> wanted = Collections.emptyList();
    private static long endMillis;
    /** Slots lit and lines written in the last frame, and frames with lit slots (client test). */
    static volatile int lit;
    static volatile String text = "";
    static volatile int frames;

    /** Something was searched: {@code typed} is what follows "/find ". */
    static void search(Minecraft mc, String typed) {
        String t = typed.trim();
        if (t.matches("held( \\d+)?") || t.matches("look( \\d+)?")) {
            ItemStack stack = t.startsWith("held") ? Pointed112.held(mc.player) : Pointed112.looked(mc.world, mc.player);
            t = stack.isEmpty() ? "" : StashRadarClient112.query(stack);
        } else if (t.matches("refill( \\d+)?")) {
            String list = Pointed112.refill(mc.player, true);
            t = list == null ? "" : list;
        }
        List<StashRadarLists.Want> found = new ArrayList<>();
        for (StashRadarLists.Want w : StashRadarSlots.wants(t, FindCommand112::isItem)) {
            if (!w.text.startsWith("#")) {   // tags came with 1.13
                found.add(new StashRadarLists.Want(w.text.replace("\"", ""), w.amount));
            }
        }
        if (!found.isEmpty()) {
            wanted = found;
            endMillis = System.currentTimeMillis() + StashRadar.clientConfig().slotSeconds * 1000L;
        }
    }

    static String wanted() {
        return wanted.toString();
    }

    static void clear() {
        wanted = Collections.emptyList();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onChat(ClientChatEvent event) {
        if (event.getMessage().startsWith("/find ") && Minecraft.getMinecraft().player != null) {
            search(Minecraft.getMinecraft(), event.getMessage().substring(6));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onOpen(GuiScreenEvent.InitGuiEvent.Post event) {
        if (event.getGui() instanceof GuiContainer && !(event.getGui() instanceof GuiContainerCreative)) {
            event.getButtonList().add(new Lights((GuiContainer) event.getGui()));
        }
    }

    private static final class Lights extends GuiButton {
        private final GuiContainer chest;

        Lights(GuiContainer chest) {
            super(-190190, 0, 0, 0, 0, "");
            this.chest = chest;
            this.enabled = false;
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
            StashRadarClientConfig c = StashRadar.clientConfig();
            lit = 0;
            text = "";
            if (!c.slotHighlight || wanted.isEmpty() || mc.player == null) {
                return;
            }
            if (System.currentTimeMillis() > endMillis) {
                clear();
                return;
            }
            try {
                draw(mc, c);
            } catch (RuntimeException e) {
                clear();
                StashRadar.LOG.warn("Stash Radar can't light up the slots of this screen: {}", e.toString());
            }
            GlStateManager.color(1, 1, 1, 1);
        }

        private void draw(Minecraft mc, StashRadarClientConfig c) {
            int first = StashRadarSettings.rgb(c.slotColor);
            List<java.util.function.Predicate<ItemStack>> match = new ArrayList<>();
            int[] carried = new int[wanted.size()];
            int[] here = new int[wanted.size()];
            for (int w = 0; w < wanted.size(); w++) {
                match.add(FindCommand112.match(wanted.get(w)));
                for (int i = 0; i < mc.player.inventory.getSizeInventory(); i++) {
                    carried[w] += ContainerSearch112.count(mc.player.inventory.getStackInSlot(i), match.get(w), true, 0);
                }
            }
            for (Slot slot : chest.inventorySlots.inventorySlots) {
                boolean own = slot.inventory instanceof InventoryPlayer;
                if (!slot.getHasStack() || !slot.isEnabled()) {
                    continue;
                }
                boolean done = false;
                for (int w = 0; w < wanted.size(); w++) {
                    int n = ContainerSearch112.count(slot.getStack(), match.get(w), true, 0);
                    here[w] += own ? 0 : n;
                    if (n > 0 && !done && (!own || c.slotMine) && !StashRadarSlots.done(wanted.get(w).amount, carried[w])) {
                        done = true;
                        light(c, chest.getGuiLeft() + slot.xPos, chest.getGuiTop() + slot.yPos, StashRadarSlots.color(w, first), !match.get(w).test(slot.getStack()));
                    }
                }
            }
            int y = chest.getGuiTop() - 11;
            if (!c.slotText || y < 1) {
                return;
            }
            List<String> lines = new ArrayList<>();
            List<Integer> colors = new ArrayList<>();
            int width = 0;
            for (int w = 0; w < wanted.size(); w++) {
                if (here[w] == 0) {
                    continue;   // this chest has none of it
                }
                String s = StashRadarSlots.line(FindCommand112.name(wanted.get(w)), here[w], wanted.get(w).amount, carried[w]);
                int next = mc.fontRenderer.getStringWidth(s) + (lines.isEmpty() ? 0 : 8);
                if (width + next > chest.width - 40 && !lines.isEmpty()) {
                    lines.add("...");
                    colors.add(0xFFFFFF);
                    break;
                }
                width += next;
                lines.add(s);
                colors.add(StashRadarSlots.color(w, first));
            }
            int x = (chest.width - width) / 2;
            for (int i = 0; i < lines.size(); i++) {
                mc.fontRenderer.drawStringWithShadow(lines.get(i), x, y, colors.get(i));
                x += mc.fontRenderer.getStringWidth(lines.get(i)) + 8;
            }
            text = String.join(" ", lines);
        }

        private static void light(StashRadarClientConfig c, int x, int y, int rgb, boolean inside) {
            if (!inside && !"outline".equals(c.slotStyle)) {
                Gui.drawRect(x, y, x + 16, y + 16, 0x90000000 | rgb);
            }
            if (inside || !"fill".equals(c.slotStyle)) {
                int argb = 0xFF000000 | rgb;
                Gui.drawRect(x - 1, y - 1, x + 17, y, argb);
                Gui.drawRect(x - 1, y + 16, x + 17, y + 17, argb);
                Gui.drawRect(x - 1, y, x, y + 16, argb);
                Gui.drawRect(x + 16, y, x + 17, y + 16, argb);
            }
            if (lit++ == 0) {
                frames++;
            }
        }
    }
}
