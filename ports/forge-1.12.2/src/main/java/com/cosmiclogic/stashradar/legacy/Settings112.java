package com.cosmiclogic.stashradar.legacy;

import com.cosmiclogic.stashradar.StashRadar;
import com.cosmiclogic.stashradar.StashRadarConfig;
import com.cosmiclogic.stashradar.StashRadarSettings;
import com.cosmiclogic.stashradar.StashRadarSettings.Setting;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.SoundEvents;
import net.minecraft.network.play.server.SPacketSoundEffect;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code /find settings} on 1.12.2 (1.2.0): each player's own look, the same commands and rules as every other
 * version. The menu is clickable chat, so it works without the mod.
 */
final class Settings112 {

    static final String HUD_KEY = "stashradar.hud|";

    private Settings112() {
    }

    static void run(ICommandSender sender, String[] args) throws CommandException {
        if (!(sender instanceof EntityPlayerMP)) {
            sender.sendMessage(Text112.prefix().appendSibling(Text112.of("Only players have their own look.", TextFormatting.GRAY)));
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) sender;
        StashRadarConfig config = StashRadar.config();
        Map<String, String> mine = StashRadar.players().get(player.getUniqueID());
        if (args.length >= 1 && args[0].equalsIgnoreCase("sync")) {
            StashRadar.players().markModded(player.connection, true);
            if (config.allowPlayerSettings) {
                String data = args.length > 1 ? join(args, 1) : "-";
                Map<String, String> look = StashRadarSettings.decode("-".equals(data) ? "" : data);
                StashRadarSettings.cleanLook(look);
                StashRadar.players().put(player.getUniqueID(), look);
            }
            return;
        }
        TextFormatting accent = Text112.accent(StashRadarSettings.effective(config, mine).chat);
        if (!config.allowPlayerSettings) {
            player.sendMessage(Text112.prefix(accent).appendSibling(Text112.of("This server uses one look for everyone.", TextFormatting.GRAY)));
            return;
        }
        if (args.length == 0) {
            menu(player, config, mine);
            return;
        }
        if (args[0].equalsIgnoreCase("reset")) {
            StashRadar.players().put(player.getUniqueID(), new LinkedHashMap<String, String>());
            say(player, "Your look is back to the server's defaults.");
            return;
        }
        if (args[0].equalsIgnoreCase("theme") && args.length > 1) {
            StashRadarSettings.Theme t = StashRadarSettings.theme(args[1]);
            if (t == null) {
                say(player, "No theme called " + args[1] + ".");
                return;
            }
            mine.put("highlightColor", t.outline);
            mine.put("glowColor", t.glow);
            mine.put("chatColor", t.chat);
            StashRadar.players().put(player.getUniqueID(), mine);
            say(player, "Colors set to the " + t.id + " theme.");
            return;
        }
        Setting s = StashRadarSettings.find(StashRadarSettings.LOOK, args[0]);
        if (s == null || args.length < 2) {
            say(player, "Usage: /find settings, /find settings <setting> <value>, /find settings theme <name>, /find settings reset");
            return;
        }
        String value = join(args, 1);
        if (value.equalsIgnoreCase("default")) {
            mine.remove(s.key);
        } else {
            String ok = s.normalize(value);
            if (ok == null) {
                say(player, value + " isn't a valid " + s.key + " (" + s.describe() + "). Nothing changed.");
                return;
            }
            int max = Math.max(config.highlightSeconds, config.maxHighlightSeconds);
            if (s.key.equals("highlightSeconds") && Integer.parseInt(ok) > max) {
                ok = String.valueOf(max);
            }
            mine.put(s.key, ok);
            value = ok;
        }
        StashRadar.players().put(player.getUniqueID(), mine);
        say(player, s.key + " set to " + value + ".");
    }

    private static void menu(EntityPlayerMP player, StashRadarConfig config, Map<String, String> mine) {
        StashRadarSettings.Look look = StashRadarSettings.effective(config, mine);
        TextFormatting accent = Text112.accent(look.chat);
        player.sendMessage(Text112.prefix(accent).appendSibling(Text112.of("Your look (click to change):", TextFormatting.GRAY)));
        ITextComponent themes = Text112.of(" Theme: ", TextFormatting.GRAY);
        for (StashRadarSettings.Theme t : StashRadarSettings.THEMES) {
            themes.appendSibling(Text112.button("[" + t.id + "] ", "/find settings theme " + t.id, Text112.accent(StashRadarSettings.rgb(t.outline))));
        }
        player.sendMessage(themes);
        player.sendMessage(Text112.of(" Colors: outline " + hex(look.outline) + ", glow " + hex(look.glow) + ", chat " + hex(look.chat)
                + "  (type /find settings highlightColor #FF8800)", TextFormatting.GRAY));
        player.sendMessage(choices(" Style: ", "outlineStyle", StashRadarSettings.STYLES, look.style, accent));
        player.sendMessage(choices(" Particle: ", "particleType", StashRadarSettings.PARTICLES, look.particle, accent));
        player.sendMessage(Text112.of("", TextFormatting.GRAY)
                .appendSibling(stepper(" Spacing: ", "particleSpacing", StashRadarSettings.trimNumber(look.spacing), 0.05))
                .appendSibling(stepper("  Time: ", "highlightSeconds", String.valueOf(look.seconds), 2)));
        player.sendMessage(Text112.of("", TextFormatting.GRAY)
                .appendSibling(onOff(" Glow: ", "glowThroughWalls", look.glowThroughWalls, accent))
                .appendSibling(onOff("  Chat answer: ", "chatResults", look.chatResults, accent))
                .appendSibling(onOff("  Sound: ", "soundOnResults", look.sound, accent)));
        player.sendMessage(Text112.of("", TextFormatting.GRAY)
                .appendSibling(onOff(" Arrow above the hotbar: ", "guideBar", look.guideBar, accent))
                .appendSibling(onOff("  Go on when empty: ", "autoNext", look.autoNext, accent)));
        player.sendMessage(Text112.of(" ", TextFormatting.GRAY).appendSibling(Text112.button("[Reset to defaults]", "/find settings reset", TextFormatting.YELLOW)));
    }

