package bml.pluginpanels.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import bitwig.obf.AQw; // an on/off value a widget can show and set
import bitwig.obf.LJt; // a text value a label can show
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.dve; // a widget
import bitwig.obf.foz; // a listener
import bitwig.obf.rMe; // a value a widget can show and set

/**
 * A control's {@code alternatives}: the parameter it is bound to follows other parameters' values. Each rule names
 * a condition parameter and the options (or the normalised range) it must be in, and the parameter to bind while it
 * is; the first rule that matches wins, and with none the control keeps its own parameter. One value listener per
 * condition parameter, coalesced onto Bitwig's UI thread (as {@link ModeColours}), sees every change (automation,
 * the plug-in's own window, presets, undo); a switch rebinds the control's widgets in place, so nothing is laid out
 * again. The adapters here ({@link Text}, {@link Toggle}, {@link Choice}, {@link Reset}) follow the active parameter.
 */
final class Alternatives {
    /** One rule: while {@code condition} is one of {@code names} (lower case; null: by range) or in lo..hi, bind {@code bind}. */
    record Rule(Param condition, List<Layouts.Choice> options, Set<String> names, double lo, double hi, Param bind, Layouts.Alternative spec) {
        boolean matches() {
            double n = condition.normalized();
            if (names == null) return n >= lo - 1e-9 && n <= hi + 1e-9;
            return names.contains(current(condition, options));
        }
    }

    /**
     * The condition parameter's current option (lower case): its display text when that is one of its option names
     * (a plug-in's options needn't be evenly spaced, and its current text is always right), else by value: the nearest
     * of {@code options}, else its step name.
     */
    static String current(Param p, List<Layouts.Choice> options) {
        String text = p.display().trim().toLowerCase(Locale.ROOT);
        if (!text.isEmpty()) {
            if (!options.isEmpty()) {
                for (Layouts.Choice c : options) if (c.name().trim().toLowerCase(Locale.ROOT).equals(text)) return text;
            } else {
                for (String s : p.stepNames()) if (s.trim().toLowerCase(Locale.ROOT).equals(text)) return text;
            }
        }
        return option(p, options);
    }

    private final Param own;
    private final List<Rule> rules;
    private final List<Runnable> followers = new ArrayList<>();
    private final foz changed = event -> changedSoon();
    private final List<Param> watched = new ArrayList<>();
    private WeakReference<dve> anchor = new WeakReference<>(null);
    private Rule active; // null: the control's own parameter
    private boolean queued;

    Alternatives(Param own, List<Rule> rules) {
        this.own = own;
        this.rules = rules;
        this.active = pick();
    }

    /** The name of a condition parameter's current option (lower case): the nearest of {@code options}, else its step name; "" with neither. */
    static String option(Param p, List<Layouts.Choice> options) {
        double n = p.normalized();
        if (!options.isEmpty()) {
            Layouts.Choice best = options.get(0);
            for (Layouts.Choice c : options) if (Math.abs(c.value() - n) < Math.abs(best.value() - n)) best = c;
            return best.name().trim().toLowerCase(Locale.ROOT);
        }
        String[] steps = p.stepNames();
        if (steps.length == 0) return "";
        int i = (int) Math.round(Math.max(0, Math.min(1, n)) * (steps.length - 1));
        return steps[i].trim().toLowerCase(Locale.ROOT);
    }

    /** The parameter the control shows now. */
    Param active() {
        return active == null ? own : active.bind();
    }

    /** The active alternative (its values, typing and choices), or null while the control shows its own parameter. */
    Layouts.Alternative spec() {
        return active == null ? null : active.spec();
    }

    /** Whether the control shows its own parameter (its layout's format, typing and choices apply). */
    boolean own() {
        return active == null;
    }

    private Rule pick() {
        for (Rule r : rules) if (r.matches()) return r;
        return null;
    }

    /** Runs {@code follow} on Bitwig's UI thread after each switch. */
    void follow(Runnable follow) {
        followers.add(follow);
    }

