package bml.nitro.widget;

import java.util.Map;

import bitwig.obf.dJF; // a mouse event during a drag (hbP() = x, Grk() = y, in the widget's pixels)
import bitwig.obf.dJH; // the press that starts a drag (its toString: MouseButtonPressedEvent)
import bitwig.obf.dJI; // a button let go (MouseButtonReleasedEvent); eLY() the buttons still down, their cfM() whether there are any
import bitwig.obf.dJM; // a move during a drag
import bitwig.obf.drX; // a drag: the handler a press returns
import bitwig.obf.eXY; // the module scope
import bitwig.obf.eoO; // a key: cfM() its code, Hnt its name, FzB() its text
import bitwig.obf.eoQ; // a key event: FzB() code, IwV() and wGc() the key, TtY() modifiers
import bitwig.obf.eoV; // modifier keys
import bitwig.obf.eoW; // a mouse button
import com.bitwig.graphics.SYo; // Bitwig's drawing surface

/**
 * Between a host (a Bitwig panel widget class we extend) and a {@link CustomWidget}: the host forwards painting, presses
 * and disposal here. Errors are logged once per kind and never reach Bitwig.
 */
final class HostBridge {
    private final CustomWidget widget;
    private final ModuleContext ctx;
    private boolean attached, paintFailed;
    private final java.util.function.Consumer<String> log;

    private final Map<String, String> config;
    private final java.util.List<eXY> scopes;   // null for a custom view
    private final ViewSource source;            // null for a panel item

    HostBridge(CustomWidget widget, Map<String, String> config, java.util.List<eXY> scopes, Runnable repaint,
                      java.util.function.Consumer<String> log) {
        this.widget = widget;
        this.config = config;
        this.scopes = scopes;
        this.source = null;
        this.ctx = new ModuleContext(scopes, config, repaint);
        this.log = log;
        this.view = false;
        ctx.logTo(log);
    }

    /** For a custom view on a {@link ViewSource} (Plug-in Panels): a paint failure drops the view (it draws nothing after). */
    HostBridge(CustomWidget widget, Map<String, String> config, ViewSource source, Runnable repaint,
                      java.util.function.Consumer<String> log) {
        this.widget = widget;
        this.config = config;
        this.scopes = null;
        this.source = source;
        this.ctx = new ModuleContext(source, config, repaint);
        this.log = log;
        this.view = true;
        ctx.logTo(log);
    }

    private final boolean view;   // a custom view: dropped after a paint failure

    /** A bridge for another widget of the same module (a window the widget opens): same scopes (or view source), settings and log. */
    HostBridge sibling(CustomWidget other, Runnable repaint) {
        if (source != null) return new HostBridge(other, new java.util.LinkedHashMap<>(config), source, repaint, log);
        return new HostBridge(other, new java.util.LinkedHashMap<>(config), scopes, repaint, log);
    }

    ModuleContext context() { return ctx; }

    public void paint(SYo g, double width, double height, double unit) {
        if (width < 2 || height < 2 || (view && paintFailed)) return;
        try {
            if (!attached) { attached = true; widget.attach(ctx); }
            g.qoU(); // save
            try { widget.paint(new Canvas(g, width, height, unit)); } finally { g.ucQ(); } // restore
        } catch (Throwable t) {
            if (!paintFailed) { paintFailed = true; failed("paint", view ? "failed, so the view is dropped" : "failed", t); }
        }
    }

    /** The drag for a press, or null to leave it to the panel. */
    public drX press(eoW button, double x, double y, eoV mods, int clicks) {
        try {
            if (!attached) { attached = true; widget.attach(ctx); }
            int m = modifiers(mods);
            CustomWidget.Pointer p = new CustomWidget.Pointer(x, y, button.ordinal(), m, clicks(clicks));
            return widget.takes(p) ? new Handler(p) : null;   // Bitwig also asks while hovering: press() waits for a real event
        } catch (Throwable t) {
            failed("press", t);
            return null;
        }
    }

