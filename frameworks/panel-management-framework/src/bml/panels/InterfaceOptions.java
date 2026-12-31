package bml.panels;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import bml.api.Settings;
import bml.preferences.Page;
import bml.preferences.Preferences;
import bml.preferences.Section;

/**
 * The framework's options on Settings > Appearance (the page Framework: Themes shares; see
 * {@link #declare}). The first, "Appearance options", decides where the others come from:
 * <ul>
 * <li><b>From theme</b> (the default): every option shows the value in effect, which is the theme's
 * (interface.properties), a mod's (Interface.value, barOrder) over it, or Bitwig's where neither sets
 * one; the options are greyed out and can't be changed. A theme change (and the start) applies the
 * theme's values at once.</li>
 * <li><b>Custom</b>: the options can be changed and the user's values apply; themes and mods no longer
 * change them. Choosing Custom starts from the values in effect, so nothing moves.</li>
 * </ul>
 * Readable text stands apart: an accessibility option, the user's alone in both modes; no theme or mod sets it.
 * The options: the bars (Transport, Status bar, their order), the sides (as Panel: Choose Sides had
 * them) and the shapes, each a row of option buttons with its values ascending left to right. Each applies at once: the shapes redraw Bitwig, the sides and bars build the
 * windows again. Not part of the API.
 */
final class InterfaceOptions {
    private static final Settings STORE = Registry.LOG.settings();

    static final String MODE_KEY = "interface_options";
    static final int FROM_THEME = 0, CUSTOM = 1;
    /** The user's values while Custom: {@code custom.<theme key>}, as the theme key's text. */
    private static final String CUSTOM_PREFIX = "custom.";
    private static final String BARS = "bars";
    /** Bitwig's button shading as a gradient amount: its buttons shade white over black at 60/255 alpha. */
    static final double BUTTONS_BITWIG = 60.0 / 255;
    /** The rounded frames that become pills while Pill roundness is on, in units: above every button height Bitwig has. */
    static final String PILL_HEIGHT = "24";

