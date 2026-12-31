package bml.pluginpanels.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import bitwig.obf.Xth; // a level meter's values (per channel)
import bitwig.obf.foz; // a listener
import bitwig.obf.tft; // one channel's meter value (RMS and peak, linear)
import bml.nitro.NitroDevices;
import bml.nitro.widget.ViewSource;
import com.bitwig.flt.document.core.master.device.FDA; // a device, as stored (its meters)

/**
 * The Nitro Devices side of custom views ({@link CustomViews}): only reached inside its guards. Views other mods offer
 * through Framework: Nitro Devices' registry ({@code custom_views}), built here on the plug-in's data. This is the only
 * class that names Nitro Devices, and every call is guarded: without the mod that offers the view, the view shows
 * greyed as "missing" and the shell works as before. Read-only: nothing is saved in the project.
 */
final class NitroViews {
    private NitroViews() {
    }

    /** A view as the designer lists it: kind, label, size, levels, roles ({name, hint}). Empty without Nitro Devices. */
    static List<Map<String, Object>> offered() {
        List<Map<String, Object>> out = new ArrayList<>();
        {
            for (NitroDevices.CustomView v : NitroDevices.customViews()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("kind", v.kind());
                m.put("label", v.label());
                m.put("mod", v.mod());
                m.put("width", v.width());
                m.put("height", v.height());
                m.put("levels", v.levels());
                List<Map<String, Object>> roles = new ArrayList<>();
                for (String[] r : v.roles()) {
                    Map<String, Object> role = new LinkedHashMap<>();
                    role.put("name", r[0]);
                    if (!r[1].isEmpty()) role.put("hint", r[1]);
                    if (r.length >= 6 && !r[3].isEmpty()) { // its declared real units
                        if (!r[2].isEmpty()) role.put("unit", r[2]);
                        role.put("min", Double.parseDouble(r[3]));
                        role.put("max", Double.parseDouble(r[4]));
                        role.put("scale", r[5]);
                    }
                    roles.add(role);
                }
                m.put("roles", roles);
                out.add(m);
            }
        }
        return out;
    }

    /** {widget or null, label}; size filled in from the view's own when the item gives none. Throws LinkageError without Nitro Devices. */
    static Object make(String kind, Map<String, Param> roles, Map<String, Layouts.ViewRole> layoutRoles, String background, Object device, Object owner, long[] size) {
        NitroDevices.CustomView view = null;
        for (NitroDevices.CustomView v : NitroDevices.customViews()) if (v.kind().equals(kind)) view = v;
        if (view == null) return null;
        if (size[0] <= 0) size[0] = view.width();
        if (size[1] <= 0) size[1] = view.height();
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("w", Long.toString(size[0]));
        settings.put("h", Long.toString(size[1]));
        // the item's background, a theme colour's name or #rrggbb(aa): a view that fills its box paints it as its own
        // (ModuleContext.interfaceColor reads both forms); the shell still fills behind it, for a view that doesn't
        if (background != null && !background.isBlank()) settings.put("background", background.trim());
        Object widget = NitroDevices.view(kind, settings, new Source(roles, layoutRoles, device, view.levels()), owner);
        return new Object[]{ widget, view.label() };
    }

    /** The plug-in's side of a view: its roles' parameters and the device's meters. */
    private static final class Source implements ViewSource {
        private static final long LOOKUP_NANOS = 500_000_000L; // the input looked up again (the chain changes)

        private final Map<String, Param> roles;
        private final Map<String, Layouts.ViewRole> layoutRoles; // the shell's own real units per role
        private final Map<String, Gesture.Held> held = new java.util.HashMap<>(); // gestures open (begin to end), by role
        private final Object device;
        private final boolean wantsInput, wantsOutput;
        private final foz wake = e -> { }; // listening keeps the engine sending levels
        private final List<Runnable> stops = new ArrayList<>();
        private Xth inMeter, outMeter;
        private tft[] in = new tft[0], out = new tft[0];
        private long lastLookup;

        Source(Map<String, Param> roles, Map<String, Layouts.ViewRole> layoutRoles, Object device, List<String> levels) {
            this.roles = roles;
            this.layoutRoles = layoutRoles == null ? Map.of() : layoutRoles;
            this.device = device;
            this.wantsInput = levels.contains("input");
            this.wantsOutput = levels.contains("output");
        }

        private Param p(String role) {
            return role == null ? null : roles.get(role);
        }

