![Stash Radar](https://raw.githubusercontent.com/CosmicLogic0/stashradar/main/docs/images/header.png)

**Stop opening every chest. Just ask the radar.**

⚠️ Requires [LogicLib](https://www.curseforge.com/minecraft/mc-mods/logiclib) 0.8.0 or newer

**Forge · NeoForge · Fabric · Paper plugin**

You know the diamonds are *somewhere*. Twenty chests, three barrels and a wall of shulker boxes later, you still haven't found them. **Stash Radar finds them for you.** Type the item, and every nearby container that has it lights up.

---

🧩 **Works with modded containers too.** Add any modded chest or crate to the config and it gets searched like a vanilla one.

## 🔥 What it does

### 📡 Search screen
Press **K**, start typing, pick the item from the list (with icons). Enter picks the first match. Choose how far to search with the **Range** button. With an empty box it shows your **recent searches** (right-click one to remove it).

### ✨ Search by enchantment, or for worn-out gear
`/find enchanted mending` finds every book, tool and armor piece with Mending. `/find enchanted sharpness 4` wants level IV or better, and the answer shows **what's on the item**. `/find damaged` finds gear that needs repairing. In the search screen just type "mending" or "sharp 4".

### 📦 Everything stored nearby, on one screen
Click **Storage** in the search screen and look through all your chests, barrels and shulker boxes **as if they were one big chest**: icons, amounts, how many places each item is in, and **how many slots are still free**. Filter by name, sort it, click an item to light up where it is. In chat, `/find list` does the same without the mod.

### 🧭 From one chest to the next
`/find next` takes you to the nearest result with an **arrow and the distance above your hotbar**. Take the items out and it goes on to the next one by itself, until everything is collected. Emptied chests stop glowing.

### 🗃️ Where does this go?
Back from mining with a full inventory? `/find place all` lights up **the chests where everything belongs**: the ones that already have it and still have room. `/find next` leads you from one to the next and says what to put in: "put 64 Cobblestone in Barrel". Or point at a single item and press the key.

### 💡 Lit slots in the chest
Open a chest after a search and the slots with your item **light up**, with the count above the chest. Shulker boxes and bundles that have it inside get a frame. Searched for a list? Every item gets its own color, and the line tells you what's left to take: "Oak Planks 40 (24 to go)".

### 👆 Point at an item and press K
Works in your inventory and in any chest: point at an item, press **K**, and every nearby container with more of it lights up. **Sneak + K** does the same for the item in your hand, or for the block or item frame you're looking at.

### 🎒 Refill your hotbar
Out of torches, low on food and blocks? One click on **Refill my hotbar** (or `/find refill`) looks for everything in your hotbar that isn't a full stack and tells you how many are missing.

### ⭐ Favorite searches
Click the star next to any item or recent search to pin it. Your favorites sit on top of the empty search screen on every server: one click searches again.

### 📝 Search a whole list at once
Building something? Shift+click items in the search screen to make a list, or type `/find all diamond, 64 oak planks, #logs`. Everything lights up in one go, and you see what's **still missing**: "40 nearby, you have 10, 14 of 64 missing". Pin the list with the star to use it again.

### 🔤 Search by name or tag
Not sure what it's called? `/find name sword` finds every item with "sword" in its name, **renamed items and boxes too** ("Ore Box"). `/find #logs` finds a whole group of items. Both are one click away in the search screen.

### ✨ Outlines only you can see, even through walls
Every container that has the item gets a particle outline. Containers farther away also **glow through walls**, so you can see which room they're in. Only you see it, and it works even for players without the mod.

### 🧭 "Nearest: 6 blocks north-east"
A chat line tells you how many you have, in how many containers, and which way the nearest one is. The three nearest containers are listed with their coordinates.

### 💥 Items on the ground
Creeper blew up your storage room? Dropped items nearby are found and outlined too, and the answer says "3 containers and 1 spot on the ground".

### 📦 Looks inside shulker boxes, item frames and your ender chest
Shulker boxes **and** shulker box items stored in chests count too (plus bundles). Items shown in **item frames** are found as well, and the answer tells you how many are in your **ender chest**. Copper chests (Minecraft 1.21.9+) are searched too.

### 🛡️ Checked by the server
The server reads what's really inside the containers. Your game never sends a list of chest contents, so Stash Radar can't be used to peek or cheat, and results are always up to date. No need to open every chest once first like client-side finders.

### 🌍 Players without the mod can use it too
On a server with Stash Radar, anyone can type `/find diamond`, even with a vanilla client. Tab-complete suggests item names and tags. `/find help` explains everything in the game. If you join a server **without** Stash Radar, the search screen tells you so.

### 🎨 Make it yours
Every player picks their **own look**: outline, glow and chat colors (any hex code like `#FF8800`, or a theme, including a **color-blind safe** one), the **particle** (dust, end rod, flame, soul flame, happy villager, crit, glow, spark), its **size** and **spacing**, how long the highlight stays, or **thin lines** instead, or no outline at all. Turn on a **sound** with your own volume. All of it works without the mod too: `/find settings` shows a clickable menu in chat.

### 📊 Results HUD
Turn on a small panel that shows what you found, how many, the nearest one's distance and direction, and the time left. Pick the corner, offset, size, background and see-through level, which lines show, or a compact one-line mode. It also works on Paper servers with **Stash Radar Plugin 1.5.0** or newer, and your own colors and particles come along.

### 🖥️ Settings screen with a live preview
Mods → Stash Radar → Config (on Fabric: Mod Menu), or **Settings** in the search screen. Change anything and see it right away in the preview: the outline, the glow, the chat answer and the HUD. Every color has a **...** button that opens a color picker with sliders and Minecraft's 16 dye colors. **Reset to defaults** puts everything back.

### ⚙️ You decide the rules
Range, max range, cooldown, who can use it, which containers are searched, the default look for everyone, how often outlines are redrawn, the particle limit, the longest highlight players may pick, and whether players may pick their own look at all: all in `config/stashradar.json`, or in the settings screen for single-player and LAN worlds. A bad value never breaks anything: that one setting goes back to its default and the log says why. It only searches chunks that are already loaded, so it never slows the server down by loading the world.

## 🎮 Controls
- **K**: open the search screen
- **K while pointing at an item** in an inventory or chest: find more of it
- **Sneak + K**: find more of what you hold (or look at)
- **Repeat last search**, **Next result**, **Find what I hold or point at**, **Refill my hotbar** and **Where does this go?**: more keys, not bound at first. Set them in Options → Controls → Key Binds.
- `/find diamond` or `/find diamond 32`: search from chat (everyone, vanilla clients too)
- `/find name sword`: search item names
- `/find #logs`: search a tag (Minecraft 1.13+)
- `/find all diamond, 64 oak planks`: search up to 9 things at once
- `/find held`, `/find look`, `/find refill`: the item in your hand, what you look at, and what your hotbar is running low on
- `/find enchanted mending`, `/find enchanted sharpness 4`, `/find damaged`: by enchantment, or gear that needs repairing
- `/find list`, `/find list wood`: everything stored nearby and the free space
- `/find place`, `/find place all`: where the item in your hand, or everything in your inventory, belongs
- `/find next`: after a search, on to the next container; `/find stop` turns the highlight off
- **Shift+click** in the search screen: add an item to your list
- `/find settings`: your own colors, particles and sounds (clickable, works without the mod)
- `/find help`: all of the above, in the game
- `/stashradar reload`: reload the config (operators)

## 📦 Requirements
- **Forge:** Minecraft 1.12.2, 1.16.5, 1.18.2, 1.19.2, 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3, 26.4, 26.4.1
- **NeoForge:** Minecraft 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3, 26.4, 26.4.1
- **Fabric:** Minecraft 1.16.5, 1.18.2, 1.19.2, 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3, 26.4, 26.4.1. Needs **[Fabric API](https://www.curseforge.com/minecraft/mc-mods/fabric-api)**. The settings screen opens from [Mod Menu](https://www.curseforge.com/minecraft/mc-mods/modmenu) (optional) or the search screen.
- Every version is tested in a real game and on a real server before it goes up.
- **Minecraft 1.12.2:** no item tags (Minecraft added them in 1.13), and particles have one size there.
- **Running a Paper server?** Get **Stash Radar Plugin** here: https://www.curseforge.com/minecraft/bukkit-plugins/stash-radar
- **Requires [LogicLib](https://www.curseforge.com/minecraft/mc-mods/logiclib) 0.8.0 or newer** (shared code for my mods). The mod won't start without it.
- Install on the **server** for searching. Install on the **client** too for the search screen (K). Singleplayer: just install it.
- Pick the file for your Minecraft version and loader on the Files tab.

Source and bug reports: https://github.com/CosmicLogic0/stashradar

---

## ❤️ Support the mod
![Help keep this mod alive](https://raw.githubusercontent.com/CosmicLogic0/stashradar/main/docs/images/donate.png)

Stash Radar is free. Donations keep the mod up to date with fixes, new Minecraft versions and new features. [Donate with PayPal](https://www.paypal.com/paypalme/DylanEMason) - any amount helps. Thank you!

---

## 🎮 Play on the creator's server
**Logic Survival** (`play.logicsurvival.fyi`) is the survival server run by the maker of this mod. **Heads up:** this mod adds Logic Survival to the **end** of your Multiplayer server list **one time only**. If you delete it, it won't come back, not from this mod and not from any of my other mods. Don't want it at all? Set `addCreatorServer = false` in the config. Modpack makers can turn it off the same way.

---

### 💬 Discord

Questions, bug reports or ideas? Join the CosmicLogic Discord: [**https://discord.gg/xD6zRFZ87P**](https://discord.gg/xD6zRFZ87P)
