package bml.pluginpanels.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import bitwig.obf.aoL; // Bitwig's slider for a decimal parameter (value atom), as its device panels make it
import bitwig.obf.aqc; // Bitwig's slider for a whole-number parameter (value atom), as its device panels make it
import bitwig.obf.LJt; // a text value
import bitwig.obf.OpO; // a size fixed at the widget's preferred size
import bitwig.obf.Sxr; // a fixed size (layout units)
import bitwig.obf.Xth; // a device's output level meter
import bitwig.obf.aEJ; // Bitwig's meter on a value
import bitwig.obf.aEM; // a meter's orientation
import bitwig.obf.anX; // Bitwig's value-text converter for a plug-in knob
import bitwig.obf.aoH; // Bitwig's number field for a decimal parameter, as its device panels make it
import bitwig.obf.apY;
import bitwig.obf.aty; // Bitwig's slider for a plug-in parameter (its parameter list's bare slider) // Bitwig's number field for a whole-number parameter, as its device panels make it
import bitwig.obf.dNN; // Bitwig's bare number field
import bitwig.obf.dNe; // a converter between values and texts (typed entry)
import bitwig.obf.egs; // the theme's number-field styles
import bitwig.obf.hSh; // a decimal parameter (value atom)
import bitwig.obf.uN3; // a value atom, as Bitwig's widgets bind it
import bitwig.obf.VR3; // a whole-number parameter (value atom)
import bitwig.obf.aoW; // Bitwig's plug-in parameter row: name, slider, value
import bitwig.obf.avo; // Bitwig's VU meter
import bitwig.obf.dAa; // a push button
import bitwig.obf.dAd; // a button
import bitwig.obf.dBE; // Bitwig's button group chooser (its devices' stacked or side-by-side mode buttons)
import bitwig.obf.dBL; // a widget showing one of a list of items (the dropdown, the button group chooser)
import bitwig.obf.dBX; // Bitwig's dropdown
import bitwig.obf.dWb; // a vertical or horizontal group of widgets
import bitwig.obf.dnF; // a padding around a widget (can fill its background)
import bitwig.obf.dns; // a widget, as Bitwig types it (binds properties)
import bitwig.obf.duY; // a text label
import bitwig.obf.dve; // a widget
import bitwig.obf.dNv; // Bitwig's bare knob (the knob inside its knob widgets)
import bitwig.obf.dWh; // Bitwig's line widget (separators)
import bitwig.obf.dyC; // a widget, as a container's child
import bitwig.obf.eeY; // a theme colour
import bitwig.obf.efU; // a knob style
import bitwig.obf.eeG; // a button group chooser style
import bitwig.obf.egC; // a dropdown (popup chooser) style
import bitwig.obf.ejf; // a button group chooser style, as the chooser takes it
import bitwig.obf.efu; // a theme font
import bitwig.obf.egY; // a theme button style
import bitwig.obf.ejE; // a font, as a label takes it
import bitwig.obf.ejt; // a colour, as a widget takes it
import bitwig.obf.elA; // a widget style
import bitwig.obf.iok; // a colour
import bitwig.obf.jsd; // a device in a device chain
import bitwig.obf.kn; // a widget's natural size
import bitwig.obf.ljb; // a level meter
import bitwig.obf.svm; // a size policy
import bitwig.obf.tft; // one channel's meter value
import bitwig.obf.sO3; // a fixed text, as a button takes it
import bitwig.obf.w3; // Bitwig's standard sizes
import bml.api.Bml;
import bml.pluginpanels.internal.Layouts.Column;
import bml.pluginpanels.internal.Layouts.Item;
import bml.pluginpanels.internal.Layouts.Layout;
import com.bitwig.base.geom.Dgc; // where a widget places its content in its own box (left, centre, ...)
import com.bitwig.flt.document.core.master.device.FDA; // a device, as stored (its meters)
import com.bitwig.flt.widget.core.device.OFG; // Bitwig's body for a plug-in device

/**
 * Builds a layout's page for a loaded plug-in, or returns Bitwig's own page: when no layout
 * matches, when the layout names a parameter the plug-in doesn't have, or when building fails.
 * Every failure is logged in one line (once per message) and never reaches Bitwig.
 */
final class Panels {
    static final Bml.Mod MOD = Bml.mod("plugin-panels-framework");

    // sizes and spacing in layout units (also in the theme sheet, CopyTheme)
    static final long BAR_WIDTH = 13;
    static final long BAR_HEIGHT = 56;
    static final long LEVEL_WIDTH = 4;     // as Bitwig's own gain-reduction meter
    static final long ENVELOPE_WIDTH = 120;
    static final long ENVELOPE_HEIGHT = 50;
    static final long PAD = 4;             // padding, gaps between columns and between a row's items
    static final long COLUMN_GAP = 2;      // between a column's items
    static final long PAGE_GAP = 3;        // between the title line and the page (nothing comes after the page: no gap under it)
    static final long LINE_GAP = 1;        // between a control's label, control and value text
    static final long TAB_GAP = 2;         // between page tabs
    static final long BACKGROUND_PAD = 2;  // around a column with a background (an item's fills its own box)
    static final double BACKGROUND_TINT = 0.12; // a mode colour's share in the background tint
    static final long ICON_SIZE = 17; // an icon label's default size: Bitwig's smallest standard control size
    static final long DIVIDER = 1;    // a divider line's width

    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    /** The control kinds whose value text the status bar takes (StatusText): those that draw it in the layout's format. */
    private static final Set<String> STATUS_KINDS = Set.of("knob", "value", "number", "slider");

    private Panels() {
    }

    /** Logs a failure once per key; {@code t} may be null for a one-line message. */
    static void report(String key, String message, Throwable t) {
        if (!REPORTED.add(key + "\n" + message)) return;
        if (t == null) MOD.log(message);
        else MOD.log(message, t);
    }

    /**
     * The page for the plug-in's Parameters tab: the layout's, or {@code bitwigPage}. With the search
     * field kept, Bitwig's own list stays built next to the layout's shell: the shell shows while the
     * search text is empty, the list (filtered by Bitwig) while text is typed (as adoxe (Daniil)'s
     * "Design: Device Panels" plug-in cards do; also his top alignment and width from the columns).
     */
    static dve parametersPage(OFG body, Plugin plugin, dve bitwigPage) {
        Layout layout = Layouts.find(plugin);
        synchronized (OPEN) {
            OPEN.put(body, layout == null ? NO_PANEL : layout);
        }
        if (layout == null) {
            PanelHooks.forget(plugin.contents);
            synchronized (SHOWN) {
                SHOWN.remove(body);
            }
            return bitwigPage;
        }
        try {
            Builder builder = new Builder(body, plugin, layout);
            dve panel = builder.build();
            dWb withList = null;
            if (layout.bar().right() && layout.bar().list()) { // the bar's Layout and List modes: the shell and Bitwig's list, one shown
                withList = dWb.qFI(); // vertical: the shell, Bitwig's list
                withList.TtY(true);   // as wide as the pages' area: the list fills it (the body's width is fixed)
                withList.HL(panel);
                withList.HL(bitwigPage);
                ViewModes.of(body).attach(panel, bitwigPage); // kept per body: Bitwig builds this page again each time it shows
            }
            PanelHooks.panelBuilt(plugin.contents, layout, builder.container, builder.modes); // the toolbar hooks follow the layout only for a built shell
            // the body's width (Bitwig's is 170): the layout's, else the sum of its fixed column widths, else fixed
            // at the content's preferred width, so Bitwig never squeezes the shell (a squeezed row shrinks its
            // labels to "Abc...")
            long width = layout.width() > 0 ? layout.width() : builder.fixedWidth();
            long bar = layout.bar().barWidth();
            ViewModes view = ViewModes.of(body); // the body's kept width, across Bitwig's rebuilds of this page
            if (view.keptWidth() > 0) {
                body.a_(FreeSize.exactly(view.keptWidth())); // kept when the shell first showed: a rebuild (e.g. after the sidechain page) keeps it
            } else {
                // the layout's width (and the bar's), else the content's; kept as measured once the shell has shown
                // (Bitwig rounds each part to pixels, so it can be a unit away from the sum), so
                // Bitwig's other pages and its list take exactly the shell's width
                body.a_(width > 0 ? FreeSize.exactly(width + bar) : OpO.cfM());
                builder.fit.keepWidth(units -> view.width(units, bar));
            }
            body.wGc.E3(0f); // the page switcher's content at the top (Bitwig centres its list vertically)
            builder.bodyBackground(); // the whole body, toolbar included
            MOD.log("shell for " + plugin.format() + " " + Plugin.header(plugin) + " from " + layout.source());
            if (withList != null) return withList;
            if (!layout.search() || !layout.toolbar()) return panel; // no search field: the shell alone
            dWb both = dWb.qFI(); // vertical: the shell, Bitwig's list
            both.HL(panel);
            both.HL(bitwigPage);
            synchronized (SHOWN) {
                SHOWN.put(body, new Shown(new WeakReference<>(panel), new WeakReference<>(bitwigPage)));
            }
            searchChanged(body);
            return both;
        } catch (LayoutError e) {
            report("layout:" + layout.source(), layout.source() + ": " + e.getMessage() + "; showing Bitwig's panel for " + plugin.name(), null);
        } catch (Throwable t) {
            report("build:" + layout.source(), layout.source() + ": building the shell failed; showing Bitwig's panel for " + plugin.name(), t);
        }
        return bitwigPage;
    }

    /** A shell and Bitwig's list beside it, for one plug-in body. */
    private record Shown(WeakReference<dve> panel, WeakReference<dve> list) {
    }

    private static final Map<OFG, Shown> SHOWN = new WeakHashMap<>();

    /** Every plug-in body whose Parameters page was built, with the layout it was built with ({@link #NO_PANEL}: Bitwig's own page). */
    private static final Map<OFG, Object> OPEN = new WeakHashMap<>();
    private static final Object NO_PANEL = new Object();

    /**
     * The shells may have changed (a shell saved, a file added, edited or removed, another choice made): every
     * open plug-in body whose shell is now another (or another version of its file) is built again, as Bitwig
     * builds it when the plug-in loads, so it shows the new shell at once. Shell files are read again only when
     * their size or time changed, so a body whose shell is unchanged keeps the same layout and is left as it is.
     * Runs on Bitwig's UI thread. Returns how many bodies were built again.
     */
    static int refreshOpen() {
        List<Map.Entry<OFG, Object>> open;
        synchronized (OPEN) {
            open = new ArrayList<>(OPEN.entrySet());
        }
        int rebuilt = 0;
        for (Map.Entry<OFG, Object> e : open) {
            OFG body = e.getKey();
            try {
                Plugin plugin = body == null ? null : Plugin.of(body.Scv()); // Scv(): the body's plug-in
                if (plugin == null) continue;
                Layout now = Layouts.find(plugin);
                if ((now == null ? NO_PANEL : now) == e.getValue()) continue; // the same shell, unchanged
                PanelHooks.forget(plugin.contents);
                ViewModes.of(body).forgetWidth(); // the new shell measures its own width
                body.a_(new Sxr(170L)); // Bitwig's own width for the body, as it sets it when the plug-in loads
                body.wGc.MYI(); // Bitwig builds the body again for its current state: toolbar and pages
                rebuilt++;
                MOD.log("shell for " + plugin.name() + " changed: its device is shown again");
            } catch (Throwable t) {
                report("refresh:" + t, "showing a changed shell failed; it shows when the plug-in is next loaded", t);
            }
        }
        return rebuilt;
    }

