package bml.nitro.widget;

import bitwig.obf.aCN; // a window's root: mas() its overlay layer
import bitwig.obf.dqs; // the overlay layer: cfM(widget, layout) adds a floating widget, MJ(widget) removes it
import bitwig.obf.dqt; // the layout callback of a floating widget: layout(widget) places it
import bitwig.obf.dve; // a widget: cfM(x, y, w, h) its bounds, Sxo()/yiX() its size, in pixels
import bitwig.obf.enQ; // geometry helpers: cfM(widget, ancestor) = the widget's rectangle in the ancestor
import com.bitwig.base.geom.DlD; // a rectangle: FzB() x, IwV() y, TMF() width, lYc() height, ERO()/ejd() its centre

/**
 * A window a widget opens ({@link ModuleContext#openWindow}): a {@link PaneHost} in the overlay layer of Bitwig's window, the
 * layer Bitwig puts its own pop-out panels in. It holds a {@link Frame} (title bar and close cross) around the content widget.
 * Placed centred on the widget that opened it, kept inside the window, moved by dragging the title bar, resized by its edges
 * and corners (with Bitwig's resize cursors). Its chrome takes the colours of Bitwig's theme, read on every paint
 * ({@link #color}), so a change of theme shows at once.
 */
final class FloatWindow implements ModuleContext.Window {
    static final double BAR_CELLS = 5;   // the title bar's height, in panel cells

    private final dve anchor;
    private final Runnable closed;
    private dqs overlay;
    private PaneHost pane;
    private boolean open, placed;
    private long x, y;             // the window's position in the overlay, in pixels, once placed

    private FloatWindow(dve anchor, Runnable closed) { this.anchor = anchor; this.closed = closed; }

    static ModuleContext.Window open(PaneHost anchor, HostBridge from, String title, CustomWidget content,
                                     double w, double h, Runnable closed) {
        // TMF(Class): the nearest ancestor of that type, from the parent up. A module in the Grid sits in roots of its own (the
        // Grid's canvas, clipped and zoomed): the window's root is the outermost.
        aCN root = null;
        int depth = 0;
        for (Object o = anchor.TMF(dve.class); o instanceof dve d && depth < 200; o = d.TMF(dve.class), depth++) {   // every parent
            if (d instanceof aCN a) root = a;
        }
        if (root == null) {
            from.log("openWindow: the widget is in no window");
            return null;
        }
        FloatWindow win = new FloatWindow(anchor, closed);
        Frame frame = new Frame(title, content, BAR_CELLS / (h + BAR_CELLS), win);
        win.overlay = root.mas();
        double lw = 4 * w, lh = 4 * (h + BAR_CELLS);   // panel cells -> layout units (a cell is 4)
        win.pane = PaneHost.create(repaint -> from.sibling(frame, repaint), lw, lh, lw, lh);
        win.open = true;
        win.overlay.cfM(win.pane, (dqt) win::layout);
        try { win.pane.ju_(); } catch (Throwable ignored) { }   // as Bitwig does after adding a pop-out
        win.pane.jbi();
        from.context().addCleanup(win::close);                     // closes with the widget that opened it
        return win;
    }

    /** Where the overlay puts the window: centred on the widget that opened it the first time, then where it was dragged. */
    private void layout(dve child) {
        if (sw <= 0) { sw = pane.iH_().FzB(); sh = pane.iH_().IwV(); minW = sw / 3; minH = sh / 3; }   // the preferred size, in pixels
        sw = Math.min(sw, Math.max(minW, overlay.Sxo())); sh = Math.min(sh, Math.max(minH, overlay.yiX()));
        long w = sw, h = sh;
        if (!placed) {
            try {
                DlD r = enQ.cfM(anchor, overlay);
                x = r.ERO() - w / 2;
                y = r.ejd() - h / 2;
            } catch (Throwable t) {   // called from Bitwig's layout: never throw there; centred in the window instead
                x = (overlay.Sxo() - w) / 2;
                y = (overlay.yiX() - h) / 2;
            }
            placed = true;
        }
        x = clamp(x, 0, overlay.Sxo() - w);
        y = clamp(y, 0, overlay.yiX() - h);
        child.cfM(x, y, w, h);
    }
    private long sw, sh, minW, minH;   // the window's size now (pixels), and the smallest it can be made

