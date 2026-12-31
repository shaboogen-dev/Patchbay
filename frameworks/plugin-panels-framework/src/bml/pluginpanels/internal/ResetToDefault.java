package bml.pluginpanels.internal;

import bitwig.obf.foz; // a listener

/**
 * A knob's set-to-default listener. Bitwig turns a double-click on a knob into "set to default" only
 * when the knob has such a listener (otherwise it opens value entry), and its plug-in knob doesn't
 * get one outside Bitwig's own parameter list. This one resets the parameter to its default
 * inside one adjusting gesture: one undo step, and automation sees a touch.
 * Adapted from adoxe (Daniil)'s "Design: Device Panels" plug-in cards (his Reset).
 */
final class ResetToDefault implements foz {
    private final Param parameter;

    ResetToDefault(Param parameter) {
        this.parameter = parameter;
    }

    @Override
    public void eventOccurred(Object event) {
        try {
            parameter.reset(); // its default, in one gesture
        } catch (Throwable t) {
            Panels.report("reset", "resetting " + parameter.name() + " failed", t);
        }
    }
}
