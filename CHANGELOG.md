## Stash Radar 1.13.0

### New
- **Where does this go?** Point at an item in your inventory and press the new key: the container that already has the most of it lights up, and the chat says how many are in there and how many more fit. It also works for the item in your hand (`/find place`) and for any item (`/find place oak planks`).
- **Put away your whole inventory:** Sneak + the key (or `/find place all`) sorts everything you carry, except your hotbar: "64 Cobblestone, 32 Dirt in Barrel", chest by chest.
- **Full chests are taken into account:** when the best chest has no room left, the rest goes to the next one. When nothing like it is stored yet, you get a chest with the same sort of things (other planks for planks), or the one with the most free slots.
- **One chest after the other:** click **[Take me from one to the next]** or type `/find next`. The line above your hotbar says what to put in, and as soon as it's in, the next container lights up.
- **Where does this go?** is a new key in Options → Controls, not bound at first. The commands work without it.

### Improved
- Different potions and tipped arrows are told apart, and a shulker box is never sent into a shulker box.
- `/find help` and tab completion know the new commands.

### Fixed
- Nothing was broken in 1.12.0 that we know of.

On a server, this needs Stash Radar (or Stash Radar Plugin) 1.13.0 or newer there.

## Stash Radar 1.12.0

### New
- **Search by enchantment:** where did that Mending book go? `/find enchanted mending` finds every book, tool and piece of armor with it, inside shulker boxes too.
- **With a level:** `/find enchanted sharpness 4` finds Sharpness IV or better. Roman numbers work too. `/find enchanted` finds everything that's enchanted.
- **See what's on it:** under each result the chat shows the item: "Diamond Sword: Sharpness IV, Unbreaking III, Mending".
- **Find gear that needs repairing:** `/find damaged` finds tools, weapons and armor with less than 25% left, and tells you how much is left. `/find damaged 50%` sets your own limit.
- **In the search screen:** type "mending", "sharp 4" or "worn out" and pick it like an item. Favorites, recent searches and "repeat last search" work with it.
- **In lists:** `/find all enchanted mending, enchanted silk touch, 64 torch` searches for all of it at once. (In a list, write the level as V or 5+.)

### Improved
- The matching slots light up when you open the chest, so you see at once which of the ten books has the right enchantment.
- Tab completion suggests the enchantments of your Minecraft version. Enchantments from other mods are found by typing their name.
- "protection" finds only Protection, not Fire or Blast Protection.

### Fixed
- Minecraft 1.12.2: `/find enchanted book` with a space finds the item, like on newer versions.

On a server, these searches need Stash Radar (or Stash Radar Plugin) 1.12.0 or newer there.

## Stash Radar 1.11.0

### New
- **Everything stored nearby, on one screen:** click **Storage** in the search screen (or bind the new key) and look through all your chests, barrels and shulker boxes as if they were one big chest: every item with its icon, how many there are and in how many places.
- **Click an item** and every container that has it lights up. **Shift+click** puts it on your list, so you can pick what you need for a build and search for all of it at once.
- **Find it fast:** type to filter the list, press Enter for the first one, and sort by amount, by name or by how many places it's spread over. "Most places first" shows what's worth tidying up.
- **How much room is left:** a bar shows how full your containers are, with the number of free slots.
- **`/find list` in chat**, no mod needed: ten items per page with buttons to turn the page and change the order, and every line can be clicked. `/find list wood` shows only items with "wood" in the name, `/find list r32` looks 32 blocks far.
- **Everything stored nearby**, a new key in Options → Controls, not bound at first.

### Improved
- Items inside shulker boxes and bundles, in item frames and on the ground are part of the list, following the server's own search settings.
- Turning pages doesn't read the containers again, and the list has its own wait time, so you can click an item right after opening it.
- Minecraft 1.12.2: wool colors, wood types and other items that share one id get a line each.

### Fixed
- Nothing was broken in 1.10.0 that we know of.

On a server, the Storage screen needs Stash Radar (or Stash Radar Plugin) 1.11.0 or newer there.

## Stash Radar 1.10.0

