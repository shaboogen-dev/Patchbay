package bml.pluginpanels.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import bitwig.obf.LJt; // a text value
import bitwig.obf.dpN; // Bitwig's UI thread
import bitwig.obf.dve; // a widget
import bitwig.obf.foz; // a listener

/**
 * {@code visible_if} and {@code enabled_if}: whether an item, a row, a canvas or a column shows, and whether it can be
 * used, from the values of the plug-in's own parameters. {@code {"all": [<condition>, ...]}} holds while all of them
 * do, {@code {"any": [...]}} while one does; a condition is {@code {"param": <ref>, "<comparison>": <value>}}. Nothing
 * here ever writes a parameter. A condition that can't be read, or whose parameter or option the plug-in doesn't
 * have, is logged and its whole {@code visible_if} (or {@code enabled_if}) left out: the item shows and can be used.
 *
 * <p>One listener per parameter for the whole shell, coalesced onto Bitwig's UI thread (as {@link Alternatives}), sees
 * every change (automation, the plug-in's own window, presets, undo); {@link Conditional} shows the result.
 */
final class Conditions {
    /** Comparisons with a number (normalised, 0 to 1), and {@code between} with two. */
    static final List<String> NUMBERS = List.of("above", "below", "at_least", "at_most", "between");
    /** Rounding: the last digits of a value as written in a shell, and a plug-in's 32-bit values. */
    private static final double EXACT = 1e-6;

    /**
     * One condition: {@code op} is "on" (then {@code lo} 1: is on, 0: is off), "is", "is_not" (an option's {@code name}
     * in lower case, or null and the number {@code lo}) or one of {@link #NUMBERS} ({@code lo}, and {@code hi} for between).
     */
    record Test(String param, String op, String name, double lo, double hi) {
        boolean holds(double n, String option, int steps) {
            return switch (op) {
                case "on" -> n >= 0.5 == (lo == 1);
                case "is" -> name != null ? name.equals(option) : same(n, steps);
                case "is_not" -> name != null ? !name.equals(option) : !same(n, steps);
                case "above" -> n > lo + EXACT;
                case "below" -> n < lo - EXACT;
                case "at_least" -> n >= lo - EXACT;
                case "at_most" -> n <= lo + EXACT;
                default -> n >= lo - EXACT && n <= hi + EXACT; // between: both ends included
            };
        }

        /** The same value: the same step, or within half a thousandth of a continuous parameter's range. */
        private boolean same(double n, int steps) {
            return Math.abs(n - lo) < (steps > 1 ? 0.5 / (steps - 1) : 0.0005);
        }
    }

    /** Conditions of which all, or any one, must hold. */
    record Rule(boolean any, List<Test> tests) {
    }

    /** An item's two rules (null: none) and what couldn't be read of them. */
    record Spec(Rule visible, Rule enabled, List<String> problems) {
        static final Spec NONE = new Spec(null, null, List.of());

        boolean isEmpty() {
            return visible == null && enabled == null;
        }
    }

    // ---------- reading ----------

    /** The {@code visible_if} and {@code enabled_if} of {@code o}. Never throws: what can't be read is a problem, and left out. */
    static Spec parse(Map<String, Object> o) {
        if (!o.containsKey("visible_if") && !o.containsKey("enabled_if")) return Spec.NONE;
        List<String> problems = new ArrayList<>();
        return new Spec(rule(o, "visible_if", problems), rule(o, "enabled_if", problems), problems);
    }

    private static Rule rule(Map<String, Object> o, String key, List<String> problems) {
        Object v = o.get(key);
        if (v == null) return null;
        try {
            if (!(v instanceof Map<?, ?> m) || m.size() != 1 || !(m.get("all") != null || m.get("any") != null))
                throw new IllegalArgumentException("needs {\"all\": [...]} or {\"any\": [...]}");
            boolean any = m.containsKey("any");
            if (!(m.values().iterator().next() instanceof List<?> list)) throw new IllegalArgumentException("needs a list of conditions");
            List<Test> tests = new ArrayList<>();
            for (Object c : list) tests.add(test(c));
            return tests.isEmpty() ? null : new Rule(any, List.copyOf(tests));
        } catch (IllegalArgumentException e) {
            problems.add(key + " " + e.getMessage());
            return null;
        }
    }

