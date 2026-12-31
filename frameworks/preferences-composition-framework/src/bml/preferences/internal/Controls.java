package bml.preferences.internal;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import bitwig.obf.AQw; // a boolean value
import bitwig.obf.Sxr; // a size in interface units
import bitwig.obf.VGL; // a value's change event
import bitwig.obf.aBl; // Bitwig's Settings styles, with the divider between sections
import bitwig.obf.aoT; // Bitwig's number format (scale, unit, unit text)
import bitwig.obf.cIe; // the Settings page base, with the row and section helpers
import bitwig.obf.dAd; // a toggle button
import bitwig.obf.dBE; // a row of option buttons (segmented choice)
import bitwig.obf.dBX; // a dropdown
import bitwig.obf.dNN; // a number field
import bitwig.obf.dNg; // a slider
import bitwig.obf.dOu; // a number format (value to text and back)
import bitwig.obf.dWY; // a row or column of widgets, as Block size's
import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dnF; // a frame around a widget
import bitwig.obf.dns; // a widget base, with value binding
import bitwig.obf.dve; // a widget
import bitwig.obf.dzv; // a checkbox
import bitwig.obf.fW; // a number format's scale
import bitwig.obf.fX; // a number format's unit
import bitwig.obf.foz; // a value listener
import bitwig.obf.kn; // a frame layout
import bitwig.obf.rMe; // a value
import bitwig.obf.ujq; // a number value
import bitwig.obf.w3; // Bitwig's Settings widget styles
import bitwig.obf.xDN; // an integer value
import bml.preferences.Checkbox;
import bml.preferences.Choice;
import bml.preferences.NumberField;
import bml.preferences.Section;
import bml.preferences.Steps;

/** The declared controls, each shown as one of Bitwig's own Settings widgets bound to the mod's value. */
final class Controls {
    private Controls() {
    }

    /** One declared control. */
    abstract static class Control {
        final String modId, id, label;
        final int order; // declaration order across all mods
        Section section;
        /** Set by Settings while it builds a full page ({@code Preferences.fullPage}), on Bitwig's GUI thread. */
        boolean fullPage;
        /** Declared as needing a restart; the value Bitwig started with, once the user first changes it ({@link RestartNotice}). */
        boolean needsRestart, startKnown;
        Object start;
        /** Declared with {@code enabled}: whether the user can change it now; null is always. */
        BooleanSupplier enabled;
        private boolean enabledFailed;
        /** Declared with {@code hint}: the row's hover tooltip, or null. */
        String hint;

        Control(String modId, String id, String label, int order) {
            if (id == null || !id.matches(Registry.ID)) throw new IllegalArgumentException("invalid control ID: " + id);
            if (label == null || label.isBlank()) throw new IllegalArgumentException(id + " has no label");
            this.modId = modId;
            this.id = id;
            this.label = label;
            this.order = order;
        }

        String who() {
            return modId + "/" + id;
        }

        /** Whether the user can change it now; a failing supplier refuses changes (logged once). */
        boolean enabled() {
            BooleanSupplier e = enabled;
            if (e == null) return true;
            try {
                return e.getAsBoolean();
            } catch (Throwable t) {
                if (!enabledFailed) Registry.LOG.log("reading whether " + who() + " is enabled failed; shown greyed out", t);
                enabledFailed = true;
                return false;
            }
        }

        /** Why the control can't be shown, or null. */
        String incomplete() {
            return section == null ? "no section (in)" : null;
        }

        /** A new widget for one build of its section; Settings builds its pages again each time it opens. */
        abstract dve widget();

        /** Bitwig's divider between its Settings sections, for a divider row before this one. */
        dve dividerWidget() {
            return aBl.Ucl();
        }

        /** A row the user changes something with (not a divider): it decides whether a preview is greyed out. */
        boolean changes() {
            return true;
        }

        /** Bitwig's labelled row: the label on the left, the widget on the right. */
        dve row(dve widget) {
            return cIe.IwV(label, widget); // Bitwig's row helper, with a literal label
        }
    }


    static final class CheckboxControl extends Control implements Checkbox {
        BooleanSupplier get;
        Consumer<Boolean> set;

        CheckboxControl(String modId, String id, String label, int order) {
            super(modId, id, label, order);
        }

