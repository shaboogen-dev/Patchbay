package bml.nitro.widget;

/**
 * A mod's own widget in a panel item: it only paints and answers the mouse and keys, and the framework gives it what a
 * Bitwig control has. That is the status bar on hover, modulation mapping by dragging, keyboard focus, and its module's
 * parameters and accent colour through {@link ModuleContext}.
 *
 * <p>A mod makes one panel item kind of it with {@link WidgetItem}. A panel marks the place with an empty group whose
 * help id is {@code nitro.item:<kind> key=value ...} (see {@link bml.nitro.PanelItem}), and the settings reach the widget as
 * {@link ModuleContext#config()}. Without the framework Bitwig shows the empty group, so the module still loads.
 *
 * <p>Subclasses override what they need. Everything runs on Bitwig's UI thread. Coordinates are the widget's own
 * pixels; {@link Canvas#unit()} converts layout units (cells) to pixels.
 */
public abstract class CustomWidget {
    protected ModuleContext ctx;

    /** Called once, before the first paint, with the module this widget belongs to. */
    public void attach(ModuleContext ctx) { this.ctx = ctx; }

    /** Called when the widget is taken off screen for good. Listeners added through the context are removed by it. */
    public void detach() { }

    /** Draws the widget. */
    public abstract void paint(Canvas g);

    /**
     * The pointer moved over the widget, to (x, y), or left it (both NaN). For a hover look (a handle that lights up):
     * keep the point and {@link ModuleContext#repaint()} when the look changes. Not called while a drag holds the pointer.
     * Default: nothing. Since 1.9.0.
     */
    public void hover(double x, double y) { }

    /**
     * Whether a press here would be this widget's (else the panel behind gets it, e.g. to move the window). Bitwig asks
     * this often, also while the mouse only hovers (for the cursor): answer without side effects. Default: the main
     * button.
     */
    public boolean takes(Pointer p) { return p.main(); }

    /**
     * The parameter under a point (its name, as the module's parameters are named), or null: a modulator's arrow dropped there
     * modulates it, as on a knob, and the status bar names it. Answer without side effects.
     */
    public String target(double x, double y) { return null; }

    /**
     * The same, knowing the gesture's direction: {@code axis} 0 = not known yet (the press), 1 = horizontal, 2 = vertical. A
     * handle that sets two parameters (x and y) answers each by its axis. Default: {@link #target(double, double)}.
     */
    public String target(double x, double y, int axis) { return target(x, y); }

    /**
     * The value of one of the module's parameters as the status bar shows it while hovering or dragging (e.g. "1.00 s"), or null for
     * a plain number. Bitwig's own value text of a parameter doesn't follow values set from a widget, so a widget
     * that knows its units answers here, from the same values it draws.
     */
    public String valueText(String name) { return null; }

    /**
     * For a modulation mapping drag on {@code param} along {@code axis} (1 horizontal, 2 vertical): how much the amount changes
     * per pixel, in the parameter's units, signed (per pixel right / down), so the modulation range drawn follows the pointer.
     * NaN (default): as a knob (its value type's step, up = more).
     */
    public double mappingScale(String param, int axis) { return Double.NaN; }

    /** A modulation mapping drag on this widget started on a parameter (its name), or ended (null): show what is being set. */
    public void mapping(String param) { }

    /**
     * A press this widget {@link #takes}, once it really happens (the mouse moved with the button down, or was
     * released). Return the {@link Drag} that gets the rest of it, or null.
     */
    public Drag press(Pointer p) { return null; }

    /**
     * A key, while this widget has the focus (a press on it gives it the focus). Return true if it was used; else
     * Bitwig handles it (its shortcuts). Called for presses ({@code down}) and releases.
     */
    public boolean key(Key k) { return false; }

    /** A key event. {@code name}: the key's name (e.g. "Left", "Return"); {@code text}: what it types, if anything. */
    public record Key(String name, String text, int code, int modifiers, boolean down) {
        public boolean shift() { return (modifiers & 1) != 0; }
        public boolean control() { return (modifiers & 2) != 0; }
        public boolean alt() { return (modifiers & 4) != 0; }
        public boolean meta() { return (modifiers & 8) != 0; }
        /** Whether the key is one of these names (any case; also the keypad's "kp_" form). Bitwig's names: "left", "return", "escape", "backspace", "delete", "A"... */
        public boolean is(String... names) {
            String n = name.toLowerCase(java.util.Locale.ROOT);
            for (String x : names) if (n.equals(x) || n.equals("kp_" + x)) return true;
            return false;
        }

