package bml.nitro;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A modulation that a Grid module's or modulator's file gives each new one made from it: by its own modulation source, onto
 * its own parameter. Bitwig keeps modulations in the project, not in the file, so the file names them in a field Bitwig
 * already reads, and the framework makes them when a new one is put in, in the same undo step. They are Bitwig's own from
 * then on: a saved one, or a copy of one, has what the user left in it.
 *
 * <p>The place in the file: the parameter's list of modulation sources it refuses (3826, names separated by commas). A
 * mark there is a name no source has, so Bitwig without the framework passes it by:
 * {@code @<source>;<amount>;<enabled>;<curve>;<scale>}. See "Modulations inside a file" in the README.
 *
 * <p>Since 1.9.0-dev.35.
 *
 * @param source    the source's name in the file (3640)
 * @param parameter the parameter's name in the file (701)
 * @param amount    as Bitwig keeps it in a patch (3634)
 * @param enabled   Bitwig's {@code modulation_enabled} (11579)
 * @param curve     Bitwig's number for its transfer curve (11340), 0 for a straight one
 * @param scale     the name of the file's source that scales it (11564), or empty
 */
public record OwnModulation(String source, String parameter, double amount, boolean enabled, int curve, String scale) {
    private static final Pattern MARK = Pattern.compile("@([^;,]+);([^;,]+);([01]);(\\d{1,9});([^;,]*)");

    public OwnModulation {
        if (!plain(source) || !plain(parameter) || !scale.isEmpty() && !plain(scale) || !Double.isFinite(amount) || curve < 0)
            throw new IllegalArgumentException("can't be written in a file: " + source + " onto " + parameter + ", " + amount);
    }

    private static boolean plain(String name) { return !name.isEmpty() && name.indexOf(',') < 0 && name.indexOf(';') < 0; }

    /** The parameter's list of refused sources ({@code refused}), with this one's mark added. */
    public String addTo(String refused) {
        String mark = "@" + source + ";" + amount + ";" + (enabled ? 1 : 0) + ";" + curve + ";" + scale;
        return refused == null || refused.isEmpty() ? mark : refused + "," + mark;
    }

    /** Those named in the list of refused sources of {@code parameter}. A mark that can't be read is left out. */
    public static List<OwnModulation> of(String parameter, String refused) {
        if (refused == null || refused.indexOf('@') < 0) return List.of();   // nearly every parameter there is
        List<OwnModulation> all = new ArrayList<>();
        for (String name : refused.split(",")) {
            Matcher m = MARK.matcher(name);
            if (!m.matches()) continue;
            try {
                all.add(new OwnModulation(m.group(1), parameter, Double.parseDouble(m.group(2)), m.group(3).equals("1"), Integer.parseInt(m.group(4)), m.group(5)));
            } catch (IllegalArgumentException unread) {
                // not one of ours
            }
        }
        return all;
    }
}
