package bml.themes.internal;

import bitwig.obf.eeY;
import bitwig.obf.iok;

/**
 * Colours Bitwig computes instead of registering by name, under the keys of Berikai's Bitwig Theme
 * Editor 2.4.0-dev1: the EQ's eight bands (and its curve line without gradients), the Note FX
 * chain's positions, and named colours resolved for a relative style, with "Same as background"
 * resolved through the key {@code Knob Body} (Bitwig Theme Editor 2.4.0). A key the theme doesn't
 * name keeps Bitwig's colour. A route the theme names no key for costs one field read per call.
 */
final class HardcodedColors {
    private static final String[] EQ_BANDS = {
        "EQ Band 1", "EQ Band 2", "EQ Band 3", "EQ Band 4", "EQ Band 5", "EQ Band 6", "EQ Band 7", "EQ Band 8"};
    private static final int NOTE_FX_CHAINS = 32;
    private static final String[] NOTE_FX_KEYS = new String[NOTE_FX_CHAINS];
    static {
        for (int i = 0; i < NOTE_FX_CHAINS; i++) NOTE_FX_KEYS[i] = "Note FX Chain " + (i + 1);
    }

    /** Whether the theme in use names an EQ colour. */
    static volatile boolean EQ = ThemeRuntime.namesAny(EQ_BANDS) || ThemeRuntime.namesAny("EQ Curve Line");
    /** Whether the theme in use names a Note FX chain colour. */
    static volatile boolean NOTE_FX = ThemeRuntime.namesAny(NOTE_FX_KEYS);

    static final String KNOB_BODY = "Knob Body", SAME_AS_BACKGROUND = "Same as background";
    /**
     * The theme's {@code Knob Body}, or null for Bitwig's own. As in Bitwig Theme Editor, a value with
     * no alpha counts as not set: Bitwig's palette has no colour of its own there (the knob body is
     * worked out from the background), so a theme exported with every key holds a transparent one.
     */
    static volatile iok knobBody = knobBody();

    private static iok knobBody() {
        Integer argb = ThemeRuntime.themedArgb(KNOB_BODY);
        return argb == null || (argb >>> 24) == 0 ? null : ThemeRuntime.themedColor(KNOB_BODY);
    }

    /** Another colour theme is in use: the routes follow it. */
    static void refresh() {
        EQ = ThemeRuntime.namesAny(EQ_BANDS) || ThemeRuntime.namesAny("EQ Curve Line");
        NOTE_FX = ThemeRuntime.namesAny(NOTE_FX_KEYS);
        knobBody = knobBody();
        loggedKnob = false;
    }

    private static boolean loggedEq, loggedNoteFx, loggedRelative, loggedKnob;

    private HardcodedColors() {
    }

    /** The EQ's colour for a pitch, by BTE 2.4.0-dev1's band thresholds in Bitwig's pitch units. */
    static iok eqColor(iok color, double pitch) {
        if (color == null) return null;
        final String key;
        if (ThemeRuntime.gradientDisabled()) key = "EQ Curve Line";
        else if (pitch <= 24d) key = EQ_BANDS[0];
        else if (pitch <= 39d) key = EQ_BANDS[1];
        else if (pitch <= 57d) key = EQ_BANDS[2];
        else if (pitch <= 78d) key = EQ_BANDS[3];
        else if (pitch <= 101d) key = EQ_BANDS[4];
        else if (pitch <= 123d) key = EQ_BANDS[5];
        else if (pitch <= 140d) key = EQ_BANDS[6];
        else key = EQ_BANDS[7];
        iok themed = ThemeRuntime.themedColor(key);
        if (themed == null) return color;
        if (!loggedEq) {
            loggedEq = true;
            ThemeRuntime.MOD.log("Applied first EQ colour: " + key);
        }
        return themed;
    }

    /** The Note FX chain's colour for a position (from 0). */
    static iok noteFxColor(iok color, int index) {
        if (color == null || index >= NOTE_FX_CHAINS) return color;
        iok themed = ThemeRuntime.themedColor(NOTE_FX_KEYS[index]);
        if (themed == null) return color;
        if (!loggedNoteFx) {
            loggedNoteFx = true;
            ThemeRuntime.MOD.log("Applied first Note FX chain colour: " + NOTE_FX_KEYS[index]);
        }
        return themed;
    }

    /**
     * A named colour resolved for a relative style: the theme's value for the colour's name. As in
     * Bitwig Theme Editor, a value with no alpha counts as not set here: a theme exported with every
     * key holds transparent values for colours Bitwig works out from a background.
     */
    static iok relativeStyle(iok color, eeY named) {
        if (named == null || color == null || !ThemeRuntime.hasColors()) return color;
        String name;
        try {
            name = named.toString(); // the colour's name
        } catch (Throwable t) {
            return color;
        }
        if (name == null || name.isBlank()) return color;
        if (name.equals(SAME_AS_BACKGROUND) || name.equals(KNOB_BODY)) return knobBody(color);
        if (name.equals("Transparent") || name.equals("Image Source") || name.equals("Inherited")) return color;
        iok themed = ThemeRuntime.themedColor(name);
        if (themed == null || themed.hUR() == 0f) return color; // no alpha counts as not set, as in Bitwig Theme Editor
        if (!loggedRelative) {
            loggedRelative = true;
            ThemeRuntime.MOD.log("Applied first relative style colour: " + name);
        }
        return themed;
    }

    /**
     * A colour resolved against a background colour rather than a widget, as Bitwig's device panels
     * do for a few of their own colours (the knob body among them): the theme's {@code Knob Body}
     * for "Knob Body" and "Same as background", else Bitwig's own. Without the key this costs one
     * field read.
     */
    static iok knobBodyAgainstBackground(iok color, eeY named) {
        if (knobBody == null || named == null || color == null) return color;
        String name;
        try {
            name = named.toString();
        } catch (Throwable t) {
            return color;
        }
        return KNOB_BODY.equals(name) || SAME_AS_BACKGROUND.equals(name) ? knobBody(color) : color;
    }

    /**
     * A named colour that a device panel ({@code fNT}) resolves against a background colour rather
     * than a widget: {@code Display Background}, {@code Knob Value Background}, {@code Button background}
     * and the colour it picks for a value's type. The theme's value for the name (a value with no
     * alpha counts as not set), else Bitwig's. Runs only while that panel paints.
     */
    static iok againstBackground(eeY named, iok background) {
        iok stock = named.cfM(background);
        if (stock == null || !ThemeRuntime.hasColors()) return stock;
        String name;
        try {
            name = named.toString();
        } catch (Throwable t) {
            return stock;
        }
        if (name == null || KNOB_BODY.equals(name) || SAME_AS_BACKGROUND.equals(name)) return stock; // already the theme's
        iok themed = ThemeRuntime.themedColor(name);
        return themed == null || themed.hUR() == 0f ? stock : themed;
    }

    /** The theme's {@code Knob Body}, or Bitwig's colour. */
    private static iok knobBody(iok color) {
        iok themed = knobBody;
        if (themed == null) return color;
        if (!loggedKnob) {
            loggedKnob = true;
            ThemeRuntime.MOD.log("Applied first Knob Body colour");
        }
        return themed;
    }
}
