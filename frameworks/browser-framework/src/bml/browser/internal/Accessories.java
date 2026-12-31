package bml.browser.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import bitwig.obf.Jp; // a browser session
import bitwig.obf.OpO; // Bitwig's "fit the content" size
import bitwig.obf.cCk; // a browser (side or pop-up)
import bitwig.obf.cEz; // the pop-up browser
import bitwig.obf.cFV; // the side browser
import bitwig.obf.cFt; // a browser's search field widget (holds the text field ecz)
import bitwig.obf.dAa; // a push button
import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dnF; // a padded widget
import bitwig.obf.dve; // a widget
import bitwig.obf.dyC; // a container's child
import bitwig.obf.ecz; // a text field (the search field's)
import bitwig.obf.ejt; // a colour, as a widget takes it
import bitwig.obf.ekE; // a widget style
import bml.actions.ModIcons;
import bml.browser.Scope;
import bml.browser.SearchAccessory;
import bml.browser.SearchField;

/**
 * Search-field accessories ({@code Browser.searchAccessory}). Every browser (the side browser
 * {@code cFV} and the pop-up {@code cEz}, both {@code cCk}) makes its search field in its shared
 * setup, {@code cCk.cfM(pHd, Jp)}, with {@code cFt.cfM(wz)}; the field widget {@code cFt} then sets
 * Bitwig's text field {@code ecz} as its content. While a browser makes its field, that content
 * becomes a row: the text field, taking the width, then each accessory. The accessories are inside
 * the field widget, so they go wherever the side browser, the pop-up or a view's search-row slot
 * places the field, and Bitwig's own binding that hides the field (the file browser source) hides
 * them too. Other {@code cFt} fields (outside the browsers) are untouched. With no accessory
 * declared, nothing changes.
 *
 * <p>A factory that throws or returns something that isn't a widget, or a widget already in a
 * container, adds nothing to that field (logged).
 */
final class Accessories {
    /**
     * The space after the last accessory, in Bitwig's layout units: with the icon's own 1-unit edge,
     * the last icon ends as far from the field's right edge as the side browser's magnifier starts
     * from its left edge (measured at 1.5x: 8 px).
     */
    private static final int END_GAP = 5;
    /** The space before each widget beside the pop-up browser's field. */
    private static final int BESIDE_GAP = 4;

    /** One declared accessory. */
    private record Declared(String modId, String id, SearchAccessory factory, boolean beside) {
        String key() {
            return modId + "/" + id;
        }
    }

    private static final List<Declared> DECLARED = new ArrayList<>();
    /** The browser whose setup is running on this thread (from its entry to its field). */
    private static final ThreadLocal<cCk> SETTING_UP = new ThreadLocal<>();
    /** The browser whose field is being made on this thread. */
    private static final ThreadLocal<cCk> MAKING_FIELD = new ThreadLocal<>();
    /** Each browser's fields' dispose actions (held weakly by browser). */
    private static final Map<cCk, List<Runnable>> DISPOSERS = Collections.synchronizedMap(new WeakHashMap<>());
    /** What stands beside a pop-up browser's field, until the browser places the field. */
    private static final Map<cFt, List<dve>> BESIDE = Collections.synchronizedMap(new WeakHashMap<>());
    /** Browsers already disposed (held weakly). */
    private static final Map<cCk, Boolean> DISPOSED = Collections.synchronizedMap(new WeakHashMap<>());

    private Accessories() {
    }

    static synchronized void declare(String modId, String id, SearchAccessory factory, boolean beside) {
        if (id == null || id.isBlank() || factory == null) {
            State.LOG.log("search accessory " + modId + "/" + id + ": no ID or no factory; skipped");
            return;
        }
        for (Declared d : DECLARED) {
            if (d.modId.equals(modId) && d.id.equals(id)) {
                State.LOG.log("search accessory " + d.key() + " declared twice; the first is kept");
                return;
            }
        }
        DECLARED.add(new Declared(modId, id, factory, beside));
        State.LOG.log("search accessory " + modId + "/" + id + " declared");
    }

