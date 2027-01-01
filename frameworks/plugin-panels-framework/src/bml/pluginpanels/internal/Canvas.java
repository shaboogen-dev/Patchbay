package bml.pluginpanels.internal;

import java.util.ArrayList;
import java.util.List;

import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.dve; // a widget
import com.bitwig.base.geom.tfK; // a widget size (width, height)

/**
 * A {@code canvas} item: children at fixed positions, in a fixed size (layout units). It extends Bitwig's
 * plain widget, not one of its groups: a group finds the child under the mouse, and the children to paint,
 * by a search along its own axis, while the plain widget goes through all its children (the last added
 * first under the mouse, the first added first when painting), so children can stand anywhere and overlap.
 * A press goes to the first child there that takes it; a child that takes none (a text, a box) lets it
 * through to the ones under it.
 *
 * <p>A child without a size of its own gets the size it prefers, also when that changes later. Positions
 * and sizes follow Bitwig's UI scale and the panel's zoom, as every widget's do.
 *
 * <p>Other mods reach it through {@link Canvases}.
 */
final class Canvas extends dve {
    private record Child(dve widget, long x, long y, String what) {
    }

    private final long width, height; // layout units
    private final String source;
    private final List<Child> children = new ArrayList<>();
    private boolean checked;

    private Canvas(long width, long height, String source) {
        this.width = width;
        this.height = height;
        this.source = source;
    }

    static Canvas create(long width, long height, String source) {
        Canvas c = new Canvas(width, height, source);
        c.H_(); // Bitwig's initialisation
        return c;
    }

    /** Adds a child at {@code x}, {@code y} (layout units), over the ones added before it; {@code what} names it in the log. */
    void place(dve widget, long x, long y, String what) {
        children.add(new Child(widget, x, y, what));
        HL(widget);
    }

    /** The declared size in pixels, whatever the children are. */
    private tfK size() {
        return new tfK(eLY(width), eLY(height));
    }

    @Override
    public tfK mL_() {
        return size(); // minimum
    }

    @Override
    public tfK iH_() {
        return size(); // preferred
    }

    @Override
    public tfK nj_() {
        return size(); // maximum
    }

    /** Bitwig's layout of the children: each where the layout says, at the size it prefers within its own limits. */
    @Override
    public void iK_() {
        for (Child c : children) {
            long x = eLY(c.x), y = eLY(c.y);
            if ((c.widget instanceof Conditional w ? w.content() : c.widget) instanceof CanvasShape shape) { // from edge to edge, so shapes that touch in the layout touch on screen
                c.widget.cfM(x, y, shape.across(x, c.x), shape.down(y, c.y)); // position and size
                continue;
            }
            tfK min = c.widget.tJi(), preferred = c.widget.rAd(), max = c.widget.tcz(); // its sizes, with the layout's own
            c.widget.cfM(x, y, within(preferred.FzB(), min.FzB(), max.FzB()), within(preferred.IwV(), min.IwV(), max.IwV()));
        }
        check();
    }

    private static long within(long n, long min, long max) {
        return Math.max(min, Math.min(max, n));
    }

    /** Logs once, at the first layout, what stands outside the canvas: that part isn't drawn and takes no clicks. */
    private void check() {
        if (checked || !ZTl()) return; // ZTl(): attached to a window
        checked = true;
        double unit = eLY(1000) / 1000.0; // pixels per layout unit
        for (Child c : children) {
            long w = c.widget.Sxo(), h = c.widget.yiX(); // laid-out width, height
            long right = eLY(c.x) + w - eLY(width), bottom = eLY(c.y) + h - eLY(height);
            if (c.x >= 0 && c.y >= 0 && right <= 1 && bottom <= 1) continue; // 1 pixel: rounding at a UI scale
            Panels.report("outside:" + source + ":" + c.what + c.x + "," + c.y, source + ": " + c.what + " at " + c.x + ", " + c.y
                    + " needs " + Math.round(w / unit) + " x " + Math.round(h / unit) + " and runs outside its canvas (" + width + " x " + height
                    + "); that part isn't shown", null);
        }
    }

    @Override
    public dve MJ() {
        return this; // Bitwig's typed self
    }

    @Override
    public dns UZr() {
        return this; // Bitwig's typed self
    }
}
