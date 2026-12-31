package bml.pluginpanels.internal;

import java.lang.ref.WeakReference;
import java.util.TimerTask;
import java.util.function.Supplier;

import bitwig.obf.dAa; // a push button
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.dyU; // what a widget does on a mouse press and its release
import bitwig.obf.dzd; // a button's look: normal, mouse over, pressed
import bitwig.obf.eoV; // the modifier keys held with a click
import bitwig.obf.sO3; // a fixed text, as a button takes it

/**
 * A parameter button ({@code {"button": <param>, "press": ...}}): Bitwig's push button (never lit) that sets the
 * parameter it shows. "flip" sets the other of 0 and 1 on each click (below 0.5: 1, else 0), one undo step.
 * "momentary" sets 1 while the button is held and 0 when it is let go, the whole press one gesture (one undo step,
 * automation touched while held). Let go also covers a press that ends without a release (the pointer taken away
 * by a menu or another window, the shell closed): while held the button is checked every {@value #CHECK_MS} ms,
 * and once it no longer looks pressed the parameter is set back to 0.
 */
final class ParamButton {
    static final long CHECK_MS = 50;

    private ParamButton() {
    }

    /** The button; {@code parameter} is the one it acts on now (it can follow alternatives). */
    static dAa create(Supplier<Param> parameter, boolean momentary, String text) {
        dAa button = text.isEmpty() ? dAa.mtS() : dAa.nVd(new sO3(text)); // an icon button, or one with a text
        if (!momentary) {
            button.Hnt(() -> flip(parameter.get())); // a click (released over the button)
            return button;
        }
        button.Hnt(() -> { }); // enabled: a plain click goes to the press below, a click with modifier keys does nothing
        button.cfM(eoV.Hnt, new Momentary(button, parameter)); // a plain left click: press and release
        return button;
    }

    /** Sets the other of 0 and 1. */
    static void flip(Param p) {
        try {
            Gesture.setNormalized(p, next(p.normalized()));
        } catch (Throwable t) {
            Panels.report("button-flip", "setting " + p.name() + " failed", t);
        }
    }

    /** What a flip sets: 1 below 0.5, else 0. */
    static double next(double current) {
        return current < 0.5 ? 1 : 0;
    }

    /** 1 on press, 0 on release (or when the press ends without one). */
    private static final class Momentary implements dyU {
        private final WeakReference<dAa> button;
        private final Supplier<Param> parameter;
        private Gesture.Held held; // while pressed
        private TimerTask check;

        Momentary(dAa button, Supplier<Param> parameter) {
            this.button = new WeakReference<>(button);
            this.parameter = parameter;
        }

        @Override
        public void kP_() { // pressed
            release();
            try {
                held = Gesture.Held.start(parameter.get());
                held.set(1);
            } catch (Throwable t) {
                Panels.report("button-press", "pressing " + parameter.get().name() + " failed", t);
                release();
                return;
            }
            try {
                check = dpN.TVZ().cfM(() -> dpN.TVZ().asyncExec(this::checkStillPressed), CHECK_MS, CHECK_MS);
            } catch (Throwable t) {
                Panels.report("button-check", "a momentary button can't see a press end without a release", t);
            }
        }

        @Override
        public void cfM(boolean over) { // released, over the button or not
            release();
        }

        @Override
        public String MRY() { // its tooltip: none of its own
            return null;
        }

        private void checkStillPressed() {
            if (held == null) return;
            dAa b = button.get();
            if (b == null || b.SL2() != dzd.Hnt) release(); // gone, or no longer pressed
        }

        private void release() {
            if (check != null) {
                check.cancel();
                check = null;
            }
            Gesture.Held h = held;
            held = null;
            if (h == null) return;
            try {
                h.set(0);
            } catch (Throwable t) {
                Panels.report("button-release", "releasing a momentary button failed", t);
            } finally {
                h.finish();
            }
        }
    }
}