    /**
     * Bitwig's click count, from 0 (a single press; 1 the second press of a double-click, where its knobs set their default;
     * 2 a triple-click, where they type a value), as the widget's {@link CustomWidget.Pointer#clicks}: 1, 2, 3. Bitwig's own
     * timing and distance decide what counts as a double-click.
     */
    static int clicks(int bitwig) { return Math.max(0, bitwig) + 1; }

    /** The pointer over the widget (widget coordinates), or gone (NaN): {@link CustomWidget#hover}. */
    public void hover(double x, double y) {
        if (!attached) return;
        try { widget.hover(x, y); }
        catch (Throwable t) { failed("hover", t); }
    }

    /** The name of the parameter under a point (widget coordinates) for a gesture on an axis (0 unknown, 1 horizontal, 2 vertical). */
    public String targetName(double x, double y, int axis) {
        try { return attached ? widget.target(x, y, axis) : null; }
        catch (Throwable t) { failed("target", t); return null; }
    }

    /** The parameter object of a name (Bitwig's), or null. */
    public Object parameter(String name) { return name == null ? null : ctx.parameter(name); }

    /** The widget's own amount per pixel for a mapping drag (signed, per pixel right / down), or NaN. */
    public double mappingScale(String name, int axis) {
        try { return attached ? widget.mappingScale(name, axis) : Double.NaN; } catch (Throwable t) { return Double.NaN; }
    }

    /** Tells the widget a modulation mapping drag started on a parameter, or ended (null). */
    public void mapping(String name) {
        try { widget.mapping(name); ctx.repaint(); } catch (Throwable t) { failed("mapping", t); }
    }

    public void log(String line) { log.accept(line); }

    /** What has failed already, by widget class and what it was doing. */
    private static final java.util.Set<String> FAILED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Where the first failure of each kind goes: the mod's log, in any mode. */
    static java.util.function.BiConsumer<String, Throwable> failures = (line, t) -> bml.api.Bml.mod("custom-device-registrar").log(line, t);

    private void failed(String what, Throwable t) { failed(what, "failed", t); }

    /** A widget's code threw: a line in Debug Mode each time, and the first of a kind in the log in any mode, with its stack (a move sends many). */
    private void failed(String what, String how, Throwable t) {
        String line = "custom widget " + widget.getClass().getSimpleName() + ": " + what + " " + how + ": " + t;
        log.accept(line);
        if (FAILED.add(widget.getClass().getName() + " " + what))
            try { failures.accept(line + " (the same again is logged in Debug Mode only)", t); } catch (Throwable ignored) { }   // no log here (offline)
    }

    private boolean dragging;
    private Runnable dragEnd = () -> { };
    /** Whether a drag that started on the widget still holds the pointer. */
    boolean dragging() { return dragging; }
    /** A drag started, or ended. */
    void dragging(boolean on) { boolean was = dragging; dragging = on; if (was && !on) dragEnd.run(); }
    /** What the host does when a drag ends. */
    void dragEnd(Runnable r) { dragEnd = r; }

    private Runnable focus = () -> { };
    /** The host's way to take the keyboard focus, used once a press really happens (never on hover). */
    public void focusRequest(Runnable r) { focus = r; }

    /** The host's way to resolve the module's accent colour through Bitwig's theme ({@link ModuleContext#moduleColor}). */
    public void accentResolver(java.util.function.ToIntFunction<Object> r) { ctx.accentResolver(r); }

    /** The host's way to find a colour of Bitwig's palette by name ({@link ModuleContext#themeColor}). */
    public void themeColors(java.util.function.ToIntFunction<String> r) { ctx.themeColors(r); }

    /** The host's way to find a colour of Bitwig's interface theme by name ({@link ModuleContext#interfaceColor}). */
    public void interfaceColors(java.util.function.ToIntFunction<String> r) { ctx.interfaceColors(r); }

