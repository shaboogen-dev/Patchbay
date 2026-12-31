package bml.panels;

import java.util.concurrent.CopyOnWriteArrayList;

import bitwig.obf.AQw; // a boolean value
import bitwig.obf.VGL; // a value's change event
import bitwig.obf.dAd; // a toggle button
import bitwig.obf.dNv; // Bitwig's knob widget
import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dnF; // a frame around a widget
import bitwig.obf.dpN; // Bitwig's UI event loop, with its widget theme
import bitwig.obf.dve; // a widget
import bitwig.obf.eex; // a named frame style
import bitwig.obf.egY; // a toggle button style
import bitwig.obf.eiI; // Bitwig's widget theme: its knob styles and sizes
import bitwig.obf.foz; // a value listener
import bitwig.obf.kn; // Bitwig's default size policy: the widget's own sizes
import bitwig.obf.ruA; // a widget's content sizes
import bitwig.obf.svm; // a widget's size policy
import bitwig.obf.ujq; // a number value

/**
 * The preview card beside the looks options on Settings > Appearance: Bitwig's own widgets, drawn with the
 * looks in effect, so it changes with Bitwig's interface as the options do. Settings makes it as tall as the
 * options' rows. Not part of the API.
 *
 * <p>The card is a Main panel frame (its outline shows Outline weight; Bitwig's panel styles with shading
 * have no outline) around a Panel Sink frame (its shading shows Panel shading). Inside: a knob at Bitwig's
 * normal size (Knob shading, Ring thickness) above a toggle button (Button shading, off and on: click it), and
 * under it a toggle in the style of the toolbar's menu buttons (Bitwig's "Toolbar Action Menu": Button shading
 * reaches its frames too). Above the panel a mock transport bar and below it a mock status bar, each a row of
 * Bitwig's buttons that the bar outlines options reach as they reach the real bars (Bars.previewRow).
 */
final class LookPreviews {
    /** Space inside the card's outline, and inside the panel, in Bitwig's layout units. */
    static final int CARD_PADDING = 6, PANEL_PADDING = 10;
    /** The gap between the knob and the buttons, between the buttons, and the buttons' width (as Settings' option buttons). */
    static final int GAP = 10, BUTTONS_GAP = 6, BUTTON_WIDTH = 60;
    /** The mock bars' buttons' width, and the gap between a mock bar and the panel. */
    static final int BAR_BUTTON_WIDTH = 46, BAR_GAP = 6;
    /** The toggle style of the toolbar's menu buttons, as Bitwig's theme names it. */
    static final String TOOLBAR_STYLE = "Toolbar Action Menu";
    /** The knob's value and the buttons' states, kept while the card is made again. */
    private static double knobValue = 0.7;
    private static boolean buttonOn, toolbarOn;

    private LookPreviews() {
    }

    /** The card: Bitwig's knob and toggle button on a Panel Sink inside a Main panel. */
    static Object card() {
        eiI theme = dpN.TVZ().Pus();
        dNv knob = dNv.cfM(theme.Mph().IwV(), theme.FCz().IwV()); // the default knob style, normal size
        knob.Hnt(new Amount(knobValue));
        noGrow(knob); // its own size, so the space around it can centre it
        dAd button = dAd.cfM(new Flag(buttonOn, on -> buttonOn = on));
        button.IwV("Toggle");
        button.a_(new Units(BUTTON_WIDTH)); // wider than its text: one of Settings' option buttons
        dAd toolbar = toolbarButton(theme);
        dWb content = dWb.UNj(0); // a column: the knob over the button, centred both ways
        content.UNj(0.5f);
        content.JJY();
        content.HL(knob);
        content.Hnt((long) GAP);
        content.HL(button);
        if (toolbar != null) {
            content.Hnt((long) BUTTONS_GAP);
            content.HL(toolbar);
        }
        content.JJY();
        dnF panel = dnF.cfM(content, PANEL_PADDING, PANEL_PADDING, PANEL_PADDING, PANEL_PADDING);
        styled(panel, "Panel Sink");
        dWb inside = dWb.UNj(BAR_GAP); // a column: the transport bar, the panel, the status bar
        inside.UNj(0.5f);
        inside.HL(bar(Interface.HEADER, "Play", "Record"));
        inside.HL(panel);
        inside.HL(bar(Interface.FOOTER, "Arrange", "Mix"));
        dnF card = dnF.cfM(inside, CARD_PADDING, CARD_PADDING, CARD_PADDING, CARD_PADDING);
        styled(card, "Main panel");
        return card;
    }

    /** A mock bar: two of Bitwig's buttons in a row that stands for one of a window's rows (its outlines option). */
    private static dve bar(String row, String first, String second) {
        dWb bar = dWb.cfM(BUTTONS_GAP, new dve[] {barButton(first), barButton(second)});
        noGrow(bar);
        Bars.previewRow(bar, row);
        return bar;
    }

