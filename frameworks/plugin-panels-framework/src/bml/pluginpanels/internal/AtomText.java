package bml.pluginpanels.internal;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.DoubleUnaryOperator;

import bitwig.obf.dNR; // a base of Bitwig's fields and knob faces: its converter (evx / FzB) and quantiser (cfM(dOt))
import bitwig.obf.dNe; // a field's converter between values and texts (the text it shows, typed entry)
import bitwig.obf.dOt; // Bitwig's quantiser: the value a drag lands on

/**
 * A number on a parameter that isn't a plug-in's (a Grid module's, a native device's): Bitwig's own field keeps its
 * binding, and this puts the layout's {@code value_format} on its text, reads typed text through the control's
 * {@code choices}, {@code values} or that format, and gives it the control's {@code snap}. The field's values are the
 * parameter's own; the layout's are normalised, so each goes through the parameter's range.
 * <p>
 * Safety: Bitwig calls these from its GUI thread, where an uncaught error ends Bitwig. So no lambda implements a Bitwig
 * interface here (Patchbay translates the method names of classes, not of lambdas: a lambda's method keeps its 6.1.4 name
 * and Bitwig, calling it by the installed version's name, fails with AbstractMethodError); each piece is called once
 * through Bitwig's interface before it is put on the field, and kept off if that fails; and every callback catches what it
 * throws, logs once and answers as Bitwig's own would. A value handed back is always finite and inside the parameter's range.
 */
final class AtomText implements dNe {
    private final dNe own; // Bitwig's converter, as the field was bound
    private final DoubleUnaryOperator toN, fromN; // the parameter's own value to normalised, and back
    private final Layouts.Format format;
    private final Layouts.Item item;

    private AtomText(dNe own, DoubleUnaryOperator toN, DoubleUnaryOperator fromN, Layouts.Item item) {
        this.own = own;
        this.toN = toN;
        this.fromN = fromN;
        this.format = item.format();
        this.item = item;
    }

    /** Puts the item's format, typing and snap on {@code field}, freshly bound to {@code p}; nothing when the item sets none. */
    static void apply(dNR field, Param p, Layouts.Item item) {
        boolean text = item.format().changesText() || item.values() != null || !item.choices().isEmpty();
        dNe own = field.evx();
        if (text && own != null) {
            dNe mine = of(own, p::toNormalized, p::fromNormalized, item);
            try {
                mine.cfM(p.fromNormalized(0.5)); // through Bitwig's interface: fails here, not in Bitwig's paint, if a name doesn't resolve
                field.FzB(mine);
            } catch (Throwable t) {
                Panels.report("atom-text:" + item.ref(), "'" + item.ref() + "': value_format and typing left out (Bitwig's own text kept): " + t, t);
            }
        }
        if (item.snap() != null && p.steps() == 0) {
            dOt q = quantiser(p::toNormalized, p::fromNormalized, item.snap());
            try {
                q.cfM(p.fromNormalized(0.5)); // the same check for the snap
                field.cfM(q);
            } catch (Throwable t) {
                Panels.report("atom-snap:" + item.ref(), "'" + item.ref() + "': snap left out (Bitwig's own drag kept): " + t, t);
            }
        }
    }

    /** The converter: {@code own} for what the item leaves to the parameter; {@code toN} / {@code fromN} its range. */
    static AtomText of(dNe own, DoubleUnaryOperator toN, DoubleUnaryOperator fromN, Layouts.Item item) {
        return new AtomText(own, toN, fromN, item);
    }

    /** The snap in the parameter's own values: the field's value normalised, snapped, and back. */
    static dOt quantiser(DoubleUnaryOperator toN, DoubleUnaryOperator fromN, Snap snap) {
        return new Quantiser(toN, fromN, snap);
    }

    /** The snap as Bitwig's quantiser: a class, so Patchbay translates its method's name (a lambda's it can't). */
    static final class Quantiser implements dOt {
        private final DoubleUnaryOperator toN, fromN;
        private final Snap snap;

