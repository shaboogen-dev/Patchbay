package bml.nitro.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import bitwig.obf.bDH; // a parameter
import bitwig.obf.cS2; // a modulation's transfer curve
import com.bitwig.flt.document.core.iface.NN; // something with a name of its own (ay_())
import com.bitwig.flt.document.core.master.OM; // a reference to a modulation's scaling source
import com.bitwig.flt.document.core.master.iok; // a reference to a modulation's target
import com.bitwig.flt.document.core.master.device.CcL; // a modulator's contents (SQN(): its sources, parameters, ...)
import com.bitwig.flt.document.core.master.device.WBo; // a modulation
import com.bitwig.flt.document.core.master.device.hpW; // a module's contents (SQN(): its sources, parameters, ...)
import com.bitwig.flt.document.core.master.device.rSf; // a module in a Grid patch
import com.bitwig.flt.document.core.master.device.tad; // a modulator in a device
import com.bitwig.flt.document.core.master.device.xMq; // a modulation source
import com.bitwig.ramona.core.oDc; // a document object

import bml.nitro.OwnModulation;

/**
 * Modulations of a Grid module, or a modulator, by its own sources onto its own parameters.
 *
 * <ul>
 * <li>Bitwig can't put one that has them into a Grid (or a device) in one piece: it writes it down first, for Undo and for
 * the audio engine, while its parameters aren't in a device yet, and refuses ("Reference to an atom that is not inside a
 * device"). So Undo of a delete, a paste and a duplicate would all fail. They go in after it, and off before it is
 * removed, in the same undo step: Undo and Redo then replay them one at a time, and find nothing to do here.
 * <li>A new one, made from its file, gets those the file names ({@link OwnModulation}), in the undo step that puts it in. One
 * made from a saved state, or a copy, has its own already.
 * </ul>
 *
 * <p>The hooks ({@link NitroRegistration}) run for every module and modulator Bitwig makes, loads, copies, puts in or takes
 * out, so each looks for a reason to stop first. None may throw: Bitwig's own work goes on in the same call.
 */
public final class OwnModulations {
    private OwnModulations() { }

    private record Own(xMq from, bDH to, double amount, boolean enabled, cS2 curve, OM scale, xMq ownScale) { }

    /** Taken off for a move, until it is in again. */
    private static final ThreadLocal<Map<Object, List<Own>>> LIFTED = ThreadLocal.withInitial(IdentityHashMap::new);
    /** Made from their file, which names some, and not put in yet. */
    private static final Map<Object, Boolean> FRESH = Collections.synchronizedMap(new WeakHashMap<>());

    /** Replaced by a new one of its own type, and staying. */
    private static final ThreadLocal<rSf> RESET = new ThreadLocal<>();

    // --- from the hooks

    /** One was made from its file. */
    public static void made(Object item) {
        try {
            for (Object o : items(item)) if (o instanceof bDH p && !named(p).isEmpty()) { FRESH.put(item, true); return; }
        } catch (Throwable t) { report("a new module's", t); }
    }

    /** One gets a saved state: it has its own, not its file's. */
    public static void loaded(Object item) { if (!FRESH.isEmpty()) FRESH.remove(item); }

    /** {@code copy} became a copy of {@code of}: Bitwig puts in a copy of what the browser made. */
    public static void copied(Object of, Object copy) { if (!FRESH.isEmpty() && FRESH.containsKey(of)) FRESH.put(copy, true); }

    /** Before one is put into a Grid or device: takes them off it, for {@link #back}. */
    public static void lift(Object item) {
        try {
            List<Own> all = null;
            for (Object o : items(item)) {
                if (!(o instanceof xMq source) || source.BNq().isEmpty()) continue;   // BNq(): its modulations
                for (Object w : new ArrayList<>(source.BNq())) {
                    WBo m = (WBo) w;
                    if (!(own(m, item) instanceof bDH to)) continue;
                    xMq scale = m.SQN() != null && (Object) m.SQN().LaE() instanceof xMq x && in(x, item) == item ? x : null;   // SQN(): its scaling source; LaE(): what that is
                    if (all == null) LIFTED.get().put(item, all = new ArrayList<>());
                    all.add(new Own(source, to, m.TMF(), m.LaE(), m.Esj(), scale == null ? m.SQN() : null, scale));   // TMF(): amount; LaE(): enabled; Esj(): curve
                    source.cfM(m, true);                                 // cfM(modulation, for good): removes it
                }
            }
        } catch (Throwable t) { report("a module's", t); }
    }

    /** After it is in: puts them back on, or on for the first time. */
    public static void back(Object item) {
        try {
            List<Own> all = LIFTED.get().remove(item);
            if (all == null && !FRESH.isEmpty() && FRESH.remove(item) != null) all = fromFile(item);
            if (all != null) make(all);
        } catch (Throwable t) { report("a module's", t); }
    }

    private static void make(List<Own> all) {
        for (Own o : all) try {                                          // one Bitwig refuses (a file that lets a source modulate what it depends on) doesn't take the others with it
            o.from().cfM(iok.TMF(o.to()), o.amount(), o.enabled(), o.curve(), o.ownScale() != null ? OM.cfM(o.ownScale()) : o.scale());   // cfM(target, amount, ...): makes one
        } catch (Throwable t) { report("one of a module's", t); }
    }