    /**
     * Bitwig has applied the body's search text to its list: an empty text shows the shell, any text
     * Bitwig's list (which it has just filtered).
     */
    static void searchChanged(OFG body) {
        Shown shown;
        synchronized (SHOWN) {
            shown = SHOWN.get(body);
        }
        if (shown == null) return;
        String text = body.hUR == null ? null : body.hUR.lYc(); // the body's page state: its search text
        boolean searching = text != null && !text.isBlank();
        dve panel = shown.panel().get(), list = shown.list().get();
        if (panel != null) panel.Dah(!searching); // shown or hidden
        if (list != null) list.Dah(searching);
    }

    /**
     * A region of another device's shell (a Grid device's): {@code layout} has one canvas; its references are paths,
     * resolved by {@code paths}. Throws {@link LayoutError} (or IllegalArgumentException from reading it) with the
     * reason when it can't be built.
     */
    static dve region(dve host, String owner, Layout layout, java.util.function.Function<String, Param> paths, Object contents) {
        return new Builder(host, owner, paths, layout, contents).region();
    }

    /** The layout that matches the plug-in, or null (for the toolbar: no search field, or no toolbar). */
    static Layout layoutFor(Plugin plugin) {
        return plugin == null ? null : Layouts.find(plugin);
    }

    /** A layout that can't be built for this plug-in (an unknown parameter). */
    static final class LayoutError extends RuntimeException {
        LayoutError(String message) {
            super(message);
        }
    }

    /** A theme colour by name (as {@code themed}'s theme has it), or "#rrggbb[aa]"; null (logged once) when unknown. */
    static eeY colourOf(dve themed, String name, String source, String where) {
        eeY c = null;
        if (name.startsWith("#") && (name.length() == 7 || name.length() == 9)) {
            try {
                long v = Long.parseLong(name.substring(1), 16);
                int r, g, b, a = 255;
                if (name.length() == 9) { a = (int) (v & 0xFF); v >>= 8; }
                r = (int) (v >> 16 & 0xFF); g = (int) (v >> 8 & 0xFF); b = (int) (v & 0xFF);
                c = eeY.cfM("plugin-panels " + name, iok.cfM(r, g, b).cfM(a / 255F)); // as a theme-style colour, with its alpha
            } catch (NumberFormatException e) {
                c = null;
            }
        } else {
            c = themed.jl_().BAa().cfM(name); // the theme's colours, by name
        }
        if (c == null) report("colour:" + name, source + ": unknown colour '" + name + "' (" + where + "); left out", null);
        return c;
    }

    // ---------- Resolving parameters ----------

    private static final class Resolver {
        final List<Param> params;
        final java.util.function.Function<String, Param> paths; // a region's references: paths (null for a plug-in's)
        final Set<Param> used = new HashSet<>();

        Resolver(List<Param> params) {
            this.params = params;
            this.paths = null;
        }

        Resolver(java.util.function.Function<String, Param> paths) {
            this.params = List.of();
            this.paths = paths;
        }

        /**
         * The parameter an explicit reference names; "a|b" tries each alternative in turn (a name that
         * differs between formats or versions). Throws LayoutError when none matches.
         */
        Param named(String ref) {
            if (ref.indexOf('|') < 0) return one(ref);
            for (String alternative : ref.split("\\|")) {
                if (alternative.isBlank()) continue;
                try {
                    return one(alternative.trim());
                } catch (LayoutError e) {
                    // try the next alternative
                }
            }
            throw new LayoutError("unknown parameter '" + ref + "'");
        }

        private Param one(String ref) {
            if (paths != null) { // a path to a parameter of the device ("3/CUTOFF": module 3's, "@ID": the device's own)
                Param p = paths.apply(ref);
                if (p == null) throw new LayoutError("unknown parameter '" + ref + "'");
                return p;
            }
            if (ref.startsWith("#")) {
                int n;
                try {
                    n = Integer.parseInt(ref.substring(1).trim());
                } catch (NumberFormatException e) {
                    throw new LayoutError("bad parameter position '" + ref + "'");
                }
                if (n < 1 || n > params.size()) throw new LayoutError("no parameter " + ref + " (the plug-in has " + params.size() + ")");
                return params.get(n - 1);
            }
            String id = ref.regionMatches(true, 0, "id:", 0, 3) ? ref.substring(3).trim() : ref;
            for (Param p : params) if (p.id().equalsIgnoreCase(id)) return p;
            for (Param p : params) if (p.name().trim().equalsIgnoreCase(ref)) return p;
            String key = loose(ref); // then ignoring case, spaces, underscores and hyphens ("PreDelay" = "Pre Delay")
            if (!key.isEmpty()) for (Param p : params) if (loose(p.name()).equals(key)) return p;
            throw new LayoutError("unknown parameter '" + ref + "'");
        }

        private static String loose(String name) {
            StringBuilder b = new StringBuilder(name.length());
            for (char c : name.toCharArray()) if (c != ' ' && c != '_' && c != '-') b.append(Character.toLowerCase(c));
            return b.toString();
        }

        /** The next unused parameter of a kind ("auto:knob", "auto:list", "auto:toggle"), or null. */
        Param auto(String ref) {
            if (paths != null) throw new LayoutError("automatic references (" + ref + ") are for plug-ins");
            for (Param p : params) {
                if (used.contains(p)) continue;
                int steps = p.steps();
                boolean fits = switch (ref.toLowerCase()) {
                    case "auto:knob" -> steps == 0;
                    case "auto:list" -> steps >= 3 && p.stepNames().length >= 3;
                    case "auto:toggle" -> steps == 2;
                    default -> throw new LayoutError("unknown automatic reference '" + ref + "' (auto:knob, auto:list, auto:toggle)");
                };
                if (fits) return p;
            }
            return null;
        }
    }

    private static boolean isAuto(String ref) {
        return ref.regionMatches(true, 0, "auto:", 0, 5);
    }


    // ---------- Building ----------

    private static final class Builder {
        final OFG body;          // Bitwig's plug-in body (null for a region of another device)
        final Plugin plugin;     // the plug-in (null for a region of another device)
        final Object contents;   // a region's device contents (a Grid device's), for its meters; null when not known
        final dve themed;        // a widget the theme comes from: the plug-in body, or the region's host
        final String owner;      // the plug-in's or device's name, for the log
        final Resolver resolver; // the layout's references to parameters
        final Layout layout;
        final Map<Item, Param> resolved = new IdentityHashMap<>();
        /** An envelope's parameters, one per segment; null where the plug-in doesn't have it. */
        final Map<Item, Param[]> envelopes = new IdentityHashMap<>();
        final Map<Item, Map<String, Param>> viewRoles = new IdentityHashMap<>(); // a custom view's roles: null for none
        /** A control's alternatives: the parameter it shows follows other parameters' values. */
        final Map<Item, Alternatives> switches = new IdentityHashMap<>();
        /** The items' and columns' visible_if and enabled_if, on the plug-in's parameters, and what follows them. */
        private final Map<Object, Conditions.Pair> conditions = new IdentityHashMap<>();
        private final Conditions.Watch watch = new Conditions.Watch();
        /** A page's canvas with conditions, or in a column with them, paints its own section backgrounds, so they follow it. */
        private boolean ownFills;
        /** The row being built and its knob aligner (null outside rows, or when the row doesn't align knobs). */
        private Item row;
        private RowAligner aligner;
        /** The rows whose knobs are lined up. */
        private int alignedRows;
        /** The width of a knob cell here (layout units): its column's or its share of a row's fixed width; 0: its content's. */
        private long cellWidth;
        /** The layout's mode colours, or null. */
        private ModeColours modes;
        /** The shell's height fit (and width keeper). */
        HeightFit fit;
        /** Where Bitwig's container button goes when the layout has no toolbar row (at the end of the title line), else null. */
        dWb container;
        /** The page shown: the title line's chooser, page buttons and the toolbar's page pieces turn it. */
        PageValue pageValue;
        /** The pages' section backgrounds, painted by the body (SectionEdges); the canvases' own boxes and their colours. */
        final SectionEdges.Body edges = new SectionEdges.Body();
        private final Map<Item, eeY> fillColours = new IdentityHashMap<>();
        private final Map<Item, dve> canvases = new IdentityHashMap<>();

        Builder(OFG body, Plugin plugin, Layout layout) {
            this.body = body;
            this.plugin = plugin;
            this.contents = plugin.contents;
            this.themed = body;
            this.owner = plugin.name();
            this.resolver = new Resolver(plugin.parameters().stream().map(Param::of).toList());
            this.layout = layout;
        }

        /** A region of another device: references are paths, resolved by {@code paths} (null: not there). */
        Builder(dve themed, String owner, java.util.function.Function<String, Param> paths, Layout layout, Object contents) {
            this.body = null;
            this.plugin = null;
            this.contents = contents;
            this.themed = themed;
            this.owner = owner;
            this.resolver = new Resolver(paths);
            this.layout = layout;
        }

        /**
         * The layout's page: the title line (the plug-in's name and, with several pages, the page
         * chooser) over the columns, in Bitwig's scaled container so {@link HeightFit} can zoom it
         * down to the chain's height.
         */
        dve build() {
            resolve();
            dWb page = dWb.qFI(); // vertical
            page.TMF((int) PAGE_GAP); // spacing
            List<Layouts.Page> pages = layout.pages();
            pageValue = PanelHooks.pages(plugin.contents, layout); // shared with the toolbar's page pieces
            boolean chooser = pages.size() > 1 && !layout.chooser().equals("none"); // left out: page buttons or toolbar pieces turn them
            dWb top = dWb.ELS(); // horizontal: name, chooser
            top.TMF((int) PAD * 2);
            top.UNj(0.5f); // centred on one line
            if (layout.title()) top.HL(text(owner, layout.texts().title(), "title")); // the shell's header: the plug-in's name
            if (chooser) top.HL(chooser(pageValue));
            if (!layout.toolbar()) { // no toolbar row: Bitwig's container button moves to the right end of this line (PanelHooks)
                top.cfM(Filler.create(), 1f); // takes the line's spare width, so the button sits at the right
                container = dWb.ELS();
                top.HL(container);
            }
            if (layout.title() || chooser || !layout.toolbar()) page.HL(top);
            dve[] views = new dve[pages.size()];
            // every page built now, in one tree; only the shown one visible (as adoxe (Daniil)'s plug-in cards switch their local pages)
            for (int i = 0; i < views.length; i++) {
                views[i] = safePage(pages, i);
                views[i].Dah(i == pageValue.page()); // the page shown (the first, unless this body has turned it)
                page.HL(views[i]);
            }
            LayoutScale scaled = LayoutScale.create();    // Bitwig's scaled container (as zoomable device views use it)
            long[] pad = padding();
            dnF padded;
            if (layout.stripe() != null) { // the accent stripe along the top edge, in the top padding
                padded = ModeColours.Striped.around(page, pad, stripeColour(), layout.stripe().height());
                if (applies("stripe")) modes.repaints(padded);
            } else {
                padded = dnF.cfM((int) pad[0], (int) pad[1], (int) pad[2], (int) pad[3]); // left, right, top, bottom
                padded.cfM((dyC) page);
            }
            scaled.cfM((dyC) padded);                     // its one child: the padded page
            fit = new HeightFit(body, scaled, layout.source());
            fit.alignedRows(alignedRows);
            sectionEdges(pages, layout.title() || chooser || !layout.toolbar(), scaled);
            if (views.length > 1) pageValue.addListener(event -> { // another page: show it, and fit again
                for (int i = 0; i < views.length; i++) views[i].Dah(i == pageValue.page());
                fit.again();
            });
            return scaled;
        }