    private static Test test(Object o) {
        if (!(o instanceof Map<?, ?> m) || !(m.get("param") instanceof String param) || param.isBlank())
            throw new IllegalArgumentException("has a condition without a \"param\"");
        param = param.trim();
        if (m.size() != 2) throw new IllegalArgumentException("on '" + param + "' needs one comparison");
        String op = null;
        for (Object k : m.keySet()) if (!"param".equals(k)) op = String.valueOf(k);
        Object v = m.get(op);
        if (op.equals("on") && v instanceof Boolean on) return new Test(param, op, null, on ? 1 : 0, 0);
        if (op.equals("is") || op.equals("is_not")) {
            if (v instanceof String name && !name.isBlank()) return new Test(param, op, name.trim().toLowerCase(Locale.ROOT), 0, 0);
            return new Test(param, op, null, number(v, param, op), 0);
        }
        if (op.equals("between")) {
            if (!(v instanceof List<?> ends) || ends.size() != 2) throw new IllegalArgumentException("on '" + param + "': between needs [from, to]");
            double a = number(ends.get(0), param, op), b = number(ends.get(1), param, op);
            return new Test(param, op, null, Math.min(a, b), Math.max(a, b));
        }
        if (NUMBERS.contains(op)) return new Test(param, op, null, number(v, param, op), 0);
        throw new IllegalArgumentException("on '" + param + "' can't be read: " + op + " " + v);
    }

    private static double number(Object v, String param, String op) {
        if (v instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() <= 1) return n.doubleValue();
        throw new IllegalArgumentException("on '" + param + "': " + op + " needs a number from 0 to 1");
    }

    // ---------- following the parameters ----------

    /** A condition on the plug-in's parameter, with the names of its options when it compares one. */
    record Check(Param param, Test test, List<Layouts.Choice> options) {
        boolean holds() {
            return test.holds(param.normalized(), test.name() == null ? "" : Alternatives.current(param, options), param.steps());
        }
    }

    /** A rule on the plug-in's parameters. */
    record Bound(boolean any, List<Check> checks) {
        boolean holds() {
            for (Check c : checks) if (c.holds() == any) return any;
            return !any;
        }
    }

    /** An item's rules on the plug-in's parameters (null: always). */
    record Pair(Bound visible, Bound enabled) {
    }

    private record Watched(WeakReference<Conditional> widget, Pair rules) {
    }

    /** What one shell's conditions follow, for as long as its widgets are alive. */
    static final class Watch {
        private final List<Watched> items = new ArrayList<>();
        private final Set<Param> values = new LinkedHashSet<>();
        private final Set<Param> texts = new LinkedHashSet<>(); // compared by option name: the display text can arrive after the value
        private final foz changed = event -> changedSoon();
        private boolean queued;

        /** {@code widget} follows {@code rules} from now on, starting with how they are. */
        dve follow(dve widget, Pair rules) {
            Conditional c = Conditional.around(widget);
            show(c, rules);
            items.add(new Watched(new WeakReference<>(c), rules));
            for (Bound b : new Bound[] { rules.visible(), rules.enabled() }) {
                if (b == null) continue;
                for (Check k : b.checks()) {
                    if (values.add(k.param())) k.param().listen(changed);
                    LJt text = k.test().name() == null || !texts.add(k.param()) ? null : k.param().text();
                    if (text != null) text.addListener(changed);
                }
            }
            return c;
        }

        /** Shows how the rules are now; when they can't be read, the item shows and can be used. */
        private static void show(Conditional widget, Pair rules) {
            boolean visible = true, enabled = true;
            try {
                visible = rules.visible() == null || rules.visible().holds();
                enabled = rules.enabled() == null || rules.enabled().holds();
            } catch (Throwable t) {
                visible = enabled = true;
                Panels.report("conditions", "a condition could not be read; its item shows and can be used", t);
            }
            widget.show(visible, enabled);
        }

        private void changedSoon() {
            if (queued) return;
            queued = true;
            dpN.TVZ().asyncExec(() -> {
                queued = false;
                try {
                    items.removeIf(w -> w.widget().get() == null);
                    if (items.isEmpty()) { // the shell is gone
                        stop();
                        return;
                    }
                    for (Watched w : items) {
                        Conditional c = w.widget().get();
                        if (c != null) show(c, w.rules());
                    }
                } catch (Throwable t) {
                    Panels.report("conditions-follow", "a shell stopped following its conditions", t);
                }
            });
        }

        private void stop() {
            for (Param p : values) p.unlisten(changed);
            for (Param p : texts) {
                LJt text = p.text();
                if (text != null) text.removeListener(changed);
            }
            values.clear();
            texts.clear();
        }
    }

    private Conditions() {
    }
}
