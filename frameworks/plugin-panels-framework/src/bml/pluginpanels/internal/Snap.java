package bml.pluginpanels.internal;

import java.util.List;

import bitwig.obf.dNR; // a base of Bitwig's knob faces: holds the quantiser a drag goes through
import bitwig.obf.dOt; // Bitwig's knob quantiser: normalised value in, normalised value out

/**
 * A knob's {@code snap}: what it lands on when dragged, through Bitwig's own knob quantiser (the slot Bitwig's
 * stepped knobs use), so the knob stays bound to the real parameter. Only what the knob sets snaps: the parameter
 * stays continuous, and automation drawn in a lane, modulation and controllers are untouched. A parameter that already
 * steps (a plug-in's own steps, a whole-number or choice parameter) keeps its own steps. Off when left out.
 * <ul>
 * <li>{@code "snap": N} (2 to 1000): N evenly spaced positions from 0 to 1 (13 = 12 equal steps);</li>
 * <li>{@code "snap": {"step": x}}: steps of x in the control's {@code values} units, through its curve;</li>
 * <li>{@code "snap": "choices"}: only the control's {@code choices}.</li>
 * </ul>
 */
final class Snap implements dOt {
    private final int count;               // N positions, or 0
    private final double size;             // a step in values units, or 0
    private final ValueMap values;         // for a size
    private final List<Layouts.Choice> choices; // for "choices", else empty

    private Snap(int count, double size, ValueMap values, List<Layouts.Choice> choices) {
        this.count = count;
        this.size = size;
        this.values = values;
        this.choices = choices;
    }

    /** An item's {@code snap}, or null for none; {@code values} and {@code choices} are the item's own. */
    static Snap parse(Object o, ValueMap values, List<Layouts.Choice> choices, String where) {
        if (o == null || Boolean.FALSE.equals(o)) return null;
        if (o instanceof Double d) {
            if (d != Math.rint(d) || d < 2 || d > 1000) throw new IllegalArgumentException(where + ": a whole number from 2 to 1000 (the positions from 0 to 1)");
            return new Snap((int) Math.round(d), 0, null, List.of());
        }
        if ("choices".equals(o)) {
            if (choices.isEmpty()) throw new IllegalArgumentException(where + ": \"choices\" needs the control's \"choices\"");
            return new Snap(0, 0, null, choices);
        }
        if (o instanceof java.util.Map<?, ?> m) {
            for (Object k : m.keySet()) if (!"step".equals(k)) throw new IllegalArgumentException(where + ": unknown key '" + k + "' (step)");
            if (!(m.get("step") instanceof Double s) || !(s > 0)) throw new IllegalArgumentException(where + ".step: a number above 0, in the control's values units");
            if (values == null) throw new IllegalArgumentException(where + ".step needs the control's \"values\" (its units)");
            return new Snap(0, s, values, List.of());
        }
        throw new IllegalArgumentException(where + ": a number of positions, {\"step\": x} or \"choices\"");
    }

    /** Puts this snap on a freshly bound knob, unless the parameter steps by itself. Call after every bind: binding sets Bitwig's own. */
    void apply(dNR knob, Param p) { // a knob, or a number field
        if (p.steps() > 0) return; // the parameter's own steps
        knob.cfM(this);           // the knob's quantiser
    }

    @Override
    public double cfM(double n) { // the quantiser: the normalised value a drag lands on
        n = Math.max(0, Math.min(1, n));
        if (count >= 2) return Math.round(n * (count - 1)) / (double) (count - 1);
        if (size > 0) {
            double v = values.display(n), base = values.min;
            return values.normalised(base + Math.round((v - base) / size) * size); // clamped to the range
        }
        double best = n, gap = Double.MAX_VALUE;
        for (Layouts.Choice c : choices) {
            double d = Math.abs(c.value() - n);
            if (d < gap) { gap = d; best = c.value(); }
        }
        return best;
    }
}
