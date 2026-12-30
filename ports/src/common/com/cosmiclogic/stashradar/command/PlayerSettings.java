package com.cosmiclogic.stashradar.command;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSettings.Setting;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /find settings}: each player's own look (1.2.0). Works for players without the mod: the menu is
 * clickable chat. The mod's settings screen sends the same choices with {@code /find settings sync}.
 * The server owner's limits always win (allowPlayerSettings, maxHighlightSeconds, glowThroughWalls).
 */
public final class PlayerSettings {

    /** Start of the hidden HUD data message (see StashRadarCommands.sendHud). */
    public static final String HUD_KEY = "stashradar.hud|";

    private PlayerSettings() {
    }

    static List<String> keys() {
        List<String> out = new ArrayList<>();
        for (Setting s : StashRadarSettings.LOOK) {
            out.add(s.key);
        }
        return out;
    }

    static List<String> themeIds() {
        List<String> out = new ArrayList<>();
        for (StashRadarSettings.Theme t : StashRadarSettings.THEMES) {
            out.add(t.id);
        }
        return out;
    }

    /** Suggestions for a setting's value. */
    static List<String> values(String key) {
        List<String> out = new ArrayList<>();
        Setting s = StashRadarSettings.find(StashRadarSettings.LOOK, key);
        if (s == null) {
            return out;
        }
        switch (s.kind) {
            case CHOICE:
                out.addAll(s.choices);
                break;
            case BOOL:
                out.add("on");
                out.add("off");
                break;
            case COLOR:
                out.add("#FF8800");
                out.addAll(themeIds());
                break;
            default:
                out.add(s.def);
                out.add(number(s, s.min));
                out.add(number(s, s.max));
        }
        out.add("default");
        return out;
    }

    // ------------------------------------------------------------------ commands

    static int menu(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadarConfig config = StashRadar.config();
        Map<String, String> mine = StashRadar.players().get(player.getUUID());
        StashRadarSettings.Look look = StashRadarSettings.effective(config, mine);
        int accent = look.chat;
        if (!config.allowPlayerSettings) {
            Text.ok(source, Text.prefix(accent).append(Text.of("This server uses one look for everyone.", ChatFormatting.GRAY)), false);
            return 0;
        }
        Text.ok(source, Text.prefix(accent).append(Text.of("Your look (click to change, ", ChatFormatting.GRAY))
                .append(Text.of("*", accent)).append(Text.of(" = your own choice):", ChatFormatting.GRAY)), false);

        MutableComponent themes = Text.of(" Theme: ", ChatFormatting.GRAY);
        for (StashRadarSettings.Theme t : StashRadarSettings.THEMES) {
            themes.append(Text.button("[" + t.id + "] ", "/find settings theme " + t.id, ChatFormatting.WHITE)
                    .withStyle(st -> st.withColor(net.minecraft.network.chat.TextColor.fromRgb(StashRadarSettings.rgb(t.outline)))));
        }
        Text.ok(source, themes, false);

        Text.ok(source, Text.of(" Colors: ", ChatFormatting.GRAY)
                .append(swatch("outline", look.outline, mine.containsKey("highlightColor")))
                .append(swatch("  glow", look.glow, mine.containsKey("glowColor")))
                .append(swatch("  chat", look.chat, mine.containsKey("chatColor")))
                .append(Text.of("  (type /find settings highlightColor #FF8800)", ChatFormatting.DARK_GRAY)), false);

        Text.ok(source, choices(" Style: ", "outlineStyle", StashRadarSettings.STYLES, look.style, accent, mine), false);
        Text.ok(source, choices(" Particle: ", "particleType", StashRadarSettings.PARTICLES, look.particle, accent, mine), false);
        Text.ok(source, Text.of("", ChatFormatting.GRAY)
                .append(stepper(" Size: ", "particleSize", StashRadarSettings.trimNumber(look.size), 0.1, accent, mine))
                .append(stepper("  Spacing: ", "particleSpacing", StashRadarSettings.trimNumber(look.spacing), 0.05, accent, mine))
                .append(stepper("  Time: ", "highlightSeconds", String.valueOf(look.seconds), 2, accent, mine)), false);
        Text.ok(source, Text.of("", ChatFormatting.GRAY)
                .append(onOff(" Glow through walls: ", "glowThroughWalls", look.glowThroughWalls, accent, mine))
                .append(onOff("  Chat answer: ", "chatResults", look.chatResults, accent, mine)), false);
        Text.ok(source, Text.of("", ChatFormatting.GRAY)
                .append(onOff(" Sound: ", "soundOnResults", look.sound, accent, mine))
                .append(stepper("  Volume: ", "soundVolume", String.valueOf(Math.round(look.volume * 100)), 10, accent, mine)), false);
        Text.ok(source, Text.of("", ChatFormatting.GRAY)
                .append(onOff(" Arrow above the hotbar: ", "guideBar", look.guideBar, accent, mine))
                .append(onOff("  Go on when empty: ", "autoNext", look.autoNext, accent, mine)), false);
        Text.ok(source, Text.of(" ", ChatFormatting.GRAY)
                .append(Text.button("[Reset to defaults]", "/find settings reset", ChatFormatting.YELLOW)), false);
        return 1;
    }

