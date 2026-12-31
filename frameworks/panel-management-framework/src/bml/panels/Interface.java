package bml.panels;

/**
 * A mod's say in the parts of Bitwig's interface that aren't panels: the order of each window's
 * top-level bars and the corner radius its frames are drawn with. Got from
 * {@link Panels#ui()} in {@link PanelProvider#declare}; keep it to change the values later (from a
 * Settings setter, for example). A theme's {@code interface.properties} gives the same values
 * without code; a mod's value comes first.
 */
public interface Interface {
    /** The header row: the transport and the toolbar at the top of a window. */
    String HEADER = "header";
    /** The main row: the display profile's panels. */
    String MAIN = "main";
    /** The footer row: the bottom bar (the panels' buttons, ARRANGE / MIX / EDIT, the hints). */
    String FOOTER = "footer";

    /**
     * The order of each window's top-level rows, top to bottom ({@link #HEADER}, {@link #MAIN},
     * {@link #FOOTER}); a row left out keeps its place after the named ones, and no rows withdraws
     * the mod's order. The first mod by mod ID that gives an order wins over the others (logged)
     * and over the theme's. Bitwig builds a window's rows once, so a change applies when the
     * windows are rebuilt: call {@link Panels#refresh()} after it. The touch layout, where the
     * bottom bar is a side column, keeps Bitwig's order.
     */
    void barOrder(String... rows);

    /**
     * One of the values a theme's {@code interface.properties} gives, by the same key and in the same
     * format ({@code radius.scale}, {@code pill.max-height}, {@code pill.roundness},
     * {@code outlines.header|main|footer}, {@code frame.<style>.radius}, {@code .corners}, {@code .border},
     * {@code .outline-width}, {@code .gradient}, {@code knob.<style>.gradient}, {@code knob.<size>.body-radius},
     * {@code .arc-radius}, {@code .arc-width}),
     * or null to withdraw the mod's value. Per key, the first mod by mod ID that gives a value wins over
     * the theme's, which wins over Bitwig's own. Applied at once: Bitwig is redrawn. The bar order is
     * {@link #barOrder}. An unknown key, or a value out of range, is logged and left out.
     */
    void value(String key, String value);

    /**
     * A rule for the corner radius of Bitwig's rounded frames, or null to withdraw the mod's rule.
     * Called at paint time, after the theme's keys, then for each mod's rule by mod ID, each given
     * the radius so far; keep it cheap and free of side effects. Bitwig's square frames stay square.
     * Bitwig is redrawn when a rule is set or withdrawn after startup.
     */
    void frameRule(FrameRule rule);

    /** The corner radius of one rounded frame, as Bitwig is about to draw it. */
    @FunctionalInterface
    interface FrameRule {
        /**
         * @param width  the frame's width in pixels, or NaN where Bitwig doesn't give it (when it
         *               works out which areas to repaint)
         * @param height the frame's height in pixels
         * @param radius the radius so far, in pixels
         * @param scale  pixels per interface unit (the window's zoom)
         * @return the radius to draw with, in pixels; it is limited to half the frame's height
         */
        double radius(double width, double height, double radius, double scale);
    }
}