        @Override
        public Checkbox in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public Checkbox value(BooleanSupplier get, Consumer<Boolean> set) {
            this.get = get;
            this.set = set;
            return this;
        }

        @Override
        public Checkbox needsRestart() {
            this.needsRestart = true;
            return this;
        }

        @Override
        public Checkbox enabled(BooleanSupplier enabled) {
            this.enabled = enabled;
            return this;
        }

        @Override
        public Checkbox hint(String text) {
            this.hint = text == null || text.isBlank() ? null : text.trim();
            return this;
        }

        @Override
        String incomplete() {
            return get == null || set == null ? "no value" : super.incomplete();
        }

        boolean read() {
            try {
                return get.getAsBoolean();
            } catch (Throwable t) {
                Registry.LOG.log("reading " + who() + " failed", t);
                return false;
            }
        }

        @Override
        dve widget() {
            BoolValue value = new BoolValue(this);
            dzv box = dzv.cfM(label, value); // a checkbox with its label
            value.bind(box);
            return box;
        }
    }

    static final class ChoiceControl extends Control implements Choice {
        final List<String> options;
        final boolean dropdown;
        IntSupplier get;
        IntConsumer set;

        ChoiceControl(String modId, String id, String label, int order, String[] options, boolean dropdown) {
            super(modId, id, label, order);
            if (options == null || options.length == 0) throw new IllegalArgumentException(id + " has no options");
            for (String o : options) if (o == null || o.isBlank()) throw new IllegalArgumentException(id + " has an empty option");
            if (List.of(options).stream().distinct().count() != options.length) throw new IllegalArgumentException(id + " has an option twice");
            this.options = List.of(options);
            this.dropdown = dropdown;
        }

        @Override
        public Choice in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public Choice value(IntSupplier get, IntConsumer set) {
            this.get = get;
            this.set = set;
            return this;
        }

        @Override
        public Choice needsRestart() {
            this.needsRestart = true;
            return this;
        }

        @Override
        public Choice enabled(BooleanSupplier enabled) {
            this.enabled = enabled;
            return this;
        }

        @Override
        public Choice hint(String text) {
            this.hint = text == null || text.isBlank() ? null : text.trim();
            return this;
        }

        @Override
        String incomplete() {
            return get == null || set == null ? "no value" : super.incomplete();
        }

        /** The selected option; the first when the mod's index is out of range or reading fails. */
        String read() {
            int i;
            try {
                i = get.getAsInt();
            } catch (Throwable t) {
                Registry.LOG.log("reading " + who() + " failed", t);
                return options.get(0);
            }
            return i >= 0 && i < options.size() ? options.get(i) : options.get(0);
        }

        @Override
        dve widget() {
            Object[] shown = options.toArray(); // Bitwig shows a String option as it is
            OptionValue value = new OptionValue(this);
            // As Bitwig's Pre-roll buttons and its bit depth dropdowns, with their style.
            if (dropdown) {
                dBX list = dBX.cfM(value, shown);
                list.MRY(w3.MRY);
                value.bind(list);
                return row(list);
            }
            dBE buttons = dBE.cfM(value, shown);
            buttons.MRY(w3.MRY);
            value.bind(buttons);
            return row(buttons);
        }
    }

    static final class NumberControl extends Control implements NumberField {
        final double min, max;
        final boolean slider;
        boolean whole;
        boolean decibels;
        DoubleSupplier get;
        DoubleConsumer set;

        NumberControl(String modId, String id, String label, int order, double min, double max, boolean slider) {
            super(modId, id, label, order);
            if (!(min < max) || Double.isInfinite(min) || Double.isInfinite(max))
                throw new IllegalArgumentException(id + ": min must be below max, both finite");
            this.min = min;
            this.max = max;
            this.slider = slider;
        }

        @Override
        public NumberField in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public NumberField value(DoubleSupplier get, DoubleConsumer set) {
            this.get = get;
            this.set = set;
            return this;
        }

        @Override
        public NumberField needsRestart() {
            this.needsRestart = true;
            return this;
        }

        @Override
        public NumberField enabled(BooleanSupplier enabled) {
            this.enabled = enabled;
            return this;
        }

        @Override
        public NumberField hint(String text) {
            this.hint = text == null || text.isBlank() ? null : text.trim();
            return this;
        }

