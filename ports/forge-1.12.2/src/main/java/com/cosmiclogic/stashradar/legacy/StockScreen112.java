package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarStock;
import com.cosmiclogic.stashradar.StashRadarStock.Kind;
import com.cosmiclogic.stashradar.StashRadarStock.Sort;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Storage screen for 1.12.2 (1.11.0): everything stored nearby. The server reads the containers ("/find list") and
 * sends the list; a click searches for that item and lights up where it is.
 */
public class StockScreen112 extends GuiScreen {

    private static final int ROW_HEIGHT = 20;
    private static final int LIST_WIDTH = 260;
    private static final int LIST_TOP = 104;
    /** No answer after this long: the server's version is older. */
    private static final long PATIENCE = 6000;
    private static final int RANGE_BUTTON = 1;
    private static final int SORT_BUTTON = 2;
    private static final int RELOAD_BUTTON = 3;
    private static final int SEARCH_BUTTON = 4;

    private static final StashRadarStock.Reader READER = new StashRadarStock.Reader();
    /** When the server was asked, 0 = it has answered. */
    private static long asked;
    /** When to ask again because the server said to wait, 0 = not. */
    private static long again;
    private static int askedRange;
    /** Kept between openings. */
    private static Sort sort = Sort.COUNT;
    private static final Map<String, ItemStack> ICONS = new HashMap<>();
    /** Answers that were read, and frames drawn with at least one row (client test). */
    static volatile int answers;
    static volatile int frames;

    private GuiTextField box;
    private GuiButton rangeButton;
    private GuiButton sortButton;
    private boolean available = true;
    private StashRadarStock shown;
    private List<Kind> rows = new ArrayList<>();
    private int scroll;