### New
- **From one chest to the next:** after a search, type `/find next` (or click **[Take me there]** in the chat, or press the new key) and only the nearest result stays lit. The line above your hotbar shows the way: "↗ 14 blocks, 5 up: 12 Diamond in Chest (2 more)". Once you're there, it says "Here".
- **Goes on by itself:** take the last item out and it sends you to the next container, until all of them are empty. Rather decide yourself? Turn off **Go on when empty** and use `/find next`.
- **Skips what's gone:** each container is counted again before you're sent there, so you don't walk to a chest that somebody emptied in the meantime.
- **Empty chests go dark:** after any search, a container stops glowing once you've taken everything you searched for, and the results HUD counts along.
- `/find stop` turns the highlight off early.
- **Two new settings**, for you and as the server's default: **Arrow to the next one** and **Go on when empty** (also in `/find settings`).
- **Next result**, a new key in Options → Controls, not bound at first.

### Improved
- `/find next` keeps the container lit for at least 30 seconds, so the light doesn't go out while you walk (servers with a lower limit keep theirs). If it does go out, `/find next` shows the same one again.
- Changes to the settings files are picked up while the game or server runs. No restart needed.
- Works with list searches (`/find all`) and without the mod on your game too.

### Fixed
- Minecraft 1.12.2: crash reports and server lists named an older version of the mod.

This version needs **LogicLib 0.8.0 or newer**. The CurseForge app updates it for you.

## Stash Radar 1.9.0

### New
- **See it right away in the chest:** open a chest after a search and the slots with that item light up. No more reading through 54 slots. Works in every container with slots, modded ones too, and on every server.
- **Inside boxes:** a shulker box or bundle that has the item inside gets a frame, so you know which one to open.
- **How many are here:** a line above the chest says "Diamond 5".
- **Lists show what's left to take:** after searching "64 oak planks, 32 torches", every item has its own color and the line counts down while you take things: "Oak Planks 40 (24 to go)". Once you carry enough, its slots go dark.
- **Any search counts:** the search screen, the keys and `/find` typed in chat.
- **New settings page "Slots in chests":** on or off, filled or just a frame, the color, how long after the search (2 minutes at first), your own slots too, and the line above the chest.

### Improved
- Repeating the last search with the key lights the slots up again.

### Fixed
- Nothing was broken in 1.8.0 that we know of.

## Stash Radar 1.8.0

### New
- **Point and search:** open your inventory or any chest, point at an item and press **K**. The chest closes and every nearby container with more of that item lights up.
- **Find what you're holding:** sneak and press **K** to search for the item in your hand. With empty hands it takes what you're looking at: a block, the item in an item frame or an item on the ground.
- **Refill your hotbar:** the new button in the search screen (and `/find refill`) looks for everything in your hotbar and off hand that isn't a full stack, all in one search, and tells you how many are missing.
- **Commands for everyone:** `/find held`, `/find look` and `/find refill`, each with an optional range. They work without the mod on your game too.
- **Two more keys** in Options → Controls, not bound at first: **Find what I hold or point at** and **Refill my hotbar**.

### Improved
- The empty search screen has buttons for the item in your hand and for your hotbar.
- Potions, tipped arrows and player heads are matched by their kind: holding a Potion of Healing doesn't find every other potion. On Minecraft 1.12.2 the same goes for wool, planks and dye colors.
- A renamed item in your hand finds all items of that kind, not only the ones with the same name.
- **Point and search** can be turned off in the settings screen (page "Behavior"). While you're typing in a text box, like the creative search or an anvil, K stays a letter.

### Fixed
- Minecraft 1.12.2: on a Forge server, your own look and the results HUD weren't used, because the game didn't notice that the server has Stash Radar. The server needs 1.8.0 too.
- Minecraft 1.12.2: the mod list showed 1.6.0 for Stash Radar 1.7.0.

## Stash Radar 1.7.0