        /**
         * The pages' section backgrounds, painted by the body from now on (SectionEdges): each page that is one canvas,
         * and the sides where a background's section touches the layout's edge: left always, right and bottom unless
         * a footer is under it, top unless a title line is over it. Right and top stop at the shell beside a right-hand
         * bar or under Bitwig's toolbar row.
         */
        private void sectionEdges(List<Layouts.Page> pages, boolean titleLine, dve panel) {
            if (body == null) return;
            boolean rightBar = layout.bar() != null && layout.bar().right();
            edges.panel = new WeakReference<>(panel);
            edges.rightToBody = !rightBar;
            edges.topToBody = !layout.toolbar() || rightBar; // no toolbar row over the shell (a right-hand bar takes its buttons)
            for (Layouts.Page page : pages) {
                if (page.columns().size() != 1 || page.columns().get(0).items().size() != 1) continue;
                Item cv = page.columns().get(0).items().get(0);
                dve widget = canvases.get(cv);
                if (widget == null || conditions.containsKey(cv) || conditions.containsKey(page.columns().get(0))) continue; // it paints them itself
                boolean footer = !page.footer().isEmpty();
                List<SectionEdges.Fill> fills = new ArrayList<>();
                for (Item f : cv.children()) {
                    eeY c = fillColours.get(f);
                    if (c == null) continue;
                    long x = f.at().x(), y = f.at().y();
                    fills.add(new SectionEdges.Fill(c, x, y, f.width(), f.height(), x <= 0, x + f.width() >= cv.width(),
                            y <= 0 && !titleLine, y + f.height() >= cv.height() && !footer));
                }
                if (!fills.isEmpty()) edges.pages.add(new SectionEdges.Page(new WeakReference<>(widget), fills));
            }
            SectionEdges.register(body, edges);
            if (!edges.pages.isEmpty() && applies("background_tint")) modes.repaints(body); // the body paints the tinted backgrounds
        }

        /** A region of another device: the layout's one canvas (its first item), built after resolving its references. */
        dve region() {
            resolve();
            Item canvas = layout.pages().get(0).columns().get(0).items().get(0);
            return canvas(canvas, "region");
        }

        /** Whether a column has spacers among its items (they then take its spare height, not valign). */
        private static boolean spacers(Column column) {
            return column.items().stream().anyMatch(i -> i.kind().equals("spacer"));
        }

        /** The stripe's colour: the layout's, else the theme's knob value colour; in the mode colour when the layout says so. */
        private eeY stripeColour() {
            String c = layout.stripe().colour();
            eeY own = c.isEmpty() ? themeColour("Knob Value Color") : colour(c, "stripe");
            return tinted("stripe", own, 1);
        }

        /** Whether the layout's mode colours show on {@code target}. */
        private boolean applies(String target) {
            return modes != null && layout.modes().applies(target);
        }

        /** {@code own}, or a colour that follows the mode when the mode colours show on {@code target}. */
        private eeY tinted(String target, eeY own, double amount) {
            return applies(target) ? modes.new Colour(target, own, amount) : own;
        }

        /**
         * The layout's mode colours: the parameter, its modes' names (the choices of a dropdown on it, else its
         * step names) and each mode's colour. A parameter the plug-in lacks fails the layout, unless
         * {@code min_resolved} is under 100 (then no mode colours, logged).
         */
        private ModeColours modeColours(Resolver resolver, List<Item> all) {
            Layouts.Modes spec = layout.modes();
            if (spec == null) return null;
            Param p;
            try {
                p = resolver.named(spec.param());
            } catch (LayoutError e) {
                if (layout.minResolved() >= 100) throw new LayoutError("mode_colors: " + e.getMessage());
                report("modes:" + layout.source() + ":" + owner, layout.source() + ": " + owner + " has no '" + spec.param() + "'; no mode colours", null);
                return null;
            }
            List<Layouts.Choice> names = List.of();
            for (Item item : all) {
                if (chooser(item) && resolved.get(item) == p && !item.choices().isEmpty()) {
                    names = item.choices(); // the first dropdown (or option list) with choices on the parameter
                    break;
                }
            }
            List<String> known = new ArrayList<>();
            if (!names.isEmpty()) for (Layouts.Choice c : names) known.add(c.name().trim().toLowerCase(java.util.Locale.ROOT));
            else for (String s : p.stepNames()) known.add(s.trim().toLowerCase(java.util.Locale.ROOT));
            if (known.isEmpty()) throw new LayoutError("mode_colors: '" + spec.param() + "' has no dropdown with choices and no step names to name its modes");
            Map<String, Map<String, iok>> colours = new HashMap<>();
            List<String> unknown = new ArrayList<>();
            for (Map.Entry<String, Map<String, String>> e : spec.colours().entrySet()) {
                String key = e.getKey().toLowerCase(java.util.Locale.ROOT);
                if (!known.contains(key)) unknown.add(e.getKey());
                Map<String, iok> byTarget = new HashMap<>();
                for (Map.Entry<String, String> t : e.getValue().entrySet()) {
                    eeY c = colour(t.getValue(), "mode_colors " + e.getKey() + (t.getKey().isEmpty() ? "" : " " + t.getKey())); // logged when unknown
                    if (c != null) byTarget.put(t.getKey(), c.cfM(themed)); // as the theme shows it now
                }
                colours.put(key, byTarget);
            }
            if (!unknown.isEmpty())
                report("modes-unknown:" + layout.source() + ":" + owner, layout.source() + ": mode_colors " + unknown + " are not modes of '" + spec.param() + "'; never shown", null);
            return new ModeColours(p, names, colours, spec.mix());
        }

        /** The knob's value arc in the mode colour (its style otherwise the knob's own). */
        private void tintArc(dNv knob, Item item) {
            if (!applies("knob_arc")) return;
            efU base = item.knobStyle().isEmpty() ? themed.jl_().Mph().IwV() : themed.jl_().Mph().cfM(item.knobStyle()); // the theme's default style, or the item's
            if (base == null) return;
            eeY own = knob.FCz() != null ? knob.FCz() : base.ODA(); // the arc's own colour: the knob's, else the style's value_color
            eeY arc = modes.new Colour("knob_arc", own, 1);
            knob.MRY((efU) new ModeColours.KnobStyle(base, arc)); // the arc when the style uses its value_color
            knob.IwV(arc); // the arc otherwise: the knob's own colour (dNv.JqA)
            modes.repaints(knob);
        }

        private long[] padding() {
            long[] p = layout.sizes().padding();
            return p != null ? p : new long[] { PAD, PAD, PAD, PAD };
        }

        /**
         * The shell's width when every column of every page has a fixed width: padding, columns and the
         * gaps between them (a divider is drawn inside its gap; the widest page). 0 when a column takes
         * its content's width.
         */
        long fixedWidth() {
            long widest = 0;
            long gap = layout.gap() >= 0 ? layout.gap() : PAD;
            for (Layouts.Page page : layout.pages()) {
                long w = 0;
                for (Column column : page.columns()) {
                    if (column.width() <= 0) return 0;
                    w += column.width();
                }
                w += gap * Math.max(0, page.columns().size() - 1);
                widest = Math.max(widest, w);
            }
            long[] pad = padding();
            return widest + pad[0] + pad[1];
        }

        /** Bitwig's own widgets to choose the page: a row of toggle buttons (tabs), or a dropdown. */
        private dve chooser(PageValue pages) {
            if (layout.chooser().equals("dropdown")) return PageButtons.menu(pages);
            return PageButtons.tabs(pages, layout.pages().stream().map(Layouts.Page::name).toList(), false, false, TAB_GAP);
        }

        /**
         * A page button ({"page": "previous" | "next" | n}): Bitwig's push button for the previous or next page, or
         * its toggle button for page n, lit while that page shows. Its text: the label, else the page's name (or
         * number) for page n and an arrow for previous and next; an icon of Bitwig's replaces the arrow.
         */
        private dve pageButton(Item item) {
            String icon = item.icon().isEmpty() ? "" : iconPath(item.icon());
            String label = item.hideLabel() ? "" : item.label();
            dve button;
            if (item.ref().equals("previous") || item.ref().equals("next")) {
                button = PageButtons.step(pageValue, item.ref().equals("previous") ? -1 : 1, label, icon, layout.wrap());
            } else {
                int index = Integer.parseInt(item.ref()) - 1;
                String name = layout.pages().get(index).name();
                String text = item.hideLabel() ? "" : !label.isEmpty() ? label : icon.isEmpty() ? (name.isEmpty() ? item.ref() : name) : "";
                button = PageButtons.page(pageValue, index, text, icon, name.isEmpty() || name.equals(text) ? "" : name);
            }
            button.MRY(w3.MRY); // Bitwig's row height
            if (!item.style().isEmpty()) {
                if (button instanceof dAd toggle) { // a page's toggle button: the theme's button style, by name
                    egY style = themed.jl_().znC().cfM(item.style());
                    if (style == null) report("button-style:" + item.style(), layout.source() + ": unknown button style '" + item.style() + "'; Bitwig's default used", null);
                    else toggle.cfM((elA) style);
                } else if (button instanceof dAa push) {
                    push.tp2(item.style()); // a push button's style, by name (as Bitwig's own push buttons name theirs)
                }
            }
            size(button, item);
            return button;
        }

        /** A page's widget; never throws into Bitwig (an empty group and a log line instead). */
        private dve safePage(List<Layouts.Page> pages, int i) {
            try {
                return pageView(pages.get(i));
            } catch (LayoutError e) {
                throw e;
            } catch (Throwable t) {
                report("page:" + layout.source(), layout.source() + ": building a page failed", t);
                return dWb.qFI();
            }
        }

        /** A page: its columns, and under them its footer row. */
        private dve pageView(Layouts.Page page) {
            dve columns = columns(page);
            if (page.footer().isEmpty()) return columns;
            dWb view = dWb.qFI(); // vertical
            view.HL(columns);
            if (layout.sizes().footerGap() > 0) view.HL(Gap.down(view, layout.sizes().footerGap()));
            dWb footer = dWb.ELS(); // horizontal
            footer.TMF((int) (layout.gap() >= 0 ? layout.gap() : PAD));
            footer.UNj(0.5f); // its items centred on one line
            long outer = cellWidth;
            cellWidth = 0;
            try {
                for (Item item : page.footer()) add(footer, item, true, "footer");
            } finally {
                cellWidth = outer;
            }
            view.HL(footer);
            return view;
        }