    /** One option set by a theme key: its control ID, label, the label and theme value of each choice, and Bitwig's value. */
    enum Option {
        TRACK_HEADERS("track_headers_side", "Track headers side", "sides.track-headers", "left",
                new String[] {"Left", "Right"}, "left", "right"),
        TRACK_CONTROLS("track_controls_side", "Track controls side", "sides.track-controls", "right",
                new String[] {"Left", "Right"}, "left", "right"),
        TRACK_COLOUR_BAR("track_colour_bar_side", "Track colour bar side", "sides.track-colour-bar", "left",
                new String[] {"Left", "Right"}, "left", "right"),
        INSPECTOR("inspector_side", "Inspector side", "sides.inspector", "left",
                new String[] {"Left", "Right"}, "left", "right"),
        BROWSER("browser_side", "Browser panel side", "sides.browser", "right",
                new String[] {"Left", "Right"}, "left", "right"),
        // Stepped (a slider of steps): the shapes' scales, and the looks below.
        CORNER_ROUNDNESS("corner_roundness", "Corner roundness", "radius.scale", "1",
                new String[] {"Square", "50%", "75%", "100%", "125%", "150%", "200%", "250%", "300%"},
                "0", "0.5", "0.75", "1", "1.25", "1.5", "2", "2.5", "3"),
        PILL_BUTTONS("pill_buttons", "Pill buttons", "pill.max-height", "0",
                new String[] {"Off", "Up to 16", "Up to 20", "Up to 24", "Up to 32"}, "0", "16", "20", "24", "32"),
        // Pill roundness: Off is no pills (Bitwig's); on, the rounded frames up to PILL_HEIGHT units (Pill buttons' key,
        // which the user no longer sets: Bitwig's button heights all fall between 16 and 20 units) round by the step.
        // Steps from 40%: below about 30% a pill's radius is no more than Bitwig's own on its buttons, so nothing shows.
        PILL_ROUNDNESS("pill_roundness", "Pill buttons", "pill.roundness", "0",
                new String[] {"Off", "40%", "55%", "70%", "85%", "Full"}, "0", "0.4", "0.55", "0.7", "0.85", "1"),
        TRANSPORT_OUTLINES("transport_outlines", "Transport bar outlines", "outlines.header", "true",
                new String[] {"Off", "On"}, "false", "true"),
        BOTTOM_BAR_OUTLINES("bottom_bar_outlines", "Bottom bar outlines", "outlines.footer", "true",
                new String[] {"Off", "On"}, "false", "true"),
        // The looks: Original is Bitwig's own (ThemeKeys.ORIGINAL), the 100% step; the number is Original's amount, so the
        // other steps are percentages of it. Measured in Bitwig: every knob style's gradient is 0.2; its buttons shade
        // white over black at 60/255 alpha (Knob Emboss Highlight and Shadow), as a gradient of 0.235 here; its panels
        // (Panel Sink, Panel Body) are transparent, so flat: Panel shading's Original is its 0% step, and its other
        // steps are shares of Bitwig's button shading instead.
        KNOB_SHADING("knob_shading", "Knob shading", ThemeKeys.KNOB_SHADING, "knob.default.gradient", 0.2,
                new String[] {"0%", "25%", "50%", "75%", "100%", "150%", "200%", "300%", "400%", "500%"},
                "0", "0.05", "0.1", "0.15", ThemeKeys.ORIGINAL, "0.3", "0.4", "0.6", "0.8", "1"),
        RING_THICKNESS("ring_thickness", "Ring thickness", ThemeKeys.RING_THICKNESS, null, 1,
                new String[] {"50%", "75%", "100%", "125%", "150%", "175%", "200%"}, "0.5", "0.75", ThemeKeys.ORIGINAL, "1.25", "1.5", "1.75", "2"),
        BUTTON_SHADING("button_shading", "Button shading", ThemeKeys.BUTTON_SHADING, "frame.Button.gradient", BUTTONS_BITWIG,
                new String[] {"0%", "25%", "50%", "75%", "100%", "150%", "200%", "300%", "400%"},
                "0", "0.05882", "0.11765", "0.17647", ThemeKeys.ORIGINAL, "0.35294", "0.47059", "0.70588", "0.94118"),
        // Panel shading in shares of Bitwig's button shading (BUTTONS_BITWIG = 100%): Bitwig's panels are flat, so 0%
        // is Bitwig's own. The names before (amounts): Faint 0.08 -> 25%, Subtle 0.15 -> 75%, Medium 0.25 -> 100%,
        // Strong 0.35 -> 150%, Heavy 0.5 -> 200%, Deep 0.7 -> 300% (the nearest step).
        PANEL_SHADING("panel_shading", "Panel shading", ThemeKeys.PANEL_SHADING, "frame.Panel Sink.gradient", 0,
                new String[] {"0%", "25%", "50%", "75%", "100%", "150%", "200%", "300%"},
                ThemeKeys.ORIGINAL, "0.05882", "0.11765", "0.17647", "0.23529", "0.35294", "0.47059", "0.70588"),
        OUTLINE_WEIGHT("outline_weight", "Outline weight", ThemeKeys.OUTLINE_WEIGHT, null, 1,
                new String[] {"None", "100%", "200%", "300%"}, "0", ThemeKeys.ORIGINAL, "2", "3"),
        // Not a theme key of its own: on, Button shading's amount applies inverted (values()), lit from below.
        PRESSED_IN("pressed_in_buttons", "Pressed-in buttons", "buttons.pressed-in", "false",
                new String[] {"Off", "On"}, "false", "true");

        /** The sides, then the shapes (which were dropdowns with "From theme" first before 0.4.0-dev.7). */
        static final List<Option> SIDES = List.of(TRACK_HEADERS, TRACK_CONTROLS, TRACK_COLOUR_BAR, INSPECTOR, BROWSER);
        static final List<Option> SHAPES = List.of(CORNER_ROUNDNESS, PILL_BUTTONS, PILL_ROUNDNESS, TRANSPORT_OUTLINES, BOTTOM_BAR_OUTLINES);
        static final List<Option> LOOKS = List.of(KNOB_SHADING, RING_THICKNESS, BUTTON_SHADING, PANEL_SHADING, OUTLINE_WEIGHT);
        /** The options shown as a slider of steps (Framework: Settings' steps control); the rest are option buttons. */
        static final List<Option> STEPPED = List.of(CORNER_ROUNDNESS, PILL_ROUNDNESS,
                KNOB_SHADING, RING_THICKNESS, BUTTON_SHADING, PANEL_SHADING, OUTLINE_WEIGHT);

