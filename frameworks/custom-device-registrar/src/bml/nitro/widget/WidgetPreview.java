package bml.nitro.widget;

import java.util.Map;

import bml.nitro.PanelItem;

/**
 * One paint of a kind's widget outside Bitwig's panels ({@link bml.nitro.NitroDevices#preview}): the factory's widget,
 * an offline context, a canvas on the caller's surface. The widget's own code runs here: anything it throws is caught
 * and reported.
 */
public final class WidgetPreview {
    private WidgetPreview() { }

    /** Null when painted, else why not. */
    public static String paint(PanelItem factory, String kind, Map<String, String> settings, ModuleContext.Offline values,
                               Canvas.Surface surface, double width, double height, double unit) {
        if (factory == null) return "panel item kind '" + kind + "' isn't in use";
        if (!(factory instanceof WidgetItem item)) return "panel item kind '" + kind + "' isn't a custom widget (" + factory.getClass().getName() + ")";
        if (values == null || surface == null || !(width > 0) || !(height > 0) || !(unit > 0)) return "nothing to paint on";
        CustomWidget w = null;
        try {
            w = item.previewWidget(kind, settings);
            if (w == null) return "the factory of '" + kind + "' gave no widget";
            w.attach(ModuleContext.offline(values, settings, line -> { }));
            w.paint(Canvas.on(surface, width, height, unit));
            return null;
        } catch (Throwable t) {
            return "'" + kind + "' failed to paint: " + t;
        } finally {
            if (w != null) try { w.detach(); } catch (Throwable ignored) { } // one paint: let go of what attach took
        }
    }
}
