package bml.browser;

/**
 * One browser's search field, as a {@link SearchAccessory} gets it. The accessory is placed inside
 * Bitwig's field widget, at its right end, so it goes wherever the field goes: its own row, or a
 * view's widget that places the field itself. Call on Bitwig's UI thread.
 */
public interface SearchField {
    /** {@link Scope#SIDE} for a window's side browser, {@link Scope#POPUP} for the pop-up browser. */
    Scope scope();

    /**
     * Bitwig's browser the field belongs to (a {@code cCk}: {@code cFV} the side browser, {@code cEz}
     * the pop-up, as the mod kit names them). Pass it to {@link Results}.
     */
    Object browser();

    /** The browser's search session (a {@code Jp}). */
    Object session();

    /** Bitwig's search field widget (a {@code cFt}) the accessory goes in. */
    Object field();

    /** True until the browser is disposed (its window is rebuilt or closed, or the pop-up closes). */
    boolean live();

    /** Runs {@code action} when the browser is disposed; at once if it already is. */
    void onDispose(Runnable action);

    /**
     * Bitwig's icon button, built as the field's own magnifier button: its "Icon button" style and
     * the theme's icon colour for it ("Medium Light Text"), sized to its icon. {@code iconResource}
     * is an icon resource in the registering mod's manifest, as
     * Framework: Actions and Menus takes for an action's icon: one of Bitwig's icons by reference
     * ({@code "kind": "bitwig"}, a path under {@code icons/}) or an SVG file of the mod's own. {@code tooltip} is
     * Bitwig's hover tooltip (null for none); {@code onClick} runs on Bitwig's UI thread when the
     * button is clicked. Returns null (logged) when the icon can't be used.
     */
    Object iconButton(String iconResource, String tooltip, Runnable onClick);

    /**
     * Bitwig's button with a text, as the pop-up browser's own OK and Cancel. {@code tooltip} may be null; {@code onClick}
     * runs on Bitwig's UI thread. Null (logged) when it can't be built.
     */
    Object textButton(String text, String tooltip, Runnable onClick);

    /**
     * Shows {@code widget} only while the browser shows files of this kind and no other, by Bitwig's ID for it
     * ({@code "wavetables"}): always in a pop-up browser for that kind, never in one for another, and in the side browser as
     * its source and filters change. Returns the widget. An ID Bitwig doesn't have hides it.
     */
    Object onlyFor(String fileKind, Object widget);
}
