package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarStock;
import com.cosmiclogic.stashradar.StashRadarStock.Kind;
import com.cosmiclogic.stashradar.StashRadarStock.Sort;
import com.cosmiclogic.stashradar.search.Ids;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
//#if MC >= 26.1
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 1.20
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
//#if MC >= 1.21.9
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Storage screen (1.11.0): everything stored nearby, like one big chest you can look through. The server reads the
 * containers ("/find list") and sends the list; a click searches for that item and lights up where it is.
 */
public class StockScreen extends Screen {

    private static final int ROW_HEIGHT = 20;
    private static final int LIST_WIDTH = 260;
    private static final int LIST_TOP = 104;
    /** No answer after this long: the server's version is older. */
    private static final long PATIENCE = 6000;

    private static final StashRadarStock.Reader READER = new StashRadarStock.Reader();
    /** When the server was asked, 0 = it has answered. */
    private static long asked;
    /** When to ask again because the server said to wait, 0 = not. */
    private static long again;
    /** The range that was asked for. */
    private static int askedRange;
    /** Kept between openings. */
    private static Sort sort = Sort.COUNT;
    private static Map<String, ItemStack> icons;
    /** Answers that were read (client test). */
    static volatile int answers;
    /** Frames drawn with at least one row (client test). */
    static volatile int frames;

    private EditBox box;
    private Button rangeButton;
    private Button sortButton;
    private boolean available = true;
    private StashRadarStock shown;
    private List<Kind> rows = new ArrayList<>();
    private int scroll;

    public StockScreen() {
        super(SearchScreen.tr("screen.stashradar.storage.title"));
    }

