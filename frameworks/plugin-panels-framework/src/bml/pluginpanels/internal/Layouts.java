package bml.pluginpanels.internal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shell files: the shells in the shell folders ({@link Components#panels()}) and the user's choice per
 * plug-in ({@link #used}), read again
 * when a file's size or time changes, so an edited file applies the next time Bitwig builds the
 * plug-in's page, or at once after a change made in Bitwig ({@link Panels#refreshOpen()}). A file holds one layout object, or {@code {"layouts": [...]}},
 * and may name the shell ({@code "name"}, shown on the Shells page). A file that can't be read is
 * skipped and logged; the others still work. The format is described in the framework's README.
 */
final class Layouts {
    static final String[] KINDS = { "knob", "dropdown", "options", "toggle", "value", "number", "slider", "meter", "text", "row", "envelope", "spacer", "canvas", "box", "line", "page", "button", "view" };
    static final List<String> KNOB_SIZES = List.of("tiny", "small", "normal", "large", "huge");

    /**
     * Placement: {@code align} / {@code valign} place an item in the space its column or row gives it,
     * or on a column / row all its items (-1: Bitwig's default). On a row, {@code gap} is the space
     * between its items and {@code alignKnobs} lines its knobs up (labels on one line, knob centres
     * on one line). {@code padding}: on a column or row, the space inside its edges [left, right, top,
     * bottom], inside its {@code width}; null when absent (none).
     */
    record Place(float align, float valign, long gap, boolean alignKnobs, long[] padding) {
        /** Left plus right padding. */
        long across() {
            return padding == null ? 0 : padding[0] + padding[1];
        }
    }

    /** Text style: a theme font ("Bold", or "Bold 16" for that font at size 16) and a colour (a theme colour name or #rrggbb). */
    record Text(String font, String colour) {
        static final Text NONE = new Text("", "");

        Text or(Text fallback) {
            return new Text(font.isEmpty() ? fallback.font : font, colour.isEmpty() ? fallback.colour : colour);
        }
    }

    /**
     * One element: a control ({@code ref} names its parameter, or the meter's source), a text
     * ({@code ref} is the text) or a row ({@code children} side by side).
     */
    /**
     * How a value is shown (display only: the plug-in keeps its own values). Kind "" is the plug-in's
     * own text; "percent"; "range" (the normalised value mapped to lo..hi, along {@code scale} when it has a
     * curve or points, else linearly, with decimals and a unit); "map" (the text of the nearest listed value).
     * {@code prefix} and {@code suffix} go around the plug-in's own text ({@code {"text": "plugin", ...}}).
     */
    record Format(String kind, double lo, double hi, int decimals, String unit, List<Choice> map, String prefix, String suffix, ValueMap scale) {
        static final Format PLUGIN = new Format("", 0, 1, 0, "", List.of());

        Format(String kind, double lo, double hi, int decimals, String unit, List<Choice> map) {
            this(kind, lo, hi, decimals, unit, map, "", "", null);
        }

        /** Whether anything is shown other than the plug-in's own text as it is. */
        boolean changesText() {
            return !kind.isEmpty() || !prefix.isEmpty() || !suffix.isEmpty();
        }

        /** {@code text} with the prefix and suffix. */
        String around(String text) {
            return prefix.isEmpty() && suffix.isEmpty() ? text : prefix + text + suffix;
        }
    }

    /** A named value (normalised 0..1): a preset in a dropdown, or an entry of a value map. */
    record Choice(String name, double value) {
    }

    /**
     * One of a control's {@code alternatives}: while the parameter {@code param} is one of {@code values} (its
     * options by name; null: by {@code lo}..{@code hi}, normalised, both included), the control is bound to
     * {@code bind} instead of its own parameter. While it is, {@code mapping} (a value mapping, or null),
     * {@code typing} ("" for the default: "mapping" with a mapping, else "plugin") and {@code choices} (typed names on a
     * knob, presets on a dropdown) take the place of the control's own.
     */
    record Alternative(String param, List<String> values, double lo, double hi, String bind,
                       ValueMap mapping, String typing, List<Choice> choices) {
        /** The typing while this alternative is active. */
        String typingOrDefault() {
            return !typing.isEmpty() ? typing : mapping != null ? "mapping" : "plugin";
        }
    }

    /**
     * {@code size} is a theme knob size ("small", ...) or, as {@code knobPx}, an exact knob size in layout
     * units (0: not given). {@code hideLabel}: {@code "label": false}, no label at all.
     */
    /**
     * {@code values}: the control's value mapping, or null ({@link ValueMap}). {@code refresh} ("settle",
     * "none") and {@code typing} ("mapping", "plugin", "normalised"): the control's own, or "" for the
     * layout's. {@code press}: a parameter button's ("flip", "momentary"), else "". {@code snap}: what a knob lands on
     * when dragged ({@code snap}, {@link Snap}), or null. {@code field}: a number field's look ({@link Field}), else null.
     * {@code conditions}: when it shows and when it can be used ({@link Conditions}).
     */
    record Item(String kind, String ref, String label, boolean hideLabel, String icon, long iconSize, String style,
                String size, long knobPx, String knobStyle, Text labelText, Text valueText, Format format,
                List<Choice> choices, ValueMap values, String refresh, String typing, long width, long height,
                String background, Place place, List<Item> children, Envelope envelope, At at, Shape shape,
                List<Alternative> alternatives, String press, Snap snap, Field field, Map<String, ViewRole> roles,
                Conditions.Spec conditions) {
        Item(String kind, String ref, String label, boolean hideLabel, String icon, long iconSize, String style,
             String size, long knobPx, String knobStyle, Text labelText, Text valueText, Format format,
             List<Choice> choices, ValueMap values, String refresh, String typing, long width, long height,
             String background, Place place, List<Item> children, Envelope envelope, At at, Shape shape,
             List<Alternative> alternatives, String press, Snap snap, Field field, Map<String, ViewRole> roles) {
            this(kind, ref, label, hideLabel, icon, iconSize, style, size, knobPx, knobStyle, labelText, valueText, format, choices, values,
                    refresh, typing, width, height, background, place, children, envelope, at, shape, alternatives, press, snap, field, roles, Conditions.Spec.NONE);
        }

        /** This item with its {@code visible_if} and {@code enabled_if}. */
        Item when(Conditions.Spec conditions) {
            if (conditions == Conditions.Spec.NONE) return this;
            return new Item(kind, ref, label, hideLabel, icon, iconSize, style, size, knobPx, knobStyle, labelText, valueText, format,
                    choices, values, refresh, typing, width, height, background, place, children, envelope, at, shape, alternatives, press, snap, field, roles, conditions);
        }

        /** This item, standing on a canvas. */
        Item at(long x, long y) {
            return new Item(kind, ref, label, hideLabel, icon, iconSize, style, size, knobPx, knobStyle, labelText, valueText, format,
                    choices, values, refresh, typing, width, height, background, place, children, envelope, new At(x, y), shape, alternatives, press, snap, field, roles, conditions);
        }

        /** How a message names it: its kind and reference. */
        String what() {
            return ref.isEmpty() ? kind : kind + " '" + ref + "'";
        }
    }

    /**
     * A number field's look, as Bitwig's value fields have it: {@code look} "white" (the default), "normal" or
     * "display" (inside a display); {@code bar} the value bar (default on); {@code align} where the text stands
     * ({@code text_align}: 0 left, 0.5 centre, 1 right, the default); {@code edge} the edge the bar runs along
     * ({@code bar_edge}: "bottom", the default, or "top", painted lying down; "left", Bitwig's own upright strip);
     * {@code vertical} on a slider: an upright fader; on an option list: its buttons stacked (the default; "horizontal":
     * side by side). The item's own {@code align} keeps its meaning: where the field stands in its column.
     */
    record Field(String look, boolean bar, float align, boolean vertical, String edge) {
        static final List<String> EDGES = List.of("bottom", "top", "left");
        static final List<String> LOOKS = List.of("white", "normal", "display");
        static final List<String> ALIGNS = List.of("left", "center", "right");
    }

    /**
     * A number field's {@code look}, {@code bar} and {@code text_align}; a slider's {@code direction} ("horizontal",
     * the default: Bitwig's parameter row; "vertical": an upright fader); an option list's {@code direction}
     * ("vertical", the default: its buttons stacked; "horizontal": side by side). Other kinds take none of them.
     */
    private static Field field(Map<String, Object> o, String kind, String where) {
        if (o.containsKey("direction") && !kind.equals("slider") && !kind.equals("options"))
            throw new IllegalArgumentException(where + ": direction is for a slider or an option list");
        if (kind.equals("options")) {
            for (String k : List.of("look", "bar", "bar_edge", "text_align"))
                if (o.containsKey(k)) throw new IllegalArgumentException(where + ": " + k + " is for a number");
            String direction = choice(o.get("direction"), where + ".direction", List.of("horizontal", "vertical"));
            return new Field("", false, 0, !direction.equals("horizontal"), "");
        }
        if (kind.equals("slider")) {
            for (String k : List.of("look", "bar", "bar_edge", "text_align"))
                if (o.containsKey(k)) throw new IllegalArgumentException(where + ": " + k + " is for a number");
            String direction = choice(o.get("direction"), where + ".direction", List.of("horizontal", "vertical"));
            return direction.equals("vertical") ? new Field("", false, 0, true, "") : null;
        }
        if (!kind.equals("number")) {
            for (String k : List.of("look", "bar", "bar_edge", "text_align"))
                if (o.containsKey(k)) throw new IllegalArgumentException(where + ": " + k + " is for a number");
            return null;
        }
        String look = choice(o.get("look"), where + ".look", Field.LOOKS);
        Object bar = o.get("bar");
        if (bar != null && !(bar instanceof Boolean)) throw new IllegalArgumentException(where + ".bar: true or false");
        String align = choice(o.get("text_align"), where + ".text_align", Field.ALIGNS);
        String edge = choice(o.get("bar_edge"), where + ".bar_edge", Field.EDGES);
        return new Field(look.isEmpty() ? "white" : look, !Boolean.FALSE.equals(bar),
                align.equals("left") ? 0f : align.equals("center") ? 0.5f : 1f, false, edge.isEmpty() ? "bottom" : edge);
    }

    /** Where an item stands on its canvas: its top left corner, in layout units. */
    record At(long x, long y) {
    }

    /**
     * A box's frame colour ("" for none), the frame's width and the corner radius; a line has none of them
     * (its colour is the item's {@code color}). A box's fill is the item's {@code background}.
     */
    /** {@code sectionFill}: a band's, column's or row's background ({@link #sectionFills}), tinted by the mode as the layout's background. */
    record Shape(String frame, long frameWidth, long radius, boolean sectionFill) {
    }

    /** An envelope's keys, in the order its segments are drawn. */
    static final List<String> ENVELOPE_KEYS = List.of("delay", "attack", "hold", "decay", "sustain", "release");
    static final List<String> ENVELOPE_SCALES = List.of("linear", "log");

    /**
     * One part of an envelope: its key ("attack", ...), its parameter reference, and for a time its value
     * mapping (null: drawn by the normalised value). The mapping's unit is ms or s.
     */
    record Segment(String key, String ref, ValueMap values) {
        /** The time in seconds at normalised {@code n}, through the mapping. */
        double seconds(double n) {
            Double s = ValueMap.inUnit(values.display(n), values.unit.replace(" ", "").toLowerCase(Locale.ROOT), "s");
            return s == null ? 0 : s;
        }
    }

    /**
     * An envelope item: its segments in drawing order, whether times are on a log scale, whether the
     * breakpoints get dots, and its fill and display colours ("" for the defaults; display "none" for no
     * background). The line colour is the item's {@code color}.
     */
    record Envelope(List<Segment> segments, boolean log, boolean points, String fill, String display) {
        boolean has(String key) {
            return index(key) >= 0;
        }

        int index(String key) {
            for (int i = 0; i < segments.size(); i++) if (segments.get(i).key().equals(key)) return i;
            return -1;
        }

        /** A held level between decay and release: with sustain, or with release and no decay (an AR shape at full level). */
        boolean plateau() {
            return has("sustain") || (has("release") && !has("decay"));
        }
    }

    static final List<String> REFRESH = List.of("none", "settle");
    static final List<String> TYPING = List.of("plugin", "mapping", "normalised");

    /** A page of columns, and the items of its footer row under them; a layout without pages has one unnamed page. */
    record Page(String name, List<Column> columns, List<Item> footer) {
    }

    /** {@code width}: the column's fixed width in layout units (0: its content's). */
    record Column(String header, Text headerText, String background, boolean divider, long width, Place place, List<Item> items, Conditions.Spec conditions) {
    }

    /** Layout-wide text defaults. */
    record Texts(Text title, Text header, Text label, Text value) {
    }

    /**
     * Fixed heights of a knob cell's lines and of a column's header slot (0: their text's own), the
     * padding around the page (left, right, top, bottom), the gap above the footer row, whether the
     * plug-in's search field stays (it shows Bitwig's list while text is typed), and the share of
     * parameter references that must resolve (percent; under 100 a reference the plug-in lacks is left
     * out instead of failing the layout).
     */
    record Sizes(long headerHeight, long labelHeight, long valueHeight, long[] padding, long footerGap) {
    }

    record Layout(String source, String id, String vendor, String name, String format, long width, String background,
                  boolean dividers, long gap, Texts texts, boolean title, boolean toolbar, String chooser, boolean wrap,
                  List<Page> pages, Sizes sizes, boolean search, int minResolved, String refresh, String typing,
                  Stripe stripe, Modes modes, Toolbar bar, boolean fillHeight, List<String> warnings) {
        /**
         * With an {@code id}, the plug-in with that ID (the format's own: VST3 class ID, CLAP ID, VST2
         * unique ID); otherwise by name, and vendor and format where given.
         */
        boolean matches(Target plugin) {
            if (!id.isEmpty()) return id.equalsIgnoreCase(plugin.id());
            if (!name.equals("*") && !name.equalsIgnoreCase(plugin.name())) return false;
            if (!vendor.isEmpty() && !vendor.equalsIgnoreCase(plugin.vendor())) return false;
            return format.isEmpty() || format.equalsIgnoreCase(plugin.format());
        }

        /** How specific the match is: an ID 4; a name with vendor and format 3, with one of them 2, alone 1; "*" 0. */
        int specificity() {
            if (!id.isEmpty()) return 4;
            if (name.equals("*")) return 0;
            return 1 + (vendor.isEmpty() ? 0 : 1) + (format.isEmpty() ? 0 : 1);
        }
    }

    /** The accent stripe along the shell's top edge: a colour ("": the theme's "Knob Value Color") and a height in layout units. */
    record Stripe(String colour, long height) {
        static final long DEFAULT_HEIGHT = 2;
    }

    /**
     * Which of Bitwig's toolbar pieces stay: the page tabs (Parameters, Programs), the sidechain and
     * outputs buttons. The search field is the layout's {@code search}; the toolbar row itself is its
     * {@code toolbar}. The container button is never left out.
     */
    record Toolbar(boolean pages, boolean sidechain, boolean outputs, boolean right, String style, long size, long gap,
                   boolean list, List<String> order, String align, String background, boolean divider,
                   List<String> pagePieces) {
        /**
         * The Parameters tab: with the page tabs, and also whenever the sidechain or outputs button stays.
         * Those buttons open pages of the same switcher, so without the Parameters tab there would be no
         * way back to the shell.
         */
        boolean parametersTab() {
            return pages || sidechain || outputs;
        }

        static final long SIZE = 21; // Bitwig's row height (w3.MRY), its toolbar buttons' size
        static final long GAP = 2;
        /** The bar's buttons from the top: the default order (the container button at the bottom). */
        static final List<String> ORDER = List.of("layout", "list", "programs", "sidechain", "outputs", "spacer", "container");
        /** The entries an order can name; "pages" is short for "layout", "programs". */
        static final List<String> ORDER_ENTRIES = List.of("layout", "list", "programs", "sidechain", "outputs", "container", "spacer", "pages",
                "page_pieces");
        /** The page pieces a toolbar can hold ({@code page_pieces}), shown as one group in the given order. */
        static final List<String> PAGE_PIECES = List.of("previous", "next", "tabs", "menu");
        static final Toolbar ALL = new Toolbar(true, true, true, false, "", SIZE, GAP, false, ORDER, "top", "", false, List.of());
        static final Toolbar NONE = new Toolbar(false, false, false, false, "", SIZE, GAP, false, ORDER, "top", "", false, List.of());

        /** The bar's width added to the body: the buttons' size, the gap before the bar and, with a divider, the line and its gap. */
        long barWidth() {
            return right ? size + gap + (divider ? 1 + gap : 0) : 0;
        }
    }

    static final List<String> TOOLBAR_PARTS = List.of("pages", "sidechain", "outputs", "search", "position", "style", "size", "gap",
            "list", "order", "align", "background", "divider", "page_pieces");
    static final List<String> RIGHT_ONLY = List.of("style", "size", "gap", "list", "order", "align", "background", "divider");

    /** Where mode colours can show. */
    static final List<String> MODE_TARGETS = List.of("stripe", "knob_arc", "header", "divider", "background_tint", "envelope", "toolbar");

    /**
     * Mode colours: the parameter whose mode picks the colour, the colour of each mode by name (as written;
     * matched without regard to case), and the parts it shows on ({@link #MODE_TARGETS}).
     */
    /**
     * {@code colours}: per mode name, its colour per target ("" for every target in {@code apply});
     * {@code mix}: per target, the mode colour's share (1: exactly the mode colour), when the layout sets it.
     */
    record Modes(String param, Map<String, Map<String, String>> colours, List<String> apply, Map<String, Double> mix) {
        boolean applies(String target) {
            return apply.contains(target);
        }
    }

    private Layouts() {
    }

    /** A shell file as last read: its name, its layouts (or the reason it can't be used), kept while its size and time stay. */
    private record Cached(long size, long modified, String name, List<Layout> layouts, String error) {
    }

    private static final Map<Path, Cached> CACHE = new ConcurrentHashMap<>();

    /** A plug-in as shells match it: its name, vendor, format (VST2, VST3, CLAP) and its own ID in that format. */
    record Target(String name, String vendor, String format, String id) {
        Target {
            name = name == null ? "" : name.trim();
            vendor = vendor == null ? "" : vendor.trim();
            format = format == null ? "" : format.trim().toUpperCase(Locale.ROOT);
            id = id == null ? "" : id.trim();
        }

        static Target of(Plugin plugin) {
            return new Target(plugin.name(), plugin.vendor(), plugin.format(), plugin.pluginId());
        }
    }

    /** A layout that matches a plug-in, with the shell it is in. */
    record Candidate(Layout layout, Path file, String panel) {
    }

    /** Which matching layout is the best match: the most specific, then the shell's name, then its file's name. */
    private static final java.util.Comparator<Candidate> RULE = java.util.Comparator
            .comparingInt((Candidate c) -> -c.layout().specificity())
            .thenComparing(Candidate::panel, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(c -> c.file().getFileName().toString(), String.CASE_INSENSITIVE_ORDER);

    /** Every layout in the shell folders that matches the plug-in, best match first. */
    static List<Candidate> candidates(Target plugin, boolean report) {
        List<Candidate> out = new ArrayList<>();
        for (Path file : Components.panels()) {
            Cached c = cached(file);
            if (c.error != null) {
                if (report) Panels.report("file:" + file + ":" + c.error, "shell " + file.getFileName() + " skipped: " + c.error, null);
                continue;
            }
            for (Layout layout : c.layouts) if (layout.matches(plugin)) out.add(new Candidate(layout, file, c.name));
        }
        out.sort(RULE);
        return out;
    }

    /** What a plug-in uses: a layout (or null for Bitwig's own page) and the note the Panels page shows, if any. */
    record Used(Candidate candidate, String note) {
    }

    /**
     * What the plug-in uses. The user's choice for its ID (Shells page): None (Bitwig's own page), or a
     * shell file, from which its first layout that matches the plug-in is used (else its first
     * layout). Without a choice, or when the chosen file is gone or can't be used, the best match in
     * the shell folders (with a note in the second case).
     */
    static Used used(Target plugin, boolean report) {
        String choice = Components.choice(plugin);
        if (Components.NONE.equals(choice)) return new Used(null, "");
        if (choice != null) {
            Path file = Path.of(choice);
            Cached c = Files.isRegularFile(file) ? cached(file) : null;
            if (c != null && c.error == null && !c.layouts.isEmpty()) {
                Layout pick = c.layouts.get(0);
                for (Layout l : c.layouts) if (l.matches(plugin)) {
                    pick = l;
                    break;
                }
                return new Used(new Candidate(pick, file, c.name), "");
            }
            String why = c == null ? "is missing" : "can't be used" + (c.error == null ? "" : ": " + c.error);
            List<Candidate> best = candidates(plugin, report);
            String note = "The chosen shell " + file.getFileName() + " " + why + "; "
                    + (best.isEmpty() ? "Bitwig's own page is shown" : best.get(0).panel() + " is used") + " until another is chosen";
            if (report) Panels.report("choice:" + file + ":" + plugin.name(), note, null);
            return new Used(best.isEmpty() ? null : best.get(0), note);
        }
        List<Candidate> best = candidates(plugin, report);
        return new Used(best.isEmpty() ? null : best.get(0), "");
    }

    /**
     * The layout for the plug-in, or null (Bitwig's own page): as {@link #used}. Other shells that also
     * match are logged once. Bitwig builds a plug-in's body often, so each file is read again only
     * when its size or time changed.
     */
    static Layout find(Plugin plugin) {
        Target target = Target.of(plugin);
        Candidate used = used(target, true).candidate();
        if (used == null) return null;
        for (String warning : used.layout().warnings()) Panels.report("layout-warning:" + used.layout().source(), used.layout().source() + ": " + warning, null);
        return used.layout();
    }

    /** The shell file whose layout {@link #find} uses for the plug-in, or null. */
    static Path chosenFile(Plugin plugin) {
        Candidate used = used(Target.of(plugin), false).candidate();
        return used == null ? null : used.file();
    }

    /** A shell file's name (its {@code "name"}, else the file's name without .json) and its layouts, or why it can't be used. */
    record Panel(Path file, String name, List<Layout> layouts, String error) {
    }

    static Panel panel(Path file) {
        Cached c = cached(file);
        return new Panel(file, c.name, c.layouts, c.error);
    }

    /** The file's name without {@code .json}. */
    static String baseName(Path file) {
        String n = file.getFileName().toString();
        return n.toLowerCase(Locale.ROOT).endsWith(".json") ? n.substring(0, n.length() - 5) : n;
    }

    private static Cached cached(Path file) {
        long size, modified;
        try {
            size = Files.size(file);
            modified = Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return new Cached(-1, -1, baseName(file), List.of(), "it can't be read: " + e.getMessage());
        }
        Cached c = CACHE.get(file);
        if (c != null && c.size == size && c.modified == modified) return c;
        String name = baseName(file);
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            name = topName(text, name);
            c = new Cached(size, modified, name, parse(text, file.getFileName().toString()), null);
        } catch (Throwable t) {
            c = new Cached(size, modified, name, List.of(), String.valueOf(t.getMessage()));
        }
        CACHE.put(file, c);
        return c;
    }

    /** The shell's top-level {@code "name"} (text, or a whole number as its digits), else {@code fallback}. */
    private static String topName(String text, String fallback) {
        try {
            if (Json.parse(text) instanceof Map<?, ?> top) {
                Object n = top.get("name");
                String s = n instanceof String t ? t : n instanceof Double d && d == Math.rint(d) ? Long.toString(d.longValue()) : "";
                if (!s.isBlank()) return s.trim().replaceAll("\\s+", " ");
            }
        } catch (Throwable t) {
            // not JSON: the file's name; parse() says why
        }
        return fallback;
    }

    static List<Layout> read(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    /** A shell file's layouts; throws with the reason when it isn't a valid shell. */
    static List<Layout> parse(String text, String source) {
        Object root = Json.parse(text);
        List<Layout> out = new ArrayList<>();
        Map<String, Object> top = map(root, "the file");
        if (top.containsKey("sheet")) throw new IllegalArgumentException("this is a sheet, not a shell");
        optString(top.get("name"), "name"); // the shell's name, as the Shells page shows it
        if (top.containsKey("layouts")) {
            int i = 0;
            for (Object o : list(top.get("layouts"), "layouts")) out.add(layout(map(o, "layouts[" + i + "]"), source + " #" + (++i)));
        } else {
            out.add(layout(top, source));
        }
        return out;
    }

    private static Layout layout(Map<String, Object> o, String source) {
        Map<String, Object> match = map(o.get("match"), "match");
        String name = string(match.get("name"), "match.name");
        if (name.isBlank()) throw new IllegalArgumentException("match.name is empty");
        String vendor = optString(match.get("vendor"), "match.vendor");
        String id = optString(match.get("id"), "match.id");
        String format = optString(match.get("format"), "match.format");
        long width = o.get("width") == null ? 0 : Math.round(number(o.get("width"), "width"));
        List<Page> pages = new ArrayList<>();
        ALL_DIVIDERS.set(Boolean.TRUE.equals(o.get("dividers"))); // read with the canvases' sections
        try {
        if (o.containsKey("pages")) {
            if (o.containsKey("columns")) throw new IllegalArgumentException("a layout has either columns or pages, not both");
            int i = 0;
            for (Object po : list(o.get("pages"), "pages")) {
                String where = "pages[" + i++ + "]";
                Map<String, Object> page = map(po, where);
                pages.add(new Page(string(page.get("name"), where + ".name"), columns(page.get("columns"), where + ".columns"),
                        page.get("footer") == null ? List.of() : items(page.get("footer"), where + ".footer")));
            }
            if (pages.isEmpty()) throw new IllegalArgumentException("no pages");
            if (o.containsKey("footer")) throw new IllegalArgumentException("with pages, each page has its own footer");
        } else {
            pages.add(new Page("", columns(o.get("columns"), "columns"),
                    o.get("footer") == null ? List.of() : items(o.get("footer"), "footer")));
        }
        } finally {
            ALL_DIVIDERS.remove();
        }
        Texts texts = new Texts(text(o, "title_font", "title_color", "layout"), text(o, "header_font", "header_color", "layout"),
                text(o, "label_font", "label_color", "layout"), text(o, "value_font", "value_color", "layout"));
        int minResolved = o.get("min_resolved") == null ? 100 : (int) Math.round(number(o.get("min_resolved"), "min_resolved"));
        if (minResolved < 1 || minResolved > 100) throw new IllegalArgumentException("min_resolved must be 1 to 100 (percent)");
        Sizes sizes = new Sizes(size(o.get("header_height"), "header_height"), size(o.get("label_height"), "label_height"),
                size(o.get("value_height"), "value_height"), padding(o.get("padding")), size(o.get("footer_gap"), "footer_gap"));
        // "toolbar": true (Bitwig's row), false (no row: every piece out, the container button moves to the title line),
        // or {"pages", "sidechain", "outputs", "search"} (each true by default; the row stays)
        Object tb = o.get("toolbar");
        boolean row = true;
        boolean search = o.get("search") == null || bool(o.get("search"), "search");
        Toolbar bar = Toolbar.ALL;
        if (tb instanceof Boolean b) {
            if (!b) {
                row = false;
                search = false;
                bar = Toolbar.NONE;
            }
        } else if (tb != null) {
            Map<String, Object> t = map(tb, "toolbar");
            for (String k : t.keySet()) if (!TOOLBAR_PARTS.contains(k)) throw new IllegalArgumentException("toolbar: unknown key '" + k + "' (" + String.join(", ", TOOLBAR_PARTS) + ")");
            String position = choice(t.get("position"), "toolbar.position", List.of("top", "right"));
            boolean right = position.equals("right");
            if (!right) for (String k : RIGHT_ONLY) if (t.containsKey(k))
                throw new IllegalArgumentException("toolbar: " + k + " is for \"position\": \"right\"");
            if (right && (Boolean.TRUE.equals(t.get("search")) || Boolean.TRUE.equals(o.get("search"))))
                throw new IllegalArgumentException("toolbar: no search field with \"position\": \"right\" (leave search out)");
            long size = t.get("size") == null ? Toolbar.SIZE : Math.round(number(t.get("size"), "toolbar.size"));
            if (size < 12 || size > 60) throw new IllegalArgumentException("toolbar.size must be 12 to 60");
            long gap = t.get("gap") == null ? Toolbar.GAP : Math.round(number(t.get("gap"), "toolbar.gap"));
            if (gap < 0 || gap > 20) throw new IllegalArgumentException("toolbar.gap must be 0 to 20");
            bar = new Toolbar(t.get("pages") == null || bool(t.get("pages"), "toolbar.pages"),
                    t.get("sidechain") == null || bool(t.get("sidechain"), "toolbar.sidechain"),
                    t.get("outputs") == null || bool(t.get("outputs"), "toolbar.outputs"),
                    right, right ? (t.get("style") == null ? "Borderless" : string(t.get("style"), "toolbar.style").trim()) : "", size, gap,
                    t.get("list") != null && bool(t.get("list"), "toolbar.list"), order(t), align(t),
                    barBackground(optString(t.get("background"), "toolbar.background").trim(), right), bool(t.get("divider"), "toolbar.divider"),
                    pagePieces(t.get("page_pieces"), right));
            if (right || (t.get("search") != null && !bool(t.get("search"), "toolbar.search"))) search = false;
        }
        // "page_chooser": tabs or dropdown on the title line, or none; left out, the title line has tabs only while
        // nothing else turns the pages (no page button, no toolbar page pieces)
        boolean buttons = pageButtons(pages);
        String chooser = choice(o.get("page_chooser"), "page_chooser", List.of("tabs", "dropdown", "none"));
        if (chooser.isEmpty()) chooser = buttons || !bar.pagePieces().isEmpty() ? "none" : "tabs";
        return new Layout(source, id.trim(), vendor.trim(), name.trim(), format.trim(), width,
                optString(o.get("background"), "background"), bool(o.get("dividers"), "dividers"),
                gap(o.get("gap"), "gap"), texts, o.get("title") == null || bool(o.get("title"), "title"),
                row, chooser, bool(o.get("page_wrap"), "page_wrap"), pages, sizes, search, minResolved,
                choice(o.get("refresh"), "refresh", REFRESH), choice(o.get("typing"), "typing", TYPING),
                stripe(o.get("stripe")), modes(o, o.get("stripe") != null && !Boolean.FALSE.equals(o.get("stripe"))), bar,
                bool(o.get("fill_height"), "fill_height"), outside(pages));
    }

    /** What stands outside its canvas by the sizes the layout gives: that part isn't shown (a warning, not a refusal). */
    private static List<String> outside(List<Page> pages) {
        List<String> out = new ArrayList<>();
        for (Page page : pages) {
            for (Column column : page.columns()) outside(column.items(), null, out);
            outside(page.footer(), null, out);
        }
        return List.copyOf(out);
    }

    private static void outside(List<Item> items, Item canvas, List<String> out) {
        for (Item item : items) {
            if (canvas != null) {
                long w = Math.max(1, Math.max(item.width(), item.knobPx())), h = Math.max(1, Math.max(item.height(), item.knobPx()));
                At at = item.at();
                if (at.x() < 0 || at.y() < 0 || at.x() + w > canvas.width() || at.y() + h > canvas.height())
                    out.add(item.what() + " at " + at.x() + ", " + at.y() + (item.width() > 0 || item.height() > 0 || item.knobPx() > 0 ? " (" + w + " x " + h + ")" : "")
                            + " runs outside its canvas (" + canvas.width() + " x " + canvas.height() + "); that part isn't shown");
            }
            outside(item.children(), item.kind().equals("canvas") ? item : null, out);
        }
    }

    /** The bar's "order": its entries from the top; at most one of each but "spacer". Default {@link Toolbar#ORDER}. */
    private static List<String> order(Map<String, Object> t) {
        if (t.get("order") == null) return Toolbar.ORDER;
        List<String> out = new ArrayList<>();
        for (Object e : list(t.get("order"), "toolbar.order")) {
            String v = string(e, "toolbar.order").trim().toLowerCase(Locale.ROOT);
            if (!Toolbar.ORDER_ENTRIES.contains(v)) throw new IllegalArgumentException("toolbar.order: '" + v + "' is not one of " + Toolbar.ORDER_ENTRIES);
            for (String one : v.equals("pages") ? List.of("layout", "programs") : List.of(v)) {
                if (!one.equals("spacer") && out.contains(one)) throw new IllegalArgumentException("toolbar.order: '" + one + "' twice");
                out.add(one);
            }
        }
        return List.copyOf(out);
    }

    /** The right-hand bar's background: its own, else the colour of Bitwig's device title bar (unselected). */
    static final String BAR_BACKGROUND = "Device Header";

    private static String barBackground(String own, boolean right) {
        return right && own.isEmpty() ? BAR_BACKGROUND : own;
    }

    /**
     * "page_pieces": the toolbar's page pieces in order (previous, next, tabs, menu), each at most once; the menu is
     * for the top row only. Empty when absent.
     */
    private static List<String> pagePieces(Object o, boolean right) {
        if (o == null) return List.of();
        List<String> out = new ArrayList<>();
        for (Object e : list(o, "toolbar.page_pieces")) {
            String v = string(e, "toolbar.page_pieces").trim().toLowerCase(Locale.ROOT);
            if (!Toolbar.PAGE_PIECES.contains(v)) throw new IllegalArgumentException("toolbar.page_pieces: '" + v + "' is not one of " + Toolbar.PAGE_PIECES);
            if (out.contains(v)) throw new IllegalArgumentException("toolbar.page_pieces: '" + v + "' twice");
            if (right && v.equals("menu")) throw new IllegalArgumentException("toolbar.page_pieces: no menu with \"position\": \"right\" (it is for the top row)");
            out.add(v);
        }
        return List.copyOf(out);
    }

    /**
     * Whether any page has a page button ({"page": ...}); a page number must be one of the layout's pages (from 1).
     */
    private static boolean pageButtons(List<Page> pages) {
        List<Item> found = new ArrayList<>();
        for (Page page : pages) {
            for (Column column : page.columns()) pageButtons(column.items(), found);
            pageButtons(page.footer(), found);
        }
        for (Item b : found) {
            if (b.ref().equals("previous") || b.ref().equals("next")) continue;
            int n = Integer.parseInt(b.ref());
            if (n > pages.size())
                throw new IllegalArgumentException("a page button goes to page " + n + ", but the layout has " + pages.size() + (pages.size() == 1 ? " page" : " pages"));
        }
        return !found.isEmpty();
    }

    private static void pageButtons(List<Item> items, List<Item> out) {
        for (Item item : items) {
            if (item.kind().equals("page")) out.add(item);
            pageButtons(item.children(), out);
        }
    }

    /** A page button's action: "previous", "next", or a page number from 1 (as text). */
    private static String pageAction(Object o, String where) {
        if (o instanceof Double d) {
            if (d != Math.rint(d) || d < 1 || d > 99) throw new IllegalArgumentException(where + " must be previous, next or a page number (1 and up)");
            return String.valueOf(d.longValue());
        }
        String v = string(o, where).trim().toLowerCase(Locale.ROOT);
        if (v.equals("prev")) v = "previous";
        if (!v.equals("previous") && !v.equals("next")) throw new IllegalArgumentException(where + " must be previous, next or a page number (1 and up)");
        return v;
    }

    /** The bar's "align" (top, center, bottom; default top); only for an order without a spacer. */
    private static String align(Map<String, Object> t) {
        if (t.get("align") == null) return "top";
        String a = string(t.get("align"), "toolbar.align").trim().toLowerCase(Locale.ROOT);
        if (a.equals("centre")) a = "center";
        if (!List.of("top", "center", "bottom").contains(a)) throw new IllegalArgumentException("toolbar.align must be top, center or bottom");
        if (order(t).contains("spacer")) throw new IllegalArgumentException("toolbar.align: the order has a spacer (the default order has one); give an order without spacers to align the buttons");
        return a;
    }

    /** "stripe": true (the defaults), false or absent (none), or {"color": ..., "height": n}. */
    private static Stripe stripe(Object o) {
        if (o == null || Boolean.FALSE.equals(o)) return null;
        if (Boolean.TRUE.equals(o)) return new Stripe("", Stripe.DEFAULT_HEIGHT);
        Map<String, Object> m = map(o, "stripe");
        for (String k : m.keySet()) if (!k.equals("color") && !k.equals("height")) throw new IllegalArgumentException("stripe: unknown key '" + k + "' (color, height)");
        long height = m.get("height") == null ? Stripe.DEFAULT_HEIGHT : Math.round(number(m.get("height"), "stripe.height"));
        if (height < 1 || height > 20) throw new IllegalArgumentException("stripe.height must be 1 to 20");
        return new Stripe(optString(m.get("color"), "stripe.color").trim(), height);
    }

    /** "mode_colors": {"param": ref, "map": {mode: colour, ...}, "apply": [...]}; null when absent. */
    private static Modes modes(Map<String, Object> layout, boolean stripe) {
        Object o = layout.get("mode_colors");
        if (o == null) return null;
        Map<String, Object> m = map(o, "mode_colors");
        for (String k : m.keySet()) if (!List.of("param", "map", "apply", "mix").contains(k)) throw new IllegalArgumentException("mode_colors: unknown key '" + k + "' (param, map, apply, mix)");
        String param = string(m.get("param"), "mode_colors.param").trim();
        if (param.isEmpty() || param.regionMatches(true, 0, "auto:", 0, 5)) throw new IllegalArgumentException("mode_colors.param must name a parameter");
        // a mode's colour: one for every target in apply, or {target: colour, ...}
        Map<String, Map<String, String>> colours = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Object> e : map(m.get("map"), "mode_colors.map").entrySet()) {
            String w = "mode_colors.map." + e.getKey();
            Map<String, String> byTarget = new java.util.LinkedHashMap<>();
            if (e.getValue() instanceof Map<?, ?>) {
                for (Map.Entry<String, Object> t : map(e.getValue(), w).entrySet()) {
                    if (!MODE_TARGETS.contains(t.getKey())) throw new IllegalArgumentException(w + ": '" + t.getKey() + "' is not one of " + MODE_TARGETS);
                    String colour = string(t.getValue(), w + "." + t.getKey()).trim();
                    if (colour.isEmpty()) throw new IllegalArgumentException(w + "." + t.getKey() + " is empty");
                    byTarget.put(t.getKey(), colour);
                }
                if (byTarget.isEmpty()) throw new IllegalArgumentException(w + " is empty");
            } else {
                String colour = string(e.getValue(), w).trim();
                if (colour.isEmpty()) throw new IllegalArgumentException(w + " is empty");
                byTarget.put("", colour);
            }
            colours.put(e.getKey().trim(), byTarget);
        }
        if (colours.isEmpty()) throw new IllegalArgumentException("mode_colors.map is empty");
        List<String> apply = new ArrayList<>();
        if (m.get("apply") == null) {
            if (stripe) apply.add("stripe");
            apply.add("knob_arc");
        } else {
            for (Object a : list(m.get("apply"), "mode_colors.apply")) {
                String t = string(a, "mode_colors.apply").trim().toLowerCase(Locale.ROOT);
                if (!MODE_TARGETS.contains(t)) throw new IllegalArgumentException("mode_colors.apply: '" + t + "' is not one of " + MODE_TARGETS);
                if (!apply.contains(t)) apply.add(t);
            }
            if (apply.isEmpty()) throw new IllegalArgumentException("mode_colors.apply is empty");
        }
        if (apply.contains("stripe") && !stripe) throw new IllegalArgumentException("mode_colors.apply: stripe needs the layout's stripe");
        if (apply.contains("background_tint") && optString(layout.get("background"), "background").isBlank() && !hasSectionFill(layout))
            throw new IllegalArgumentException("mode_colors.apply: background_tint needs a background: the layout's, or a band's, column's or row's");
        for (Map.Entry<String, Map<String, String>> e : colours.entrySet())
            for (String t : e.getValue().keySet())
                if (!t.isEmpty() && !apply.contains(t)) throw new IllegalArgumentException("mode_colors.map." + e.getKey() + "." + t + ": " + t + " is not in apply");
        Map<String, Double> mix = new java.util.LinkedHashMap<>();
        if (m.get("mix") != null) {
            for (Map.Entry<String, Object> e : map(m.get("mix"), "mode_colors.mix").entrySet()) {
                if (!apply.contains(e.getKey())) throw new IllegalArgumentException("mode_colors.mix." + e.getKey() + ": not a target in apply " + apply);
                double v = number(e.getValue(), "mode_colors.mix." + e.getKey());
                if (v < 0 || v > 1) throw new IllegalArgumentException("mode_colors.mix." + e.getKey() + " must be 0 to 1");
                mix.put(e.getKey(), v);
            }
        }
        if (apply.contains("toolbar")) {
            Object tb = layout.get("toolbar");
            if (!(tb instanceof Map<?, ?> t) || !"right".equals(t.get("position")))
                throw new IllegalArgumentException("mode_colors.apply: toolbar needs a right-hand toolbar");
        }
        return new Modes(param, colours, List.copyOf(apply), mix);
    }

    /** One of {@code allowed}, lower case; "" when absent. */
    private static String choice(Object o, String what, List<String> allowed) {
        if (o == null) return "";
        String v = string(o, what).trim().toLowerCase(Locale.ROOT);
        if (!allowed.contains(v)) throw new IllegalArgumentException(what + " must be one of " + allowed);
        return v;
    }

    /** "padding": one number for every side, or [left, right, top, bottom]; null when absent. */
    private static long[] padding(Object o) {
        return padding(o, "padding");
    }

    private static long[] padding(Object o, String what) {
        if (o == null) return null;
        if (o instanceof Double) {
            long n = Math.round(number(o, what));
            if (n < 0 || n > 200) throw new IllegalArgumentException(what + " must be 0 to 200");
            return new long[] { n, n, n, n };
        }
        List<Object> sides = list(o, what);
        if (sides.size() != 4) throw new IllegalArgumentException(what + " must be a number or [left, right, top, bottom]");
        long[] out = new long[4];
        for (int i = 0; i < 4; i++) {
            out[i] = Math.round(number(sides.get(i), what));
            if (out[i] < 0 || out[i] > 200) throw new IllegalArgumentException(what + " must be 0 to 200");
        }
        return out;
    }

    private static List<Column> columns(Object o, String what) {
        List<Column> columns = new ArrayList<>();
        int c = 0;
        for (Object co : list(o, what)) {
            String where = what + "[" + c++ + "]";
            Map<String, Object> col = map(co, where);
            columns.add(new Column(optString(col.get("header"), where + ".header"),
                    text(col, "header_font", "header_color", where),
                    optString(col.get("background"), where + ".background"),
                    bool(col.get("divider"), where + ".divider"), size(col.get("width"), where + ".width"), place(col, where),
                    items(col.get("items"), where + ".items"), Conditions.parse(col)));
        }
        if (columns.isEmpty()) throw new IllegalArgumentException(what + ": no columns");
        return columns;
    }

    private static List<Item> items(Object o, String where) {
        List<Item> items = new ArrayList<>();
        int i = 0;
        for (Object io : list(o, where)) items.add(item(map(io, where + "[" + i + "]"), where + "[" + i++ + "]", false));
        return items;
    }

    /** A canvas's items: each with its position. */
    private static List<Item> placed(Object o, String where) {
        List<Item> items = new ArrayList<>();
        int i = 0;
        for (Object io : list(o, where)) {
            String w = where + "[" + i++ + "]";
            Map<String, Object> m = map(io, w);
            if (m.containsKey("spacer")) throw new IllegalArgumentException(w + ": no spacer on a canvas (items stand at their x and y)");
            if (m.containsKey("fill_height")) throw new IllegalArgumentException(w + ": no fill_height on a canvas (give the item a height)");
            Item item = item(m, w, true);
            items.add(item.at(position(m.get("x"), w + ".x"), position(m.get("y"), w + ".y")));
        }
        return items;
    }

    /** {@code canvas}: whether the item is one of a canvas's. */
    private static Item item(Map<String, Object> o, String where, boolean canvas) {
        return unconditional(o, where, canvas).when(Conditions.parse(o));
    }

    private static Item unconditional(Map<String, Object> o, String where, boolean canvas) {
        String kind = null;
        for (String k : KINDS) {
            if (!o.containsKey(k)) continue;
            if (kind != null) throw new IllegalArgumentException(where + ": an item has both " + kind + " and " + k);
            kind = k;
        }
        if (kind == null) throw new IllegalArgumentException(where + ": an item needs one of " + String.join(", ", KINDS) + "; found " + o.keySet());
        String background = optString(o.get("background"), where + ".background");
        if (!kind.equals("row") && o.containsKey("padding")) throw new IllegalArgumentException(where + ": padding is for rows and columns (put the item in a row)");
        if (kind.equals("canvas")) {
            if (o.containsKey("fill_height")) throw new IllegalArgumentException(where + ": no fill_height on a canvas (it is as tall as its height)");
            long width = size(o.get("width"), where + ".width"), height = size(o.get("height"), where + ".height");
            if (width <= 0 || height <= 0) throw new IllegalArgumentException(where + ": a canvas needs width and height");
            List<Item> children = new ArrayList<>(sectionFills(o.get("sections"), width, height, where)); // behind the lines and the items
            children.addAll(sectionLines(o.get("sections"), width, height, where)); // behind the items
            children.addAll(placed(o.get("canvas"), where + ".canvas"));
            return new Item(kind, "", "", true, "", 0, "", "", 0, "", Text.NONE, Text.NONE, Format.PLUGIN, List.of(), null, "", "",
                    width, height, background, place(o, where), List.copyOf(children), null, null, null, List.of(), "", null, null, Map.of());
        }
        if (kind.equals("box") || kind.equals("line")) {
            if (!canvas) throw new IllegalArgumentException(where + ": a " + kind + " is for a canvas");
            return shape(kind, o, background, where);
        }
        if (kind.equals("row")) {
            return new Item(kind, "", "", false, "", 0, "", "", 0, "", Text.NONE, Text.NONE, Format.PLUGIN, List.of(), null, "", "",
                    size(o.get("width"), where + ".width"), 0, background, place(o, where), items(o.get("row"), where + ".row"), null, null, null, List.of(), "", null, null, Map.of());
        }
        if (kind.equals("spacer")) { // {"spacer": true}: takes the spare height of its column (or width of its row)
            if (!Boolean.TRUE.equals(o.get("spacer"))) throw new IllegalArgumentException(where + ".spacer must be true");
            for (String k : o.keySet()) if (!k.equals("spacer")) throw new IllegalArgumentException(where + ": a spacer takes no other keys (found " + k + ")");
            return new Item(kind, "", "", true, "", 0, "", "", 0, "", Text.NONE, Text.NONE, Format.PLUGIN, List.of(), null, "", "",
                    0, 0, "", new Place(-1, -1, -1, true, null), List.of(), null, null, null, List.of(), "", null, null, Map.of());
        }
        if (kind.equals("envelope")) {
            return new Item(kind, "", "", true, "", 0, "", "", 0, "", text(o, "font", "color", where), Text.NONE, Format.PLUGIN,
                    List.of(), null, "", "", size(o.get("width"), where + ".width"), size(o.get("height"), where + ".height"),
                    background, place(o, where), List.of(), envelope(o, where), null, null, List.of(), "", null, null, Map.of());
        }
        if (kind.equals("view")) return view(o, background, where);
        String label = "", icon = "";
        long iconSize = 0;
        boolean hideLabel = false;
        Object l = o.get("label");
        if (l instanceof Boolean b) {
            if (b) throw new IllegalArgumentException(where + ".label: text, an object, or false (no label)");
            hideLabel = true;
        } else if (l instanceof Map<?, ?>) {
            Map<String, Object> m = map(l, where + ".label");
            label = optString(m.get("text"), where + ".label.text");
            icon = optString(m.get("icon"), where + ".label.icon").trim();
            iconSize = size(m.get("size"), where + ".label.size");
        } else {
            label = optString(l, where + ".label");
        }
        String size = "";
        long knobPx = 0;
        if (o.get("size") instanceof Double) knobPx = size(o.get("size"), where + ".size"); // an exact knob size
        else size = optString(o.get("size"), where + ".size").trim().toLowerCase(Locale.ROOT);
        if (!size.isEmpty() && !KNOB_SIZES.contains(size)) throw new IllegalArgumentException(where + ": size must be a number or one of " + KNOB_SIZES);
        if (!kind.equals("button") && o.containsKey("press")) throw new IllegalArgumentException(where + ": press is for a button");
        String ref = kind.equals("page") ? pageAction(o.get(kind), where + ".page") : string(o.get(kind), where + "." + kind);
        List<Choice> itemChoices = choices(o.get("choices"), where + ".choices");
        ValueMap itemValues = o.get("values") == null ? null : ValueMap.parse(map(o.get("values"), where + ".values"), where + ".values");
        return new Item(kind, kind.equals("text") ? ref : ref.trim(), label, hideLabel, icon, iconSize,
                optString(o.get("style"), where + ".style"), size, knobPx, optString(o.get("knob_style"), where + ".knob_style"),
                text(o, "font", "color", where), text(o, "value_font", "value_color", where),
                format(o.get("value_format"), where + ".value_format"), itemChoices, itemValues,
                choice(o.get("refresh"), where + ".refresh", REFRESH), choice(o.get("typing"), where + ".typing", TYPING),
                size(o.get("width"), where + ".width"), size(o.get("height"), where + ".height"), background,
                place(o, where), List.of(), null, null, null, alternatives(o.get("alternatives"), kind, where + ".alternatives"),
                kind.equals("button") ? press(o, where) : "", Snap.parse(o.get("snap"), itemValues, itemChoices, where + ".snap"),
                field(o, kind, where), Map.of());
    }

    /**
     * A custom view's role: the parameter reference ("" for none) and the shell's own real units for it, each NaN or ""
     * when the view's declared one stands ({@code min}, {@code max}, {@code scale} "linear" or "log").
     */
    record ViewRole(String ref, double min, double max, String scale) {
        static final ViewRole NONE = new ViewRole("", Double.NaN, Double.NaN, "");

        /** Whether the shell sets any of the role's units. */
        boolean hasUnits() { return !Double.isNaN(min) || !Double.isNaN(max) || !scale.isEmpty(); }
    }

    static final List<String> VIEW_SCALES = List.of("linear", "log");

    /**
     * A custom view (Framework: Nitro Devices' registry): {@code {"view": "<kind>", "roles": {"<role>": <role>}}}, a role
     * being a parameter reference, null, or {@code {"param": <reference or null>, "min", "max", "scale"}} (the shell's own
     * real units for it, over the view's declared ones; any of them), with {@code width} and {@code height} (layout units;
     * the view's own size when left out), {@code background} and placement. A role left out or null is assigned to nothing.
     */
    private static Item view(Map<String, Object> o, String background, String where) {
        for (String k : o.keySet())
            if (!List.of("view", "roles", "width", "height", "background", "align", "valign", "x", "y", "section", "fill_height", "visible_if", "enabled_if").contains(k))
                throw new IllegalArgumentException(where + ": a view takes no " + k);
        String kind = string(o.get("view"), where + ".view").trim();
        if (kind.isEmpty()) throw new IllegalArgumentException(where + ".view: no view chosen");
        Map<String, ViewRole> roles = new java.util.LinkedHashMap<>();
        if (o.get("roles") != null)
            for (var e : map(o.get("roles"), where + ".roles").entrySet())
                roles.put(e.getKey(), viewRole(e.getValue(), where + ".roles." + e.getKey()));
        return new Item("view", kind, "", true, "", 0, "", "", 0, "", Text.NONE, Text.NONE, Format.PLUGIN, List.of(), null, "", "",
                size(o.get("width"), where + ".width"), size(o.get("height"), where + ".height"), background, place(o, where),
                List.of(), null, null, null, List.of(), "", null, null, java.util.Collections.unmodifiableMap(roles));
    }

    /** A view's role: a reference, null, or {param, min, max, scale}. */
    private static ViewRole viewRole(Object v, String where) {
        if (v == null) return ViewRole.NONE;
        if (!(v instanceof Map<?, ?>)) return new ViewRole(string(v, where).trim(), Double.NaN, Double.NaN, "");
        Map<String, Object> m = map(v, where);
        for (String k : m.keySet())
            if (!List.of("param", "min", "max", "scale").contains(k)) throw new IllegalArgumentException(where + ": a role takes no " + k + " (param, min, max, scale)");
        String ref = m.get("param") == null ? "" : string(m.get("param"), where + ".param").trim();
        double min = viewNumber(m.get("min"), where + ".min"), max = viewNumber(m.get("max"), where + ".max");
        String scale = m.get("scale") == null ? "" : string(m.get("scale"), where + ".scale").trim().toLowerCase(java.util.Locale.ROOT);
        if (!scale.isEmpty() && !VIEW_SCALES.contains(scale)) throw new IllegalArgumentException(where + ".scale must be linear or log");
        if (!Double.isNaN(min) && min == max) throw new IllegalArgumentException(where + ": min and max must differ");
        if (scale.equals("log") && ((!Double.isNaN(min) && min <= 0) || (!Double.isNaN(max) && max <= 0)))
            throw new IllegalArgumentException(where + ": a log scale needs min and max above 0");
        return new ViewRole(ref, min, max, scale);
    }

    private static double viewNumber(Object v, String where) {
        if (v == null) return Double.NaN;
        if (!(v instanceof Number n) || !Double.isFinite(n.doubleValue())) throw new IllegalArgumentException(where + " must be a number");
        return n.doubleValue();
    }

    /** What pressing a parameter button does: "flip" (the other of 0 and 1), the default, or "momentary" (1 while held). */
    static final List<String> PRESS = List.of("flip", "momentary");

    /** A parameter button's press; a button takes only the keys a push button can use. */
    private static String press(Map<String, Object> o, String where) {
        for (String key : List.of("choices", "values", "typing", "value_format", "refresh", "size", "knob_style", "value_font", "value_color"))
            if (o.containsKey(key)) throw new IllegalArgumentException(where + ": a button takes no " + key);
        String press = choice(o.get("press"), where + ".press", PRESS);
        return press.isEmpty() ? "flip" : press;
    }

    /** The control kinds that take {@code alternatives}. */
    private static final List<String> SWITCHABLE = List.of("knob", "dropdown", "options", "toggle", "value", "number", "slider", "button");
    private static final List<String> ALTERNATIVE_KEYS = List.of("when", "bind", "values", "typing", "choices");

    /**
     * {@code "alternatives": [{"when": {"param": <ref>, "values": [<option>, ...]} or {"param", "range": [lo, hi]},
     * "bind": <ref>}, ...]}: checked in order, the first that matches binds the control; with none, its own parameter.
     */
    private static List<Alternative> alternatives(Object o, String kind, String where) {
        if (o == null) return List.of();
        if (!SWITCHABLE.contains(kind)) throw new IllegalArgumentException(where + ": alternatives are for " + SWITCHABLE);
        List<Alternative> out = new ArrayList<>();
        int i = 0;
        for (Object e : list(o, where)) {
            String w = where + "[" + i++ + "]";
            Map<String, Object> rule = map(e, w);
            Map<String, Object> when = map(rule.get("when"), w + ".when");
            String param = string(when.get("param"), w + ".when.param").trim();
            String bind = string(rule.get("bind"), w + ".bind").trim();
            if (param.isEmpty() || bind.isEmpty()) throw new IllegalArgumentException(w + ": when.param and bind name parameters");
            for (String key : rule.keySet())
                if (!ALTERNATIVE_KEYS.contains(key)) throw new IllegalArgumentException(w + ": unknown key '" + key + "' " + ALTERNATIVE_KEYS);
            ValueMap mapping = rule.get("values") == null ? null : ValueMap.parse(map(rule.get("values"), w + ".values"), w + ".values");
            String typing = choice(rule.get("typing"), w + ".typing", TYPING);
            List<Choice> choices = choices(rule.get("choices"), w + ".choices");
            if ((mapping != null || !typing.isEmpty()) && !kind.equals("knob") && !kind.equals("number"))
                throw new IllegalArgumentException(w + ": values and typing are for typed values on a knob or a number");
            if (!choices.isEmpty() && !kind.equals("knob") && !kind.equals("number") && !kind.equals("dropdown") && !kind.equals("options"))
                throw new IllegalArgumentException(w + ": choices are for a knob or a number (typed names) or a dropdown or an option list");
            if (typing.equals("mapping") && mapping == null) throw new IllegalArgumentException(w + ": \"typing\": \"mapping\" needs \"values\"");
            boolean byValues = when.containsKey("values"), byRange = when.containsKey("range");
            if (byValues == byRange) throw new IllegalArgumentException(w + ".when needs one of values or range");
            if (byValues) {
                List<String> values = new ArrayList<>();
                int k = 0;
                for (Object v : list(when.get("values"), w + ".when.values")) values.add(string(v, w + ".when.values[" + k++ + "]").trim());
                if (values.isEmpty()) throw new IllegalArgumentException(w + ".when.values is empty");
                out.add(new Alternative(param, List.copyOf(values), 0, 1, bind, mapping, typing, choices));
            } else {
                List<Object> range = list(when.get("range"), w + ".when.range");
                if (range.size() != 2) throw new IllegalArgumentException(w + ".when.range must be [lo, hi]");
                double lo = number(range.get(0), w + ".when.range[0]"), hi = number(range.get(1), w + ".when.range[1]");
                if (lo < 0 || hi > 1 || lo > hi) throw new IllegalArgumentException(w + ".when.range: normalised, 0 <= lo <= hi <= 1");
                out.add(new Alternative(param, null, lo, hi, bind, mapping, typing, choices));
            }
        }
        return List.copyOf(out);
    }

    /**
     * {"box": true, "width", "height", "background", "frame", "frame_width", "radius"}, or {"line": "horizontal" |
     * "vertical", "width", "height", "color"}: a line's length is required, its thickness 1 unless given.
     */
    private static Item shape(String kind, Map<String, Object> o, String background, String where) {
        return shape(kind, o, background, where, false);
    }

    private static Item shape(String kind, Map<String, Object> o, String background, String where, boolean sectionFill) {
        long width = size(o.get("width"), where + ".width"), height = size(o.get("height"), where + ".height");
        Shape shape = new Shape("", 0, 0, false);
        if (kind.equals("box")) {
            if (!Boolean.TRUE.equals(o.get("box"))) throw new IllegalArgumentException(where + ".box must be true");
            if (width <= 0 || height <= 0) throw new IllegalArgumentException(where + ": a box needs width and height");
            String frame = optString(o.get("frame"), where + ".frame").trim();
            if (frame.isEmpty() && background.isBlank()) throw new IllegalArgumentException(where + ": a box needs a background or a frame");
            shape = new Shape(frame, o.get("frame_width") == null ? 1 : size(o.get("frame_width"), where + ".frame_width"),
                    gap(o.get("radius"), where + ".radius"), sectionFill);
        } else {
            boolean across = choice(string(o.get("line"), where + ".line"), where + ".line", List.of("horizontal", "vertical")).equals("horizontal");
            if (across ? width <= 0 : height <= 0) throw new IllegalArgumentException(where + ": a " + (across ? "horizontal line needs width" : "vertical line needs height"));
            width = Math.max(1, width);
            height = Math.max(1, height);
        }
        return new Item(kind, "", "", true, "", 0, "", "", 0, "", new Text("", optString(o.get("color"), where + ".color").trim()), Text.NONE, Format.PLUGIN,
                List.of(), null, "", "", width, height, background.trim(), place(o, where), List.of(), null, null, shape, List.of(), "", null, null, Map.of());
    }

    /** The layout's {@code dividers} while its pages are read: every canvas column then shows its divider. */
    private static final ThreadLocal<Boolean> ALL_DIVIDERS = ThreadLocal.withInitial(() -> false);

    /**
     * A canvas's section dividers, as lines in Bitwig's separator colour (lines with no colour of their own). The
     * sections are one band of columns ({@code {"columns": [...]}}) or, with {@code "bands": [...]}, several bands
     * stacked down the canvas, each {@code {"columns", "size", "pin", "divider"}} (columns left out: one column).
     * Lines drawn: along the left edge of each column after the first with {@code "divider": true} (or every one with
     * the layout's {@code dividers}), from its band's top to its bottom; along the top of each band after the first
     * with {@code "divider": true}, across the whole canvas; along the top of each row after the first whose
     * {@code row_dividers} entry is true (a list parallel to {@code rows}), across its column only; and with
     * {@code "lines": true} every line between
     * bands, between columns and between a column's rows. Where they stand follows Designer: Shell's rule
     * ({@code arrange.sections}): bands share the canvas height and columns its width (every band cuts the full
     * width), rows share their band's height; pinned ones ({@code pin}, {@code pins}) take their size, the others
     * share the rest by weight ({@code size}, {@code rows}; 1 when left out), cut at whole units, halves up. Sections
     * are the designer's guides, so a key that can't be read is taken as left out, never refused.
     */
    static List<Item> sectionLines(Object o, long width, long height, String where) {
        if (!(o instanceof Map<?, ?> sections)) return List.of();
        boolean all = Boolean.TRUE.equals(sections.get("lines"));
        List<Map<?, ?>> bands = new ArrayList<>();
        if (sections.get("bands") instanceof List<?> list && !list.isEmpty()) {
            for (Object band : list) bands.add(band instanceof Map<?, ?> m ? m : Map.of());
        } else if (sections.get("columns") instanceof List<?> cols && !cols.isEmpty()) {
            bands.add(sections); // one band: today's sections
        } else {
            return List.of();
        }
        int nb = bands.size();
        double[] bw = new double[nb];
        Long[] bp = new Long[nb];
        for (int k = 0; k < nb; k++) {
            bw[k] = nb == 1 ? 1 : weightOf(bands.get(k).get("size"));
            bp[k] = nb == 1 ? null : pinOf(bands.get(k).get("pin"));
        }
        long[] tops = starts(lengths(bw, bp, height));
        List<Item> out = new ArrayList<>();
        for (int k = 0; k < nb; k++) {
            long top = tops[k], tall = tops[k + 1] - tops[k];
            if (k > 0 && width > 0 && (all || Boolean.TRUE.equals(bands.get(k).get("divider")))) out.add(line("horizontal", 0, top, width, where));
            List<?> cols = bands.get(k).get("columns") instanceof List<?> l && !l.isEmpty() ? l : List.of(Map.of());
            columnLines(cols, width, top, tall, all, out, where);
        }
        return out;
    }

    /** One band's column lines and row lines (with {@code all}, every one), the band {@code tall} high from {@code top}. */
    private static void columnLines(List<?> cols, long width, long top, long tall, boolean all, List<Item> out, String where) {
        boolean every = all || ALL_DIVIDERS.get();
        int n = cols.size();
        double[] weights = new double[n];
        Long[] pins = new Long[n];
        for (int i = 0; i < n; i++) {
            Map<?, ?> c = cols.get(i) instanceof Map<?, ?> m ? m : Map.of();
            weights[i] = weightOf(c.get("size"));
            pins[i] = pinOf(c.get("pin"));
        }
        long[] xs = starts(lengths(weights, pins, width));
        for (int i = 0; i < n; i++) {
            Map<?, ?> c = cols.get(i) instanceof Map<?, ?> m ? m : Map.of();
            List<?> rowLines = c.get("row_dividers") instanceof List<?> l ? l : List.of(); // per row: a line along its top
            if (c.get("rows") instanceof List<?> rows && rows.size() > 1 && (all || rowLines.contains(Boolean.TRUE))) { // lines between its rows
                double[] rw = new double[rows.size()];
                Long[] rp = new Long[rows.size()];
                List<?> rowPins = c.get("pins") instanceof List<?> l ? l : List.of();
                for (int j = 0; j < rw.length; j++) {
                    rw[j] = weightOf(rows.get(j));
                    rp[j] = j < rowPins.size() ? pinOf(rowPins.get(j)) : null;
                }
                long[] ys = starts(lengths(rw, rp, tall));
                for (int j = 1; j < rw.length; j++) // not above the first row; within this column only
                    if (xs[i + 1] > xs[i] && (all || (j < rowLines.size() && Boolean.TRUE.equals(rowLines.get(j)))))
                        out.add(line("horizontal", xs[i], top + ys[j], xs[i + 1] - xs[i], where));
            }
            if (i > 0 && tall > 0 && (every || Boolean.TRUE.equals(c.get("divider")))) out.add(line("vertical", xs[i], top, tall, where));
        }
    }

    /** A background as written: a colour (trimmed text), or null for none; anything else is taken as none (sections are guides). */
    private static String fillOf(Object v) {
        return v instanceof String s && !s.isBlank() ? s.trim() : null;
    }

    /** Whether anywhere in the layout a canvas's sections have a background (a band's, column's or row's). */
    static boolean hasSectionFill(Object o) {
        if (o instanceof List<?> l) {
            for (Object x : l) if (hasSectionFill(x)) return true;
            return false;
        }
        if (!(o instanceof Map<?, ?> m)) return false;
        if (m.get("sections") instanceof Map<?, ?> s) {
            boolean many = s.get("bands") instanceof List<?> bl && bl.size() > 1;
            List<?> bands = s.get("bands") instanceof List<?> bl && !bl.isEmpty() ? bl : List.of(s);
            for (Object b : bands) {
                if (!(b instanceof Map<?, ?> band)) continue;
                if (many && fillOf(band.get("background")) != null) return true;
                if (band.get("columns") instanceof List<?> cols) for (Object c : cols) {
                    if (!(c instanceof Map<?, ?> col)) continue;
                    if (fillOf(col.get("background")) != null) return true;
                    if (col.get("row_backgrounds") instanceof List<?> rb) for (Object r : rb) if (fillOf(r) != null) return true;
                }
            }
        }
        for (Object v : m.values()) if ((v instanceof Map<?, ?> || v instanceof List<?>) && hasSectionFill(v)) return true;
        return false;
    }

    /**
     * A canvas's section backgrounds, as boxes filling each section whole, in drawing order: every band's (only with two
     * bands or more), then every column's ({@code background}), then every row's ({@code row_backgrounds}, a list parallel
     * to {@code rows}, null or "" for none): a row's is drawn over its column's, a column's over its band's, and all of
     * them under the dividers and the items. A colour is a theme colour name or "#rrggbb[aa]"; the mode colours tint them
     * as the layout's background ({@code background_tint}). The sections are cut as {@link #sectionLines} cuts them.
     */
    static List<Item> sectionFills(Object o, long width, long height, String where) {
        if (!(o instanceof Map<?, ?> sections) || width <= 0 || height <= 0) return List.of();
        List<Map<?, ?>> bands = new ArrayList<>();
        if (sections.get("bands") instanceof List<?> list && !list.isEmpty()) {
            for (Object band : list) bands.add(band instanceof Map<?, ?> m ? m : Map.of());
        } else if (sections.get("columns") instanceof List<?> cols && !cols.isEmpty()) {
            bands.add(sections);
        } else {
            return List.of();
        }
        int nb = bands.size();
        double[] bw = new double[nb];
        Long[] bp = new Long[nb];
        for (int k = 0; k < nb; k++) {
            bw[k] = nb == 1 ? 1 : weightOf(bands.get(k).get("size"));
            bp[k] = nb == 1 ? null : pinOf(bands.get(k).get("pin"));
        }
        long[] tops = starts(lengths(bw, bp, height));
        List<Item> bandFills = new ArrayList<>(), colFills = new ArrayList<>(), rowFills = new ArrayList<>();
        for (int k = 0; k < nb; k++) {
            long top = tops[k], tall = tops[k + 1] - tops[k];
            if (tall <= 0) continue;
            String bf = nb > 1 ? fillOf(bands.get(k).get("background")) : null;
            if (bf != null) bandFills.add(fill(bf, 0, top, width, tall, where));
            List<?> cols = bands.get(k).get("columns") instanceof List<?> l && !l.isEmpty() ? l : List.of(Map.of());
            int n = cols.size();
            double[] weights = new double[n];
            Long[] pins = new Long[n];
            for (int i = 0; i < n; i++) {
                Map<?, ?> c = cols.get(i) instanceof Map<?, ?> m ? m : Map.of();
                weights[i] = weightOf(c.get("size"));
                pins[i] = pinOf(c.get("pin"));
            }
            long[] xs = starts(lengths(weights, pins, width));
            for (int i = 0; i < n; i++) {
                Map<?, ?> c = cols.get(i) instanceof Map<?, ?> m ? m : Map.of();
                long x = xs[i], w = xs[i + 1] - xs[i];
                if (w <= 0) continue;
                String cf = fillOf(c.get("background"));
                if (cf != null) colFills.add(fill(cf, x, top, w, tall, where));
                if (!(c.get("row_backgrounds") instanceof List<?> rb) || rb.isEmpty()) continue;
                List<?> rows = c.get("rows") instanceof List<?> r && !r.isEmpty() ? r : List.of(1.0);
                double[] rw = new double[rows.size()];
                Long[] rp = new Long[rows.size()];
                List<?> rowPins = c.get("pins") instanceof List<?> l ? l : List.of();
                for (int j = 0; j < rw.length; j++) {
                    rw[j] = weightOf(rows.get(j));
                    rp[j] = j < rowPins.size() ? pinOf(rowPins.get(j)) : null;
                }
                long[] ys = starts(lengths(rw, rp, tall));
                for (int j = 0; j < rw.length && j < rb.size(); j++) {
                    String rf = fillOf(rb.get(j));
                    if (rf != null && ys[j + 1] > ys[j]) rowFills.add(fill(rf, x, top + ys[j], w, ys[j + 1] - ys[j], where));
                }
            }
        }
        List<Item> out = new ArrayList<>(bandFills);
        out.addAll(colFills);
        out.addAll(rowFills);
        return out;
    }

    /** A section's background: a box of {@code colour} at (x, y), w by h. */
    private static Item fill(String colour, long x, long y, long w, long h, String where) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("box", true);
        m.put("width", (double) w);
        m.put("height", (double) h);
        return shape("box", m, colour, where + ".sections", true).at(x, y);
    }

    /** A divider line, 1 unit thick, at (x, y), {@code length} long. */
    private static Item line(String direction, long x, long y, long length, String where) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("line", direction);
        m.put(direction.equals("vertical") ? "height" : "width", (double) Math.max(1, length));
        return shape("line", m, "", where + ".sections").at(x, y);
    }

    private static double weightOf(Object v) {
        return v instanceof Double d && d > 0 ? d : 1;
    }

    private static Long pinOf(Object v) {
        return v instanceof Double d && d >= 1 ? Math.round(d) : null;
    }

    /** Where each part starts, and the end: [0, ..., length]. */
    private static long[] starts(long[] sizes) {
        long[] out = new long[sizes.length + 1];
        for (int i = 0; i < sizes.length; i++) out[i + 1] = out[i] + sizes[i];
        return out;
    }

    /** {@code length} cut by {@code weights}: whole units, the running sum over the total, halves up; the last to the end. */
    private static long[] cuts(double[] weights, long length) {
        double total = 0, sum = 0;
        for (double w : weights) total += w;
        long[] sizes = new long[weights.length];
        long last = 0;
        for (int i = 0; i < weights.length; i++) {
            sum += weights[i];
            long at = i == weights.length - 1 ? length : (long) Math.floor(length * sum / total + 0.5);
            sizes[i] = at - last;
            last = at;
        }
        return sizes;
    }

    /**
     * The sizes of a line of sections sharing {@code length}: a pinned one its pin, the others the rest by weight;
     * all pinned, the last takes what is left; pins longer than the length, the plain split by weight (as the
     * builder falls back).
     */
    private static long[] lengths(double[] weights, Long[] pins, long length) {
        int n = weights.length;
        long[] sizes = new long[n];
        long rest = length;
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (pins[i] != null) { sizes[i] = pins[i]; rest -= pins[i]; }
            else free.add(i);
        }
        if (rest < 0) return cuts(weights, length);
        if (free.isEmpty()) {
            sizes[n - 1] += rest;
            return sizes;
        }
        double[] fw = new double[free.size()];
        for (int k = 0; k < fw.length; k++) fw[k] = weights[free.get(k)];
        long[] shared = cuts(fw, rest);
        for (int k = 0; k < fw.length; k++) sizes[free.get(k)] = shared[k];
        return sizes;
    }

    /** A position on a canvas in layout units: required; outside the canvas is a warning ({@link #outside}). */
    private static long position(Object o, String what) {
        if (o == null) throw new IllegalArgumentException(what + " is missing (an item on a canvas needs x and y)");
        long n = Math.round(number(o, what));
        if (n < -2000 || n > 2000) throw new IllegalArgumentException(what + " must be between -2000 and 2000");
        return n;
    }

    /**
     * {"envelope": {"attack": ref, ...}}: each key a parameter reference, or {"param": ref, "values": {...}}
     * for a time drawn in seconds; on the item {@code scale}, {@code points}, {@code fill_color} and
     * {@code display_color}.
     */
    private static Envelope envelope(Map<String, Object> o, String where) {
        String w = where + ".envelope";
        Map<String, Object> e = map(o.get("envelope"), w);
        for (String k : e.keySet()) if (!ENVELOPE_KEYS.contains(k)) throw new IllegalArgumentException(w + ": unknown key '" + k + "' (" + String.join(", ", ENVELOPE_KEYS) + ")");
        List<Segment> segments = new ArrayList<>();
        int timed = 0, mapped = 0;
        for (String k : ENVELOPE_KEYS) {
            Object v = e.get(k);
            if (v == null) continue;
            String kw = w + "." + k;
            String ref;
            ValueMap values = null;
            if (v instanceof Map<?, ?>) {
                Map<String, Object> m = map(v, kw);
                for (String mk : m.keySet()) if (!mk.equals("param") && !mk.equals("values")) throw new IllegalArgumentException(kw + ": unknown key '" + mk + "' (param, values)");
                ref = string(m.get("param"), kw + ".param");
                if (m.get("values") != null) {
                    if (k.equals("sustain")) throw new IllegalArgumentException(kw + ": a level takes no values (it is drawn at its normalised value)");
                    values = ValueMap.parse(map(m.get("values"), kw + ".values"), kw + ".values");
                    String unit = values.unit.replace(" ", "").toLowerCase(Locale.ROOT);
                    if (unit.isEmpty() || ValueMap.inUnit(1, unit, "s") == null) throw new IllegalArgumentException(kw + ".values.unit must be ms or s");
                }
            } else {
                ref = string(v, kw);
            }
            ref = ref.trim();
            if (ref.isEmpty()) throw new IllegalArgumentException(kw + " is empty");
            if (ref.regionMatches(true, 0, "auto:", 0, 5)) throw new IllegalArgumentException(kw + ": an envelope takes named references, not auto:");
            if (!k.equals("sustain")) {
                timed++;
                if (values != null) mapped++;
            }
            segments.add(new Segment(k, ref, values));
        }
        Envelope shape = new Envelope(segments, false, true, "", "");
        if (!shape.has("attack")) throw new IllegalArgumentException(w + " needs attack");
        if (shape.has("sustain") && !shape.has("decay")) throw new IllegalArgumentException(w + ": sustain needs decay");
        if (shape.has("release") && shape.has("decay") && !shape.has("sustain")) throw new IllegalArgumentException(w + ": release after decay needs sustain");
        if (mapped != 0 && mapped != timed) throw new IllegalArgumentException(w + ": values on every time key or on none");
        String scale = choice(o.get("scale"), where + ".scale", ENVELOPE_SCALES);
        if (scale.equals("log") && mapped == 0) throw new IllegalArgumentException(where + ".scale: log needs values on every time key");
        return new Envelope(segments, scale.equals("log"), o.get("points") == null || bool(o.get("points"), where + ".points"),
                optString(o.get("fill_color"), where + ".fill_color").trim(), optString(o.get("display_color"), where + ".display_color").trim());
    }

    /** "percent", or {"range": [lo, hi], "decimals": n, "unit": "..."}, or {"map": [[value, "text"], ...]}. */
    private static Format format(Object o, String where) {
        if (o == null) return Format.PLUGIN;
        if (o instanceof String s) {
            if (s.trim().equalsIgnoreCase("percent")) return new Format("percent", 0, 100, 0, "%", List.of());
            if (s.trim().equalsIgnoreCase("plugin")) return Format.PLUGIN;
            throw new IllegalArgumentException(where + " must be \"percent\", \"plugin\" or an object");
        }
        Map<String, Object> m = map(o, where);
        String prefix = optString(m.get("prefix"), where + ".prefix"), suffix = optString(m.get("suffix"), where + ".suffix");
        boolean curved = m.containsKey("curve") || m.containsKey("points");
        if (m.containsKey("text")) { // {"text": "plugin", "prefix", "suffix"}: the plug-in's own text, with them around it
            if (!"plugin".equals(m.get("text"))) throw new IllegalArgumentException(where + ".text must be \"plugin\"");
            for (String k : m.keySet())
                if (!k.equals("text") && !k.equals("prefix") && !k.equals("suffix"))
                    throw new IllegalArgumentException(where + ": the plug-in's text takes only prefix and suffix, not " + k);
            return new Format("", 0, 1, 0, "", List.of(), prefix, suffix, null);
        }
        if (m.containsKey("prefix") || m.containsKey("suffix"))
            throw new IllegalArgumentException(where + ": prefix and suffix go with \"text\": \"plugin\"");
        if (m.containsKey("map")) {
            if (curved) throw new IllegalArgumentException(where + ": a map takes no curve or points");
            return new Format("map", 0, 1, 0, "", choices(m.get("map"), where + ".map"));
        }
        if (m.containsKey("curve") && !m.containsKey("range")) throw new IllegalArgumentException(where + ".curve needs a range");
        double lo = 0, hi = 1;
        if (m.containsKey("range")) {
            List<Object> r = list(m.get("range"), where + ".range");
            if (r.size() != 2) throw new IllegalArgumentException(where + ".range must be [low, high]");
            lo = number(r.get(0), where + ".range");
            hi = number(r.get(1), where + ".range");
        }
        int decimals = m.get("decimals") == null ? 0 : (int) Math.round(number(m.get("decimals"), where + ".decimals"));
        if (decimals < 0 || decimals > 6) throw new IllegalArgumentException(where + ".decimals must be 0 to 6");
        String unit = optString(m.get("unit"), where + ".unit");
        ValueMap scale = null;
        if (curved) { // the same curves as a control's "values": its ValueMap, from lo..hi (or the points)
            Map<String, Object> v = new java.util.HashMap<>();
            if (m.containsKey("points")) v.put("points", m.get("points"));
            else {
                v.put("min", lo);
                v.put("max", hi);
                v.put("curve", m.get("curve"));
            }
            scale = ValueMap.parse(v, where);
            lo = scale.min;
            hi = scale.max;
        }
        return new Format("range", lo, hi, decimals, unit, List.of(), "", "", scale);
    }

    /** [["name", value], ...] or [[value, "name"], ...]: values normalised 0..1. */
    private static List<Choice> choices(Object o, String where) {
        if (o == null) return List.of();
        List<Choice> out = new ArrayList<>();
        int i = 0;
        for (Object e : list(o, where)) {
            String w = where + "[" + i++ + "]";
            List<Object> pair = list(e, w);
            if (pair.size() != 2) throw new IllegalArgumentException(w + " must be [name, value]");
            Object a = pair.get(0), b = pair.get(1);
            String name = a instanceof String s ? s : string(b, w);
            double value = a instanceof String ? number(b, w) : number(a, w);
            if (value < 0 || value > 1) throw new IllegalArgumentException(w + ": values are normalised, 0 to 1");
            out.add(new Choice(name, value));
        }
        if (out.isEmpty()) throw new IllegalArgumentException(where + " is empty");
        return out;
    }

    private static Text text(Map<String, Object> o, String fontKey, String colourKey, String where) {
        return new Text(optString(o.get(fontKey), where + "." + fontKey).trim(), optString(o.get(colourKey), where + "." + colourKey).trim());
    }

    private static Place place(Map<String, Object> o, String where) {
        float align = position(o.get("align"), where + ".align", "left", "center", "right");
        float valign = position(o.get("valign"), where + ".valign", "top", "center", "bottom");
        Object knobs = o.get("align_knobs");
        return new Place(align, valign, gap(o.get("gap"), where + ".gap"), knobs == null || bool(knobs, where + ".align_knobs"),
                padding(o.get("padding"), where + ".padding"));
    }

    /** "left" / "center" / "right" (or top / center / bottom) as 0, 0.5, 1; -1 when absent. */
    private static float position(Object o, String what, String start, String middle, String end) {
        if (o == null) return -1;
        String v = string(o, what).trim().toLowerCase(Locale.ROOT);
        if (v.equals(start)) return 0;
        if (v.equals(middle) || v.equals("centre")) return 0.5f;
        if (v.equals(end)) return 1;
        throw new IllegalArgumentException(what + " must be " + start + ", " + middle + " or " + end);
    }

    private static boolean bool(Object o, String what) {
        if (o == null) return false;
        if (o instanceof Boolean b) return b;
        throw new IllegalArgumentException(what + " must be true or false");
    }

    /** A gap in layout units (0 allowed); -1 when absent (the default gap). */
    private static long gap(Object o, String what) {
        if (o == null) return -1;
        long n = Math.round(number(o, what));
        if (n < 0 || n > 2000) throw new IllegalArgumentException(what + " must be between 0 and 2000");
        return n;
    }

    /** A size in layout units; 0 when absent. */
    private static long size(Object o, String what) {
        if (o == null) return 0;
        long n = Math.round(number(o, what));
        if (n <= 0 || n > 2000) throw new IllegalArgumentException(what + " must be between 1 and 2000");
        return n;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o, String what) {
        if (o instanceof Map<?, ?> m) return (Map<String, Object>) m;
        throw new IllegalArgumentException(what + " must be an object");
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o, String what) {
        if (o instanceof List<?> l) return (List<Object>) l;
        throw new IllegalArgumentException(what + " must be a list");
    }

    private static String string(Object o, String what) {
        if (o instanceof String s) return s;
        if (o instanceof Double d && d == Math.rint(d)) return Long.toString(d.longValue()); // a whole number is read as its digits
        throw new IllegalArgumentException(what + " must be text");
    }

    private static String optString(Object o, String what) {
        return o == null ? "" : string(o, what);
    }

    private static double number(Object o, String what) {
        if (o instanceof Double d) return d;
        throw new IllegalArgumentException(what + " must be a number");
    }
}
