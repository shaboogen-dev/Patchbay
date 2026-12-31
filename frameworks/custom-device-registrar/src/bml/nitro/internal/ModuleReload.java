package bml.nitro.internal;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import bitwig.obf.deH; // an int field of a document class (lYc(obj) / cfM(obj, v))
import bitwig.obf.deN; // a field of a document class
import bitwig.obf.dep; // a boolean field
import bitwig.obf.dey; // a double field
import bitwig.obf.dfa; // a number field with a range (Hnt(): min, FzB(): max)
import bitwig.obf.gDs; // a number value type: wGc() min, qoU() max
import bitwig.obf.v3U; // a value atom: a parameter as the UI sees it (bS_(): its value type)
import bitwig.obf.RlL; // a panel item
import com.bitwig.base.async.oRV; // an async callback (cfM(result); cfM(Exception) on failure)
import com.bitwig.flt.device.Jkg; // a module type reference (Hnt(): its UUID)
import com.bitwig.flt.device.MVg; // a device or module type
import com.bitwig.flt.document.core.iface.NN; // a named document object (ay_(): its name)
import com.bitwig.flt.document.core.master.device.IcG; // a Grid patch
import com.bitwig.flt.document.core.master.device.hpW; // a module's contents (SQN(): its named children; cfM(name): one)
import com.bitwig.flt.document.core.master.device.rSf; // a module in a Grid patch
import com.bitwig.ramona.core.oDc; // a document object (nh_(): its class)

/**
 * Hot reload, part 1: when a refresh finds a changed {@code .bwmodule}, every inserted instance of it is swapped for the
 * new file in its place, as a Grid slot's swap menu does: Bitwig loads the file and replaces the module, moving the
 * cables by port name, as one undoable edit. Only while hot reload is on in Settings ({@link HotReload}).
 *
 * <p>Two things differ from a plain swap, both only while a reload runs ({@link #FORCE}): Bitwig treats a replacement
 * of the same type as a preset load into the old module (old panels and code kept), so {@link #sameType} says the types
 * differ; and {@link #keepValues} copies the old module's values into the new one first, so knobs, menus and switches
 * keep their settings.
 */
public final class ModuleReload {
    private ModuleReload() {
    }

