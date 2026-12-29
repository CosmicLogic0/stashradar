package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The search screen for 1.12.2: type part of an item name, pick it from the suggestions (with icons),
 * and the server is asked via /find. The server does the real search, so this screen can't be used to cheat.
 */
public class SearchScreen112 extends GuiScreen {

    private static final int ROW_HEIGHT = 20;
    private static final int LIST_WIDTH = 260;
    private static final int STAR_WIDTH = 16;
    private static final int[] RANGES = {8, 16, 24, 32, 48, 64};
    private static final int RANGE_BUTTON = 1;
    private static final int TEXT_BUTTON = 2;
    private static final int SETTINGS_BUTTON = 3;

    /** Remembered between openings. */
    private static String lastQuery = "";
    private static int lastRange = -1;

    private static final class Entry {
        final ItemStack stack;
        final String name;
        final String lowerName;
        final String id;
        final String query;

        Entry(ItemStack stack, String name, String id, String query) {
            this.stack = stack;
            this.name = name;
            this.lowerName = name.toLowerCase(Locale.ROOT);
            this.id = id;
            this.query = query;
        }
    }

    private static List<Entry> allItems;

    private GuiTextField searchBox;
    private GuiButton rangeButton;
    private GuiButton textButton;
    private boolean showingRecent;
    private final List<Entry> results = new ArrayList<>();
    private int scroll;
    private int range;

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (allItems == null) {
            allItems = new ArrayList<>();
            for (Item item : Item.REGISTRY) {
                if (item == Items.AIR) {
                    continue;
                }
                try {
                    ItemStack stack = new ItemStack(item);
                    allItems.add(new Entry(stack, stack.getDisplayName(), ContainerSearch112.itemId(item), ContainerSearch112.itemId(item)));
                } catch (Throwable ignored) {
                    // an odd modded item: just leave it out of the suggestions
                }
            }
        }
        if (lastRange < 0) {
            lastRange = StashRadar.config().range;
        }
        range = lastRange;
        int left = (width - LIST_WIDTH) / 2;
        searchBox = new GuiTextField(0, fontRenderer, left, 32, LIST_WIDTH - 84, 20);
        searchBox.setMaxStringLength(64);
        searchBox.setText(lastQuery);
        searchBox.setFocused(true);
        buttonList.clear();
        rangeButton = new GuiButton(RANGE_BUTTON, left + LIST_WIDTH - 80, 32, 80, 20, rangeLabel());
        buttonList.add(rangeButton);
        textButton = new GuiButton(TEXT_BUTTON, left, 56, LIST_WIDTH, 20, "");
        buttonList.add(textButton);
        buttonList.add(new GuiButton(SETTINGS_BUTTON, Math.min(width - 64, left + LIST_WIDTH + 4), 32, 60, 20,
                I18n.format("screen.stashradar.settings")));
        refresh();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private String rangeLabel() {
        return I18n.format("screen.stashradar.range", range);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == SETTINGS_BUTTON) {
            mc.displayGuiScreen(new ConfigScreen112(this));
            return;
        }
        if (button.id == RANGE_BUTTON) {
            int next = RANGES[0];
            for (int r : RANGES) {
                if (r > range) {
                    next = r;
                    break;
                }
            }
            range = next;
            lastRange = range;
            rangeButton.displayString = rangeLabel();
        } else if (button.id == TEXT_BUTTON) {
            searchText();
        }
    }

    private void searchText() {
        String typed = searchBox.getText().trim().replace("\"", "");
        if (!typed.isEmpty()) {
            go("name " + typed);
        }
    }

    private void refresh() {
        String q = searchBox.getText().trim().toLowerCase(Locale.ROOT);
        lastQuery = searchBox.getText();
        results.clear();
        scroll = 0;
        String typed = searchBox.getText().trim();
        textButton.visible = !typed.isEmpty() && !typed.startsWith("#");
        textButton.displayString = I18n.format("screen.stashradar.text", typed);
        showingRecent = q.isEmpty();
        if (q.isEmpty()) {
            // Favorites first, then the recent searches that aren't pinned.
            for (String query : StashRadarClient112.favorites().list()) {
                results.add(recentEntry(query));
            }
            for (String query : StashRadarClient112.recent()) {
                if (!StashRadarClient112.favorites().has(query)) {
                    results.add(recentEntry(query));
                }
            }
            return;
        }
        List<Entry> contains = new ArrayList<>();
        for (Entry e : allItems) {
            if (e.lowerName.startsWith(q) || e.id.startsWith(q) || e.id.startsWith("minecraft:" + q)) {
                results.add(e);
            } else if (e.lowerName.contains(q) || e.id.contains(q)) {
                contains.add(e);
            }
        }
        results.addAll(contains);
    }

    private static Entry recentEntry(String query) {
        if (query.startsWith("name ")) {
            return new Entry(new ItemStack(Items.NAME_TAG), "\"" + query.substring(5) + "\"", "name", query);
        }
        for (Entry e : allItems) {
            if (e.id.equals(query)) {
                return e;
            }
        }
        return new Entry(new ItemStack(Items.PAPER), query, "?", query);
    }

    private int listTop() {
        return 82;
    }

    private int visibleRows() {
        return Math.max(1, (height - listTop() - 28) / ROW_HEIGHT);
    }

    @Override
    public void updateScreen() {
        searchBox.updateCursorCounter();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        int left = (width - LIST_WIDTH) / 2;
        drawCenteredString(fontRenderer, I18n.format("screen.stashradar.title"), width / 2, 14, 0xFFFFFF);
        searchBox.drawTextBox();
        if (searchBox.getText().isEmpty() && !searchBox.isFocused()) {
            drawString(fontRenderer, I18n.format("screen.stashradar.hint"), left + 4, 38, 0x555555);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawCenteredString(fontRenderer, I18n.format("screen.stashradar.footer"), width / 2, height - 14, 0x808080);
        if (showingRecent && !results.isEmpty()) {
            drawString(fontRenderer, I18n.format(StashRadarClient112.favorites().list().isEmpty() ? "screen.stashradar.recent" : "screen.stashradar.favorites"), left + 2, listTop() - 11, 0xA0A0A0);
        }
        if (results.isEmpty()) {
            String msg = I18n.format(searchBox.getText().trim().isEmpty() ? "screen.stashradar.empty" : "screen.stashradar.none");
            drawCenteredString(fontRenderer, msg, width / 2, listTop() + 8, 0x808080);
            return;
        }
        int rows = visibleRows();
        for (int i = 0; i < rows && scroll + i < results.size(); i++) {
            Entry e = results.get(scroll + i);
            int y = listTop() + i * ROW_HEIGHT;
            boolean hover = mouseX >= left && mouseX < left + LIST_WIDTH && mouseY >= y && mouseY < y + ROW_HEIGHT;
            drawRect(left, y, left + LIST_WIDTH, y + ROW_HEIGHT - 1, hover ? 0x8040A060 : (i % 2 == 0 ? 0x40000000 : 0x20000000));
            RenderHelper.enableGUIStandardItemLighting();
            itemRender.renderItemAndEffectIntoGUI(e.stack, left + 2, y + 1);
            RenderHelper.disableStandardItemLighting();
            drawString(fontRenderer, e.name, left + 22, y + 6, 0xFFFFFF);
            boolean pinned = StashRadarClient112.favorites().has(e.query);
            boolean onStar = hover && mouseX >= left + LIST_WIDTH - STAR_WIDTH;
            drawString(fontRenderer, pinned ? "\u2605" : "\u2606", left + LIST_WIDTH - STAR_WIDTH + 3, y + 6, pinned || onStar ? 0xFFD75E : 0x707070);
            String id = onStar ? I18n.format(pinned ? "screen.stashradar.favorite.unpin" : "screen.stashradar.favorite.pin")
                    : showingRecent && pinned ? "" : showingRecent ? I18n.format("screen.stashradar.recent.remove") : e.id.startsWith("minecraft:") ? e.id.substring(10) : e.id;
            drawString(fontRenderer, id, left + LIST_WIDTH - STAR_WIDTH - 2 - fontRenderer.getStringWidth(id), y + 6, 0x707070);
        }
        if (results.size() > rows) {
            String more = (scroll + 1) + "-" + Math.min(results.size(), scroll + rows) + " / " + results.size();
            drawCenteredString(fontRenderer, more, width / 2, listTop() + rows * ROW_HEIGHT + 4, 0x808080);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        super.mouseClicked(mouseX, mouseY, button);
        searchBox.mouseClicked(mouseX, mouseY, button);
        clickList(mouseX, mouseY, button);
    }

    /** Pins or unpins a search. In the start list it moves to the other group; search results stay where they are. */
    private void toggleFavorite(String query) {
        StashRadarClient112.favorites().toggle(query);
        if (showingRecent) {
            int at = scroll;
            refresh();
            scroll = Math.max(0, Math.min(at, results.size() - visibleRows()));
        }
    }

    // ---- for the client test ----

    void showStart() {
        searchBox.setText("");
        refresh();
    }

    String rowQuery(int row) {
        return row < results.size() ? results.get(row).query : null;
    }

    /** Clicks a row's name or its star. */
    void clickRow(int row, boolean star) {
        clickList((width - LIST_WIDTH) / 2 + (star ? LIST_WIDTH - STAR_WIDTH / 2 : 40), listTop() + row * ROW_HEIGHT + 5, 0);
    }

    private void clickList(int mouseX, int mouseY, int button) {
        int left = (width - LIST_WIDTH) / 2;
        if ((button == 0 || button == 1) && mouseX >= left && mouseX < left + LIST_WIDTH && mouseY >= listTop()) {
            int row = (mouseY - listTop()) / ROW_HEIGHT;
            if (row < visibleRows() && scroll + row < results.size()) {
                Entry e = results.get(scroll + row);
                if (button == 0 && mouseX >= left + LIST_WIDTH - STAR_WIDTH) {
                    toggleFavorite(e.query);
                } else if (button == 1 && showingRecent) {
                    if (StashRadarClient112.favorites().has(e.query)) {
                        toggleFavorite(e.query);
                    } else {
                        StashRadarClient112.forget(e.query);
                        refresh();
                    }
                } else if (button == 0) {
                    pick(e);
                }
            }
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int max = Math.max(0, results.size() - visibleRows());
            scroll = Math.max(0, Math.min(max, scroll + (wheel > 0 ? -1 : 1)));
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            if (!results.isEmpty()) {
                pick(results.get(0));
            } else if (textButton.visible) {
                searchText();
            }
            return;
        }
        if (searchBox.textboxKeyTyped(typedChar, keyCode)) {
            refresh();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    private void pick(Entry e) {
        go(e.query);
    }

    private void go(String query) {
        mc.displayGuiScreen(null);
        StashRadarClient112.search(mc, query, range);
    }
}