    private static synchronized List<Declared> declared() {
        return List.copyOf(DECLARED);
    }

    /** A browser starts its shared setup, where it makes its search field. */
    static void setupStarts(cCk browser) {
        SETTING_UP.set(browser);
    }

    /** The browser in its setup on this thread makes its field: {@code make} runs with it noted. */
    static cFt makeField(java.util.function.Supplier<cFt> make) {
        cCk browser = SETTING_UP.get();
        SETTING_UP.remove();
        MAKING_FIELD.set(browser);
        try {
            return make.get();
        } finally {
            MAKING_FIELD.remove();
        }
    }

    /**
     * What a field widget sets as its content: Bitwig's text field, or, for a browser's field with
     * accessories declared, a row with the text field and the accessories.
     */
    static dyC content(cFt field, dyC textField) {
        cCk browser = MAKING_FIELD.get();
        if (browser == null || !(textField instanceof dve text)) return textField;
        try {
            State.get(); // the providers have declared
        } catch (Throwable t) {
            State.LOG.log("loading the browser providers failed; the search field is Bitwig's", t);
            return textField;
        }
        List<Declared> all = declared();
        if (all.isEmpty()) return textField;
        List<dve> built = new ArrayList<>();
        for (Declared d : all) {
            FieldImpl handle = new FieldImpl(d, browser, field);
            Object widget;
            try {
                widget = d.factory.create(handle);
            } catch (Throwable t) {
                State.LOG.log("search accessory " + d.key() + " failed; left out of this field", t);
                continue;
            }
            if (widget == null) continue;
            if (!(widget instanceof dve w)) {
                State.LOG.log("search accessory " + d.key() + " returned " + widget.getClass().getName() + ", not a widget; left out");
                continue;
            }
            if (w.RbC() != null) {
                State.LOG.log("search accessory " + d.key() + " returned a widget already in a container; left out");
                continue;
            }
            if (d.beside && browser instanceof cEz) BESIDE.computeIfAbsent(field, f -> new ArrayList<>()).add(w);
            else built.add(w);
        }
        if (built.isEmpty()) return textField;
        try {
            dWb row = dWb.cfM(0, new dve[0]); // a row, as the pop-up's search row
            row.UNj(0.5f); // centred across the row, as the field's own buttons
            row.cfM(text, 1f); // the text field takes the width
            for (dve w : built) row.HL(w);
            return (dyC) dnF.cfM(row, 0, END_GAP, 0, 0);
        } catch (Throwable t) {
            State.LOG.log("placing the search accessories failed; the search field is Bitwig's", t);
            try {
                dve parent = text.RbC();
                if (parent != null) parent.MJ(text); // out of the row again
            } catch (Throwable u) {
                State.LOG.log("taking the search field out of its row failed", u);
            }
            return textField;
        }
    }

    /** The pop-up browser places its search field in its row: then what stands beside it. */
    static void placeInPopup(dWb row, dve field, float share) {
        row.cfM(field, share);
        List<dve> beside = field instanceof cFt f ? BESIDE.remove(f) : null;
        if (beside == null) return;
        try {
            row.UNj(0.5f); // centred across the row
            for (dve w : beside) row.HL(dnF.cfM(w, BESIDE_GAP, 0, 0, 0));
        } catch (Throwable t) {
            State.LOG.log("placing the widgets beside the search field failed", t);
        }
    }

    /** A browser is disposed: its fields' dispose actions run. */
    static void disposed(cCk browser) {
        DISPOSED.put(browser, Boolean.TRUE);
        List<Runnable> actions = DISPOSERS.remove(browser);
        if (actions == null) return;
        for (Runnable action : actions) {
            try {
                action.run();
            } catch (Throwable t) {
                State.LOG.log("a search accessory's dispose action failed", t);
            }
        }
    }

    static Scope scopeOf(Object browser) {
        return browser instanceof cFV ? Scope.SIDE : browser instanceof cEz ? Scope.POPUP : null;
    }

