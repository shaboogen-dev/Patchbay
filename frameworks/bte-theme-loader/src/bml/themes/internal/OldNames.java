package bml.themes.internal;

import java.util.Map;

/**
 * Colour names of Bitwig 4 and 5 that Bitwig 6 renamed, translated when a theme is read, so a theme
 * made for Bitwig 5 colours the same parts in Bitwig 6. The table is Bitwig Theme Editor 2.4.0's
 * cross-version aliases (MIT, Berikai), read in one direction: old name to new. A theme that names
 * both keeps its value for the new name.
 */
final class OldNames {
    private OldNames() {
    }

    /** Bitwig 6 name -> the Bitwig 4/5 names it replaces, in BTE 2.4.0's order. */
    static final Map<String, String[]> NEW_FROM_OLD = Map.ofEntries(
            Map.entry("Accent (default)", new String[] {"On"}),
            Map.entry("Accent (hitech)", new String[] {"Hitech on"}),
            Map.entry("Grey 0", new String[] {"Hole (dark)"}),
            Map.entry("Grey 1", new String[] {"Dark Timeline Background"}),
            Map.entry("Grey 2", new String[] {"Light Timeline Background"}),
            Map.entry("Grey 3", new String[] {"Hole (medium)"}),
            Map.entry("Grey 5", new String[] {"Panel body"}),
            Map.entry("Grey 6", new String[] {"Selected Panel body"}),
            Map.entry("Panel Stroke (focused)", new String[] {"Active Panel stroke"}),
            Map.entry("White Selection", new String[] {"Selection"}),
            Map.entry("White Selection (standby)", new String[] {"Standby selection"}),
            Map.entry("Grid Line (Primary)", new String[] {"Timeline Header Primary Grid", "Timeline Primary Grid"}),
            Map.entry("Grid Line (Secondary)", new String[] {"Timeline Header Secondary Grid", "Timeline Secondary Grid"}));

    /**
     * Adds each new name the theme doesn't set from the first old name it does; returns how many
     * were added. The old names stay too: some are also keys of their own (the timeline areas).
     */
    static <V> int translate(Map<String, V> colours) {
        int added = 0;
        for (var e : NEW_FROM_OLD.entrySet()) {
            if (colours.containsKey(e.getKey())) continue; // the new name wins
            for (String old : e.getValue()) {
                V value = colours.get(old);
                if (value == null) continue;
                colours.put(e.getKey(), value);
                added++;
                break;
            }
        }
        return added;
    }
}
