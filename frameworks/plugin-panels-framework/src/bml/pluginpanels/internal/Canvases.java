package bml.pluginpanels.internal;

import bitwig.obf.dve; // a widget

/**
 * For other mods: Framework: Shell's canvas, children at fixed positions in a fixed size (layout units; a Grid cell
 * is 4). Designer: Grid's regions place their controls on one. Typed {@code Object}, so that the
 * interface names no Bitwig class, as Framework: Nitro Devices' panel items do: a mod passes Bitwig's widgets and
 * gets one back. These two methods are the whole interface; the rest of the package may change. UI thread.
 */
public final class Canvases {
    private Canvases() {
    }

    /** A canvas (a Bitwig widget) of {@code width} by {@code height} layout units; {@code source} names it in the log. */
    public static Object canvas(long width, long height, String source) {
        return Canvas.create(width, height, source);
    }

    /** Adds {@code widget} (a Bitwig widget) to {@code canvas} at {@code x}, {@code y} (layout units), over the ones added before it; {@code what} names it in the log. */
    public static void put(Object canvas, Object widget, long x, long y, String what) {
        ((Canvas) canvas).place((dve) widget, x, y, what);
    }
}