        private dve columns(Layouts.Page shown) {
            dWb columns = dWb.ELS(); // horizontal; the gaps are widgets, a divider is drawn in the middle of its gap
            columns.TMF(0);
            columns.TtY(true); // a divider runs the full height
            long gap = layout.gap() >= 0 ? layout.gap() : PAD;
            Gap.Columns gaps = new Gap.Columns(columns);
            boolean first = true;
            boolean headers = shown.columns().stream().anyMatch(c -> !c.header().isEmpty()); // then every column has a header line
            int index = 0;
            for (Column column : shown.columns()) {
                index++;
                if (!first) {
                    gaps.gap(gap, column.divider() || layout.dividers() ? divider() : null, DIVIDER);
                }
                first = false;
                dWb items = dWb.qFI(); // the column's items; its gap is between items, not under the header
                items.TMF((int) (column.place().gap() >= 0 ? column.place().gap() : COLUMN_GAP));
                if (column.place().align() >= 0) items.UNj(column.place().align()); // the column's items, left / centre / right
                else if (column.width() > 0) items.UNj(0.5f); // a fixed column centres its items
                long inner = column.width() > 0 ? Math.max(1, column.width() - column.place().across()) : 0; // its padding is inside its width
                if (inner > 0) items.a_(FreeSize.exactly(inner)); // exactly its width, whatever it shows
                dWb col = items;
                if (headers) {
                    col = dWb.qFI();
                    col.TMF(0);
                    // an empty header still takes its line, so the labels under it line up across columns
                    duY header = text(column.header().isEmpty() ? " " : column.header(), column.headerText().or(layout.texts().header()), "header");
                    if (applies("header")) {
                        String own = column.headerText().or(layout.texts().header()).colour();
                        header.Hnt((ejt) tinted("header", own.isEmpty() ? null : colour(own, "header"), 1)); // the header's text colour, following the mode
                        modes.repaints(header);
                    }
                    col.HL(fixLine(header, inner, layout.sizes().headerHeight()));
                    if (spacers(column)) col.cfM(items, 1f); // the items take the column's spare height: their spacers share it
                    else col.HL(items);
                }
                long outer = cellWidth;
                cellWidth = inner;
                ownFills = conditions.containsKey(column);
                try {
                    for (Item item : column.items()) add(items, item, false, "column " + index);
                } finally {
                    cellWidth = outer;
                    ownFills = false;
                }
                dve full = col;
                if (layout.fillHeight() && !spacers(column)) { // the column as tall as its row: the spare height above, below or around its content (valign)
                    dWb tall = dWb.qFI(); // vertical
                    tall.TMF(0);
                    float v = column.place().valign();
                    if (v >= 0.25f) tall.cfM(Filler.create(), 1f);      // center, bottom: room above
                    tall.HL(col);
                    if (v < 0.75f) tall.cfM(Filler.create(), 1f);       // top (default), center: room below
                    full = tall;
                }
                dve inside = padded(full, column.place().padding());
                dve placed = background(inside, column.background(), "column " + column.header(), BACKGROUND_PAD);
                gaps.column(conditional(placed, column), column.width() <= 0 ? 0 : column.width() + (placed == inside ? 0 : 2 * BACKGROUND_PAD));
            }
            return columns;
        }

        /**
         * A text line of a fixed size: {@code width} and {@code height} in layout units (0: the text's own),
         * with the text centred in it. The line is a padding widget of that size around the label: a padding
         * places its child by the child's own alignment (Bitwig's row and column groups don't), and the label
         * keeps its text's width. A fixed line never changes size with its text, so a new value never lays
         * the shell out again.
         */
        private static dve fixLine(dve label, long width, long height) {
            if (width <= 0 && height <= 0) return label;
            label.cfM(Dgc.lYc); // centred in its padding, both ways
            dnF line = dnF.cfM(0, 0, 0, 0); // a padding of nothing around the label
            line.cfM((dyC) label);
            if (width > 0) line.a_(FreeSize.exactly(width));
            if (height > 0) line.MRY(FreeSize.exactly(height));
            return line;
        }

        /** A column's or row's padding around it: [left, right, top, bottom] in layout units; none when null. */
        private static dve padded(dve widget, long[] padding) {
            if (padding == null) return widget;
            dnF box = dnF.cfM((int) padding[0], (int) padding[1], (int) padding[2], (int) padding[3]); // left, right, top, bottom
            box.cfM((dyC) widget);
            return box;
        }

        /** The layout's background on Bitwig's whole plug-in body, so it covers the toolbar too. */
        void bodyBackground() {
            if (layout.background().isEmpty()) return;
            eeY fill = colour(layout.background(), "layout background");
            if (fill == null) return;
            body.UNj(tinted("background_tint", fill, BACKGROUND_TINT)); // the body is a padding widget: filled with the colour (tinted by the mode)
            if (applies("background_tint")) modes.repaints(body);
        }

        /** Explicit references first, so automatic ones skip what the layout already shows. */
        private void resolve() {
            List<Item> all = new ArrayList<>();
            for (Layouts.Page page : layout.pages()) {
                for (Column column : page.columns()) flatten(column.items(), all);
                flatten(page.footer(), all);
            }
            int named = 0;
            List<String> missing = new ArrayList<>();
            List<String> drawnEmpty = new ArrayList<>(); // an envelope's missing references: it keeps its size, drawn empty
            for (Item item : all) {
                if (item.kind().equals("envelope")) {
                    List<Layouts.Segment> segments = item.envelope().segments();
                    Param[] params = new Param[segments.size()];
                    for (int i = 0; i < params.length; i++) {
                        named++;
                        try {
                            params[i] = resolver.named(segments.get(i).ref());
                        } catch (LayoutError e) {
                            if (layout.minResolved() >= 100) throw e; // every reference must resolve
                            drawnEmpty.add(segments.get(i).ref());
                            continue;
                        }
                        resolver.used.add(params[i]);
                    }
                    envelopes.put(item, params);
                    continue;
                }
                if (item.kind().equals("view")) { // its roles: a reference that doesn't resolve leaves the role unassigned
                    Map<String, Param> roles = new java.util.LinkedHashMap<>();
                    for (var e : item.roles().entrySet()) {
                        Param p = null;
                        String ref = e.getValue().ref();
                        if (!ref.isEmpty()) {
                            named++;
                            try {
                                p = resolver.named(ref);
                                resolver.used.add(p);
                            } catch (LayoutError err) {
                                drawnEmpty.add(ref);
                            }
                        }
                        roles.put(e.getKey(), p);
                    }
                    viewRoles.put(item, roles);
                    continue;
                }
                if (!controls(item) || isAuto(item.ref())) continue;
                named++;
                Param p;
                try {
                    p = resolver.named(item.ref());
                } catch (LayoutError e) {
                    if (layout.minResolved() >= 100) throw e; // every reference must resolve
                    missing.add(item.ref());
                    continue;
                }
                resolver.used.add(p);
                resolved.put(item, p);
            }
            for (Item item : all) if (!item.alternatives().isEmpty() && resolved.containsKey(item)) alternatives(resolver, item, all);
            if (!missing.isEmpty() || !drawnEmpty.isEmpty()) {
                int found = named - missing.size() - drawnEmpty.size();
                if (found * 100 < layout.minResolved() * named) {
                    List<String> every = new ArrayList<>(missing);
                    every.addAll(drawnEmpty);
                    throw new LayoutError("only " + found + " of " + named + " parameters found (min_resolved " + layout.minResolved() + "%); missing " + every);
                }
                if (!missing.isEmpty())
                    report("missing:" + layout.source() + ":" + owner, layout.source() + ": " + owner + " has no " + missing + "; those items are left out", null);
                if (!drawnEmpty.isEmpty())
                    report("envelope-missing:" + layout.source() + ":" + owner, layout.source() + ": " + owner + " has no " + drawnEmpty + "; those envelopes are drawn empty", null);
            }
            for (Item item : all) {
                if (!controls(item) || !isAuto(item.ref())) continue;
                Param p = resolver.auto(item.ref());
                if (p == null) {
                    report("auto:" + layout.source() + ":" + item.ref(), layout.source() + ": no parameter left for " + item.ref() + " in " + owner + "; item left out", null);
                    continue;
                }
                resolver.used.add(p);
                resolved.put(item, p);
            }
            modes = modeColours(resolver, all);
            for (Item item : all) conditions(item, item.what(), item.conditions(), all);
            for (Layouts.Page page : layout.pages())
                for (Column column : page.columns())
                    conditions(column, column.header().isEmpty() ? "a column" : "column '" + column.header() + "'", column.conditions(), all);
        }

        /** The {@code visible_if} and {@code enabled_if} of an item or a column ({@link Conditions}). */
        private void conditions(Object of, String what, Conditions.Spec spec, List<Item> all) {
            if (spec == Conditions.Spec.NONE) return;
            for (String problem : spec.problems())
                report("condition:" + layout.source() + ":" + what, layout.source() + ": " + what + ": " + problem + "; left out", null);
            Conditions.Bound visible = bound(what + ": visible_if", spec.visible(), all), enabled = bound(what + ": enabled_if", spec.enabled(), all);
            if (visible != null || enabled != null) conditions.put(of, new Conditions.Pair(visible, enabled));
        }

        /**
         * A rule on the plug-in's parameters; null (logged) when it has none of a parameter, or of an option, that the
         * rule names. Never fails the layout, and doesn't count for {@code min_resolved}. Options are named as in
         * {@link #alternatives}.
         */
        private Conditions.Bound bound(String what, Conditions.Rule rule, List<Item> all) {
            if (rule == null) return null;
            List<Conditions.Check> checks = new ArrayList<>();
            for (Conditions.Test t : rule.tests()) {
                try {
                    Param p = resolver.named(t.param());
                    List<Layouts.Choice> options = t.name() == null ? List.of() : optionsOf(p, all);
                    if (t.name() != null) {
                        boolean known = false;
                        if (!options.isEmpty()) for (Layouts.Choice c : options) known |= c.name().trim().equalsIgnoreCase(t.name());
                        else for (String s : p.stepNames()) known |= s.trim().equalsIgnoreCase(t.name());
                        if (!known) throw new LayoutError("'" + t.name() + "' is not an option of '" + t.param() + "'");
                    }
                    checks.add(new Conditions.Check(p, t, options));
                } catch (LayoutError e) {
                    report("condition:" + layout.source() + ":" + owner + ":" + what, layout.source() + ": " + owner + ": " + what + ": " + e.getMessage() + "; left out", null);
                    return null;
                }
            }
            return new Conditions.Bound(rule.any(), checks);
        }

        /** {@code widget} as the conditions of {@code of} (an item, a column) show it; itself without any. */
        private dve conditional(dve widget, Object of) {
            Conditions.Pair rules = conditions.get(of);
            return rules == null ? widget : watch.follow(widget, rules);
        }

        /**
         * A control's alternatives ({@link Alternatives}). An alternative whose parameters the plug-in lacks is left
         * out (logged); option names come from the condition parameter's first dropdown with choices, else its step
         * names, as mode colours name modes.
         */
        private void alternatives(Resolver resolver, Item item, List<Item> all) {
            Param own = resolved.get(item);
            List<Alternatives.Rule> rules = new ArrayList<>();
            for (Layouts.Alternative a : item.alternatives()) {
                Param condition, bind;
                try {
                    condition = resolver.named(a.param());
                    bind = resolver.named(a.bind());
                } catch (LayoutError e) {
                    report("alternative:" + layout.source() + ":" + owner + ":" + a.param() + ":" + a.bind(),
                            layout.source() + ": " + item.what() + ": " + e.getMessage() + "; that alternative is left out", null);
                    continue;
                }
                resolver.used.add(bind);
                if (chooser(item) && a.choices().isEmpty() && bind.stepNames().length < 2 && bind.steps() < 2)
                    throw new LayoutError(item.what() + ": alternative '" + a.bind() + "' is continuous: a " + (item.kind().equals("options") ? "option list" : "dropdown") + " on it needs \"choices\"");
                List<Layouts.Choice> options = List.of();
                Set<String> names = null;
                if (a.values() != null) {
                    options = optionsOf(condition, all);
                    List<String> known = new ArrayList<>();
                    if (!options.isEmpty()) for (Layouts.Choice c : options) known.add(c.name().trim().toLowerCase(java.util.Locale.ROOT));
                    else for (String s : condition.stepNames()) known.add(s.trim().toLowerCase(java.util.Locale.ROOT));
                    if (known.isEmpty())
                        throw new LayoutError(item.what() + ": '" + a.param() + "' has no dropdown with choices and no step names to name its options; use \"range\"");
                    names = new HashSet<>();
                    List<String> unknown = new ArrayList<>();
                    for (String v : a.values()) {
                        String key = v.toLowerCase(java.util.Locale.ROOT);
                        if (!known.contains(key)) unknown.add(v);
                        names.add(key);
                    }
                    if (!unknown.isEmpty())
                        report("alternative-unknown:" + layout.source() + ":" + owner + ":" + a.param(),
                                layout.source() + ": " + item.what() + ": " + unknown + " are not options of '" + a.param() + "'; never matched", null);
                }
                rules.add(new Alternatives.Rule(condition, options, names, a.lo(), a.hi(), bind, a));
            }
            if (!rules.isEmpty()) switches.put(item, new Alternatives(own, rules));
        }