        @Override
        public NumberField wholeNumbers() {
            this.whole = true;
            return this;
        }

        @Override
        public NumberField decibels() {
            this.decibels = true;
            return this;
        }

        @Override
        String incomplete() {
            if (whole && lo() > hi()) return "no whole number between min and max";
            return get == null || set == null ? "no value" : super.incomplete();
        }

        /** The lowest value: min, rounded up for whole numbers. */
        double lo() {
            return whole ? Math.ceil(min) : min;
        }

        /** The highest value: max, rounded down for whole numbers. */
        double hi() {
            return whole ? Math.floor(max) : max;
        }

        /** Bitwig's number format for the field: its decibels, as New track volume, or plain (no unit). A whole number has none. */
        private void format(dNN field) {
            if (decibels) {
                field.cfM(new aoT(fW.MRY, fX.FzB, "")); // decibel scale, decibel unit
            } else if (!whole) {
                field.cfM(new aoT(fW.cfM, fX.cfM, "")); // linear, no unit
            }
        }

        /** The mod's value, kept between min and max (and whole when declared so). */
        double fit(double v) {
            if (Double.isNaN(v)) v = lo();
            v = whole ? Math.round(v) : v;
            return Math.max(lo(), Math.min(hi(), v));
        }

        double read() {
            try {
                return fit(get.getAsDouble());
            } catch (Throwable t) {
                Registry.LOG.log("reading " + who() + " failed", t);
                return lo();
            }
        }

        @Override
        dve widget() {
            // A whole number's value is one of Bitwig's integer values, which number fields show without decimals.
            NumberValue value = whole ? new WholeValue(this) : new NumberValue(this);
            if (!slider) {
                // As Bitwig's New track volume field, with Bitwig's plain number format (no unit).
                dNN field = dNN.cfM(value);
                field.AUp();
                field.vpw(false);
                field.a_(w3.wGc); // its style
                format(field);
                value.bind(field);
                return row(field);
            }
            // As Bitwig's Contrast rows (cIv.cfM(SYo)): a framed slider, its number field beside it.
            dNg bar = dNg.LzO(); // a new slider
            bar.OzW(whole); // whole steps
            bar.Z1C(lo()); // its range
            bar.HL(hi());
            bar.emh(false);
            bar.fJR(false);
            dns.cfM(bar.som(), value); // bind the slider's position and value to the mod's value
            dns.cfM(bar.abo(), value);
            bar.f_(value);
            dnF frame = dnF.Hnt(bar, 2); // the slider's frame
            frame.cfM(bar.q2u().Lcd().IwV()); // the theme's frame colours
            frame.UNj(bar.PEn().Ai());
            frame.a_(kn.cfM());
            frame.MRY(w3.MRY);
            dNN field = dNN.cfM(value);
            field.vpw(false);
            field.f_(value);
            format(field);
            value.bind(bar, field);
            return row(dWb.cfM(3, new dve[] {frame, field})); // side by side
        }
    }

    /**
     * A row laid out as Bitwig's Block size row (Settings > Audio, zLm.MRY(ezj)): an optional toggle at the
     * left, where Block size has auto, then a frame holding a track ({@link StepsTrack}, drawn as Block
     * size's) over the step's name in Bitwig's number field, styled as Block size's value. The track and
     * the field share one value, the slider position 0..n-1; the toggle has its own on/off value. All are
     * shown again together ({@link StepsShown}) because an own-value button can change the text without
     * moving the marker.
     */
    static final class StepsControl extends Control implements Steps {
        static final int NO_BUTTON = Integer.MIN_VALUE;
        final List<String> steps;
        IntSupplier get;
        IntConsumer set;
        String buttonLabel;
        int buttonPosition = NO_BUTTON;
        int ownStep = 0;
        /** The step chosen last (read or written), where clicking an own-value button off returns to; -1: none yet. */
        int lastStep = -1;

        StepsControl(String modId, String id, String label, int order, String[] steps) {
            super(modId, id, label, order);
            if (steps == null || steps.length < 2) throw new IllegalArgumentException(id + " needs at least two steps");
            for (String s : steps) if (s == null || s.isBlank()) throw new IllegalArgumentException(id + " has an empty step");
            if (List.of(steps).stream().distinct().count() != steps.length) throw new IllegalArgumentException(id + " has a step twice");
            this.steps = List.of(steps);
        }