    long width() { return sw; }
    long height() { return sh; }

    long left() { return x; }
    long top() { return y; }

    /** New bounds, in the overlay's pixels (an edge dragged): kept at least the smallest size, the opposite edge staying put. */
    void bounds(double nx, double ny, double nw, double nh, boolean fromLeft, boolean fromTop) {
        if (!open) return;
        long w = Math.max(minW, Math.round(nw)), h = Math.max(minH, Math.round(nh));
        if (fromLeft) x = Math.round(nx + nw) - w; else x = Math.round(nx);
        if (fromTop) y = Math.round(ny + nh) - h; else y = Math.round(ny);
        sw = w; sh = h;
        layout(pane);
        pane.jbi();
    }

    private static long clamp(long v, long lo, long hi) { return Math.max(lo, Math.min(Math.max(lo, hi), v)); }

    /** A colour of Bitwig's theme by its name, as the window's pane draws it now (0xAARRGGBB); {@code fallback} when there is none (offline). */
    int color(String name, int fallback) {
        int c = pane == null ? 0 : pane.uiColor(name);
        return c != 0 ? c : fallback;
    }

    // The chrome's colours: those of Bitwig's own pop-out panels (aOh: the curve editor's pop-out), by the names Bitwig's theme
    // gives them, so a theme that changes them changes the window too. The fallbacks are for a theme without the name.
    static final String BACKGROUND = "Display Background";   // the pop-out's fill (aOh: PEn().Ai())
    static final String BAR = "Device Header";              // the title bar: the bar Bitwig draws over a device's panel
    static final String TITLE = "Medium Light Text";        // the title on it: Bitwig's light text, as its labels on bars
    static final String CROSS = "Subtle Light Text";        // the close cross: the pop-out's close button ("Hover Icon button", its icon at rest)
    static final String OUTLINE = "Grey 5";                 // the border: the pop-out's frame ("Main panel", its stroke)

    void moveBy(double dx, double dy) {
        if (!open) return;
        x += Math.round(dx); y += Math.round(dy);
        layout(pane);
        pane.jbi();
    }

    @Override public void close() {
        if (!open) return;
        open = false;
        try { overlay.MJ(pane); } catch (Throwable ignored) { }
        pane.disposeBridge();
        if (closed != null) try { closed.run(); } catch (Throwable ignored) { }
    }

    @Override public boolean isOpen() { return open; }

    /** The window's widget: a title bar with the title and a close cross, the content below it. */
    static final class Frame extends CustomWidget {
        private final String title;
        private final CustomWidget content;
        private final double barShare;   // the bar's share of the height
        private final FloatWindow win;
        private double bar = 20, width, height, barPx;  // pixels, from the last paint

        Frame(String title, CustomWidget content, double barShare, FloatWindow win) {
            this.title = title; this.content = content; this.barShare = barShare; this.win = win;
        }

        @Override public void attach(ModuleContext c) { super.attach(c); content.attach(c); }
        @Override public void detach() { content.detach(); }

        @Override public void paint(Canvas g) {
            width = g.width(); height = g.height();
            if (barPx <= 0) barPx = Math.round(g.height() * barShare);   // set by the first size; resizing keeps it
            bar = barPx;
            g.fillRect(0, 0, g.width(), g.height(), win.color(BACKGROUND, 0xFF1E1E1E));
            g.fillRect(0, 0, g.width(), bar, win.color(BAR, 0xFF303030));
            double base = (bar + g.textAscent()) / 2 - 1;
            g.text(bar * 0.5, base, title, win.color(TITLE, 0xFFD0D0D0));
            int cross = win.color(CROSS, 0xFFB0B0B0);
            double c = bar * 0.3, cx = g.width() - bar / 2, cy = bar / 2;   // the cross
            g.line(cx - c, cy - c, cx + c, cy + c, 1.5, cross);
            g.line(cx - c, cy + c, cx + c, cy - c, 1.5, cross);
            content.paint(g.sub(0, bar, g.width(), g.height() - bar));
            g.begin().rect(0.5, 0.5, g.width() - 1, g.height() - 1).color(win.color(OUTLINE, 0xFF484848)).lineWidth(1).stroke();   // the border: drag it to resize
        }

