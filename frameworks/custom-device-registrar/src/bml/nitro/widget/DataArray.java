package bml.nitro.widget;

import bitwig.obf.foz; // a listener
import bitwig.obf.w2G; // a step data component: UNj() values; Hnt() opens a "Drawing Steps" undo action on a copy, cfM(i, v) sets in the copy, FzB() applies the copy (the action stays open), IwV() applies it and closes the action

/**
 * One of a module's data arrays (class {@code 1870}, a float array a Nitro program reads as {@code f32[N]}), as a widget edits it
 * ({@link ModuleContext#array}). Changes between {@link #begin()} and {@link #commit()} are one undo step, and the program reads
 * them at once. Offline (a test) the array is a plain float array the test gives ({@link ModuleContext.Offline#array}).
 * Since 1.9.0.
 */
public final class DataArray {
    private final w2G data;          // in Bitwig; null offline
    private final float[] offline;   // offline; null in Bitwig
    private final ModuleContext ctx;
    private boolean editing, listening;
    private float[] before;          // the values when the edit began, for cancel

    DataArray(w2G data, ModuleContext ctx) {
        this.data = data; this.offline = null; this.ctx = ctx;
        // a widget that goes away in the middle of an edit would leave the undo action open, and undo blocked
        ctx.addCleanup(() -> { try { if (editing) cancel(); } catch (Throwable ignored) { } });
    }

    DataArray(float[] values, ModuleContext ctx) { this.data = null; this.offline = values; this.ctx = ctx; }

    /** The values, in the array's full capacity (the module may use fewer). A copy may be returned: don't write into it. */
    public float[] values() {
        if (offline != null) return offline;
        float[] v = data.UNj(); // UNj(): the values
        return v == null ? new float[0] : v;
    }

    /** How many values the array holds. */
    public int capacity() { return values().length; }

    /** One value, or 0 outside the array. */
    public float get(int i) { float[] v = values(); return i >= 0 && i < v.length ? v[i] : 0; }

    /** Starts an edit (one undo step until {@link #commit()}). {@link #set} starts one by itself. */
    public void begin() {
        if (editing) return;
        before = values().clone();
        if (data != null) data.Hnt(); // Hnt(): open the undo action, on a copy of the values
        editing = true;
    }

    /** Sets one value (starting an edit if none is open). Ignored outside the array, and for NaN or infinity. */
    public void set(int i, double v) {
        if (!Double.isFinite(v)) return;
        begin();
        if (i < 0 || i >= capacity()) return;
        if (offline != null) offline[i] = (float) v;
        else data.cfM(i, (float) v); // cfM(i, v): set a value
    }

    /**
     * Applies the open edit now, so the program reads the values, and keeps it open: a long gesture (drawing, auditioning tables in
     * the browser) heard as it goes and still one undo step at {@link #commit()}. Nothing when no edit is open. Since 1.9.0.
     */
    public void apply() {
        if (!editing) return;
        if (data != null) data.FzB(); // FzB(): apply the edited copy; the undo action stays open
        ctx.repaint();
    }

    /** Ends the edit: one undo step; the program reads the new values. */
    public void commit() {
        if (editing) {
            editing = false;
            before = null;
            if (data != null) data.IwV(); // IwV(): apply the copy and close the undo action (FzB() would leave it open: undo stays blocked)
        }
        ctx.repaint();
    }

    /** Drops the edit. */
    public void cancel() {
        if (editing) {
            editing = false;
            float[] b = before;
            before = null;
            if (offline != null) { if (b != null) System.arraycopy(b, 0, offline, 0, Math.min(b.length, offline.length)); }
            else {
                if (b != null) for (int i = 0; i < b.length; i++) data.cfM(i, b[i]); // the copy back to the values before the edit
                data.IwV(); // IwV(): apply and close the undo action (an action with no change)
            }
        }
        ctx.repaint();
    }

    /** One undo step: begin, {@code change}, commit; cancel if it throws. */
    public void edit(Runnable change) {
        begin();
        try {
            change.run();
            commit();
        } catch (RuntimeException | Error e) {
            cancel();
            throw e;
        }
    }

    /** Repaint the widget when the array changes: another view, undo, a preset, the module. Once is enough. */
    public void watch() {
        if (listening || data == null) return;
        listening = true;
        foz l = e -> ctx.repaint();
        data.cfM(l); // cfM(listener): add
        ctx.addCleanup(() -> {
            try {
                data.MRY(l); // MRY(listener): remove
            } catch (Throwable ignored) {
            }
        });
    }
}
