package bml.nitro.widget;

import bitwig.obf.AlY; // the module's accent colour (float_core.display_color, an enum with no colour of its own)
import bitwig.obf.LJt; // an observable text (the status bar follows it)
import bitwig.obf.Qv1; // a modulation source in mapping mode
import bitwig.obf.aQG; // panel colours: cfM(AlY, theme) = the theme colour of an accent, as the module's own panel draws it
import bitwig.obf.anY; // modulation amounts: MRY(source, param) = the amount now
import bitwig.obf.dJF; // a mouse event with a position (hbP() x, Grk() y)
import bitwig.obf.dJL; // the pointer left a widget
import bitwig.obf.dJM; // a move during a drag
import bitwig.obf.drX; // a drag: the handler a press returns
import bitwig.obf.dsb; // Bitwig's adapter from a drag to a press session
import bitwig.obf.dtS; // Bitwig's plain pane: the widget a panel item factory returns
import bitwig.obf.aRf; // Bitwig's wavetable panel item (wavetable_panel_item): sut() opens the wavetable browser
import bitwig.obf.duU; // a press session of a widget
import bitwig.obf.eoR; // a key press
import bitwig.obf.eoT; // a key release
import bitwig.obf.eoV; // modifier keys
import bitwig.obf.eoW; // a mouse button / drag kind
import bitwig.obf.foz; // a listener
import bitwig.obf.gDs; // a number value type: ODA() step, wGc() min, qoU() max
import bitwig.obf.v3U; // a value atom: a parameter as the UI sees it
import com.bitwig.base.geom.DoubleRectangle; // a rectangle (the pressed area)
import com.bitwig.base.geom.tfK; // a widget size
import com.bitwig.flt.document.core.iface.pHd; // a parameter's mapping state (wIw().dnz(): the source in mapping mode)
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/**
 * The pane a {@link CustomWidget} lives in: Bitwig's plain pane ({@code dtS}, what panel items return), forwarding
 * painting, presses, keys and disposal to the widget through {@link HostBridge}, and answering for it what a Bitwig
 * control answers: the status bar texts, modulation mapping drags and the keyboard focus.
 */
final class PaneHost extends dtS {
    private HostBridge bridge;
    private final double minW, minH, prefW, prefH;   // layout units

    private PaneHost(double minW, double minH, double prefW, double prefH) {
        super();
        this.minW = minW; this.minH = minH; this.prefW = prefW; this.prefH = prefH;
    }

    static PaneHost create(java.util.function.Function<Runnable, HostBridge> bridge, double minW, double minH, double prefW, double prefH) {
        PaneHost h = new PaneHost(minW, minH, prefW, prefH);
        h.bridge = bridge.apply(h::jbi);   // jbi(): repaint
        h.bridge.dragEnd(() -> { if (h.leftInDrag) h.left(); });
        h.bridge.accentResolver(h::accent);
        h.bridge.themeColors(h::themeColor);
        h.bridge.interfaceColors(h::uiColor);
        h.bridge.focusRequest(h::pcV);       // pcV(): ask the window for the keyboard focus, as Bitwig's own widgets do
        h.bridge.browser(target -> { bitwig.obf.aXu.cfM(h, target); return true; });   // aXu.cfM(widget, target): Bitwig's browser for that target, from this widget
        HostBridge b = h.bridge;
        h.bridge.windows((title, content, w, hh, closed) -> FloatWindow.open(h, b, title, content, w, hh, closed));
        h.H_();                            // Bitwig's initialisation
        return h;
    }

    // ---- size, in layout units (eLY: units to pixels)
    @Override public tfK mL_() { return new tfK(eLY((long) minW), eLY((long) minH)); }     // minimum
    @Override public tfK iH_() { return new tfK(eLY((long) prefW), eLY((long) prefH)); }   // preferred
    @Override public tfK nj_() { return tfK.MRY(); }                                        // unbounded
    @Override public tfK iI_() { return tfK.MRY(); }