        final String id, label, key, bitwigs;
        final String[] labels, values;
        /** A look's per-style key shown when its own key isn't set (null: none), and Original's number (NaN: none). */
        final String styleKey;
        final double original;

        Option(String id, String label, String key, String bitwigs, String[] labels, String... values) {
            this(id, label, key, bitwigs, null, Double.NaN, labels, values);
        }

        /** A look: Original (Bitwig's own) is its value for nothing set. */
        Option(String id, String label, String key, String styleKey, double original, String[] labels, String... values) {
            this(id, label, key, ThemeKeys.ORIGINAL, styleKey, original, labels, values);
        }

        private Option(String id, String label, String key, String bitwigs, String styleKey, double original, String[] labels, String[] values) {
            this.id = id;
            this.label = label;
            this.key = key;
            this.bitwigs = bitwigs;
            this.styleKey = styleKey;
            this.original = original;
            this.labels = labels;
            this.values = values;
        }

        /** No Original button: Bitwig's value is a step at one end (Pill buttons' Off), or Bitwig has none (pills are ours). */
        static final int NO_BUTTON = Integer.MIN_VALUE;

        /**
         * A stepped option's Original button: the step it stands for where Original is on the scale (its
         * ThemeKeys.ORIGINAL value, or Corner roundness' 100%), Steps.OWN where Original is the last value and
         * not a step, or NO_BUTTON.
         */
        int button() {
            return NO_BUTTON; // Original is the 100% step on every scale (Panel shading: its 0% step)
        }

        /** A stepped option's steps: its labels, without the last (Original) where Original isn't a step. */
        String[] steps() {
            return button() == bml.preferences.Steps.OWN ? java.util.Arrays.copyOf(labels, labels.length - 1) : labels;
        }

        /** With an own-value Original: the step nearest Original's number (where the slider sits), else the second. */
        int ownStep() {
            if (Double.isNaN(original)) return 1;
            int best = 0;
            for (int i = 1; i < values.length - 1; i++)
                if (Math.abs(Double.parseDouble(values[i]) - original) < Math.abs(Double.parseDouble(values[best]) - original)) best = i;
            return best;
        }

        /** The values in the order the dropdowns before 0.4.0-dev.7 listed them (the outlines were On, Off). */
        String[] earlierValues() {
            if (this == PILL_ROUNDNESS) return new String[] {"0.25", "0.5", "0.75", "1"}; // before Off was its first step
            return this == TRANSPORT_OUTLINES || this == BOTTOM_BAR_OUTLINES ? new String[] {"true", "false"} : values;
        }

        /** The choice that shows a value: the same text, else the nearest number, else Bitwig's. */
        int index(String value) {
            String v = value == null ? bitwigs : value.trim();
            for (int i = 0; i < values.length; i++) if (values[i].equalsIgnoreCase(v)) return i;
            try {
                double d = Double.parseDouble(v);
                int best = -1;
                double gap = Double.MAX_VALUE;
                for (int i = 0; i < values.length; i++) {
                    double n = values[i].equals(ThemeKeys.ORIGINAL) ? original : Double.parseDouble(values[i]);
                    if (Double.isNaN(n)) continue;
                    double g = Math.abs(n - d);
                    if (g < gap) {
                        gap = g;
                        best = i;
                    }
                }
                if (best >= 0) return best;
            } catch (NumberFormatException notNumber) {
                // not a number (or a choice that isn't): Bitwig's
            }
            return index(bitwigs);
        }
    }

    // The bars: three choices (transport, status bar, their order when on one side), each 0 or 1.
    private static final String TRANSPORT_ID = "transport_position";    // 0 Top (Bitwig's), 1 Bottom
    private static final String STATUS_BAR_ID = "status_bar_position";  // 0 Top, 1 Bottom (Bitwig's)
    private static final String BARS_ORDER_ID = "bars_order";           // 0 Original (transport first), 1 Flipped
    private static final int TOP = 0, BOTTOM = 1;
    private static final int[] BITWIGS = {TOP, BOTTOM, 0};

