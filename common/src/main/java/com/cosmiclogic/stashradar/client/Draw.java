package com.cosmiclogic.stashradar.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;



import net.minecraft.client.gui.GuiGraphics;





/**
 * One small drawing API for every version (1.2.0): the HUD and the settings preview are written once against
 * this. Colors are ARGB; text without an alpha byte gets full alpha.
 */
public final class Draw {






    public final GuiGraphics g;

    public Draw(GuiGraphics g) {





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

        g.fill(x0, y0, x1, y1, argb);



    }

    public void text(String s, int x, int y, int rgb, boolean shadow) {
        int argb = (rgb >>> 24) == 0 ? 0xFF000000 | rgb : rgb;



        g.drawString(font(), s, x, y, argb, shadow);







    }

    public void item(net.minecraft.world.item.ItemStack stack, int x, int y) {



        g.renderItem(stack, x, y);



    }

    /** Moves to (x, y) and scales; undo with {@link #pop()}. */
    public void push(float x, float y, float scale) {





        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);





    }

    public void pop() {



        g.pose().popPose();



    }

    /** A 1-pixel frame. */
    public void frame(int x0, int y0, int x1, int y1, int argb) {
        fill(x0, y0, x1, y0 + 1, argb);
        fill(x0, y1 - 1, x1, y1, argb);
        fill(x0, y0, x0 + 1, y1, argb);
        fill(x1 - 1, y0, x1, y1, argb);
    }
}
