package bml.preferences;

/**
 * What a provider declares its controls, sections and pages with. Every control is one of
 * Bitwig's own Settings widgets; the mod keeps the value (its getter and setter are called).
 */
public interface Preferences {
    /** A checkbox with its label, as in Bitwig's own sections. */
    Checkbox checkbox(String controlId, String label);

    /** A row of buttons, one per option, of which one is selected (as Bitwig's Pre-roll). */
    Choice choice(String controlId, String label, String... options);

    /** A dropdown list of options, of which one is selected. */
    Choice dropdown(String controlId, String label, String... options);

    /**
     * A dropdown list whose options are read from {@code options} each time the control is shown
     * (when Settings builds the page, and at {@link #refreshSettings()}). Its value is the option's text.
     */
    TextChoice dropdown(String controlId, String label, java.util.function.Supplier<java.util.List<String>> options);

    /** A list of folders the user adds and removes, as on Bitwig's Locations page. */
    FolderList folders(String controlId, String label);

    /**
     * A list with a search field above it, labelled {@code label}, as on Bitwig's Plug-ins page: each
     * row a checkbox or a labelled dropdown. Its rows are read each time the list is shown.
     */
    SearchList searchList(String controlId, String label);

    /** A number field, dragged or typed, between {@code min} and {@code max}. */
    NumberField number(String controlId, String label, double min, double max);

    /** A slider with a number field beside it (as Bitwig's Contrast rows). */
    NumberField slider(String controlId, String label, double min, double max);

    /**
     * Bitwig's Contrast slider snapping to {@code steps}, left to right, with the step's name under it,
     * arranged as Bitwig's Block size row; optionally with a toggle button on its left ({@link Steps#button}).
     */
    Steps steps(String controlId, String label, String... steps);

    /**
     * A button reading {@code text}, as Bitwig's own Settings buttons, that runs {@code action} on
     * Bitwig's GUI thread when the user clicks it. A setter's {@link #refreshSettings()} works from it.
     */
    Button button(String controlId, String text, Runnable action);

    /**
     * Declares a new section on a page, below Bitwig's sections, with {@code title} as its heading.
     * Prefix {@code sectionId} with the mod ID. Shown only when a control is in it.
     */
    Section section(Page page, String sectionId, String title);

    /**
     * Declares a new section, as {@link #section(Page, String, String)}, with a short description
     * shown under its heading in Bitwig's description text (as the text under Bitwig's Per Plug-in
     * Overrides heading).
     */
    Section section(Page page, String sectionId, String title, String description);

    /**
     * Declares a new section, as {@link #section(Page, String, String)}, placed on its page by
     * {@code position}: sections with a position come first, lowest first, then the others by title.
     * Mods that share a page agree on the positions, so their sections interleave in a set order.
     */
    Section section(Page page, String sectionId, String title, int position);

    /**
     * Declares a new section without a heading, placed by {@code position}. On a full page its
     * controls follow the section before it as more of its rows (the rows' own gap, the page's one
     * label column); elsewhere it is its controls without the heading column. Prefix {@code sectionId}
     * with the mod ID, unless the section is shared.
     */
    Section section(Page page, String sectionId, int position);

    /**
     * Declares a divider on a full page at {@code position}, among the positioned sections: Bitwig's
     * line between its Settings sections. It is shown only between two shown sections, and only once
     * where dividers meet, so each mod that shares a page can declare the dividers its own sections
     * need. Mods declaring the same {@code dividerId} on a page declare one divider. Pages that aren't
     * full already have Bitwig's divider between every section, so it is not shown there.
     */
    void divider(Page page, String dividerId, int position);

    /**
     * Declares a divider inside a section, after the rows declared in it so far: Bitwig's line between its
     * Settings sections, across the section's rows only, from the labels' left edge to the controls' right
     * edge. Beside a preview it stops where the rows do, so the gap to the preview stays clear. Its ID shares
     * the mod's control IDs. A divider before the section's first row or after its last isn't shown.
     */
    void divider(Section section, String dividerId);

    /**
     * Optional. A preview beside a section's rows: one widget, such as a small panel of Bitwig's own
     * knobs and buttons drawn with the section's options, that shows what they do. The supplier returns a
     * Bitwig widget ({@code dve}); Settings asks for a new one each time it builds the page and whenever
     * one of the section's values changes, so it can simply draw from the values. It sits at the right
     * end of the section's rows, as wide as it asks and as tall as the rows, which keep their own height.
     * The rows stretch to fill the width up to it, as Bitwig's rows stretch to the page's right edge, so
     * the preview ends on that same edge. It is greyed out while none of the section's controls can be
     * changed. One preview per section; a preview that fails or isn't a widget
     * is left out (logged once).
     */
    void preview(Section section, java.util.function.Supplier<?> widget);

    /**
     * Declares a page of its own in the Settings sidebar, below Bitwig's pages. Prefix
     * {@code pageId} with the mod ID. Shown only when a control is in one of its sections. The IDs
     * {@code mods} and {@code patchbay} are the Patchbay page, whatever the label ({@link #patchbayPage}).
     */
    Page page(String pageId, String label);

    /**
     * The Patchbay page: the page in the Settings sidebar that every mod shares for its options, each
     * mod in a section of its own. Shown only when a control is in one of its sections.
     */
    default Page patchbayPage() {
        return page("mods", "Patchbay");
    }

    /**
     * Declares a page of its own, as {@link #page}, laid out as Bitwig's Plug-ins page: no label
     * column; each section's heading above its controls at the page's left margin, with its
     * description under it. Folder lists and search lists run across the page's whole width under
     * their section's heading, so give each its own section (their own labels aren't shown there; a
     * folder list's still titles its folder chooser). Other controls keep Bitwig's labelled rows. A
     * page with a search list of fixed column widths ({@link SearchList#columnWidths}) is as wide as
     * that table, so every list and field on it ends on the table's right edge.
     */
    Page fullPage(String pageId, String label);

    /**
     * Redraws every Bitwig window as Bitwig does after a Contrast change, dropping cached images
     * of widgets, so a change the mod reads at paint time shows at once. Call it on Bitwig's GUI
     * thread (a setter runs there).
     */
    static void refreshBitwig() {
        bml.preferences.internal.Refresh.bitwig();
    }

    /**
     * Shows the open Settings page's dropdowns with live options, folder lists and search lists
     * again, read from their getters, so a change one control makes to another's options shows at
     * once. Every other control reads its enabled state again and shows its value if the mod changed
     * it. Called from a setter, it runs once that setter returns. Does nothing while Settings is
     * closed. Call it on Bitwig's GUI thread.
     */
    static void refreshSettings() {
        bml.preferences.internal.Refresh.settings();
    }

    /**
     * Shows Bitwig's transient notification "Restart Bitwig to apply {@code what}", as a control
     * declared with {@code needsRestart()} does when the user changes it. For an option that takes
     * effect after a restart and that the mod changed itself (for example following another option).
     * Call it on Bitwig's GUI thread.
     */
    static void restartNotice(String what) {
        bml.preferences.internal.RestartNotice.show(what);
    }
}
