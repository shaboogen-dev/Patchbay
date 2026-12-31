package bml.panels;

/**
 * What a widget's status bar value says in place of Bitwig's own: the value of the first pair, the hovered or dragged
 * parameter's (its name stays Bitwig's). For a control that draws its parameter's value in its own way, so the status
 * bar says what the control shows. Called on Bitwig's UI thread only while the status bar shows that widget, or a drag
 * that started on it: keep it cheap. See {@link StatusBar#value(Object, StatusValue)}.
 */
public interface StatusValue {
    /** The value text; null for Bitwig's own. */
    String text();

    /**
     * Called while the status bar shows the widget: {@code changed} runs whenever {@link #text()} would give something
     * else (the parameter's value changed), on any thread. The returned handle is closed when the status bar stops
     * showing the widget. The default watches nothing: the text is asked again only when the status bar changes, or
     * on {@link StatusBar#refresh()}.
     */
    default AutoCloseable onChange(Runnable changed) {
        return null;
    }
}
