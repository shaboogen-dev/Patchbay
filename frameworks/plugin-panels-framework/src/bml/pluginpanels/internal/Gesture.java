package bml.pluginpanels.internal;

import com.bitwig.flt.control_surface.values.ParameterTarget; // a parameter as Bitwig's controllers change it
import com.bitwig.flt.control_surface.values.RangedValueTarget; // its value, with conversions
import com.bitwig.flt.control_surface.values.ValueAtomParameterTarget; // makes the target for a parameter

/**
 * Sets a parameter the way Bitwig's controllers do: one adjusting gesture around the change
 * (one undo step, automation touch), the value set on the parameter object itself, so automation
 * and modulation keep working.
 */
final class Gesture {
    private Gesture() {
    }

    /** A gesture held open over several changes (a momentary button's press): one undo step, automation touched throughout. */
    static final class Held {
        private final ParameterTarget target;
        private final RangedValueTarget value;
        private boolean open = true;

        private Held(ParameterTarget target) {
            this.target = target;
            this.value = target.getValueTarget();
        }

        static Held start(Param parameter) {
            ParameterTarget target = ValueAtomParameterTarget.createForAtom(parameter.atom());
            if (target == null) throw new IllegalStateException("no parameter target for " + parameter.name());
            Held held = new Held(target);
            target.startedAdjusting(false, true);
            return held;
        }

        void set(double normalized) {
            if (open) value.setCurrentValue(value.normalizedValueToValue(Math.max(0, Math.min(1, normalized))));
        }

        void finish() {
            if (!open) return;
            open = false;
            target.finishedAdjusting(false, true);
        }
    }

    static void setNormalized(Param parameter, double normalized) {
        ParameterTarget target = ValueAtomParameterTarget.createForAtom(parameter.atom());
        if (target == null) throw new IllegalStateException("no parameter target for " + parameter.name());
        RangedValueTarget value = target.getValueTarget();
        double n = Math.max(0, Math.min(1, normalized));
        target.startedAdjusting(false, true);
        try {
            value.setCurrentValue(value.normalizedValueToValue(n));
        } finally {
            target.finishedAdjusting(false, true);
        }
    }
}
