package bml.pluginpanels.internal;

import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.dve; // a widget
import bitwig.obf.eeY; // a theme colour
import com.bitwig.base.geom.tfK; // a widget size (width, height)
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/**
 * A {@code box} or {@code line} on a {@link Canvas}: a filled rectangle with an optional frame and rounded
 * corners. It shows nothing that changes by itself (a mode colour repaints it) and takes no clicks: they go
 * to the items under it.
 */
final class CanvasShape extends dve {
    private final long width, height; // layout units
    private final eeY fill, frame;    // null: none
    private final long frameWidth, radius;
    /** True while something else paints it (a section background the body paints: SectionEdges); null: never. */
    private java.util.function.BooleanSupplier paintedElsewhere;

    private CanvasShape(long width, long height, eeY fill, eeY frame, long frameWidth, long radius) {
        this.width = width;
        this.height = height;
        this.fill = fill;
        this.frame = frame;
        this.frameWidth = frameWidth;
        this.radius = radius;
    }

    static CanvasShape create(long width, long height, eeY fill, eeY frame, long frameWidth, long radius) {
        CanvasShape s = new CanvasShape(width, height, fill, frame, frameWidth, radius);
        s.H_(); // Bitwig's initialisation
        return s;
    }

    /** Leaves its own painting out while {@code elsewhere} says another widget paints it. */
    CanvasShape paintedElsewhere(java.util.function.BooleanSupplier elsewhere) {
        paintedElsewhere = elsewhere;
        return this;
    }

    /** Its width in pixels when its left edge, {@code left} layout units in, is at pixel {@code x}; never under 1. */
    long across(long x, long left) {
        return Math.max(1, eLY(left + width) - x);
    }

    /** Its height in pixels, as {@link #across}. */
    long down(long y, long top) {
        return Math.max(1, eLY(top + height) - y);
    }

    @Override
    public tfK mL_() {
        return tfK.cfM(); // no minimum
    }

    @Override
    public tfK iH_() {
        return new tfK(Math.max(1, eLY(width)), Math.max(1, eLY(height))); // preferred
    }

    @Override
    public tfK nj_() {
        return tfK.MRY(); // unbounded
    }

    @Override
    public dve MJ() {
        return this; // Bitwig's typed self
    }

    @Override
    public dns UZr() {
        return this; // Bitwig's typed self
    }

    @Override
    public void cfM(SYo g) {
        try {
            paint(g);
        } catch (Throwable t) {
            Panels.report("shape-paint", "a canvas box or line could not draw", t);
        }
    }

    private void paint(SYo g) {
        double w = Sxo(), h = yiX(); // width, height in pixels
        if (w <= 0 || h <= 0) return;
        if (paintedElsewhere != null && paintedElsewhere.getAsBoolean()) return;
        double r = Math.min(eLY(radius), Math.min(w, h) / 2);
        g.qoU(); // save
        if (fill != null) {
            path(g, 0, 0, w, h, r);
            g.Hnt(fill.cfM(this));
            g.wGc(); // fill
        }
        double line = frame == null ? 0 : Math.min(Math.max(1, eLY(frameWidth)), Math.min(w, h));
        if (line > 0) { // the frame, inside the edge
            path(g, line / 2, line / 2, w - line, h - line, Math.max(0, r - line / 2));
            g.Hnt(frame.cfM(this));
            g.IwV(line); // line width
            g.hbP(); // stroke
        }
        g.ucQ(); // restore
    }

    private static void path(SYo g, double x, double y, double w, double h, double r) {
        g.nVd(); // new path
        if (r > 0) g.Hnt(x, y, w, h, r); // rounded rectangle
        else g.MRY(x, y, w, h);          // rectangle
    }
}
