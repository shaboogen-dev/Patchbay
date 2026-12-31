package bml.pluginpanels.internal;

import bitwig.obf.LJt; // a text value a label can show
import bitwig.obf.foz; // a listener

/**
 * The plug-in's own value text with the layout's {@code prefix} and {@code suffix} ({@code "value_format":
 * {"suffix": " Hz"}}): "29" shows as "29 Hz". Display only; it follows the text it wraps.
 */
final class Affixed implements LJt {
    private final LJt text;
    private final Layouts.Format format;

    Affixed(LJt text, Layouts.Format format) {
        this.text = text;
        this.format = format;
    }

    @Override
    public Object getValue() {
        Object v = text.getValue();
        String s = v == null ? "" : v.toString();
        return s.isEmpty() ? s : format.around(s); // nothing yet: nothing around it
    }

    @Override
    public void setValue(Object value) {
        // display only
    }

    @Override
    public boolean isSettable() {
        return false;
    }

    @Override
    public boolean isObservable() {
        return true;
    }

    @Override
    public void addListener(foz listener) {
        text.addListener(listener);
    }

    @Override
    public void removeListener(foz listener) {
        text.removeListener(listener);
    }
}