### New
- **Search a whole list at once:** `/find all diamond, 64 oak planks, #logs` looks for up to 9 items, tags or names in one search. Every container with any of them lights up, and the answer has a line for each item: how many are nearby and where the nearest one is.
- **Say how many you need:** put a number in front, like `64 oak planks`. The answer counts what's nearby, what you carry and what's in your ender chest, and tells you what's missing: "40 nearby, you have 10, 14 of 64 missing". Handy before you start building.
- **Where to start:** if one container has several of the items, the answer names it first.
- **Make a list in the search screen:** Shift+click items (or right-click them while you're typing a name) to put them on your list, then press **Search all**. Type `64 oak` to ask for an amount. You can also type a whole list with commas in the search box.
- **Keep your lists:** a list shows up in your recent searches, and the star pins it like any other favorite. Shift+click a pinned list to change it.
- **Results HUD:** after a list search it shows every item with its count, like "Oak Planks 40/64".

### Improved
- Long names in the search screen are shortened instead of running into the text next to them.
- `/find help` explains lists. They work for players without the mod too, and on servers with Stash Radar Plugin 1.7.0 or newer.

### Fixed
- On Minecraft 26.3 and newer, Enter didn't pick the first match in the search screen. Now it does again.

## Stash Radar 1.6.0

### New
- **Color picker:** every color in the settings screen now has a **...** button. It opens sliders for hue, saturation and brightness, a box for the color code and Minecraft's 16 dye colors. The preview shows the outline, the glow, the chat text and the HUD in the color you're trying. **Done** keeps it, **Cancel** brings the old one back.

### Improved
- The picker is part of LogicLib, so this version needs **LogicLib 0.4.0 or newer**. The CurseForge app updates it for you.

### Fixed
- The **Theme** button in the settings screen changed its name but not the colors. Picking a theme now sets all six colors again.
- On Minecraft 1.12.2 the Mods list showed version 1.2.0 for every newer version. It now shows the right one.

## Stash Radar 1.5.0

### New
- **The results HUD works on Paper servers:** on a server with Stash Radar Plugin 1.5.0 or newer, the small results panel shows the item, how many, the nearest one's distance and direction, and the time left, just like on a server with the mod.
- **Your look comes along too:** colors, particle, sound and the rest that you picked in the mod's settings screen are used on those Paper servers. If you never changed anything in the mod, a look you made there with `/find settings` stays as it is.

### Improved
- Pressing **Reset to defaults** and **Save** also puts your look back to the server's defaults on Paper servers.

## Stash Radar 1.4.0

### New
- **Favorite searches:** click the star next to any item in the search screen (or next to a recent search) to pin it. Open the screen with an empty search box and your favorites are on top: one click searches for it. Click the star again to remove it.
- Favorites work for items, `#tags` and name searches, on every server, and stay after a restart (`config/stashradar-favorites.txt`, up to 50). They stay even if you turned recent searches off.

## Stash Radar 1.3.0

### New
- **Items on the ground:** a search now also finds items that were dropped nearby, for example after a creeper blew up a chest. They get the same outline and glow, and the chat answer says "3 containers and 1 spot on the ground". Items in the same block count as one spot.
- **Server owners:** `searchDroppedItems` in `config/stashradar.json` (or **Dropped items** in the settings screen) turns this off. It's on by default.

### Improved
- In the settings screen, the wait between searches moved to the world page with chat, sound and who may search.

## Stash Radar 1.2.2

### New
- **Minecraft 26.4 and 26.4.1** on Forge, NeoForge and Fabric, with everything the 26.3 version has. The two versions can't join each other's worlds, so each has its own file.

### Improved
- `/stashradar selftest` now says that it only runs from the server console, instead of looking like an unknown command.
- On 26.4 and newer, a changed `permissionLevel` applies fully after `/reload` or a restart, because Minecraft now fixes who can see a command when it loads.

## Stash Radar 1.2.1

### Fixed
- **Minecraft 26.3:** the search key was Page Up instead of **K**, because 26.3 changed how keys are numbered. New installs now use K. If you already played with Stash Radar on 26.3, your game saved Page Up: open Options → Controls → Key Binds and press **Reset** next to the Stash Radar search key.

## Stash Radar 1.2.0: make it yours

### New
- **Fabric:** Stash Radar now runs on Fabric too (Minecraft 1.16.5 to 26.3), next to Forge and NeoForge. Needs Fabric API and LogicLib. On Fabric the settings screen opens from Mod Menu (optional) or the search screen.
- **Your own look:** every player picks their own colors, outline and sounds. The server stores them, so they follow you on that server. It works without the mod too: `/find settings` shows a clickable menu in chat.
- **Colors:** outline, glow, chat and HUD colors, each as a hex code (`#FF8800`) or from 7 themes: Radar (default), **Color-blind safe** (orange and sky blue, easy to tell apart for every common kind of color blindness), High contrast, Ocean, Sunset, Berry and Mono.
- **Outline:** choose the particle (dust, end rod, flame, soul flame, happy villager, crit, glow, spark), its size and spacing, and how long the highlight stays. Or use **lines** (thin solid edges) or turn the outline **off** (glow and chat only).
- **Colored glow:** the glow through walls takes your glow color (Minecraft shows the nearest of its 16 colors).
- **Results HUD** (off by default): a small panel with the item, how many, the nearest one's distance and direction, and the time left. Pick the corner and offset, size, background and see-through level, which lines show, and a compact one-line mode. Needs the mod on the server too.
- **Sound:** a short sound when results come in, with a volume setting (off by default; only you hear it).
- **Settings screen** with pages, a **live preview** (outline, glow, chat answer and HUD) and **Reset to defaults**: Mods → Stash Radar → Config, or **Settings** in the search screen. Now on 1.12.2 too.
- **Server owner limits:** how often outlines are redrawn, the most particles per redraw, the longest highlight a player may pick, the glow switch, and whether players may choose their own look at all.
- On/off switches for the chat answer, recent searches, the glow, item frames, ender chest and searching inside items.

### Improved
- Values written as text that mean the right thing (`"20"`, `"off"`) are now understood, and an out-of-range value (like a range of 0) gives a warning in the log instead of being changed silently.
- Old configs keep working unchanged, and every default is exactly the same as in 1.1.0.
- Tests: every setting is now tested on every Minecraft version and loader, in a real server and in the real game (works, a bad value falls back to the default, reset works).

### Fixed
- One wrong-typed value in `config/stashradar.json` (for example `"range": "abc"`) made the whole file reset to the defaults. Now only that setting goes back to its default, with a warning saying which one and why; the rest of your settings stay.

## Stash Radar 1.1.0

### New
- **Search by name:** `/find name sword` finds every item with that text in its name, including renamed items and boxes ("Ore Box"). One click in the search screen.
- **Search by tag:** `/find #logs` finds a whole group of items (Minecraft 1.13+, so not on 1.12.2).
- **Glow through walls:** far-away results also get a glowing outline that shows through walls. Only the searching player sees it, and it works on vanilla clients too. It goes away when you get close, so the chest still opens normally.
- **Item frames:** items shown in item frames and glow item frames are found too.
- **Ender chest:** the answer also says how many you have in your own ender chest.
- **Copper chests** (Minecraft 1.21.9+) are searched by default. Older configs get them added automatically if they search chests.
- **Recent searches** in the search screen (empty box). Right-click one to remove it.
- **Repeat last search** key (not bound at first; set it in Controls).
- **Settings screen:** Mods → Stash Radar → Config, or **Settings** in the search screen (not on 1.12.2).
- `/find help` and `/stashradar help`.

### Improved
- The chat answer lists the 3 nearest containers with their coordinates and distance.
- If you ask for more than the server's max range, it tells you which range it used. "Nothing found" suggests a bigger range.
- Denser, clearer particle outline. When there are many results, the outline gets lighter so the connection stays light.
- The search screen tells you when the server doesn't have Stash Radar (or doesn't let you use `/find`).
- Tooltips on the search screen buttons, and every setting explained in the settings screen.
- Tab-complete for `/find` now also suggests tags.