    private static MutableComponent swatch(String name, int rgb, boolean mine) {
        return Text.of(name + " ", ChatFormatting.GRAY).append(Text.of("■ ", rgb))
                .append(Text.of(String.format(Locale.ROOT, "#%06X", rgb) + (mine ? "*" : ""), ChatFormatting.WHITE));
    }

    private static MutableComponent choices(String label, String key, List<String> options, String current, int accent, Map<String, String> mine) {
        MutableComponent line = Text.of(label + (mine.containsKey(key) ? "* " : ""), ChatFormatting.GRAY);
        for (String o : options) {
            boolean on = o.equals(current);
            line.append(on ? Text.of("[" + o + "] ", accent) : Text.button("[" + o + "] ", "/find settings " + key + " " + o, ChatFormatting.DARK_GRAY));
        }
        return line;
    }

    private static MutableComponent onOff(String label, String key, boolean current, int accent, Map<String, String> mine) {
        return Text.of(label + (mine.containsKey(key) ? "* " : ""), ChatFormatting.GRAY)
                .append(current ? Text.of("[on] ", accent) : Text.button("[on] ", "/find settings " + key + " on", ChatFormatting.DARK_GRAY))
                .append(!current ? Text.of("[off]", accent) : Text.button("[off]", "/find settings " + key + " off", ChatFormatting.DARK_GRAY));
    }

    private static MutableComponent stepper(String label, String key, String current, double step, int accent, Map<String, String> mine) {
        Setting s = StashRadarSettings.find(StashRadarSettings.LOOK, key);
        double v = Double.parseDouble(current);
        String down = number(s, Math.max(s.min, v - step));
        String up = number(s, Math.min(s.max, v + step));
        return Text.of(label, ChatFormatting.GRAY)
                .append(Text.of(current + (mine.containsKey(key) ? "*" : "") + " ", ChatFormatting.WHITE))
                .append(Text.button("[-]", "/find settings " + key + " " + down, ChatFormatting.GRAY))
                .append(Text.button("[+]", "/find settings " + key + " " + up, ChatFormatting.GRAY));
    }

    private static String number(Setting s, double v) {
        if (s.kind == StashRadarSettings.Kind.INT) {
            return String.valueOf(Math.round(v));
        }
        return StashRadarSettings.trimNumber(Math.round(v * 100) / 100.0);
    }

