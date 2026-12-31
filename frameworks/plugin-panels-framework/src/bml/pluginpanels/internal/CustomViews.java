package bml.pluginpanels.internal;

import java.util.List;
import java.util.Map;

import bitwig.obf.dve; // a widget

/**
 * Custom views (a {@code "view"} item): views other mods offer through Framework: Nitro Devices' registry
 * ({@code custom_views}), built on the plug-in's data. Everything that names Nitro Devices is in {@link NitroViews},
 * reached only here inside a guard, so when the mod that offers the view is off (or the view can't be built) it shows
 * greyed as "missing" and the shell works as before. Read-only: nothing is saved in the project.
 */
final class CustomViews {
    private CustomViews() {
    }

    static final long DEFAULT_WIDTH = 120, DEFAULT_HEIGHT = 60;

    /** The views offered, as the designer lists them (kind, label, mod, width, height, levels, roles); empty without Nitro Devices. */
    static List<Map<String, Object>> offered() {
        try {
            return NitroViews.offered();
        } catch (Throwable t) { // no Nitro Devices (a LinkageError), or it failed
            return List.of();
        }
    }

    /** The view's widget, or the "missing" box. Never throws. */
    static dve build(Layouts.Item item, Map<String, Param> roles, Object device, Object owner) {
        String kind = item.ref();
        long[] size = { item.width(), item.height() };
        String label = kind;
        try {
            Object made = NitroViews.make(kind, roles, item.roles(), item.background(), device, owner, size);
            if (made instanceof Object[] r) {
                label = (String) r[1];
                if (r[0] instanceof dve widget) {
                    widget.a_(new bitwig.obf.Sxr(size[0]));  // fixed width
                    widget.MRY(new bitwig.obf.Sxr(size[1])); // fixed height
                    return widget;
                }
            }
            Panels.report("view-missing:" + kind, "custom view '" + kind + "' isn't offered by an enabled mod; shown as missing", null);
        } catch (Throwable t) {
            Panels.report("view-failed:" + kind, "custom view '" + kind + "' couldn't be built (is Nitro Devices on?); shown as missing", t);
        }
        return MissingView.create(label, size[0] > 0 ? size[0] : DEFAULT_WIDTH, size[1] > 0 ? size[1] : DEFAULT_HEIGHT);
    }
}