    /** Before one is taken out: {@code forGood}, or to be put in elsewhere. */
    public static void off(Object item, boolean forGood) {
        if (!forGood) { lift(item); return; }
        try {
            for (Object o : items(item)) if (o instanceof xMq source && !source.BNq().isEmpty())
                for (Object w : new ArrayList<>(source.BNq())) if (own((WBo) w, item) != null) source.cfM((WBo) w, true);
        } catch (Throwable t) { report("a module's", t); }
    }

    /** Before {@code to} replaces {@code from} in a Grid. */
    public static void replacing(Object old, Object to) {
        if (!FRESH.isEmpty() && old instanceof rSf from && FRESH.containsKey(to) && from.Pgx().Hnt().equals(((rSf) to).Pgx().Hnt())) RESET.set(from);   // Pgx(): its type; Hnt(): the UUID
    }

    /**
     * After it. With one of the same type Bitwig keeps the old one and gives it the new one's state, where the new one's
     * modulations of itself still point at the new one, which is gone: made here, on the one that stays.
     */
    public static void replaced(Object old) {
        if (!(old instanceof rSf from) || RESET.get() != from) return;
        RESET.remove();
        try {
            if (from.K_() == null) return;                               // K_(): the Grid it is in
            off(from, true);
            make(fromFile(from));
        } catch (Throwable t) { report("a replaced module's", t); }
    }

    /** A hot reload puts {@code to} in the place of {@code from}: it gets what {@code from} has, by name, not its file's. */
    static void takeOver(rSf from, rSf to) {
        FRESH.remove(to);
        Map<String, Object> there = new HashMap<>();
        for (Object o : items(to)) if (o instanceof NN n && n.ay_() != null) there.put(n.ay_(), o);
        List<Own> all = new ArrayList<>();
        for (Object o : items(from)) if (o instanceof xMq source && there.get(source.ay_()) instanceof xMq by) for (Object w : source.BNq()) {
            WBo m = (WBo) w;
            if (!(own(m, from) instanceof bDH was) || !(there.get(was.ay_()) instanceof bDH onto)) continue;
            xMq scale = m.SQN() != null && (Object) m.SQN().LaE() instanceof xMq x && in(x, from) == from ? x : null;
            if (scale != null && !(there.get(scale.ay_()) instanceof xMq)) continue;
            all.add(new Own(by, onto, m.TMF(), m.LaE(), m.Esj(), scale == null ? m.SQN() : null, scale == null ? null : (xMq) there.get(scale.ay_())));
        }
        if (!all.isEmpty()) LIFTED.get().put(to, all);
    }

    // --- what is in one

    private static List<Own> fromFile(Object item) {
        Map<String, xMq> sources = new HashMap<>();
        for (Object o : items(item)) if (o instanceof xMq s && s.ay_() != null) sources.put(s.ay_(), s);   // ay_(): its name in the file
        List<Own> all = new ArrayList<>();
        for (Object o : items(item)) if (o instanceof bDH p) for (OwnModulation m : named(p)) {
            xMq from = sources.get(m.source()), scale = sources.get(m.scale());
            if (from == null || scale == null && !m.scale().isEmpty()) {
                RegistrarConfig.MOD.log("a modulation of " + m.parameter() + " by " + m.source() + " isn't made: its file has no source " + (from == null ? m.source() : m.scale()));
                continue;
            }
            all.add(new Own(from, p, m.amount(), m.enabled(), curve(m.curve()), null, scale));
        }
        return all;
    }

    private static List<OwnModulation> named(bDH parameter) { return OwnModulation.of(parameter.ay_(), parameter.Pus()); }   // Pus(): the sources it refuses

    private static cS2 curve(int id) {
        for (cS2 c : cS2.values()) if (c.cfM() == id) return c;           // cfM(): its number in a file
        return cS2.cfM;                                                  // cfM: straight
    }

    /** Its sources, parameters and the rest; none for one whose file is missing. */
    private static List<?> items(Object item) {
        if (item instanceof rSf m) { hpW c = m.QOl(); return c == null ? List.of() : c.SQN(); }   // QOl(): its contents
        if (item instanceof tad m) { CcL c = m.QOl(); return c == null ? List.of() : c.SQN(); }
        return List.of();
    }

    /** The module or modulator that {@code part} is in. */
    private static Object in(oDc part, Object item) { return item instanceof rSf ? part.IwV(rSf.class) : part.IwV(tad.class); }   // IwV(type): the nearest one it is inside

    /** What a modulation moves when that is a parameter of {@code item} itself, else null. */
    private static bDH own(WBo m, Object item) {
        iok target = m.Nnn();                                            // Nnn(): its target
        bDH to = target == null ? null : target.MJ();                    // MJ(): the parameter
        return to != null && in(to, item) == item ? to : null;
    }

    private static void report(String whose, Throwable t) { RegistrarConfig.report(whose + " modulations of its own parameters", t); }
}
