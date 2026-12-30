package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarClientConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSlots;
import com.cosmiclogic.stashradar.search.Pointed;
import com.cosmiclogic.stashradar.search.SlotMatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lights up the matching slots when a chest is opened after a search (1.9.0). Everything happens on the player's own
 * game with what the open chest shows anyway, so it works on every server. The colors are drawn behind the items: the
 * game draws a screen's buttons after its background and before the items, so this sits in that list as one more thing
 * to draw (it can't be clicked).
 */
public final class SlotGlow {

    /** One lit slot, in screen pixels. */
    static final class Lit {
        final int x;
        final int y;
        final int rgb;
        /** It's inside this item (a shulker box, a bundle): only a frame. */
        final boolean inside;

        Lit(int x, int y, int rgb, boolean inside) {
            this.x = x;
            this.y = y;
            this.rgb = rgb;
            this.inside = inside;
        }
    }

    private static List<SlotMatch> wanted = Collections.emptyList();
    private static long endMillis;
    static List<Lit> lit = Collections.emptyList();
    /** The line above the chest: {text, color}. */
    static List<Object[]> lines = Collections.emptyList();
    private static int lineX;
    private static int lineY;
    private static Object drawnOn;
    private static ChatScreen chat;
    private static boolean broken;
    /** Frames drawn with at least one lit slot (client test). */
    static volatile int frames;

    private SlotGlow() {
    }

    /** Something was searched: {@code typed} is what follows "/find ". */
    static void search(Minecraft mc, String typed) {
        String t = typed.trim();
        try {
            if (t.matches("held( \\d+)?") || t.matches("look( \\d+)?")) {
                ItemStack stack = t.startsWith("held") ? Pointed.held(mc.level, mc.player) : Pointed.looked(mc.level, mc.player);
                t = stack.isEmpty() ? "" : StashRadarClient.query(mc, stack);
            } else if (t.matches("refill( \\d+)?")) {
                String list = Pointed.refill(mc.player);
                t = list == null ? "" : list;
            }
            List<SlotMatch> found = SlotMatch.of(t);
            if (!found.isEmpty()) {
                wanted = found;
                endMillis = System.currentTimeMillis() + StashRadar.clientConfig().slotSeconds * 1000L;
            }
        } catch (RuntimeException e) {
            StashRadar.LOG.debug("Stash Radar can't light up slots for {}: {}", t, e.toString());
        }
    }

    static List<SlotMatch> wanted() {
        return wanted;
    }

    static void clear() {
        wanted = Collections.emptyList();
        lit = Collections.emptyList();
        lines = Collections.emptyList();
    }

    /** Every tick: works out which slots to light up. */
    static void tick(Minecraft mc) {
        Object screen = StashRadarClient.screen(mc);
        if (chat != null && screen != chat) {
            // The chat was closed: was it a /find? (After Escape nothing was sent, but then nothing is lost either.)
            EditBox box = field(chat, ChatScreen.class, EditBox.class);
            String typed = box == null ? "" : box.getValue().trim();
            if (typed.startsWith("/find ")) {
                search(mc, typed.substring(6));
            }
        }
        chat = screen instanceof ChatScreen ? (ChatScreen) screen : null;

        lit = Collections.emptyList();
        lines = Collections.emptyList();
        StashRadarClientConfig c = StashRadar.clientConfig();
        if (broken || !c.slotHighlight || wanted.isEmpty() || !(screen instanceof AbstractContainerScreen) || screen instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (System.currentTimeMillis() > endMillis) {
            clear();
            return;
        }
        try {
            AbstractContainerScreen<?> chest = (AbstractContainerScreen<?>) screen;
            int[] corner = corner(chest);
            if (corner == null) {
                return;
            }
            attach(chest);
            read(mc, chest, corner, c);
        } catch (Throwable t) {
            broken = true;   // never let this break opening a chest
            clear();
            StashRadar.LOG.warn("Stash Radar can't light up slots on this Minecraft version: {}", t.toString());
        }
    }

    private static void read(Minecraft mc, AbstractContainerScreen<?> chest, int[] corner, StashRadarClientConfig c) {
        //#if MC >= 1.17
        Inventory mine = mc.player.getInventory();
        //#else
        Inventory mine = mc.player.inventory;
        //#endif
        int first = StashRadarSettings.rgb(c.slotColor);
        int[] carried = new int[wanted.size()];
        int[] here = new int[wanted.size()];
        for (int w = 0; w < wanted.size(); w++) {
            for (int i = 0; i < mine.getContainerSize(); i++) {
                carried[w] += wanted.get(w).count(mine.getItem(i));
            }
        }
        List<Lit> found = new ArrayList<>();
        boolean others = false;
        for (Slot slot : chest.getMenu().slots) {
            boolean own = slot.container instanceof Inventory;
            others |= !own;
            if (!slot.hasItem() || !slot.isActive()) {
                continue;
            }
            ItemStack stack = slot.getItem();
            boolean done = false;
            for (int w = 0; w < wanted.size(); w++) {
                int n = wanted.get(w).count(stack);
                here[w] += own ? 0 : n;
                if (n > 0 && !done && (!own || c.slotMine) && !StashRadarSlots.done(wanted.get(w).amount, carried[w])) {
                    done = true;
                    found.add(new Lit(corner[0] + slot.x, corner[1] + slot.y, StashRadarSlots.color(w, first), !wanted.get(w).match.test(stack)));
                }
            }
        }
        lit = found;
        if (!c.slotText || !others || corner[1] < 12) {
            return;
        }
        List<Object[]> text = new ArrayList<>();
        int width = 0;
        for (int w = 0; w < wanted.size(); w++) {
            if (here[w] == 0) {
                continue;   // this chest has none of it
            }
            String s = StashRadarSlots.line(wanted.get(w).name, here[w], wanted.get(w).amount, carried[w]);
            int next = mc.font.width(s) + (text.isEmpty() ? 0 : 8);
            if (width + next > chest.width - 40 && !text.isEmpty()) {
                text.add(new Object[]{"...", 0xFFFFFF});
                break;
            }
            width += next;
            text.add(new Object[]{s, StashRadarSlots.color(w, first)});
        }
        lineX = (chest.width - width) / 2;
        lineY = corner[1] - 11;
        lines = text;
    }

    static void render(Draw d) {
        StashRadarClientConfig c = StashRadar.clientConfig();
        for (Lit s : lit) {
            boolean frame = s.inside || !"fill".equals(c.slotStyle);
            if (!s.inside && !"outline".equals(c.slotStyle)) {
                d.fill(s.x, s.y, s.x + 16, s.y + 16, 0x90000000 | s.rgb);
            }
            if (frame) {
                d.frame(s.x - 1, s.y - 1, s.x + 17, s.y + 17, 0xFF000000 | s.rgb);
            }
        }
        int x = lineX;
        for (Object[] line : lines) {
            d.text((String) line[0], x, lineY, (Integer) line[1], true);
            x += d.width((String) line[0]) + 8;
        }
        if (!lit.isEmpty()) {
            frames++;
        }
    }

    // ---- where the chest is on screen, and getting drawn (the game has no public way for either) ----

    /** {left, top} of the chest's picture, or null when it isn't where we think it is. */
    static int[] corner(AbstractContainerScreen<?> chest) throws IllegalAccessException {
        List<Field> sizes = new ArrayList<>();   // imageWidth, imageHeight, 2x title, 2x inventory title, leftPos, topPos
        for (Field f : AbstractContainerScreen.class.getDeclaredFields()) {
            if (f.getType() == int.class && !Modifier.isStatic(f.getModifiers()) && !Modifier.isPrivate(f.getModifiers())) {
                f.setAccessible(true);
                sizes.add(f);
            }
        }
        if (sizes.size() < 8) {
            return null;
        }
        int left = sizes.get(6).getInt(chest);
        int top = sizes.get(7).getInt(chest);
        return top == (chest.height - sizes.get(1).getInt(chest)) / 2 && left >= 0 ? new int[]{left, top} : null;
    }

    /** Puts us in the screen's list of things to draw (again after a resize, which empties that list). */
    @SuppressWarnings("unchecked")
    private static void attach(Screen screen) throws IllegalAccessException {
        for (Field f : Screen.class.getDeclaredFields()) {
            if (f.getType() != List.class || !(f.getGenericType() instanceof ParameterizedType)) {
                continue;
            }
            Object of = ((ParameterizedType) f.getGenericType()).getActualTypeArguments()[0];
            //#if MC >= 1.17
            if (!(of instanceof Class) || !((Class<?>) of).isInterface() || of == net.minecraft.client.gui.components.events.GuiEventListener.class
                    || of == net.minecraft.client.gui.narration.NarratableEntry.class) {
                continue;
            }
            //#else
            if (of != net.minecraft.client.gui.components.AbstractWidget.class) {
                continue;
            }
            //#endif
            f.setAccessible(true);
            List<Object> list = (List<Object>) f.get(screen);
            if (drawnOn == null) {
                drawnOn = drawable((Class<?>) of);
            }
            if (!list.contains(drawnOn)) {
                list.add(drawnOn);
            }
            return;
        }
        throw new IllegalStateException("no list of things to draw");
    }

    //#if MC >= 1.17
    /** The game's "thing to draw" has one method; its name and its class changed several times, so it's filled in here. */
    private static Object drawable(Class<?> type) {
        return java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return method.getName().equals("equals") ? (Object) (self == args[0])
                        : method.getName().equals("hashCode") ? (Object) System.identityHashCode(self) : "Stash Radar slots";
            }
            //#if MC >= 26.1
            if (args != null && args.length > 0 && args[0] instanceof net.minecraft.client.gui.GuiGraphicsExtractor) {
                render(new Draw((net.minecraft.client.gui.GuiGraphicsExtractor) args[0]));
            }
            //#elif MC >= 1.20
            if (args != null && args.length > 0 && args[0] instanceof net.minecraft.client.gui.GuiGraphics) {
                render(new Draw((net.minecraft.client.gui.GuiGraphics) args[0]));
            }
            //#else
            if (args != null && args.length > 0 && args[0] instanceof com.mojang.blaze3d.vertex.PoseStack) {
                render(new Draw((com.mojang.blaze3d.vertex.PoseStack) args[0]));
            }
            //#endif
            return method.getReturnType() == boolean.class ? (Object) false : null;
        });
    }
    //#else
    private static Object drawable(Class<?> type) {
        return new net.minecraft.client.gui.components.AbstractWidget(0, 0, 0, 0, net.minecraft.network.chat.TextComponent.EMPTY) {
            @Override
            public void render(com.mojang.blaze3d.vertex.PoseStack g, int mouseX, int mouseY, float partialTick) {
                SlotGlow.render(new Draw(g));
            }
        };
    }
    //#endif

    private static <T> T field(Object of, Class<?> in, Class<T> type) {
        try {
            for (Field f : in.getDeclaredFields()) {
                if (type.isAssignableFrom(f.getType()) && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    return type.cast(f.get(of));
                }
            }
        } catch (Throwable t) {
            StashRadar.LOG.debug("Stash Radar can't read the chat box: {}", t.toString());
        }
        return null;
    }
}
