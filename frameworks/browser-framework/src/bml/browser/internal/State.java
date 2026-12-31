package bml.browser.internal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import bml.api.Bml;
import bml.api.Settings;
import bml.browser.Feature;
import bml.browser.Features;
import bml.browser.Scope;

/**
 * The features: each feature's default, the mods' holds over it ({@code Browser.hide}: in memory
 * only, a feature is off while any loaded mod holds it), and the active view's claims on top
 * ({@link Views}). The framework's own part options ({@link Parts}) hold features off as a mod
 * does. No feature value is stored: the framework's settings keep the chosen view, the results
 * slot's launch marker and the part options.
 */
public final class State implements Features {
    static final String FRAMEWORK = "browser-framework";
    static final Bml.Mod LOG = Bml.mod(FRAMEWORK);
    private static final Settings STORE = LOG.settings();

    static final State INSTANCE = new State();

    private final List<Runnable> listeners = new ArrayList<>();
    /** For each feature key ({@link #key}), the mods holding it off. Never stored. */
    private final Map<String, Set<String>> holds = new HashMap<>();
    /** Filtering in effect at the last change, to clear the filters when it turns off. */
    private Boolean filtering;

    private State() {
    }

    /** The features, after every provider has declared (so views and a mod's changes are in place). */
    public static State get() {
        Registry.load();
        if (INSTANCE.filtering == null) INSTANCE.filtering = INSTANCE.get(Feature.FILTERING, Scope.SIDE);
        return INSTANCE;
    }

    /** {@link bml.browser.ViewSearch#focus}: the declared search field of the view shown in a side browser. */
    public static boolean focusViewSearch(Object sideBrowser) {
        return Contents.focusSearch(sideBrowser);
    }

    @Override
    public boolean get(Feature feature, Scope scope) {
        if (feature.perBrowser() && scope == Scope.BOTH) {
            return effective(feature, Scope.SIDE) && effective(feature, Scope.POPUP);
        }
        return effective(feature, feature.perBrowser() ? scope : Scope.SIDE);
    }

    @Override
    public String controlledBy(Feature feature, Scope scope) {
        for (Scope browser : browsers(feature, scope)) {
            String claimant = Views.claimant(feature, browser);
            if (claimant != null) return claimant;
        }
        return null;
    }

    @Override
    public void onChange(Runnable listener) {
        if (listener != null) listeners.add(listener);
    }

    /** The value in one browser: the active view's claim, else off while a mod holds it, else the default. */
    private boolean effective(Feature feature, Scope browser) {
        Boolean claim = Views.claim(feature, browser);
        if (claim != null) return claim;
        if (held(key(feature, browser))) return false;
        return feature.defaultOn();
    }

    private boolean held(String key) {
        synchronized (holds) {
            Set<String> mods = holds.get(key);
            return mods != null && !mods.isEmpty();
        }
    }

    /** {@code Browser.hide}: a mod holds a feature off, or lets it go. Applies at once when anything changed. */
    void hide(String modId, Feature feature, Scope scope, boolean hidden) {
        if (feature == null || scope == null) return;
        boolean changedAny = false;
        synchronized (holds) {
            for (Scope browser : browsers(feature, scope)) {
                String key = key(feature, browser);
                Set<String> mods = holds.computeIfAbsent(key, k -> new LinkedHashSet<>());
                changedAny |= hidden ? mods.add(modId) : mods.remove(modId);
            }
        }
        if (!changedAny) return;
        LOG.log("mod " + modId + (hidden ? " hides " : " no longer hides ") + feature.id() + " (" + scope + ")");
        changed();
    }

    /** {@code Browser.hides}: true while the mod holds the feature off in every browser the scope names. */
    boolean hides(String modId, Feature feature, Scope scope) {
        if (feature == null || scope == null) return false;
        synchronized (holds) {
            for (Scope browser : browsers(feature, scope)) {
                Set<String> mods = holds.get(key(feature, browser));
                if (mods == null || !mods.contains(modId)) return false;
            }
        }
        return true;
    }

    /** The single browsers a scope names for this feature. */
    private static List<Scope> browsers(Feature feature, Scope scope) {
        if (!feature.perBrowser()) return List.of(Scope.SIDE);
        return scope == Scope.BOTH ? List.of(Scope.SIDE, Scope.POPUP) : List.of(scope);
    }

    private static String key(Feature feature, Scope browser) {
        if (!feature.perBrowser()) return feature.id();
        return feature.id() + "." + (browser == Scope.POPUP ? "popup" : "side");
    }

    /**
     * Removes what earlier versions stored and this one no longer reads: each feature's value (the
     * plain switches of 0.2 and earlier, set through the removed {@code Features.set}) and the old
     * settings format marker. Runs once every provider has declared, so a mod that takes the old
     * values over ({@link Parts}) has read them first. Nothing happens once they are gone.
     */
    static void removeOldValues() {
        List<String> keys = new ArrayList<>();
        for (Feature feature : Feature.values()) {
            keys.add(key(feature, Scope.SIDE));
            if (feature.perBrowser()) keys.add(key(feature, Scope.POPUP));
        }
        keys.add("format");
        int removed = 0;
        for (String key : keys) {
            if (STORE.get(key, null) == null) continue;
            STORE.remove(key);
            removed++;
        }
        if (removed > 0) LOG.log("removed " + removed + " value(s) that earlier versions stored (the old plain switches)");
    }

    /** The framework's settings: the chosen view, the launch marker and the parts' options ({@link Parts}). */
    static Settings store() {
        return STORE;
    }

    static String readString(String key) {
        return STORE.get(key, "");
    }

    static void writeString(String key, String value) {
        STORE.put(key, value);
    }

    /** As {@link #writeString}, on disk before this returns: for a marker that must outlive a crash in the next step. */
    static void writeStringNow(String key, String value) {
        STORE.put(key, value);
        STORE.flush();
    }

    /** A value in effect may have changed (the user's, or the active view's): apply it everywhere. */
    void changed() {
        boolean now = get(Feature.FILTERING, Scope.SIDE);
        if (Boolean.TRUE.equals(filtering) && !now) {
            try {
                SideBrowsers.clearFilters();
            } catch (Throwable t) {
                LOG.log("clearing the filters failed", t);
            }
        }
        filtering = now;
        SideBrowsers.applyAll();
        for (Runnable listener : List.copyOf(listeners)) {
            try {
                listener.run();
            } catch (Throwable t) {
                LOG.log("a feature listener failed", t);
            }
        }
    }
}
