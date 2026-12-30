package com.cosmiclogic.stashradar.client;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarGear;
import com.cosmiclogic.stashradar.StashRadarLists;
import com.cosmiclogic.stashradar.search.Gear;
import com.cosmiclogic.stashradar.search.Ids;
import net.minecraft.ChatFormatting;
//#if MC >= 26.1
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 1.20
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiComponent;
//#endif
//#if MC < 1.19
import net.minecraft.network.chat.TranslatableComponent;
//#endif
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
//#if MC >= 1.21.9
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The search screen: type part of an item name, pick it from the suggestions (with icons), and the
 * server is asked via /find. The server does the real search, so this screen can't be used to cheat.
 * Shift+click (or right-click a suggestion) puts items on a list that is searched in one go (1.7.0); "64 diamond" asks for an amount.
 * With an empty box it lists favorites (the star pins a search, 1.4.0) and recent searches; the button under the box searches item names (or a #tag).
 */
public class SearchScreen extends Screen {

    private static final int ROW_HEIGHT = 20;
    private static final int LIST_WIDTH = 260;
    /** The clickable star at the right end of a row. */
    private static final int STAR_WIDTH = 16;
    private static final int[] RANGES = {8, 16, 24, 32, 48, 64};

    /** Remembered between openings. */
    private static String lastQuery = "";
    private static int lastRange = -1;

    /** One row: an item to search for, or a recent search. {@code query} is what follows "/find ". */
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

    /** The list being put together: "diamond", "64 oak_planks", "#logs". Kept until it's cleared. */
    private static final List<String> basket = new ArrayList<>();
    private Button listButton;
    private Button clearButton;
    /** The number typed in front of the item ("64 dia"), or 0. */
    private int amount;

    private EditBox searchBox;
    private Button rangeButton;
    private Button textButton;
    private Button settingsButton;
    /** Everything stored nearby (1.11.0). */
    private Button storageButton;
    /** Shown while the box is empty (1.8.0). */
    private Button heldButton;
    private Button refillButton;
    /** False when the server has no /find for this player (no Stash Radar there, or not allowed). */
    private boolean available = true;
    /** True while the list shows recent searches (the box is empty). */
    private boolean showingRecent;
    private final List<Entry> results = new ArrayList<>();
    private int scroll;
    private int range;

    public SearchScreen() {
        super(tr("screen.stashradar.title"));
    }

    @Override
    protected void init() {
        if (allItems == null) {
            allItems = new ArrayList<>();
            for (Item item : Ids.allItems()) {
                if (item == Items.AIR) {
                    continue;
                }
                ItemStack stack = new ItemStack(item);
                allItems.add(new Entry(stack, stack.getHoverName().getString(), Ids.item(item), Ids.item(item)));
            }
        }
        if (lastRange < 0) {
            lastRange = StashRadar.config().range;
        }
        range = lastRange;

        int left = (width - LIST_WIDTH) / 2;
        searchBox = new EditBox(font, left, 32, LIST_WIDTH - 84, 20, tr("screen.stashradar.search"));
        //#if MC >= 1.19.4
        searchBox.setHint(tr("screen.stashradar.hint").withStyle(ChatFormatting.DARK_GRAY));
        //#endif
        searchBox.setMaxLength(200);
        searchBox.setValue(lastQuery);
        searchBox.setResponder(text -> refresh());
        available = StashRadarClient.serverHasFind(minecraft);
        rangeButton = button(left + LIST_WIDTH - 80, 32, 80, 20, rangeLabel(), this::cycleRange, "screen.stashradar.range.tip");
        textButton = button(left, 56, LIST_WIDTH, 20, Component.nullToEmpty(""), this::searchText, "screen.stashradar.text.tip");
        listButton = button(left, height - 42, LIST_WIDTH - 24, 20, Component.nullToEmpty(""), this::searchList, "screen.stashradar.list.tip");
        clearButton = button(left + LIST_WIDTH - 20, height - 42, 20, 20, Component.nullToEmpty("x"), this::clearList, "screen.stashradar.list.clear");
        heldButton = button(left, 56, LIST_WIDTH / 2 - 2, 20, tr("screen.stashradar.held"), this::searchHeld, "screen.stashradar.held.tip");
        refillButton = button(left + LIST_WIDTH / 2 + 2, 56, LIST_WIDTH / 2 - 2, 20, tr("screen.stashradar.refill"), this::searchRefill, "screen.stashradar.refill.tip");
        storageButton = button(6, 6, 58, 20, tr("screen.stashradar.storage"),
                () -> StashRadarClient.open(minecraft, new StockScreen()), "screen.stashradar.storage.tip");
        settingsButton = button(width - 64, 6, 58, 20, tr("screen.stashradar.settings"),
                () -> StashRadarClient.open(minecraft, new ConfigScreen(this)), "screen.stashradar.settings.tip");
        //#if MC >= 1.17
        addRenderableWidget(searchBox);
        addRenderableWidget(rangeButton);
        addRenderableWidget(textButton);
        addRenderableWidget(settingsButton);
        addRenderableWidget(storageButton);
        addRenderableWidget(listButton);
        addRenderableWidget(clearButton);
        addRenderableWidget(heldButton);
        addRenderableWidget(refillButton);
        //#else
        addButton(searchBox);
        addButton(rangeButton);
        addButton(textButton);
        addButton(settingsButton);
        addButton(storageButton);
        addButton(listButton);
        addButton(clearButton);
        addButton(heldButton);
        addButton(refillButton);
        //#endif
        setInitialFocus(searchBox);
        refresh();
    }

    /** A button with a hover tooltip (1.19.3+; older versions show the footer line instead). */
    static Button button(int x, int y, int w, int h, Component label, Runnable action, String tooltipKey) {
        //#if MC >= 1.19.3
        Button b = Button.builder(label, btn -> action.run()).bounds(x, y, w, h).build();
        if (tooltipKey != null) {
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr(tooltipKey)));
        }
        return b;
        //#else
        return new Button(x, y, w, h, label, btn -> action.run());
        //#endif
    }

    private Component rangeLabel() {
        return tr("screen.stashradar.range", range);
    }

    static net.minecraft.network.chat.MutableComponent tr(String key, Object... args) {
        //#if MC >= 1.19
        return Component.translatable(key, args);
        //#else
        return new TranslatableComponent(key, args);
        //#endif
    }

    /** The next bigger range, or the smallest after the biggest. */
    static int nextRange() {
        int next = RANGES[0];
        for (int r : RANGES) {
            if (r > range()) {
                next = r;
                break;
            }
        }
        lastRange = next;
        return next;
    }

    private void cycleRange() {
        range = nextRange();
        rangeButton.setMessage(rangeLabel());
    }

    private void refresh() {
        amount = StashRadarLists.amount(searchBox.getValue());
        String q = StashRadarLists.withoutAmount(searchBox.getValue().trim()).toLowerCase(Locale.ROOT);
        lastQuery = searchBox.getValue();
        results.clear();
        scroll = 0;
        String typed = searchBox.getValue().trim();
        boolean byText = !typed.isEmpty() && !typed.contains("\"");
        show(textButton, byText);
        show(heldButton, typed.isEmpty() && available);
        show(refillButton, typed.isEmpty() && available);
        refreshList();
        textButton.setMessage(typedList() ? tr("screen.stashradar.list.typed")
                : typed.startsWith("#") ? tr("screen.stashradar.tag", typed)
                : tr("screen.stashradar.text", typed));
        showingRecent = q.isEmpty();
        if (q.isEmpty()) {
            // Favorites first, then the recent searches that aren't pinned.
            for (String query : StashRadarClient.favorites().list()) {
                results.add(recentEntry(query));
            }
            for (String query : StashRadarClient.recent()) {
                if (!StashRadarClient.favorites().has(query)) {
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
        // Items whose name starts like that come first, then enchantments, then the rest.
        if (StashRadarClient.serverHasGear(minecraft)) {
            for (StashRadarGear gear : StashRadarGear.suggest(q, Gear.MINECRAFT)) {
                results.add(gearEntry(gear));
            }
        }
        results.addAll(contains);
    }

    /** A recent search as a row: an item with its icon, a #tag, or a name search. */
    private static Entry recentEntry(String query) {
        if (query.startsWith("all ")) {
            return new Entry(new ItemStack(Items.CHEST), StashRadarLists.title(query), "list", query);
        }
        if (query.startsWith("#")) {
            return new Entry(new ItemStack(Items.CHEST), query, "tag", query);
        }
        if (query.startsWith("name ")) {
            String text = query.substring(5).replace("\"", "");
            return new Entry(new ItemStack(Items.NAME_TAG), "\"" + text + "\"", "name", query);
        }
        for (Entry e : allItems) {
            if (e.id.equals(query)) {
                return e;
            }
        }
        StashRadarGear gear = StashRadarGear.parse(query);
        if (gear != null) {
            return gearEntry(gear);
        }
        return new Entry(new ItemStack(Items.BARRIER), query, "?", query);
    }

    /** "Items with Mending" (1.12.0). */
    private static Entry gearEntry(StashRadarGear gear) {
        String title = gear.title();
        return new Entry(new ItemStack(gear.worn ? Items.ANVIL : Items.ENCHANTED_BOOK), Character.toUpperCase(title.charAt(0)) + title.substring(1),
                tr(gear.worn ? "screen.stashradar.worn" : "screen.stashradar.enchantment").getString(), gear.query());
    }

    private void searchText() {
        String typed = searchBox.getValue().trim();
        if (typed.isEmpty()) {
            return;
        }
        if (typedList()) {
            go("all " + typed);
        } else if (typed.startsWith("#")) {
            String tag = typed.substring(1).toLowerCase(Locale.ROOT).replace(' ', '_');
            go(tag.indexOf(':') >= 0 ? "#" + tag : "#minecraft:" + tag);
        } else {
            go("name \"" + typed.replace("\"", "") + "\"");
        }
    }

    // ---- the item in my hand, and the hotbar (1.8.0) ----

    /** The range picked in this screen (the keys use it too). */
    static int range() {
        return lastRange < 0 ? StashRadar.config().range : lastRange;
    }

    private void searchHeld() {
        if (StashRadarClient.findHeld(minecraft)) {
            onClose();
        } else {
            heldButton.setMessage(tr("screen.stashradar.held.none"));
        }
    }

    private void searchRefill() {
        if (StashRadarClient.findRefill(minecraft)) {
            onClose();
        } else {
            refillButton.setMessage(tr("screen.stashradar.refill.none"));
        }
    }

    // ---- the list (1.7.0) ----

    static void show(Button button, boolean visible) {
        //#if MC >= 26.4
        button.setVisible(visible);
        //#else
        button.visible = visible;
        //#endif
    }

    /** "diamond, 64 oak planks" typed in the box is a list too. */
    private boolean typedList() {
        return amount > 0 || searchBox.getValue().indexOf(',') >= 0;
    }

    private void refreshList() {
        show(listButton, !basket.isEmpty() && available);
        show(clearButton, !basket.isEmpty() && available);
        listButton.setMessage(Component.nullToEmpty(cut(tr("screen.stashradar.list.search", basket.size(),
                StashRadarLists.title(StashRadarLists.query(basket))).getString(), LIST_WIDTH - 34)));
    }

    private String cut(String s, int max) {
        return font.width(s) <= max ? s : font.plainSubstrByWidth(s, Math.max(0, max - font.width("..."))) + "...";
    }

    private void toggleListed(String query) {
        if (StashRadarClient.serverHasLists(minecraft)) {
            toggleBasket(query, amount);
            refreshList();
        }
    }

    /** Puts an item on the list or takes it off (the Storage screen does this too). */
    static boolean toggleBasket(String query, int amount) {
        return StashRadarLists.toggle(basket, query, amount);
    }

    static int basketSize() {
        return basket.size();
    }

    static boolean listed(String query) {
        String text = StashRadarLists.shorten(query);
        for (String entry : basket) {
            if (StashRadarLists.withoutAmount(entry).equals(text)) {
                return true;
            }
        }
        return false;
    }

    private void searchList() {
        if (!basket.isEmpty()) {
            go(StashRadarLists.query(basket));
        }
    }

    private void clearList() {
        basket.clear();
        refreshList();
        scroll = Math.max(0, Math.min(scroll, results.size() - visibleRows()));
    }

    private int listTop() {
        return showingRecent ? 90 : 82;   // the start list has a heading above it
    }

    private boolean textButtonShown() {
        //#if MC >= 26.4
        return textButton.isVisible();
        //#else
        return textButton.visible;
        //#endif
    }

    private int visibleRows() {
        return Math.max(1, (height - listTop() - (basket.isEmpty() ? 28 : 56)) / ROW_HEIGHT);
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
        int left = (width - LIST_WIDTH) / 2;
        centered(g, title, width / 2, 14, 0xFFFFFF);
        centered(g, tr("screen.stashradar.footer"), width / 2, height - 14, 0x808080);
        if (!available) {
            centered(g, tr("screen.stashradar.unavailable"), width / 2, listTop() - 2, 0xFF6060);
            return;
        }
        //#if MC < 1.19.4
        if (searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
            text(g, tr("screen.stashradar.hint").getString(), searchBox.x + 4, searchBox.y + 6, 0x555555);
        }
        //#endif

        if (results.isEmpty()) {
            Component msg = searchBox.getValue().trim().isEmpty()
                    ? tr("screen.stashradar.empty")
                    : tr("screen.stashradar.none");
            centered(g, msg, width / 2, listTop() + 8, 0x808080);
            return;
        }
        if (showingRecent) {
            text(g, tr(StashRadarClient.favorites().list().isEmpty() ? "screen.stashradar.recent" : "screen.stashradar.favorites").getString(), left + 2, listTop() - 11, 0xA0A0A0);
        }
        int rows = visibleRows();
        for (int i = 0; i < rows && scroll + i < results.size(); i++) {
            Entry e = results.get(scroll + i);
            int y = listTop() + i * ROW_HEIGHT;
            boolean hover = mouseX >= left && mouseX < left + LIST_WIDTH && mouseY >= y && mouseY < y + ROW_HEIGHT;
            rect(g, left, y, left + LIST_WIDTH, y + ROW_HEIGHT - 1, hover ? 0x8040A060 : (i % 2 == 0 ? 0x40000000 : 0x20000000));
            item(g, e.stack, left + 2, y + 1);
            boolean pinned = StashRadarClient.favorites().has(e.query);
            boolean onStar = hover && mouseX >= left + LIST_WIDTH - STAR_WIDTH;
            text(g, pinned ? "\u2605" : "\u2606", left + LIST_WIDTH - STAR_WIDTH + 3, y + 6, pinned || onStar ? 0xFFD75E : 0x707070);
            String id = onStar ? tr(pinned ? "screen.stashradar.favorite.unpin" : "screen.stashradar.favorite.pin").getString()
                    : showingRecent && pinned ? ""
                    : showingRecent ? tr("screen.stashradar.recent.remove").getString()
                    : e.id.startsWith("minecraft:") ? e.id.substring(10) : e.id;
            text(g, cut((listed(e.query) ? "+ " : "") + e.name, LIST_WIDTH - STAR_WIDTH - 30 - font.width(id)), left + 22, y + 6, listed(e.query) ? 0x80FF80 : 0xFFFFFF);
            text(g, id, left + LIST_WIDTH - STAR_WIDTH - 2 - font.width(id), y + 6, 0x707070);
        }
        if (results.size() > rows) {
            String more = (scroll + 1) + "-" + Math.min(results.size(), scroll + rows) + " / " + results.size();
            centered(g, Component.nullToEmpty(more), width / 2, listTop() + rows * ROW_HEIGHT + 4, 0x808080);
        }
    }

    // ---- drawing helpers: one render() body for every version ----
    //#if MC >= 26.1
    private void centered(GuiGraphicsExtractor g, Component c, int x, int y, int color) { g.centeredText(font, c, x, y, 0xFF000000 | color); }
    private void text(GuiGraphicsExtractor g, String s, int x, int y, int color) { g.text(font, s, x, y, 0xFF000000 | color, true); }
    private void rect(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) { g.fill(x0, y0, x1, y1, color); }
    private void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y) { g.item(stack, x, y); }
    //#elif MC >= 1.20
    // Text colours get a full alpha byte: 1.21.6+ treats a missing alpha as invisible.
    private void centered(GuiGraphics g, Component c, int x, int y, int color) { g.drawCenteredString(font, c, x, y, 0xFF000000 | color); }
    private void text(GuiGraphics g, String s, int x, int y, int color) { g.drawString(font, s, x, y, 0xFF000000 | color); }
    private void rect(GuiGraphics g, int x0, int y0, int x1, int y1, int color) { g.fill(x0, y0, x1, y1, color); }
    private void item(GuiGraphics g, ItemStack stack, int x, int y) { g.renderItem(stack, x, y); }
    //#else
    private void centered(PoseStack g, Component c, int x, int y, int color) { GuiComponent.drawCenteredString(g, font, c, x, y, color); }
    private void text(PoseStack g, String s, int x, int y, int color) { GuiComponent.drawString(g, font, s, x, y, color); }
    private void rect(PoseStack g, int x0, int y0, int x1, int y1, int color) { GuiComponent.fill(g, x0, y0, x1, y1, color); }
    private void item(PoseStack g, ItemStack stack, int x, int y) { itemRenderer.renderAndDecorateItem(stack, x, y); }
    //#endif

    /** Pins or unpins a search. In the start list it moves to the other group; search results stay where they are. */
    private void toggleFavorite(String query) {
        StashRadarClient.favorites().toggle(query);
        if (showingRecent) {
            int at = scroll;
            refresh();
            scroll = Math.max(0, Math.min(at, results.size() - visibleRows()));
        }
    }

    // ---- for the client test ----

    /** Empties the search box, so the favorites and recent searches show. */
    void showStart() {
        searchBox.setValue("");
        refresh();
    }

    /** Types this; what the first row searches for. */
    String firstFor(String typed) {
        searchBox.setValue(typed);
        refresh();
        return rowQuery(0);
    }

    /** What a row searches for, or null. */
    String rowQuery(int row) {
        return row < results.size() ? results.get(row).query : null;
    }

    /** Clicks a row's name or its star. */
    boolean clickRow(int row, boolean star) {
        return clickList((width - LIST_WIDTH) / 2.0 + (star ? LIST_WIDTH - STAR_WIDTH / 2.0 : 40), listTop() + row * ROW_HEIGHT + 5, 0, false);
    }

    /** Types something, then Shift+clicks the row of this item. Returns the list as it is now. */
    String shiftClick(String typed, String id) {
        searchBox.setValue(typed);
        refresh();
        for (int row = 0; row < results.size(); row++) {
            if (results.get(row).query.equals(id)) {
                scroll = row;
                clickList((width - LIST_WIDTH) / 2.0 + 40, listTop() + 5, 0, true);
                break;
            }
        }
        return StashRadarLists.query(basket);
    }

    void pressRefill() {
        searchRefill();
    }

    void pressList() {
        searchList();
    }

    void pressClear() {
        clearList();
    }

    /** @return true if the click picked an item */
    boolean clickList(double mouseX, double mouseY, int button, boolean shift) {
        int left = (width - LIST_WIDTH) / 2;
        if ((button == 0 || button == 1) && available && mouseX >= left && mouseX < left + LIST_WIDTH && mouseY >= listTop()) {
            int row = (int) ((mouseY - listTop()) / ROW_HEIGHT);
            if (row < visibleRows() && scroll + row < results.size()) {
                Entry e = results.get(scroll + row);
                if (button == 0 && mouseX >= left + LIST_WIDTH - STAR_WIDTH) {
                    toggleFavorite(e.query);
                } else if (shift || (button == 1 && !showingRecent)) {
                    toggleListed(e.query);
                } else if (button == 1) {
                    if (StashRadarClient.favorites().has(e.query)) {
                        toggleFavorite(e.query);
                    } else {
                        StashRadarClient.forgetRecent(e.query);   // right-click forgets a recent search
                        refresh();
                    }
                } else if (button == 0) {
                    pick(e);
                }
                return true;
            }
        }
        return false;
    }

    //#if MC >= 1.21.9
    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return clickList(e.x(), e.y(), e.button(), e.hasShiftDown()) || super.mouseClicked(e, doubleClick);
    }
    //#else
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return clickList(mouseX, mouseY, button, hasShiftDown()) || super.mouseClicked(mouseX, mouseY, button);
    }
    //#endif

    @Override
    //#if MC >= 1.20.2
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
    //#else
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
    //#endif
        int max = Math.max(0, results.size() - visibleRows());
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY) * 3));
        return true;
    }

    /** By name: 26.3 numbers keys differently, so 257 isn't Enter there. */
    static boolean isEnter(int keyCode) {
        return keyCode == com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.enter").getValue()
                || keyCode == com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.keypad.enter").getValue();
    }

    /** Enter picks the first match. */
    private boolean enter(int keyCode) {
        if (isEnter(keyCode)) {
            if (!results.isEmpty()) {
                pick(results.get(0));
            } else if (textButtonShown()) {
                searchText();
            }
            return true;
        }
        return false;
    }

    //#if MC >= 1.21.9
    @Override
    public boolean keyPressed(KeyEvent e) {
        return enter(e.key()) || super.keyPressed(e);
    }
    //#else
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return enter(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
    }
    //#endif

    private void pick(Entry entry) {
        go(amount > 0 && StashRadarClient.serverHasLists(minecraft) ? "all " + amount + " " + StashRadarLists.shorten(entry.query) + (entry.query.indexOf(' ') >= 0 ? "," : "") : entry.query);
    }

    private void go(String query) {
        if (!available) {
            return;
        }
        if (minecraft != null && minecraft.player != null) {
            StashRadarClient.search(minecraft, query, range);
        }
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
