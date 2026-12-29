package com.cosmiclogic.stashradar;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pinned searches (1.4.0), one per line in config/stashradar-favorites.txt on the player's own game. A line is what
 * follows "/find ": an item id, a #tag or name "text". Plain Java, shared by every version.
 */
public final class StashRadarFavorites {

    public static final int MAX = 50;

    private final Path file;
    private final List<String> list = new ArrayList<String>();

    public StashRadarFavorites(Path file) {
        this.file = file;
        try {
            if (Files.exists(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String q = line.trim();
                    if (!q.isEmpty() && !list.contains(q) && list.size() < MAX) {
                        list.add(q);
                    }
                }
            }
        } catch (Exception e) {
            StashRadar.LOG.warn("Stash Radar: couldn't read {} ({})", file.getFileName(), e.toString());
        }
    }

    /** In the order they were pinned. */
    public List<String> list() {
        return Collections.unmodifiableList(list);
    }

    public boolean has(String query) {
        return list.contains(query.trim());
    }

    /** Pins or unpins a search. Returns true if it is a favorite now. */
    public boolean toggle(String query) {
        String q = query.trim();
        if (!list.remove(q)) {
            if (q.isEmpty() || q.indexOf('\n') >= 0 || list.size() >= MAX) {
                return false;
            }
            list.add(q);
        }
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, list, StandardCharsets.UTF_8);
        } catch (Exception e) {
            StashRadar.LOG.warn("Stash Radar: couldn't save {} ({})", file.getFileName(), e.toString());
        }
        return list.contains(q);
    }
}