        @Override
        public Steps in(Section section) {
            this.section = section;
            return this;
        }

        @Override
        public Steps value(IntSupplier get, IntConsumer set) {
            this.get = get;
            this.set = set;
            return this;
        }

        @Override
        public Steps button(String label, int position) {
            if (label == null || label.isBlank()) throw new IllegalArgumentException(id + ": the button has no label");
            if (position != OWN && (position < 0 || position >= steps.size()))
                throw new IllegalArgumentException(id + ": the button's position is not a step (or Steps.OWN)");
            this.buttonLabel = label.trim();
            this.buttonPosition = position;
            return this;
        }

        @Override
        public Steps ownStep(int step) {
            if (step < 0 || step >= steps.size()) throw new IllegalArgumentException(id + ": ownStep is not a step");
            this.ownStep = step;
            return this;
        }

        @Override
        public Steps needsRestart() {
            this.needsRestart = true;
            return this;
        }

        @Override
        public Steps enabled(BooleanSupplier enabled) {
            this.enabled = enabled;
            return this;
        }

        @Override
        public Steps hint(String text) {
            this.hint = text == null || text.isBlank() ? null : text.trim();
            return this;
        }

        @Override
        String incomplete() {
            return get == null || set == null ? "no value" : super.incomplete();
        }

        boolean ownButton() {
            return buttonPosition == OWN;
        }

        /** The mod's value: a step, or OWN with an own-value button; anything else (or a failing getter) is the first step. */
        int read() {
            int v;
            try {
                v = get.getAsInt();
            } catch (Throwable t) {
                Registry.LOG.log("reading " + who() + " failed", t);
                return 0;
            }
            if (v == OWN && ownButton()) return OWN;
            if (v < 0 || v >= steps.size()) return 0;
            lastStep = v;
            return v;
        }

        /** Where the slider sits: the step, or ownStep while the own-value button is on. */
        int position() {
            int v = read();
            return v == OWN ? ownStep : v;
        }

        boolean lit() {
            if (buttonPosition == NO_BUTTON) return false;
            return read() == buttonPosition;
        }

        /** The text under the slider for a slider position. */
        String text(int position) {
            if (read() == OWN) return buttonLabel;
            return steps.get(Math.max(0, Math.min(steps.size() - 1, position)));
        }

        /**
         * The toggle's width in units: Block size's 37 for auto, wider for a longer label. Bitwig's interface
         * font averages about 5.2 units a letter, and auto keeps about 6.5 units either side of its text.
         */
        static long buttonWidth(String label) {
            return Math.max(37L, Math.round(label.length() * 5.2 + 13));
        }

        @Override
        dve widget() {
            StepsShown shown = new StepsShown(this);
            StepValue value = new StepValue(this, shown);
            StepFormat format = new StepFormat(this);
            // Laid out as Bitwig's Block size row (zLm.MRY): the button, then a frame holding the track over the value.
            StepsTrack track = StepsTrack.create(this, shown);
            // The step's name, set up as Block size's value (cGV): Bitwig's number field in its value-text style.
            dNN field = dNN.cfM(value);
            field.Z1C(0);
            field.HL(steps.size() - 1);
            field.vpw(false);
            field.cfM(field.jl_().DxJ().iHb()); // Block size's value text style
            field.tp2(6.0);
            field.OzW(true);
            field.a_(kn.cfM());
            field.cfM(format);
            field.f_(value);
            dWY column = dWY.MYI();
            column.HL(track);
            column.HL(field);
            dnF frame = dnF.Hnt(column, 1);
            frame.cfM(frame.q2u().NC().IwV()); // Block size's frame colours
            frame.UNj(frame.PEn().Ai());
            dWY line = dWY.LzO();
            dAd toggle = null;
            if (buttonPosition != NO_BUTTON) {
                ButtonValue on = new ButtonValue(this, shown);
                toggle = dAd.cfM(on); // Bitwig's toggle button, as Block size's auto
                toggle.IwV(buttonLabel);
                toggle.a_(new Sxr(buttonWidth(buttonLabel))); // a fixed width, as auto's 37 units
                toggle.MRY(kn.cfM()); // as high as the frame, as auto
                shown.button = on;
                line.HL(toggle);
            }
            line.HL(frame);
            line.MRY(w3.MRY); // a Settings row's height, as Block size's row
            shown.value = value;
            shown.track = track;
            // The track is drawn by us and has no enabled property of Bitwig's (asking for it throws), so only
            // Bitwig's own widgets are told; the track refuses a write while disabled (StepsShown.write).
            shown.widgets = toggle == null ? new dve[] {field} : new dve[] {field, toggle};
            shown.rebuild();
            Refresh.register(shown);
            return row(line);
        }
    }