        Quantiser(DoubleUnaryOperator toN, DoubleUnaryOperator fromN, Snap snap) {
            this.toN = toN;
            this.fromN = fromN;
            this.snap = snap;
        }

        @Override
        public double cfM(double v) { // the value a drag lands on, in the parameter's own values
            try {
                double n = toN.applyAsDouble(v);
                if (!Double.isFinite(n)) return v;
                double s = snap.cfM(Math.max(0, Math.min(1, n)));
                if (!Double.isFinite(s)) return v;
                double out = fromN.applyAsDouble(Math.max(0, Math.min(1, s)));
                return Double.isFinite(out) ? out : v;
            } catch (Throwable t) {
                Panels.report("atom-snap-run", "snap on a Grid parameter failed; the drag goes unsnapped: " + t, t);
                return v; // as Bitwig's field without a quantiser
            }
        }
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public CompletionStage cfM(double value) {
        try {
            if (!format.kind().isEmpty()) return CompletableFuture.completedFuture(FormattedValue.text(format, normalised(value)));
            return around(own.cfM(value));
        } catch (Throwable t) {
            failed("text", t);
            return own.cfM(value); // Bitwig's own text
        }
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public CompletionStage cfM(double value, boolean a, boolean b) {
        try {
            if (!format.kind().isEmpty()) return CompletableFuture.completedFuture(FormattedValue.text(format, normalised(value)));
            return around(own.cfM(value, a, b));
        } catch (Throwable t) {
            failed("text", t);
            return own.cfM(value, a, b);
        }
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public CompletionStage cfM(String text, double current) {
        try {
            Double n = TypedEntry.named(text, item.choices());
            if (n == null && item.values() != null) n = item.values().typed(text);
            if (n == null && format.kind().equals("map")) n = TypedEntry.named(text, format.map());
            if (n == null && (format.kind().equals("range") || format.kind().equals("percent"))) n = inFormat(text);
            if (n != null && Double.isFinite(n)) {
                double out = fromN.applyAsDouble(Math.max(0, Math.min(1, n)));
                if (Double.isFinite(out)) return CompletableFuture.completedFuture(out);
            }
        } catch (Throwable t) {
            failed("typing", t);
        }
        return own.cfM(text, current); // the parameter's own reading
    }

    /** A value of the parameter's as 0 to 1, whatever comes in. */
    private double normalised(double v) {
        double n = toN.applyAsDouble(v);
        return Double.isFinite(n) ? Math.max(0, Math.min(1, n)) : 0;
    }

    private void failed(String what, Throwable t) {
        Panels.report("atom-" + what + ":" + item.ref(), "'" + item.ref() + "': its " + what + " failed, Bitwig's own used: " + t, t);
    }

    /** Typed text as a number in the format's range (its unit optional), normalised; null when it isn't one. */
    private Double inFormat(String text) {
        String t = format.around("").isEmpty() ? text : text.replace(format.prefix(), "").replace(format.suffix(), "");
        t = t.trim().toLowerCase(Locale.ROOT);
        String unit = format.unit().toLowerCase(Locale.ROOT);
        if (!unit.isEmpty() && t.endsWith(unit)) t = t.substring(0, t.length() - unit.length()).trim();
        double v;
        try { v = Double.parseDouble(t.replace(',', '.')); } catch (NumberFormatException e) { return null; }
        if (format.scale() != null) return format.scale().normalised(v);
        return format.hi() == format.lo() ? null : (v - format.lo()) / (format.hi() - format.lo());
    }

    /** The parameter's own text with the layout's prefix and suffix. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private CompletionStage around(CompletionStage text) {
        if (!format.changesText()) return text;
        return text.thenApply(t -> t == null || t.toString().isEmpty() ? t : format.around(t.toString()));
    }
}
