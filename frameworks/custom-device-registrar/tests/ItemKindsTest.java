package bml.nitro.internal.items;

import java.util.List;

/**
 * Offline test of how Framework: Nitro Devices chooses panel item kinds from the mods' declarations (ItemKinds): a kind
 * one mod declares is used; a kind two mods declare is refused for both, whatever their order; bad names and missing
 * factories are refused; one mod declaring a kind twice is one declaration.
 *
 *   javac -d out src/.../items/ItemKinds.java tests/ItemKindsTest.java && java -cp out ...ItemKindsTest
 *
 * Prints ITEM_KINDS_OK, or the first failure and exits 1.
 */
public final class ItemKindsTest {
    static int failures;

    public static void main(String[] args) {
        var a = new ItemKinds.Declared("nitro-panel-items", "piano-roll", "x.PianoRoll$Factory");
        var b = new ItemKinds.Declared("nitro-panel-items", "scope", "x.Scope$Factory");
        var c = new ItemKinds.Declared("other-items", "scope", "y.OtherScope");
        var d = new ItemKinds.Declared("other-items", "meter", "y.Meter");

        ItemKinds.Result one = ItemKinds.resolve(List.of(a, b));
        expect(one.used().keySet().equals(java.util.Set.of("piano-roll", "scope")) && one.refused().isEmpty() && one.problems().isEmpty(),
               "one mod: both kinds used, no problems " + one);

        for (List<ItemKinds.Declared> order : List.of(List.of(a, b, c, d), List.of(d, c, b, a))) {
            ItemKinds.Result two = ItemKinds.resolve(order);
            expect(!two.used().containsKey("scope"), "a duplicate kind is not used: " + two.used().keySet());
            expect(two.refused().get("scope").equals(List.of("nitro-panel-items", "other-items")), "refused for both mods: " + two.refused());
            expect(two.used().keySet().equals(java.util.Set.of("piano-roll", "meter")), "the other kinds still used: " + two.used().keySet());
            expect(two.problems().size() == 1 && two.problems().get(0).contains("\"scope\"") && two.problems().get(0).contains("nitro-panel-items and other-items"),
                   "one problem naming the kind and both mods: " + two.problems());
        }

        ItemKinds.Result same = ItemKinds.resolve(List.of(b, b));
        expect(same.used().containsKey("scope") && same.refused().isEmpty(), "one mod declaring a kind twice is one declaration");

        ItemKinds.Result bad = ItemKinds.resolve(List.of(new ItemKinds.Declared("m", "bad kind", "z.Z"), new ItemKinds.Declared("m", "ok", " ")));
        expect(bad.used().isEmpty() && bad.problems().size() == 2, "a kind that isn't a plain name, or has no factory, is refused: " + bad.problems());

        if (failures > 0) {
            System.out.println("ITEM_KINDS_FAIL " + failures);
            System.exit(1);
        }
        System.out.println("ITEM_KINDS_OK: a kind declared by one mod is used; a kind declared by two is refused for both, in either order, "
                           + "with one problem naming both; a bad name or missing factory is refused");
    }

    static void expect(boolean ok, String what) {
        if (ok) return;
        failures++;
        System.out.println("  FAIL " + what);
    }
}