    /** The steps control's widgets: shown again together, the text and the toggle included, when anything about the value changed. */
    static final class StepsShown implements Refresh.Live {
        final StepsControl c;
        StepValue value;
        ButtonValue button;
        StepsTrack track;
        dve[] widgets;
        /** The value last shown: the mod's value (a step or OWN), so a change of either repaints. */
        private Integer shownValue;

        StepsShown(StepsControl c) {
            this.c = c;
        }

        @Override
        public void rebuild() {
            boolean on = c.enabled();
            for (dve w : widgets) {
                try {
                    if (w.jn_() != on) w.nOs().setBoolValue(on); // the widget's enabled property
                } catch (Throwable t) {
                    Registry.LOG.log("the enabled state of " + c.who() + " was not shown", t);
                }
            }
            sync(false);
        }

        /** Tells the widgets if the mod's value changed since they were last told; true after a write (the preview follows). */
        void sync(boolean written) {
            Integer now = c.read();
            Integer before = shownValue;
            shownValue = now;
            if (Objects.equals(before, now)) return;
            Integer slider = c.position();
            value.told = slider;
            value.fire(null, slider);
            if (track != null) track.jbi(); // repaints the track alone
            if (button != null) {
                boolean lit = c.lit();
                button.told = lit;
                button.fire(null, lit);
            }
            if (before != null) GroupPreview.changed(c.section);
        }

        /** Writes through the mod's setter, refused while disabled (the widgets show the value they have), then shows it. */
        void write(int next) {
            if (!c.enabled()) {
                shownValue = null;
                sync(false);
                return;
            }
            Object before = c.read();
            Refresh.beginWrite();
            try {
                c.set.accept(next);
            } catch (Throwable t) {
                Registry.LOG.log("writing " + c.who() + " failed", t);
            } finally {
                Refresh.endWrite();
            }
            Object after = c.read();
            if (c.needsRestart) RestartNotice.changed(c, before, after);
            if (Objects.equals(before, after)) shownValue = null; // refused or unchanged: show what it is
            sync(true);
        }
    }

    /** The slider's and the field's value: the slider position, 0..n-1, a whole number. */
    static final class StepValue extends ModValue implements ujq, xDN {
        private final StepsControl c;
        private final StepsShown shown;

        StepValue(StepsControl c, StepsShown shown) {
            super(c);
            this.c = c;
            this.shown = shown;
        }

        @Override
        public Object getValue() {
            return c.position();
        }

        @Override
        public void setValue(Object next) {
            if (next instanceof Number n) setDoubleValue(n.doubleValue());
        }

        @Override
        public Number getMinValue() {
            return 0;
        }

        @Override
        public Number getMaxValue() {
            return c.steps.size() - 1;
        }

        @Override
        public int getIntegerValue() {
            return c.position();
        }

        @Override
        public long getLongValue() {
            return c.position();
        }

        @Override
        public double getDoubleValue() {
            return c.position();
        }

        @Override
        public void setIntegerValue(int next) {
            setDoubleValue(next);
        }

        @Override
        public void setLongValue(long next) {
            setDoubleValue(next);
        }

        @Override
        public void setFloatValue(float next) {
            setDoubleValue(next);
        }

        /** A step the slider or the field moved to; staying on the slider's step changes nothing (an own-value button stays on). */
        @Override
        public void setDoubleValue(double next) {
            if (Double.isNaN(next)) return;
            int step = (int) Math.max(0, Math.min(c.steps.size() - 1, Math.round(next)));
            if (step != c.position()) shown.write(step);
        }
    }

    /** The toggle's on/off value: lit while the value is the button's. */
    static final class ButtonValue extends ModValue implements AQw {
        private final StepsControl c;
        private final StepsShown shown;