    private static ITextComponent choices(String label, String key, List<String> options, String current, TextFormatting accent) {
        ITextComponent line = Text112.of(label, TextFormatting.GRAY);
        for (String o : options) {
            line.appendSibling(o.equals(current) ? Text112.of("[" + o + "] ", accent)
                    : Text112.button("[" + o + "] ", "/find settings " + key + " " + o, TextFormatting.DARK_GRAY));
        }
        return line;
    }

    private static ITextComponent onOff(String label, String key, boolean on, TextFormatting accent) {
        return Text112.of(label, TextFormatting.GRAY)
                .appendSibling(on ? Text112.of("[on] ", accent) : Text112.button("[on] ", "/find settings " + key + " on", TextFormatting.DARK_GRAY))
                .appendSibling(!on ? Text112.of("[off]", accent) : Text112.button("[off]", "/find settings " + key + " off", TextFormatting.DARK_GRAY));
    }

    private static ITextComponent stepper(String label, String key, String current, double step) {
        Setting s = StashRadarSettings.find(StashRadarSettings.LOOK, key);
        double v = Double.parseDouble(current);
        return Text112.of(label, TextFormatting.GRAY).appendSibling(Text112.of(current + " ", TextFormatting.WHITE))
                .appendSibling(Text112.button("[-]", "/find settings " + key + " " + num(s, Math.max(s.min, v - step)), TextFormatting.GRAY))
                .appendSibling(Text112.button("[+]", "/find settings " + key + " " + num(s, Math.min(s.max, v + step)), TextFormatting.GRAY));
    }

    private static String num(Setting s, double v) {
        return s.kind == StashRadarSettings.Kind.INT ? String.valueOf(Math.round(v)) : StashRadarSettings.trimNumber(Math.round(v * 100) / 100.0);
    }

    private static String hex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }

    private static void say(EntityPlayerMP player, String text) {
        player.sendMessage(Text112.prefix().appendSibling(Text112.of(text, TextFormatting.GRAY)));
    }

    private static String join(String[] args, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < args.length; i++) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(args[i]);
        }
        return sb.toString();
    }

    static String[] suggestions(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2) {
            out.add("reset");
            out.add("theme");
            for (Setting s : StashRadarSettings.LOOK) {
                out.add(s.key);
            }
        } else if (args.length == 3) {
            if (args[1].equalsIgnoreCase("theme")) {
                for (StashRadarSettings.Theme t : StashRadarSettings.THEMES) {
                    out.add(t.id);
                }
            } else {
                Setting s = StashRadarSettings.find(StashRadarSettings.LOOK, args[1]);
                if (s != null && s.choices != null) {
                    out.addAll(s.choices);
                } else if (s != null && s.kind == StashRadarSettings.Kind.BOOL) {
                    out.add("on");
                    out.add("off");
                }
                out.add("default");
            }
        }
        return out.toArray(new String[0]);
    }

    /** HUD data for players whose game has the mod (it sent "/find settings sync"). */
    static void hud(EntityPlayerMP player, String label, int total, List<ContainerSearch112.Hit> hits, int seconds) {
        hud(player, label, total, hits, seconds, "");
    }

    /** {@code list} is one part per entry of a list search (StashRadarLists.hud). */
    static void hud(EntityPlayerMP player, String label, int total, List<ContainerSearch112.Hit> hits, int seconds, String list) {
        if (!StashRadar.players().isModded(player.connection)) {
            return;
        }
        StringBuilder sb = new StringBuilder(HUD_KEY).append("v1|").append(label.replace('|', '/')).append('|')
                .append(total).append('|').append(seconds).append('|');
        for (int i = 0; i < Math.min(16, hits.size()); i++) {
            BlockPos p = hits.get(i).pos;
            if (i > 0) {
                sb.append(';');
            }
            sb.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ()).append(',').append(hits.get(i).count);
        }
        if (!list.isEmpty()) {
            sb.append('|').append(list);
        }
        player.sendMessage(new TextComponentTranslation(sb.toString()));
    }

    /** The result sound for this player only. */
    static void sound(EntityPlayerMP player, StashRadarSettings.Look look, boolean found) {
        if (look.sound && look.volume > 0f) {
            player.connection.sendPacket(new SPacketSoundEffect(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS,
                    player.posX, player.posY, player.posZ, look.volume, found ? 1.6f : 0.6f));
        }
    }
}