        @Override public boolean has(String role) { return p(role) != null; }

        @Override public double normalized(String role) {
            Param p = p(role);
            return p == null ? Double.NaN : p.normalized();
        }

        @Override public String text(String role) {
            Param p = p(role);
            return p == null ? null : p.display();
        }

        @Override public String parameterName(String role) {
            Param p = p(role);
            return p == null ? null : p.name();
        }

        /** Sets the role's parameter as a controller does: inside the gesture begin opened, else as one gesture of its own. */
        @Override public boolean setNormalized(String role, double value) {
            Param p = p(role);
            if (p == null || !Double.isFinite(value)) return false;
            Gesture.Held g = held.get(role);
            if (g != null) g.set(value);
            else Gesture.setNormalized(p, value);
            return true;
        }

        /** One undo step and one automation touch until end: Bitwig's adjusting gesture on the parameter. */
        @Override public void begin(String role) {
            Param p = p(role);
            if (p == null || held.containsKey(role)) return;
            held.put(role, Gesture.Held.start(p));
        }

        @Override public void end(String role) {
            Gesture.Held g = held.remove(role);
            if (g != null) g.finish();
        }

        /** The parameter's default, as a double-click on a shell knob sets it (ResetToDefault): the plug-in's default, one gesture. */
        @Override public boolean reset(String role) {
            Param p = p(role);
            if (p == null) return false;
            end(role); // a gesture still open on it (a double-click's first press) ends first
            try {
                p.reset();
                return true;
            } catch (Throwable t) {
                Panels.report("reset", "resetting " + p.name() + " failed", t);
                return false;
            }
        }

        /** The shell's own real units for the role, or null: the view's declared ones then (any field left out keeps the declared one). */
        @Override public Units units(String role) {
            Layouts.ViewRole r = role == null ? null : layoutRoles.get(role);
            if (r == null || !r.hasUnits()) return null;
            return new Units(r.min(), r.max(), r.scale().isEmpty() ? null : r.scale(), null);
        }

        @Override public Runnable observe(String role, Runnable changed) {
            Param p = p(role);
            if (p == null) return () -> { };
            foz l = e -> changed.run();
            p.listen(l);
            Runnable stop = () -> p.unlisten(l);
            stops.add(stop);
            return stop;
        }

        @Override public double level(String which, boolean peak) {
            boolean input = "input".equals(which);
            if (input ? !wantsInput : !"output".equals(which) || !wantsOutput) return Double.NaN; // not declared
            long now = System.nanoTime();
            if (now - lastLookup > LOOKUP_NANOS) {
                lastLookup = now;
                lookUp();
            }
            tft[] channels = input ? in : out;
            if ((input ? inMeter : outMeter) == null) return Double.NaN;
            double v = 0;
            for (tft c : channels) v = Math.max(v, peak ? c.IwV() : c.cfM()); // IwV: peak; cfM: RMS (linear)
            return v;
        }

        private void lookUp() {
            if (wantsInput) {
                Xth m = InputLevel.of(device).meter();
                if (m != inMeter) {
                    unlisten(in);
                    inMeter = m;
                    in = listen(m);
                }
            }
            if (wantsOutput) {
                Xth m = null;
                if (device instanceof FDA stored && stored.rLP() != null) m = stored.rLP().ODA(); // its output meter
                if (m != outMeter) {
                    unlisten(out);
                    outMeter = m;
                    out = listen(m);
                }
            }
        }

        private tft[] listen(Xth meter) {
            if (meter == null) return new tft[0];
            List<?> values = meter.FzB(); // left, right, then a combined value
            List<tft> found = new ArrayList<>();
            for (int i = 0; i < Math.min(2, values.size()); i++) if (values.get(i) instanceof tft c) found.add(c);
            for (tft c : found) {
                c.cfM(wake); // RMS listener
                c.Hnt(wake); // peak listener
            }
            return found.toArray(new tft[0]);
        }

        private void unlisten(tft[] channels) {
            for (tft c : channels) {
                c.MRY(wake);
                c.FzB(wake);
            }
        }

        @Override public void close() {
            for (Gesture.Held g : held.values()) g.finish(); // a drag cut short by the view going: the gesture still ends
            held.clear();
            unlisten(in);
            unlisten(out);
            in = out = new tft[0];
            inMeter = outMeter = null;
            for (Runnable r : stops) r.run();
            stops.clear();
        }
    }
}