    /**
     * Grid patches seen; weak, so closed projects go away. Filled whether hot reload is on or off, so turning it on in a
     * session finds the Grids already on screen.
     */
    private static final Set<IcG> PATCHES = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));

    /** Module types being reloaded, until when (ms): the swap loads the file asynchronously. */
    private static final Map<UUID, Long> FORCE = new ConcurrentHashMap<>();
    private static final long FORCE_MILLIS = 15_000;

    /** The panel last found in a Grid (GUI thread only): its other items need no second look. */
    private static java.lang.ref.WeakReference<Object> lastPanel = new java.lang.ref.WeakReference<>(null);

    /**
     * Bitwig builds an item of a panel: the Grid patch the panel is in, if any, is noted, whether hot reload is on or
     * not. Every module on screen builds its panel, so the patches a user works in are known. Once a panel is found in a
     * Grid, the rest of its items cost one comparison; other panels look up their few parents per item. Never throws.
     */
    static void panelBuilt(RlL item) {
        try {
            Object panel = item.iCS(); // iCS(): the item's panel
            if (panel == null || panel == lastPanel.get()) return;
            Object o = item.iCS().K_(); // K_(): the panel's owner
            for (int level = 0; o instanceof oDc d && level < 8; level++, o = d.K_()) { // K_(): the parent
                if (o instanceof IcG patch) {
                    PATCHES.add(patch);
                    lastPanel = new java.lang.ref.WeakReference<>(panel);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** A reload's replace: the old module's values go into the new one first, inside the replace's undo step. */
    static void replacing(rSf from, rSf to) {
        try {
            if (from == null || to == null || !forced(from.Pgx().Hnt())) return; // Pgx(): its type; Hnt(): the UUID
            keepValues(from, to);
            OwnModulations.takeOver(from, to);
        } catch (Throwable t) {
            RegistrarConfig.report("hot reload: keeping values", t);
        }
    }

    /** During a reload, a replacement of the same type is a real replacement, not a preset load. */
    static boolean sameType(Jkg a, MVg b) {
        boolean same = a.cfM(b);
        try {
            if (same && forced(a.Hnt())) return false;
        } catch (Throwable ignored) {
        }
        return same;
    }

    private static boolean forced(UUID type) {
        Long until = type == null ? null : FORCE.get(type);
        if (until == null) return false;
        if (System.currentTimeMillis() > until) {
            FORCE.remove(type);
            return false;
        }
        return true;
    }

    /**
     * On Bitwig's UI thread, after a refresh dropped the files' cached documents: swaps every inserted module of these
     * types for its file. Returns how many instances it swapped.
     */
    static int reload(Map<UUID, File> changed) {
        if (changed.isEmpty() || !HotReload.enabled()) return 0;
        List<IcG> patches;
        synchronized (PATCHES) {
            patches = new ArrayList<>(PATCHES);
        }
        int swapped = 0, failed = 0, gone = 0, looked = 0;
        for (IcG patch : patches) {
            for (rSf module : modules(patch)) {
                UUID type;
                try {
                    type = module.Pgx().Hnt();
                } catch (Throwable t) {
                    continue;
                }
                File file = changed.get(type);
                looked++;
                if (file == null) continue;
                try {
                    if (module.sut() != patch) continue; // sut(): its patch now (moved or removed)
                    if (!alive(module)) { // a module gone from its document, kept by the undo history
                        gone++;
                        continue;
                    }
                    String name = file.getName();
                    FORCE.put(type, System.currentTimeMillis() + FORCE_MILLIS);
                    patch.cfM(module, file.getAbsolutePath(), new oRV() { // load the file and swap it in
                        @Override
                        public void cfM(Object result) {
                            RegistrarConfig.MOD.log("hot reload: swapped " + name);
                        }

                        @Override
                        public void cfM(Exception e) {
                            RegistrarConfig.MOD.log("hot reload: " + name + " failed: " + e);
                        }
                    });
                    swapped++;
                } catch (Throwable t) {
                    failed++;
                    RegistrarConfig.report("hot reload of " + file.getName(), t);
                }
            }
        }
        RegistrarConfig.MOD.log("hot reload: " + changed.size() + " module file(s) changed, " + swapped + " instance(s) swapped"
            + (failed > 0 ? ", " + failed + " failed" : "") + (gone > 0 ? ", " + gone + " gone, left alone" : "") + " (" + patches.size() + " Grid patches known, " + looked + " modules in them)");
        return swapped;
    }

    /** A patch's modules, each once. */
    private static List<rSf> modules(IcG patch) {
        Map<rSf, Boolean> seen = new IdentityHashMap<>();
        List<rSf> out = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            List<?> list;
            try {
                list = k == 0 ? patch.Grk() : k == 1 ? patch.cQ_() : patch.QOl();
            } catch (Throwable t) {
                continue;
            }
            if (list == null) continue;
            for (Object o : list) if (o instanceof rSf m && seen.put(m, Boolean.TRUE) == null) out.add(m);
        }
        return out;
    }

    /**
     * Whether a module can still be read. A patch may hold one that is gone from its document: replacing it crashed
     * Bitwig's UI thread (seen 1 Dec 2026), so such a module is never handed to Bitwig.
     */
    private static boolean alive(rSf module) {
        try {
            for (Object ignored : module.QOl().SQN()) { // QOl(): its contents; SQN(): its named children
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Copies every value the new module also has (same name, same kind) from the old one. A value whose kind changed,
     * or that the new module doesn't have, keeps the file's default; the log names them.
     */
    static void keepValues(rSf from, rSf to) {
        int copied = 0;
        List<String> lost = new ArrayList<>();
        hpW a = from.QOl(), b = to.QOl();
        for (Object child : a.SQN()) {
            if (!(child instanceof NN named) || !(child instanceof oDc src)) continue;
            deN fs = valueField(src);
            if (fs == null) continue;
            Object target = b.cfM(named.ay_());
            if (!(target instanceof oDc dst)) {
                lost.add(named.ay_() + " (not in the new module)");
                continue;
            }
            deN fd = valueField(dst);
            try {
                // A number is kept only if finite, and clamped to the new module's range: a range narrowed in the file
                // must not leave the old value out of it (a level or a count the new code doesn't expect).
                if (fs instanceof dey x && fd instanceof dey y) {
                    double v = clamp(dst, fd, x.lYc(src));
                    if (Double.isNaN(v)) { lost.add(named.ay_() + " (not a finite number)"); continue; }
                    y.cfM(dst, v);
                }
                else if (fs instanceof dep x && fd instanceof dep y) y.cfM(dst, x.lYc(src));
                else if (fs instanceof deH x && fd instanceof deH y) y.cfM(dst, (int) Math.round(clamp(dst, fd, x.lYc(src))));
                else {
                    lost.add(named.ay_() + " (other kind)");
                    continue;
                }
                copied++;
            } catch (Throwable t) {
                lost.add(named.ay_() + " (" + t + ")");
            }
        }
        RegistrarConfig.MOD.log("hot reload: values kept " + copied + (lost.isEmpty() ? "" : ", not kept: " + String.join(", ", lost)));
    }

    /** A value clamped to the parameter's range, if it has one; NaN if the value isn't finite. */
    private static double clamp(oDc o, deN field, double v) {
        if (!Double.isFinite(v)) return Double.NaN;
        double[] r = range(o, field);
        return r == null ? v : Math.max(r[0], Math.min(r[1], v));
    }

    /** The parameter's range, as the widget layer reads it: its min / max fields, its value type, or its field's bounds. */
    private static double[] range(oDc o, deN field) {
        try {
            deN a = o.nh_().cfM("min"), b = o.nh_().cfM("max");
            if (a instanceof dey x && b instanceof dey y) { double lo = x.lYc(o), hi = y.lYc(o); if (hi > lo) return new double[]{ lo, hi }; }
            if (a instanceof deH x && b instanceof deH y) { double lo = x.lYc(o), hi = y.lYc(o); if (hi > lo) return new double[]{ lo, hi }; }
        } catch (Throwable ignored) {
        }
        try {
            if (o instanceof v3U v && v.bS_() instanceof gDs t && t.qoU() > t.wGc()) return new double[]{ t.wGc(), t.qoU() };
        } catch (Throwable ignored) {
        }
        try {
            if (field instanceof dfa f && f.Hnt() != null && f.FzB() != null) {
                double lo = f.Hnt().doubleValue(), hi = f.FzB().doubleValue();
                if (hi > lo && Double.isFinite(lo) && Double.isFinite(hi)) return new double[]{ lo, hi };
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static deN valueField(oDc o) {
        try {
            return o.nh_().cfM("value"); // nh_(): its class; cfM(name): a field
        } catch (Throwable t) {
            return null;
        }
    }
}
