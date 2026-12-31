package bml.pluginpanels.internal;

import bitwig.obf.LJt; // a text value a label can show
import bitwig.obf.foz; // a listener

import bml.panels.StatusValue;

/**
 * A control's value text for the status bar (Framework: Interface): the same live text the control draws (the layout's
 * format of its parameter), so hovering or dragging it says what it shows, not the parameter's raw value. Asked only
 * while the status bar shows the control; it watches the value only then. Any failure answers null: Bitwig's own text.
 */
final class StatusText implements StatusValue {
    private final LJt text;

    StatusText(LJt text) {
        this.text = text;
    }

    @Override
    public String text() {
        try {
            Object v = text.getValue();
            String s = v == null ? null : v.toString();
            return s == null || s.isEmpty() ? null : s;
        } catch (Throwable failure) {
            Panels.report("status-text", "a control's status bar value failed; Bitwig's own shows: " + failure, failure);
            return null;
        }
    }

    @Override
    public AutoCloseable onChange(Runnable changed) {
        Changed listener = new Changed(changed);
        try {
            text.addListener(listener);
        } catch (Throwable failure) {
            Panels.report("status-text-watch", "a control's status bar value isn't watched; it follows the status bar only: " + failure, failure);
            return null;
        }
        return () -> {
            try {
                text.removeListener(listener);
            } catch (Throwable ignored) {
                // its parameter is gone: nothing to stop
            }
        };
    }

    /** The listener as a class: Patchbay translates a class's method names, not a lambda's (see AtomText). */
    private static final class Changed implements foz {
        private final Runnable changed;

        Changed(Runnable changed) {
            this.changed = changed;
        }

        @Override
        public void eventOccurred(Object event) {
            try {
                changed.run();
            } catch (Throwable ignored) {
                // the status bar asks again on its next change
            }
        }
    }
}
