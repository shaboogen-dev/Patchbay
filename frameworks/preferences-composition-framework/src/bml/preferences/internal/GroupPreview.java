package bml.preferences.internal;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dve; // a widget
import bitwig.obf.ruA; // a widget's content sizes
import bitwig.obf.svm; // a widget's size policy
import com.bitwig.base.geom.IBe; // an axis
import bml.preferences.Section;
import bml.preferences.internal.Controls.Control;

/**
 * A section's preview ({@code Preferences.preview}): one widget at the right end of the section's rows, as
 * tall as they are and as wide as it asks. The rows sit in a column of their own and stretch from their usual
 * place to the preview, as Bitwig's rows stretch to the page's right edge, so the preview ends on that same
 * edge. Asked for again whenever one of the section's values changes. Greyed out (Bitwig's disabled state, on
 * it and every widget in it) while none of the section's controls can be changed.
 */
final class GroupPreview implements Refresh.Live {
    private static final Map<String, GroupPreview> BY_SECTION = new ConcurrentHashMap<>();
    /** The gap between the rows and the preview, in Bitwig's layout units. */
    static final int GAP = 12;

    private final String who;
    private final Supplier<?> make;
    private boolean failed;
    /** This build's place for the preview, and the rows it stands beside. */
    private dWb slot;
    private dve rows;
    /** The preview shown now, which sets the slot's width. */
    private dve shown;
    /** This build's controls in the section, which decide whether the preview is greyed out. */
    private List<Control> controls = List.of();
    private boolean registered;

    private GroupPreview(String who, Supplier<?> make) {
        this.who = who;
        this.make = make;
    }

    static void declare(String modId, Section section, Supplier<?> make) {
        GroupPreview before = BY_SECTION.put(section.id(), new GroupPreview(modId + "/" + section.id(), make));
        if (before != null) Registry.LOG.log("the preview of " + section + " was declared again; the last one is used");
    }

    static GroupPreview of(Section section) {
        return section == null ? null : BY_SECTION.get(section.id());
    }

    /** One of the section's values changed: its preview again, if it has one and is shown. */
    static void changed(Section section) {
        GroupPreview p = of(section);
        if (p != null) p.show();
    }

    /**
     * The section's rows (a column already holding them) with the preview at their right: the rows take the
     * width the page gives the section, less the preview's, as Bitwig's rows stretch to the page's edge.
     */
    dve beside(dWb rowsColumn, List<Control> sectionControls) {
        rows = rowsColumn;
        controls = List.copyOf(sectionControls);
        if (!registered) {
            registered = true;
            Refresh.register(this); // greyed out or not again at each Settings refresh
        }
        slot = dWb.cfM(0, new dve[0]);
        slot.a_(new Fixed(() -> width(shown))); // exactly the preview's width: the rows take the rest
        show();
        return dWb.cfM(GAP, new dve[] {rowsColumn, slot});
    }

    /** A new preview in this build's place; one that fails is left out (logged once). */
    void show() {
        dWb place = slot;
        dve beside = rows;
        if (place == null) return;
        Object made = null;
        try {
            made = make.get();
            if (made != null && !(made instanceof dve)) throw new IllegalArgumentException("not a Bitwig widget: " + made.getClass().getName());
            if (made instanceof dve widget) widget.MRY(new Fixed(() -> height(beside))); // as tall as the rows
        } catch (Throwable t) {
            made = null;
            if (!failed) Registry.LOG.log("the preview of " + who + " is left out", t);
            failed = true;
        }
        try {
            place.PMs(); // the preview before
            shown = made instanceof dve widget ? widget : null;
            if (shown != null) place.HL(shown);
            rebuild();
        } catch (Throwable t) {
            if (!failed) Registry.LOG.log("the preview of " + who + " could not be shown", t);
            failed = true;
        }
    }

    /** Greys the preview out, as Bitwig's disabled widgets, while none of the section's controls is enabled. */
    @Override
    public void rebuild() {
        dve preview = shown;
        if (preview == null) return;
        boolean on = controls.isEmpty();
        boolean any = false;
        for (Control c : controls) {
            if (!c.changes()) continue; // a divider
            any = true;
            on |= c.enabled();
        }
        if (!any) on = true;
        try {
            enable(preview, on, 0);
        } catch (Throwable t) {
            if (!failed) Registry.LOG.log("the preview of " + who + " could not be greyed out", t);
            failed = true;
        }
    }

    /** Sets the enabled property of a widget and the widgets inside it (a few levels; a preview is small). */
    private static void enable(dve widget, boolean on, int depth) {
        if (widget == null || depth > 8) return;
        if (widget.jn_() != on) widget.nOs().setBoolValue(on); // the widget's enabled property
        int count = widget.Wby();
        for (int i = 0; i < count; i++) enable(widget.n_(i), on, depth + 1);
    }

    private static long width(dve w) {
        try {
            return w == null ? 0 : w.lYc(IBe.cfM); // its preferred width
        } catch (Throwable t) {
            return 0;
        }
    }

    private static long height(dve w) {
        try {
            return w == null ? 0 : w.lYc(IBe.MRY); // its preferred height
        } catch (Throwable t) {
            return 0;
        }
    }

    /** A size worked out at layout time: the minimum, preferred and maximum alike. */
    private record Fixed(LongSupplier size) implements svm {
        @Override
        public long MRY(ruA content) {
            return size.getAsLong();
        }

        @Override
        public long cfM(ruA content) {
            return size.getAsLong();
        }

        @Override
        public long Hnt(ruA content) {
            return size.getAsLong();
        }
    }
}
