package com.cosmiclogic.stashradar;

import com.cosmiclogic.stashradar.StashRadarLists.Names;
import com.cosmiclogic.stashradar.StashRadarLists.Want;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a search means for the slots of an open chest (1.9.0): which things to light up, in which color, and the line
 * above the chest. Plain Java, shared by every version, so the self-tests can check it directly.
 */
public final class StashRadarSlots {

    /** After the first color (a setting), so the things on a list can be told apart. */
    private static final int[] COLORS = {0xFFB000, 0x4FA3FF, 0xFF6EC7, 0xFFF04D, 0xB388FF, 0x4DE3E3, 0xFF7A5C, 0xD0D0D0};

    private StashRadarSlots() {
    }

    /**
     * Reads what was searched: {@code typed} is what follows "/find ". A name search comes back in quotes, a tag with
     * its #. Empty for things that aren't a search ("help", "settings").
     */
    public static List<Want> wants(String typed, final Names names) {
        String t = typed.trim();
        if (t.isEmpty() || t.equals("help") || t.equals("all") || t.equals("settings") || t.equals("list") || t.startsWith("list ") || t.startsWith("settings ")) {
            return Collections.emptyList();
        }
        List<Want> out = new ArrayList<Want>();
        if (t.startsWith("all ")) {
            Names all = new Names() {
                @Override
                public boolean isItem(String words) {
                    return names.isItem(item(words)) || StashRadarGear.parse(words) != null;
                }
            };
            for (Want w : StashRadarLists.parse(t.substring(4), all).wants) {
                if (!names.isItem(item(w.text)) && StashRadarGear.parse(w.text) != null) {
                    out.add(new Want(StashRadarGear.parse(w.text).query(), w.amount));   // 1.12.0
                    continue;
                }
                boolean plain = w.text.startsWith("#") || names.isItem(item(w.text));
                out.add(new Want(plain ? item(w.text) : "\"" + w.text + "\"", w.amount));
            }
            return out;
        }
        // 1.12.0: "enchanted sharpness 4 r32"; the number is a level here ("enchanted book 32" is still the item)
        if (StashRadarGear.parse(t) != null && !names.isItem(item(t.replaceFirst("\\s+r?\\d{1,3}$", "")))) {
            out.add(new Want(StashRadarGear.parse(t).query(), 0));
            return out;
        }
        t = t.replaceFirst("\\s+\\d{1,3}$", "");   // the range
        if (t.startsWith("name ")) {
            String text = t.substring(5).replace("\"", "").trim();
            if (!text.isEmpty()) {
                out.add(new Want("\"" + text + "\"", 0));
            }
        } else if (t.startsWith("#") || names.isItem(item(t))) {
            out.add(new Want(item(t), 0));
        }
        return out;
    }

    /** "diamond_sword[damage=5]" and "Oak Planks" as an id. */
    private static String item(String text) {
        String id = text.replaceFirst("[\\[{].*$", "").trim();
        return id.toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
    }

    /** The color of the thing at this place on the list. */
    public static int color(int index, int first) {
        return index == 0 ? first & 0xFFFFFF : COLORS[(index - 1) % COLORS.length];
    }

    /** With an amount: true once you carry enough, then its slots go dark. */
    public static boolean done(int amount, int carried) {
        return amount > 0 && carried >= amount;
    }

    /** "Diamond 5", "Oak Planks 40 (24 to go)" or "Oak Planks: done". */
    public static String line(String name, int here, int amount, int carried) {
        if (done(amount, carried)) {
            return name + ": done";
        }
        return name + " " + here + (amount > 0 ? " (" + (amount - carried) + " to go)" : "");
    }

    /** The same rules checked on every version: returns what's wrong (nothing = all good). */
    public static List<String> selfTest() {
        List<String> bad = new ArrayList<String>();
        Names names = new Names() {
            @Override
            public boolean isItem(String words) {
                return words.matches("(minecraft:)?(diamond|oak[ _]planks|diamond_sword)");
            }
        };
        String[][] checks = {
                {"minecraft:diamond 32", "[minecraft:diamond]"},
                {"diamond", "[diamond]"},
                {"diamond_sword[damage=5] 16", "[diamond_sword]"},
                {"#minecraft:logs 32", "[#minecraft:logs]"},
                {"name \"Ore Box\" 8", "[\"Ore Box\"]"},
                {"name sword", "[\"sword\"]"},
                {"all diamond, 64 oak planks, #logs, ore box 32", "[diamond, 64 oak_planks, #logs, \"ore box\"]"},
                {"enchanted sharpness 4 r32", "[enchanted sharpness IV]"}, {"damaged r8", "[damaged]"}, {"name enchanted 8", "[\"enchanted\"]"},
                {"all enchanted mending, 2 damaged 50%, diamond 32", "[enchanted mending, 2 damaged 50%, diamond]"},
                {"nonsense 5", "[]"}, {"help", "[]"}, {"settings theme mono", "[]"}, {"", "[]"}, {"name ", "[]"}};
        for (String[] c : checks) {
            String got = wants(c[0], names).toString();
            if (!got.equals(c[1])) {
                bad.add("slots of \"" + c[0] + "\": expected " + c[1] + ", got " + got);
            }
        }
        if (!line("Diamond", 5, 0, 3).equals("Diamond 5") || !line("Oak Planks", 40, 64, 40).equals("Oak Planks 40 (24 to go)")
                || !line("Oak Planks", 40, 64, 64).equals("Oak Planks: done")) {
            bad.add("the line above the chest");
        }
        java.util.Set<Integer> colors = new java.util.HashSet<Integer>();
        for (int i = 0; i < StashRadarLists.MAX; i++) {
            colors.add(color(i, 0x3CFF7A));
        }
        if (colors.size() != StashRadarLists.MAX) {
            bad.add("every thing on a list has its own color");
        }
        return bad;
    }
}