    static int set(CommandSourceStack source, String key, String value) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadarConfig config = StashRadar.config();
        if (!allowed(source, config)) {
            return 0;
        }
        Setting s = StashRadarSettings.find(StashRadarSettings.LOOK, key);
        if (s == null) {
            source.sendFailure(Text.prefix().append(Text.of("There's no setting called " + key + ". Try: " + String.join(", ", keys()), ChatFormatting.GRAY)));
            return 0;
        }
        Map<String, String> mine = StashRadar.players().get(player.getUUID());
        if (value.trim().equalsIgnoreCase("default")) {
            mine.remove(s.key);
            StashRadar.players().put(player.getUUID(), mine);
            Text.ok(source, Text.prefix(look(player).chat).append(Text.of(s.key + " is back to the server's default.", ChatFormatting.GRAY)), false);
            return 1;
        }
        String ok = s.normalize(value);
        if (ok == null) {
            source.sendFailure(Text.prefix().append(Text.of(value + " isn't a valid " + s.key + " (" + s.describe() + "). Nothing changed.", ChatFormatting.GRAY)));
            return 0;
        }
        String note = "";
        if (s.key.equals("highlightSeconds")) {
            int max = Math.max(config.highlightSeconds, config.maxHighlightSeconds);
            if (Integer.parseInt(ok) > max) {
                ok = String.valueOf(max);
                note = " (this server allows at most " + max + ")";
            }
        }
        if (s.key.equals("glowThroughWalls") && !config.glowThroughWalls && ok.equals("true")) {
            note = " (but this server has glow turned off)";
        }
        mine.put(s.key, ok);
        StashRadar.players().put(player.getUUID(), mine);
        Text.ok(source, Text.prefix(look(player).chat).append(Text.of(s.key + " set to " + ok + note + ".", ChatFormatting.GRAY)), false);
        return 1;
    }

    static int theme(CommandSourceStack source, String id) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!allowed(source, StashRadar.config())) {
            return 0;
        }
        StashRadarSettings.Theme t = StashRadarSettings.theme(id);
        if (t == null) {
            source.sendFailure(Text.prefix().append(Text.of("No theme called " + id + ". Try: " + String.join(", ", themeIds()), ChatFormatting.GRAY)));
            return 0;
        }
        Map<String, String> mine = StashRadar.players().get(player.getUUID());
        mine.put("highlightColor", t.outline);
        mine.put("glowColor", t.glow);
        mine.put("chatColor", t.chat);
        StashRadar.players().put(player.getUUID(), mine);
        Text.ok(source, Text.prefix(look(player).chat).append(Text.of("Colors set to the " + t.id + " theme.", ChatFormatting.GRAY)), false);
        return 1;
    }

    static int reset(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadar.players().put(player.getUUID(), new java.util.LinkedHashMap<String, String>());
        Text.ok(source, Text.prefix(look(player).chat).append(Text.of("Your look is back to the server's defaults.", ChatFormatting.GRAY)), false);
        return 1;
    }

    /**
     * Sent by the mod when the player joins or saves the settings screen: replaces the player's look (bad values are
     * dropped) and marks this connection as having the mod, so it gets HUD data. Silent.
     */
    static int sync(CommandSourceStack source, String data) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        StashRadar.players().markModded(player.connection, true);
        if (StashRadar.config().allowPlayerSettings) {
            Map<String, String> look = StashRadarSettings.decode("-".equals(data.trim()) ? "" : data);
            List<String> bad = StashRadarSettings.cleanLook(look);
            if (!bad.isEmpty()) {
                StashRadar.LOG.debug("Stash Radar: ignored from {}: {}", player.getName().getString(), bad);
            }
            StashRadar.players().put(player.getUUID(), look);
        }
        return 1;
    }

    private static boolean allowed(CommandSourceStack source, StashRadarConfig config) {
        if (!config.allowPlayerSettings) {
            source.sendFailure(Text.prefix().append(Text.of("This server uses one look for everyone.", ChatFormatting.GRAY)));
            return false;
        }
        return true;
    }

    private static StashRadarSettings.Look look(ServerPlayer player) {
        return StashRadarSettings.effective(StashRadar.config(), StashRadar.players().get(player.getUUID()));
    }
}