        /** A parameter's options as the layout names them: the choices of the first dropdown on it with choices, else none. */
        private List<Layouts.Choice> optionsOf(Param p, List<Item> all) {
            for (Item item : all)
                if (chooser(item) && resolved.get(item) == p && !item.choices().isEmpty()) return item.choices();
            return List.of();
        }

        private void flatten(List<Item> items, List<Item> out) {
            for (Item item : items) {
                out.add(item);
                flatten(item.children(), out);
            }
        }

        private static boolean controls(Item item) {
            return !item.kind().equals("meter") && !item.kind().equals("view") && !item.kind().equals("row") && !item.kind().equals("text") && !item.kind().equals("envelope")
                    && !item.kind().equals("spacer") && !item.kind().equals("canvas") && !item.kind().equals("page") && item.shape() == null;
        }

        /**
         * Adds an item to a column ({@code inRow} false) or a row. Bitwig's boxes place every child by
         * the box's own alignment, so an item with its own alignment across the box gets a box of its
         * own: one that fills the parent's width (or height) and places its single child there.
         */
        private void add(dWb parent, Item item, boolean inRow, String where) {
            if (item.kind().equals("spacer")) { // the parent's spare length (several share it; none: 0)
                parent.cfM(Filler.create(), 1f);
                return;
            }
            dve widget = widget(item, where);
            if (widget == null) return;
            dve placed = conditional(background(widget, item.background(), item.kind() + " " + item.ref(), 0), item);
            float across = inRow ? item.place().valign() : item.place().align();
            if (across >= 0 && !item.kind().equals("row")) {
                dWb own = inRow ? dWb.ELS() : dWb.qFI(); // across the parent's cross axis: vertical in a row, horizontal in a column
                own.UNj(across);  // its child: start / centre / end
                own.TtY(true);    // it takes the parent's full cross size
                own.HL(placed);
                parent.TtY(true); // the parent stretches it (other children only up to their own maximum)
                placed = own;
            }
            parent.HL(placed);
        }

        private dve widget(Item item, String where) {
            if (item.kind().equals("row")) {
                dWb line = dWb.ELS(); // horizontal
                long gap = item.place().gap() >= 0 ? item.place().gap() : PAD;
                line.TMF((int) gap);
                if (item.place().valign() >= 0) line.UNj(item.place().valign()); // its items: top / centre / bottom
                Item outerRow = row;
                RowAligner outerAligner = aligner;
                long outerCell = cellWidth;
                row = item;
                long outerWidth = item.width() > 0 ? item.width() : cellWidth;
                long rowWidth = outerWidth > 0 ? Math.max(1, outerWidth - item.place().across()) : 0; // its padding is inside its width
                int n = (int) item.children().stream().filter(c -> !c.kind().equals("spacer")).count(); // the cells (spacers take only what is left)
                if (rowWidth > 0) line.a_(FreeSize.exactly(rowWidth));
                cellWidth = rowWidth > 0 && n > 0 ? Math.max(1, (rowWidth - gap * (n - 1)) / n) : 0; // equal cells
                boolean knobs = item.children().stream().anyMatch(c -> c.kind().equals("knob"));
                // fixed-size knob cells line up by construction; the aligner is for knobs of natural size
                boolean fixedKnobs = item.children().stream().allMatch(c -> !c.kind().equals("knob") || c.knobPx() > 0);
                aligner = knobs && !fixedKnobs && item.place().alignKnobs() ? new RowAligner(where + ", row " + n) : null;
                try {
                    for (Item child : item.children()) add(line, child, true, where);
                    if (aligner != null && !aligner.isEmpty()) {
                        line.HL(aligner.probe()); // starts the aligner once painted
                        alignedRows++;
                    }
                } finally {
                    row = outerRow;
                    aligner = outerAligner;
                    cellWidth = outerCell;
                }
                return padded(line, item.place().padding());
            }
            if (item.kind().equals("canvas")) return canvas(item, where);
            if (item.shape() != null) return shape(item);
            if (item.kind().equals("meter")) return meter(item);
            if (item.kind().equals("view")) return CustomViews.build(item, viewRoles.getOrDefault(item, Map.of()),
                    plugin == null ? null : plugin.contents.IwV(jsd.class), plugin == null ? null : plugin.contents);
            if (item.kind().equals("envelope")) return envelope(item);
            if (item.kind().equals("text")) return text(item.ref(), item.labelText().or(layout.texts().label()), "text");
            if (item.kind().equals("page")) {
                if (pageValue == null) throw new LayoutError("page buttons are for plug-in shells");
                return pageButton(item);
            }
            Param p = resolved.get(item);
            if (p == null) return null; // an automatic item with nothing left
            Alternatives alt = switches.get(item);
            if (alt != null) p = alt.active(); // built on the parameter it shows now
            dve control = switch (item.kind()) {
                case "knob" -> knob(p, item);
                case "dropdown" -> dropdown(p, item);
                case "options" -> options(p, item);
                case "toggle" -> toggle(p, item);
                case "value" -> value(p, item);
                case "number" -> number(p, item);
                case "slider" -> slider(p, item);
                case "button" -> button(p, item);
                default -> throw new LayoutError("unknown item kind " + item.kind());
            };
            if (alt != null) alt.start(control); // follows while the control is shown
            statusValue(control, p, item);
            return control;
        }

        /**
         * A canvas: its items at their positions, later ones over earlier ones. Nothing around it sizes or lines up
         * its items, so the row and column it is in stop here: no cell width, no knob aligner.
         */
        private dve canvas(Item item, String where) {
            Canvas canvas = Canvas.create(item.width(), item.height(), layout.source());
            Item outerRow = row;
            RowAligner outerAligner = aligner;
            long outerCell = cellWidth;
            row = null;
            aligner = null;
            cellWidth = 0;
            boolean outerFills = ownFills;
            ownFills |= conditions.containsKey(item);
            try {
                for (Item child : item.children()) {
                    dve widget = widget(child, where + ", canvas");
                    if (widget == null) continue;
                    if (child.kind().equals("text")) widget = textBox(widget, child);
                    if (child.shape() == null) widget = background(widget, child.background(), child.kind() + " " + child.ref(), 0);
                    canvas.place(conditional(widget, child), child.at().x(), child.at().y(), child.what());
                }
            } finally {
                ownFills = outerFills;
                row = outerRow;
                aligner = outerAligner;
                cellWidth = outerCell;
            }
            canvases.put(item, canvas); // a page's own canvas: its section backgrounds are the body's to paint
            return canvas;
        }

        /** A canvas's text in the size the layout gives it, by its align and valign (default centred); without a size, itself. */
        private static dve textBox(dve label, Item item) {
            dve line = fixLine(label, item.width(), item.height());
            if (line == label) return label;
            if (item.place().align() >= 0) label.lYc(item.place().align());  // where it stands in its padding: across
            if (item.place().valign() >= 0) label.E3(item.place().valign()); // and down
            return line;
        }

        /** A box or a line on a canvas. A line without a colour has Bitwig's separator colour, following the mode as dividers do. */
        private dve shape(Item item) {
            if (item.kind().equals("box")) {
                String fill = item.background(), frame = item.shape().frame();
                if (item.shape().sectionFill()) { // a band's, column's or row's background: tinted by the mode as the layout's background
                    eeY own = fill.isEmpty() ? null : colour(fill, "section background");
                    if (own == null) return CanvasShape.create(item.width(), item.height(), null, null, 0, 0); // a bad colour: logged, nothing drawn
                    eeY tint = tinted("background_tint", own, BACKGROUND_TINT);
                    CanvasShape box = CanvasShape.create(item.width(), item.height(), tint, null, 0, 0);
                    if (body != null && !ownFills) { // the body may paint it, out to its edge (SectionEdges): then the box leaves itself out
                        fillColours.put(item, tint);
                        box.paintedElsewhere(edges::painting);
                    }
                    if (applies("background_tint")) modes.repaints(box);
                    return box;
                }
                return CanvasShape.create(item.width(), item.height(), fill.isEmpty() ? null : colour(fill, "box"),
                        frame.isEmpty() ? null : colour(frame, "box frame"), item.shape().frameWidth(), Math.max(0, item.shape().radius()));
            }
            String own = item.labelText().colour();
            eeY colour = own.isEmpty() ? null : colour(own, "line");
            boolean separator = colour == null;
            if (separator) colour = tinted("divider", themed.PEn().QOl(), 1); // the theme's separator colour
            CanvasShape line = CanvasShape.create(item.width(), item.height(), colour, null, 0, 0);
            if (separator && applies("divider")) modes.repaints(line);
            return line;
        }

        /**
         * A background behind a widget: a theme colour by name, or "#rrggbb", with {@code pad} around it (0 for an item:
         * its colour fills the item's own box and takes no room). Cosmetic: a bad colour is logged and left out.
         */
        private dve background(dve widget, String colour, String where, long pad) {
            if (colour.isEmpty()) return widget;
            eeY fill = colour(colour, where);
            if (fill == null) return widget;
            dnF box = dnF.Hnt(widget, (int) pad); // a padding around it, if any
            box.UNj(fill);                 // filled with the colour
            return box;
        }

        /** A theme colour by name, or "#rrggbb[aa]"; null (logged) when unknown. */
        private eeY colour(String name, String where) {
            return colourOf(themed, name, layout.source(), where);
        }

        /** A text label in a text style. */
        private duY text(String text, Layouts.Text style, String where) {
            return style(duY.MIO(text), style, where);
        }

        /**
         * Applies a text style to a label: a theme font by name ("Bold"), optionally at another size
         * ("Bold 16": the theme font's typeface at size 16), and a text colour. Unknown names are
         * logged and Bitwig's defaults kept. The label's width is fixed at its preferred width (the
         * whole text): Bitwig's labels otherwise shrink to "Abc..." when their row is short of space.
         */
        private duY style(duY label, Layouts.Text style, String where) {
            label.a_(OpO.cfM()); // width: always the whole text
            if (!style.font().isEmpty()) {
                efu font = font(style.font(), where);
                if (font != null) label.cfM((ejE) font); // the label's font, as Bitwig's own styled labels set it
            }
            if (!style.colour().isEmpty()) {
                eeY colour = colour(style.colour(), where + " colour");
                if (colour != null) label.Hnt((ejt) colour); // the text colour, as Bitwig's own styled labels set it
            }
            return label;
        }

        /** A theme font by name, or "<name> <size>" for its typeface at that size; null (logged) when unknown. */
        private efu font(String spec, String where) {
            String name = spec;
            float size = 0;
            int space = spec.lastIndexOf(' ');
            if (space > 0) {
                try {
                    size = Float.parseFloat(spec.substring(space + 1));
                    name = spec.substring(0, space).trim();
                } catch (NumberFormatException e) {
                    size = 0; // the whole spec is a name ("Title large")
                }
            }
            efu base = themed.jl_().Ai().cfM(name); // the theme's font table, by name
            if (base == null) {
                report("font:" + spec, layout.source() + ": unknown font '" + name + "' (" + where + "); Bitwig's default used", null);
                return null;
            }
            if (size <= 0) return base;
            if (size > 200) {
                report("font-size:" + spec, layout.source() + ": font size " + size + " too large (" + where + "); " + name + " used", null);
                return base;
            }
            return efu.cfM("plugin-panels " + name + " " + size, base.lYc(), size); // the theme font's typeface at that size
        }

