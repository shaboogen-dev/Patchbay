import java.util.List;

import bml.nitro.OwnModulation;

/**
 * Offline test of the modulations a file names (OwnModulation): written, read back, and what isn't one passed by. No Bitwig needed:
 *
 *   javac -proc:none -d out src/bml/nitro/OwnModulation.java tests/OwnModulationTest.java
 *   java -cp out OwnModulationTest
 *
 * Prints OWN_MODULATION_OK when every check passes.
 */
public final class OwnModulationTest {
    static int bad;
    static void ok(boolean c, String what) { if (!c) { bad++; System.out.println("FAIL " + what); } }

    static boolean refused(String source, String parameter, double amount, int curve, String scale) {
        try { new OwnModulation(source, parameter, amount, true, curve, scale); return false; } catch (IllegalArgumentException e) { return true; }
    }

    public static void main(String[] a) {
        OwnModulation one = new OwnModulation("M4_SOURCE", "M0_PHASE", -0.1, true, 0, ""), two = new OwnModulation("M5_LFO", "M0_PHASE", 1.0E-7, false, 4, "M4_SOURCE");
        String list = two.addTo(one.addTo("M9_ENV"));
        ok(list.equals("M9_ENV,@M4_SOURCE;-0.1;1;0;,@M5_LFO;1.0E-7;0;4;M4_SOURCE"), "written: " + list);
        ok(OwnModulation.of("M0_PHASE", list).equals(List.of(one, two)), "read back: " + OwnModulation.of("M0_PHASE", list));
        ok(one.addTo("").equals("@M4_SOURCE;-0.1;1;0;") && one.addTo(null).equals(one.addTo("")), "the first in an empty list");
        for (String none : new String[] { null, "", "LFO", "M1_A,M2_B" }) ok(OwnModulation.of("P", none).isEmpty(), "none in " + none);
        for (String odd : new String[] { "@", "@A", "@A;x;1;0;", "@A;NaN;1;0;", "@A;1.0;2;0;", "@A;1.0;1;-1;", "@A;1.0;1;0", "@;1.0;1;0;" }) ok(OwnModulation.of("P", odd).isEmpty(), "not one: " + odd);
        ok(OwnModulation.of("P", "@A;x;1;0;,@B;0.5;1;0;").size() == 1, "one that can't be read doesn't take the next with it");
        ok(refused("A,B", "P", 1, 0, "") && refused("A", "P;Q", 1, 0, "") && refused("A", "P", Double.NaN, 0, "") && refused("A", "P", 1, -1, "") && refused("", "P", 1, 0, "") && refused("A", "P", 1, 0, "x;y"), "what a file can't hold is refused");
        System.out.println(bad == 0 ? "OWN_MODULATION_OK" : bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