### Fixed
- Forge 1.16.5 servers: `/find <item>` failed with an error instead of answering (it used a client-only name lookup).
- Minecraft 1.21.11 and 26.x: the mod's resource pack info gave an error at startup (`pack.mcmeta`), so its texts could be missing.
- Forge 1.21.11: used an old, deprecated way to register the key.
- The cooldown list kept every player who ever searched until the server restarted (a small memory leak).
- Asking for a range above the server's limit was cut down silently.

## Stash Radar 0.1.0: first release

"Where did I put my diamonds?" Search nearby containers for an item and see which ones have it.

- **Search screen** (key **K**): type part of an item name, pick it from the suggestions with icons, choose a range.
- **`/find <item> [range]`**: works for every player, vanilla clients included, with tab-complete.
- **Server-checked:** the server reads what's really inside chests, trapped chests, barrels and shulker boxes in loaded chunks. Nothing comes from the client, so it can't be used to peek.
- Looks one level into **shulker box items** (and bundles on newer versions).
- **Per-player outlines:** only the searcher sees the green particle boxes, plus a chat summary with the count, the nearest distance and direction.
- **Config** (`config/stashradar.json`): range, max range, cooldown, permission level, which containers (modded ones too), highlight time and color, outline limit. `/stashradar reload` for operators.
- Requires **LogicLib** 0.1.0 or newer.
