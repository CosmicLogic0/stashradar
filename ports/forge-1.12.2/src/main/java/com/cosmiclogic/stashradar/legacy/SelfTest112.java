package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarRules;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.util.EnumFacing;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ItemStackHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Console-only "/stashradar selftest" for 1.12.2, run by CI on a real dedicated server. Same 10 checks
 * as the other versions; 1.12.2 has no barrels, so a trapped chest takes the barrel's place.
 */
final class SelfTest112 {

    private SelfTest112() {
    }

    static int run(MinecraftServer server) {
        List<String> problems = new ArrayList<>();
        List<BlockPos> placed = new ArrayList<>();
        List<BlockPos> placedNether = new ArrayList<>();
        WorldServer world = server.getWorld(0);
        int checks = 0;
        try {
            BlockPos spawn = world.getSpawnPoint();
            // Middle of the spawn chunk: the test blocks stay in loaded spawn chunks (nothing to generate).
            int x = (spawn.getX() >> 4) * 16 + 8;
            int z = (spawn.getZ() >> 4) * 16 + 8;
            int y = 200;
            List<String> defaults = new StashRadarConfig().containers;   // not the server's own list

            // Chest: 7 diamonds + a shulker box ITEM holding 3 emeralds.
            IInventory chest = place(world, new BlockPos(x, y, z), Blocks.CHEST.getDefaultState(), placed);
            chest.setInventorySlotContents(0, new ItemStack(Items.DIAMOND, 7));
            chest.setInventorySlotContents(1, shulkerItemWith(new ItemStack(Items.EMERALD, 3)));
            // Shulker box block: 4 diamonds.
            place(world, new BlockPos(x - 2, y, z), Blocks.PURPLE_SHULKER_BOX.getDefaultState(), placed)
                    .setInventorySlotContents(0, new ItemStack(Items.DIAMOND, 4));
            // Trapped chest (the barrel's place; 1.12.2 has no barrels): 2 diamonds.
            place(world, new BlockPos(x + 2, y, z), Blocks.TRAPPED_CHEST.getDefaultState(), placed)
                    .setInventorySlotContents(0, new ItemStack(Items.DIAMOND, 2));
            // A dropper with diamonds: not searched by default.
            place(world, new BlockPos(x, y, z + 2), Blocks.DROPPER.getDefaultState(), placed)
                    .setInventorySlotContents(0, new ItemStack(Items.DIAMOND, 5));
            // A chest 20 blocks away: outside the normal range.
            place(world, new BlockPos(x + 20, y, z), Blocks.CHEST.getDefaultState(), placed)
                    .setInventorySlotContents(0, new ItemStack(Items.DIAMOND, 64));

            Vec3d from = new Vec3d(x + 0.5, y + 0.5, z - 3.5);
            List<ContainerSearch112.Hit> diamonds = ContainerSearch112.search(world, from, Items.DIAMOND, 8, defaults, true);
            checks++;
            expect(problems, "diamond containers (chest, trapped chest, shulker box; not the dropper)", 3, diamonds.size());
            checks++;
            expect(problems, "diamond count", 13, total(diamonds));
            checks++;
            expect(problems, "nearest container is the chest", 1, diamonds.isEmpty() || !diamonds.get(0).blockId.equals("minecraft:chest") ? 0 : 1);
            checks++;
            expect(problems, "emeralds inside a shulker box item", 3, total(ContainerSearch112.search(world, from, Items.EMERALD, 8, defaults, true)));
            checks++;
            expect(problems, "emeralds with item search off", 0, ContainerSearch112.search(world, from, Items.EMERALD, 8, defaults, false).size());
            checks++;
            expect(problems, "gold (not stored)", 0, ContainerSearch112.search(world, from, Items.GOLD_INGOT, 8, defaults, true).size());
            checks++;
            expect(problems, "only chests searched", 1,
                    ContainerSearch112.search(world, from, Items.DIAMOND, 8, Collections.singletonList("minecraft:chest"), true).size());
            checks++;
            expect(problems, "dropper added to the list", 4, ContainerSearch112.search(world, from, Items.DIAMOND, 8,
                    Arrays.asList("minecraft:chest", "minecraft:trapped_chest", "shulker_boxes", "minecraft:dropper"), true).size());
            checks++;
            expect(problems, "far chest with a 24 block range", 4, ContainerSearch112.search(world, from, Items.DIAMOND, 24, defaults, true).size());
            checks++;
            expect(problems, "direction to the chest", 1, ContainerSearch112.direction(from, new BlockPos(x, y, z)).equals("south") ? 1 : 0);

            // 1.1.0: names, item frames, ender chest, other dimensions, glow, rules, help.
            ItemStack oreBox = shulkerItemWith(new ItemStack(Items.IRON_INGOT, 5));
            oreBox.setStackDisplayName("Ore Box");
            chest.setInventorySlotContents(2, oreBox);
            checks++;
            expect(problems, "name search finds the renamed \"Ore Box\"", 1,
                    total(ContainerSearch112.search(world, from, ContainerSearch112.named("ore box"), 8, defaults, true, true, true)));
            checks++;
            expect(problems, "name search \"iron\" finds the iron inside it", 5,
                    total(ContainerSearch112.search(world, from, ContainerSearch112.named("iron"), 8, defaults, true, true, true)));

            // 1.8.0: more of what you hold or look at. A stand that isn't in the world looks south at the chest.
            chest.setInventorySlotContents(3, new ItemStack(Blocks.WOOL, 9, 11));
            chest.setInventorySlotContents(4, new ItemStack(Blocks.WOOL, 4, 14));
            checks++;
            expect(problems, "looking at the chest", 1, Pointed112.looked(world, viewer(world, x + 0.5, y + 0.5, z - 2.5)).getItem() == Item.getItemFromBlock(Blocks.CHEST) ? 1 : 0);
            checks++;
            expect(problems, "looking at nothing", 1, Pointed112.looked(world, viewer(world, x + 0.5, y + 4.5, z - 2.5)).isEmpty() ? 1 : 0);
            checks++;
            expect(problems, "blue wool finds blue wool only", 9,
                    total(ContainerSearch112.search(world, from, Pointed112.like(new ItemStack(Blocks.WOOL, 1, 11)), 8, defaults, true, true, true)));
            ItemStack shiny = new ItemStack(Items.DIAMOND).setStackDisplayName("Shiny");
            checks++;
            expect(problems, "a renamed diamond in the hand finds every diamond", 13,
                    total(ContainerSearch112.search(world, from, Pointed112.like(shiny), 8, defaults, true, true, true)));
            checks++;
            expect(problems, "wool needs its name, diamonds don't", 1, Pointed112.needsName(new ItemStack(Blocks.WOOL)) && !Pointed112.needsName(shiny) ? 1 : 0);

            EntityItemFrame frame = new EntityItemFrame(world, new BlockPos(x - 2, y + 2, z), EnumFacing.NORTH);
            frame.setDisplayedItem(new ItemStack(Items.CLOCK));
            world.spawnEntity(frame);
            try {
                List<ContainerSearch112.Hit> clocks = ContainerSearch112.search(world, from, ContainerSearch112.of(Items.CLOCK), 8, defaults, true, true, true);
                checks++;
                expect(problems, "clock in an item frame", 1, clocks.size() == 1 && clocks.get(0).blockId.equals("item_frame") ? 1 : 0);
                checks++;
                expect(problems, "item frames off", 0, ContainerSearch112.search(world, from, ContainerSearch112.of(Items.CLOCK), 8, defaults, true, false, false).size());
            } finally {
                frame.setDead();
            }

            // 1.3.0: items lying on the ground. Two stacks in one block are one result; a shulker box item counts what's inside.
            List<EntityItem> drops = new ArrayList<>();
            drops.add(drop(world, x + 0.3, y + 0.2, z - 2.5, new ItemStack(Items.GOLD_NUGGET, 5)));
            ItemStack lucky = new ItemStack(Items.GOLD_NUGGET, 3);
            lucky.setStackDisplayName("Lucky");
            drops.add(drop(world, x + 0.7, y + 0.2, z - 2.5, lucky));
            drops.add(drop(world, x - 1.5, y + 0.2, z - 2.5, shulkerItemWith(new ItemStack(Items.GOLD_NUGGET, 2))));
            try {
                java.util.function.Predicate<ItemStack> nugget = ContainerSearch112.of(Items.GOLD_NUGGET);
                List<ContainerSearch112.Hit> ground = ContainerSearch112.search(world, from, nugget, 8, defaults, true, true, true);
                checks++;
                expect(problems, "dropped items: 2 spots", 2, ground.size());
                checks++;
                expect(problems, "dropped items: 10 in total", 10, total(ground));
                checks++;
                expect(problems, "dropped items are marked as on the ground", 2, ContainerSearch112.onGround(ground));
                checks++;
                expect(problems, "dropped items turned off", 0, ContainerSearch112.search(world, from, nugget, 8, defaults, true, true, false).size());
                checks++;
                expect(problems, "dropped items found by name", 3,
                        total(ContainerSearch112.search(world, from, ContainerSearch112.named("lucky"), 8, defaults, true, true, true)));
            } finally {
                for (EntityItem e : drops) {
                    e.setDead();
                }
            }

            // 1.12.0: by enchantment and by wear
            problems.addAll(com.cosmiclogic.stashradar.StashRadarGear.selfTest());
            checks += 24;
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.addEnchantment(net.minecraft.init.Enchantments.SHARPNESS, 4);
            sword.setItemDamage(sword.getMaxDamage() - 100);
            chest.setInventorySlotContents(5, sword);
            ItemStack book = net.minecraft.item.ItemEnchantedBook.getEnchantedItemStack(new net.minecraft.enchantment.EnchantmentData(net.minecraft.init.Enchantments.MENDING, 1));
            chest.setInventorySlotContents(6, book);
            for (String[] c : new String[][]{{"enchanted", "2"}, {"enchanted sharpness", "1"}, {"enchanted sharpness 4", "1"}, {"enchanted sharpness 5", "0"},
                    {"enchanted mending", "1"}, {"enchanted thorns", "0"}, {"damaged", "1"}, {"damaged 5%", "0"}}) {
                expect(problems, c[0], Integer.parseInt(c[1]), total(ContainerSearch112.search(world, from, Gear112.of(
                        com.cosmiclogic.stashradar.StashRadarGear.parse(c[0])), 8, defaults, true, true, true)));
            }
            com.cosmiclogic.stashradar.StashRadarGear sharp = com.cosmiclogic.stashradar.StashRadarGear.parse("enchanted sharpness");
            List<ContainerSearch112.Hit> swords = ContainerSearch112.search(world, from, Gear112.of(sharp), 8, defaults, true, true, true);
            String detail = swords.isEmpty() ? "" : FindCommand112.detail(world, swords.get(0), sharp, true);
            expect(problems, "what's on the sword: " + detail, 1, detail.equals("Diamond Sword: Sharpness IV") ? 1 : 0);
            expect(problems, "\"enchanted book\" is the item", 1, Gear112.parse("enchanted book") == null && Gear112.parse("enchanted mending") != null ? 1 : 0);
            List<com.cosmiclogic.stashradar.StashRadarLists.Want> gearList = FindCommand112.parse("enchanted mending, 2 damaged, enchanted book 8").wants;
            com.cosmiclogic.stashradar.StashRadarConfig gearConfig = new com.cosmiclogic.stashradar.StashRadarConfig();
            com.cosmiclogic.stashradar.StashRadarLists.Results gearFound = FindCommand112.search(world, from, gearList, 8, gearConfig);
            expect(problems, "list: gear and an item", 111, gearList.size() == 3 ? gearFound.stored(0) * 100 + gearFound.stored(1) * 10 + gearFound.stored(2) : 0);
            chest.setInventorySlotContents(5, ItemStack.EMPTY);
            chest.setInventorySlotContents(6, ItemStack.EMPTY);

            // 1.11.0: everything stored nearby
            problems.addAll(com.cosmiclogic.stashradar.StashRadarStock.selfTest());
            checks += 30;
            com.cosmiclogic.stashradar.StashRadarStock stock = ContainerSearch112.stock(world, from, 8, defaults, true, true, true);
            expect(problems, "13 diamonds stored", 13, stock.get("minecraft:diamond") == null ? 0 : (int) stock.get("minecraft:diamond").count);
            expect(problems, "in as many places as a search finds them", ContainerSearch112.search(world, from, ContainerSearch112.of(Items.DIAMOND), 8, defaults, true, true, true).size(),
                    stock.get("minecraft:diamond") == null ? 0 : stock.get("minecraft:diamond").places);
            expect(problems, "free slots counted", 1, stock.containers > 0 && stock.slots == stock.containers * 27 && stock.free < stock.slots ? 1 : 0);
            List<net.minecraft.util.text.ITextComponent> lines = FindCommand112.answer(stock, com.cosmiclogic.stashradar.StashRadarStock.ask("diamond"), net.minecraft.util.text.TextFormatting.GREEN);
            expect(problems, "the chat answer: " + lines.get(2).getUnformattedText(), 1, lines.size() == 5 && lines.get(2).getUnformattedText().startsWith(" 13 Diamond in ") ? 1 : 0);
            // 1.13.0: where does this go?
            problems.addAll(com.cosmiclogic.stashradar.StashRadarPlaces.selfTest());
            checks += 18;
            net.minecraft.inventory.InventoryBasic bag = new net.minecraft.inventory.InventoryBasic("bag", false, 36);
            bag.setInventorySlotContents(0, new ItemStack(Items.BONE, 5));   // the hotbar stays
            bag.setInventorySlotContents(9, new ItemStack(Items.DIAMOND, 60));
            bag.setInventorySlotContents(34, new ItemStack(Items.DIAMOND, 4));
            bag.setInventorySlotContents(35, new ItemStack(Items.WHEAT_SEEDS, 1));
            com.cosmiclogic.stashradar.StashRadarPlaces places = com.cosmiclogic.stashradar.StashRadarPlaces.plan(
                    Places112.carriedThings(bag, Places112.FIRST, Places112.LAST), ContainerSearch112.boxes(world, from, 8, defaults));
            List<String> put = Places112.lines(places, from, 8);
            expect(problems, "where they go: " + put, 1, put.size() == 4 && put.get(0).equals("Your things go in 1 container:")
                    && put.get(1).startsWith(" 64 Diamond in ") && put.get(2).startsWith(" Nothing like these is stored here: ") && put.get(3).startsWith(" Most room: ") ? 1 : 0);
            expect(problems, "the typed item is the player's own one", 60, Places112.item(bag, "Diamond").getCount());
            com.cosmiclogic.stashradar.StashRadarStock wool = new com.cosmiclogic.stashradar.StashRadarStock(8, 0);
            wool.add("minecraft:wool@14", Pointed112.name(ContainerSearch112.stackOf("minecraft:wool@14")), 5, "a");
            expect(problems, "red wool is told apart: " + wool.get("minecraft:wool@14").name, 1, "name Red Wool".equals(ContainerSearch112.query(wool.get("minecraft:wool@14"))) ? 1 : 0);

            // 1.10.0: from one result to the next, counting a place again
            problems.addAll(com.cosmiclogic.stashradar.StashRadarRoute.selfTest());
            checks += 26;
            java.util.function.Predicate<ItemStack> gems = ContainerSearch112.of(Items.DIAMOND);
            java.util.function.Predicate<ItemStack> nuggets = ContainerSearch112.of(Items.GOLD_NUGGET);
            expect(problems, "diamonds still in the chest", 7, ContainerSearch112.countAt(world, new BlockPos(x, y, z), "minecraft:chest", gems, true));
            expect(problems, "no diamonds where no chest is", 0, ContainerSearch112.countAt(world, new BlockPos(x, y + 1, z), "minecraft:chest", gems, true));
            expect(problems, "a chunk that isn't loaded", -1, ContainerSearch112.countAt(world, new BlockPos(20_000_000, y, z), "minecraft:chest", gems, true));
            EntityItem pile = drop(world, x + 0.3, y + 0.2, z - 2.5, new ItemStack(Items.GOLD_NUGGET, 5));
            expect(problems, "the pile on the ground", 5, ContainerSearch112.countAt(world, new BlockPos(x, y, z - 3), StashRadarRules.GROUND, nuggets, true));
            pile.setDead();
            expect(problems, "picked up", 0, ContainerSearch112.countAt(world, new BlockPos(x, y, z - 3), StashRadarRules.GROUND, nuggets, true));
            net.minecraftforge.fml.common.ModContainer mod = net.minecraftforge.fml.common.Loader.instance().getIndexedModList().get("stashradar");
            checks++;
            expect(problems, "the version is the same everywhere (" + mod.getVersion() + ", " + mod.getMetadata().version + ")", 1,
                    mod.getVersion().equals(mod.getMetadata().version) ? 1 : 0);

            // 1.7.0: a whole list in one search.
            checks += 24;
            problems.addAll(com.cosmiclogic.stashradar.StashRadarLists.selfTest());
            problems.addAll(com.cosmiclogic.stashradar.StashRadarSlots.selfTest());   // 1.9.0
            StashRadarConfig listConfig = new StashRadarConfig();
            com.cosmiclogic.stashradar.StashRadarLists.Parsed parsed = FindCommand112.parse("diamond, 64 iron ingot, golden carrot, ore box 8");
            checks++;
            expect(problems, "list: 4 entries with range 8", 1, parsed.wants.size() == 4 && parsed.range == 8 && parsed.wants.get(1).amount == 64 ? 1 : 0);
            checks++;
            expect(problems, "list: names", 1, "Iron Ingot Golden Carrot \"ore box\"".equals(FindCommand112.name(parsed.wants.get(1)) + " "
                    + FindCommand112.name(parsed.wants.get(2)) + " " + FindCommand112.name(parsed.wants.get(3))) ? 1 : 0);
            com.cosmiclogic.stashradar.StashRadarLists.Results found = FindCommand112.search(world, from, parsed.wants, 8, listConfig);
            checks++;
            expect(problems, "list: 13 diamonds, 5 iron, no carrots, 1 ore box", 1, found.stored(0) == 13 && found.stored(1) == 5
                    && found.stored(2) == 0 && found.stored(3) == 1 ? 1 : 0);
            checks++;
            expect(problems, "list: the chest has 3 of them and comes first", 1, found.best().size() == 3 && found.best().get(0).kinds() == 3
                    && found.best().get(0).where.equals("minecraft:chest") ? 1 : 0);

            InventoryBasic enderLike = new InventoryBasic("ender", false, 27);
            enderLike.setInventorySlotContents(3, new ItemStack(Items.DIAMOND, 9));
            enderLike.setInventorySlotContents(4, shulkerItemWith(new ItemStack(Items.DIAMOND, 2)));
            checks++;
            expect(problems, "ender chest count (with a shulker box item)", 11, ContainerSearch112.count(enderLike, ContainerSearch112.of(Items.DIAMOND), true));

            WorldServer nether = server.getWorld(-1);
            if (nether != null) {
                nether.getChunkProvider().provideChunk(0, 0);
                place(nether, new BlockPos(8, 100, 8), Blocks.CHEST.getDefaultState(), placedNether).setInventorySlotContents(0, new ItemStack(Items.GOLD_INGOT, 9));
                checks++;
                expect(problems, "gold in a Nether chest, searched in the Nether", 9,
                        total(ContainerSearch112.search(nether, new Vec3d(8.5, 100.5, 5.5), ContainerSearch112.of(Items.GOLD_INGOT), 8, defaults, true, true, true)));
                checks++;
                expect(problems, "the Nether chest is not found from the overworld", 0,
                        ContainerSearch112.search(world, new Vec3d(8.5, 100.5, 5.5), ContainerSearch112.of(Items.GOLD_INGOT), 8, defaults, true, true, true).size());
            }

            Glow112.Ghost ghost = Glow112.build(world, new BlockPos(x, y, z));
            checks++;
            expect(problems, "glow packets", 1, ghost.spawn.size() == 2 && ghost.id != 0 ? 1 : 0);
            checks++;
            expect(problems, "outline points (1 result / 16 results)", 1,
                    Highlighter112.outline(BlockPos.ORIGIN, 6).size() == 80 && Highlighter112.outline(BlockPos.ORIGIN, 1).size() == 20 ? 1 : 0);

            StashRadarConfig c = new StashRadarConfig();
            checks++;
            expect(problems, "range rules", 1, StashRadarRules.range(-1, c) == 16 && StashRadarRules.range(64, c) == 32
                    && StashRadarRules.rangeWasLimited(64, c) && StashRadarRules.range(8, c) == 8 ? 1 : 0);
            StashRadarRules.Cooldowns cd = new StashRadarRules.Cooldowns();
            UUID a = new UUID(1, 1), b = new UUID(2, 2), d = new UUID(3, 3);
            checks++;
            expect(problems, "cooldowns are per player", 1, cd.tryUse(a, 1000, 5000) == 0 && cd.tryUse(a, 2000, 5000) == 4000
                    && cd.tryUse(b, 2000, 5000) == 0 && cd.tryUse(a, 6000, 5000) == 0 ? 1 : 0);
            cd.tryUse(d, 60000, 5000);
            checks++;
            expect(problems, "old cooldowns are dropped (no leak)", 1, cd.size());
            checks++;
            expect(problems, "the loaded config is upgraded", 1, StashRadar.config().configVersion == StashRadarRules.CONFIG_VERSION ? 1 : 0);
            checks++;
            expect(problems, "/find help runs", 1, server.getCommandManager().executeCommand(server, "find help") > 0 ? 1 : 0);
            checks++;
            expect(problems, "/stashradar help runs", 1, server.getCommandManager().executeCommand(server, "stashradar help") > 0 ? 1 : 0);

            // 1.2.0: every setting (works, bad value -> default, reset), files, limits, themes (shared checks).
            com.cosmiclogic.stashradar.StashRadarSettingsTest st = com.cosmiclogic.stashradar.StashRadarSettingsTest.run(
                    com.cosmiclogic.logiclib.platform.Services.PLATFORM.getConfigDir());
            checks += st.checks();
            problems.addAll(st.problems());
            com.cosmiclogic.stashradar.StashRadarSettings.Look look = com.cosmiclogic.stashradar.StashRadarSettings.effective(
                    new com.cosmiclogic.stashradar.StashRadarConfig(), new java.util.HashMap<String, String>());
            Highlighter112.Plan plan = new Highlighter112.Plan(look, 480, 500);
            checks++;
            expect(problems, "default plan is 1.1.0's (dust, every 10 ticks)", 1, "dust".equals(plan.particle) && plan.everyTicks == 10
                    && plan.rgb == 0x3CFF7A && plan.glowColor == 0xFFFFFF ? 1 : 0);
            for (String type : com.cosmiclogic.stashradar.StashRadarSettings.PARTICLES) {
                checks++;
                expect(problems, "particle " + type + " has a 1.12.2 particle", 1, Highlighter112.particle(type) != null ? 1 : 0);
            }
            checks++;
            expect(problems, "glow color team packet", 1, Glow112.colorPacket(java.util.Collections.singletonList("x"), 6) != null ? 1 : 0);
            checks++;
            expect(problems, "/find settings works from the console (players only message)", 1,
                    server.getCommandManager().executeCommand(server, "find settings") > 0 ? 1 : 0);
        } catch (Throwable t) {
            problems.add("exception " + t);
        } finally {
            if (server.getWorld(-1) != null) {
                clear(server.getWorld(-1), placedNether);
            }
            clear(world, placed);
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

    private static void clear(WorldServer world, List<BlockPos> placed) {
        for (BlockPos pos : placed) {
            try {
                TileEntity te = world.getTileEntity(pos);
                if (te instanceof IInventory) {
                    ((IInventory) te).clear();
                }
                world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
            } catch (Throwable ignored) {
                // best effort cleanup
            }
        }
    }

    private static net.minecraft.entity.Entity viewer(WorldServer world, double x, double eyeY, double z) {
        net.minecraft.entity.item.EntityArmorStand stand = new net.minecraft.entity.item.EntityArmorStand(world, x, eyeY, z);
        stand.setPosition(x, eyeY - stand.getEyeHeight(), z);
        return stand;
    }

    private static EntityItem drop(WorldServer world, double x, double y, double z, ItemStack stack) {
        EntityItem e = new EntityItem(world, x, y, z, stack);
        e.setNoGravity(true);
        e.motionX = e.motionY = e.motionZ = 0;
        world.spawnEntity(e);
        return e;
    }

    private static ItemStack shulkerItemWith(ItemStack content) {
        ItemStack shulker = new ItemStack(Item.getItemFromBlock(Blocks.PURPLE_SHULKER_BOX));
        NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
        items.set(0, content);
        NBTTagCompound blockEntity = new NBTTagCompound();
        ItemStackHelper.saveAllItems(blockEntity, items);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("BlockEntityTag", blockEntity);
        shulker.setTagCompound(tag);
        return shulker;
    }

    private static IInventory place(WorldServer world, BlockPos pos, IBlockState state, List<BlockPos> placed) {
        world.setBlockState(pos, state, 3);
        placed.add(pos);
        TileEntity te = world.getTileEntity(pos);
        if (te instanceof IInventory) {
            return (IInventory) te;
        }
        throw new IllegalStateException("no container at " + pos);
    }

    private static int total(List<ContainerSearch112.Hit> hits) {
        int t = 0;
        for (ContainerSearch112.Hit h : hits) {
            t += h.count;
        }
        return t;
    }

    private static void expect(List<String> problems, String what, int expected, int actual) {
        if (expected != actual) {
            problems.add(what + ": expected " + expected + ", got " + actual);
        }
    }
}
