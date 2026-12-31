package bml.pluginpanels.internal;

import java.util.Map;
import java.util.WeakHashMap;

import bitwig.obf.LJt; // a text value
import bitwig.obf.fU; // how a value's text is written (with its unit, with Unicode)
import bitwig.obf.foz; // a listener
import bitwig.obf.jsd; // a device in a device chain
import bitwig.obf.uUk; // a plug-in parameter
import bitwig.obf.v3U; // a parameter (value atom): a Grid module's, a native device's
import com.bitwig.flt.control_surface.values.RangedValueTarget; // a value as Bitwig's controllers see it
import com.bitwig.flt.control_surface.values.ValueAtomParameterTarget; // makes the target for a parameter
import com.bitwig.ramona.core.AVL; // a document object as its parameters see it (IwV(Class): the nearest parent of that class)

/**
 * A parameter a control shows and sets: a plug-in's ({@link #of(uUk)}) or any other value atom, such as a Grid
 * module's ({@link #of(v3U)}). One object per parameter, so controls on the same parameter compare equal with
 * {@code ==}. A plug-in parameter is asked exactly as before; an atom through Bitwig's own value and controller
 * methods.
 */
abstract class Param {
    private static final Map<Object, Param> KNOWN = new WeakHashMap<>(); // per Bitwig object (identity: Bitwig's don't override equals)

    /** The plug-in parameter's one Param. */
    static Param of(uUk p) {
        synchronized (KNOWN) {
            return KNOWN.computeIfAbsent(p, k -> new Plugged(p));
        }
    }

    /** A value atom's one Param (a plug-in parameter as a plug-in parameter). */
    static Param of(v3U atom) {
        Object o = atom;
        if (o instanceof uUk p) return of(p);
        synchronized (KNOWN) {
            return KNOWN.computeIfAbsent(atom, k -> new Atom(atom));
        }
    }

    /** The Bitwig object: what Bitwig's widgets bind to. */
    abstract Object raw();

    /** The plug-in parameter, or null for another kind. */
    uUk plugin() {
        return null;
    }

    /** The parameter as a value atom: what Bitwig's controller gestures take. */
    abstract v3U atom();

    abstract String name();

    /** Bitwig's ID for the parameter; "" when unknown. */
    abstract String id();

    /** Number of steps (0 for a continuous parameter). */
    abstract int steps();

    /** The step names, or an empty array. */
    abstract String[] stepNames();

    /** The current value, normalised to 0..1. */
    abstract double normalized();

    /** One of the parameter's own values (as Bitwig's field on it holds them) as a normalised value; a plug-in's are normalised already. */
    double toNormalized(double v) { return v; }

    /** A normalised value as one of the parameter's own. */
    double fromNormalized(double n) { return n; }

    abstract void listen(foz listener);

    abstract void unlisten(foz listener);

    /** The display text, observable ("300.0 ms"). */
    abstract LJt text();

    /** The display text now. */
    String display() {
        LJt text = text();
        Object v = text == null ? null : text.getValue();
        return v == null ? "" : v.toString();
    }

    /** Sets the parameter to its default, as one adjusting gesture. */
    abstract void reset();

    /** A plug-in's parameter: asked as Framework: Shell always has. */
    private static final class Plugged extends Param {
        private final uUk p;

        Plugged(uUk p) {
            this.p = p;
        }

        @Override Object raw() { return p; }
        @Override uUk plugin() { return p; }
        @Override v3U atom() { return (v3U) (Object) p; }
        @Override String name() { return Plugin.paramName(p); }
        @Override String id() { return Plugin.paramId(p); }
        @Override int steps() { return Plugin.steps(p); }
        @Override String[] stepNames() { return Plugin.stepNames(p); }
        @Override double normalized() { return Plugin.normalized(p); }
        @Override void listen(foz listener) { p.cfM(listener); }    // value listener
        @Override void unlisten(foz listener) { p.MRY(listener); }
        @Override LJt text() { return p.ODA(); }                    // the plug-in's display text
        @Override String display() { return Plugin.display(p); }

        @Override
        void reset() {
            p.cfM(true, false); // gesture starts
            try {
                p.cJ_(); // the plug-in's default value
            } finally {
                p.MRY(true, false); // gesture ends
            }
        }
    }

    /** Any other value atom (a Grid module's parameter): Bitwig's own value methods and its controller view of it. */
    private static final class Atom extends Param {
        private final v3U a;
        private RangedValueTarget value; // made on first use
        private LJt text; // the one text object, so listeners added to it can be removed

        Atom(v3U a) {
            this.a = a;
        }

        private RangedValueTarget value() {
            if (value == null) {
                ValueAtomParameterTarget target = outsideDevice(a);
                value = (target != null ? target : ValueAtomParameterTarget.createForAtom(a)).getValueTarget();
            }
            return value;
        }

        /** Bitwig's target classes, one per kind of value. Their names, unlike the obfuscated ones, are the same in every Bitwig version. */
        private static final String[] TARGETS = { "Decimal", "Boolean", "Indexed", "Integer" };

        /**
         * The target of a parameter that is in no device, or null for one that is (Bitwig's own factory makes that one). A
         * module file Bitwig draws the browser's picture of (6.1.4 {@code qNK}), or a module being dragged in, is loaded
         * outside any project; the factory logs an error and gives null for it, and the module's Shell controls were left
         * out of the picture. The target class itself needs no project to read a value, so it is made directly.
         */
        private static ValueAtomParameterTarget outsideDevice(v3U atom) {
            if (!(atom instanceof AVL o) || o.IwV(jsd.class) != null) return null;
            Class<?> base = ValueAtomParameterTarget.class;
            for (String kind : TARGETS) {
                try {
                    Class<?> type = Class.forName(base.getPackageName() + "." + kind + "ValueAtomParameterTarget", true, base.getClassLoader());
                    for (java.lang.reflect.Constructor<?> c : type.getDeclaredConstructors()) {
                        if (c.getParameterCount() != 1 || !c.getParameterTypes()[0].isInstance(atom)) continue;
                        c.setAccessible(true); // a public constructor of a class that isn't
                        return (ValueAtomParameterTarget) c.newInstance(atom);
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Panels.report("atom-target", "a parameter outside a project can't be read", e);
                }
            }
            return null;
        }

        @Override Object raw() { return a; }
        @Override v3U atom() { return a; }

        @Override
        String name() {
            String n = a.fFs(); // the parameter's name
            return n == null ? "" : n;
        }

        @Override
        String id() {
            String id = a.ay_(); // its ID in its module or device
            return id == null ? "" : id;
        }

        @Override
        int steps() {
            RangedValueTarget v = value();
            return v.isContinuous() ? 0 : Math.max(0, v.discreteValueCount());
        }

        @Override
        String[] stepNames() {
            String[] names = value().discreteValueNames();
            return names == null ? new String[0] : names;
        }

        @Override
        double normalized() {
            return value().getCurrentNormalizedValue();
        }

        @Override double toNormalized(double v) { return value().valueToNormalizedValue(v); }
        @Override double fromNormalized(double n) { return value().normalizedValueToValue(n); }

        @Override void listen(foz listener) { a.sut().addListener(listener); }    // value changed
        @Override void unlisten(foz listener) { a.sut().removeListener(listener); }

        @Override
        LJt text() {
            if (text == null) text = a.cfM(fU.cfM(true, true)); // the value's text with its unit, as Bitwig shows it
            return text;
        }

        @Override
        void reset() {
            a.cfM(true, false); // gesture starts
            try {
                a.cJ_(); // the parameter's default value
            } finally {
                a.MRY(true, false); // gesture ends
            }
        }
    }
}