        ButtonValue(StepsControl c, StepsShown shown) {
            super(c);
            this.c = c;
            this.shown = shown;
        }

        @Override
        public boolean getBoolValue() {
            return c.lit();
        }

        /**
         * On: the button's value. Off: an own-value button returns to the step chosen last (or ownStep);
         * a shortcut stays lit, as clicking it again keeps the slider where it is.
         */
        @Override
        public void setBoolValue(boolean next) {
            boolean lit = c.lit();
            if (next == lit) return;
            if (next) {
                shown.write(c.buttonPosition);
            } else if (c.ownButton()) {
                shown.write(c.lastStep >= 0 ? c.lastStep : c.ownStep);
            } else {
                told = true;
                fire(null, true); // a shortcut stays lit
            }
        }

        @Override
        public Object getValue() {
            return c.lit();
        }

        @Override
        public void setValue(Object next) {
            if (next instanceof Boolean b) setBoolValue(b);
        }
    }

    /** Bitwig's number format, as our own: a position shows as its step's name (or the own-value button's label), and a typed name finds its step. */
    static final class StepFormat implements dOu {
        private final StepsControl c;

        StepFormat(StepsControl c) {
            this.c = c;
        }

        @Override
        public String cfM(double value) {
            return c.text((int) Math.round(value));
        }

        @Override
        public String cfM(double value, boolean unit, boolean full) {
            return cfM(value);
        }

        @Override
        public double cfM(String text, double fallback) {
            String t = text == null ? "" : text.trim();
            for (int i = 0; i < c.steps.size(); i++) if (c.steps.get(i).equalsIgnoreCase(t)) return i;
            if (c.buttonLabel != null && c.buttonPosition >= 0 && c.buttonLabel.equalsIgnoreCase(t)) return c.buttonPosition;
            return Double.NaN; // not a step: nothing changes
        }
    }

    /** A mod's value as one of Bitwig's value objects, which a Settings widget shows and edits. */
    abstract static class ModValue implements rMe {
        final Control control;
        private final CopyOnWriteArrayList<foz> listeners = new CopyOnWriteArrayList<>();
        /** The widgets showing this value, while Bitwig holds it (which keeps their refresh registered). */
        private Shown shown;
        /** The value the widgets were last told about. */
        Object told;

        ModValue(Control control) {
            this.control = control;
        }

        @Override
        public boolean isSettable() {
            return true;
        }

        @Override
        public boolean isObservable() {
            return true;
        }

        @Override
        public void addListener(foz listener) {
            if (listener != null) listeners.addIfAbsent(listener);
        }

        @Override
        public void removeListener(foz listener) {
            listeners.remove(listener);
        }

        /**
         * The widgets that show this value: each gets the control's enabled state as Bitwig's own
         * (the widget's {@code is_enabled} property, which Bitwig's Settings pages bind the same way),
         * and at {@code Preferences.refreshSettings()} the enabled state and the value are read again.
         */
        void bind(dve... widgets) {
            told = getValue();
            shown = new Shown(this, widgets);
            shown.rebuild();
            Refresh.register(shown);
        }

        /** Tells the widgets the value, if it changed since they were last told (the mod changed it). */
        void tell() {
            Object now = getValue();
            Object before = told;
            told = now;
            if (!Objects.equals(before, now)) {
                fire(before, now);
                GroupPreview.changed(control.section);
            }
        }

        /** Writes through the mod's setter, then tells Bitwig's widgets what the value is now; refused while disabled. */
        void write(Runnable setter) {
            if (!control.enabled()) {
                Object now = getValue();
                told = now;
                fire(null, now); // the widget shows the value it has
                return;
            }
            Object before = getValue();
            Refresh.beginWrite();
            try {
                setter.run();
            } catch (Throwable t) {
                Registry.LOG.log("writing " + control.who() + " failed", t);
            } finally {
                Refresh.endWrite(); // a Settings refresh the setter asked for runs now
            }
            Object after = getValue();
            told = after;
            if (control.needsRestart) RestartNotice.changed(control, before, after);
            if (!Objects.equals(before, after)) {
                fire(before, after);
                GroupPreview.changed(control.section);
            }
        }

