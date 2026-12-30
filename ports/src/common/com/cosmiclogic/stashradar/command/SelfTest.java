package com.cosmiclogic.stashradar.command;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarRules;
import com.cosmiclogic.stashradar.search.ContainerSearch;
import com.cosmiclogic.stashradar.search.Glow;
import com.cosmiclogic.stashradar.search.Highlighter;
import com.cosmiclogic.stashradar.search.Pointed;
//#if MC < 26.4
import com.mojang.brigadier.ParseResults;
//#endif
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.ItemPredicateArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
//#if MC < 1.19
import net.minecraft.network.chat.TextComponent;
//#else
import net.minecraft.network.chat.Component;
//#endif
//#if MC >= 1.20.5
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemContainerContents;
//#else
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
//#endif

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Console-only "/stashradar selftest", run by CI on a real dedicated server: places real containers
 * in the middle of the spawn chunk, fills them, runs the real search, checks the answers and removes
 * everything again.
 */
final class SelfTest {

    private SelfTest() {
    }

    static int run(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        List<BlockPos> placed = new ArrayList<>();
        List<BlockPos> placedNether = new ArrayList<>();
        ServerLevel level = server.overworld();
        int checks = 0;
        try {
            //#if MC >= 1.21.9
            BlockPos spawn = BlockPos.ZERO;   // the spawn API changed in 1.21.9; any spot works, it's only a test area
            //#else
            BlockPos spawn = level.getSharedSpawnPos();
            //#endif
            // Middle of the spawn chunk: every test block stays inside this one chunk (nothing to load or generate).
            int x = (spawn.getX() >> 4) * 16 + 8;
            int z = (spawn.getZ() >> 4) * 16 + 8;
            int y = Math.min(maxY(level) - 10, 200);
            level.getChunk(x >> 4, z >> 4);
            level.getChunk((x + 20) >> 4, z >> 4);

            // Chest: 7 diamonds + a shulker box ITEM holding 3 emeralds.
            Container chest = place(level, new BlockPos(x, y, z), Blocks.CHEST.defaultBlockState(), placed);
            chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
            chest.setItem(1, shulkerItemWith(new ItemStack(Items.EMERALD, 3)));
            // Shulker box block: 4 diamonds.
            place(level, new BlockPos(x - 2, y, z), Blocks.SHULKER_BOX.defaultBlockState(), placed).setItem(0, new ItemStack(Items.DIAMOND, 4));
            // Barrel: 2 diamonds.
            place(level, new BlockPos(x + 2, y, z), Blocks.BARREL.defaultBlockState(), placed).setItem(0, new ItemStack(Items.DIAMOND, 2));
            // A dropper with diamonds: not searched by default.
            place(level, new BlockPos(x, y, z + 2), Blocks.DROPPER.defaultBlockState(), placed).setItem(0, new ItemStack(Items.DIAMOND, 5));
            // A chest 20 blocks away: outside the normal range.
            place(level, new BlockPos(x + 20, y, z), Blocks.CHEST.defaultBlockState(), placed).setItem(0, new ItemStack(Items.DIAMOND, 64));

            // Barrel slot 1: 6 oak logs (for the tag search). Chest slot 2: a shulker box item renamed "Ore Box" holding 5 iron.
            ((Container) level.getBlockEntity(new BlockPos(x + 2, y, z))).setItem(1, new ItemStack(Items.OAK_LOG, 6));
            chest.setItem(2, renamed(shulkerItemWith(new ItemStack(Items.IRON_INGOT, 5)), "Ore Box"));

            Vec3 from = new Vec3(x + 0.5, y + 0.5, z - 3.5);
            // The default container list, not the server's own (an owner may have changed it; the test must not care).
            ContainerSearch.Options options = new ContainerSearch.Options(new StashRadarConfig().containers, true, true, true);
            Predicate<ItemStack> diamond = ContainerSearch.of(Items.DIAMOND);

            List<ContainerSearch.Hit> diamonds = ContainerSearch.search(level, from, diamond, 8, options);
            checks++;
            expect(problems, "diamond containers (chest, barrel, shulker box; not the dropper)", 3, diamonds.size());
            checks++;
            expect(problems, "diamond count", 13, total(diamonds));
            checks++;
            expect(problems, "nearest container is the chest", 1, diamonds.isEmpty() || !diamonds.get(0).blockId().equals("minecraft:chest") ? 0 : 1);
            checks++;
            expect(problems, "emeralds inside a shulker box item", 3, total(ContainerSearch.search(level, from, ContainerSearch.of(Items.EMERALD), 8, options)));
            checks++;
            expect(problems, "emeralds with item search off", 0,
                    ContainerSearch.search(level, from, ContainerSearch.of(Items.EMERALD), 8, new ContainerSearch.Options(options.containers(), false, true, false)).size());
            checks++;
            expect(problems, "gold (not stored)", 0, ContainerSearch.search(level, from, ContainerSearch.of(Items.GOLD_INGOT), 8, options).size());
            checks++;
            expect(problems, "only chests searched", 1,
                    ContainerSearch.search(level, from, diamond, 8, new ContainerSearch.Options(Collections.singletonList("minecraft:chest"), true, true, false)).size());
            checks++;
            expect(problems, "dropper added to the list", 4,
                    ContainerSearch.search(level, from, diamond, 8,
                            new ContainerSearch.Options(Arrays.asList("minecraft:chest", "minecraft:barrel", "shulker_boxes", "minecraft:dropper"), true, true, false)).size());
            checks++;
            expect(problems, "far chest with a 24 block range", 4, ContainerSearch.search(level, from, diamond, 24, options).size());
            checks++;
            expect(problems, "direction to the chest", 1, ContainerSearch.direction(from, new BlockPos(x, y, z)).equals("south") ? 1 : 0);

            // 1.8.0: more of what you hold or look at. A stand that isn't in the world looks south at the chest.
            chest.setItem(3, potion(true));
            chest.setItem(4, potion(false));
            checks++;
            expect(problems, "looking at the chest", 1, Pointed.looked(level, viewer(level, x + 0.5, y + 0.5, z - 2.5)).getItem() == Items.CHEST ? 1 : 0);
            checks++;
            expect(problems, "looking at nothing", 1, Pointed.looked(level, viewer(level, x + 0.5, y + 4.5, z - 2.5)).isEmpty() ? 1 : 0);
            checks++;
            expect(problems, "a renamed diamond in the hand finds every diamond", 13,
                    total(ContainerSearch.search(level, from, Pointed.like(renamed(new ItemStack(Items.DIAMOND), "Shiny")), 8, options)));
            checks++;
            expect(problems, "a healing potion finds healing potions only", 1, total(ContainerSearch.search(level, from, Pointed.like(potion(true)), 8, options)));
            checks++;
            expect(problems, "name of what's in the hand", 1, "Diamond".equals(Pointed.name(renamed(new ItemStack(Items.DIAMOND), "Shiny"))) ? 1 : 0);

            // 1.1.0: tags, names, item frames, ender chest counting.
            Predicate<ItemStack> logs = predicate(server, "find #minecraft:logs 8");
            checks++;
            expect(problems, "/find #minecraft:logs finds the barrel's oak logs", 6, total(ContainerSearch.search(level, from, logs, 8, options)));
            checks++;
            expect(problems, "/find diamond still works with the new item argument", 13,
                    total(ContainerSearch.search(level, from, predicate(server, "find diamond 8"), 8, options)));
            checks++;
            expect(problems, "name search finds the renamed \"Ore Box\"", 1, total(ContainerSearch.search(level, from, ContainerSearch.named("ore box"), 8, options)));
            checks++;
            expect(problems, "name search \"iron\" finds the iron inside it", 5, total(ContainerSearch.search(level, from, ContainerSearch.named("iron"), 8, options)));
            checks++;
            expect(problems, "label for a tag", 1, StashRadarCommands.label("#minecraft:logs").getString().equals("#logs") ? 1 : 0);
            checks++;
            expect(problems, "label for an item id", 1, StashRadarCommands.label("diamond").getString().equals("Diamond") ? 1 : 0);

            ItemFrame frame = new ItemFrame(level, new BlockPos(x - 2, y + 2, z), Direction.UP);
            frame.setItem(new ItemStack(Items.CLOCK));
            level.addFreshEntity(frame);
            try {
                checks++;
                expect(problems, "looking at the item in the frame", 1,
                        Pointed.looked(level, viewer(level, x - 1.5, y + 2.05, z - 1.5)).getItem() == Items.CLOCK ? 1 : 0);
                List<ContainerSearch.Hit> clocks = ContainerSearch.search(level, from, ContainerSearch.of(Items.CLOCK), 8, options);
                checks++;
                expect(problems, "clock in an item frame", 1, clocks.size() == 1 && clocks.get(0).blockId().equals("item_frame") ? 1 : 0);
                checks++;
                expect(problems, "item frames off", 0,
                        ContainerSearch.search(level, from, ContainerSearch.of(Items.CLOCK), 8, new ContainerSearch.Options(options.containers(), true, false, false)).size());
            } finally {
                //#if MC >= 1.17
                frame.discard();
                //#else
                frame.remove();
                //#endif
            }

            // 1.3.0: items lying on the ground. Two stacks in one block are one result; a shulker box item counts what's inside.
            List<ItemEntity> drops = new ArrayList<>();
            drops.add(drop(level, x + 0.3, y + 0.2, z - 2.5, new ItemStack(Items.GOLD_NUGGET, 5)));
            drops.add(drop(level, x + 0.7, y + 0.2, z - 2.5, renamed(new ItemStack(Items.GOLD_NUGGET, 3), "Lucky")));
            drops.add(drop(level, x - 1.5, y + 0.2, z - 2.5, shulkerItemWith(new ItemStack(Items.GOLD_NUGGET, 2))));
            try {
                Predicate<ItemStack> nugget = ContainerSearch.of(Items.GOLD_NUGGET);
                List<ContainerSearch.Hit> ground = ContainerSearch.search(level, from, nugget, 8, options);
                checks++;
                expect(problems, "dropped items: 2 spots", 2, ground.size());
                checks++;
                expect(problems, "dropped items: 10 in total", 10, total(ground));
                checks++;
                expect(problems, "dropped items are marked as on the ground", 2, ContainerSearch.onGround(ground));
                checks++;
                expect(problems, "dropped items turned off", 0, ContainerSearch.search(level, from, nugget, 8,
                        new ContainerSearch.Options(options.containers(), true, true, false)).size());
                checks++;
                expect(problems, "dropped items out of range", 0, ContainerSearch.search(level, new Vec3(x + 0.5, y + 0.5, z + 9.5), nugget, 8, options).size());
                checks++;
                expect(problems, "dropped items found by name", 3, total(ContainerSearch.search(level, from, ContainerSearch.named("lucky"), 8, options)));
            } finally {
                for (ItemEntity e : drops) {
                    //#if MC >= 1.17
                    e.discard();
                    //#else
                    e.remove();
                    //#endif
                }
            }
            checks++;
            expect(problems, "answer texts for containers and the ground", 1, StashRadarRules.places(1, 0).equals("1 container")
                    && StashRadarRules.places(0, 2).equals("2 spots on the ground")
                    && StashRadarRules.places(3, 1).equals("3 containers and 1 spot on the ground")
                    && StashRadarRules.where(StashRadarRules.GROUND).equals("on the ground")
                    && StashRadarRules.where("minecraft:chest").equals("in Chest") ? 1 : 0);

            // 1.10.0: from one result to the next, counting a place again
            problems.addAll(com.cosmiclogic.stashradar.StashRadarRoute.selfTest());
            checks += 26;
            expect(problems, "diamonds still in the chest", 7, ContainerSearch.countAt(level, new BlockPos(x, y, z), "minecraft:chest", diamond, true));
            expect(problems, "no diamonds where no chest is", 0, ContainerSearch.countAt(level, new BlockPos(x, y + 1, z), "minecraft:chest", diamond, true));
            expect(problems, "a chunk that isn't loaded", -1, ContainerSearch.countAt(level, new BlockPos(20_000_000, y, z), "minecraft:chest", diamond, true));
            ItemEntity pile = drop(level, x + 0.3, y + 0.2, z - 2.5, new ItemStack(Items.GOLD_NUGGET, 5));
            expect(problems, "the pile on the ground", 5, ContainerSearch.countAt(level, pile.blockPosition(), StashRadarRules.GROUND, ContainerSearch.of(Items.GOLD_NUGGET), true));
            //#if MC >= 1.17
            pile.discard();
            //#else
            pile.remove();
            //#endif
            expect(problems, "picked up", 0, ContainerSearch.countAt(level, new BlockPos(x, y, z - 3), StashRadarRules.GROUND, ContainerSearch.of(Items.GOLD_NUGGET), true));

            // 1.12.0: by enchantment and by wear. Slot 5 of the chest: a worn sword; the shulker box: a book.
            problems.addAll(com.cosmiclogic.stashradar.StashRadarGear.selfTest());
            checks += 24;
            ItemStack sword = enchanted(server, new ItemStack(Items.DIAMOND_SWORD), "sharpness", 4);
            sword.setDamageValue(sword.getMaxDamage() - 100);
            chest.setItem(5, sword);
            Container shelf = (Container) level.getBlockEntity(new BlockPos(x - 2, y, z));
            shelf.setItem(1, enchanted(server, new ItemStack(Items.ENCHANTED_BOOK), "mending", 1));
            for (String[] c : new String[][]{{"enchanted", "2"}, {"enchanted sharpness", "1"}, {"enchanted sharpness 4", "1"}, {"enchanted sharpness 5", "0"},
                    {"enchanted mending", "1"}, {"enchanted thorns", "0"}, {"damaged", "1"}, {"damaged 5%", "0"}}) {
                expect(problems, c[0], Integer.parseInt(c[1]), total(ContainerSearch.search(level, from, com.cosmiclogic.stashradar.search.Gear.of(
                        com.cosmiclogic.stashradar.StashRadarGear.parse(c[0])), 8, options)));
            }
            com.cosmiclogic.stashradar.StashRadarGear sharp = com.cosmiclogic.stashradar.StashRadarGear.parse("enchanted sharpness");
            Predicate<ItemStack> sharpItems = com.cosmiclogic.stashradar.search.Gear.of(sharp);
            List<ContainerSearch.Hit> swords = ContainerSearch.search(level, from, sharpItems, 8, options);
            String detail = swords.isEmpty() ? "" : StashRadarCommands.detail(level, swords.get(0), sharpItems, st -> com.cosmiclogic.stashradar.search.Gear.detail(sharp, st), true);
            expect(problems, "what's on the sword: " + detail, 1, detail.equals("Diamond Sword: Sharpness IV") ? 1 : 0);
            expect(problems, "\"enchanted book\" is the item", 1, com.cosmiclogic.stashradar.search.Gear.parse("enchanted book") == null
                    && com.cosmiclogic.stashradar.search.Gear.parse("enchanted mending") != null ? 1 : 0);
            List<com.cosmiclogic.stashradar.search.SlotMatch> gearSlots = com.cosmiclogic.stashradar.search.SlotMatch.of("all enchanted sharpness IV, damaged 16");
            expect(problems, "slots with gear light up", 2, gearSlots.size() == 2 ? gearSlots.get(0).count(sword) + gearSlots.get(1).count(sword) : 0);
            List<ListSearch.Entry> gearList = new ArrayList<>();
            for (com.cosmiclogic.stashradar.StashRadarLists.Want want : ListSearch.parse("enchanted mending, 2 damaged, enchanted book 8").wants) {
                gearList.add(ListSearch.entry(server.createCommandSourceStack(), want));
            }
            com.cosmiclogic.stashradar.StashRadarLists.Results gearFound = ListSearch.search(level, from, gearList, 8, options);
            expect(problems, "list: gear and an item", 111, gearList.size() == 3 ? gearFound.stored(0) * 100 + gearFound.stored(1) * 10 + gearFound.stored(2) : 0);
            chest.setItem(5, ItemStack.EMPTY);
            shelf.setItem(1, ItemStack.EMPTY);

            // 1.11.0: everything stored nearby. Another shelf of things, so nothing else is in range.
            problems.addAll(com.cosmiclogic.stashradar.StashRadarStock.selfTest());
            checks += 30;
            com.cosmiclogic.stashradar.StashRadarStock stock = ContainerSearch.stock(level, from, 8, options);
            expect(problems, "containers read", 3, stock.containers);
            expect(problems, "their slots", 81, stock.slots);
            // chest: diamonds, a box with emeralds, a box with iron and two potions; barrel: diamonds and logs; box: diamonds
            expect(problems, "free slots", 81 - 5 - 2 - 1, stock.free);
            expect(problems, "13 diamonds in 3 places", 1303, stock.get("minecraft:diamond") == null ? 0 : (int) stock.get("minecraft:diamond").count * 100 + stock.get("minecraft:diamond").places);
            expect(problems, "emeralds inside a box", 3, stock.get("minecraft:emerald") == null ? 0 : (int) stock.get("minecraft:emerald").count);
            expect(problems, "both boxes, in one place", 201, stock.get("minecraft:shulker_box") == null ? 0 : (int) stock.get("minecraft:shulker_box").count * 100 + stock.get("minecraft:shulker_box").places);
            expect(problems, "6 kinds", 6, stock.size());
            expect(problems, "without looking into boxes", 4, ContainerSearch.stock(level, from, 8, new ContainerSearch.Options(options.containers(), false, false, false)).size());
            ItemEntity one = drop(level, x + 0.3, y + 0.2, z - 2.5, new ItemStack(Items.GOLD_NUGGET, 5));
            ItemEntity two = drop(level, x + 0.7, y + 0.2, z - 2.5, new ItemStack(Items.GOLD_NUGGET, 3));
            stock = ContainerSearch.stock(level, from, 8, options);
            expect(problems, "8 nuggets on the ground in 1 place", 801, stock.get("minecraft:gold_nugget") == null ? 0
                    : (int) stock.get("minecraft:gold_nugget").count * 100 + stock.get("minecraft:gold_nugget").places);
            //#if MC >= 1.17
            one.discard();
            two.discard();
            //#else
            one.remove();
            two.remove();
            //#endif
            List<net.minecraft.network.chat.MutableComponent> lines = StockList.answer(stock, com.cosmiclogic.stashradar.StashRadarStock.ask("dia"), 0x55FF55);
            expect(problems, "the chat answer: " + lines.size() + " lines, " + lines.get(2).getString(), 1, lines.size() == 5
                    && lines.get(0).getString().equals("[Stash Radar] Within 8 blocks: " + stock.summary() + ".") && lines.get(2).getString().equals(" 13 Diamond in 3 places") ? 1 : 0);
            expect(problems, "nothing with that name", 3, StockList.answer(stock, com.cosmiclogic.stashradar.StashRadarStock.ask("zzz"), 0x55FF55).size());

            // 1.13.0: where does this go?
            problems.addAll(com.cosmiclogic.stashradar.StashRadarPlaces.selfTest());
            checks += 20;
            List<com.cosmiclogic.stashradar.StashRadarPlaces.Thing> toPut = new ArrayList<>();
            SimpleContainer bag = new SimpleContainer(36);
            bag.setItem(0, new ItemStack(Items.DIRT, 5));   // the hotbar stays
            bag.setItem(9, new ItemStack(Items.SPRUCE_LOG, 5));
            bag.setItem(10, new ItemStack(Items.DIAMOND, 60));
            bag.setItem(20, new ItemStack(Items.OAK_LOG, 10));
            bag.setItem(34, new ItemStack(Items.DIAMOND, 4));
            bag.setItem(35, new ItemStack(Items.BONE, 1));
            toPut.addAll(Places.carriedThings(bag, Places.FIRST, Places.LAST));
            expect(problems, "4 kinds in the inventory: " + toPut, 4, toPut.size());
            com.cosmiclogic.stashradar.StashRadarPlaces places = com.cosmiclogic.stashradar.StashRadarPlaces.plan(toPut, ContainerSearch.boxes(level, from, 8, options));
            List<String> put = Places.lines(places, from, 8);
            expect(problems, "where they go: " + put, 1, put.size() == 5 && put.get(0).equals("Your things go in 2 containers:")
                    && put.get(1).startsWith(" 64 Diamond in Chest at ") && put.get(2).startsWith(" 10 Oak Log, 5 Spruce Log in Barrel at ")
                    && put.get(3).equals(" Nothing like these is stored here: Bone.") && put.get(4).startsWith(" Most room: ") ? 1 : 0);
            expect(problems, "the typed item is the player's own one", 60, Places.item(bag, "Diamond").getCount());
            expect(problems, "an item they don't have", 1, Places.item(bag, "golden carrot").getItem() == Items.GOLDEN_CARROT && Places.item(bag, "no such thing").isEmpty() ? 1 : 0);

            // 1.7.0: a whole list in one search, read by the real command.
            List<String> listProblems = com.cosmiclogic.stashradar.StashRadarLists.selfTest();
            checks += 24;
            problems.addAll(listProblems);
            // 1.9.0: which slots of an open chest light up
            problems.addAll(com.cosmiclogic.stashradar.StashRadarSlots.selfTest());
            List<com.cosmiclogic.stashradar.search.SlotMatch> slots = com.cosmiclogic.stashradar.search.SlotMatch.of("all diamond, 64 oak log, #logs, ore box 32");
            checks += 4;
            expect(problems, "four things to light up", 4, slots.size());
            expect(problems, "their names", 1, slots.size() == 4 && slots.get(0).name.equals("Diamond") && slots.get(1).amount == 64 && slots.get(2).name.equals("#logs") ? 1 : 0);
            expect(problems, "a slot with oak logs matches the tag", 7, slots.size() == 4 ? slots.get(2).count(new ItemStack(Items.OAK_LOG, 7)) : 0);
            expect(problems, "a slot with dirt matches nothing", 0, slots.size() == 4 ? slots.get(0).count(new ItemStack(Items.DIRT)) + slots.get(2).count(new ItemStack(Items.DIRT)) + slots.get(3).count(new ItemStack(Items.DIRT)) : 1);
            com.cosmiclogic.stashradar.StashRadarLists.Parsed parsed = ListSearch.parse("diamond, 64 oak log, #logs, golden carrot, ore box 8");
            checks++;
            expect(problems, "list: 5 entries with range 8", 1, parsed.wants.size() == 5 && parsed.range == 8 && parsed.wants.get(1).amount == 64 ? 1 : 0);
            List<ListSearch.Entry> entries = new ArrayList<>();
            for (com.cosmiclogic.stashradar.StashRadarLists.Want want : parsed.wants) {
                entries.add(ListSearch.entry(server.createCommandSourceStack(), want));
            }
            checks++;
            expect(problems, "list: every entry is known", 0, Collections.frequency(entries, null));
            checks++;
            expect(problems, "list: names", 1, "Oak Log #logs Golden Carrot \"ore box\"".equals(entries.get(1).name.getString() + " " + entries.get(2).name.getString()
                    + " " + entries.get(3).name.getString() + " " + entries.get(4).name.getString()) ? 1 : 0);
            com.cosmiclogic.stashradar.StashRadarLists.Results found = ListSearch.search(level, from, entries, 8, options);
            checks++;
            expect(problems, "list: 13 diamonds, 6 oak logs, 6 #logs, no carrots, 1 ore box", 1, found.stored(0) == 13 && found.stored(1) == 6
                    && found.stored(2) == 6 && found.stored(3) == 0 && found.stored(4) == 1 ? 1 : 0);
            checks++;
            expect(problems, "list: the barrel has 3 of them and comes first", 1, found.best().size() == 3 && found.best().get(0).kinds() == 3
                    && found.best().get(0).where.equals("minecraft:barrel") ? 1 : 0);
            checks++;
            expect(problems, "list: a tag that doesn't exist is refused", 1, ListSearch.entry(server.createCommandSourceStack(),
                    new com.cosmiclogic.stashradar.StashRadarLists.Want("#no_such_tag_here", 0)) == null ? 1 : 0);

            SimpleContainer enderLike = new SimpleContainer(27);
            enderLike.setItem(3, new ItemStack(Items.DIAMOND, 9));
            enderLike.setItem(4, shulkerItemWith(new ItemStack(Items.DIAMOND, 2)));
            checks++;
            expect(problems, "ender chest count (with a shulker box item)", 11, ContainerSearch.count(enderLike, diamond, true));

            //#if MC >= 1.21.9
            place(level, new BlockPos(x, y, z - 2), com.cosmiclogic.stashradar.search.Ids.findBlock("minecraft:copper_chest").defaultBlockState(), placed).setItem(0, new ItemStack(Items.LAPIS_LAZULI, 3));
            checks++;
            expect(problems, "copper chests are searched by default", 3, total(ContainerSearch.search(level, from, ContainerSearch.of(Items.LAPIS_LAZULI), 8, options)));
            //#endif

            // Other dimensions: a chest in the Nether is found from the Nether, and never from the overworld.
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null) {
                nether.getChunk(0, 0);
                place(nether, new BlockPos(8, 100, 8), Blocks.CHEST.defaultBlockState(), placedNether).setItem(0, new ItemStack(Items.GOLD_INGOT, 9));
                checks++;
                expect(problems, "gold in a Nether chest, searched in the Nether", 9,
                        total(ContainerSearch.search(nether, new Vec3(8.5, 100.5, 5.5), ContainerSearch.of(Items.GOLD_INGOT), 8, options)));
                checks++;
                expect(problems, "the Nether chest is not found from the overworld", 0,
                        ContainerSearch.search(level, new Vec3(8.5, 100.5, 5.5), ContainerSearch.of(Items.GOLD_INGOT), 8, options).size());
            }

            // The glow through walls: the packets for the fake shulker can be built on this version.
            Glow.Ghost ghost = Glow.build(level, new BlockPos(x, y, z));
            checks++;
            expect(problems, "glow packets", 1, ghost.spawn.size() >= 1 && ghost.id != 0 ? 1 : 0);
            checks++;
            expect(problems, "outline points (1 result / 16 results)", 1,
                    Highlighter.outline(BlockPos.ZERO, 6).size() == 80 && Highlighter.outline(BlockPos.ZERO, 1).size() == 20 ? 1 : 0);

            // Commands parse (help, name search) for players and the console.
            for (String cmd : new String[]{"find", "find help", "find name \"ore box\" 8", "find #minecraft:logs", "find all", "find next", "find stop", "find list", "find list oak by:name r32 2", "find list data: r16", "find enchanted", "find enchanted sharpness 4 r32", "find damaged", "find damaged 50% r8", "find held", "find held 8", "find look 8", "find refill", "find refill 32", "find all diamond, 64 oak planks, #logs 32", "stashradar help"}) {
                checks++;
                expect(problems, "/" + cmd + " parses", 1, parses(server, cmd) ? 1 : 0);
            }

            // Plain rules: range, cooldown per player (never growing), config upgrade.
            StashRadarConfig c = new StashRadarConfig();
            checks++;
            expect(problems, "range rules", 1, StashRadarRules.range(-1, c) == 16 && StashRadarRules.range(64, c) == 32
                    && StashRadarRules.rangeWasLimited(64, c) && !StashRadarRules.rangeWasLimited(32, c) && StashRadarRules.range(8, c) == 8 ? 1 : 0);
            StashRadarRules.Cooldowns cd = new StashRadarRules.Cooldowns();
            UUID a = new UUID(1, 1), b = new UUID(2, 2), d = new UUID(3, 3);
            checks++;
            expect(problems, "cooldowns are per player", 1, cd.tryUse(a, 1000, 5000) == 0 && cd.tryUse(a, 2000, 5000) == 4000
                    && cd.tryUse(b, 2000, 5000) == 0 && cd.tryUse(a, 6000, 5000) == 0 ? 1 : 0);
            cd.tryUse(d, 60000, 5000);
            checks++;
            expect(problems, "old cooldowns are dropped (no leak)", 1, cd.size());
            StashRadarConfig old = new StashRadarConfig();
            old.containers = new ArrayList<>(Arrays.asList("minecraft:chest", "minecraft:barrel"));
            StashRadarConfig onlyBarrels = new StashRadarConfig();
            onlyBarrels.containers = new ArrayList<>(Collections.singletonList("minecraft:barrel"));
            checks++;
            expect(problems, "config upgrade adds copper chests, keeps the owner's choices", 1,
                    StashRadarRules.upgrade(old) && old.containers.contains("copper_chests") && old.containers.size() == 3
                            && StashRadarRules.upgrade(onlyBarrels) && !onlyBarrels.containers.contains("copper_chests")
                            && !StashRadarRules.upgrade(old) ? 1 : 0);
            checks++;
            expect(problems, "the loaded config is upgraded", 1,
                    StashRadar.config().configVersion == StashRadarRules.CONFIG_VERSION ? 1 : 0);

            // 1.2.0: every setting (works, bad value -> default, reset), files, limits, themes.
            com.cosmiclogic.stashradar.StashRadarSettingsTest st = com.cosmiclogic.stashradar.StashRadarSettingsTest.run(
                    com.cosmiclogic.logiclib.platform.Services.PLATFORM.getConfigDir());
            checks += st.checks();
            problems.addAll(st.problems());
            // Every particle type gives particle options on this version (missing ones become dust).
            for (String type : com.cosmiclogic.stashradar.StashRadarSettings.PARTICLES) {
                checks++;
                expect(problems, "particle " + type, 1,
                        com.cosmiclogic.stashradar.search.Particles.of(type, 0xFF8800, 1.3f) != null ? 1 : 0);
            }
            //#if MC >= 1.17
            checks++;
            expect(problems, "glow and spark particles exist here", 1,
                    "glow".equals(com.cosmiclogic.stashradar.search.Particles.available("glow")) ? 1 : 0);
            //#endif
            com.cosmiclogic.stashradar.StashRadarSettings.Look look = com.cosmiclogic.stashradar.StashRadarSettings.effective(
                    new StashRadarConfig(), new java.util.HashMap<String, String>());
            Highlighter.Plan plan = new Highlighter.Plan(look, 480, 500);
            checks++;
            expect(problems, "default highlight plan is 1.1.0's", 1, "dust".equals(plan.particle) && plan.size == 1.3f
                    && plan.rgb == 0x3CFF7A && plan.glow && plan.glowColor == 0xFFFFFF ? 1 : 0);
            look.style = "off";
            checks++;
            expect(problems, "outline off sends no particles", 1, new Highlighter.Plan(look, 480, 500).lastPoints == 0 ? 1 : 0);
            look.style = "lines";
            checks++;
            expect(problems, "lines style", 1, new Highlighter.Plan(look, 480, 500).spacing
                    == com.cosmiclogic.stashradar.StashRadarSettings.LINE_SPACING ? 1 : 0);
            checks++;
            expect(problems, "glow color team packet", 1,
                    Glow.colorPacket(Collections.singletonList(ghost.uuid), 6) != null && Glow.colorWorks(6) ? 1 : 0);
            checks++;
            expect(problems, "colored chat text and buttons build", 1, Text.of("x", 0xFF8800).getString().equals("x")
                    && Text.button("[x]", "/find settings", net.minecraft.ChatFormatting.GRAY).getString().equals("[x]")
                    && Text.data(PlayerSettings.HUD_KEY + "v1|Diamond|5|12|1,2,3,5").getString().startsWith("stashradar.hud|") ? 1 : 0);
            for (String cmd : new String[]{"find settings", "find settings reset", "find settings theme colorblind",
                    "find settings particleType flame", "find settings highlightColor #FF8800", "find settings sync highlightColor=#FF8800;outlineStyle=lines"}) {
                checks++;
                expect(problems, "/" + cmd + " parses", 1, parses(server, cmd) ? 1 : 0);
            }
        } catch (Throwable t) {
            problems.add("exception " + t);
        } finally {
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null) {
                clear(nether, placedNether);
            }
            clear(level, placed);
        }
        if (problems.isEmpty()) {
            StashRadar.LOG.info("Stash Radar self-test PASSED ({} checks)", checks);
            return 1;
        }
        for (String p : problems) {
            StashRadar.LOG.warn("Stash Radar self-test check FAILED: {}", p);
        }
        StashRadar.LOG.warn("Stash Radar self-test FAILED ({} of {})", problems.size(), checks);
        return 0;
    }

    private static void clear(ServerLevel level, List<BlockPos> placed) {
        for (BlockPos pos : placed) {
            try {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof Container) {
                    ((Container) be).clearContent();
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            } catch (Throwable ignored) {
                // best effort cleanup
            }
        }
    }

    private static boolean parses(MinecraftServer server, String command) {
        //#if MC >= 26.4
        try {
            return context(server, command).getCommand() != null;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return false;
        }
        //#else
        ParseResults<CommandSourceStack> pr = server.getCommands().getDispatcher().parse(command, server.createCommandSourceStack());
        return pr.getExceptions().isEmpty() && !pr.getReader().canRead() && pr.getContext().getCommand() != null;
        //#endif
    }

    //#if MC >= 26.4
    private static CommandContext<CommandSourceStack> context(MinecraftServer server, String command)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return server.getCommands().parseBox().parse(command,
                net.minecraft.commands.ParseContext.of(server.createCommandSourceStack())).unpack().getTopContext();
    }
    //#endif

    /** The real /find argument, parsed the way the server parses a player's command. */
    private static Predicate<ItemStack> predicate(MinecraftServer server, String command) throws Exception {
        //#if MC >= 26.4
        CommandContext<CommandSourceStack> ctx = context(server, command);
        //#else
        ParseResults<CommandSourceStack> pr = server.getCommands().getDispatcher().parse(command, server.createCommandSourceStack());
        CommandContext<CommandSourceStack> ctx = pr.getContext().build(command);
        //#endif
        return ItemPredicateArgument.getItemPredicate(ctx, "item");
    }

    private static ItemStack renamed(ItemStack stack, String name) {
        //#if MC >= 1.20.5
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        //#elif MC >= 1.19
        stack.setHoverName(Component.literal(name));
        //#else
        stack.setHoverName(new TextComponent(name));
        //#endif
        return stack;
    }

    private static net.minecraft.world.entity.Entity viewer(ServerLevel level, double x, double eyeY, double z) {
        net.minecraft.world.entity.decoration.ArmorStand stand = new net.minecraft.world.entity.decoration.ArmorStand(level, x, eyeY, z);
        stand.setPos(x, eyeY - stand.getEyeHeight(), z);
        // it looks along +z (since 26.4 a new one looks anywhere)
        //#if MC >= 1.17
        stand.setYRot(0);
        stand.setXRot(0);
        //#else
        stand.yRot = 0;
        stand.xRot = 0;
        //#endif
        stand.yRotO = 0;
        stand.xRotO = 0;
        stand.yHeadRot = 0;
        stand.yHeadRotO = 0;
        return stand;
    }

    /** With this enchantment on it (or in it, for a book). */
    private static ItemStack enchanted(MinecraftServer server, ItemStack stack, String id, int level) {
        //#if MC >= 1.21.2
        net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment = server.registryAccess()
                .lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).listElements().filter(h -> h.getRegisteredName().equals("minecraft:" + id)).findFirst().get();
        //#elif MC >= 1.21
        net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment = server.registryAccess()
                .registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).holders().filter(h -> h.getRegisteredName().equals("minecraft:" + id)).findFirst().get();
        //#elif MC >= 1.19.3
        net.minecraft.world.item.enchantment.Enchantment enchantment = net.minecraft.core.registries.BuiltInRegistries.ENCHANTMENT.get(net.minecraft.resources.ResourceLocation.tryParse("minecraft:" + id));
        //#else
        net.minecraft.world.item.enchantment.Enchantment enchantment = net.minecraft.core.Registry.ENCHANTMENT.get(net.minecraft.resources.ResourceLocation.tryParse("minecraft:" + id));
        //#endif
        //#if MC >= 1.20.5
        net.minecraft.world.item.enchantment.ItemEnchantments.Mutable on = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        on.set(enchantment, level);
        stack.set(stack.getItem() == Items.ENCHANTED_BOOK ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS, on.toImmutable());
        //#else
        net.minecraft.world.item.enchantment.EnchantmentHelper.setEnchantments(Collections.singletonMap(enchantment, level), stack);
        //#endif
        return stack;
    }

    private static ItemStack potion(boolean healing) {
        //#if MC >= 1.20.5
        return net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, healing
                ? net.minecraft.world.item.alchemy.Potions.HEALING : net.minecraft.world.item.alchemy.Potions.SWIFTNESS);
        //#else
        return net.minecraft.world.item.alchemy.PotionUtils.setPotion(new ItemStack(Items.POTION), healing
                ? net.minecraft.world.item.alchemy.Potions.HEALING : net.minecraft.world.item.alchemy.Potions.SWIFTNESS);
        //#endif
    }

    private static ItemEntity drop(ServerLevel level, double x, double y, double z, ItemStack stack) {
        ItemEntity e = new ItemEntity(level, x, y, z, stack);
        e.setNoGravity(true);
        e.setDeltaMovement(0, 0, 0);
        level.addFreshEntity(e);
        return e;
    }

    private static int maxY(ServerLevel level) {
        //#if MC >= 1.21.2
        return level.getMaxY();
        //#else
        return level.getMaxBuildHeight();
        //#endif
    }

    private static ItemStack shulkerItemWith(ItemStack content) {
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        //#if MC >= 1.20.5
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(Collections.singletonList(content)));
        //#else
        NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
        items.set(0, content);
        CompoundTag blockEntity = new CompoundTag();
        ContainerHelper.saveAllItems(blockEntity, items);
        shulker.getOrCreateTag().put("BlockEntityTag", blockEntity);
        //#endif
        return shulker;
    }

    private static Container place(ServerLevel level, BlockPos pos, BlockState state, List<BlockPos> placed) {
        level.setBlock(pos, state, 3);
        placed.add(pos);
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof Container) {
            return (Container) be;
        }
        throw new IllegalStateException("no container at " + pos);
    }

    private static int total(List<ContainerSearch.Hit> hits) {
        int t = 0;
        for (ContainerSearch.Hit h : hits) {
            t += h.count();
        }
        return t;
    }

    private static void expect(List<String> problems, String what, int expected, int actual) {
        if (expected != actual) {
            problems.add(what + ": expected " + expected + ", got " + actual);
        }
    }
}
