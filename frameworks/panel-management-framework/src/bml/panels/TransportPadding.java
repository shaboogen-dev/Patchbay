package bml.panels;

import java.util.List;

import bitwig.obf.aBW; // a window's project view
import bitwig.obf.akM; // a window's display profile settings: whether it is the touch layout
import bitwig.obf.dnF; // padding around a widget
import bitwig.obf.dve; // a widget

/**
 * The transport row's padding when it isn't the window's top row. Bitwig pads the row 1 unit above and
 * 5 below: at the top of the window the title row above it gives the rest. When the bar order puts
 * another row above it (the transport moved down, or at the top below the status bar), the row gets
 * Bitwig's bottom padding above it too, so its spacing is even. With the transport first (Bitwig's
 * place), and in the touch layout (which keeps Bitwig's order), Bitwig's padding is kept. Not part of the API.
 */
final class TransportPadding {
    /** The window whose transport row is being built (Bitwig's UI thread). */
    private static final ThreadLocal<aBW> WINDOW = new ThreadLocal<>();

    private TransportPadding() {
    }

    /** Bitwig starts building a window's transport row. */
    static void building(aBW window) {
        WINDOW.set(window);
    }

    /** Bitwig pads the transport row: left, right, top, bottom (in its units). */
    static dnF rowPadding(dve row, int left, int right, int top, int bottom) {
        aBW window = WINDOW.get();
        WINDOW.remove();
        int above = top;
        try {
            if (window != null && !firstRow(window)) above = Math.max(top, bottom);
        } catch (Throwable failure) {
            Registry.LOG.log("interface: could not check the transport row's place; Bitwig's padding is used", failure);
        }
        return dnF.cfM(row, left, right, above, bottom);
    }

    /** Whether the transport row is the window's top row: Bitwig's order, the transport first, or the touch layout. */
    private static boolean firstRow(aBW window) {
        akM profile = window.Vr();
        if (profile != null && profile.E3()) return true; // the touch layout keeps Bitwig's order (Bars)
        List<String> order = Ui.barOrder(); // the order the window's rows are about to be placed in (Bars)
        return order == null || order.isEmpty() || Interface.HEADER.equals(order.get(0));
    }
}
