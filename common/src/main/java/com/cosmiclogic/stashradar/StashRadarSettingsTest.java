package com.cosmiclogic.stashradar;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings checks shared by every build's self-test (1.2.0): for every server and player setting, a valid value
 * works, a bad value falls back to the default with a warning, and reset gives the defaults back. Also: the
 * defaults are exactly 1.1.0's, old configs load, wrong-typed values in a file are fixed one by one, the owner's
 * limits win over a player's choice, and the color themes are valid. Plain Java.
 */
public final class StashRadarSettingsTest {

    private final List<String> problems = new ArrayList<String>();
    private int checks;

    public static StashRadarSettingsTest run(Path scratchDir) {
        StashRadarSettingsTest t = new StashRadarSettingsTest();
        try {
            t.all(scratchDir);
        } catch (Throwable e) {
            t.problems.add("settings test threw " + e);
        }
        return t;
    }

    public List<String> problems() {
        return problems;
    }

    public int checks() {
        return checks;
    }

    private void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            problems.add(what);
        }
    }

    private void all(Path dir) throws Exception {
        // Every server setting: works, bad value -> default, reset.
        for (StashRadarSettings.Setting s : StashRadarSettings.SERVER) {
            if (s.kind == StashRadarSettings.Kind.LIST) {
                continue;
            }
            StashRadarConfig c = new StashRadarConfig();
            check("server default " + s.key + " is " + s.def, s.def.equals(StashRadarSettings.getText(c, s)));
            String good = sample(s);
            check("server " + s.key + " takes " + good, StashRadarSettings.setText(c, s, good) && good.equals(StashRadarSettings.getText(c, s)));
            if (bad(c, s)) {
                List<String> w = StashRadarSettings.validate(c, StashRadarSettings.SERVER);
                check("server " + s.key + " bad value -> default + warning", s.def.equals(StashRadarSettings.getText(c, s)) && w.size() == 1);
            }
            StashRadarSettings.setText(c, s, good);
            StashRadarSettings.reset(c, StashRadarSettings.SERVER);
            check("server " + s.key + " reset", s.def.equals(StashRadarSettings.getText(c, s)));
        }
        // Every player setting: kept when valid, dropped when not, used by the highlight, cleared by reset.
        for (StashRadarSettings.Setting s : StashRadarSettings.LOOK) {
            Map<String, String> look = new LinkedHashMap<String, String>();
            look.put(s.key, sample(s));
            check("look " + s.key + " kept", StashRadarSettings.cleanLook(look).isEmpty() && sample(s).equals(look.get(s.key)));
            Map<String, String> badLook = new LinkedHashMap<String, String>();
            badLook.put(s.key, "???");
            check("look " + s.key + " bad value dropped", StashRadarSettings.cleanLook(badLook).size() == 1 && badLook.isEmpty());
            badLook.clear();
            check("look " + s.key + " reset", StashRadarSettings.cleanLook(badLook).isEmpty() && badLook.isEmpty());
        }

        // The look a search uses: defaults = 1.1.0, my choices apply, the owner's limits win.
        StashRadarConfig server = new StashRadarConfig();
        StashRadarSettings.Look d = StashRadarSettings.effective(server, new LinkedHashMap<String, String>());
        check("default look is 1.1.0's", d.outline == 0x3CFF7A && d.glow == 0xFFFFFF && d.chat == 0x55FF55 && "particles".equals(d.style)
                && "dust".equals(d.particle) && d.size == 1.3 && d.spacing == 0.15 && d.seconds == 12 && d.glowThroughWalls
                && d.chatResults && !d.sound);
        check("default spacing gives 1.1.0's 6 points per edge", StashRadarSettings.perEdge(0.15, 1, 480) == 6
                && StashRadarSettings.perEdge(0.15, 16, 480) == 1 && StashRadarSettings.perEdge(0.15, 3, 480) == 6);
        Map<String, String> mine = new LinkedHashMap<String, String>();
        mine.put("highlightColor", "#FF8800");
        mine.put("particleType", "flame");
        mine.put("highlightSeconds", "500");
        mine.put("soundOnResults", "on");
        StashRadarSettings.cleanLook(mine);
        StashRadarSettings.Look l = StashRadarSettings.effective(server, mine);
        check("my color, particle and sound are used", l.outline == 0xFF8800 && "flame".equals(l.particle) && l.sound);
        check("highlight time capped by the owner (60)", l.seconds == 60);
        server.allowPlayerSettings = false;
        check("owner can turn player choices off", StashRadarSettings.effective(server, mine).outline == 0x3CFF7A);
        server.allowPlayerSettings = true;
        server.glowThroughWalls = false;
        mine.put("glowThroughWalls", "true");
        check("owner's glow switch wins", !StashRadarSettings.effective(server, mine).glowThroughWalls);
        check("lines are denser", StashRadarSettings.perEdge(StashRadarSettings.LINE_SPACING, 1, 480) == 16);
        check("particle budget limits many outlines", StashRadarSettings.perEdge(0.05, 40, 480) == 1);

        // Colors and themes.
        check("color forms", "#FF8800".equals(StashRadarSettings.color("ff8800")) && "#FF8800".equals(StashRadarSettings.color("#f80"))
                && StashRadarSettings.color("orange") == null && "#E69F00".equals(StashRadarSettings.color("colorblind")));
        boolean themesOk = StashRadarSettings.THEMES.size() >= 6 && StashRadarSettings.theme("colorblind") != null;
        for (StashRadarSettings.Theme t : StashRadarSettings.THEMES) {
            themesOk &= StashRadarSettings.color(t.outline) != null && StashRadarSettings.color(t.glow) != null
                    && StashRadarSettings.color(t.chat) != null && StashRadarSettings.color(t.hudBackground) != null;
        }
        check("themes are valid (incl. color-blind)", themesOk);
        check("glow color: nearest chat color", StashRadarSettings.nearestChatColor(0xFFFFFF) == 15
                && StashRadarSettings.nearestChatColor(0xE69F00) == 6 && StashRadarSettings.nearestChatColor(0x3CFF7A) == 10);
        check("look sent by the mod survives the trip", StashRadarSettings.decode(StashRadarSettings.encode(mine)).equals(mine));

        // Files: one wrong-typed value is fixed, the rest kept; a 1.1.0 file loads as is.
        Files.createDirectories(dir);
        Path f = dir.resolve("stashradar-selftest.json");
        Files.write(f, ("{\"range\": \"abc\", \"maxRange\": 40, \"cooldownSeconds\": 2.5, \"glowThroughWalls\": \"off\","
                + " \"highlightColor\": 123, \"particleSize\": true, \"containers\": \"chest\"}").getBytes(StandardCharsets.UTF_8));
        List<String> w = StashRadarFiles.fixTypes(f, StashRadarConfig.class);
        String fixed = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
        check("file: 4 bad types reported (" + w + ")", w.size() == 4);
        check("file: other values kept/fixed", fixed.contains("\"maxRange\": 40") && fixed.contains("\"glowThroughWalls\": false")
                && fixed.contains("\"highlightColor\": \"123\"") && !fixed.contains("abc"));
        String v110 = "{\"range\": 20, \"maxRange\": 48, \"cooldownSeconds\": 5, \"permissionLevel\": 0, \"containers\": [\"minecraft:chest\"],"
                + " \"searchInsideItems\": true, \"searchItemFrames\": false, \"searchEnderChest\": true, \"highlightSeconds\": 30,"
                + " \"highlightColor\": \"#FF0000\", \"maxHighlights\": 16, \"glowThroughWalls\": true, \"addCreatorServer\": false, \"configVersion\": 2}";
        Files.write(f, v110.getBytes(StandardCharsets.UTF_8));
        check("file: a 1.1.0 config needs no fixing", StashRadarFiles.fixTypes(f, StashRadarConfig.class).isEmpty());
        Files.deleteIfExists(f);

        // Each player's look is stored and read back; a broken entry doesn't stop the others.
        Path pf = dir.resolve("stashradar-selftest-players.json");
        Files.write(pf, ("{\"00000000-0000-0001-0000-000000000001\": {\"highlightColor\": \"#00FF00\", \"particleSize\": \"99\"},"
                + " \"not-a-uuid\": {\"x\": \"1\"}}").getBytes(StandardCharsets.UTF_8));
        StashRadarFiles.Players players = new StashRadarFiles.Players(pf);
        java.util.UUID one = new java.util.UUID(1, 1);
        check("players file: good value kept, bad dropped", "#00FF00".equals(players.get(one).get("highlightColor"))
                && !players.get(one).containsKey("particleSize") && players.size() == 1);
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("outlineStyle", "lines");
        players.put(new java.util.UUID(2, 2), m);
        check("players file: saved and read back", "lines".equals(new StashRadarFiles.Players(pf).get(new java.util.UUID(2, 2)).get("outlineStyle")));
        players.put(new java.util.UUID(2, 2), new LinkedHashMap<String, String>());
        check("players file: reset removes the player", new StashRadarFiles.Players(pf).get(new java.util.UUID(2, 2)).isEmpty());
        Object conn = new Object();
        players.markModded(conn, true);
        check("modded connections tracked", players.isModded(conn) && !players.isModded(new Object()));
        Files.deleteIfExists(pf);
    }

    static String sample(StashRadarSettings.Setting s) {
        switch (s.kind) {
            case INT:
                return String.valueOf((long) Math.min(s.max, s.min + 1));
            case DOUBLE:
                return StashRadarSettings.trimNumber(Math.min(s.max, s.min + 0.25));
            case BOOL:
                return "true".equals(s.def) ? "false" : "true";
            case COLOR:
                return "#FF8800";
            case CHOICE:
                return s.choices.get(s.choices.size() - 1);
            default:
                return s.def;
        }
    }

    /** Puts a bad value in a field; false for booleans (they can't be bad once loaded; the file check covers them). */
    static boolean bad(Object c, StashRadarSettings.Setting s) {
        try {
            java.lang.reflect.Field f = c.getClass().getField(s.key);
            if (f.getType() == int.class) {
                f.setInt(c, (int) s.max + 1000);
            } else if (f.getType() == double.class) {
                f.setDouble(c, s.max + 1000);
            } else if (f.getType() == String.class) {
                f.set(c, "nonsense");
            } else {
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