    @Override
    protected void init() {
        String typed = box == null ? "" : box.getValue();
        int left = left();
        box = new EditBox(font, left, 32, LIST_WIDTH - 84, 20, SearchScreen.tr("screen.stashradar.storage.filter"));
        //#if MC >= 1.19.4
        box.setHint(SearchScreen.tr("screen.stashradar.storage.filter").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        //#endif
        box.setMaxLength(60);
        box.setValue(typed);
        box.setResponder(text -> {
            scroll = 0;
            refresh();
        });
        rangeButton = SearchScreen.button(left + LIST_WIDTH - 80, 32, 80, 20, rangeLabel(), this::cycleRange, "screen.stashradar.range.tip");
        sortButton = SearchScreen.button(left, 56, 128, 20, sortLabel(), this::cycleSort, "screen.stashradar.storage.sort.tip");
        Button reload = SearchScreen.button(left + 132, 56, 62, 20, SearchScreen.tr("screen.stashradar.storage.reload"), this::ask, "screen.stashradar.storage.reload.tip");
        Button search = SearchScreen.button(left + 198, 56, 62, 20, SearchScreen.tr("screen.stashradar.storage.search"),
                () -> StashRadarClient.open(minecraft, new SearchScreen()), "screen.stashradar.storage.search.tip");
        //#if MC >= 1.17
        addRenderableWidget(box);
        addRenderableWidget(rangeButton);
        addRenderableWidget(sortButton);
        addRenderableWidget(reload);
        addRenderableWidget(search);
        //#else
        addButton(box);
        addButton(rangeButton);
        addButton(sortButton);
        addButton(reload);
        addButton(search);
        //#endif
        setInitialFocus(box);
        available = StashRadarClient.serverHasStock(minecraft);
        if (shown == null) {
            ask();
        }
        refresh();
    }

    private int left() {
        return (width - LIST_WIDTH) / 2;
    }

    private Component rangeLabel() {
        return SearchScreen.tr("screen.stashradar.range", SearchScreen.range());
    }

    private Component sortLabel() {
        return SearchScreen.tr("screen.stashradar.storage.sort." + sort.word);
    }

    // ---- asking the server ----

    private void ask() {
        if (available && again == 0 && (asked == 0 || System.currentTimeMillis() - asked > PATIENCE)) {
            send();
        }
    }

    private void send() {
        askedRange = SearchScreen.range();
        asked = System.currentTimeMillis();
        again = 0;
        StashRadarClient.send(minecraft, "find list data: r" + askedRange);
    }

    /** The server's answer, taken out of the chat by {@link Hud#accept}. */
    static void accept(String data) {
        try {
            if (READER.accept(data, StockScreen::name, System.currentTimeMillis())) {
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
    public void tick() {
        super.tick();
        long now = System.currentTimeMillis();
        if (again > 0 && now >= again || asked == 0 && again == 0 && READER.stock != null && askedRange != SearchScreen.range()) {
            send();   // the wait is over, or the range was changed meanwhile
        }
        if (READER.stock != shown) {
            refresh();
        }
    }

    private void refresh() {
        shown = READER.stock;
        rows = shown == null ? new ArrayList<Kind>() : shown.list(box.getValue(), sort);
        scroll = Math.max(0, Math.min(scroll, rows.size() - visibleRows()));
    }

    private void cycleRange() {
        SearchScreen.nextRange();
        rangeButton.setMessage(rangeLabel());
        ask();
    }

    private void cycleSort() {
        sort = sort.next();
        sortButton.setMessage(sortLabel());
        scroll = 0;
        refresh();
    }

    // ---- items ----

    private static Map<String, ItemStack> icons() {
        if (icons == null) {
            icons = new HashMap<>();
            for (Item item : Ids.allItems()) {
                icons.put(Ids.item(item), new ItemStack(item));
            }
        }
        return icons;
    }

    private static String name(String id) {
        ItemStack stack = icons().get(id);
        return stack == null ? StashRadarRules.pretty(id) : stack.getHoverName().getString();
    }

    // ---- drawing ----

    private int visibleRows() {
        return Math.max(1, (height - LIST_TOP - 28) / ROW_HEIGHT);
    }

    /** What to say instead of (or above) the list. */
    private Component status() {
        long now = System.currentTimeMillis();
        if (!available) {
            return SearchScreen.tr(StashRadarClient.serverHasFind(minecraft) ? "screen.stashradar.storage.old" : "screen.stashradar.unavailable");
        }
        if (again > 0) {
            return SearchScreen.tr("screen.stashradar.storage.wait", Math.max(1, (again - now + 999) / 1000));
        }
        if (asked > 0) {
            return SearchScreen.tr(now - asked > PATIENCE ? "screen.stashradar.storage.old" : "screen.stashradar.storage.asking");
        }
        return null;
    }

    @Override
    //#if MC >= 26.4
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int mouseX = g.mouseX(), mouseY = g.mouseY();
    //#elif MC >= 26.1
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    //#elif MC >= 1.20
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        //#if MC < 1.20.2
        renderBackground(g);
        //#endif
        super.render(g, mouseX, mouseY, partialTick);
    //#else
    public void render(PoseStack g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    //#endif
        paint(new Draw(g), mouseX, mouseY);
    }

    private void paint(Draw d, int mouseX, int mouseY) {
        int left = left();
        centered(d, title.getString(), 14, 0xFFFFFF);
        centered(d, SearchScreen.basketSize() == 0 ? SearchScreen.tr("screen.stashradar.storage.footer").getString()
                : SearchScreen.tr("screen.stashradar.storage.basket", SearchScreen.basketSize()).getString(), height - 14, 0x808080);
        Component status = status();
        if (shown == null || shown.range == 0) {
            if (status != null) {
                centered(d, status.getString(), LIST_TOP, 0xC0C0C0);
            }
            return;
        }
        String line = SearchScreen.tr("screen.stashradar.storage.summary", StashRadarStock.number(shown.total()), shown.size(), shown.containers, shown.range).getString();
        centered(d, status != null ? status.getString() : line, 81, status != null ? 0xFFE08A : 0xC0C0C0);
        if (shown.slots > 0) {
            // How full the containers are, as a bar.
            int percent = shown.percent();
            int color = percent < 10 ? 0xFFE0703A : percent < 25 ? 0xFFE0C03A : 0xFF4FBF5F;
            String room = SearchScreen.tr("screen.stashradar.storage.room", StashRadarStock.number(shown.free), StashRadarStock.number(shown.slots)).getString();
            int bar = Math.max(20, LIST_WIDTH - d.width(room) - 6);
            d.fill(left, 94, left + bar, 99, 0xFF202020);
            d.fill(left, 94, left + (int) ((long) bar * (shown.slots - shown.free) / shown.slots), 99, color);
            d.text(room, left + LIST_WIDTH - d.width(room), 92, 0xA0A0A0, true);
        }
        if (rows.isEmpty()) {
            centered(d, SearchScreen.tr(shown.size() == 0 ? "screen.stashradar.storage.empty" : "screen.stashradar.storage.none").getString(), LIST_TOP + 8, 0x808080);
            return;
        }
        int visible = visibleRows();
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            Kind k = rows.get(scroll + i);
            int y = LIST_TOP + i * ROW_HEIGHT;
            boolean hover = mouseX >= left && mouseX < left + LIST_WIDTH && mouseY >= y && mouseY < y + ROW_HEIGHT;
            d.fill(left, y, left + LIST_WIDTH, y + ROW_HEIGHT - 1, hover ? 0x8040A060 : (i % 2 == 0 ? 0x40000000 : 0x20000000));
            ItemStack icon = icons().get(k.id);
            d.item(icon == null ? new ItemStack(Items.PAPER) : icon, left + 2, y + 1);
            String places = SearchScreen.tr(k.places == 1 ? "screen.stashradar.storage.place" : "screen.stashradar.storage.places", k.places).getString();
            String count = StashRadarStock.number(k.count);
            d.text(places, left + LIST_WIDTH - 4 - d.width(places), y + 6, 0x808080, true);
            int countEnd = left + LIST_WIDTH - 66;
            d.text(count, countEnd - d.width(count), y + 6, 0xFFE08A, true);
            boolean listed = SearchScreen.listed(k.id);
            d.text(cut(d, (listed ? "+ " : "") + k.name, countEnd - d.width(count) - left - 28), left + 22, y + 6, listed ? 0x80FF80 : 0xFFFFFF, true);
        }
        frames++;
        if (rows.size() > visible) {
            centered(d, (scroll + 1) + "-" + Math.min(rows.size(), scroll + visible) + " / " + rows.size(), LIST_TOP + visible * ROW_HEIGHT + 3, 0x808080);
        }
    }

    private void centered(Draw d, String s, int y, int rgb) {
        d.text(s, (width - d.width(s)) / 2, y, rgb, true);
    }

    private static String cut(Draw d, String s, int max) {
        return d.width(s) <= max ? s : d.font().plainSubstrByWidth(s, Math.max(0, max - d.width("..."))) + "...";
    }

    // ---- clicking ----

    boolean click(double mouseX, double mouseY, int button, boolean shift) {
        int left = left();
        if (button != 0 && button != 1 || mouseX < left || mouseX >= left + LIST_WIDTH || mouseY < LIST_TOP) {
            return false;
        }
        int row = (int) ((mouseY - LIST_TOP) / ROW_HEIGHT);
        if (row >= visibleRows() || scroll + row >= rows.size()) {
            return false;
        }
        Kind k = rows.get(scroll + row);
        if (shift || button == 1) {
            if (StashRadarClient.serverHasLists(minecraft)) {
                SearchScreen.toggleBasket(k.id, 0);
            }
        } else {
            pick(k);
        }
        return true;
    }

    private void pick(Kind k) {
        StashRadarClient.search(minecraft, k.id, shown.range);
        onClose();
    }

    //#if MC >= 1.21.9
    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return click(e.x(), e.y(), e.button(), e.hasShiftDown()) || super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        return enter(e.key()) || super.keyPressed(e);
    }
    //#else
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return click(mouseX, mouseY, button, hasShiftDown()) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return enter(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
    }
    //#endif

    /** Enter finds the first one. */
    private boolean enter(int keyCode) {
        if (!SearchScreen.isEnter(keyCode)) {
            return false;
        }
        if (!rows.isEmpty() && !box.getValue().trim().isEmpty()) {
            pick(rows.get(0));
        }
        return true;
    }

    @Override
    //#if MC >= 1.20.2
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
    //#else
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
    //#endif
        scroll = Math.max(0, Math.min(Math.max(0, rows.size() - visibleRows()), scroll - (int) Math.signum(scrollY) * 3));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- for the client test ----

    static StashRadarStock stock() {
        return READER.stock;
    }

    /** Types into the filter; returns the names that are left. */
    List<String> filter(String text) {
        box.setValue(text);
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
        cycleSort();
        return sort;
    }
}
