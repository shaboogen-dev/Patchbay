package bml.pluginpanels.internal;

import bitwig.obf.dtu; // Bitwig's scaled container: its subtree at its own UI scale
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/**
 * Bitwig's scaled container for a layout's page, inside a chain that may itself be scaled (the device
 * shell at another scale than the window).
 *
 * <p>Bitwig's container takes its stored zoom ({@code ELS()}) again each time it is attached or told of a
 * scale change, and multiplies it by its parent's scale ({@code bbz()}). But when its scale changes it stores
 * that scale over the window's ({@code dtu.Hnt(int)}), the same thing only when its parent is at the window's
 * scale. Under a scaled parent every re-attach (selecting the track again) would multiply the scale by
 * parent / window. Here the stored zoom is relative to the parent, which is what it is multiplied by.
 */
final class LayoutScale extends dtu {
    private Runnable onPaint;

    private LayoutScale() {
    }

    /** Built as {@code dtu.LzO()} builds Bitwig's. */
    static LayoutScale create() {
        LayoutScale s = new LayoutScale();
        s.gfw(); // Bitwig's initialisation of the container
        s.H_();  // and of a widget
        return s;
    }

    /** The scale of what this container is in, in quarters: 4 at 100%, 6 at 150%. */
    int quarters() {
        return bbz();
    }

    /** Sets its scale to {@code n} quarters: a zoom of n over {@link #quarters()}, which Bitwig's rounding to quarters leaves as it is. */
    void step(int n) {
        cfM(n / (double) quarters());
    }

    /**
     * Runs {@code r} each time the container is painted (so: once it is on screen), after its content. The height
     * fit starts from it, with no widget of its own in the layout, so it takes no room.
     */
    void onPaint(Runnable r) {
        onPaint = r;
    }

    @Override
    public void b_(SYo g) {
        super.b_(g); // Bitwig paints the content at the container's scale
        Runnable r = onPaint;
        if (r != null) r.run();
    }

    @Override
    public void Hnt(int previous) {
        super.Hnt(previous);
        if (ZTl()) MRY((double) kC_() / bbz()); // ZTl(): attached to a window; this scale over the parent's
    }
}