    /**
     * Bitwig's modifier set as {@link CustomWidget.Pointer} bits (1 Shift, 2 Control, 4 Alt, 8 Meta). Bitwig's own bits
     * (seen in 6.1's toString): 1 Shift, 2 Ctrl, 4 Cmd/Super, 8 Alt, 16 AltGr; in 6.1.4 names MRY() = Shift,
     * Hnt() = Ctrl, FzB() = Super, IwV() = Alt.
     */
    static int modifiers(eoV mods) {
        if (mods == null) return 0;
        return (mods.MRY() ? 1 : 0) | (mods.Hnt() ? 2 : 0) | (mods.IwV() ? 4 : 0) | (mods.FzB() ? 8 : 0);
    }

    /** A key press or release while the host has the focus; true if the widget used it (else Bitwig's shortcuts get it). */
    public boolean key(eoQ e, boolean down) {
        try {
            eoO k = e.IwV(), k2 = e.wGc();   // the key, and a second form of it
            String name = k == null ? "" : nz(k.Hnt), text = k == null ? "" : nz(k.FzB());
            if (text.isEmpty() && k2 != null) text = nz(k2.FzB());
            eoV mods = e.TtY();
            int m = modifiers(mods);
            return widget.key(new CustomWidget.Key(name, text, k == null ? e.FzB() : k.cfM(), m, down));
        } catch (Throwable t) {
            failed("key", t);
            return false;
        }
    }

    private static String nz(String s) { return s == null ? "" : s; }

    // ---- status bar texts: the parameter(s) under a point, as Bitwig's knob shows them (title v3U.UNj(false)). Bitwig's own
    // value text doesn't follow values a widget sets (it stays at the old value while the field changes), so the value comes
    // from the widget (CustomWidget.valueText).

    /** The one parameter the status bar shows for a point and a drag's axis (0: no drag yet), or null. */
    public String statusName(double x, double y, int axis) {
        String n = targetName(x, y, axis);
        if (n == null && axis != 0) n = targetName(x, y, 0);
        if (n == null) n = targetName(x, y, 1);
        return n != null ? n : targetName(x, y, 2);
    }

    /** {title, value} of a parameter ("" when none): "STOP TIME" / "1.00 s". In a custom view, the role and the view's value text ("Split 1" / "300 Hz"). */
    public String[] status(String name) {
        try {
            if (view) {
                if (name == null || !ctx.has(name)) return new String[] { "", "" };
                String v = null;
                try { v = widget.valueText(name); } catch (Throwable ignored) { }
                if (v == null) v = ctx.text(name);
                return new String[] { name, v == null ? "" : v };
            }
            if (name != null && ctx.parameter(name) instanceof bitwig.obf.v3U p) return new String[] { text(p.UNj(false)), valueText(name) };
        } catch (Throwable e) { failed("status", e); }
        return new String[] { "", "" };
    }

