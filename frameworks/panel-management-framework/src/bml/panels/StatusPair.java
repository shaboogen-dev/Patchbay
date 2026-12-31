package bml.panels;

/**
 * One name and value the status bar shows for a widget or a drag, as Bitwig shows its own: the name in bold capitals,
 * the value beside it. See {@link StatusBar}.
 */
public record StatusPair(String name, String value) {
}
