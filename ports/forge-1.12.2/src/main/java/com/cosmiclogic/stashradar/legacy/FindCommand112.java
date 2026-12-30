package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarGear;
import com.cosmiclogic.stashradar.StashRadarLists;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarStock;
import net.minecraft.item.ItemStack;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextFormatting;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.Predicate;
import java.util.Collections;
import java.util.List;

/**
 * {@code /find <item> [range]}, {@code /find all <list> [range]} (1.7.0), {@code /find name <text> [range]}, {@code /find help}: everyone (config
 * permissionLevel), vanilla clients included. Item tags (#logs) need 1.13+, so 1.12.2 explains that.
 */
public class FindCommand112 extends CommandBase {

    static final StashRadarRules.Cooldowns COOLDOWNS = new StashRadarRules.Cooldowns();

    @Override
    public String getName() {
        return "find";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/find <item> [range] | /find all <list> [range] | /find name <text> [range] | /find held | /find look | /find refill | /find enchanted [name] [level] | /find damaged [percent] | /find list [text] | /find next | /find stop | /find help";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return StashRadar.config().permissionLevel;
    }

    @Override
    public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        int level = StashRadar.config().permissionLevel;
        // 1.12.2 refuses level-0 commands for non-ops unless we say yes ourselves.
        return level <= 0 || sender.canUseCommand(level, getName());
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 1 || args[0].equalsIgnoreCase("help")) {
            help(sender);
            return;
        }
        if (args[0].equalsIgnoreCase("settings")) {
            Settings112.run(sender, Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (args[0].equalsIgnoreCase("all")) {
            if (args.length < 2) {
                help(sender);
            } else {
                list(getCommandSenderAsPlayer(sender), String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
            return;
        }
        if (args[0].equalsIgnoreCase("list")) {
            stock(getCommandSenderAsPlayer(sender), String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            return;
        }
        if (args[0].equalsIgnoreCase("place")) {
            Places112.run(getCommandSenderAsPlayer(sender), String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            return;
        }
        if (args[0].equalsIgnoreCase("next")) {
            Guide112.next(getCommandSenderAsPlayer(sender));
            return;
        }
        if (args[0].equalsIgnoreCase("stop")) {
            Guide112.stop(getCommandSenderAsPlayer(sender));
            return;
        }
        if (args[0].startsWith("#")) {
            sender.sendMessage(Text112.prefix().appendSibling(Text112.of("Item tags need Minecraft 1.13 or newer. Try /find name <text>.", TextFormatting.GRAY)));
            return;
        }
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        if (args[0].equalsIgnoreCase("refill")) {
            String low = Pointed112.refill(player, true);
            if (low == null) {
                sender.sendMessage(Text112.prefix().appendSibling(Text112.of("Nothing in your hotbar is running low.", TextFormatting.GRAY)));
            } else {
                list(player, low.substring(4) + (args.length >= 2 ? (low.endsWith(",") ? " " : ", ") + parseInt(args[1], 1, 256) : ""));
            }
            return;
        }
        StashRadarConfig config = StashRadar.config();
        Predicate<ItemStack> match;
        String name;
        int requested = -1;
        StashRadarGear gear = Gear112.parse(String.join(" ", args));   // 1.12.0
        if (gear != null && args.length > 1 && isItem(String.join(" ", args).replaceFirst("\\s+r?\\d{1,3}$", ""))) {
            gear = null;   // "/find enchanted book 32"
        }
        if (gear != null) {
            requested = gear.range;
            match = Gear112.of(gear);
            name = gear.title();
        } else if (args[0].equalsIgnoreCase("damaged")) {
            sender.sendMessage(Text112.prefix().appendSibling(Text112.of("Type how much may be left, e.g. /find damaged 50%.", TextFormatting.GRAY)));
            return;
        } else if (args[0].equalsIgnoreCase("held") || args[0].equalsIgnoreCase("look")) {
            boolean lookOnly = args[0].equalsIgnoreCase("look");
            ItemStack stack = lookOnly ? Pointed112.looked(player.world, player) : Pointed112.held(player);
            if (stack.isEmpty()) {
                sender.sendMessage(Text112.prefix().appendSibling(Text112.of(lookOnly ? "Look at a block, an item frame or an item on the ground first."
                        : "Hold an item, or look at one, then try again.", TextFormatting.GRAY)));
                return;
            }
            requested = args.length >= 2 ? parseInt(args[1], 1, 256) : -1;
            match = Pointed112.like(stack);
            name = Pointed112.name(stack);
        } else if (args[0].equalsIgnoreCase("name") && args.length >= 2) {
            int end = args.length;
            if (args.length >= 3 && args[args.length - 1].matches("\\d+")) {
                requested = parseInt(args[args.length - 1], 1, 256);
                end--;
            }
            String text = String.join(" ", Arrays.copyOfRange(args, 1, end)).replace("\"", "");
            match = ContainerSearch112.named(text);
            name = "items named \"" + text + "\"";
        } else {
            // "enchanted book 32" and "enchanted_book 32" are the same item
            String joined = String.join(" ", args).replaceFirst("\\s+r?\\d{1,3}$", "");
            Item item = args[0].equalsIgnoreCase("enchanted") && isItem(joined) ? item(joined) : getItemByText(sender, args[0]);
            requested = args.length >= 2 && args[args.length - 1].matches("r?\\d{1,3}") ? parseInt(args[args.length - 1].replace("r", ""), 1, 256)
                    : args.length >= 2 && !args[0].equalsIgnoreCase("enchanted") ? parseInt(args[1], 1, 256) : -1;
            match = ContainerSearch112.of(item);
            name = Text112.itemName(item);
        }
        int range = StashRadarRules.range(requested, config);

        if (mustWait(player, config)) {
            return;
        }
        if (StashRadarRules.rangeWasLimited(requested, config)) {
            sender.sendMessage(Text112.prefix().appendSibling(Text112.of("This server searches at most " + range + " blocks, so that's what I used.", TextFormatting.GRAY)));
        }

        Vec3d eye = player.getPositionEyes(1.0f);
        List<ContainerSearch112.Hit> hits = ContainerSearch112.search(player.getServerWorld(), eye, match, range,
                config.containers, config.searchInsideItems, config.searchItemFrames, config.searchDroppedItems);
        int ender = config.searchEnderChest ? ContainerSearch112.count(player.getInventoryEnderChest(), match, config.searchInsideItems) : 0;
        StashRadarSettings.Look look = StashRadarSettings.effective(config, StashRadar.players().get(player.getUniqueID()));
        TextFormatting accent = Text112.accent(look.chat);
        if (hits.isEmpty()) {
            Highlighter112.stop(player);
            Guide112.forget(player);
            Settings112.hud(player, name, 0, hits, 0);
            Settings112.sound(player, look, false);
            if (!look.chatResults) {
                return;
            }
            ITextComponent msg = Text112.prefix(accent)
                    .appendSibling(Text112.of("No ", TextFormatting.GRAY))
                    .appendSibling(Text112.of(name, TextFormatting.WHITE))
                    .appendSibling(Text112.of(" in containers" + (config.searchDroppedItems ? " or on the ground" : "") + " within " + range + " blocks.", TextFormatting.GRAY));
            if (range < Math.max(1, config.maxRange)) {
                msg.appendSibling(Text112.of(" Try a bigger range (up to " + config.maxRange + ").", TextFormatting.DARK_GRAY));
            }
            sender.sendMessage(msg);
            if (ender > 0) {
                sender.sendMessage(Text112.of(" You have " + ender + " in your ender chest.", TextFormatting.LIGHT_PURPLE));
            }
            return;
        }
        int total = 0;
        for (ContainerSearch112.Hit hit : hits) {
            total += hit.count;
        }
        ContainerSearch112.Hit nearest = hits.get(0);
        List<BlockPos> shown = new ArrayList<>();
        for (ContainerSearch112.Hit hit : hits) {
            if (shown.size() >= Math.max(1, config.maxHighlights)) {
                break;
            }
            shown.add(hit.pos);
        }
        Highlighter112.show(player, shown, Math.max(1, look.seconds),
                new Highlighter112.Plan(look, config.maxParticlesPerUpdate, config.updateMillis));
        Guide112.remember(player, name, hits, match);
        Settings112.hud(player, name, total, hits, look.seconds);
        Settings112.sound(player, look, true);
        if (!look.chatResults) {
            return;
        }
        ITextComponent msg = Text112.prefix(accent)
                .appendSibling(Text112.of("Found ", accent))
                .appendSibling(Text112.of(total + " " + name, TextFormatting.WHITE))
                .appendSibling(Text112.of(" in ", accent))
                .appendSibling(Text112.of(StashRadarRules.places(hits.size() - ContainerSearch112.onGround(hits), ContainerSearch112.onGround(hits)), TextFormatting.WHITE))
                .appendSibling(Text112.of(". ", accent))
                .appendSibling(Text112.of("Nearest: ", accent))
                .appendSibling(Text112.of(Math.round(nearest.distance) + " blocks " + ContainerSearch112.direction(eye, nearest.pos), TextFormatting.WHITE));
        sender.sendMessage(msg);
        for (int i = 0; i < Math.min(3, hits.size()); i++) {
            ContainerSearch112.Hit hit = hits.get(i);
            BlockPos p = hit.pos;
            sender.sendMessage(Text112.of(" " + hit.count + " " + StashRadarRules.where(hit.blockId), TextFormatting.WHITE)
                    .appendSibling(Text112.of(" at " + p.getX() + ", " + p.getY() + ", " + p.getZ()
                            + " (" + Math.round(hit.distance) + " blocks " + ContainerSearch112.direction(eye, p) + ")", TextFormatting.GRAY)));
            String more = gear == null ? "" : detail(player.getServerWorld(), hit, gear, config.searchInsideItems);
            if (!more.isEmpty()) {
                sender.sendMessage(Text112.of("   " + more, TextFormatting.AQUA));
            }
        }
        if (hits.size() > 3) {
            sender.sendMessage(Text112.of(" ...and " + (hits.size() - 3) + " more, all outlined.", TextFormatting.GRAY));
        }
        if (ender > 0) {
            sender.sendMessage(Text112.of(" Also " + ender + " in your ender chest.", TextFormatting.LIGHT_PURPLE));
        }
        sender.sendMessage(guideButton(hits.size()));
    }

    /** What's on the first item found in a container (1.12.0). */
    static String detail(net.minecraft.world.WorldServer world, ContainerSearch112.Hit hit, StashRadarGear gear, boolean insideItems) {
        Predicate<ItemStack> match = Gear112.of(gear);
        ItemStack[] first = new ItemStack[1];
        ContainerSearch112.countAt(world, hit.pos, hit.blockId, stack -> {
            boolean fits = match.test(stack);
            first[0] = fits && first[0] == null ? stack : first[0];
            return fits;
        }, insideItems);
        return first[0] == null ? "" : Gear112.detail(gear, first[0]);
    }

    /** "[Take me there]" under the results (1.10.0). */
    static ITextComponent guideButton(int places) {
        return Text112.of(" ", TextFormatting.GRAY).appendSibling(
                Text112.button(places == 1 ? "[Take me there]" : "[Take me from one to the next]", "/find next", TextFormatting.AQUA));
    }

    static boolean mustWait(EntityPlayerMP player, StashRadarConfig config) {
        if (player.canUseCommand(2, "stashradar")) {
            return false;
        }
        long left = COOLDOWNS.tryUse(player.getUniqueID(), System.currentTimeMillis(), Math.max(0, config.cooldownSeconds) * 1000L);
        if (left > 0) {
            player.sendMessage(Text112.prefix().appendSibling(Text112.of("Wait " + ((left + 999) / 1000) + "s before searching again.", TextFormatting.GRAY)));
        }
        return left > 0;
    }

    // ---- /find all diamond, 64 planks, ore box 32 (1.7.0) ----

    static StashRadarLists.Parsed parse(String typed) {
        return StashRadarLists.parse(typed, NAMES);
    }

    static final StashRadarLists.Names NAMES = words -> item(words) != null || Gear112.parse(words) != null;

    @Nullable
    static Item item(String words) {
        String id = words.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
        Item item = id.matches("[a-z0-9_.:/-]+") ? Item.getByNameOrId(id) : null;
        return item == net.minecraft.init.Items.AIR || id.matches("\\d+") ? null : item;
    }

    static boolean isItem(String words) {
        return item(words) != null;
    }

    static Predicate<ItemStack> match(StashRadarLists.Want want) {
        Item item = item(want.text);
        StashRadarGear gear = Gear112.parse(want.text);
        if (gear != null) {
            return Gear112.of(gear);
        }
        return item != null ? ContainerSearch112.of(item) : ContainerSearch112.named(want.text);
    }

    static String name(StashRadarLists.Want want) {
        Item item = item(want.text);
        StashRadarGear gear = Gear112.parse(want.text);
        if (gear != null) {
            return gear.shortTitle();
        }
        return item != null ? Text112.itemName(item) : "\"" + want.text + "\"";
    }

    static StashRadarLists.Results search(net.minecraft.world.WorldServer world, Vec3d eye, List<StashRadarLists.Want> wants, int range, StashRadarConfig config) {
        StashRadarLists.Results results = new StashRadarLists.Results(wants.size());
        for (int i = 0; i < wants.size(); i++) {
            for (ContainerSearch112.Hit hit : ContainerSearch112.search(world, eye, match(wants.get(i)), range,
                    config.containers, config.searchInsideItems, config.searchItemFrames, config.searchDroppedItems)) {
                results.add(i, hit.pos.getX(), hit.pos.getY(), hit.pos.getZ(), hit.blockId, hit.count, hit.distance);
            }
        }
        return results;
    }

    private static void list(EntityPlayerMP player, String typed) {
        StashRadarConfig config = StashRadar.config();
        StashRadarLists.Parsed parsed = parse(typed);
        List<StashRadarLists.Want> wants = parsed.wants;
        for (StashRadarLists.Want want : wants) {
            if (want.text.startsWith("#")) {
                player.sendMessage(Text112.prefix().appendSibling(Text112.of("Item tags need Minecraft 1.13 or newer. Try /find name <text>.", TextFormatting.GRAY)));
                return;
            }
        }
        if (wants.isEmpty()) {
            help(player);
            return;
        }
        if (mustWait(player, config)) {
            return;
        }
        int range = StashRadarRules.range(parsed.range, config);
        StashRadarSettings.Look look = StashRadarSettings.effective(config, StashRadar.players().get(player.getUniqueID()));
        TextFormatting accent = Text112.accent(look.chat);
        if (StashRadarRules.rangeWasLimited(parsed.range, config)) {
            player.sendMessage(Text112.prefix(accent).appendSibling(Text112.of("This server searches at most " + range + " blocks, so that's what I used.", TextFormatting.GRAY)));
        }
        if (parsed.tooMany) {
            player.sendMessage(Text112.prefix(accent).appendSibling(Text112.of("A list can have " + StashRadarLists.MAX + " items, so I used the first " + StashRadarLists.MAX + ".", TextFormatting.GRAY)));
        }
        Vec3d eye = player.getPositionEyes(1.0f);
        StashRadarLists.Results results = search(player.getServerWorld(), eye, wants, range, config);
        List<StashRadarLists.Place> places = results.best();
        int found = 0;
        int total = 0;
        int[] mine = new int[wants.size()];
        StringBuilder hud = new StringBuilder();
        for (int i = 0; i < wants.size(); i++) {
            StashRadarLists.Want want = wants.get(i);
            mine[i] = ContainerSearch112.count(player.inventory, match(want), config.searchInsideItems)
                    + (config.searchEnderChest ? ContainerSearch112.count(player.getInventoryEnderChest(), match(want), config.searchInsideItems) : 0);
            int stored = results.stored(i);
            total += stored;
            found += StashRadarLists.enough(want.amount, stored, mine[i]) ? 1 : 0;
            hud.append(i > 0 ? ";" : "").append(StashRadarLists.hud(name(want), want.amount > 0 ? stored + mine[i] : stored, want.amount));
        }
        String what = found + " of " + wants.size() + " items";
        List<ContainerSearch112.Hit> hits = new ArrayList<>();
        List<BlockPos> shown = new ArrayList<>();
        for (StashRadarLists.Place p : places) {
            BlockPos pos = new BlockPos(p.x, p.y, p.z);
            hits.add(new ContainerSearch112.Hit(pos, p.where, p.total(), p.distance));
            if (shown.size() < Math.max(1, config.maxHighlights)) {
                shown.add(pos);
            }
        }
        if (places.isEmpty()) {
            Highlighter112.stop(player);
            Guide112.forget(player);
        } else {
            Guide112.remember(player, what, hits, stack -> {
                for (StashRadarLists.Want want : wants) {
                    if (match(want).test(stack)) {
                        return true;
                    }
                }
                return false;
            });
            Highlighter112.show(player, shown, Math.max(1, look.seconds), new Highlighter112.Plan(look, config.maxParticlesPerUpdate, config.updateMillis));
        }
        Settings112.hud(player, what, total, hits, look.seconds, hud.toString());
        Settings112.sound(player, look, !places.isEmpty());
        if (!look.chatResults) {
            return;
        }
        int ground = ContainerSearch112.onGround(hits);
        ITextComponent msg = Text112.prefix(accent).appendSibling(Text112.of("Found ", accent)).appendSibling(Text112.of(what, TextFormatting.WHITE));
        if (places.isEmpty()) {
            msg.appendSibling(Text112.of(", nothing within " + range + " blocks.", TextFormatting.GRAY));
        } else {
            msg.appendSibling(Text112.of(", in ", accent)).appendSibling(Text112.of(StashRadarRules.places(places.size() - ground, ground), TextFormatting.WHITE))
                    .appendSibling(Text112.of(".", accent));
        }
        player.sendMessage(msg);
        for (int i = 0; i < wants.size(); i++) {
            StashRadarLists.Want want = wants.get(i);
            int stored = results.stored(i);
            boolean ok = StashRadarLists.enough(want.amount, stored, mine[i]);
            ITextComponent line = Text112.of(ok ? " + " : " - ", ok ? TextFormatting.GREEN : TextFormatting.RED)
                    .appendSibling(Text112.of(name(want), TextFormatting.WHITE))
                    .appendSibling(Text112.of(": " + StashRadarLists.status(want.amount, stored, mine[i]), TextFormatting.GRAY));
            StashRadarLists.Place near = results.nearest(i);
            if (near != null) {
                line.appendSibling(Text112.of(" (nearest " + Math.round(near.distance) + " blocks "
                        + ContainerSearch112.direction(eye, new BlockPos(near.x, near.y, near.z)) + ")", TextFormatting.DARK_GRAY));
            }
            player.sendMessage(line);
        }
        if (!places.isEmpty() && places.get(0).kinds() > 1) {
            StashRadarLists.Place best = places.get(0);
            player.sendMessage(Text112.of(" Start ", accent)
                    .appendSibling(Text112.of(StashRadarRules.where(best.where) + " at " + best.x + ", " + best.y + ", " + best.z, TextFormatting.WHITE))
                    .appendSibling(Text112.of(": it has " + best.kinds() + " of them.", accent)));
        }
        if (!places.isEmpty()) {
            player.sendMessage(guideButton(places.size()));
        }
    }

    // ---- /find list: everything stored nearby (1.11.0) ----

    private static final StashRadarStock.Memory<java.util.UUID> LAST = new StashRadarStock.Memory<>();
    /** Its own wait, so clicking an item right after opening the list isn't refused. */
    private static final StashRadarRules.Cooldowns LIST_COOLDOWNS = new StashRadarRules.Cooldowns();

    private static void stock(EntityPlayerMP player, String typed) {
        StashRadarConfig config = StashRadar.config();
        StashRadarStock.Ask ask = StashRadarStock.ask(typed);
        int range = StashRadarRules.range(ask.range, config);
        long now = System.currentTimeMillis();
        StashRadarStock stock = LAST.get(player.getUniqueID(), range, now);
        if (stock == null || ask.page == 0) {
            long left = player.canUseCommand(2, "stashradar") ? 0
                    : LIST_COOLDOWNS.tryUse(player.getUniqueID(), now, Math.max(0, config.cooldownSeconds) * 1000L);
            if (left > 0 && ask.data) {
                player.sendMessage(new net.minecraft.util.text.TextComponentTranslation(Settings112.HUD_KEY + StashRadarStock.waitData((left + 999) / 1000)));
                return;
            }
            if (left > 0 && stock == null) {
                player.sendMessage(Text112.prefix().appendSibling(Text112.of("Wait " + ((left + 999) / 1000) + "s before searching again.", TextFormatting.GRAY)));
                return;
            }
            if (left <= 0) {
                stock = ContainerSearch112.stock(player.getServerWorld(), player.getPositionEyes(1.0f), range,
                        config.containers, config.searchInsideItems, config.searchItemFrames, config.searchDroppedItems);
                LAST.put(player.getUniqueID(), stock, now);
            }
        }
        if (ask.data) {
            for (String piece : stock.encode()) {
                player.sendMessage(new net.minecraft.util.text.TextComponentTranslation(Settings112.HUD_KEY + piece));
            }
            return;
        }
        TextFormatting accent = Text112.accent(StashRadarSettings.effective(config, StashRadar.players().get(player.getUniqueID())).chat);
        if (StashRadarRules.rangeWasLimited(ask.range, config)) {
            player.sendMessage(Text112.prefix(accent).appendSibling(Text112.of("This server searches at most " + range + " blocks, so that's what I used.", TextFormatting.GRAY)));
        }
        for (ITextComponent line : answer(stock, ask, accent)) {
            player.sendMessage(line);
        }
    }

    /** The chat answer, line by line. */
    static List<ITextComponent> answer(StashRadarStock stock, StashRadarStock.Ask ask, TextFormatting accent) {
        List<ITextComponent> out = new ArrayList<>();
        out.add(Text112.prefix(accent).appendSibling(Text112.of("Within " + stock.range + " blocks: ", accent))
                .appendSibling(Text112.of(stock.summary(), TextFormatting.WHITE)).appendSibling(Text112.of(".", accent)));
        if (stock.slots > 0) {
            out.add(Text112.of(" " + stock.room(), stock.percent() < 10 ? TextFormatting.GOLD : TextFormatting.GRAY));
        }
        List<StashRadarStock.Kind> all = stock.list(ask.text, ask.sort);
        if (all.isEmpty()) {
            out.add(Text112.of(ask.text.isEmpty() ? " Nothing is stored here." : " Nothing with \"" + ask.text + "\" in its name.", TextFormatting.GRAY));
            return out;
        }
        for (StashRadarStock.Kind k : StashRadarStock.page(all, ask.page)) {
            out.add(Text112.button(" " + StashRadarStock.number(k.count) + " " + k.name, "/find " + ContainerSearch112.query(k) + " " + stock.range, TextFormatting.WHITE)
                    .appendSibling(Text112.of(" " + StashRadarStock.places(k.places), TextFormatting.GRAY)));
        }
        int pages = StashRadarStock.pages(all.size());
        int page = Math.max(1, Math.min(ask.page, pages));
        ITextComponent bar = Text112.of(" ", TextFormatting.GRAY);
        if (pages > 1) {
            bar.appendSibling(page > 1 ? Text112.button("[<]", ask.command(page - 1, ask.sort), TextFormatting.AQUA) : Text112.of("[<]", TextFormatting.DARK_GRAY))
                    .appendSibling(Text112.of(" " + page + "/" + pages + " ", TextFormatting.WHITE))
                    .appendSibling(page < pages ? Text112.button("[>]", ask.command(page + 1, ask.sort), TextFormatting.AQUA) : Text112.of("[>]", TextFormatting.DARK_GRAY))
                    .appendSibling(Text112.of("  ", TextFormatting.GRAY));
        }
        for (StashRadarStock.Sort s : StashRadarStock.Sort.values()) {
            String label = s == StashRadarStock.Sort.COUNT ? "[Most]" : s == StashRadarStock.Sort.NAME ? "[A-Z]" : "[Most places]";
            bar.appendSibling(s == ask.sort ? Text112.of(label, TextFormatting.DARK_GRAY) : Text112.button(label, ask.command(1, s), TextFormatting.AQUA))
                    .appendSibling(Text112.of(" ", TextFormatting.GRAY));
        }
        out.add(bar);
        out.add(Text112.of(" Click an item to light up where it is.", TextFormatting.DARK_GRAY));
        return out;
    }

    static void help(ICommandSender sender) {
        StashRadarConfig c = StashRadar.config();
        sender.sendMessage(Text112.prefix().appendSibling(Text112.of("finds items in nearby chests and shulker boxes, and on the ground.", TextFormatting.GRAY)));
        line(sender, "/find <item> [range]", "e.g. /find diamond or /find diamond 32");
        line(sender, "/find name <text> [range]", "names contain the text, e.g. /find name sword or a renamed box");
        line(sender, "/find all <list> [range]", "several at once, e.g. /find all diamond, 64 planks, ore box");
        line(sender, "/find held [range]", "more of the item in your hand (or what you look at)");
        line(sender, "/find look [range]", "the block, item frame or dropped item you look at");
        line(sender, "/find refill [range]", "whatever your hotbar is running low on");
        line(sender, "/find enchanted [name] [level]", "gear and books, e.g. /find enchanted mending or /find enchanted sharpness 4");
        line(sender, "/find damaged [percent]", "gear that needs repairing: less than 25% left, or as much as you say");
        line(sender, "/find list [text]", "everything stored nearby and the free space, e.g. /find list or /find list wood");
        line(sender, "/find place [item]", "where the item in your hand belongs: the container that has most of it and still has room");
        line(sender, "/find place all", "the same for everything in your inventory (not the hotbar)");
        line(sender, "/find next", "after a search: go to the next one, nearest first, with an arrow above your hotbar");
        line(sender, "/find stop", "turn the highlight off");
        line(sender, "Search screen", "press K (needs the mod on your game; change it in Controls)");
        line(sender, "Point and search", "press K over an item in a chest, or sneak + K for the item in your hand (needs the mod)");
        line(sender, "Storage screen", "everything stored nearby with icons: the Storage button in the search screen (needs the mod)");
        sender.sendMessage(Text112.of("Range " + c.range + " by default, up to " + Math.max(1, c.maxRange) + " blocks. "
                + (c.cooldownSeconds > 0 ? "Wait " + c.cooldownSeconds + "s between searches. " : "")
                + "Results glow for " + c.highlightSeconds + "s.", TextFormatting.DARK_GRAY));
    }

    static void line(ICommandSender sender, String cmd, String what) {
        sender.sendMessage(Text112.of(" " + cmd, TextFormatting.WHITE).appendSibling(Text112.of("  " + what, TextFormatting.GRAY)));
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, @Nullable BlockPos targetPos) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>(getListOfStringsMatchingLastWord(args, "help", "all", "damaged", "enchanted", "held", "list", "look", "name", "next", "place", "refill", "settings", "stop"));
            out.addAll(getListOfStringsMatchingLastWord(args, Item.REGISTRY.getKeys()));
            return out;
        }
        if (args[0].equalsIgnoreCase("settings")) {
            return getListOfStringsMatchingLastWord(args, Settings112.suggestions(args));
        }
        if (args[0].equalsIgnoreCase("enchanted") && args.length == 2) {
            return getListOfStringsMatchingLastWord(args, StashRadarGear.known(Gear112.MINECRAFT));
        }
        if (args[0].equalsIgnoreCase("damaged") && args.length == 2) {
            return getListOfStringsMatchingLastWord(args, "10%", "25%", "50%", "100%");
        }
        if (args[0].equalsIgnoreCase("list")) {
            return getListOfStringsMatchingLastWord(args, "by:count", "by:name", "by:places", "r8", "r16", "r32");
        }
        if (args[0].equalsIgnoreCase("place") && args.length == 2) {
            List<String> out = new ArrayList<>(getListOfStringsMatchingLastWord(args, "all", "held"));
            out.addAll(getListOfStringsMatchingLastWord(args, Item.REGISTRY.getKeys()));
            return out;
        }
        if (args[0].equalsIgnoreCase("all")) {
            return getListOfStringsMatchingLastWord(args, Item.REGISTRY.getKeys());
        }
        return Collections.emptyList();
    }
}
