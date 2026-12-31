package bml.nitro.internal.items;

import java.lang.ref.WeakReference;

import bitwig.obf.aRf; // Bitwig's wavetable panel item (the wavetable_panel_item widget)
import bitwig.obf.foz; // a listener Bitwig calls when a value changes
import bitwig.obf.hSh; // a decimal parameter (the item's table_index)
import bitwig.obf.mUf; // a polyphonic observer: each voice's position (the item's live_table_index)
import bitwig.obf.off; // a document object that resolves a parameter or component by its ID
import bitwig.obf.qnQ; // a panel item's data model
import com.bitwig.flt.document.core.master.device.i2s; // a module's contents
import com.bitwig.ramona.core.oDc; // a document object (its parent: K_())

/**
 * Wavetable displays in a device's panel. Bitwig's wavetable panel item draws the table and highlights the frame being
 * played. It redraws that highlight only when its live_table_index, the Wavetable module's polyphonic observer
 * ({@code WTOBS}), tells it to. A device file can bind the item's data_model and table_index to a module in its patch,
 * but not the observer: the observer only exists once the patch runs, so the file can't name it. Without it the item
 * draws the table and never redraws the highlight.
 *
 * <p>So, when Bitwig builds such an item with a data_model and no observer, this looks for the observer beside the
 * data_model (the module's {@code WTOBS}) and gives it to the item through the item's own setter, before Bitwig builds
 * the display: the display then redraws as in the module's own panel, voice positions included. Nothing else changes:
 * the file is as Bitwig wrote it, and Bitwig without the framework opens it as before.
 *
 * <p>When no observer is found, the item still redraws when its table_index changes: a listener on that parameter
 * repaints the item. The listener holds the item weakly and goes when the item does.
 *
 * <p>Cost: for every wavetable item Bitwig builds, one null check; for one with a data_model and no observer, a path
 * lookup in at most two owners, once per build. Painting is Bitwig's own: the same redraws as in the module's panel
 * (with the observer), or one repaint of the item per table_index change (without it).
 */
public final class WavetableDisplays {
    /** The observer's ID in the Wavetable module's contents. */
    static final String OBSERVER = "WTOBS";

    private WavetableDisplays() {
    }

    /**
     * Called just before Bitwig binds {@code model}, the item's data_model, and builds its display. Never throws.
     */
    public static void beforeBind(final aRf item, final qnQ model) {
        try {
            if (item == null || model == null || item.ifN() != null) return; // ifN(): its observer (live_table_index)
            mUf observer = find(model);
            if (observer != null) {
                item.cfM(observer); // cfM(mUf): set its observer, as Bitwig does for the module's own panel
                PanelItems.trace("wavetable: observer " + OBSERVER + " bound");
                return;
            }
            hSh index = item.Coi(); // Coi(): its table_index
            if (index != null) {
                index.wGc(new Repaint(item, index)); // wGc(foz): listen to the parameter's value
                PanelItems.trace("wavetable: no observer " + OBSERVER + "; repaints on table_index");
            } else {
                PanelItems.trace("wavetable: no observer " + OBSERVER + " and no table_index; left as Bitwig built it");
            }
        } catch (Throwable t) {
            PanelItems.report("wavetable display", t);
        }
    }

    /** The observer beside the data_model: looked up in its owner and at most the owner above, never past a module's contents. */
    static mUf find(qnQ model) {
        int level = 0;
        for (Object o = model instanceof oDc d ? d.K_() : null; o != null && level < PanelItems.MAX_OWNERS;
             o = o instanceof oDc d ? d.K_() : null, level++) {
            if (o instanceof off paths) {
                for (String path : new String[]{OBSERVER, "CONTENTS/" + OBSERVER}) {
                    try {
                        Object found = paths.cfM(path, Object.class); // cfM(String, Class): the object at this path
                        if (found instanceof mUf observer) return observer;
                    } catch (Exception notThere) { // an unknown path, or the observer isn't made yet
                    }
                }
            }
            if (o instanceof i2s) break; // a module's contents: its IDs end here
        }
        return null;
    }

    /** Repaints the item when its table_index changes; removes itself once the item is gone. */
    static final class Repaint implements foz {
        private final WeakReference<aRf> item;
        private final hSh index;

        Repaint(aRf item, hSh index) {
            this.item = new WeakReference<>(item);
            this.index = index;
        }

        @Override
        public void eventOccurred(Object event) {
            aRf it = item.get();
            try {
                if (it == null) {
                    index.eLY(this); // eLY(foz): stop listening
                    return;
                }
                it.jbi(); // jbi(): repaint
            } catch (Throwable t) {
                PanelItems.report("wavetable repaint", t);
            }
        }
    }
}
