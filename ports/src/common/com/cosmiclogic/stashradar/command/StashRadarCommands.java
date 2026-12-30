package com.cosmiclogic.stashradar.command;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarGear;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.search.ContainerSearch;
import com.cosmiclogic.stashradar.search.Gear;
import com.cosmiclogic.stashradar.search.Highlighter;
import com.cosmiclogic.stashradar.search.Ids;
import com.cosmiclogic.stashradar.search.Players;
import com.cosmiclogic.stashradar.search.Pointed;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemPredicateArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
//#if MC >= 1.19
import net.minecraft.commands.CommandBuildContext;
//#endif

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Commands:
 * <ul>
 *   <li>{@code /find <item or #tag> [range]}: everyone (config permissionLevel), vanilla clients included</li>
 *   <li>{@code /find name <text> [range]}: items whose name contains the text (renamed boxes too)</li>
 *   <li>{@code /find all <item>, <amount> <item>, <#tag> ... [range]}: several at once (1.7.0, see ListSearch)</li>
 *   <li>{@code /find held [range]}, {@code /find look [range]}: more of what the player holds or looks at (1.8.0)</li>
 *   <li>{@code /find refill [range]}: what the hotbar is running low on, as a list search (1.8.0)</li>
 *   <li>{@code /find enchanted [enchantment] [level] [r<range>]}, {@code /find damaged [percent] [r<range>]} (1.12.0)</li>
 *   <li>{@code /find list [text] [by:name] [r<range>] [page]}: everything stored nearby (1.11.0, see StockList)</li>
 *   <li>{@code /find place [all | item] [range]}: where things belong (1.13.0, see Places)</li>
 *   <li>{@code /find next}, {@code /find stop}: from one result to the next (1.10.0, see Guide)</li>
 *   <li>{@code /find help}, {@code /stashradar help}</li>
 *   <li>{@code /find settings [reset | theme <name> | <setting> <value>]}: the player's own look (1.2.0)</li>
 *   <li>{@code /stashradar reload}: operators</li>
 *   <li>{@code /stashradar selftest}: server console only (used by CI)</li>
 * </ul>
 */
public final class StashRadarCommands {

    /** How many containers are listed by name and position in the chat answer. */
    static final int LISTED = 3;

    static final StashRadarRules.Cooldowns COOLDOWNS = new StashRadarRules.Cooldowns();

    private StashRadarCommands() {
    }

    //#if MC >= 1.19
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
    //#else
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
    //#endif
        dispatcher.register(Commands.literal("find")
                //#if MC >= 26.4
                // Fixed when the commands are built (server start or /reload); findItem and findName check the current value.
                .requires(Args.needs(StashRadar.config().permissionLevel))
                //#else
                .requires(src -> Text.op(src, StashRadar.config().permissionLevel))
                //#endif
                .executes(ctx -> help(ctx.getSource()))
                .then(Commands.literal("help").executes(ctx -> help(ctx.getSource())))
                .then(Commands.literal("settings")
                        .executes(ctx -> PlayerSettings.menu(ctx.getSource()))
                        .then(Commands.literal("reset").executes(ctx -> PlayerSettings.reset(ctx.getSource())))
                        .then(Commands.literal("theme")
                                .then(Commands.argument("name", Args.word())
                                        .suggests(Args.suggest(c -> PlayerSettings.themeIds()))
                                        .executes(ctx -> PlayerSettings.theme(ctx.getSource(), Args.text(ctx, "name")))))
                        .then(Commands.literal("sync")
                                .then(Commands.argument("look", Args.greedy())
                                        .executes(ctx -> PlayerSettings.sync(ctx.getSource(), Args.text(ctx, "look")))))
                        .then(Commands.argument("setting", Args.word())
                                .suggests(Args.suggest(c -> PlayerSettings.keys()))
                                .then(Commands.argument("value", Args.greedy())
                                        .suggests(Args.suggest(c -> PlayerSettings.values(Args.text(c, "setting"))))
                                        .executes(ctx -> PlayerSettings.set(ctx.getSource(),
                                                Args.text(ctx, "setting"), Args.text(ctx, "value"))))))
                .then(Commands.literal("name")
                        .then(Commands.argument("text", Args.quoted())
                                .executes(ctx -> findName(ctx, -1))
                                .then(Commands.argument("range", Args.number(1, 256))
                                        .executes(ctx -> findName(ctx, Args.number(ctx, "range"))))))
                .then(Commands.literal("enchanted")
                        .executes(ctx -> findGear(ctx.getSource(), "enchanted"))
                        .then(Commands.argument("enchantment", Args.greedy())
                                .suggests(Args.suggest(c -> StashRadarGear.known(Gear.MINECRAFT)))
                                .executes(ctx -> findGear(ctx.getSource(), "enchanted " + Args.text(ctx, "enchantment")))))
                .then(Commands.literal("damaged")
                        .executes(ctx -> findGear(ctx.getSource(), "damaged"))
                        .then(Commands.argument("percent", Args.greedy())
                                .suggests(Args.suggest(c -> Arrays.asList("10%", "25%", "50%", "100%")))
                                .executes(ctx -> findGear(ctx.getSource(), "damaged " + Args.text(ctx, "percent")))))
                .then(Commands.literal("list")
                        .executes(ctx -> StockList.run(ctx.getSource(), ""))
                        .then(Commands.argument("what", Args.greedy())
                                .suggests(Args.suggest(c -> StockList.SUGGESTIONS))
                                .executes(ctx -> StockList.run(ctx.getSource(), Args.text(ctx, "what")))))
                .then(Commands.literal("place")
                        .executes(ctx -> Places.run(ctx.getSource(), ""))
                        .then(Commands.argument("what", Args.greedy())
                                .suggests(Args.suggest(c -> Places.SUGGESTIONS))
                                .executes(ctx -> Places.run(ctx.getSource(), Args.text(ctx, "what")))))
                .then(Commands.literal("next").executes(ctx -> Guide.next(ctx.getSource())))
                .then(Commands.literal("stop").executes(ctx -> Guide.stop(ctx.getSource())))
                .then(Commands.literal("held")
                        .executes(ctx -> findPointed(ctx.getSource(), false, -1))
                        .then(Commands.argument("range", Args.number(1, 256))
                                .executes(ctx -> findPointed(ctx.getSource(), false, Args.number(ctx, "range")))))
                .then(Commands.literal("look")
                        .executes(ctx -> findPointed(ctx.getSource(), true, -1))
                        .then(Commands.argument("range", Args.number(1, 256))
                                .executes(ctx -> findPointed(ctx.getSource(), true, Args.number(ctx, "range")))))
                .then(Commands.literal("refill")
                        .executes(ctx -> refill(ctx.getSource(), -1))
                        .then(Commands.argument("range", Args.number(1, 256))
                                .executes(ctx -> refill(ctx.getSource(), Args.number(ctx, "range")))))
                .then(Commands.literal("all")
                        .executes(ctx -> help(ctx.getSource()))
                        .then(Commands.argument("items", Args.greedy())
                                .executes(ctx -> ListSearch.run(ctx.getSource(), Args.text(ctx, "items")))))
                //#if MC >= 26.4
                .then(Commands.argument("item", ItemPredicateArgument.itemPredicate())
                //#elif MC >= 1.19
                .then(Commands.argument("item", ItemPredicateArgument.itemPredicate(context))
                //#else
                .then(Commands.argument("item", ItemPredicateArgument.itemPredicate())
                //#endif
                        .executes(ctx -> findItem(ctx, -1))
                        .then(Commands.argument("range", Args.number(1, 256))
                                .executes(ctx -> findItem(ctx, Args.number(ctx, "range"))))));

        dispatcher.register(Commands.literal("stashradar")
                .executes(ctx -> adminHelp(ctx.getSource()))
                .then(Commands.literal("help").executes(ctx -> adminHelp(ctx.getSource())))
                .then(Commands.literal("reload")
                        .requires(Args.needs(2))
                        .executes(ctx -> {
                            StashRadar.reloadConfig();
                            Text.ok(ctx.getSource(), Text.prefix().append(Text.of("Config reloaded.", ChatFormatting.GREEN)), true);
                            return 1;
                        }))
                .then(Commands.literal("selftest")
                        .requires(Args.needs(4))
                        .executes(ctx -> selftest(ctx.getSource()))));
    }

    /** Server console only (operators in the game don't get it). */
    private static int selftest(CommandSourceStack source) {
        if (source.getEntity() != null) {
            source.sendFailure(Text.prefix().append(Text.of("This runs from the server console only.", ChatFormatting.GRAY)));
            return 0;
        }
        return SelfTest.run(source.getServer());
    }

    // ---------------------------------------------------------------- help

    static int help(CommandSourceStack source) {
        StashRadarConfig c = StashRadar.config();
        Text.ok(source, Text.prefix().append(Text.of("finds items in nearby chests, barrels and shulker boxes, and on the ground.", ChatFormatting.GRAY)), false);
        line(source, "/find <item> [range]", "e.g. /find diamond or /find diamond 32");
        line(source, "/find #<tag> [range]", "a group of items, e.g. /find #logs");
        line(source, "/find name <text> [range]", "names contain the text, e.g. /find name sword or a renamed box");
        line(source, "/find all <list> [range]", "several at once, e.g. /find all diamond, 64 oak planks, #logs");
        line(source, "/find held [range]", "more of the item in your hand (or what you look at)");
        line(source, "/find look [range]", "the block, item frame or dropped item you look at");
        line(source, "/find refill [range]", "whatever your hotbar is running low on");
        line(source, "/find enchanted [name] [level]", "gear and books, e.g. /find enchanted mending or /find enchanted sharpness 4");
        line(source, "/find damaged [percent]", "gear that needs repairing: less than 25% left, or as much as you say");
        line(source, "/find list [text]", "everything stored nearby and the free space, e.g. /find list or /find list wood");
        line(source, "/find place [item]", "where the item in your hand belongs: the container that has most of it and still has room");
        line(source, "/find place all", "the same for everything in your inventory (not the hotbar)");
        line(source, "/find next", "after a search: go to the next one, nearest first, with an arrow above your hotbar");
        line(source, "/find stop", "turn the highlight off");
        line(source, "/find settings", "your own colors, particles, sounds (click to change)");
        line(source, "Search screen", "press K (needs the mod on your game; change it in Controls)");
        line(source, "Point and search", "press K over an item in a chest, or sneak + K for the item in your hand (needs the mod)");
        line(source, "Storage screen", "everything stored nearby with icons: the Storage button in the search screen (needs the mod)");
        Text.ok(source, Text.of("Range " + c.range + " by default, up to " + Math.max(1, c.maxRange) + " blocks. "
                + (c.cooldownSeconds > 0 ? "Wait " + c.cooldownSeconds + "s between searches. " : "")
                + "Results glow for " + c.highlightSeconds + "s.", ChatFormatting.DARK_GRAY), false);
        return 1;
    }

    static int adminHelp(CommandSourceStack source) {
        Text.ok(source, Text.prefix().append(Text.of("server commands:", ChatFormatting.GRAY)), false);
        line(source, "/find help", "how players search");
        line(source, "/stashradar reload", "reload config/stashradar.json (operators)");
        line(source, "/stashradar help", "this list");
        return 1;
    }

    private static void line(CommandSourceStack source, String cmd, String what) {
        Text.ok(source, Text.of(" " + cmd, ChatFormatting.WHITE).append(Text.of("  " + what, ChatFormatting.GRAY)), false);
    }

    // ---------------------------------------------------------------- searching

    private static int findItem(CommandContext<CommandSourceStack> ctx, int requestedRange) throws CommandSyntaxException {
        Predicate<ItemStack> match = ItemPredicateArgument.getItemPredicate(ctx, "item");
        return find(ctx.getSource(), match, label(argText(ctx, "item")), requestedRange);
    }

    private static int findName(CommandContext<CommandSourceStack> ctx, int requestedRange) throws CommandSyntaxException {
        String text = Args.text(ctx, "text");
        return find(ctx.getSource(), ContainerSearch.named(text),
                Text.of("items named \"" + text + "\"", ChatFormatting.WHITE), requestedRange);
    }

    /** "/find enchanted sharpness 4 r32" and "/find damaged 50%" (1.12.0). */
    private static int findGear(CommandSourceStack source, String typed) throws CommandSyntaxException {
        StashRadarGear gear = StashRadarGear.parse(typed);
        // "/find enchanted book" means the item
        Item item = Ids.findItem(typed.replaceFirst("\\s+r?\\d{1,3}$", "").trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_'));
        if (item != null) {
            return find(source, ContainerSearch.of(item), Text.itemName(item).withStyle(ChatFormatting.WHITE), lastNumber(typed));
        }
        if (gear == null) {
            source.sendFailure(Text.prefix().append(Text.of("Type how much may be left, e.g. /find damaged 50%.", ChatFormatting.GRAY)));
            return 0;
        }
        return find(source, Gear.of(gear), Text.of(gear.title(), ChatFormatting.WHITE), gear.range, stack -> Gear.detail(gear, stack));
    }

    private static int lastNumber(String typed) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(".*\\sr?(\\d{1,3})").matcher(typed);
        return m.matches() ? Math.max(1, Math.min(256, Integer.parseInt(m.group(1)))) : -1;
    }

    /** "/find held" and "/find look" (1.8.0). */
    private static int findPointed(CommandSourceStack source, boolean lookOnly, int requestedRange) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ItemStack stack = lookOnly ? Pointed.looked(Players.level(player), player) : Pointed.held(Players.level(player), player);
        if (stack.isEmpty()) {
            source.sendFailure(Text.prefix().append(Text.of(lookOnly ? "Look at a block, an item frame or an item on the ground first."
                    : "Hold an item, or look at one, then try again.", ChatFormatting.GRAY)));
            return 0;
        }
        return find(source, Pointed.like(stack), Text.of(Pointed.name(stack), ChatFormatting.WHITE), requestedRange);
    }

    /** "/find refill" (1.8.0): a list search for the stacks in the hotbar that aren't full. */
    private static int refill(CommandSourceStack source, int requestedRange) throws CommandSyntaxException {
        String list = Pointed.refill(source.getPlayerOrException());
        if (list == null) {
            Text.ok(source, Text.prefix().append(Text.of("Nothing in your hotbar is running low.", ChatFormatting.GRAY)), false);
            return 0;
        }
        return ListSearch.run(source, list.substring(4) + (requestedRange > 0 ? (list.endsWith(",") ? " " : ", ") + requestedRange : ""));
    }

    /** The text the player typed for an argument ("#minecraft:logs", "diamond"). */
    static String argText(CommandContext<CommandSourceStack> ctx, String name) {
        for (ParsedCommandNode<CommandSourceStack> node : ctx.getNodes()) {
            if (node.getNode().getName().equals(name)) {
                return node.getRange().get(ctx.getInput());
            }
        }
        return name;
    }

    /** "diamond" shows as the item's name, "#minecraft:logs" as "#logs". */
    static MutableComponent label(String typed) {
        String t = typed.trim();
        if (t.startsWith("#")) {
            return Text.of(t.startsWith("#minecraft:") ? "#" + t.substring(11) : t, ChatFormatting.WHITE);
        }
        int cut = t.length();
        for (char c : new char[]{'[', '{'}) {
            int i = t.indexOf(c);
            if (i >= 0 && i < cut) {
                cut = i;
            }
        }
        Item item = Ids.findItem(t.substring(0, cut));
        return item != null ? Text.itemName(item).withStyle(ChatFormatting.WHITE) : Text.of(t, ChatFormatting.WHITE);
    }

    /** Permission and the wait between searches; tells the player when they have to wait. */
    static boolean maySearch(CommandSourceStack source, ServerPlayer player) {
        StashRadarConfig config = StashRadar.config();
        if (!Text.op(source, config.permissionLevel)) {
            source.sendFailure(Text.prefix().append(Text.of("You aren't allowed to search on this server.", ChatFormatting.GRAY)));
            return false;
        }
        if (!Text.op(source, 2)) {
            long left = COOLDOWNS.tryUse(player.getUUID(), System.currentTimeMillis(), Math.max(0, config.cooldownSeconds) * 1000L);
            if (left > 0) {
                source.sendFailure(Text.prefix().append(Text.of("Wait " + ((left + 999) / 1000) + "s before searching again.", ChatFormatting.GRAY)));
                return false;
            }
        }
        return true;
    }

    static ContainerSearch.Options options(StashRadarConfig config) {
        return new ContainerSearch.Options(config.containers, config.searchInsideItems, config.searchItemFrames, config.searchDroppedItems);
    }

    /** What the player already has: in their inventory, and in the ender chest if the server searches that. */
    static int carried(ServerPlayer player, Predicate<ItemStack> match, StashRadarConfig config) {
        //#if MC >= 1.17
        int n = ContainerSearch.count(player.getInventory(), match, config.searchInsideItems);
        //#else
        int n = ContainerSearch.count(player.inventory, match, config.searchInsideItems);
        //#endif
        return n + (config.searchEnderChest ? ContainerSearch.count(player.getEnderChestInventory(), match, config.searchInsideItems) : 0);
    }

    private static int find(CommandSourceStack source, Predicate<ItemStack> match, MutableComponent what, int requestedRange)
            throws CommandSyntaxException {
        return find(source, match, what, requestedRange, null);
    }

    /** What to say about the first item found in a container (1.12.0), or "". */
    static String detail(net.minecraft.server.level.ServerLevel level, ContainerSearch.Hit hit, Predicate<ItemStack> match, java.util.function.Function<ItemStack, String> detail, boolean insideItems) {
        ItemStack[] first = new ItemStack[1];
        ContainerSearch.countAt(level, hit.pos(), hit.blockId(), stack -> {
            boolean fits = match.test(stack);
            first[0] = fits && first[0] == null ? stack : first[0];
            return fits;
        }, insideItems);
        return first[0] == null ? "" : detail.apply(first[0]);
    }

    /** {@code detail} says more about an item that was found (its enchantments), or null. */
    private static int find(CommandSourceStack source, Predicate<ItemStack> match, MutableComponent what, int requestedRange,
                            java.util.function.Function<ItemStack, String> detail) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadarConfig config = StashRadar.config();
        if (!maySearch(source, player)) {
            return 0;
        }
        int range = StashRadarRules.range(requestedRange, config);
        StashRadarSettings.Look look = StashRadarSettings.effective(config, StashRadar.players().get(player.getUUID()));
        int accent = look.chat;

        //#if MC >= 1.17
        Vec3 eye = player.getEyePosition();
        //#else
        Vec3 eye = player.getEyePosition(1.0f);
        //#endif
        List<ContainerSearch.Hit> hits = ContainerSearch.search(Players.level(player), eye, match, range, options(config));
        int ender = config.searchEnderChest ? ContainerSearch.count(player.getEnderChestInventory(), match, config.searchInsideItems) : 0;

        if (StashRadarRules.rangeWasLimited(requestedRange, config)) {
            Text.ok(source, Text.prefix(accent).append(Text.of("This server searches at most " + range + " blocks, so that's what I used.", ChatFormatting.GRAY)), false);
        }

        if (hits.isEmpty()) {
            Highlighter.stop(player);
            Guide.forget(player);
            sendHud(source, player, what, 0, Collections.<ContainerSearch.Hit>emptyList(), eye, 0);
            sound(player, look, false);
            if (!look.chatResults) {
                return 0;
            }
            MutableComponent msg = Text.prefix(accent)
                    .append(Text.of("No ", ChatFormatting.GRAY))
                    .append(what.copy())
                    .append(Text.of(" in containers" + (config.searchDroppedItems ? " or on the ground" : "") + " within " + range + " blocks.", ChatFormatting.GRAY));
            if (range < Math.max(1, config.maxRange)) {
                msg.append(Text.of(" Try a bigger range (up to " + config.maxRange + ").", ChatFormatting.DARK_GRAY));
            }
            Text.ok(source, msg, false);
            if (ender > 0) {
                Text.ok(source, Text.of(" You have " + ender + " in your ender chest.", ChatFormatting.LIGHT_PURPLE), false);
            }
            return 0;
        }

        int total = 0;
        for (ContainerSearch.Hit hit : hits) {
            total += hit.count();
        }
        ContainerSearch.Hit nearest = hits.get(0);
        List<BlockPos> shown = new ArrayList<>();
        for (ContainerSearch.Hit hit : hits) {
            if (shown.size() >= Math.max(1, config.maxHighlights)) {
                break;
            }
            shown.add(hit.pos());
        }
        Highlighter.Plan plan = new Highlighter.Plan(look, config.maxParticlesPerUpdate, config.updateMillis);
        Highlighter.show(player, shown, Math.max(1, look.seconds), plan);
        Guide.remember(player, what.getString(), hits, match);
        sendHud(source, player, what, total, hits, eye, look.seconds);
        sound(player, look, true);
        if (!look.chatResults) {
            return hits.size();
        }
        MutableComponent msg = Text.prefix(accent)
                .append(Text.of("Found ", accent))
                .append(Text.of(total + " ", ChatFormatting.WHITE))
                .append(what.copy())
                .append(Text.of(" in ", accent))
                .append(Text.of(StashRadarRules.places(hits.size() - ContainerSearch.onGround(hits), ContainerSearch.onGround(hits)), ChatFormatting.WHITE))
                .append(Text.of(". ", accent))
                .append(Text.of("Nearest: ", accent))
                .append(Text.of(Math.round(nearest.distance()) + " blocks " + ContainerSearch.direction(eye, nearest.pos()), ChatFormatting.WHITE));
        Text.ok(source, msg, false);
        for (int i = 0; i < Math.min(LISTED, hits.size()); i++) {
            ContainerSearch.Hit hit = hits.get(i);
            BlockPos p = hit.pos();
            Text.ok(source, Text.of(" " + hit.count() + " " + StashRadarRules.where(hit.blockId()), ChatFormatting.WHITE)
                    .append(Text.of(" at " + p.getX() + ", " + p.getY() + ", " + p.getZ()
                            + " (" + Math.round(hit.distance()) + " blocks " + ContainerSearch.direction(eye, p) + ")", ChatFormatting.GRAY)), false);
            String more = detail == null ? "" : detail(Players.level(player), hit, match, detail, config.searchInsideItems);
            if (!more.isEmpty()) {
                Text.ok(source, Text.of("   " + more, ChatFormatting.AQUA), false);
            }
        }
        if (hits.size() > LISTED) {
            Text.ok(source, Text.of(" ...and " + (hits.size() - LISTED) + " more, all outlined.", ChatFormatting.GRAY), false);
        }
        Text.ok(source, guideButton(hits.size()), false);
        if (ender > 0) {
            Text.ok(source, Text.of(" Also " + ender + " in your ender chest.", ChatFormatting.LIGHT_PURPLE), false);
        }
        return hits.size();
    }

    /** "[Take me there]" under the results (1.10.0). */
    static MutableComponent guideButton(int places) {
        return Text.of(" ", ChatFormatting.GRAY).append(Text.button(places == 1 ? "[Take me there]" : "[Take me from one to the next]", "/find next", ChatFormatting.AQUA));
    }

    /** Short sound for the searching player only (off unless they or the server turn it on). */
    static void sound(ServerPlayer player, StashRadarSettings.Look look, boolean found) {
        if (!look.sound || look.volume <= 0f) {
            return;
        }
        try {
            Sounds.ping(player, look.volume, found ? 1.6f : 0.6f);
        } catch (Throwable t) {
            StashRadar.LOG.debug("Stash Radar sound skipped: {}", t.toString());
        }
    }

    /** HUD data, only for players whose game has the mod (see PlayerSettings.sync). */
    static void sendHud(CommandSourceStack source, ServerPlayer player, MutableComponent what, int total,
                        List<ContainerSearch.Hit> hits, Vec3 eye, int seconds) {
        sendHud(source, player, what, total, hits, eye, seconds, "");
    }

    /** {@code list} is one part per entry of a list search (StashRadarLists.hud); older games ignore it. */
    static void sendHud(CommandSourceStack source, ServerPlayer player, MutableComponent what, int total,
                        List<ContainerSearch.Hit> hits, Vec3 eye, int seconds, String list) {
        if (!StashRadar.players().isModded(player.connection)) {
            return;
        }
        Text.ok(source, Text.data(hudData(what.getString(), total, hits, seconds, list)), false);
    }

    static String hudData(String what, int total, List<ContainerSearch.Hit> hits, int seconds, String list) {
        StringBuilder sb = new StringBuilder(PlayerSettings.HUD_KEY).append("v1|")
                .append(what.replace('|', '/')).append('|').append(total).append('|').append(seconds).append('|');
        for (int i = 0; i < Math.min(16, hits.size()); i++) {
            ContainerSearch.Hit h = hits.get(i);
            BlockPos p = h.pos();
            if (i > 0) {
                sb.append(';');
            }
            sb.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ()).append(',').append(h.count());
        }
        if (!list.isEmpty()) {
            sb.append('|').append(list);
        }
        return sb.toString();
    }
}
