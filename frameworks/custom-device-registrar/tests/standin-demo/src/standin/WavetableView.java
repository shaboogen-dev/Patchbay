package standin;

import bml.nitro.PanelItem;
import bml.nitro.widget.Canvas;
import bml.nitro.widget.CustomWidget;
import bml.nitro.widget.ModuleContext;
import bml.nitro.widget.WidgetItem;

/**
 * Test-only (never shipped): a view that can stand in for the display of Bitwig's Wavetable module ("replaces" in
 * panel-items.json). It shows the file of the module's current wavetable. A click does what a click on Bitwig's display does
 * (originalAction: the wavetable browser); Shift-click opens a window with the same view, larger.
 */
public final class WavetableView extends CustomWidget {
    /** The kind's factory. */
    public static final class Item extends WidgetItem {
        @Override
        protected CustomWidget widget(PanelItem.Place place) {
            return new WavetableView(false);
        }
    }

    private final boolean inWindow;
    private ModuleContext.Window window;

    WavetableView(boolean inWindow) { this.inWindow = inWindow; }

    @Override
    public void paint(Canvas g) {
        double w = g.width(), h = g.height();
        int accent = ctx.moduleColor(0xFF8090FF);
        g.fillRect(0, 0, w, h, 0xFF202020);
        g.begin().rect(0.5, 0.5, w - 1, h - 1).color(accent).lineWidth(1).stroke();
        java.io.File f = ctx.currentWavetable();
        String name = f != null ? f.getName() : ctx.hasWavetable() ? "(no wavetable file)" : "(not a Wavetable module)";
        g.text(6, 16, "Test stand-in" + (inWindow ? " (window)" : ""), accent);
        g.text(6, 32, name, 0xFFE0E0E0);
        if (!inWindow) g.text(6, h - 6, "Click: browse   Shift-click: window", 0xFF909090);
    }

    @Override
    public String cursor(double x, double y) { return inWindow ? null : "hand"; }

    // The status bar hint: what press() does. Bitwig's own display names its click "Browse".
    @Override
    public String hint(Pointer p, Gesture gesture) {
        if (inWindow || gesture != Gesture.CLICK || (p.modifiers() & ~1) != 0) return null;
        return p.shift() ? "Open in a window" : "Browse";
    }

    @Override
    public Drag press(Pointer p) {
        if (inWindow) return TAKEN;
        if (p.shift()) {
            if (window == null || !window.isOpen())
                window = ctx.openWindow("Test stand-in", new WavetableView(true), 120, 60, () -> window = null);
        } else if (!ctx.originalAction()) {
            ctx.log("standin-demo: no original action");
        }
        return TAKEN;
    }
}