    /** What an accessory's factory gets. */
    private static final class FieldImpl implements SearchField {
        final Declared declared;
        final WeakReference<cCk> browser;
        final WeakReference<cFt> field;
        final Scope scope;

        FieldImpl(Declared declared, cCk browser, cFt field) {
            this.declared = declared;
            this.browser = new WeakReference<>(browser);
            this.field = new WeakReference<>(field);
            this.scope = scopeOf(browser);
        }

        @Override
        public Scope scope() {
            return scope;
        }

        @Override
        public Object browser() {
            return browser.get();
        }

        @Override
        public Object session() {
            cCk b = browser.get();
            if (b == null) return null;
            try {
                Jp session = b.EUG(); // the browser's session
                return session;
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public Object field() {
            return field.get();
        }

        @Override
        public boolean live() {
            cCk b = browser.get();
            return b != null && !DISPOSED.containsKey(b);
        }

        @Override
        public void onDispose(Runnable action) {
            if (action == null) return;
            cCk b = browser.get();
            if (b == null || DISPOSED.containsKey(b)) {
                try {
                    action.run();
                } catch (Throwable t) {
                    State.LOG.log("search accessory " + declared.key() + ": a dispose action failed", t);
                }
                return;
            }
            DISPOSERS.computeIfAbsent(b, k -> Collections.synchronizedList(new ArrayList<>())).add(action);
        }

        @Override
        public Object textButton(String text, String tooltip, Runnable onClick) {
            try {
                dAa button = dAa.wGc((Runnable) () -> clicked(onClick)); // as the pop-up browser makes its OK button
                button.IwV(text);
                if (tooltip != null && !tooltip.isEmpty()) button.z3I(tooltip);
                return button;
            } catch (Throwable t) {
                State.LOG.log("search accessory " + declared.key() + ": building its button failed", t);
                return null;
            }
        }

        @Override
        public Object onlyFor(String fileKind, Object widget) {
            if (widget instanceof dve w && session() instanceof Jp session) KindWidgets.add(session, fileKind, w);
            return widget;
        }

        private void clicked(Runnable onClick) {
            try {
                if (onClick != null) onClick.run();
            } catch (Throwable t) {
                State.LOG.log("search accessory " + declared.key() + ": its button failed", t);
            }
        }

        @Override
        public Object iconButton(String iconResource, String tooltip, Runnable onClick) {
            try {
                String icon = ModIcons.name(declared.modId, iconResource); // Bitwig's icon or the mod's own SVG
                if (icon == null) {
                    State.LOG.log("search accessory " + declared.key() + ": resource " + iconResource
                            + " can't be an icon; no button");
                    return null;
                }
                dAa button = dAa.mtS();
                button.TMF(icon); // the icon, by the name Bitwig loads it by
                // The clear button's style, looked up as the text field looks it up for its own buttons
                // (ecz.nY_: this.jl_().ZCF().cfM("Icon button")): from the text field's styles, so the
                // button is drawn as the clear button is, with no frame.
                cFt f = field.get();
                ecz text = f == null ? null : f.ifN(); // Bitwig's text field
                dve styles = text != null ? text : button;
                button.cfM((ekE) styles.jl_().ZCF().cfM("Icon button")); // the style setter dAa.cfM(ekE), as ecz calls it (cfM(egS) is another method)
                // The magnifier's icon colour, looked up as the text field looks it up for its search
                // button (ecz.nY_: Grk.cfM(this.jl_().BAa().x3t())): the theme's "Medium Light Text".
                // Without it the icon takes the style's own colour, which isn't the magnifier's.
                button.cfM((ejt) styles.jl_().BAa().x3t());
                button.a_(OpO.cfM()); // sized to its icon, as the field's clear button
                button.MRY(OpO.cfM());
                button.E3(0.5f);
                if (tooltip != null && !tooltip.isEmpty()) button.z3I(tooltip); // Bitwig's hover tooltip
                if (onClick != null) button.Hnt(() -> clicked(onClick));
                return button;
            } catch (Throwable t) {
                State.LOG.log("search accessory " + declared.key() + ": building its button failed", t);
                return null;
            }
        }
    }
}