        private Pointer inContent(Pointer p) { return new Pointer(p.x(), p.y() - bar, p.button(), p.modifiers(), p.clicks()); }

        @Override public boolean takes(Pointer p) { return p.y() < bar || onEdge(p) ? p.main() : content.takes(inContent(p)); }

        private double edge() { return Math.max(4, bar * 0.3); }
        /** Which edges a point is on: 1 left, 2 right, 4 top, 8 bottom (a corner is two). */
        private int edges(Pointer p) {
            double m = edge(), c = bar;   // a corner reaches a bar's length along each side
            int e = 0;
            if (p.x() < m) e |= 1; else if (p.x() >= width - m) e |= 2;
            if (p.y() < m) e |= 4; else if (p.y() >= height - m) e |= 8;
            if (e == 1 || e == 2) { if (p.y() < c) e |= 4; else if (p.y() >= height - c) e |= 8; }
            if (e == 4 || e == 8) { if (p.x() < c) e |= 1; else if (p.x() >= width - c) e |= 2; }
            return e;
        }
        private boolean onEdge(Pointer p) { return edges(p) != 0; }

        @Override public String cursor(double x, double y) {
            Pointer p = new Pointer(x, y, 0, 0, 1);
            switch (edges(p)) {
                case 1: case 2: return "resize-horizontal";
                case 4: case 8: return "resize-vertical";
                case 5: case 10: return "resize-diagonal";
                case 6: case 9: return "resize-antidiagonal";
                default: return y < bar ? null : content.cursor(x, y - bar);
            }
        }

        private boolean over;   // the pointer is on the content
        @Override public void hover(double x, double y) {   // on the bar or an edge (a press there is the window's) the content has no pointer
            boolean in = y >= bar && !onEdge(new Pointer(x, y, 0, 0, 1));   // false for NaN: gone
            if (in) content.hover(x, y - bar);
            else if (over) content.hover(Double.NaN, Double.NaN);
            over = in;
        }

        @Override public String hint(Pointer p, Gesture gesture) { return p.y() < bar || onEdge(p) ? null : content.hint(inContent(p), gesture); }

        @Override public Drag press(Pointer p) {
            int e = edges(p);
            if (e != 0) {   // an edge or a corner: in the overlay's pixels (the pane moves when the left or top edge does)
                double ax0 = win.left() + p.x(), ay0 = win.top() + p.y();
                double x0 = win.left(), y0 = win.top(), w0 = win.width(), h0 = win.height();
                return new Drag() {
                    @Override public void move(double x, double y) {
                        double dx = win.left() + x - ax0, dy = win.top() + y - ay0;
                        double nx = x0, ny = y0, nw = w0, nh = h0;
                        if ((e & 1) != 0) { nx = x0 + dx; nw = w0 - dx; }
                        if ((e & 2) != 0) nw = w0 + dx;
                        if ((e & 4) != 0) { ny = y0 + dy; nh = h0 - dy; }
                        if ((e & 8) != 0) nh = h0 + dy;
                        win.bounds(nx, ny, nw, nh, (e & 1) != 0, (e & 4) != 0);
                    }
                };
            }
            if (p.y() >= bar) {
                Drag d = content.press(inContent(p));
                if (d == null) return null;
                return new Drag() {
                    @Override public void move(double x, double y) { d.move(x, y - bar); }
                    @Override public void release(double x, double y) { d.release(x, y - bar); }
                    @Override public void cancel() { d.cancel(); }
                };
            }
            if (p.x() >= width - bar) { ModuleContext.ui(win::close); return TAKEN; }
            double x0 = p.x(), y0 = p.y();
            return new Drag() {   // the pane moves under the pointer: each move is relative to the same point of the bar
                @Override public void move(double x, double y) { win.moveBy(x - x0, y - y0); }
            };
        }

        @Override public String target(double x, double y, int axis) { return y < bar ? null : content.target(x, y - bar, axis); }
        @Override public String valueText(String name) { return content.valueText(name); }
        @Override public double mappingScale(String param, int axis) { return content.mappingScale(param, axis); }
        @Override public void mapping(String param) { content.mapping(param); }

        @Override public boolean key(Key k) {
            boolean used = content.key(k);
            if (!used && k.down() && k.is("escape")) { ModuleContext.ui(win::close); return true; }
            return used;
        }
    }
}
