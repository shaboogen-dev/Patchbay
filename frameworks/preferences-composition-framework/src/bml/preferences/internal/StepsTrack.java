package bml.preferences.internal;

import bitwig.obf.dJH; // a mouse press, as a gesture receives it
import bitwig.obf.dJI; // a mouse release
import bitwig.obf.dJM; // a mouse move while a gesture is held
import bitwig.obf.dJR; // the other pointer event Block size's track takes
import bitwig.obf.doW; // a right-click menu entry
import bitwig.obf.dpN; // Bitwig's UI event loop, with its cursors
import bitwig.obf.dns; // a widget, as Bitwig types it
import bitwig.obf.drX; // a mouse gesture (press, drag, release)
import bitwig.obf.duX; // a gesture that takes that event
import bitwig.obf.dve; // a widget
import bitwig.obf.eoV; // a set of held modifier keys
import bitwig.obf.eoJ; // where a right-click menu opens
import bitwig.obf.eoW; // a mouse button
import bitwig.obf.kn; // a frame layout (stretch)
import com.bitwig.base.geom.tfK; // a widget size (width, height)
import com.bitwig.graphics.SYo; // Bitwig's drawing surface
import com.bitwig.windowing_system.gJi; // a mouse cursor

/**
 * The steps control's track, drawn as Bitwig's Block size track (Settings > Audio) draws itself: a
 * thin bar from the first step to the last, and a 3-unit marker at the chosen step, full height, in
 * the same theme colours (the track colour and the marker colour of Block size), so it follows the
 * theme. Same sizes: 17 units high, the bar 6 units in from the top and bottom, and the steps spread
 * over the part of the width Block size's bar covers (its sizes 32 to 2048 on its 0 to 2080 scale), so
 * the bar starts and ends where Block size's does. As on Block size's track, a press or a sideways
 * drag moves to the nearest step, and a right-click offers the button's choice; the step's name under it
 * is Bitwig's value field, dragged up and down or typed into, as Block size's value. It repaints only itself, when the value changes; nothing per frame.
 */
final class StepsTrack extends dve {
    private final Controls.StepsControl c;
    private final Controls.StepsShown shown;

    private StepsTrack(Controls.StepsControl c, Controls.StepsShown shown) {
        this.c = c;
        this.shown = shown;
    }

    static StepsTrack create(Controls.StepsControl c, Controls.StepsShown shown) {
        StepsTrack t = new StepsTrack(c, shown);
        t.H_(); // Bitwig's initialisation
        t.a_(kn.cfM()); // as wide as the frame
        return t;
    }

    /** Block size's minimum is its preferred size, 100 wide and 17 units high, so the row grows to fit it. */
    @Override
    public tfK mL_() {
        return new tfK(100L, eLY(17L));
    }

    @Override
    public tfK iH_() {
        return new tfK(100L, eLY(17L)); // Block size's track: 100 wide, 17 units high
    }

    @Override
    public tfK nj_() {
        return tfK.MRY(); // no maximum
    }

    @Override
    public dve MJ() {
        return this;
    }

    @Override
    public dns UZr() {
        return this;
    }

    private int last() {
        return c.steps.size() - 1;
    }

    /** Block size's scale (0 to 2080) and the sizes its bar runs between (32 to 2048). */
    private static final double SCALE = 2080, FIRST = 32, LAST = 2048;

    /** A step's x in pixels, placed as Block size places a size, the first step at 32 and the last at 2048. */
    private double x(int step) {
        double size = FIRST + (LAST - FIRST) * step / last();
        return Math.round(size / SCALE * (Sxo() - eLY(3L)) + eLY(1L));
    }

    /** The step nearest a pointer x. */
    private int stepAt(double x) {
        double span = Sxo() - eLY(3L);
        if (span <= 0) return c.position();
        double size = (x - eLY(1L)) / span * SCALE;
        long step = Math.round((size - FIRST) / (LAST - FIRST) * last());
        return (int) Math.max(0, Math.min(last(), step));
    }

    @Override
    public void cfM(SYo g) {
        try {
            long h = yiX(); // height in pixels
            long inset = eLY(6L);
            double from = x(0), to = x(last());
            g.MRY(from, inset, to - from, h - 2 * inset); // the bar
            g.Hnt(PEn().iHb().cfM(this)); // Block size's track colour
            g.wGc(); // fill
            double at = x(c.position());
            g.MRY(at - eLY(1L), 0.0, eLY(3L), h); // the marker
            g.Hnt(PEn().jhH().cfM(this)); // Block size's marker colour
            g.wGc();
        } catch (Throwable t) {
            Registry.LOG.log("the track of " + c.who() + " could not draw", t);
        }
    }

    @Override
    public drX MRY(eoW button, double x, double y, eoV mods, int clicks) {
        if (button != eoW.cfM) return null; // eoW.cfM: the main button
        return new Drag();
    }

    /** As Block size's right-click "Auto": the button's choice, by the button's label; nothing more without a button. */
    @Override
    public doW cfM(double x, double y, eoV mods, eoJ at) {
        if (c.buttonPosition == Controls.StepsControl.NO_BUTTON) return super.cfM(x, y, mods, at);
        return new doW(c.buttonLabel, event -> {
            try {
                if (!c.lit()) shown.write(c.buttonPosition);
            } catch (Throwable t) {
                Registry.LOG.log(c.who() + ": the right-click choice failed", t);
            }
        });
    }

    /** As Block size's track gesture: the press, every move and the release go to the nearest step; a step already chosen changes nothing. */
    private final class Drag extends drX implements duX {
        private void to(double x) {
            try {
                int step = stepAt(x);
                if (c.read() != step) shown.write(step);
            } catch (Throwable t) {
                Registry.LOG.log("the track of " + c.who() + " could not set a step", t);
            }
        }

        @Override
        public void cfM(dJH press) {
            super.cfM(press);
            to(press.hbP()); // hbP(): the pointer's x in the widget
        }

        @Override
        public void cfM(dJI release) {
            super.cfM(release);
            to(release.hbP());
        }

        @Override
        public void cfM(dJM move) {
            super.cfM(move);
            to(move.hbP());
        }

        @Override
        public boolean jC_() {
            return true; // a drag
        }

        @Override
        public void cfM(dJR event) {
            to(event.hbP());
        }

        @Override
        public gJi MRY(double x, double y, eoV mods) {
            return dpN.Cuu; // Block size's track cursor
        }

        @Override
        public gJi FzB(double x, double y, eoV mods) {
            return dpN.Cuu;
        }
    }
}