    private static final String READABLE_TEXT_ID = "readable_text";
    private static volatile boolean readableText;

    private static volatile int mode;
    /** The user's values while Custom, by theme key (bars: the rows in order). */
    private static final Map<String, String> custom = new ConcurrentHashMap<>();

    static {
        ChoosePanelSides.STORE.getClass(); // Panel: Choose Sides' choices are carried over first (SidesStore)
        if (STORE.get(MODE_KEY, null) == null) firstRun();
        int m = STORE.getInt(MODE_KEY, FROM_THEME);
        mode = m == CUSTOM ? CUSTOM : FROM_THEME;
        migrate();
        for (Option o : Option.values()) {
            String v = STORE.get(CUSTOM_PREFIX + o.key, null);
            String value = v == null || v.isBlank() ? o.bitwigs : v.trim();
            if (Option.STEPPED.contains(o) && !List.of(o.values).contains(value)) {
                value = o.values[o.index(value)]; // a step since removed or moved: the nearest step
                STORE.put(CUSTOM_PREFIX + o.key, value);
            }
            custom.put(o.key, value);
        }
        for (String gone : List.of("menu_corners", CUSTOM_PREFIX + "menu.radius")) STORE.remove(gone); // Menu corners, removed
        String bars = STORE.get(CUSTOM_PREFIX + BARS, null);
        custom.put(BARS, bars == null || bars.isBlank() ? String.join(",", Ui.STOCK_ROWS) : bars.trim());
        publish();
    }

    /**
     * Choices saved by earlier versions, in today's terms. Pill buttons (its height) folded into Pill roundness: Off
     * there is Pill roundness Off. Button shading's Pressed-in (a negative amount) is the Pressed-in buttons row.
     */
    private static void migrate() {
        String pills = STORE.get(CUSTOM_PREFIX + Option.PILL_BUTTONS.key, null);
        if (pills != null) {
            double height = number(pills, 0);
            if (!(height > 0)) STORE.put(CUSTOM_PREFIX + Option.PILL_ROUNDNESS.key, "0");
            else if (number(STORE.get(CUSTOM_PREFIX + Option.PILL_ROUNDNESS.key, null), 0) <= 0)
                STORE.put(CUSTOM_PREFIX + Option.PILL_ROUNDNESS.key, "0.8"); // on, at the old default
            STORE.remove(CUSTOM_PREFIX + Option.PILL_BUTTONS.key);
        }
        String readable = STORE.get(CUSTOM_PREFIX + "text.readable", null); // once one of the options Custom unlocks
        if (readable != null) {
            if (STORE.get(READABLE_TEXT_ID, null) == null) STORE.putBoolean(READABLE_TEXT_ID, readable.trim().equalsIgnoreCase("true"));
            STORE.remove(CUSTOM_PREFIX + "text.readable");
        }
        readableText = STORE.getBoolean(READABLE_TEXT_ID, false);
        String buttons = STORE.get(CUSTOM_PREFIX + Option.BUTTON_SHADING.key, null);
        if (buttons != null && number(buttons, 0) < 0) {
            STORE.put(CUSTOM_PREFIX + Option.PRESSED_IN.key, "true");
            STORE.put(CUSTOM_PREFIX + Option.BUTTON_SHADING.key, String.valueOf(-number(buttons, 0)));
        }
    }