        void fire(Object before, Object after) {
            if (listeners.isEmpty()) return;
            VGL event = new VGL(this, before, after); // a change event
            for (foz l : listeners) {
                try {
                    l.eventOccurred(event);
                } catch (Throwable t) {
                    Registry.LOG.log("a Settings widget failed to update for " + control.who(), t);
                }
            }
        }

        @Override
        public String toString() {
            return "Preference[" + control.who() + "]";
        }
    }

    /** The widgets of one shown value control. */
    static final class Shown implements Refresh.Live {
        final ModValue value;
        final dve[] widgets;

        Shown(ModValue value, dve[] widgets) {
            this.value = value;
            this.widgets = widgets;
        }

        /** Sets each widget's enabled state, as Bitwig's, then shows the mod's value if it changed. */
        @Override
        public void rebuild() {
            boolean on = value.control.enabled();
            for (dve w : widgets) {
                try {
                    if (w.jn_() != on) w.nOs().setBoolValue(on); // the widget's enabled property
                } catch (Throwable t) {
                    Registry.LOG.log("the enabled state of " + value.control.who() + " was not shown", t);
                }
            }
            value.tell();
        }
    }

    static final class BoolValue extends ModValue implements AQw {
        private final CheckboxControl c;

        BoolValue(CheckboxControl c) {
            super(c);
            this.c = c;
        }

        @Override
        public boolean getBoolValue() {
            return c.read();
        }

        @Override
        public void setBoolValue(boolean next) {
            if (next != c.read()) write(() -> c.set.accept(next));
        }

        @Override
        public Object getValue() {
            return c.read();
        }

        @Override
        public void setValue(Object next) {
            if (next instanceof Boolean b) setBoolValue(b);
        }
    }

    static final class OptionValue extends ModValue {
        private final ChoiceControl c;

        OptionValue(ChoiceControl c) {
            super(c);
            this.c = c;
        }

        @Override
        public Object getValue() {
            return c.read();
        }

        @Override
        public void setValue(Object next) {
            int i = c.options.indexOf(next);
            if (i >= 0 && !next.equals(c.read())) write(() -> c.set.accept(i));
        }
    }

    static class NumberValue extends ModValue implements ujq {
        private final NumberControl c;

        NumberValue(NumberControl c) {
            super(c);
            this.c = c;
        }

        @Override
        public Object getValue() {
            double v = c.read();
            return c.whole ? (Object) (int) v : (Object) v;
        }

        @Override
        public void setValue(Object next) {
            if (next instanceof Number n) setDoubleValue(n.doubleValue());
        }

        @Override
        public Number getMinValue() {
            return c.whole ? (Number) (int) c.lo() : (Number) c.min;
        }

        @Override
        public Number getMaxValue() {
            return c.whole ? (Number) (int) c.hi() : (Number) c.max;
        }

        @Override
        public int getIntegerValue() {
            return (int) Math.round(c.read());
        }

        @Override
        public long getLongValue() {
            return Math.round(c.read());
        }

        @Override
        public double getDoubleValue() {
            return c.read();
        }

        @Override
        public void setIntegerValue(int next) {
            setDoubleValue(next);
        }

        @Override
        public void setLongValue(long next) {
            setDoubleValue(next);
        }

        @Override
        public void setFloatValue(float next) {
            setDoubleValue(next);
        }

        @Override
        public void setDoubleValue(double next) {
            double v = c.fit(next);
            if (v != c.read()) write(() -> c.set.accept(v));
        }
    }

    /** A whole number: Bitwig's integer values implement xDN, which number fields and sliders show without decimals. */
    static final class WholeValue extends NumberValue implements xDN {
        WholeValue(NumberControl c) {
            super(c);
        }
    }

    /**
     * A divider inside a section ({@code Preferences.divider(Section, id)}): Bitwig's line between its
     * Settings sections, as one of the section's rows, so it spans the rows' width (beside a preview, up
     * to the controls' edge).
     */
    static final class DividerRow extends Control {
        DividerRow(String modId, String id, int order, Section section) {
            super(modId, id, "divider", order);
            this.section = section;
        }

        @Override
        dve widget() {
            return aBl.Ucl(); // the divider Bitwig puts between its Settings sections
        }

        @Override
        boolean changes() {
            return false;
        }
    }
}
