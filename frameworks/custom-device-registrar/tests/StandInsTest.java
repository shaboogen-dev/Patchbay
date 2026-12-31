package bml.nitro.internal.items;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Offline test of the module views that can stand in for an item of one of Bitwig's own modules (StandIns): nothing stands in until
 * the user picks it; every mod's view of an item is offered; a choice that is no longer offered gives Bitwig's own; lookups go by
 * help ID first, then by class, on the module type given. Plain Java, no Bitwig:
 *
 *   javac -d out src/bml/nitro/internal/items/StandIns.java tests/StandInsTest.java
 *   java -cp out bml.nitro.internal.items.StandInsTest
 *
 * Prints STAND_INS_OK, or the failures and exits 1.
 */
public final class StandInsTest {
    static int n, bad;

    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    static final UUID WT = UUID.fromString("19749bf6-0974-4356-9bce-6ab3b5a1af04"), OTHER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final String DISPLAY = "float_core.wavetable_panel_item";

    static StandIns.View v(String mod, String help, String item, String kind, String label) {
        return new StandIns.View(mod, WT, kind, label, help, item, "Wavetable display");
    }

    public static void main(String[] a) {
        List<StandIns.Target> targets = StandIns.targets(List.of(
                v("mod-a", null, DISPLAY, "a-display", "Editor"),
                v("mod-b", null, DISPLAY, "b-display", "Editor"),
                v("mod-b", null, DISPLAY, "b-plain", "Plain"),
                v("mod-a", "wavetable.index", null, "a-knob", "Knob")));
        ok(targets.size() == 2, "two items: " + targets);
        StandIns.Target display = targets.get(0), knob = targets.get(1);
        ok(display.options().equals(List.of("Original", "Editor (mod-a: a-display)", "Editor (mod-b: b-display)", "Plain")), "every mod's view is offered, told apart: " + display.options());
        ok(knob.options().equals(List.of("Original", "Knob")), "one view: " + knob.options());

        ok(StandIns.chosen(targets, k -> "").isEmpty() && StandIns.chosen(targets, k -> null).isEmpty(), "nothing picked: Bitwig's own everywhere");
        ok(StandIns.chosen(targets, k -> "gone").isEmpty(), "a picked view that isn't offered any more: Bitwig's own");
        ok(StandIns.chosen(List.of(), k -> "a-display").isEmpty(), "no views: nothing stands in");

        for (StandIns.Target t : targets)
            for (int i = 0; i < t.options().size(); i++) ok(t.position(t.choice(i)) == i, "option " + i + " of " + t.key() + " is kept and read back");
        ok(display.choice(-1).isEmpty() && display.choice(9).isEmpty(), "an option out of range: Bitwig's own");

        StandIns.Chosen c = StandIns.chosen(targets, Map.of(display.setting(), "b-display", knob.setting(), "a-knob")::get);
        ok(c.find("", DISPLAY, WT).kind().equals("b-display"), "found by document class");
        ok(c.find("wavetable.index", "float_core.knob_panel_item", WT).kind().equals("a-knob"), "found by help ID");
        ok(c.find("wavetable.index", DISPLAY, WT).kind().equals("a-knob"), "the help ID first");
        ok(c.find("", DISPLAY, OTHER) == null, "not on another module type");
        ok(c.find("", DISPLAY, null) == null, "not outside a module");
        ok(c.find(null, null, WT) == null && c.find("x", "y", WT) == null, "not on another item");

        c = StandIns.offered(targets);
        ok(c.all("wavetable.index", DISPLAY, WT).stream().map(StandIns.View::key).toList().equals(List.of(knob.key(), display.key())), "every item views can stand in for is known, picked or not");
        ok(StandIns.offered(List.of()).isEmpty(), "no views: none is known");

        ok(display.moduleName().equals("Grid module"), "no module name given: Grid module");
        ok(StandIns.targets(List.of(new StandIns.View("mod-a", WT, "k", "L", null, DISPLAY, "Wavetable display", "Wavetable"))).get(0).moduleName().equals("Wavetable"), "the module name a view gives");

        c = StandIns.chosen(targets, Map.of(display.setting(), "")::get);
        ok(c.isEmpty(), "back to Bitwig's own");

        if (bad == 0) System.out.println("STAND_INS_OK (" + n + " checks)");
        else { System.out.println(bad + " of " + n + " failed"); System.exit(1); }
    }
}