    /**
     * The other parameters under a point, after the one the status bar shows first ({@code first}): {title, value} each,
     * for Framework: Interface's extra status bar pairs. A handle that sets two parameters shows both, the dragged one first.
     */
    public java.util.List<String[]> otherStatus(String first, double x, double y) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (first != null) seen.add(first);
        for (int axis = 0; axis <= 2; axis++) {
            String n = targetName(x, y, axis);
            if (n == null || !seen.add(n)) continue;
            String[] s = status(n);
            if (!s[0].isEmpty()) out.add(s);
        }
        return out;
    }

    /** The widget's text for a value, else the plain number. */
    private String valueText(String name) {
        try { String s = widget.valueText(name); if (s != null) return s; } catch (Throwable ignored) { }
        double v = ctx.number(name, Double.NaN);
        return Double.isNaN(v) ? "" : String.format("%.3g", v);
    }

    private static String text(bitwig.obf.LJt t) { String s = t == null ? null : t.f_(); return s == null ? "" : s; }   // f_(): the text now

    public void dispose() {
        try { if (attached) widget.detach(); } catch (Throwable t) { failed("detach", t); }
        ctx.dispose();
    }

    /** Bitwig's cursor for a {@link CustomWidget#cursor} name (dpN: the toolkit's cursors, as its own frames use them), or null. */
    static com.bitwig.windowing_system.gJi cursorOf(String name) {
        if (name == null) return null;
        return switch (name) {
            case "hand" -> bitwig.obf.dpN.xL;
            case "move" -> bitwig.obf.dpN.LEd;
            case "crosshair" -> bitwig.obf.dpN.RDJ;
            case "text" -> bitwig.obf.dpN.eej;
            case "resize-horizontal" -> bitwig.obf.dpN.fFM;
            case "resize-vertical" -> bitwig.obf.dpN.ugU;
            case "resize-diagonal" -> bitwig.obf.dpN.wZs;   // top left / bottom right, as Bitwig's frames
            case "resize-antidiagonal" -> bitwig.obf.dpN.Coi; // top right / bottom left
            default -> null;
        };
    }

    private boolean hintFailed;   // logged once

    private final class Handler extends drX {
        private final CustomWidget.Pointer p;
        private CustomWidget.Drag d;
        private boolean started;

        Handler(CustomWidget.Pointer p) { this.p = p; }

        // The mouse cursor over the press point (asked while hovering) and during the drag: the widget's CustomWidget.cursor.
        private com.bitwig.windowing_system.gJi cursor() {
            try { return cursorOf(widget.cursor(p.x(), p.y())); } catch (Throwable t) { return null; }
        }
        @Override public com.bitwig.windowing_system.gJi MRY(double x, double y, eoV m) { var c = cursor(); return c != null ? c : super.MRY(x, y, m); }
        @Override public com.bitwig.windowing_system.gJi FzB(double x, double y, eoV m) { var c = cursor(); return c != null ? c : super.FzB(x, y, m); }

        // The status bar while dragging (dpl.cfM(drX,..): title drX.e_(x,y), value drX.i_(x,y), asked again as it goes):
        // the parameter under the press point on the axis the drag started along.
        private int axis;   // 0 until the pointer has moved, then 1 horizontal or 2 vertical
        private String[] status() { return HostBridge.this.status(statusName(p.x(), p.y(), axis)); }
        @Override public String e_(double x, double y) { String s = status()[0]; return s.isEmpty() ? super.e_(x, y) : s; }
        @Override public String i_(double x, double y) { String[] s = status(); return s[0].isEmpty() ? super.i_(x, y) : s[1]; }

        // The status bar hint: on a mouse move Bitwig (dpl) asks the press handler of the widget under the pointer, for each set
        // of modifiers and button, for its click (cfM(x, y, mods)), long click (UNj) and drag (Hnt) texts, and writes them in its
        // own words (drf: "SHIFT+CLICK ..."). It then asks for a handler with click count 1, the second press of a double-click,
        // and only when that isn't equal to the first writes its click text as "DOUBLE-CLICK ..." (and its drag as "DOUBLE-DRAG
        // ..."). A widget has no long click. The widget's CustomWidget.hint, at the press point.
        private String hint(eoV m, CustomWidget.Gesture g) {
            try {
                String s = widget.hint(new CustomWidget.Pointer(p.x(), p.y(), p.button(), modifiers(m), 0), g);
                return s == null || s.isBlank() ? null : s;
            } catch (Throwable t) {
                if (!hintFailed) { hintFailed = true; failed("hint", t); }
                return null;
            }
        }
        @Override public String cfM(double x, double y, eoV m) {
            if (p.clicks() > 1 && started) return null;                  // during its drag Bitwig writes the text as a plain "CLICK"
            String s = hint(m, p.clicks() == 1 ? CustomWidget.Gesture.CLICK : CustomWidget.Gesture.DOUBLE_CLICK);
            return s != null ? s : super.cfM(x, y, m);
        }
        @Override public String Hnt(double x, double y, eoV m) {
            if (p.clicks() > 1 && !started) return null;                 // no "DOUBLE-DRAG" beside the first press's "DRAG"
            String s = hint(m, CustomWidget.Gesture.DRAG);
            return s != null ? s : super.Hnt(x, y, m);
        }
        // drX.equals: the same place, button and modifiers; only the hints above use it. With a double-click hint, the second press
        // of a double-click differs from the first. Without one they are equal, so a hint of what is behind the widget shows.
        @Override public boolean cfM(drX other) {
            return super.cfM(other) && (!(other instanceof Handler h) || h.p.clicks() == p.clicks() || hint(vpw(), CustomWidget.Gesture.DOUBLE_CLICK) == null); // vpw(): the modifiers asked with
        }

        private boolean ended;   // the widget's drag has had its release or its cancel

        /** The widget's drag, asked for on the first real event of the press. Null when it gave none, or when it has ended. */
        private CustomWidget.Drag drag() {
            if (!started) {
                started = true;
                dragging(true);
                // The other parameters under the press point, after the dragged one (Framework: Interface, if there).
                StatusLink.attach(this, () -> otherStatus(statusName(p.x(), p.y(), axis), p.x(), p.y()));
                try { focus.run(); } catch (Throwable t) { failed("focus", t); }
                try { d = widget.press(p); } catch (Throwable t) { failed("press", t); }
                if (ended) cancelled();   // Bitwig ended the drag while the widget was still answering the press
            }
            return ended ? null : d;
        }

        private void cancelled() {
            try { if (d != null) d.cancel(); } catch (Throwable t) { failed("cancel", t); }
        }

        // As Bitwig's own step-view drag: it wants the moves (jC_), isn't a click-then-follow drag (jS_), and lE_ off.
        @Override public boolean jC_() { return true; }
        @Override public boolean jS_() { return false; }
        @Override public boolean lE_() { return false; }

        // A drag as Bitwig's window sends it, the Grid's own window as well: the press (dJH), the moves (dJM), a dJI for each
        // button let go, and UNj() once at the very end. drX's own cfM(dJI) ends the drag when no button is down any more, so
        // UNj() comes from inside it; without that dJI it is a cancel (Escape, the window losing the focus, the widget gone).
        // The widget gets exactly one of release and cancel.
        @Override public void cfM(dJH e) { // the press; again for another button pressed meanwhile
            super.cfM(e);
            drag();
        }

        @Override public void cfM(dJM e) { // a move
            super.cfM(e);
            if (axis == 0) {
                double dx = Math.abs(((dJF) e).hbP() - p.x()), dy = Math.abs(((dJF) e).Grk() - p.y());
                if (Math.hypot(dx, dy) >= 3) axis = dx > dy ? 1 : 2;
            }
            CustomWidget.Drag w = drag();
            try { if (w != null) w.move(((dJF) e).hbP(), ((dJF) e).Grk()); } catch (Throwable t) { failed("drag", t); }
        }

        @Override public void cfM(dJI e) { // a button let go
            if (!e.eLY().cfM()) {
                CustomWidget.Drag w = drag();
                ended = true;
                try { if (w != null) w.release(((dJF) e).hbP(), ((dJF) e).Grk()); } catch (Throwable t) { failed("release", t); }
            }
            super.cfM(e);
        }

        @Override public void UNj() { // the end, after a release or without one
            super.UNj();
            if (!ended) {
                ended = true;
                cancelled();
            }
            dragging(false);   // also after a release: Bitwig always ends a drag with this
        }
    }

    /** For a view standing in for an item of Bitwig's own: the default action of Bitwig's widget it stands in for ({@link ModuleContext#originalAction()}). */
    void original(java.util.function.BooleanSupplier action) { ctx.original(action); }

    /** How the host opens Bitwig's browser for the widget ({@link ModuleContext#browse}). */
    void browser(java.util.function.Predicate<BrowseTarget> b) { ctx.browser(b); }

    /** How the host opens a window for the widget ({@link ModuleContext#openWindow}). */
    void windows(ModuleContext.WindowOpener w) { ctx.windows(w); }
}