    private static dAd barButton(String text) {
        dAd button = dAd.cfM(new Flag(false, on -> { }));
        button.IwV(text);
        button.a_(new Units(BAR_BUTTON_WIDTH));
        return button;
    }

    /** A widget kept at its preferred size in both directions, where Bitwig would let it grow. */
    private static void noGrow(dve widget) {
        svm width = widget.jH_(), height = widget.jI_(); // Bitwig's size policies (null: its default)
        widget.a_(new Capped(width == null ? kn.cfM() : width));
        widget.MRY(new Capped(height == null ? kn.cfM() : height));
    }

    /** Bitwig's policy with its maximum brought down to its preferred size. */
    private record Capped(svm bitwig) implements svm {
        @Override
        public long MRY(ruA content) {
            return bitwig.MRY(content);
        }

        @Override
        public long cfM(ruA content) {
            return bitwig.cfM(content);
        }

        @Override
        public long Hnt(ruA content) {
            return bitwig.cfM(content);
        }
    }

    /** A size in Bitwig's units (scaled with the interface, as Bitwig's own fixed sizes): min, preferred and max. */
    private record Units(long units) implements svm {
        @Override
        public long MRY(ruA content) {
            return content.cfM(units);
        }

        @Override
        public long cfM(ruA content) {
            return content.cfM(units);
        }

        @Override
        public long Hnt(ruA content) {
            return content.cfM(units);
        }
    }

    /** A toggle in the toolbar's menu button style, or null where the theme has no such style (logged once). */
    private static dAd toolbarButton(eiI theme) {
        try {
            egY style = theme.znC().cfM(TOOLBAR_STYLE);
            if (style == null) return null;
            dAd button = dAd.cfM(new Flag(toolbarOn, on -> toolbarOn = on));
            button.cfM(style); // Bitwig's toggle style: its frames (Rounder Button, Pressed Rounder Button) and colours
            button.IwV("Toolbar");
            button.a_(new Units(BUTTON_WIDTH));
            return button;
        } catch (Throwable failure) {
            if (!toolbarFailed) Registry.LOG.log("interface: the preview's toolbar button is left out", failure);
            toolbarFailed = true;
            return null;
        }
    }

    private static boolean toolbarFailed;

    /** A frame in one of Bitwig's frame styles; left plain if Bitwig hasn't made that style. */
    private static void styled(dnF frame, String styleName) {
        eex style = Shapes.style(styleName);
        if (style != null) frame.cfM(style);
    }

    /** A fixed number for the preview knob: dragging it moves it, nothing else. */
    private static final class Amount implements ujq {
        private final CopyOnWriteArrayList<foz> listeners = new CopyOnWriteArrayList<>();
        private double value;

        Amount(double value) {
            this.value = value;
        }

        @Override
        public Number getMinValue() {
            return 0.0;
        }

        @Override
        public Number getMaxValue() {
            return 1.0;
        }

        @Override
        public int getIntegerValue() {
            return (int) Math.round(value);
        }

        @Override
        public long getLongValue() {
            return Math.round(value);
        }

        @Override
        public double getDoubleValue() {
            return value;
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
            double before = value, v = Math.max(0, Math.min(1, next));
            if (v == before) return;
            value = v;
            knobValue = v;
            for (foz l : listeners) {
                try {
                    l.eventOccurred(new VGL(this, before, v));
                } catch (Throwable ignored) {
                    // a preview: nothing depends on it
                }
            }
        }

        @Override
        public Object getValue() {
            return value;
        }

        @Override
        public void setValue(Object next) {
            if (next instanceof Number n) setDoubleValue(n.doubleValue());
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
    }

    /** A preview button's on or off: clicking it turns it on and off, nothing else. */
    private static final class Flag implements AQw {
        private final CopyOnWriteArrayList<foz> listeners = new CopyOnWriteArrayList<>();
        private final java.util.function.Consumer<Boolean> kept; // where the state is kept while the card is made again
        private boolean on;

        Flag(boolean on, java.util.function.Consumer<Boolean> kept) {
            this.on = on;
            this.kept = kept;
        }

        @Override
        public boolean getBoolValue() {
            return on;
        }

        @Override
        public void setBoolValue(boolean next) {
            boolean before = on;
            if (next == before) return;
            on = next;
            kept.accept(next);
            for (foz l : listeners) {
                try {
                    l.eventOccurred(new VGL(this, before, next));
                } catch (Throwable ignored) {
                    // a preview: nothing depends on it
                }
            }
        }

        @Override
        public Object getValue() {
            return on;
        }

        @Override
        public void setValue(Object next) {
            if (next instanceof Boolean b) setBoolValue(b);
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
    }
}