        /**
         * The value text, kept up to date, in the item's or the layout's value style: the plug-in's
         * own text, or the layout's format of the value (display only).
         */
        private duY valueText(Param p, Item item) {
            Alternatives alt = switches.get(item);
            LJt text = alt == null ? valueSource(p, item, true)
                    : new Alternatives.Text(alt, q -> valueSource(q, item, q == resolved.get(item))); // follows the alternatives
            return style(duY.FzB(text), item.valueText().or(layout.texts().value()), "value");
        }

        /**
         * The status bar's value for a control that draws its value in the layout's format (Framework: Interface): the
         * same text, while the control is hovered or dragged. Knobs, values, numbers and sliders; the others, and a
         * control showing the parameter's own text, leave Bitwig's.
         */
        private void statusValue(dve control, Param p, Item item) {
            if (control == null || !STATUS_KINDS.contains(item.kind())) return;
            if (item.format().kind().isEmpty() && !item.format().changesText()) return; // the parameter's own text: Bitwig's says the same
            try {
                Alternatives alt = switches.get(item);
                LJt text = alt == null ? valueSource(p, item, true) // as valueText draws it
                        : new Alternatives.Text(alt, q -> valueSource(q, item, q == resolved.get(item)));
                bml.panels.StatusBar.value(control, new StatusText(text));
            } catch (Throwable failure) {
                report("status-value:" + item.ref(), "'" + item.ref() + "': the status bar shows Bitwig's value: " + failure, failure);
            }
        }

        /** A parameter's value text: the layout's format (for the control's own parameter), else the plug-in's. */
        private LJt valueSource(Param p, Item item, boolean own) {
            if (own && !item.format().kind().isEmpty()) return new FormattedValue(p, item.format()); // the layout's format
            LJt text = refresh(item).equals("settle") && p.plugin() != null ? new SettledText(p.plugin()) // the plug-in's text, asked again after a change
                    : p.text();                                                                      // the parameter's display text
            return own && item.format().changesText() ? new Affixed(text, item.format()) : text; // with the layout's prefix or suffix
        }

        /** The item's label: an icon of Bitwig's (by reference), else its text or the parameter's name. */
        private dve label(Item item, Param p) {
            String text = item.label().isEmpty() ? p.name() : item.label();
            Alternatives alt = switches.get(item);
            if (item.icon().isEmpty() && item.label().isEmpty() && alt != null) // the active parameter's name
                return style(duY.FzB(new Alternatives.Text(alt, Alternatives::name)), item.labelText().or(layout.texts().label()), "label");
            if (item.icon().isEmpty()) return text(text, item.labelText().or(layout.texts().label()), "label");
            dAd icon = dAd.gG(); // a button used as an icon: no action
            icon.cfM((elA) themed.jl_().znC().cfM("Borderless")); // Bitwig's borderless style, as its device toolbar
            icon.TMF(iconPath(item.icon())); // Bitwig's icon file, under its icons folder
            icon.z3I(text);                  // the tooltip: the label's text
            long size = item.iconSize() > 0 ? item.iconSize() : ICON_SIZE;
            icon.a_(new Sxr(size));
            icon.MRY(new Sxr(size));
            return icon;
        }

        /** Bitwig's separator line between columns, in the theme's separator colour (as its tab bar draws one). */
        private dve divider() {
            dWh line = dWh.FzB(1); // Bitwig's line widget, 1 unit thick
            if (applies("divider")) {
                line.cfM(tinted("divider", themed.PEn().QOl(), 1)); // the separator colour, following the mode
                modes.repaints(line);
            } else {
                line.MRY(themed.PEn().QOl().cfM(themed)); // the theme's separator colour
            }
            return line;
        }

        /** An item's own width and height (layout units, exactly), when the layout gives them. */
        private static void size(dve widget, Item item) {
            if (item.width() > 0) widget.a_(FreeSize.exactly(item.width()));
            if (item.height() > 0) widget.MRY(FreeSize.exactly(item.height()));
        }

        /** Bitwig's icon name: the path under its icons folder ("icons/device/stereo.svg" -> "device/stereo.svg"). */
        private static String iconPath(String path) {
            String p = path.replace('\\', '/');
            return p.startsWith("icons/") ? p.substring("icons/".length()) : p;
        }

        /**
         * Bitwig's plug-in knob, with its label above and the plug-in's value text below. In a row that
         * aligns its knobs, spacers around label and knob let the {@link RowAligner} line them up.
         */
        private dve knob(Param p, Item item) {
            if (item.knobPx() > 0) return cell(p, item);
            KnobHolder holder = KnobHolder.of(p).snap(item.snap()); // Bitwig's knob for the parameter, and its steps
            holder.bind(p);                       // bound to it (drag, automation, modulation, menu)
            dve knob = holder.widget;
            Alternatives alt = switches.get(item);
            holder.bare.z3I(alt == null ? new ResetToDefault(p) : new Alternatives.Reset(alt)); // double-click: the parameter's default
            retype(holder.bare, p, item, alt);
            if (alt != null) alt.follow(() -> { // rebound in place: Bitwig unbinds the old parameter and binds the new one
                holder.bind(alt.active());
                retype(holder.bare, alt.active(), item, alt);
            });
            if (!item.size().isEmpty()) holder.bare.MRY(item.size()); // the knob's theme size
            if (!item.knobStyle().isEmpty()) {
                if (themed.jl_().Mph().cfM(item.knobStyle()) == null) // the theme's knob styles, by name
                    report("knob-style:" + item.knobStyle(), layout.source() + ": unknown knob style '" + item.knobStyle() + "'; Bitwig's default used", null);
                else holder.bare.cfM(item.knobStyle()); // the knob's theme style
            }
            tintArc(holder.bare, item);
            knob.a_(kn.cfM());   // its natural size
            knob.MRY(kn.cfM());
            size(knob, item);
            dve label = item.hideLabel() ? null : label(item, p); // no label: nothing drawn, no room taken
            duY value = valueText(p, item);
            if (aligner != null) return aligner.column(item.label().isEmpty() ? p.name() : item.label(), label, knob, value);
            dWb box = dWb.qFI();
            box.UNj(0.5f);        // centred
            box.TMF((int) LINE_GAP);
            if (label != null) box.HL(label);
            box.HL(knob);
            box.HL(value);
            return box;
        }

        /**
         * A knob cell of fixed size (the cell design of adoxe (Daniil)'s "Design: Device Panels" plug-in cards,
         * adapted): its label, Bitwig's bare knob at exactly {@code size} layout units,
         * and the value text, each line the cell's width ({@link #cellWidth}, or the item's {@code width})
         * with its text centred. Nothing in it takes its size from its text, so a changing value never
         * lays the shell out again. The knob is Bitwig's plug-in knob, as in its own parameter list, so
         * typed values (Ctrl-click) take Bitwig's own path; a double-click resets the parameter to the
         * plug-in's default.
         */
        private dve cell(Param p, Item item) {
            long px = item.knobPx();
            long width = item.width() > 0 ? item.width() : cellWidth;
            // Bitwig's plug-in knob, as its own parameter list builds every row (the rows are this knob): its bare knob
            // inside, set up and bound by Bitwig, with Bitwig's own typed-value path (Ctrl-click). Only the size changes.
            KnobHolder kh = KnobHolder.of(p).snap(item.snap()); // and its steps
            dve holder = kh.widget;
            dNv knob = kh.bare; // the bare knob inside
            knob.MRY(KnobGeometry.of(themed.jl_(), px, knob.ELS())); // its geometry at exactly that size
            knob.a_(FreeSize.exactly(px));
            knob.MRY(FreeSize.exactly(px));
            holder.a_(FreeSize.exactly(px));
            holder.MRY(FreeSize.exactly(px));
            Alternatives alt = switches.get(item);
            knob.z3I(alt == null ? new ResetToDefault(p) : new Alternatives.Reset(alt)); // double-click: the parameter's default
            kh.bind(p);                // bound to the parameter, as Bitwig binds its list's rows
            retype(knob, p, item, alt);
            if (alt != null) alt.follow(() -> { // rebound in place, as Bitwig rebinds its list's rows
                kh.bind(alt.active());
                retype(knob, alt.active(), item, alt);
            });
            if (!item.knobStyle().isEmpty()) {
                if (themed.jl_().Mph().cfM(item.knobStyle()) == null) // the theme's knob styles, by name
                    report("knob-style:" + item.knobStyle(), layout.source() + ": unknown knob style '" + item.knobStyle() + "'; Bitwig's default used", null);
                else knob.cfM(item.knobStyle()); // the knob's theme style
            }
            tintArc(knob, item);
            dWb box = dWb.qFI();
            box.UNj(0.5f); // centred
            box.TMF((int) LINE_GAP);
            if (width > 0) box.a_(FreeSize.exactly(width));
            if (!item.hideLabel()) {
                dve label = label(item, p);
                box.HL(label instanceof duY ? fixLine(label, width, layout.sizes().labelHeight()) : label);
            }
            box.HL(holder);
            box.HL(fixLine(valueText(p, item), width, layout.sizes().valueHeight()));
            return box;
        }

        /**
         * Typed values on a knob showing {@code p}: the layout's typing on the control's own parameter; on an
         * alternative, its own choices (typed names), values and typing, and with none of them Bitwig's own converter
         * (the plug-in's text-to-value).
         */
        private void retype(dNv knob, Param p, Item item, Alternatives alt) {
            Layouts.Alternative a = alt == null ? null : alt.spec();
            if (a == null) {
                typedValues(knob, p, item);
                return;
            }
            try {
                if (p.plugin() instanceof com.bitwig.flt.document.core.master.device.dKO stored) { // a plug-in's (another keeps Bitwig's own converter)
                    String typing = a.typingOrDefault();
                    if (typing.equals("plugin") && a.choices().isEmpty()) knob.FzB(new anX(stored)); // Bitwig's own converter
                    else knob.FzB(new TypedEntry(p.plugin(), stored, typing.equals("mapping") ? a.mapping() : null, a.choices(), typing.equals("plugin")));
                }
            } catch (Throwable t) {
                report("typed-entry-alt", "typed values for " + p.name() + " left to Bitwig", t);
            }
        }

        /**
         * Typed values (Ctrl-click) through {@link TypedEntry}: binding gave the knob Bitwig's own converter,
         * which this replaces (the knob keeps it while it shows the same parameter).
         */
        private void typedValues(dNv knob, Param p, Item item) {
            String typing = typing(item);
            if (typing.equals("plugin")) return; // Bitwig's own converter: the plug-in's text-to-value
            if (typing.equals("mapping") && item.values() == null)
                throw new LayoutError("'" + item.ref() + "': \"typing\": \"mapping\" needs \"values\"");
            try {
                if (p.plugin() instanceof com.bitwig.flt.document.core.master.device.dKO stored) // a plug-in's (another keeps Bitwig's own converter)
                    knob.FzB(new TypedEntry(p.plugin(), stored, typing.equals("mapping") ? item.values() : null)); // the knob's converter
            } catch (Throwable t) {
                report("typed-entry", "typed values for " + p.name() + " left to Bitwig", t);
            }
        }

        /** The control's value-text refresh: its own, else the layout's, else none. */
        private String refresh(Item item) {
            return !item.refresh().isEmpty() ? item.refresh() : !layout.refresh().isEmpty() ? layout.refresh() : "none";
        }

