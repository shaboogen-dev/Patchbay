package bml.panels;

import java.util.List;

/**
 * The extra name/value pairs a widget or a drag shows in the status bar, after the pair Bitwig shows itself. Called on
 * Bitwig's UI thread whenever the status bar shows that widget or drag, and on {@link StatusBar#refresh()}: keep it
 * cheap. Null or an empty list shows no extra pairs. See {@link StatusBar}.
 */
@FunctionalInterface
public interface StatusPairs {
    List<StatusPair> pairs();
}