        /** A modifier key on its own (Shift, Control, Alt, Caps Lock...): nothing to do. */
        public boolean modifierOnly() {
            String n = name.toLowerCase(java.util.Locale.ROOT);
            return n.contains("control") || n.contains("shift") || n.contains("alt") || n.contains("super") || n.contains("meta") || n.contains("caps_lock") || n.contains("num_lock");
        }
        /**
         * The character it types, or 0. Bitwig's key events carry key names, not text ("A" for the A key whatever the
         * case, "space", "minus"...), so this maps a US layout: letters lower case unless Shift.
         */
        public char typed() {
            if (control() || alt() || meta()) return 0;
            String n = name;
            if (n.length() == 1) {
                char c = n.charAt(0);
                if (Character.isLetter(c)) return shift() ? Character.toUpperCase(c) : Character.toLowerCase(c);
                if (Character.isDigit(c)) return shift() ? ")!@#$%^&*(".charAt(c - '0') : c;
                return c >= 32 && c != 127 ? c : 0;
            }
            String l = n.toLowerCase(java.util.Locale.ROOT).replace("kp_", "").replace("numpad_", "").replace("digit_", "");
            if (l.length() == 1 && Character.isDigit(l.charAt(0))) return l.charAt(0);
            return switch (l) {
                case "space" -> ' ';
                case "minus", "subtract" -> shift() ? '_' : '-';
                case "period", "decimal" -> '.';
                case "comma" -> ',';
                case "equal", "equals" -> shift() ? '+' : '=';
                case "add", "plus" -> '+';
                case "apostrophe", "quote" -> shift() ? '"' : '\'';
                case "slash", "divide" -> '/';
                default -> 0;
            };
        }
    }

    /**
     * A press, as {@link #press} sees it. {@code clicks}: 1 a single press, 2 the second press of a double-click, 3 a
     * triple-click, by Bitwig's own timing and distance (its knobs set their default on 2); 0 when Bitwig only asks
     * ({@link #hint}).
     */
    public record Pointer(double x, double y, int button, int modifiers, int clicks) {
        /** The main button (left). */
        public boolean main() { return button == 0; }
        public boolean shift() { return (modifiers & 1) != 0; }
        public boolean control() { return (modifiers & 2) != 0; }
        public boolean alt() { return (modifiers & 4) != 0; }
        public boolean meta() { return (modifiers & 8) != 0; }
    }

    /**
     * The mouse cursor over a point the widget takes ({@link #takes}), and while dragging from it: {@code "hand"}, {@code "move"},
     * {@code "crosshair"}, {@code "text"}, {@code "resize-horizontal"}, {@code "resize-vertical"}, {@code "resize-diagonal"} (top left
     * to bottom right), {@code "resize-antidiagonal"}; null (the default) for Bitwig's usual one.
     */
    public String cursor(double x, double y) { return null; }

    /** A gesture the status bar hint names: {@link #hint}. */
    public enum Gesture { CLICK, DOUBLE_CLICK, DRAG }

    /**
     * What a gesture here does, for Bitwig's status bar hint (e.g. "Browse"), or null (the default) for no entry. Bitwig asks
     * on every mouse move over the widget, for each set of modifiers it names ({@code p.modifiers()}, {@code p.clicks()} 0),
     * and only for presses the widget {@link #takes}, so answer without side effects. Bitwig writes the gesture and the
     * modifiers before it, in its own words and order ("CLICK Browse", "SHIFT+CLICK Open in a window"), and leaves out an
     * entry that reads the same as one with fewer modifiers.
     */
    public String hint(Pointer p, Gesture gesture) { return null; }

    /**
     * One drag, from a press to its end. After any number of moves it gets exactly one of {@link #release} and
     * {@link #cancel}, never both and never neither, in the device panel and in the Grid's own window alike. (Before
     * 1.9.0-dev.30 every drag got a release with its press, then the moves, then a cancel: a widget that acts on the release
     * requires this version.)
     */
    public interface Drag {
        /** The pointer moved, in the widget's pixels; it can be outside the widget. */
        default void move(double x, double y) { }
        /** The mouse button was let go here, also when it never moved (a click) or is outside the widget: keep the change. */
        default void release(double x, double y) { }
        /**
         * The drag was broken off: Escape, Bitwig's window losing the focus, or the widget going away. Put back what the drag
         * hadn't settled yet, and close what the press opened ({@link ModuleContext#end}, {@link DataArray#cancel}).
         */
        default void cancel() { }
    }

    /** A drag that does nothing (a press that needs no more). */
    public static final Drag TAKEN = new Drag() { };
}