    private static double number(String text, double fallback) {
        if (text == null) return fallback;
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException notNumber) {
            return fallback;
        }
    }

    /** The mode in the system property other frameworks read (OptionsMode). */
    static void publish() {
        System.setProperty(OptionsMode.PROPERTY, mode == CUSTOM ? "custom" : "theme");
    }

    /** OptionsMode.keepCustom: Custom with the values in effect, and the settings page shown again. */
    static void keepCustom(String why) {
        if (mode == CUSTOM) return;
        Registry.LOG.log("interface: options Custom, so nothing moves: " + why);
        setMode(CUSTOM);
        showAgain();
    }

    private InterfaceOptions() {
    }

    /**
     * The first start with "Appearance options": choices made with the earlier options (the sides,
     * Choose Sides' included; the bars once changed; a shape not at "From theme") are kept by starting
     * in Custom with them, so nothing moves; without any, it starts From theme. The earlier keys are removed.
     */
    private static void firstRun() {
        Map<String, String> earlier = new HashMap<>();
        for (Option o : Option.SIDES) {
            String v = STORE.get(o.id, null);
            STORE.remove(o.id);
            if (v == null) continue;
            String side = v.trim().equals("1") ? "right" : v.trim().equals("0") ? "left" : null;
            if (side != null && !side.equals(o.bitwigs)) earlier.put(o.key, side);
        }
        for (Option o : Option.SHAPES) {
            int c = STORE.getInt(o.id, 0); // 0 was "From theme"
            STORE.remove(o.id);
            String[] was = o.earlierValues();
            if (c > 0 && c <= was.length) earlier.put(o.key, was[c - 1]);
        }
        if (STORE.getBoolean("bars_chosen", false)) {
            int[] b = {bit(TRANSPORT_ID, TOP), bit(STATUS_BAR_ID, BOTTOM), bit(BARS_ORDER_ID, 0)};
            earlier.put(BARS, String.join(",", order(b)));
        }
        for (String old : List.of(TRANSPORT_ID, STATUS_BAR_ID, BARS_ORDER_ID, "bars_chosen")) STORE.remove(old);
        if (earlier.isEmpty()) {
            STORE.putInt(MODE_KEY, FROM_THEME);
            Registry.LOG.log("interface: options From theme (no earlier choices)");
            return;
        }
        for (Option o : Option.values()) STORE.put(CUSTOM_PREFIX + o.key, earlier.getOrDefault(o.key, o.bitwigs));
        STORE.put(CUSTOM_PREFIX + BARS, earlier.getOrDefault(BARS, String.join(",", Ui.STOCK_ROWS)));
        STORE.putInt(MODE_KEY, CUSTOM);
        Registry.LOG.log("interface: options Custom, keeping the earlier choices " + earlier);
    }

    private static int bit(String key, int fallback) {
        int v = STORE.getInt(key, fallback);
        return v == 0 || v == 1 ? v : fallback;
    }

    // ---------- What the rest of the framework reads ----------

    /** The user's values by theme key while Custom (every option's); none From theme. The bars are barOrder. */
    static Map<String, String> values() {
        Map<String, String> all = new HashMap<>();
        if (mode != CUSTOM) return all;
        for (Option o : Option.values()) if (o != Option.PRESSED_IN) all.put(o.key, custom.getOrDefault(o.key, o.bitwigs));
        boolean pills = number(all.get(Option.PILL_ROUNDNESS.key), 0) > 0; // Pill roundness Off: no pills
        all.put(Option.PILL_BUTTONS.key, pills ? PILL_HEIGHT : "0");
        if ("true".equalsIgnoreCase(custom.get(Option.PRESSED_IN.key))) { // Button shading inverted: the same amount, lit from below
            String b = all.get(Option.BUTTON_SHADING.key);
            double amount = b == null || ThemeKeys.ORIGINAL.equalsIgnoreCase(b) ? BUTTONS_BITWIG : Math.abs(number(b, BUTTONS_BITWIG));
            all.put(Option.BUTTON_SHADING.key, String.valueOf(-amount));
        }
        return all;
    }

    /** The user's bar order while Custom, or null From theme. */
    static List<String> barOrder() {
        if (mode != CUSTOM) return null;
        String text = custom.get(BARS);
        return Ui.rows("the Appearance options", List.of((text == null ? "" : text).split(",")));
    }

    /** The rows top to bottom for the three choices (transport, status bar, their order when on one side). */
    static List<String> order(int[] b) {
        String h = Interface.HEADER, m = Interface.MAIN, f = Interface.FOOTER;
        if (b[0] == TOP && b[1] == BOTTOM) return List.of(h, m, f);
        if (b[0] == BOTTOM && b[1] == TOP) return List.of(f, m, h);
        if (b[0] == TOP) return b[2] == 0 ? List.of(h, f, m) : List.of(f, h, m);
        return b[2] == 0 ? List.of(m, h, f) : List.of(m, f, h);
    }

    /** The three choices for an order (null: Bitwig's). Every order of the three rows is one of them. */
    static int[] choices(List<String> order) {
        if (order == null) return BITWIGS.clone();
        int h = order.indexOf(Interface.HEADER), m = order.indexOf(Interface.MAIN), f = order.indexOf(Interface.FOOTER);
        int transport = h < m ? TOP : BOTTOM, status = f < m ? TOP : BOTTOM;
        return new int[] {transport, status, transport == status && f < h ? 1 : 0};
    }

    /** The bars choices shown: the order in effect (the user's while Custom). */
    private static int[] shownBars() {
        try {
            return choices(Ui.inEffect());
        } catch (Throwable failure) {
            return BITWIGS.clone();
        }
    }

    /** An option's choice shown: the value in effect (the user's while Custom). */
    private static int shown(Option o) {
        try {
            if (o == Option.PRESSED_IN) // Custom: the user's; From theme: whether the theme's button shading is inverted
                return custom() ? o.index(custom.get(o.key)) : number(ThemeKeys.effective(Option.BUTTON_SHADING.key), 0) < 0 ? 1 : 0;
            if (o == Option.PILL_ROUNDNESS) {
                if (!(number(ThemeKeys.effective(Option.PILL_BUTTONS.key), 0) > 0)) return 0; // no pills: Off
                String r = ThemeKeys.effective(o.key);
                int i = o.index(r == null ? "0.8" : r); // a theme without pill.roundness: ThemeKeys' 0.8
                return Math.max(1, i);
            }
            String v = ThemeKeys.effective(o.key);
            if (o == Option.BUTTON_SHADING && v != null && number(v, 0) < 0) v = String.valueOf(-number(v, 0)); // pressed-in: its amount
            if (v == null && o.styleKey != null) v = ThemeKeys.effective(o.styleKey); // a look the theme sets per style
            return o.index(v);
        } catch (Throwable failure) {
            return o.index(o.bitwigs);
        }
    }

    /** Readable text, as the user set it: no theme, mod or mode changes it. */
    static boolean readableText() {
        return readableText;
    }

    private static void setReadableText(boolean next) {
        if (next == readableText) return;
        readableText = next;
        STORE.putBoolean(READABLE_TEXT_ID, next);
        Registry.LOG.log("interface: readable text " + (next ? "on" : "off"));
        ReadableText.turn(next);
        Shapes.redrawSoon();
    }

    static boolean custom() {
        return mode == CUSTOM;
    }

    /** The open Settings page shows the options again (their values and whether they can be changed). */
    static void showAgain() {
        try {
            Preferences.refreshSettings();
        } catch (Throwable failure) {
            Registry.LOG.log("interface: the options were not shown again", failure);
        }
    }

    // ---------- Settings ----------

    /**
     * Settings > Appearance, a full page Framework: Themes shares (the same page ID and label; neither
     * framework needs the other). Its sections without headings, by position, with dividers:
     * Themes' theme folders (100) and theme (200), Appearance options (300), divider (400), Themes'
     * fonts and icons (500), divider (600), Readable text (650), divider (675), the bars, sides and shapes (700), divider (725), the looks with
     * their preview card (750), divider (800), the panel scales (900, PanelScales). A divider
     * shows only between two sections, so either framework alone lays out without a stray one.
     */
    static final String APPEARANCE = "appearance", APPEARANCE_LABEL = "Appearance";

    static Page appearance(Preferences preferences) {
        Page page = preferences.fullPage(APPEARANCE, APPEARANCE_LABEL);
        preferences.divider(page, "after_theme", 400);
        preferences.divider(page, "after_theme_files", 600);
        preferences.divider(page, "after_interface", 800);
        return page;
    }

    static void declare(Preferences preferences) {
        Page page = appearance(preferences);
        Section mode = preferences.section(page, "interface_options", 300);
        preferences.choice(MODE_KEY, "Appearance options", "From theme", "Custom")
                   .in(mode)
                   .value(() -> InterfaceOptions.mode, InterfaceOptions::setMode)
                   .hint("From theme follows the theme; Custom lets you set the options below");
        Section text = preferences.section(page, "text", 650);
        preferences.choice(READABLE_TEXT_ID, "Readable text", "Off", "On")
                   .in(text)
                   .value(() -> readableText ? 1 : 0, c -> setReadableText(c == 1))
                   .hint("Makes text and icons lighter or darker where they are hard to read; can slow drawing slightly");
        preferences.divider(page, "after_text", 675);
        // The window: the bars and the panels' sides; then the tracks; then everything the preview card shows.
        Section section = preferences.section(page, "interface", 700);
        preferences.choice(TRANSPORT_ID, "Transport", "Top", "Bottom")
                   .in(section)
                   .value(() -> shownBars()[0], c -> setBars(0, c))
                   .enabled(InterfaceOptions::custom)
                   .hint("The edge of the window the transport bar sits at");
        preferences.choice(STATUS_BAR_ID, "Status bar", "Top", "Bottom")
                   .in(section)
                   .value(() -> shownBars()[1], c -> setBars(1, c))
                   .enabled(InterfaceOptions::custom)
                   .hint("The edge of the window the status bar sits at");
        preferences.choice(BARS_ORDER_ID, "Transport / status bar order", "Original", "Flipped")
                   .in(section)
                   .value(() -> shownBars()[2], c -> setBars(2, c))
                   .enabled(() -> custom() && shownBars()[0] == shownBars()[1]) // only matters with both on one side
                   .hint("Which bar comes first when both are on the same side");
        option(preferences, section, Option.INSPECTOR);
        option(preferences, section, Option.BROWSER);
        preferences.divider(page, "before_tracks", 710);
        Section tracks = preferences.section(page, "tracks", 715);
        option(preferences, tracks, Option.TRACK_HEADERS);
        option(preferences, tracks, Option.TRACK_CONTROLS);
        option(preferences, tracks, Option.TRACK_COLOUR_BAR);
        preferences.divider(page, "before_looks", 725);
        Section looks = preferences.section(page, "looks", 750); // the shapes, outlines and shading, beside the card
        stepped(preferences, looks, Option.CORNER_ROUNDNESS);
        stepped(preferences, looks, Option.PILL_ROUNDNESS); // Pill buttons: its Off is no pills
        stepped(preferences, looks, Option.OUTLINE_WEIGHT);
        option(preferences, looks, Option.TRANSPORT_OUTLINES);
        option(preferences, looks, Option.BOTTOM_BAR_OUTLINES);
        preferences.divider(looks, "looks_shading"); // up to the controls' edge, clear of the card
        stepped(preferences, looks, Option.PANEL_SHADING);
        option(preferences, looks, Option.PRESSED_IN); // above Button shading, which it turns the other way up
        stepped(preferences, looks, Option.BUTTON_SHADING);
        stepped(preferences, looks, Option.KNOB_SHADING);
        stepped(preferences, looks, Option.RING_THICKNESS);
        preferences.preview(looks, LookPreviews::card); // one card beside every row of the section
    }

    private static bml.preferences.Choice option(Preferences preferences, Section section, Option o) {
        return preferences.choice(o.id, o.label, o.labels)
                          .in(section)
                          .value(() -> shown(o), c -> set(o, c))
                          .enabled(o == Option.TRANSPORT_OUTLINES || o == Option.BOTTOM_BAR_OUTLINES
                                   ? () -> custom() && shown(Option.OUTLINE_WEIGHT) > 0 // Outline weight None: no outlines to keep
                                   : InterfaceOptions::custom)
                          .hint(hint(o));
    }

    /**
     * A slider of steps (Framework: Settings' steps control), as Bitwig's Block size row. The value stored is
     * the theme key's text, as with the option buttons, so earlier choices show on the step of that value.
     */
    private static bml.preferences.Steps stepped(Preferences preferences, Section section, Option o) {
        int button = o.button();
        int original = o.values.length - 1; // where Original is the last value (an own-value button)
        bml.preferences.Steps steps = preferences.steps(o.id, o.label, o.steps())
                .in(section)
                .value(() -> {
                    int i = shown(o);
                    return button == bml.preferences.Steps.OWN && i == original ? bml.preferences.Steps.OWN : i;
                }, c -> set(o, c == bml.preferences.Steps.OWN ? original : c))
                .enabled(InterfaceOptions::custom)
                .hint(hint(o));
        if (button == bml.preferences.Steps.OWN) steps.button("Original", button).ownStep(o.ownStep());
        else if (button != Option.NO_BUTTON) steps.button("Original", button);
        return steps;
    }

    /** Each option's hover tooltip: one line, sentence case, no full stop. */
    static String hint(Option o) {
        return switch (o) {
            case TRACK_HEADERS -> "The side of the arranger the track headers sit on";
            case TRACK_CONTROLS -> "Where each track header's meter, arm, solo and mute go";
            case TRACK_COLOUR_BAR -> "Which side of each track header its colour bar is on";
            case INSPECTOR -> "The side of the window the Inspector is on";
            case BROWSER -> "The side of the window the Browser panel is on";
            case CORNER_ROUNDNESS -> "How round frames are; large surfaces round more than small controls";
            case PILL_BUTTONS -> "Rounded frames up to this height become pills";
            case PILL_ROUNDNESS -> "Rounds buttons into pills; Full is a half circle, Off leaves them as they are";
            case PRESSED_IN -> "Button shading applied the other way up, so buttons look pressed in";
            case TRANSPORT_OUTLINES -> "Outlines around the buttons in the transport bar";
            case BOTTOM_BAR_OUTLINES -> "Outlines around the buttons in the bottom bar";
            case KNOB_SHADING -> "The shading on every knob's body; 100% is Bitwig's own";
            case RING_THICKNESS -> "The thickness of every knob's value ring";
            case BUTTON_SHADING -> "The shading on buttons, including the toolbar's menu buttons; 100% is Bitwig's own";
            case PANEL_SHADING -> "The shading on Bitwig's panel bodies, as strong as Bitwig shades its buttons at 100%; 0% is Bitwig's own";
            case OUTLINE_WEIGHT -> "The thickness of every outlined frame's outline; None takes every outline off, buttons' and panels' too";
        };
    }

    /** From theme or Custom. Custom starts from the values in effect; From theme applies the theme's again. */
    private static void setMode(int next) {
        if (next != FROM_THEME && next != CUSTOM) return;
        STORE.putInt(MODE_KEY, next);
        if (next == mode) return;
        if (next == CUSTOM) {
            for (Option o : Option.values()) {
                if (Option.LOOKS.contains(o) || o == Option.PILL_ROUNDNESS || o == Option.PRESSED_IN) {
                    keep(o.key, o.values[shown(o)]); // a look (and the pills, pressed-in): the choice shown, as near as the choices come
                    continue;
                }
                String v = ThemeKeys.effective(o.key);
                keep(o.key, v == null || v.isBlank() ? o.bitwigs : v);
            }
            List<String> bars = Ui.inEffect();
            keep(BARS, String.join(",", bars == null ? Ui.STOCK_ROWS : bars));
        }
        mode = next;
        publish();
        Registry.LOG.log("interface: options " + (next == CUSTOM ? "Custom" : "From theme"));
        ThemeKeys.valuesChanged();
        OptionsMode.fire(); // other frameworks' options follow (Themes' fonts and icons)
    }

    private static void keep(String key, String value) {
        custom.put(key, value.trim());
        STORE.put(CUSTOM_PREFIX + key, value.trim());
    }

    private static void set(Option o, int choice) {
        if (!custom() || choice < 0 || choice >= o.values.length) return;
        if (o.values[choice].equalsIgnoreCase(custom.get(o.key))) return;
        keep(o.key, o.values[choice]);
        ThemeKeys.valuesChanged();
    }

    /** One of the bars options changed (Custom only): the windows are built again if the order changed. */
    private static void setBars(int which, int choice) {
        if (!custom() || (choice != 0 && choice != 1)) return;
        int[] next = shownBars().clone();
        if (next[which] == choice) return; // no change
        next[which] = choice;
        keep(BARS, String.join(",", order(next)));
        ThemeKeys.valuesChanged();
    }
}
