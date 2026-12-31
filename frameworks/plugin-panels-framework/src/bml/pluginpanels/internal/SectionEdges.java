package bml.pluginpanels.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import bitwig.obf.dve; // a widget
import bitwig.obf.eeY; // a theme colour
import com.bitwig.flt.widget.core.device.OFG; // Bitwig's body for a plug-in device
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/**
 * A page's section backgrounds (a band's, column's or row's), painted by the plug-in body with its own background
 * rather than by the page's canvas. Bitwig clips every widget to its own box, so only the body reaches its 4 px edge:
 * a background whose section touches the layout's edge runs out through the layout's padding and Bitwig's edge to
 * the body's edge on that side (its items stay where they are). Top: not under a title line; to the shell's top
 * under Bitwig's toolbar row. Right: to the shell's right beside a right-hand bar. Bottom: not over a footer.
 *
 * <p>Once the body has painted them, the canvas's own section boxes leave themselves out ({@link Body#painting}), so
 * a translucent colour isn't drawn twice. If the body never paints them (its hook isn't there), the canvas draws them
 * inside the page as before.
 */
final class SectionEdges {
    private static final Map<OFG, Body> BODIES = Collections.synchronizedMap(new WeakHashMap<>());

    private SectionEdges() {
    }

    /**
     * One section background on a page's canvas: its box in layout units and the sides it runs out on.
     * {@code out} sides: left, right, top, bottom; {@code toBody} for the right and top: to the body's edge, else to
     * the shell's.
     */
    record Fill(eeY colour, long x, long y, long w, long h, boolean left, boolean right, boolean top, boolean bottom) {
    }

    /** A page's canvas and its backgrounds, in drawing order (bands, columns, rows). */
    record Page(WeakReference<dve> canvas, List<Fill> fills) {
    }

    /** What one plug-in body paints: its pages' backgrounds, and where the shell sits in it. */
    static final class Body {
        final List<Page> pages = new ArrayList<>();
        WeakReference<dve> panel = new WeakReference<>(null); // the layout's scaled container
        boolean rightToBody = true; // no right-hand bar: the right side runs out to the body's edge
        boolean topToBody = true;   // no toolbar row: the top runs out to the body's edge
        /** The body painted the backgrounds at least once: the canvas leaves its own out. */
        volatile boolean painting;

        boolean painting() {
            return painting;
        }
    }

    /** From now on {@code body} paints {@code what} (a rebuilt body replaces what it painted before). */
    static void register(OFG body, Body what) {
        if (what.pages.isEmpty()) BODIES.remove(body);
        else BODIES.put(body, what);
    }

    /** The body's background is painted: then the shown page's section backgrounds, over it and under everything else. */
    static void paint(OFG body, SYo g) {
        Body b = BODIES.get(body);
        if (b == null) return;
        dve panel = b.panel.get();
        if (panel == null) return;
        for (Page p : b.pages) {
            dve canvas = p.canvas().get();
            if (canvas == null || !shown(canvas, body)) continue;
            // the canvas's top left inside the shell, in the shell's content pixels, and the content's scale
            double cx = 0, cy = 0;
            dve w = canvas, inner = canvas;
            for (; w != null && w != panel; w = w.RbC()) {
                cx += w.zab();
                cy += w.qTC();
                inner = w;
            }
            if (w == null || inner.Sxo() <= 0) continue;
            double r = panel.Sxo() / (double) inner.Sxo(); // the shell's zoom: its content's pixels to the body's
            double px = 0, py = 0; // the shell's top left in the body
            for (w = panel; w != null && w != body; w = w.RbC()) {
                px += w.zab();
                py += w.qTC();
            }
            if (w == null) continue;
            double bw = body.Sxo(), bh = body.yiX();
            double panelRight = px + panel.Sxo(), panelTop = py;
            b.painting = true;
            g.qoU(); // save
            try {
                for (Fill f : p.fills()) {
                    double x0 = px + r * (cx + canvas.eLY(f.x())), y0 = py + r * (cy + canvas.eLY(f.y()));
                    double x1 = px + r * (cx + canvas.eLY(f.x() + f.w())), y1 = py + r * (cy + canvas.eLY(f.y() + f.h()));
                    if (f.left()) x0 = 0;
                    if (f.right()) x1 = b.rightToBody ? bw : panelRight;
                    if (f.top()) y0 = b.topToBody ? 0 : panelTop;
                    if (f.bottom()) y1 = bh;
                    if (x1 <= x0 || y1 <= y0) continue;
                    g.nVd(); // new path
                    g.MRY(x0, y0, x1 - x0, y1 - y0); // rectangle
                    g.Hnt(f.colour().cfM(body));
                    g.wGc(); // fill
                }
            } finally {
                g.ucQ(); // restore
            }
        }
    }

    /** Whether the widget shows inside the body: it and everything up to the body visible. */
    private static boolean shown(dve w, OFG body) {
        for (; w != null && w != body; w = w.RbC()) if (!w.uev() || w.TbN()) return false;
        return w == body;
    }
}
