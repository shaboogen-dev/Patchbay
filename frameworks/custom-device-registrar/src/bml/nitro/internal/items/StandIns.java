package bml.nitro.internal.items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The module views that can stand in for an item of one of Bitwig's own modules ({@code "replaces"} in {@code "module_views"}), and
 * which the user picked. Plain Java with no Bitwig types, so it runs the same in Bitwig and in the offline test.
 *
 * <p>Nothing stands in by itself: until the user picks a view in Settings, and whenever the picked one isn't offered, the item is
 * Bitwig's own. Views of several mods for the same item are all offered.
 */
public final class StandIns {
    /** A view that can stand in: the mod, the module type, the kind, its label, and the item by help ID or by document class (one of them). */
    public record View(String modId, UUID module, String kind, String label, String help, String item, String name, String moduleName) {
        /** A view whose mod gives no module name. */
        public View(String modId, UUID module, String kind, String label, String help, String item, String name) {
            this(modId, module, kind, label, help, item, name, null);
        }

        String key() { return module + (help != null ? ".help." + help : ".item." + item); }
    }

    /** An item views can stand in for: its key, what Settings calls it, and the views, in Patchbay's order. */
    public record Target(String key, String name, List<View> views) {
        /** The module's name, as the first of its views that gives one names it; "Grid module" when none does. */
        public String moduleName() {
            for (View v : views) if (v.moduleName() != null) return v.moduleName();
            return "Grid module";
        }

        /** The setting that keeps the user's choice: the view's kind; empty for Bitwig's own. */
        public String setting() { return "view." + key; }

        /** The options Settings shows: Original (Bitwig's own item), then each view's label (with its mod, where two views have the same). */
        public List<String> options() {
            List<String> out = new ArrayList<>(List.of("Original"));
            for (View v : views) {
                boolean shared = views.stream().filter(o -> o.label().equals(v.label())).count() > 1 || v.label().equals(out.get(0));
                out.add(shared ? v.label() + " (" + v.modId() + ": " + v.kind() + ")" : v.label());
            }
            return out;
        }

        /** The option a saved choice selects: 0 (Bitwig's own) for none or one no longer offered. */
        public int position(String kind) {
            for (int i = 0; i < views.size(); i++) if (views.get(i).kind().equals(kind)) return i + 1;
            return 0;
        }

        /** What to save for an option. */
        public String choice(int position) { return position < 1 || position > views.size() ? "" : views.get(position - 1).kind(); }
    }

    /** The views the user picked, by the help ID and by the document class of the item they stand in for. */
    record Chosen(Map<String, List<View>> byHelp, Map<String, List<View>> byItem) {
        boolean isEmpty() { return byHelp.isEmpty() && byItem.isEmpty(); }

        /** The view for an item: the help ID's first, then the class's, on the module type given; null for Bitwig's own. */
        View find(String help, String itemClass, UUID module) {
            List<View> all = all(help, itemClass, module);
            return all.isEmpty() ? null : all.get(0);
        }

        /** Every view for an item, the help ID's first. */
        List<View> all(String help, String itemClass, UUID module) {
            List<View> out = new ArrayList<>();
            if (module == null) return out;
            for (List<View> list : List.of(byHelp.getOrDefault(help == null ? "" : help, List.of()), byItem.getOrDefault(itemClass == null ? "" : itemClass, List.of())))
                for (View v : list) if (v.module().equals(module)) out.add(v);
            return out;
        }
    }

    static final Chosen NONE = new Chosen(Map.of(), Map.of());

    private StandIns() {
    }

    /** The items these views can stand in for. The first view that names one gives its name. */
    static List<Target> targets(List<View> views) {
        Map<String, List<View>> byKey = new LinkedHashMap<>();
        for (View v : views) byKey.computeIfAbsent(v.key(), k -> new ArrayList<>()).add(v);
        List<Target> out = new ArrayList<>();
        for (var e : byKey.entrySet()) out.add(new Target(e.getKey(), e.getValue().get(0).name(), List.copyOf(e.getValue())));
        return out;
    }

    /** One view per target, whatever the settings pick. */
    static Chosen offered(List<Target> targets) {
        Map<String, String> first = new LinkedHashMap<>();
        for (Target t : targets) first.put(t.setting(), t.choice(1));
        return chosen(targets, first::get);
    }

    /** The views the settings pick ({@code saved}: the value of a target's setting). */
    static Chosen chosen(List<Target> targets, Function<String, String> saved) {
        Map<String, List<View>> byHelp = new LinkedHashMap<>(), byItem = new LinkedHashMap<>();
        for (Target t : targets) {
            int position = t.position(saved.apply(t.setting()));
            if (position == 0) continue;
            View v = t.views().get(position - 1);
            if (v.help() != null) byHelp.computeIfAbsent(v.help(), k -> new ArrayList<>()).add(v);
            else byItem.computeIfAbsent(v.item(), k -> new ArrayList<>()).add(v);
        }
        return byHelp.isEmpty() && byItem.isEmpty() ? NONE : new Chosen(byHelp, byItem);
    }
}