        /** The control's typing: its own, else the layout's, else the mapping when it has one, else the plug-in's. */
        private String typing(Item item) {
            return !item.typing().isEmpty() ? item.typing() : !layout.typing().isEmpty() ? layout.typing()
                    : item.values() != null ? "mapping" : "plugin";
        }

        /**
         * Bitwig's dropdown on a parameter: the layout's presets ({@code choices}), else the
         * parameter's step names, else (a stepped parameter without names) the plug-in's own text for
         * each step.
         */
        private dve dropdown(Param p, Item item) {
            dBL[] menu = new dBL[1];
            Alternatives alt = switches.get(item);
            StepChoice own = alt == null ? choice(p, item, true, menu) : choice(p, item, alt, menu);
            if (alt == null) {
                menu[0] = dBX.cfM(own, own.items()); // Bitwig's dropdown bound to the choice
            } else {
                Alternatives.Choice choice = new Alternatives.Choice(alt, q -> choice(q, item, alt, menu),
                        next -> { if (menu[0] != null) menu[0].ERO(next.items()); }); // the active parameter's items
                menu[0] = dBX.cfM(choice, own.items()); // Bitwig's dropdown bound to the choice that follows the alternatives
            }
            dBX dropdown = (dBX) menu[0];
            dropdown.MRY(kn.cfM()); // its natural height, as Bitwig's own dropdown widget sets it
            if (!item.style().isEmpty()) {
                egC style = themed.jl_().kTh().cfM(item.style()); // the theme's dropdown (popup chooser) styles, by name
                if (style == null) report("dropdown-style:" + item.style(), layout.source() + ": unknown dropdown style '" + item.style() + "'; Bitwig's default used", null);
                else dropdown.Hnt(style);
            }
            return dropdownBox(dropdown, item, p);
        }

        /** The width of an option list's button when the layout gives the list no width (layout units). */
        static final long OPTION_WIDTH = 40;
        /** Bitwig's own button group chooser style: the theme's Default buttons, 1 overlapping (spacing -1). */
        static final String OPTIONS_STYLE = "Default Button Group Chooser";

        /** Whether an item chooses one of a parameter's options: a dropdown or an option list. */
        private static boolean chooser(Item item) {
            return item.kind().equals("dropdown") || item.kind().equals("options");
        }

        /**
         * Bitwig's button group chooser on a parameter (dBE: the stacked or side-by-side mode buttons of its own
         * devices): one button per option, the current one lit; a click chooses it, through the same choice as the
         * dropdown (one undo step). The options as the dropdown's: the layout's {@code choices}, else the parameter's
         * step names, else the plug-in's text for each step. {@code direction}: stacked (the default) or side by side.
         * The buttons share the list's width and height: each is (size - (n - 1) * spacing) / n along it, the style's
         * spacing between them (-1 for Bitwig's default: neighbours share a border); with no size given, Bitwig's row
         * height along a stack, {@link #OPTION_WIDTH} along a row.
         */
        private dve options(Param p, Item item) {
            boolean stacked = item.field() == null || item.field().vertical();
            dBE list = dBE.fJR(!stacked); // Bitwig's chooser: side by side (true) or stacked
            eeG style = themed.jl_().Mb2().cfM(item.style().isEmpty() ? OPTIONS_STYLE : item.style()); // the theme's button group styles, by name
            if (style == null) {
                report("options-style:" + item.style(), layout.source() + ": unknown button group style '" + item.style() + "'; Bitwig's default used", null);
                style = themed.jl_().Mb2().cfM(OPTIONS_STYLE);
            }
            if (style != null) list.cfM((ejf) style); // as Bitwig's own device code sets it
            long spacing = style == null ? -1 : style.wGc();
            dBL[] menu = { list };
            Alternatives alt = switches.get(item);
            StepChoice own = alt == null ? choice(p, item, true, menu) : choice(p, item, alt, menu);
            buttons(list, item, stacked, spacing, own.items().length);
            list.ERO(own.items()); // the options, as dBE.cfM(rMe, Object[]) gives them
            if (alt == null) {
                dns.cfM(list.AU3(), own); // bound to the choice
            } else {
                Alternatives.Choice choice = new Alternatives.Choice(alt, q -> choice(q, item, alt, menu), next -> {
                    buttons(list, item, stacked, spacing, next.items().length);
                    list.ERO(next.items()); // the active parameter's options
                });
                dns.cfM(list.AU3(), choice); // bound to the choice that follows the alternatives
            }
            return dropdownBox(list, item, p);
        }

        /** Each button's size for {@code n} options: its share of the list's size along it, the list's size across. */
        private static void buttons(dBE list, Item item, boolean stacked, long spacing, int n) {
            long along = stacked ? item.height() : item.width(), across = stacked ? item.width() : item.height();
            list.FzB(along > 0 ? FreeSize.exactly(Math.max(1, (along - (n - 1) * spacing) / Math.max(1, n)))
                    : stacked ? w3.MRY : FreeSize.exactly(OPTION_WIDTH)); // along the list
            list.IwV(across > 0 ? FreeSize.exactly(across) : stacked ? FreeSize.exactly(OPTION_WIDTH) : w3.MRY); // across it
        }

        /** A dropdown's choice on the active parameter {@code p}: the active alternative's presets, else as {@link #choice(Param, Item, boolean, dBL[])}. */
        private StepChoice choice(Param p, Item item, Alternatives alt, dBL[] menu) {
            Layouts.Alternative a = alt.spec();
            if (a != null && !a.choices().isEmpty()) return StepChoice.presets(p, a.choices());
            return choice(p, item, a == null, menu);
        }

        /** A dropdown's choice on {@code p}: the layout's presets (on the control's own parameter), else its steps. */
        private StepChoice choice(Param p, Item item, boolean own, dBL[] menu) {
            String[] names = p.stepNames();
            if (own && !item.choices().isEmpty()) return StepChoice.presets(p, item.choices());
            if (names.length >= 2) return StepChoice.steps(p, names);
            if (p.steps() >= 2) return StepChoice.pluginTexts(p, p.steps(), () -> {
                if (menu[0] != null) menu[0].jbi(); // a name arrived: redraw
            });
            throw new LayoutError("'" + p.name() + "' is continuous: a " + (item.kind().equals("options") ? "option list" : "dropdown") + " on it needs \"choices\"");
        }

        private dve dropdownBox(dve menu, Item item, Param p) {
            size(menu, item); // a fixed width and height: a longer name never resizes it
            if (item.hideLabel()) return menu;
            dWb box = dWb.qFI();
            box.TMF((int) LINE_GAP);
            box.HL(label(item, p));
            box.HL(menu);
            return box;
        }

        /** Bitwig's text toggle button, lit while the parameter is on (any parameter: on at 0.5 and above); empty with {@code "label": false}. */
        private dve toggle(Param p, Item item) {
            Alternatives alt = switches.get(item);
            dAd button = dAd.MRY(alt == null ? new ToggleValue(p) : new Alternatives.Toggle(alt)); // Bitwig's toggle button on an on/off value (lit = on), as the Track Inspector's
            button.IwV(item.hideLabel() ? "" : item.label().isEmpty() ? p.name() : item.label()); // its text
            if (alt != null && !item.hideLabel() && item.label().isEmpty()) alt.follow(() -> button.IwV(alt.active().name())); // the active parameter's name
            if (!item.icon().isEmpty()) button.TMF(iconPath(item.icon()));            // or an icon of Bitwig's
            button.MRY(w3.MRY); // Bitwig's row height
            if (!item.style().isEmpty()) {
                egY style = themed.jl_().znC().cfM(item.style()); // the theme's button styles, by name
                if (style == null) report("button-style:" + item.style(), layout.source() + ": unknown button style '" + item.style() + "'; Bitwig's default used", null);
                else button.cfM((elA) style);
            }
            size(button, item);
            return button;
        }

        /**
         * A parameter button ({@link ParamButton}): Bitwig's push button, never lit. Its text: the label, else the
         * name of the parameter it acts on (following alternatives); an icon of Bitwig's replaces the text.
         */
        private dve button(Param p, Item item) {
            Alternatives alt = switches.get(item);
            boolean named = !item.hideLabel() && item.label().isEmpty() && item.icon().isEmpty(); // shows the parameter's name
            String text = item.hideLabel() || !item.icon().isEmpty() ? "" : item.label().isEmpty() ? p.name() : item.label();
            dAa button = ParamButton.create(() -> alt == null ? p : alt.active(), item.press().equals("momentary"), text);
            if (!item.icon().isEmpty()) button.TMF(iconPath(item.icon())); // an icon of Bitwig's
            button.z3I(item.label().isEmpty() ? p.name() : item.label()); // its tooltip
            if (alt != null && named) alt.follow(() -> button.f_(new sO3(alt.active().name()))); // the active parameter's name
            button.MRY(w3.MRY); // Bitwig's row height
            if (!item.style().isEmpty()) button.tp2(item.style()); // a push button's style, by name (as the page buttons)
            size(button, item);
            return button;
        }

        /** The label and the plug-in's value text. */
        private dve value(Param p, Item item) {
            dWb box = dWb.qFI();
            box.TMF((int) LINE_GAP);
            if (!item.hideLabel()) box.HL(label(item, p));
            duY value = valueText(p, item);
            size(value, item);
            box.HL(value);
            return box;
        }

        /**
         * Bitwig's number field: the value in a box, dragged and typed into as Bitwig's own value fields, freely
         * sized, with its label above. On a plug-in parameter the field is bound as Bitwig binds its plug-in knob
         * ({@link NumberField}): the layout's value format, typing, snap and value font apply. On another parameter
         * (a Grid module's) it is Bitwig's own decimal or whole-number field, in the style's font. The layout's
         * value font and colour are for value lines: a field takes only its own, else Bitwig's look.
         */
        private dve number(Param p, Item item) {
            Alternatives alt = switches.get(item);
            Layouts.Field look = item.field();
            dNN field;
            dve widget;
            Layouts.Text text = item.valueText(); // its own value_font and value_color (the layout's are for value lines)
            if (p.plugin() != null) {
                NumberField f = NumberField.create();
                bindNumber(f, p, item, alt);
                if (alt != null) alt.follow(() -> { // rebound in place
                    if (alt.active().plugin() != null) bindNumber(f, alt.active(), item, alt);
                    else report("number-kind", "a plug-in number can't show " + alt.active().name(), null);
                });
                if (!text.font().isEmpty()) {
                    efu font = font(text.font(), "number");
                    if (font != null) f.font(font); // the text's font, at any size
                }
                field = f;
                widget = f;
            } else if (p.raw() instanceof hSh) {
                if (alt != null) throw new LayoutError("'" + item.ref() + "': alternatives on a number are for plug-in parameters");
                aoH holder = aoH.tp2(); // Bitwig's decimal field, as its device panels make it
                holder.Hnt((uN3) p.raw());
                field = holder.E1b();
                widget = holder;
                fieldFontIgnored(item, text);
            } else if (p.raw() instanceof VR3) {
                if (alt != null) throw new LayoutError("'" + item.ref() + "': alternatives on a number are for plug-in parameters");
                apY holder = apY.wGc(); // Bitwig's whole-number field, as its device panels make it
                holder.Hnt((uN3) p.raw());
                field = holder.BNq();
                widget = holder;
                fieldFontIgnored(item, text);
            } else {
                throw new LayoutError("'" + p.name() + "' isn't a number: show it with a dropdown or a toggle");
            }
            if (p.plugin() == null) AtomText.apply(field, p, item); // Bitwig's own field: the layout's format, typing and snap on it
            egs styles = themed.jl_().DxJ(); // the theme's number-field styles, as Bitwig's panel value fields pick them
            field.cfM(look.look().equals("normal") ? styles.wGc() : look.look().equals("display") ? styles.iHb() : styles.IwV());
            boolean lying = look.bar() && !look.edge().equals("left") && field instanceof NumberField; // a Grid module's field: Bitwig's own, upright
            if (lying) ((NumberField) field).barAlong(look.edge().equals("top")); // painted along that edge; Bitwig's own bar stays off
            field.vpw(look.bar() && !lying && !(p.raw() instanceof VR3)); // Bitwig's upright bar at the left (none on whole numbers)
            field.cfM(look.align());                          // where the text stands
            if (!text.colour().isEmpty()) {
                eeY colour = colour(text.colour(), "number colour");
                if (colour != null) field.MRY((ejt) colour); // the text colour
            }
            size(widget, item);
            if (item.hideLabel()) return widget;
            dWb box = dWb.qFI();
            box.TMF((int) LINE_GAP);
            box.HL(label(item, p));
            box.HL(widget);
            return box;
        }