    /** An accent_color value as Bitwig draws it: aQG.cfM(AlY, PEn()) (PEn(): this widget's theme) -> a theme colour, cfM(this) -> its RGB. */
    int accent(Object v) {
        if (!(v instanceof AlY a)) return 0;
        bitwig.obf.eeY c = aQG.cfM(a, PEn());
        if (c == null) return 0;
        bitwig.obf.iok k = c.cfM(this);
        return k == null ? 0 : 0xFF000000 | (k.qoU() & 0xFFFFFF);
    }

    /** A palette colour by name, as the theme draws it; 0 for any other name (the enum's "inherit", "default"... aren't colours). */
    int themeColor(String name) {
        for (AlY a : AlY.values()) if (a.cfM() < 100 && a.name().equalsIgnoreCase(name)) return accent(a);   // cfM(): its number; 0 to 13 are the colours
        return 0;
    }

    /**
     * A colour of Bitwig's widget theme by its name ("Display Background", "Light Text"...), as this widget's theme draws it
     * now: PEn() (the theme) cfM(name) -> the named colour, kept per theme, then cfM(this) -> its RGB on every call, so a
     * changed theme shows at the next paint. 0 for a name the theme doesn't have.
     */
    int uiColor(String name) {
        try {
            bitwig.obf.eff theme = PEn();
            if (theme == null) return 0;
            if (theme != uiTheme) { uiTheme = theme; uiColors.clear(); }
            bitwig.obf.eeY c;
            if (uiColors.containsKey(name)) c = uiColors.get(name);
            else {
                c = theme.cfM(name);   // the theme's list, searched by name; null when it has none
                uiColors.put(name, c);
            }
            if (c == null) return 0;
            bitwig.obf.iok k = c.cfM(this);
            return k == null ? 0 : k.qoU();   // qoU(): 0xAARRGGBB, its alpha kept (the icon colours are translucent white)
        } catch (Throwable t) {   // called from painting: never throw there; the caller's fallback then
            if (!uiColorReported) { uiColorReported = true; bridge.log("widget: theme colour " + name + " failed: " + t); }
            return 0;
        }
    }
    private bitwig.obf.eff uiTheme;
    private final java.util.Map<String, bitwig.obf.eeY> uiColors = new java.util.HashMap<>();
    private boolean uiColorReported;

    // ---- painting; Sxo/yiX: size in pixels. A panel cell is 4 layout units.
    @Override public void cfM(SYo g) { bridge.paint(g, Sxo(), yiX(), eLY(4000L) / 1000.0); if (!Double.isNaN(hx)) hoverRefresh(); }

    // ---- mouse. Bitwig asks for the press also while the mouse only hovers; the pointer is kept for the status bar.
    @Override public drX MRY(eoW b, double x, double y, eoV m, int clicks) {
        hx = x; hy = y;
        drX map = mapping(x, y);
        if (map != null) return map;
        drX d = bridge.press(b, x, y, m, clicks);
        return d != null ? d : super.MRY(b, x, y, m, clicks);
    }

    /** A press: the same drag, wrapped by Bitwig's own adapter (as its step rows do), so a press doesn't move the module. */
    @Override public duU cfM(double x, double y, eoV keys, DoubleRectangle area, int clicks) {
        drX d = MRY(eoW.cfM, x, y, keys, clicks);
        return d != null ? new dsb(this, d, x, y, keys) : super.cfM(x, y, keys, area, clicks);
    }

    // A focused widget that answers true here loses the focus when a press lands outside it, as Bitwig's text fields do.
    @Override public boolean UAr() { return true; }

    // True: the window redraws this widget on every display frame, as it does its knobs, so modulation and engine
    // data move at Bitwig's own rate.
    @Override public boolean iN_() { return true; }

    @Override public boolean MRY(eoR e) { return bridge.key(e, true) || super.MRY(e); }    // a key press, while focused
    @Override public boolean MRY(eoT e) { return bridge.key(e, false) || super.MRY(e); }   // a key release

    @Override public void iy_() { disposeBridge(); super.iy_(); }   // disposed