    /** Starts watching the condition parameters, for as long as {@code widget} (the control) is alive. */
    void start(dve widget) {
        anchor = new WeakReference<>(widget);
        Set<Param> conditions = new LinkedHashSet<>();
        for (Rule r : rules) conditions.add(r.condition());
        for (Param p : conditions) {
            p.listen(changed); // value listener
            LJt text = p.text(); // the display text: it can arrive after the value
            if (text != null) text.addListener(changed);
            watched.add(p);
        }
    }

    private void stop() {
        for (Param p : watched) {
            p.unlisten(changed);
            LJt text = p.text();
            if (text != null) text.removeListener(changed);
        }
        watched.clear();
    }

    private void changedSoon() {
        if (queued) return;
        queued = true;
        dpN.TVZ().asyncExec(() -> {
            queued = false;
            try {
                if (anchor.get() == null) { // the shell is gone
                    stop();
                    return;
                }
                Rule next = pick();
                if (next == active) return;
                active = next;
                for (Runnable f : followers) f.run();
            } catch (Throwable t) {
                Panels.report("alternatives", "a control stopped following " + own.name() + "'s alternatives", t);
            }
        });
    }

    /** A value that follows the active parameter: its listeners move with it and hear every switch. */
    private abstract static class Switched<T extends rMe> implements rMe {
        private final List<foz> listeners = new ArrayList<>();
        T now;

        Switched(T first) {
            now = first;
        }

        final void to(T next) {
            for (foz l : listeners) now.removeListener(l);
            now = next;
            for (foz l : listeners) next.addListener(l);
            for (foz l : List.copyOf(listeners)) l.eventOccurred(null);
        }

        @Override public Object getValue() { return now.getValue(); }
        @Override public void setValue(Object value) { now.setValue(value); }
        @Override public boolean isSettable() { return now.isSettable(); }
        @Override public boolean isObservable() { return true; }

        @Override
        public void addListener(foz listener) {
            listeners.add(listener);
            now.addListener(listener);
        }

        @Override
        public void removeListener(foz listener) {
            listeners.remove(listener);
            now.removeListener(listener);
        }
    }

    /** A text (a value text or a name) that follows the active parameter. */
    static final class Text extends Switched<LJt> implements LJt {
        Text(Alternatives alternatives, Function<Param, LJt> of) {
            super(of.apply(alternatives.active()));
            alternatives.follow(() -> to(of.apply(alternatives.active())));
        }
    }

    /** A text that is always the name of {@code p} (it never changes; a {@link Text} switches between them). */
    static LJt name(Param p) {
        String name = p.name();
        return new LJt() {
            @Override public Object getValue() { return name; }
            @Override public void setValue(Object value) { }
            @Override public boolean isSettable() { return false; }
            @Override public boolean isObservable() { return false; }
            @Override public void addListener(foz listener) { }
            @Override public void removeListener(foz listener) { }
        };
    }

    /** A toggle's on/off value on the active parameter. */
    static final class Toggle extends Switched<ToggleValue> implements AQw {
        Toggle(Alternatives alternatives) {
            super(new ToggleValue(alternatives.active()));
            alternatives.follow(() -> to(new ToggleValue(alternatives.active())));
        }

        @Override public boolean getBoolValue() { return now.getBoolValue(); }
        @Override public void setBoolValue(boolean on) { now.setBoolValue(on); }
    }

    /** A dropdown's choice on the active parameter; {@code items} is told the new items at each switch. */
    static final class Choice extends Switched<StepChoice> {
        Choice(Alternatives alternatives, Function<Param, StepChoice> of, java.util.function.Consumer<StepChoice> items) {
            super(of.apply(alternatives.active()));
            alternatives.follow(() -> {
                StepChoice next = of.apply(alternatives.active());
                items.accept(next);
                to(next);
            });
        }

        StepChoice current() {
            return now;
        }
    }

    /** A knob's set-to-default listener on the active parameter. */
    static final class Reset implements foz {
        private final Alternatives alternatives;

        Reset(Alternatives alternatives) {
            this.alternatives = alternatives;
        }

        @Override
        public void eventOccurred(Object event) {
            new ResetToDefault(alternatives.active()).eventOccurred(event);
        }
    }
}
