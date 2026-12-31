package bml.nitro.widget;

import java.util.ArrayList;
import java.util.List;

import bitwig.obf.eXY; // the scope a module's panel expressions read names from
import com.bitwig.ramona.core.oDc; // a document object (K_(): its parent)

import bml.nitro.PanelItem;

/**
 * A panel item kind whose widget is a {@link CustomWidget}. A mod subclasses it, names the subclass in its
 * {@code panel-items.json} like any other factory, and returns a new widget for each place:
 *
 * <pre>public final class HoldItem extends WidgetItem {
 *     protected CustomWidget widget(PanelItem.Place place) { return new HoldButton(); }
 * }</pre>
 *
 * The marker's settings are the widget's {@link ModuleContext#config()}. The optional settings {@code w} and {@code h}
 * give its preferred size in layout units (a panel cell is 4), default 16 x 12.
 */
public abstract class WidgetItem implements PanelItem {
    /** A new widget for one place, or null to leave the empty group there. */
    protected abstract CustomWidget widget(PanelItem.Place place) throws Exception;

    @Override
    public final Object create(PanelItem.Place place) throws Exception {
        CustomWidget w = widget(place);
        if (w == null) return null;
        java.util.Map<String, String> config = new java.util.LinkedHashMap<>(place.settings());
        List<eXY> scopes = scopes(place.owner());
        place.trace(place.kind() + ": " + w.getClass().getSimpleName() + " with " + scopes.size() + " scope(s)");
        double pw = number(config.get("w"), 16), ph = number(config.get("h"), 12);
        ViewSource source = place.viewSource();
        if (source != null) // a custom view in another host (Plug-in Panels): its roles and levels from the source; size as given
            return PaneHost.create(repaint -> new HostBridge(w, config, source, repaint, place::trace), pw, ph, pw, ph);
        PaneHost host = PaneHost.create(repaint -> new HostBridge(w, config, scopes, repaint, place::trace),
                                        Math.min(8, pw), Math.min(8, ph), pw, ph);
        host.original(place.original());
        return host;
    }

    /**
     * The widget for a preview outside any panel ({@link bml.nitro.NitroDevices#preview}): {@link #widget} with a place
     * that has the kind and settings only (no owner, panel or lookups). Null when the factory gives none.
     */
    final CustomWidget previewWidget(String kind, java.util.Map<String, String> settings) throws Exception {
        java.util.Map<String, String> s = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(settings));
        return widget(new PanelItem.Place() {
            public String kind() { return kind; }
            public java.util.Map<String, String> settings() { return s; }
            public String setting(String key, String fallback) { return s.getOrDefault(key, fallback); }
            public <T> T find(String id, Class<T> type) { return null; }
            public Object owner() { return null; }
            public Object panel() { return null; }
            public void trace(String what) { }
        });
    }

    /** Every scope from the panel's owner up its parents (K_()), nearest first. */
    private static List<eXY> scopes(Object owner) {
        List<eXY> out = new ArrayList<>();
        try { for (oDc o = owner instanceof oDc m ? m : null; o != null; o = o.K_()) if (o instanceof eXY x) out.add(x); }
        catch (Throwable ignored) { }
        return out;
    }

    private static double number(String s, double fallback) {
        try { return s == null ? fallback : Double.parseDouble(s); } catch (NumberFormatException e) { return fallback; }
    }
}