    /**
     * Bitwig's browse target for a wavetable display (aYd: the module's wavetable, its preview, one undo step), without the mark
     * it draws on the display being browsed and the line from it to the browser: cfM(root) finds that display in the window (dsy),
     * which for a replaced item is the hidden original, laid out nowhere (a square in a corner). Like a widget's own browse
     * ({@link ModuleContext#browse}), which draws none.
     */
    private static final class WavetableTarget extends bitwig.obf.aYd {
        WavetableTarget(bitwig.obf.df3 model) { super(model); }
        @Override public bitwig.obf.dsy cfM(bitwig.obf.duG root) { return null; }
    }

    private boolean disposed;
    /** Detaches the widget, once: when Bitwig disposes the pane, or when a {@link FloatWindow} closes. */
    void disposeBridge() { if (disposed) return; disposed = true; bridge.dispose(); }

    // ---- status bar: on hover Bitwig asks the widget under the pointer for its title (iE_) and value (iF_), once per
    // widget, then follows them if they are observable. So the pane answers with two texts that keep their identity
    // and change with the parameter under the pointer (CustomWidget.target).
    private double hx = Double.NaN, hy = Double.NaN;
    private final HoverText title = new HoverText(), value = new HoverText();
    // The hover hit test skips a widget unless QNk() is true (a plain pane's is false) and its title (iE_) isn't empty.
    @Override public boolean QNk() { return true; }
    @Override public void h_(double x, double y) { hx = x; hy = y; leftInDrag = false; hoverRefresh(); bridge.hover(x, y); }   // the pointer moved over it (dqJ's default method)
    // Enter and leave, as Bitwig's buttons get them for their mouse-over look: iD_() true asks for them (a widget's default is false).
    @Override public boolean iD_() { return true; }
    @Override public void cfM(dJL e) {   // the pointer left it
        super.cfM(e);
        if (bridge.dragging()) leftInDrag = true; else left();   // a drag keeps its value in the status bar until it ends
        bridge.hover(Double.NaN, Double.NaN);
    }
    private boolean leftInDrag;
    /** No pointer over it any more: its texts go, and painting stops following a parameter. */
    private void left() { leftInDrag = false; hx = hy = Double.NaN; hoverRefresh(); }
    @Override public LJt iE_() { hoverRefresh(); return title; }
    @Override public LJt iF_() { hoverRefresh(); return value; }

    private void hoverRefresh() {
        String[] st = Double.isNaN(hx) ? new String[] { "", "" } : bridge.status(bridge.statusName(hx, hy, 0));
        title.set(st[0]); value.set(st[1]);
        if (!pairsAttached) pairsAttached = StatusLink.attach(this, this::otherStatus);
        else {
            String key = pairsKey(otherStatus());
            if (!key.equals(shownPairs)) { shownPairs = key; StatusLink.refresh(); }
        }
    }

    // ---- with Framework: Interface, the other parameters under the pointer as extra status bar pairs after the first
    // (both axes of a two-parameter handle). Attached to this pane, the widget Bitwig's status bar shows on hover.
    private boolean pairsAttached;
    private String shownPairs = "";

    private java.util.List<String[]> otherStatus() {
        return Double.isNaN(hx) ? java.util.List.of() : bridge.otherStatus(bridge.statusName(hx, hy, 0), hx, hy);
    }

    private static String pairsKey(java.util.List<String[]> pairs) {
        StringBuilder b = new StringBuilder();
        for (String[] p : pairs) b.append(p[0]).append('\t').append(p[1]).append('\t');
        return b.toString();
    }

    /** A text the status bar follows. */
    private static final class HoverText implements LJt {
        private String v = "";
        private final java.util.List<foz> ls = new java.util.concurrent.CopyOnWriteArrayList<>();
        void set(String s) { if (s.equals(v)) return; v = s; for (foz l : ls) l.eventOccurred(s); }
        @Override public Object getValue() { return v; }
        @Override public boolean isSettable() { return false; }
        @Override public void setValue(Object o) { }
        @Override public boolean isObservable() { return true; }
        @Override public void addListener(foz l) { ls.add(l); }
        @Override public void removeListener(foz l) { ls.remove(l); }
    }

