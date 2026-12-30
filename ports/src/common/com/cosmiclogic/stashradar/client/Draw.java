package com.cosmiclogic.stashradar.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
//#if MC >= 26.1
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 1.20
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiComponent;
//#endif

/**
 * One small drawing API for every version (1.2.0): the HUD and the settings preview are written once against
 * this. Colors are ARGB; text without an alpha byte gets full alpha.
 */
public final class Draw {

    //#if MC >= 26.1
    public final GuiGraphicsExtractor g;

    public Draw(GuiGraphicsExtractor g) {
    //#elif MC >= 1.20
    public final GuiGraphics g;

    public Draw(GuiGraphics g) {
    //#else
    public final PoseStack g;

    public Draw(PoseStack g) {
    //#endif
        this.g = g;
    }

    public Font font() {
        return Minecraft.getInstance().font;
    }

    public int width(String s) {
        return font().width(s);
    }

    public void fill(int x0, int y0, int x1, int y1, int argb) {
        if (x1 <= x0 || y1 <= y0 || (argb >>> 24) == 0) {
            return;
        }
        //#if MC >= 1.20
        g.fill(x0, y0, x1, y1, argb);
        //#else
        GuiComponent.fill(g, x0, y0, x1, y1, argb);
        //#endif
    }

    public void text(String s, int x, int y, int rgb, boolean shadow) {
        int argb = (rgb >>> 24) == 0 ? 0xFF000000 | rgb : rgb;
        //#if MC >= 26.1
        g.text(font(), s, x, y, argb, shadow);
        //#elif MC >= 1.20
        g.drawString(font(), s, x, y, argb, shadow);
        //#else
        if (shadow) {
            font().drawShadow(g, s, x, y, argb);
        } else {
            font().draw(g, s, x, y, argb);
        }
        //#endif
    }

    public void item(net.minecraft.world.item.ItemStack stack, int x, int y) {
        //#if MC >= 26.1
        g.item(stack, x, y);
        //#elif MC >= 1.20
        g.renderItem(stack, x, y);
        //#else
        Minecraft.getInstance().getItemRenderer().renderAndDecorateItem(stack, x, y);
        //#endif
    }

    /** Moves to (x, y) and scales; undo with {@link #pop()}. */
    public void push(float x, float y, float scale) {
        //#if MC >= 1.21.6
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        //#elif MC >= 1.20
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        //#else
        g.pushPose();
        g.translate(x, y, 0);
        g.scale(scale, scale, 1);
        //#endif
    }

    public void pop() {
        //#if MC >= 1.21.6
        g.pose().popMatrix();
        //#elif MC >= 1.20
        g.pose().popPose();
        //#else
        g.popPose();
        //#endif
    }

    /** A 1-pixel frame. */
    public void frame(int x0, int y0, int x1, int y1, int argb) {
        fill(x0, y0, x1, y0 + 1, argb);
        fill(x0, y1 - 1, x1, y1, argb);
        fill(x0, y0, x0 + 1, y1, argb);
        fill(x1 - 1, y0, x1, y1, argb);
    }
}
