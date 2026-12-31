package bml.preferences.internal;

import bitwig.obf.dve; // a widget

/**
 * A control's hint as Bitwig's own hover tooltip: Bitwig shows a widget's tooltip text (its {@code tooltip_text},
 * {@code dvW.z3I}) in a tooltip when the mouse rests on it. The row and every widget in it that has no tooltip of
 * its own get the hint, so it shows wherever the mouse rests on the row. Set once per build of the row; nothing
 * is done at paint time.
 */
final class Hints {
    private static final int DEPTH = 6, WIDGETS = 64; // a row is a few widgets deep; a choice has a button per option

    private Hints() {
    }

    static void apply(dve row, String hint) {
        try {
            set(row, hint, 0, new int[1]);
        } catch (Throwable t) {
            Registry.LOG.log("a hint was not shown", t);
        }
    }

    private static void set(dve widget, String hint, int depth, int[] count) {
        if (widget == null || depth > DEPTH || count[0]++ > WIDGETS) return;
        String own = widget.jv_(); // the widget's tooltip text
        if (own == null || own.isEmpty()) widget.z3I(hint);
        int children = widget.Wby();
        for (int i = 0; i < children; i++) set(widget.n_(i), hint, depth + 1, count);
    }
}