        /** Binds a plug-in number field to {@code p}: its value, its text (the layout's format on the control's own parameter), typing and snap. */
        private void bindNumber(NumberField f, Param p, Item item, Alternatives alt) {
            com.bitwig.flt.document.core.master.device.dKO stored = (com.bitwig.flt.document.core.master.device.dKO) p.plugin();
            boolean own = p == resolved.get(item);
            f.bind(p.plugin(), new FieldText(stored, own ? item.format() : Layouts.Format.PLUGIN, numberTyping(p, stored, item, alt)));
            if (item.snap() != null) item.snap().apply(f, p); // after binding, which set the parameter's own steps
        }

        /** What typed text on a plug-in number means: as on a knob ({@link #retype}). */
        private dNe numberTyping(Param p, com.bitwig.flt.document.core.master.device.dKO stored, Item item, Alternatives alt) {
            Layouts.Alternative a = alt == null ? null : alt.spec();
            if (a != null) {
                String typing = a.typingOrDefault();
                if (typing.equals("plugin") && a.choices().isEmpty()) return new anX(stored); // Bitwig's own converter
                return new TypedEntry(p.plugin(), stored, typing.equals("mapping") ? a.mapping() : null, a.choices(), typing.equals("plugin"));
            }
            String typing = typing(item);
            if (typing.equals("mapping") && item.values() == null)
                throw new LayoutError("'" + item.ref() + "': \"typing\": \"mapping\" needs \"values\"");
            if (!item.choices().isEmpty()) // typed names first, then the typing
                return new TypedEntry(p.plugin(), stored, typing.equals("mapping") ? item.values() : null, item.choices(), typing.equals("plugin"));
            if (typing.equals("plugin")) return new anX(stored); // the plug-in's text-to-value
            return new TypedEntry(p.plugin(), stored, typing.equals("mapping") ? item.values() : null);
        }

        /** A value font with a size on a Grid module's number: Bitwig's own field keeps its style's font (logged once). */
        private void fieldFontIgnored(Item item, Layouts.Text text) {
            if (!text.font().isEmpty())
                report("number-font:" + layout.source(), layout.source() + ": value_font on '" + item.ref() + "' applies to plug-in parameters; this field keeps Bitwig's font", null);
        }

        /**
         * A vertical fader: Bitwig's slider for a plug-in parameter, upright, sized by the item's width and height,
         * with the label above and the value text below. Dragging, typing and steps are Bitwig's own.
         */
        private dve fader(Param p, Item item) {
            aty bar = aty.cfM(com.bitwig.base.geom.IBe.cfM(false), false); // vertical, as Bitwig's plug-in view makes its sliders
            bar.Hnt(p.plugin());
            if (item.snap() != null) item.snap().apply(bar, p); // after binding, which set the parameter's own steps
            Alternatives alt = switches.get(item);
            if (alt != null) alt.follow(() -> { // rebound in place
                if (alt.active().plugin() == null) return;
                bar.Hnt(alt.active().plugin());
                if (item.snap() != null) item.snap().apply(bar, alt.active());
            });
            size(bar, item);
            dWb box = dWb.qFI();
            box.UNj(0.5f); // centred
            box.TMF((int) LINE_GAP);
            if (!item.hideLabel()) box.HL(label(item, p));
            box.HL(bar);
            box.HL(valueText(p, item));
            return box;
        }

        /**
         * A slider for a parameter that isn't a plug-in's (a Grid module's): Bitwig's own slider for a decimal or a
         * whole-number value, as its device panels make it, upright or lying, sized by the item's width and height, with
         * the label above and the value text below.
         */
        private dve atomSlider(Param p, Item item, boolean vertical) {
            com.bitwig.base.geom.IBe axis = com.bitwig.base.geom.IBe.cfM(!vertical); // cfM(boolean): the axis, true for horizontal (as fader() asks for its upright one with false)
            dve bar;
            if (p.raw() instanceof hSh) {
                aoL s = aoL.cfM(axis, false);
                s.Hnt((uN3) p.raw()); // Hnt(uN3): binds it
                bar = s;
            } else if (p.raw() instanceof VR3) {
                aqc s = aqc.cfM(axis);
                s.Hnt((uN3) p.raw());
                bar = s;
            } else {
                throw new LayoutError("'" + item.ref() + "' isn't a number: show it with a dropdown or a toggle");
            }
            size(bar, item);
            dWb box = dWb.qFI();
            box.UNj(0.5f); // centred
            box.TMF((int) LINE_GAP);
            if (!item.hideLabel()) box.HL(label(item, p));
            box.HL(bar);
            box.HL(valueText(p, item));
            return box;
        }

        /** Bitwig's own parameter row (name, slider, value), as in its generic list. */
        private dve slider(Param p, Item item) {
            boolean vertical = item.field() != null && item.field().vertical();
            if (p.plugin() == null) return atomSlider(p, item, vertical);
            if (vertical) return fader(p, item);
            aoW row = aoW.wGc();
            row.Hnt(p.plugin());
            Alternatives alt = switches.get(item);
            if (alt != null) alt.follow(() -> { if (alt.active().plugin() != null) row.Hnt(alt.active().plugin()); }); // rebound in place
            size(row, item);
            return row;
        }

        /**
         * A level meter, Bitwig's own: "bar" (default; its VU meter, one bar per channel) or "level" (its meter widget,
         * one per channel). "needle", a style of earlier versions, is drawn as the bar, at the bar's own size (the size
         * written was the needle's).
         */
        private dve meter(Item item) {
            String source = item.ref().toLowerCase(java.util.Locale.ROOT);
            if (!source.equals("output") && !source.equals("input"))
                throw new LayoutError("unknown meter source '" + item.ref() + "' (output, input)");
            String written = item.style().toLowerCase(java.util.Locale.ROOT);
            boolean needle = written.equals("needle");
            if (needle) report("meter-needle", "a meter's style 'needle' is no longer offered: drawn as Bitwig's bar meter", null);
            String style = written.isEmpty() || needle ? "bar" : written;
            if (!style.equals("bar") && !style.equals("level"))
                throw new LayoutError("unknown meter style '" + item.style() + "' (bar, level)");
            Xth level;
            if (source.equals("input")) {
                Object device = device();
                InputLevel.Found found = device == null ? new InputLevel.Found(null, "not in a device chain") : InputLevel.of(device);
                level = found.meter();
                if (level == null) { // an instrument, say: the place stays, empty (the shell isn't given up for it)
                    report("meter-input:" + found.why(), "input meter: " + found.why() + "; the meter is left empty", null);
                    return emptyMeter(item, style, needle);
                }
            } else {
                level = outputMeter();
                // a module file Bitwig draws the browser's picture of is in no device (as Param.outsideDevice): the place
                // stays, empty, and the region's other controls show
                if (level == null && device() == null) return emptyMeter(item, style, needle);
                if (level == null) throw new LayoutError("the device has no output meter");
            }
            switch (style) {
                case "bar": {
                    avo bar = avo.cfM(false, true); // Bitwig's VU meter
                    bar.Hnt((ljb) level); // bound to the meter
                    bar.FzB((int) BAR_WIDTH);
                    bar.Hnt(0);
                    bar.a_(new Sxr(BAR_WIDTH));
                    bar.MRY(new Sxr(BAR_HEIGHT));
                    if (!needle) size(bar, item); // a needle's size isn't the bar's
                    return bar;
                }
                case "level": { // Bitwig's meter widget (as the mini plug-in device's gain reduction), one per channel
                    dWb pair = dWb.ELS();
                    pair.TMF((int) LINE_GAP);
                    int channels = 0;
                    for (Object o : level.FzB()) { // the meter's values: left, right, ...
                        if (!(o instanceof tft channel) || channels++ >= 2) continue;
                        aEJ m = aEJ.Ucl();
                        m.cfM(aEM.cfM); // as Bitwig sets it
                        m.a_(new Sxr(LEVEL_WIDTH));
                        m.MRY(new Sxr(BAR_HEIGHT));
                        dns.cfM(m.emh(), channel.FzB()); // its value: the channel's RMS
                        pair.HL(m);
                    }
                    return pair;
                }
                default:
                    throw new LayoutError("unknown meter style '" + item.style() + "' (bar, level)");
            }
        }

        /** The place of a meter with nothing to show, at the meter's size. */
        private dve emptyMeter(Item item, String style, boolean needle) {
            return style.equals("level") ? Spacer.create(2 * LEVEL_WIDTH + LINE_GAP, BAR_HEIGHT)
                    : Spacer.create(!needle && item.width() > 0 ? item.width() : BAR_WIDTH, !needle && item.height() > 0 ? item.height() : BAR_HEIGHT);
        }

        /**
         * An envelope drawn from its parameters ({@link EnvelopeDisplay}), at the item's size (default 120 x 50),
         * in the theme's display colours unless the layout names others.
         */
        private dve envelope(Item item) {
            Layouts.Envelope shape = item.envelope();
            String line = item.labelText().colour(), fill = shape.fill(), display = shape.display();
            eeY lineColour = line.isEmpty() ? themeColour("Display Waveform") : colour(line, "envelope color");
            eeY fillColour = fill.isEmpty() ? null : colour(fill, "envelope fill_color"); // null: the line colour, faint
            eeY displayColour = display.equalsIgnoreCase("none") ? null
                    : display.isEmpty() ? themeColour("Display Background") : colour(display, "envelope display_color");
            EnvelopeDisplay drawn = EnvelopeDisplay.create(shape, envelopes.get(item), tinted("envelope", lineColour, 1), fillColour, displayColour,
                    item.width() > 0 ? item.width() : ENVELOPE_WIDTH, item.height() > 0 ? item.height() : ENVELOPE_HEIGHT);
            if (applies("envelope")) modes.repaints(drawn);
            return drawn;
        }

        /** A theme colour by name, or null (not logged: the caller has a fallback). */
        private eeY themeColour(String name) {
            return themed.jl_().BAa().cfM(name);
        }

        /** The device holding the contents: the plug-in's, or a region's device (a Grid device's); null when not known. */
        private Object device() {
            return contents instanceof com.bitwig.ramona.core.AVL a ? a.IwV(jsd.class) : null; // IwV(Class): the nearest parent of that class
        }

        /** The output level meter of the device: the plug-in's, or a region's. */
        private Xth outputMeter() {
            Object device = device();
            if (!(device instanceof FDA stored)) return null;
            var meter = stored.rLP(); // the device's output meter
            return meter == null ? null : meter.ODA(); // its level
        }
    }
}
