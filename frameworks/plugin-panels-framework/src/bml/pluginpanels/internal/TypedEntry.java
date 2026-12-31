package bml.pluginpanels.internal;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import bitwig.obf.anX; // Bitwig's value-text converter for a plug-in knob
import bitwig.obf.dNe; // a knob's converter between values and texts (typed entry)
import bitwig.obf.uUk; // a plug-in parameter
import com.bitwig.flt.document.core.master.device.dKO; // a plug-in parameter, as stored (asks the plug-in for value texts)

/**
 * A knob's converter for typed values (Ctrl-click opens Bitwig's value entry; on Enter it hands the
 * text here and applies the normalised value this returns, as one undo step), for a control whose
 * layout says {@code "typing": "mapping"} (the text in display units, converted by the control's
 * {@link ValueMap}) or {@code "normalised"} (a number from 0 to 1). Nothing is asked of the plug-in.
 * {@code "typing": "plugin"} keeps Bitwig's own converter, which asks the plug-in. On an alternative, typed text
 * first picks one of the alternative's {@code choices} by name ({@link #named}), and only then goes to its typing,
 * the plug-in's converter included.
 */
final class TypedEntry implements dNe {
    private final uUk parameter;
    private final anX bitwig; // Bitwig's own converter, for the value texts
    private final ValueMap values; // null: normalised
    private final List<Layouts.Choice> choices; // typed names, tried first
    private final boolean plugin; // after the names: the plug-in's converter

    TypedEntry(uUk parameter, dKO stored, ValueMap values) {
        this(parameter, stored, values, List.of(), false);
    }

    TypedEntry(uUk parameter, dKO stored, ValueMap values, List<Layouts.Choice> choices, boolean plugin) {
        this.parameter = parameter;
        this.bitwig = new anX(stored);
        this.values = values;
        this.choices = choices;
        this.plugin = plugin;
    }

    @Override
    public CompletionStage cfM(double value) {
        return bitwig.cfM(value); // the value's text
    }

    @Override
    public CompletionStage cfM(double value, boolean a, boolean b) {
        return bitwig.cfM(value, a, b);
    }

    @Override
    public CompletionStage cfM(String text, double current) {
        Double named = named(text, choices);
        if (named != null) return CompletableFuture.completedFuture(named); // the knob applies it, one undo step
        if (plugin) return bitwig.cfM(text, current); // the plug-in's text-to-value
        String name = Plugin.paramName(parameter);
        Double n = values != null ? values.typed(text) : normalised(text);
        if (n == null) {
            Panels.report("typed:" + name + ":" + text, "typed '" + text + "' for " + name + ": not understood (expected "
                    + (values == null ? "a number from 0 to 1" : "a number" + (values.unit.isEmpty() ? "" : " in " + values.unit)) + ")", null);
            return CompletableFuture.completedFuture(Double.NaN); // the knob drops it
        }
        return CompletableFuture.completedFuture(n); // the knob applies it, one undo step
    }

    /** Sync suffixes a plug-in may show after a note value ("1/8.", "1/8D", "1/8T"), longest first. */
    private static final List<String> SUFFIXES = List.of("triplet", "dotted", "trip", "dot", ".", "d", "t");

    /**
     * The value of the choice {@code text} names, or null: by name (case and spaces ignored), else with a sync
     * suffix taken off the text, the names or both, so "1/8T" and "1/8." pick "1/8", whatever sync the plug-in is on.
     */
    static Double named(String text, List<Layouts.Choice> choices) {
        if (choices.isEmpty()) return null;
        String typed = key(text);
        if (typed.isEmpty()) return null;
        for (Layouts.Choice c : choices) if (key(c.name()).equals(typed)) return c.value();
        String bare = bare(typed);
        for (Layouts.Choice c : choices) if (bare(key(c.name())).equals(bare)) return c.value();
        return null;
    }

    private static String key(String s) {
        return s.replace(" ", "").toLowerCase(Locale.ROOT);
    }

    /** {@code s} without one sync suffix (never down to nothing, and only after a digit: "hold" keeps its d). */
    private static String bare(String s) {
        for (String suffix : SUFFIXES)
            if (s.length() > suffix.length() && s.endsWith(suffix) && Character.isDigit(s.charAt(s.length() - suffix.length() - 1)))
                return s.substring(0, s.length() - suffix.length());
        return s;
    }

    /** A bare number from 0 to 1, or null. */
    private static Double normalised(String text) {
        try {
            double v = Double.parseDouble(text.trim().replace(',', '.'));
            return v >= 0 && v <= 1 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
