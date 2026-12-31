package bml.pluginpanels.internal;

import bitwig.obf.AQw; // an on/off value a widget can show and set
import bitwig.obf.foz; // a listener

/**
 * The value behind a toggle for a two-step parameter: on when the normalised value is at
 * least 0.5; Bitwig's own toggle button sets it through {@link Gesture}.
 */
final class ToggleValue implements AQw {
    private final Param parameter;

    ToggleValue(Param parameter) {
        this.parameter = parameter;
    }

    @Override
    public boolean getBoolValue() {
        return parameter.normalized() >= 0.5;
    }

    @Override
    public void setBoolValue(boolean on) {
        if (on == getBoolValue()) return;
        try {
            Gesture.setNormalized(parameter, on ? 1 : 0);
        } catch (Throwable t) {
            Panels.report("toggle-set", "setting " + parameter.name() + " failed", t);
        }
    }

    @Override
    public Object getValue() {
        return getBoolValue();
    }

    @Override
    public void setValue(Object value) {
        if (value instanceof Boolean on) setBoolValue(on);
    }

    @Override
    public boolean isSettable() {
        return true;
    }

    @Override
    public boolean isObservable() {
        return true;
    }

    @Override
    public void addListener(foz listener) {
        parameter.listen(listener); // value listener
    }

    @Override
    public void removeListener(foz listener) {
        parameter.unlisten(listener);
    }
}