    private int left() {
        return (width - LIST_WIDTH) / 2;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        String typed = box == null ? "" : box.getText();
        int left = left();
        box = new GuiTextField(0, fontRenderer, left, 32, LIST_WIDTH - 84, 20);
        box.setMaxStringLength(60);
        box.setText(typed);
        box.setFocused(true);
        buttonList.clear();
        rangeButton = new GuiButton(RANGE_BUTTON, left + LIST_WIDTH - 80, 32, 80, 20, I18n.format("screen.stashradar.range", SearchScreen112.range()));
        sortButton = new GuiButton(SORT_BUTTON, left, 56, 128, 20, I18n.format("screen.stashradar.storage.sort." + sort.word));
        buttonList.add(rangeButton);
        buttonList.add(sortButton);
        buttonList.add(new GuiButton(RELOAD_BUTTON, left + 132, 56, 62, 20, I18n.format("screen.stashradar.storage.reload")));
        buttonList.add(new GuiButton(SEARCH_BUTTON, left + 198, 56, 62, 20, I18n.format("screen.stashradar.storage.search")));
        available = StashRadarClient112.serverIsAtLeast(mc, "1.11.0");
        if (shown == null) {
            ask();
        }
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

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == RANGE_BUTTON) {
            rangeButton.displayString = I18n.format("screen.stashradar.range", SearchScreen112.nextRange());
            ask();
        } else if (button.id == SORT_BUTTON) {
            pressSort();
        } else if (button.id == RELOAD_BUTTON) {
            ask();
        } else if (button.id == SEARCH_BUTTON) {
            mc.displayGuiScreen(new SearchScreen112());
        }
    }

    // ---- asking the server ----

    private void ask() {
        if (available && again == 0 && (asked == 0 || System.currentTimeMillis() - asked > PATIENCE)) {
            send();
        }
    }

    private void send() {
        askedRange = SearchScreen112.range();
        asked = System.currentTimeMillis();
        again = 0;
        mc.player.sendChatMessage("/find list data: r" + askedRange);
    }

    /** The server's answer, taken out of the chat by {@link Hud112#accept}. */
    static void accept(String data) {
        try {
            if (READER.accept(data, StockScreen112::name, System.currentTimeMillis())) {
                asked = 0;
                again = READER.wait > 0 ? System.currentTimeMillis() + READER.wait * 1000L : 0;
                answers++;
            }
        } catch (RuntimeException bad) {
            StashRadar.LOG.debug("Stash Radar: unreadable list {}", data);
        }
    }

    /** Leaving a server: its list is of no use on the next one. */
    static void forget() {
        READER.stock = null;
        asked = 0;
        again = 0;
    }

    @Override
    public void updateScreen() {
        box.updateCursorCounter();
        long now = System.currentTimeMillis();
        if (again > 0 && now >= again || asked == 0 && again == 0 && READER.stock != null && askedRange != SearchScreen112.range()) {
            send();   // the wait is over, or the range was changed meanwhile
        }
        if (READER.stock != shown) {
            refresh();
        }
    }

    private void refresh() {
        shown = READER.stock;
        rows = shown == null ? new ArrayList<Kind>() : shown.list(box.getText(), sort);
        scroll = Math.max(0, Math.min(scroll, rows.size() - visibleRows()));
    }

    private static ItemStack icon(String id) {
        ItemStack stack = ICONS.get(id);
        if (stack == null) {
            try {
                stack = ContainerSearch112.stackOf(id);
            } catch (RuntimeException e) {
                stack = ItemStack.EMPTY;
            }
            ICONS.put(id, stack);
        }
        return stack;
    }

    private static String name(String id) {
        ItemStack stack = icon(id);
        return stack.isEmpty() ? StashRadarRules.pretty(id) : stack.getDisplayName();
    }

    // ---- drawing ----

    private int visibleRows() {
        return Math.max(1, (height - LIST_TOP - 28) / ROW_HEIGHT);
    }

    /** What to say instead of (or above) the list. */
    private String status() {
        long now = System.currentTimeMillis();
        if (!available) {
            return I18n.format("screen.stashradar.storage.old");
        }
        if (again > 0) {
            return I18n.format("screen.stashradar.storage.wait", Math.max(1, (again - now + 999) / 1000));
        }
        return asked == 0 ? null : I18n.format(now - asked > PATIENCE ? "screen.stashradar.storage.old" : "screen.stashradar.storage.asking");
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        int left = left();
        box.drawTextBox();
        if (box.getText().isEmpty()) {
            drawString(fontRenderer, I18n.format("screen.stashradar.storage.filter"), left + 8, 38, 0x555555);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawCenteredString(fontRenderer, I18n.format("screen.stashradar.storage.title"), width / 2, 14, 0xFFFFFF);
        drawCenteredString(fontRenderer, SearchScreen112.basketSize() == 0 ? I18n.format("screen.stashradar.storage.footer")
                : I18n.format("screen.stashradar.storage.basket", SearchScreen112.basketSize()), width / 2, height - 14, 0x808080);
        String status = status();
        if (shown == null) {
            if (status != null) {
                drawCenteredString(fontRenderer, status, width / 2, LIST_TOP, 0xC0C0C0);
            }
            return;
        }
        drawCenteredString(fontRenderer, status != null ? status : I18n.format("screen.stashradar.storage.summary",
                StashRadarStock.number(shown.total()), shown.size(), shown.containers, shown.range), width / 2, 81, status != null ? 0xFFE08A : 0xC0C0C0);
        if (shown.slots > 0) {
            // How full the containers are, as a bar.
            int percent = shown.percent();
            int color = percent < 10 ? 0xFFE0703A : percent < 25 ? 0xFFE0C03A : 0xFF4FBF5F;
            String room = I18n.format("screen.stashradar.storage.room", StashRadarStock.number(shown.free), StashRadarStock.number(shown.slots));
            int bar = Math.max(20, LIST_WIDTH - fontRenderer.getStringWidth(room) - 6);
            drawRect(left, 94, left + bar, 99, 0xFF202020);
            drawRect(left, 94, left + (int) ((long) bar * (shown.slots - shown.free) / shown.slots), 99, color);
            drawString(fontRenderer, room, left + LIST_WIDTH - fontRenderer.getStringWidth(room), 92, 0xA0A0A0);
        }
        if (rows.isEmpty()) {
            drawCenteredString(fontRenderer, I18n.format(shown.size() == 0 ? "screen.stashradar.storage.empty" : "screen.stashradar.storage.none"), width / 2, LIST_TOP + 8, 0x808080);
            return;
        }
        int visible = visibleRows();
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            Kind k = rows.get(scroll + i);
            int y = LIST_TOP + i * ROW_HEIGHT;
            boolean hover = mouseX >= left && mouseX < left + LIST_WIDTH && mouseY >= y && mouseY < y + ROW_HEIGHT;
            drawRect(left, y, left + LIST_WIDTH, y + ROW_HEIGHT - 1, hover ? 0x8040A060 : (i % 2 == 0 ? 0x40000000 : 0x20000000));
            ItemStack icon = icon(k.id);
            RenderHelper.enableGUIStandardItemLighting();
            itemRender.renderItemAndEffectIntoGUI(icon.isEmpty() ? new ItemStack(Items.PAPER) : icon, left + 2, y + 1);
            RenderHelper.disableStandardItemLighting();
            String places = I18n.format(k.places == 1 ? "screen.stashradar.storage.place" : "screen.stashradar.storage.places", k.places);
            String count = StashRadarStock.number(k.count);
            drawString(fontRenderer, places, left + LIST_WIDTH - 4 - fontRenderer.getStringWidth(places), y + 6, 0x808080);
            int countEnd = left + LIST_WIDTH - 66;
            drawString(fontRenderer, count, countEnd - fontRenderer.getStringWidth(count), y + 6, 0xFFE08A);
            boolean listed = listed(k);
            drawString(fontRenderer, cut((listed ? "+ " : "") + k.name, countEnd - fontRenderer.getStringWidth(count) - left - 28), left + 22, y + 6, listed ? 0x80FF80 : 0xFFFFFF);
        }
        frames++;
        if (rows.size() > visible) {
            drawCenteredString(fontRenderer, (scroll + 1) + "-" + Math.min(rows.size(), scroll + visible) + " / " + rows.size(), width / 2, LIST_TOP + visible * ROW_HEIGHT + 3, 0x808080);
        }
    }

    private String cut(String s, int max) {
        return fontRenderer.getStringWidth(s) <= max ? s : fontRenderer.trimStringToWidth(s, Math.max(0, max - fontRenderer.getStringWidth("..."))) + "...";
    }

    private static boolean listed(Kind k) {
        String query = ContainerSearch112.query(k);
        return SearchScreen112.listed(query.startsWith("name ") ? query.substring(5) : query);
    }

    // ---- clicking ----

    private boolean click(int mouseX, int mouseY, int button, boolean shift) {
        int left = left();
        if (button != 0 && button != 1 || mouseX < left || mouseX >= left + LIST_WIDTH || mouseY < LIST_TOP) {
            return false;
        }
        int row = (mouseY - LIST_TOP) / ROW_HEIGHT;
        if (row >= visibleRows() || scroll + row >= rows.size()) {
            return false;
        }
        if (shift || button == 1) {
            SearchScreen112.toggleBasket(ContainerSearch112.query(rows.get(scroll + row)));
        } else {
            pick(rows.get(scroll + row));
        }
        return true;
    }

    private void pick(Kind k) {
        Minecraft game = mc;
        int range = shown.range;
        game.displayGuiScreen(null);
        StashRadarClient112.search(game, ContainerSearch112.query(k), range);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (!click(mouseX, mouseY, button, isShiftKeyDown())) {
            super.mouseClicked(mouseX, mouseY, button);
            box.mouseClicked(mouseX, mouseY, button);
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll = Math.max(0, Math.min(Math.max(0, rows.size() - visibleRows()), scroll + (wheel > 0 ? -1 : 1)));
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            if (!rows.isEmpty() && !box.getText().trim().isEmpty()) {
                pick(rows.get(0));
            }
        } else if (box.textboxKeyTyped(typedChar, keyCode)) {
            scroll = 0;
            refresh();
        } else {
            super.keyTyped(typedChar, keyCode);
        }
    }

    // ---- for the client test ----

    static StashRadarStock stock() {
        return READER.stock;
    }

    List<String> filter(String text) {
        box.setText(text);
        refresh();
        List<String> out = new ArrayList<>();
        for (Kind k : rows) {
            out.add(k.name);
        }
        return out;
    }

    void clickRow(int row, boolean shift) {
        click(left() + 40, LIST_TOP + row * ROW_HEIGHT + 5, 0, shift);
    }

    Sort pressSort() {
        sort = sort.next();
        sortButton.displayString = I18n.format("screen.stashradar.storage.sort." + sort.word);
        scroll = 0;
        refresh();
        return sort;
    }
}