    // ---- modulation mapping: with a modulator in mapping mode, a drag on a parameter the widget has under the pointer
    // sets the amount, as a knob does (open the edit v3U.Hnt(src), set Qv1.cfM(param, amount) per move, close v3U.FzB(src)).
    private drX mapping(double x, double y) {
        try {
            Qv1 src = source(bridge.parameter(bridge.targetName(x, y, 0)));
            return src == null ? null : new MapDrag(src, x, y);
        } catch (Throwable t) { bridge.log("widget: modulation mapping failed: " + t); return null; }
    }

    private static Qv1 source(Object p) {
        if (!(p instanceof v3U v)) return null;
        return v.IwV(pHd.class) instanceof pHd ph ? ph.wIw().dnz() : null;   // IwV(Class): a service of the parameter
    }

    private final class MapDrag extends drX {
        private final Qv1 src; private final double x0, y0;
        private v3U param; private String name; private int axis; private double a0, k, own = Double.NaN, lim = Double.POSITIVE_INFINITY;
        private boolean open, tried;
        MapDrag(Qv1 src, double x0, double y0) { this.src = src; this.x0 = x0; this.y0 = y0; }
        @Override public boolean jC_() { return true; }   // wants the moves
        @Override public boolean jS_() { return false; }
        @Override public boolean lE_() { return false; }

        private void start(int ax) {
            tried = true; axis = ax;
            try {
                name = bridge.targetName(x0, y0, ax);
                if (!(bridge.parameter(name) instanceof v3U v)) return;
                param = v;
                a0 = anY.MRY(src, param); param.Hnt(src); open = true;
                k = 0.05;   // per pixel, as the knob: the value type's step, else 0.5 % of its range
                if (param.bS_() instanceof gDs t) {
                    k = t.ODA() > 0 ? t.ODA() : 0.005 * (t.qoU() - t.wGc());
                    if (t.qoU() > t.wGc()) lim = t.qoU() - t.wGc();
                }
                own = bridge.mappingScale(name, ax);
                if (Double.isInfinite(own)) own = Double.NaN;   // as a knob
                bridge.dragging(true);
                bridge.mapping(name);
            } catch (Throwable t) { bridge.log("widget: modulation mapping start failed: " + t); }
        }

        @Override public void cfM(dJM e) {   // a move: right / up = more
            super.cfM(e);
            double x = ((dJF) e).hbP(), y = ((dJF) e).Grk(), dx = x - x0, dy = y - y0;
            if (!tried) { if (Math.hypot(dx, dy) < 3) return; start(Math.abs(dx) > Math.abs(dy) ? 1 : 2); }
            if (!open) return;
            try {
                double f = e.E3().cfM() ? 0.1 : 1;   // E3(): the modifiers; cfM(): fine
                double a = Double.isNaN(own) ? a0 + (axis == 1 ? dx : -dy) * k * f : a0 + (axis == 1 ? dx : dy) * own * f;
                if (Double.isFinite(a)) src.cfM(param, Math.max(-lim, Math.min(lim, a)));
                jbi();
            } catch (Throwable t) { bridge.log("widget: modulation amount failed: " + t); open = false; }
        }
        @Override public void UNj() { super.UNj(); close(); }   // the end, let go or cancelled: UNj() always comes
        private void close() {
            if (!open) return;
            open = false;
            try { param.FzB(src); } catch (Throwable ignored) { }
            bridge.mapping(null);
            bridge.dragging(false);
        }
    }

    /**
     * For a view standing in for an item of Bitwig's own: Bitwig's widget it stands in for (kept alive as a hidden child by the framework). Its default action
     * becomes the widget's {@link ModuleContext#originalAction()}: for the wavetable display, opening the wavetable browser.
     */
    void original(Object original) {
        if (original == null || bridge == null) return;
        bridge.original(() -> {
            if (original instanceof aRf display) { // the wavetable display
                // What its sut() does (a click on it): Bitwig's browser with the display's own target (aYd: the module's
                // wavetable, its preview and one undo step), but from this widget, so the browser points at what the user sees
                // (from the hidden original, laid out nowhere, it pointed at a corner).
                bitwig.obf.df3 model = display.nfq();   // nfq(): its wavetable model
                if (model == null) return false;
                bitwig.obf.aXu.cfM(this, new WavetableTarget(model));
                return true;
            }
            return false;
        });
    }
}
