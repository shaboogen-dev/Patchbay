package bml.panels;

import bitwig.obf.aBW; // a window's project view (its bottom bar)
import bitwig.obf.aCf; // a window's transport row
import bitwig.obf.aCU; // a splitter's widget
import bitwig.obf.aYH; // a panel's widget
import bitwig.obf.ajC; // a display profile, as most profile factories return it
import bitwig.obf.akC; // a display profile: its windows and their layouts
import bitwig.obf.akQ; // a panel
import bitwig.obf.akZ; // a splitter between two parts of a window's layout
import bitwig.obf.akw; // a part of a window's layout
import bitwig.obf.dWb; // a column of widgets (a window's rows)
import bitwig.obf.dXA; // a gap in a column
import bitwig.obf.dyK; // a rounded frame shape
import bitwig.obf.dyO; // a rounded frame shape: filled, with an outline
import bitwig.obf.dyQ; // a rounded frame shape: filled with a gradient
import bitwig.obf.dyS; // a rounded frame shape: an outline
import bitwig.obf.dts; // a window's repaint: the areas and widgets to redraw
import bitwig.obf.eex; // a named frame style
import bitwig.obf.efM; // a named knob size
import bitwig.obf.efU; // a named knob style
import bitwig.obf.efV; // a knob style's base: copies it
import bitwig.obf.iok; // a colour
import bitwig.obf.dqT; // an icon widget
import com.bitwig.graphics.render_commands.JXO; // the canvas every widget ends up drawing on
import com.bitwig.graphics.render_commands.Dgc; // a font, as the canvas draws with it
import com.bitwig.graphics.Ln2; // a source to fill with, such as a gradient
import com.bitwig.graphics.IOJ; // how a fill is mixed with what is under it
import bitwig.obf.dAd; // a toggle button widget
import bitwig.obf.aln; // the "Dual Monitor Arranger / Mixer" profile
import bitwig.obf.alo; // the "Dual Monitor Master / Detail" profile
import bitwig.obf.alp; // the "Dual Monitor Studio" profile
import bitwig.obf.alq; // the "Single Large Monitor" profile
import bitwig.obf.als; // the "Single Small Monitor" profile
import bitwig.obf.alt; // the "Dual Display Studio Touch" profile
import bitwig.obf.alu; // the "Tablet" profile
import bitwig.obf.alv; // the "Triple Monitor" profile
import bitwig.obf.dXx; // the part of a layout that shows and hides a panel's widget
import bitwig.obf.dnf; // a window's display: loads and caches its icons
import bitwig.obf.dve; // a widget
import bitwig.obf.dpl; // a window's mouse handling: drags and what the status bar shows for them
import bitwig.obf.dqJ; // what the status bar shows: a name and a value
import bitwig.obf.drX; // a drag
import bitwig.obf.drh; // a window's status bar
import bml.api.ForVersions;
import java.util.EnumSet;

import bml.api.Arg;
import bml.api.At;
import bml.api.Hook;
import bml.api.Return;
import bml.api.This;
import com.bitwig.base.geom.IBe; // the bottom bar's row style
import com.bitwig.base.geom.Jkg; // the side of a splitter a panel is on
import com.bitwig.flt.document_view_settings.gJi; // a project's view settings for one display profile
import com.bitwig.graphics.BrJ; // a loaded image (an icon)
import com.bitwig.graphics.SYo; // a graphics context
import bitwig.obf.aYj; // the base of the panels that paint a track insertion marker
import bitwig.obf.aYp; // the arranger's content widget
import bitwig.obf.bsO; // the coloured bar of a track header
import bitwig.obf.btF; // a track header's content: icon, name, controls, meter
import bitwig.obf.btI; // a track's header row: colour bar, then header and lanes
import bitwig.obf.btu; // a group's header row and its children
import bitwig.obf.dBX; // a chooser
import bitwig.obf.dnF; // padding around a widget
import bitwig.obf.edr; // a text label
import bitwig.obf.LJt; // a text value a label shows
import bitwig.obf.dVx; // which side of a splitter keeps its size
import bitwig.obf.dVz; // a splitter
import bitwig.obf.dXD; // an overlay
import bitwig.obf.dyC; // what a widget accepts as its content
import com.bitwig.base.geom.DlD; // a rectangle
import com.bitwig.flt.document.core.iface.clipboard.track.TrackInsertionPoint;
import com.bitwig.ramona.core.lBQ; // a boolean value

/**
 * The framework's hooks (the helper class), the only patches of these places:
 * - the eight display-profile factories: each profile Bitwig builds runs the profile phases
 *   (layout policies, the views as a stack or as tabs, the policies' arrange; Layouts);
 * - icon loading: a view's own SVG icon (Icons);
 * - for view stacks: the mode chooser's place in the bottom bar (the stack's buttons), the part
 *   that shows and hides a panel (held stack views, Panel Scale for Bitwig views), the splitter
 *   widget (no strip for a hidden view), and the view settings read (load check, dividers);
 * - for side columns: the click of Bitwig's own button of a panel outside the main area;
 * - Interface: the four calls that add a window's rows to its column (Bars), the frame shapes'
 *   rounded-rectangle paint calls and their repaint areas (the radius rule, Shapes), and each frame
 *   style as Bitwig makes it (the theme's per-style values).
 * Without registered views or policies nothing changes. Not part of the API.
 */
public final class PanelHooks {
    private PanelHooks() {
    }

    /** The profile phases (Layouts.build). */
    private static <T extends akC> T profile(T profile) {
        try {
            Layouts.build(profile);
        } catch (Throwable failure) {
            Registry.LOG.log("could not lay out a display profile; it stays as Bitwig builds it", failure);
        }
        return profile;
    }

    @Hook(target = alq.class, method = "cfM", at = At.WRAP_RETURN, id = "single-large-monitor")
    public static ajC singleLargeMonitor(@Return ajC profile) {
        return profile(profile);
    }

    @Hook(target = als.class, method = "cfM", at = At.WRAP_RETURN, id = "single-small-monitor")
    public static akC singleSmallMonitor(@Return akC profile) {
        return profile(profile);
    }

    @Hook(target = alu.class, method = "UNj", at = At.WRAP_RETURN, id = "tablet")
    public static ajC tablet(@Return ajC profile) {
        return profile(profile);
    }

    @Hook(target = alp.class, method = "cfM()LajC;", at = At.WRAP_RETURN, id = "dual-monitor-studio")
    public static ajC dualMonitorStudio(@Return ajC profile) {
        return profile(profile);
    }

    @Hook(target = aln.class, method = "cfM", at = At.WRAP_RETURN, id = "dual-monitor-arranger-mixer")
    public static ajC dualMonitorArrangerMixer(@Return ajC profile) {
        return profile(profile);
    }

    @Hook(target = alo.class, method = "cfM()LajC;", at = At.WRAP_RETURN, id = "dual-monitor-master-detail")
    public static ajC dualMonitorMasterDetail(@Return ajC profile) {
        return profile(profile);
    }

    @Hook(target = alt.class, method = "MRY", at = At.WRAP_RETURN, id = "dual-display-studio-touch")
    public static akC dualDisplayStudioTouch(@Return akC profile) {
        return profile(profile);
    }

    @Hook(target = alv.class, method = "cfM", at = At.WRAP_RETURN, id = "triple-monitor")
    public static ajC tripleMonitor(@Return ajC profile) {
        return profile(profile);
    }

    /**
     * A window loads an SVG icon by name (dnf.cfM(name, scale), in place of its call to read the
     * file from Bitwig's icons): a name Icons gave out is a view's own SVG, rendered by Bitwig's
     * renderer; every other name goes to Bitwig's own loading.
     */
    @Hook(target = dnf.class, method = "cfM(Ljava/lang/String;D)Lcom/bitwig/graphics/BrJ;", at = At.REPLACE_CALL,
          id = "panel-icons", callOwner = dnf.class, call = "FzB(Ljava/lang/String;D)Lcom/bitwig/graphics/BrJ;",
          occurrence = 1)
    public static BrJ loadSvgIcon(dnf window, String name, double scale) {
        BrJ own = null;
        try {
            own = Icons.load(window, name, scale);
        } catch (Throwable failure) {
            Registry.LOG.log("could not load the icon " + name, failure);
        }
        return own != null ? own : window.FzB(name, scale); // Bitwig's own: from resources/icons
    }

    /** The bottom bar: a profile's view stack's buttons in place of the ARRANGE / MIX / EDIT chooser. */
    @Hook(target = aBW.class, method = "LEd()Ldve;", at = At.REPLACE_CALL, id = "view-buttons",
          callOwner = akC.class, call = "cfM(LaBW;Lcom/bitwig/base/geom/IBe;)Ldve;", occurrence = 1)
    public static dve viewButtons(akC profile, aBW window, IBe style) {
        try {
            Layouts layout = Layouts.of(profile);
            if (layout != null && layout.stack != null) return layout.stack.buttons(window, style);
        } catch (Throwable failure) {
            Registry.LOG.log("could not build the view buttons; the bottom bar keeps Bitwig's mode chooser", failure);
        }
        return profile.cfM(window, style); // Bitwig's mode chooser
    }

    /**
     * A panel's widget is wrapped in the part that shows and hides it: a stack's views in a held
     * part (no animation, a fixed minimum while shown); a Bitwig panel in its scale (a mod's view is
     * scaled inside its own widget).
     */
    @Hook(target = akQ.class, method = "cfM(LaBW;Z)Ldve;", at = At.REPLACE_CALL, id = "view-wrap",
          callOwner = dXx.class, call = "cfM(Ldve;Lcom/bitwig/base/geom/Jkg;)LdXx;", occurrence = 1)
    public static dXx wrapPanel(dve content, Jkg side) {
        try {
            if (content instanceof aYH panel) {
                Object node = panel.MRY; // MRY: the panel's layout node
                Registry.Declared scale = node instanceof ViewNode ? null : Scale.viewFor(node); // a mod's view is scaled inside its own widget
                dve inner = scale != null ? Scale.wrap(content, scale) : content;
                if (Layouts.inAnyStack(node)) return ViewPart.create(inner, side);
                if (inner != content) return dXx.cfM(inner, side);
            }
        } catch (Throwable failure) {
            Registry.LOG.log("could not wrap a panel; it shows and hides as Bitwig does", failure);
        }
        return dXx.cfM(content, side); // Bitwig's own wrapper
    }

    /**
     * A splitter's widget is built: side columns are first put beside their edge (Layouts.settleAt);
     * a stack's splitters and every side column's splitter (Bitwig's outer one too, when its part
     * at the edge is a column) leave no strip for a hidden view, so an open column sits flush
     * against its neighbour and no handle can drag a hidden column open.
     */
    @Hook(target = akZ.class, method = "cfM(LaBW;Z)Ldve;", at = At.REPLACE_CALL, id = "view-splitter",
          callOwner = aCU.class, call = "cfM(LakZ;LaBW;)LaCU;", occurrence = 1)
    public static aCU splitter(akZ node, aBW window) {
        try {
            Layouts.settleAt(node); // side columns beside their edge, if a layout mod moved it since
        } catch (Throwable failure) {
            Registry.LOG.log("could not keep side columns beside their edge", failure);
        }
        Refresh.saw(window); // a window refresh checks before rebuilding
        aCU widget = aCU.cfM(node, window); // Bitwig's own splitter widget
        try {
            if (node instanceof StackSplit || Layouts.isColumnSplitter(node)) widget.UNj(0); // the size of a hidden side's strip
        } catch (Throwable failure) {
            Registry.LOG.log("could not remove a view splitter's strip", failure);
        }
        return widget;
    }

    /**
     * A splitter's widget builds its first part's widget: the main area beside side columns, or
     * beside the browser side's own tab group, goes in a part that asks for no minimum width
     * (MainPart), so the columns always have room to open and the browser side can be dragged as
     * wide as the window.
     */
    @Hook(target = aCU.class, method = "MRY(LakZ;LaBW;)V", at = At.REPLACE_CALL, id = "main-beside-columns-first",
          callOwner = akw.class, call = "cfM(LaBW;Z)Ldve;", occurrence = 1)
    public static dve mainFirst(akw part, aBW window, boolean flag) {
        return besideColumns(part, part.cfM(window, flag));
    }

    /** As main-beside-columns-first, for the second part. */
    @Hook(target = aCU.class, method = "MRY(LakZ;LaBW;)V", at = At.REPLACE_CALL, id = "main-beside-columns-second",
          callOwner = akw.class, call = "cfM(LaBW;Z)Ldve;", occurrence = 2)
    public static dve mainSecond(akw part, aBW window, boolean flag) {
        return besideColumns(part, part.cfM(window, flag));
    }

    private static dve besideColumns(akw part, dve built) {
        try {
            if (built != null && (Layouts.isMainCore(part) || Layouts.isBesideBrowserSide(part))) return MainPart.create(built);
        } catch (Throwable failure) {
            Registry.LOG.log("could not let the main area beside side columns or the browser side get narrower; it keeps its minimum width", failure);
        }
        return built;
    }

    /** A project's view settings have been read: the stack shows a view, and its dividers get usable positions. */
    @Hook(target = gJi.class, method = "cfM(Lcom/bitwig/flt/document_view_settings/gJi;)V", at = At.BEFORE_RETURN,
          id = "settings-loaded")
    public static void settingsLoaded(@This gJi settings) {
        try {
            Layouts layout = Layouts.of(settings.IwV()); // the settings' profile
            if (layout != null) for (Stack stack : layout.stacks()) stack.settingsLoaded(settings);
        } catch (Throwable failure) {
            Registry.LOG.log("could not check the views of an opened project", failure);
        }
    }

    /**
     * A panel's widget, as Bitwig puts it in the layout (akQ.cfM(aBW, boolean): a mode's main
     * content, a tab's card, or a collapsible part): a Bitwig panel with a declared scale, not
     * in a collapsible part (scaled in view-wrap), in its scaled container. The only place every
     * panel passes, so its scale is the same wherever it is.
     */
    @Hook(target = akQ.class, method = "cfM(LaBW;Z)Ldve;", at = At.WRAP_RETURN, id = "panel-scale")
    public static dve scalePanel(@Return dve built) {
        try {
            if (built instanceof aYH panel && !(panel.MRY instanceof ViewNode)) { // not a collapsible part, not a mod's view
                Registry.Declared scale = Scale.viewFor(panel.MRY);
                if (scale != null) return Scale.wrap(built, scale);
            }
        } catch (Throwable failure) {
            Registry.LOG.log("could not scale a panel; it keeps Bitwig's scale", failure);
        }
        return built;
    }

    /**
     * Bitwig's button of a panel outside the main area (akQ.Hnt(row, window), for a collapsible
     * panel with its own "is shown": the left or right group of the bottom bar) is made by
     * akQ.FzB(window); Bitwig binds its lit state afterwards. A side column's panel gets the view
     * buttons' clicks on it (Stack.sideButton); every other panel keeps Bitwig's toggle.
     */
    @Hook(target = akQ.class, method = "Hnt(LdWb;LaBW;)V", at = At.REPLACE_CALL, id = "side-buttons",
          callOwner = akQ.class, call = "FzB(LaBW;)LdAd;", occurrence = 1)
    public static dAd sideButton(akQ panel, aBW window) {
        dAd button = panel.FzB(window); // Bitwig's button (its scale menu through button-of / button-menu)
        try {
            Stack stack = Layouts.stackOf(panel);
            if (stack != null && stack.side && button != null) stack.sideButton(window, stack.entry(panel), button);
        } catch (Throwable failure) {
            Registry.LOG.log("could not give a side column's button its clicks; it keeps Bitwig's toggle", failure);
        }
        return button;
    }

    /** The panel whose button akQ.FzB is building, on this thread (for button-menu). */
    private static final ThreadLocal<akQ> BUTTON_OF = new ThreadLocal<>();

    /** A Bitwig panel's button is being built: note the panel. */
    @Hook(target = akQ.class, method = "FzB(LaBW;)LdAd;", at = At.ENTRY, id = "button-of")
    public static void buttonOf(@This akQ panel) {
        BUTTON_OF.set(panel);
    }

    /** A Bitwig panel's button (its tab or group button): right-click for the panel's scale. */
    @Hook(target = akQ.class, method = "FzB(LaBW;)LdAd;", at = At.WRAP_RETURN, id = "button-menu")
    public static dAd buttonMenu(@Return dAd button) {
        akQ panel = BUTTON_OF.get();
        BUTTON_OF.remove();
        try {
            Registry.Declared scale = panel != null ? Scale.viewFor(panel) : null;
            if (scale != null && button != null) Scale.addMenu(button, scale);
        } catch (Throwable failure) {
            Registry.LOG.log("could not give a panel's button its scale menu", failure);
        }
        return button;
    }

    // ---------- Interface: the window's rows ----------

    private static void rowFailed(dWb column, dve row, Throwable failure) {
        Registry.LOG.log("interface: could not place a window's row; Bitwig's order is used", failure);
        try {
            if (row.RbC() == null) column.HL(row); // not added yet (RbC: its parent)
        } catch (Throwable ignored) {
            // nothing more to do
        }
    }

    @Hook(target = aBW.class, method = "H_()V", at = At.REPLACE_CALL, callOwner = dWb.class, call = "HL", occurrence = 1, id = "bar-header")
    public static void barHeader(dWb column, dve row) {
        try {
            Bars.row(column, Bars.HEADER, row);
        } catch (Throwable failure) {
            rowFailed(column, row, failure);
        }
    }

    @Hook(target = aBW.class, method = "H_()V", at = At.REPLACE_CALL, callOwner = dWb.class, call = "HL", occurrence = 2, id = "bar-main-touch")
    public static void barMainTouch(dWb column, dve row) {
        try {
            Bars.touchMain(column, row);
        } catch (Throwable failure) {
            rowFailed(column, row, failure);
        }
    }

    @Hook(target = aBW.class, method = "H_()V", at = At.REPLACE_CALL, callOwner = dWb.class, call = "HL", occurrence = 3, id = "bar-main")
    public static void barMain(dWb column, dve row) {
        try {
            Bars.row(column, Bars.MAIN, row);
        } catch (Throwable failure) {
            rowFailed(column, row, failure);
        }
    }

    @Hook(target = aBW.class, method = "H_()V", at = At.REPLACE_CALL, callOwner = dWb.class, call = "HL", occurrence = 4, id = "bar-footer")
    public static void barFooter(dWb column, dve row) {
        try {
            Bars.row(column, Bars.FOOTER, row);
        } catch (Throwable failure) {
            rowFailed(column, row, failure);
        }
    }

    /** Bitwig's gap after the header (the line between the transport and the panels): placed with the rows (Bars). */
    @Hook(target = aBW.class, method = "H_()V", at = At.REPLACE_CALL, callOwner = dWb.class, call = "Hnt(J)LdXA;", occurrence = 1, id = "bar-gap-header")
    public static dXA barGapHeader(dWb column, long units) {
        return barGap(column, Bars.GAP_AFTER_HEADER, units);
    }

    /** Bitwig's gap before the footer (the line between the panels and the status bar): placed with the rows (Bars). */
    @Hook(target = aBW.class, method = "H_()V", at = At.REPLACE_CALL, callOwner = dWb.class, call = "Hnt(J)LdXA;", occurrence = 2, id = "bar-gap-footer")
    public static dXA barGapFooter(dWb column, long units) {
        return barGap(column, Bars.GAP_BEFORE_FOOTER, units);
    }

    private static dXA barGap(dWb column, int which, long units) {
        try {
            return Bars.gap(column, which, units);
        } catch (Throwable failure) {
            Registry.LOG.log("interface: could not place a gap between a window's rows; Bitwig's is used", failure);
            return column.Hnt(units);
        }
    }

    /** Bitwig starts building a window's transport row: which window, for its padding (TransportPadding). */
    @Hook(target = aCf.class, method = "MRY(LaBW;LaCp;Z)V", at = At.ENTRY, id = "transport-row-window")
    public static void transportRowWindow(@Arg(0) aBW window) {
        TransportPadding.building(window);
    }

    /** Bitwig pads the transport row (1 above, 5 below): even when it isn't the window's top row (TransportPadding). */
    @Hook(target = aCf.class, method = "MRY(LaBW;LaCp;Z)V", at = At.REPLACE_CALL, callOwner = dnF.class,
          call = "cfM(Ldve;IIII)LdnF;", occurrence = 3, id = "transport-row-padding")
    public static dnF transportRowPadding(dve row, int left, int right, int top, int bottom) {
        return TransportPadding.rowPadding(row, left, right, top, bottom);
    }

    // ---------- Interface: frame shapes ----------

    /** Bitwig made a frame style: recorded (its theme values, Shapes). */
    @Hook(target = eex.class, method = "H_()V", at = At.OVERRIDE_AFTER_SUPER, id = "frame-style")
    public static void frameStyle(@This eex style) {
        Shapes.created(style);
    }

    /** Bitwig made a knob style (its colours and gradient amount): recorded (its theme values, Shapes). */
    @Hook(target = efU.class, method = "H_()V", at = At.OVERRIDE_AFTER_SUPER, id = "knob-style")
    public static void knobStyle(@This efU style) {
        Shapes.knobStyleCreated(style);
    }

    /**
     * Bitwig copied a knob style (efV.IwV: a copy isn't made through H_): recorded too. Bitwig's theme makes its
     * mixer send knob styles this way, from "default" and "Lighter", then renames them.
     */
    @Hook(target = efV.class, method = "IwV()LefU;", at = At.WRAP_RETURN, id = "knob-style-copy")
    public static efU knobStyleCopy(@Return efU copy, @This efV source) {
        Shapes.knobStyleCopied(source, copy);
        return copy;
    }

    /** Bitwig made a knob size (its body radius and value arc): recorded (its theme values, Shapes). */
    @Hook(target = efM.class, method = "H_()V", at = At.OVERRIDE_AFTER_SUPER, id = "knob-size")
    public static void knobSize(@This efM size) {
        Shapes.knobSizeCreated(size);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyK.class, method = "cfM(Lcom/bitwig/graphics/SYo;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "cfM(DDDDDLjava/util/EnumSet;)V", id = "frame-fill")
    public static void frameFill(SYo g, double x, double y, double w, double h, double r, EnumSet corners) {
        g.cfM(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), corners);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyK.class, method = "MRY(Lcom/bitwig/graphics/SYo;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "MRY(DDDDDLjava/util/EnumSet;)V", id = "frame-outline")
    public static void frameOutline(SYo g, double x, double y, double w, double h, double r, EnumSet corners) {
        g.MRY(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), corners);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyK.class, method = "cfM(Lcom/bitwig/graphics/SYo;Ldve;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "Hnt(DDDDDLjava/util/EnumSet;)V", id = "frame-clip")
    public static void frameClip(SYo g, double x, double y, double w, double h, double r, EnumSet corners) {
        g.Hnt(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), corners);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyO.class, method = "MRY(Lcom/bitwig/graphics/SYo;Ldve;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "cfM(DDDDDLiok;Liok;Ljava/util/EnumSet;)V", id = "frame-filled-fill")
    public static void frameFilledFill(SYo g, double x, double y, double w, double h, double r, iok from, iok to, EnumSet corners) {
        g.cfM(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), from, to, corners);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyO.class, method = "MRY(Lcom/bitwig/graphics/SYo;Ldve;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "cfM(DDDDDLjava/util/EnumSet;D)V", id = "frame-filled-outline")
    public static void frameFilledOutline(SYo g, double x, double y, double w, double h, double r, EnumSet corners, double line) {
        if (Shapes.skipOutline()) return; // the theme draws this row without outlines
        g.cfM(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), corners, line);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyO.class, method = "MRY(Lcom/bitwig/graphics/SYo;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "MRY(DDDDDLjava/util/EnumSet;)V", id = "frame-filled-plain")
    public static void frameFilledPlain(SYo g, double x, double y, double w, double h, double r, EnumSet corners) {
        g.MRY(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), corners);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyQ.class, method = "MRY(Lcom/bitwig/graphics/SYo;Ldve;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "cfM(DDDDDLiok;Liok;Ljava/util/EnumSet;)V", id = "frame-gradient")
    public static void frameGradient(SYo g, double x, double y, double w, double h, double r, iok from, iok to, EnumSet corners) {
        g.cfM(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), from, to, corners);
    }

    @SuppressWarnings("rawtypes")
    @Hook(target = dyS.class, method = "MRY(Lcom/bitwig/graphics/SYo;Ldve;DDDDLjava/util/EnumSet;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "cfM(DDDDDLjava/util/EnumSet;D)V", id = "frame-line")
    public static void frameLine(SYo g, double x, double y, double w, double h, double r, EnumSet corners, double line) {
        if (Shapes.skipOutline()) return; // the theme draws this row without outlines
        g.cfM(x, y, w, h, Shapes.radius(g.Hnt(), w, h, r), corners, line);
    }

    @Hook(target = dyO.class, method = "MRY(Lcom/bitwig/graphics/SYo;Ldve;DDDDLjava/util/EnumSet;)V", at = At.ENTRY, id = "frame-filled-widget")
    public static void frameFilledWidget(@Arg(1) dve widget) {
        Shapes.drawing(widget);
    }

    @Hook(target = dyS.class, method = "MRY(Lcom/bitwig/graphics/SYo;Ldve;DDDDLjava/util/EnumSet;)V", at = At.ENTRY, id = "frame-line-widget")
    public static void frameLineWidget(@Arg(1) dve widget) {
        Shapes.drawing(widget);
    }

    /**
     * Bitwig starts painting a window's frame (before any widget paints, and before the widgets it redraws on their
     * own): whether it is a popup, where frames keep Bitwig's radius.
     */
    @Hook(target = dts.class, method = "cfM(Ldve;Lcom/bitwig/graphics/pYi;Ljava/util/List;Z)V", at = At.ENTRY, id = "window-frame")
    public static void windowFrame(@Arg(0) dve window) {
        Shapes.windowPaint(window);
        if (ReadableText.on) ReadableText.window(window);
    }

    /** The frame whose corner areas dyK is working out (for repaint), on Bitwig's UI thread. */
    private static long cornerWidth, cornerHeight;

    @Hook(target = dyK.class, method = "cfM(Lcom/bitwig/base/geom/DlD;Ljava/util/function/BiConsumer;Ldve;JJJJLjava/util/EnumSet;)V",
          at = At.ENTRY, id = "frame-corners-size")
    public static void frameCornersSize(@Arg(5) long width, @Arg(6) long height) {
        cornerWidth = width;
        cornerHeight = height;
    }

    @Hook(target = dyK.class, method = "cfM(Lcom/bitwig/base/geom/DlD;Ljava/util/function/BiConsumer;Ldve;JJJJLjava/util/EnumSet;)V",
          at = At.REPLACE_CALL, callOwner = dyK.class, call = "cfM(Ldve;)D", id = "frame-corners")
    public static double frameCorners(dyK shape, dve widget) {
        double r = shape.cfM(widget);
        return Shapes.radius(widget.mvz(), cornerWidth, cornerHeight, r);
    }

    // ---------- The sides (track headers, Inspector, Browser panel): build time, except the bar arrow and notch ----------

    private static final String ARRANGER_BUILD = "MRY(Lcom/bitwig/flt/document/core/iface/kWY;ZZZLaYw;)V";
    private static final String BAR_PAINT = "Hnt(Lcom/bitwig/graphics/SYo;)V";
    private static final String GROUP_BUILD = "MRY(Lcom/bitwig/flt/document/core/iface/kWY;Lbtz;LaYp;)V";
    private static final String NOTCH = "cfM(DDDDDLjava/util/EnumSet;)V";

    @Hook(id = "headers-to-row-end", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = aYp.class, call = "cfM(LdyC;)V", occurrence = 1)
    public static void arrangerContent(final aYp arranger, final dyC content) {
        TrackHeaders.setContent(arranger, content);
    }

    @Hook(id = "splitter-sides", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dVz.class, call = "cfM(Lcom/bitwig/base/geom/IBe;Ldve;Ldve;)LdVz;", occurrence = 1)
    public static dVz splitterSides(final IBe orientation, final dve launcher, final dve timeline) {
        return TrackHeaders.splitterSides(orientation, launcher, timeline);
    }

    /** The same call on the path where the two sides aren't wrapped to slide. */
    @Hook(id = "splitter-sides-plain", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dVz.class, call = "cfM(Lcom/bitwig/base/geom/IBe;Ldve;Ldve;)LdVz;", occurrence = 2)
    public static dVz splitterSidesPlain(final IBe orientation, final dve launcher, final dve timeline) {
        return TrackHeaders.splitterSides(orientation, launcher, timeline);
    }

    @Hook(id = "splitter-sizing", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dVz.class, call = "cfM(LdVx;)V", occurrence = 1)
    public static void splitterSizing(final dVz splitter, final dVx sizing) {
        TrackHeaders.splitterSizing(splitter, sizing);
    }

    @Hook(id = "launcher-hidden", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dVz.class, call = "JqA()Lcom/bitwig/ramona/core/lBQ;", occurrence = 1)
    public static lBQ launcherHidden(final dVz splitter) {
        return TrackHeaders.launcherHidden(splitter);
    }

    @Hook(id = "timeline-hidden", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dVz.class, call = "cCk()Lcom/bitwig/ramona/core/lBQ;", occurrence = 1)
    public static lBQ timelineHidden(final dVz splitter) {
        return TrackHeaders.timelineHidden(splitter);
    }

    @Hook(id = "column-slide", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dXx.class, call = "cfM(Ldve;Lcom/bitwig/base/geom/Jkg;)LdXx;", occurrence = 1)
    public static dXx columnSlide(final dve widget, final Jkg direction) {
        return TrackHeaders.slide(widget, direction);
    }

    @Hook(id = "launcher-slide", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dXx.class, call = "cfM(Ldve;Lcom/bitwig/base/geom/Jkg;)LdXx;", occurrence = 2)
    public static dXx launcherSlide(final dve widget, final Jkg direction) {
        return TrackHeaders.slide(widget, direction);
    }

    @Hook(id = "timeline-slide", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dXx.class, call = "cfM(Ldve;Lcom/bitwig/base/geom/Jkg;)LdXx;", occurrence = 3)
    public static dXx timelineSlide(final dve widget, final Jkg direction) {
        return TrackHeaders.slide(widget, direction);
    }

    @Hook(id = "timeline-side", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dWb.class, call = "cfM(I[Ldve;)LdWb;", occurrence = 1)
    public static dWb timelineSide(final int spacing, final dve[] children) {
        return TrackHeaders.timelineSide(spacing, children);
    }

    @Hook(id = "outer-scrollbar", target = aYp.class, method = ARRANGER_BUILD, at = At.REPLACE_CALL,
          callOwner = dXD.class, call = "cfM([Ldve;)LdXD;", occurrence = 1)
    public static dXD outerScrollbar(final dve[] children) {
        return TrackHeaders.outerScrollbar(children);
    }

    @Hook(id = "insertion-marker", target = aYp.class, method = "cfM(LuGG;)Lcom/bitwig/base/geom/DlD;", at = At.REPLACE_CALL,
          callOwner = aYp.class,
          call = "FzB(Lcom/bitwig/flt/document/core/iface/clipboard/track/TrackInsertionPoint;)Lcom/bitwig/base/geom/DlD;",
          occurrence = 1)
    public static DlD insertionMarker(final aYp arranger, final TrackInsertionPoint point) {
        return TrackHeaders.insertionMarker(arranger, point);
    }

    @Hook(id = "insertion-marker-clip", target = aYj.class, method = "cfM(Lcom/bitwig/graphics/SYo;LuGG;)V", at = At.REPLACE_CALL,
          callOwner = aYj.class, call = "ifN()Lcom/bitwig/base/geom/DlD;", occurrence = 1)
    public static DlD insertionMarkerClip(final aYj panel) {
        return TrackHeaders.insertionMarkerClip(panel);
    }

    @Hook(id = "bar-arrow-state", target = bsO.class, method = BAR_PAINT, at = At.REPLACE_CALL,
          callOwner = bsO.class, call = "Cuu()Z", occurrence = 3)
    public static boolean barArrowState(final bsO bar) {
        return TrackHeaders.barArrowState(bar);
    }

    @Hook(id = "bar-arrow-start", target = bsO.class, method = BAR_PAINT, at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "MRY(DD)V", occurrence = 1)
    public static void barArrowStart(final SYo canvas, final double x, final double y) {
        TrackHeaders.barArrowStart(canvas, x, y);
    }

    @Hook(id = "bar-arrow-tip", target = bsO.class, method = BAR_PAINT, at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "cfM(DD)V", occurrence = 1)
    public static void barArrowTip(final SYo canvas, final double x, final double y) {
        TrackHeaders.barArrowLine(canvas, x, y);
    }

    @Hook(id = "bar-arrow-end", target = bsO.class, method = BAR_PAINT, at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "cfM(DD)V", occurrence = 2)
    public static void barArrowEnd(final SYo canvas, final double x, final double y) {
        TrackHeaders.barArrowLine(canvas, x, y);
    }

    // ---------- Track controls and Track colour bar (MirroredHeaders): build time, except the notch ----------

    @Hook(id = "mirror-header-content", target = btF.class, method = "vpw(Z)Ldve;", at = At.REPLACE_CALL,
          callOwner = dnF.class, call = "cfM(Ldve;IIII)LdnF;", occurrence = 2)
    public static dnF mirrorHeaderContent(final dve content, final int left, final int right, final int top, final int bottom) {
        return MirroredHeaders.headerContent(content, left, right, top, bottom);
    }

    @Hook(id = "controls-left-name-label", target = btF.class, method = "cfM(Lcom/bitwig/flt/document/core/iface/WSA;Z)Ldve;",
          at = At.REPLACE_CALL, callOwner = edr.class, call = "Hnt(LLJt;)Ledr;", occurrence = 1)
    public static edr controlsLeftNameLabel(final LJt text) {
        return MirroredHeaders.nameLabel(edr.Hnt(text));
    }

    @Hook(id = "controls-left-name-cell", target = btF.class, method = "vpw(Z)Ldve;", at = At.REPLACE_CALL,
          callOwner = dWb.class, call = "cfM(I[Ldve;)LdWb;", occurrence = 2)
    public static dWb controlsLeftNameCell(final int spacing, final dve[] children) {
        return MirroredHeaders.nameCell(spacing, children);
    }

    @Hook(id = "mirror-track-colour-bar", target = btI.class, method = "Hnt(LiKU;LICh;LaYp;)V",
          at = At.REPLACE_CALL, callOwner = dWb.class, call = "HL(Ldve;)V", occurrence = 2)
    public static void mirrorTrackColourBar(final dWb row, final dve header) {
        MirroredHeaders.colourBarLast(row, header);
    }

    @Hook(id = "mirror-group-colour-bar", target = btu.class, method = GROUP_BUILD, at = At.REPLACE_CALL,
          callOwner = dWb.class, call = "HL(Ldve;)V", occurrence = 4)
    public static void mirrorGroupColourBar(final dWb row, final dve header) {
        MirroredHeaders.colourBarLast(row, header);
    }

    @Hook(id = "mirror-group-strip", target = btu.class, method = GROUP_BUILD, at = At.REPLACE_CALL,
          callOwner = dWb.class, call = "cfM(I[Ldve;)LdWb;", occurrence = 1)
    public static dWb mirrorGroupStrip(final int spacing, final dve[] children) {
        return MirroredHeaders.groupChildren(spacing, children);
    }

    @Hook(id = "mirror-notch-state", target = bsO.class, method = BAR_PAINT, at = At.REPLACE_CALL,
          callOwner = bsO.class, call = "Cuu()Z", occurrence = 1)
    public static boolean mirrorNotchState(final bsO bar) {
        return MirroredHeaders.notchState(bar);
    }

    @Hook(id = "mirror-notch-fill", target = bsO.class, method = BAR_PAINT, at = At.REPLACE_CALL,
          callOwner = SYo.class, call = NOTCH, occurrence = 1)
    public static void mirrorNotchFill(final SYo canvas, final double x, final double y, final double width,
                                       final double height, final double radius, final EnumSet corners) {
        MirroredHeaders.notch(canvas, x, y, width, height, radius, corners);
    }

    @Hook(id = "mirror-notch-outline", target = bsO.class, method = BAR_PAINT, at = At.REPLACE_CALL,
          callOwner = SYo.class, call = NOTCH, occurrence = 2)
    public static void mirrorNotchOutline(final SYo canvas, final double x, final double y, final double width,
                                          final double height, final double radius, final EnumSet corners) {
        MirroredHeaders.notch(canvas, x, y, width, height, radius, corners);
    }

    @Hook(id = "chooser-arrow", target = dBX.class, method = "xcy()V", at = At.REPLACE_CALL,
          callOwner = dBX.class, call = "lT_()Ljava/lang/String;", occurrence = 1)
    public static String chooserArrow(final dBX chooser) {
        return TrackHeaders.chooserArrow(chooser);
    }

    // ---------- Status bar pairs (StatusBar) ----------

    @Hook(id = "status-bar-row", target = drh.class, method = "gfw()V", at = At.REPLACE_CALL,
          callOwner = dWb.class, call = "cfM(I[Ldve;)LdWb;", occurrence = 1)
    public static dWb statusBarRow(final int gap, final dve[] labels) {
        return StatusBar.labelRow(gap, labels);
    }

    @Hook(id = "status-bar-shows", target = dnf.class, method = "cfM(LdqJ;)V", at = At.ENTRY)
    public static void statusBarShows(@This final dnf window, @Arg(0) final dqJ status) {
        StatusBar.shows(window, status);
    }

    @ForVersions(from = "6.1")
    @Hook(id = "status-bar-drag", target = dpl.class, method = "cfM(LdrX;LeoW;LeoV;LduG;DD)LdqI;", at = At.WRAP_RETURN,
          allReturns = true)
    public static Object statusBarDrag(@Return final Object status, @Arg(0) final drX drag) {
        StatusBar.dragGives(status, drag);
        return status;
    }

    // ---------- Readable text (ReadableText): each hook checks the option and returns while it is off ----------

    @Hook(id = "readable-widget-begins", target = dve.class, method = "Hnt(Lcom/bitwig/graphics/SYo;)V", at = At.ENTRY)
    public static void readableWidgetBegins(@This dve widget, @Arg(0) SYo canvas) {
        if (ReadableText.on) ReadableText.begin(widget, canvas);
    }

    @Hook(id = "readable-widget-ends", target = dve.class, method = "Hnt(Lcom/bitwig/graphics/SYo;)V", at = At.BEFORE_RETURN)
    public static void readableWidgetEnds(@This dve widget) {
        if (ReadableText.on) ReadableText.end(widget);
    }

    @Hook(id = "readable-save", target = JXO.class, method = "qoU()V", at = At.ENTRY)
    public static void readableSave(@This Object canvas) {
        if (ReadableText.on) ReadableText.save(canvas);
    }

    @Hook(id = "readable-restore", target = JXO.class, method = "ucQ()V", at = At.ENTRY)
    public static void readableRestore(@This Object canvas) {
        if (ReadableText.on) ReadableText.restore(canvas);
    }

    @Hook(id = "readable-move", target = JXO.class, method = "FzB(DD)V", at = At.ENTRY)
    public static void readableMove(@This Object canvas, @Arg(0) double x, @Arg(1) double y) {
        if (ReadableText.on) ReadableText.move(canvas, x, y);
    }

    @Hook(id = "readable-scale", target = JXO.class, method = "Hnt(DD)V", at = At.ENTRY)
    public static void readableScale(@This Object canvas, @Arg(0) double x, @Arg(1) double y) {
        if (ReadableText.on) ReadableText.scale(canvas, x, y);
    }

    @Hook(id = "readable-rotate", target = JXO.class, method = "MRY(D)V", at = At.ENTRY)
    public static void readableRotate(@This Object canvas, @Arg(0) double angle) {
        if (ReadableText.on) ReadableText.rotate(canvas, angle);
    }

    @Hook(id = "readable-colour", target = JXO.class, method = "cfM(DDDD)V", at = At.ENTRY)
    public static void readableColour(@This Object canvas, @Arg(0) double r, @Arg(1) double g, @Arg(2) double b, @Arg(3) double a) {
        if (ReadableText.on) ReadableText.colour(canvas, r, g, b, a);
    }

    @Hook(id = "readable-other-colour", target = JXO.class, method = "FzB(DDDD)V", at = At.ENTRY)
    public static void readableOtherColour(@This Object canvas) {
        if (ReadableText.on) ReadableText.otherColour(canvas);
    }

    @Hook(id = "readable-source", target = JXO.class, method = "cfM(Lcom/bitwig/graphics/Ln2;)V", at = At.ENTRY)
    public static void readableSource(@This Object canvas, @Arg(0) Ln2 source) {
        if (ReadableText.on) ReadableText.source(canvas, source);
    }

    @Hook(id = "readable-mix", target = JXO.class, method = "cfM(Lcom/bitwig/graphics/IOJ;)V", at = At.ENTRY)
    public static void readableMix(@This Object canvas, @Arg(0) IOJ mode) {
        if (ReadableText.on) ReadableText.mix(canvas, mode);
    }

    @Hook(id = "readable-new-path", target = JXO.class, method = "nVd()V", at = At.ENTRY)
    public static void readableNewPath(@This Object canvas) {
        if (ReadableText.on) ReadableText.newPath(canvas);
    }

    @Hook(id = "readable-stroke", target = JXO.class, method = "hbP()V", at = At.ENTRY)
    public static void readableStroke(@This Object canvas) {
        if (ReadableText.on) ReadableText.newPath(canvas);
    }

    @Hook(id = "readable-clip", target = JXO.class, method = "lYc()V", at = At.ENTRY)
    public static void readableClip(@This Object canvas) {
        if (ReadableText.on) ReadableText.newPath(canvas);
    }

    @Hook(id = "readable-path-start", target = JXO.class, method = "MRY(DD)V", at = At.ENTRY)
    public static void readablePathStart(@This Object canvas, @Arg(0) double x, @Arg(1) double y) {
        if (ReadableText.on) ReadableText.point(canvas, x, y);
    }

    @Hook(id = "readable-line", target = JXO.class, method = "cfM(DD)V", at = At.ENTRY)
    public static void readableLine(@This Object canvas, @Arg(0) double x, @Arg(1) double y) {
        if (ReadableText.on) ReadableText.point(canvas, x, y);
    }

    @Hook(id = "readable-arc", target = JXO.class, method = "cfM(DDDDD)V", at = At.ENTRY)
    public static void readableArc(@This Object canvas, @Arg(0) double x, @Arg(1) double y, @Arg(2) double radius) {
        if (ReadableText.on) ReadableText.arc(canvas, x, y, radius);
    }

    @Hook(id = "readable-arc-back", target = JXO.class, method = "MRY(DDDDD)V", at = At.ENTRY)
    public static void readableArcBack(@This Object canvas, @Arg(0) double x, @Arg(1) double y, @Arg(2) double radius) {
        if (ReadableText.on) ReadableText.arc(canvas, x, y, radius);
    }

    @Hook(id = "readable-curve", target = JXO.class, method = "cfM(DDDDDD)V", at = At.ENTRY)
    public static void readableCurve(@This Object canvas, @Arg(4) double x, @Arg(5) double y) {
        if (ReadableText.on) ReadableText.point(canvas, x, y);
    }

    @Hook(id = "readable-rectangle", target = JXO.class, method = "MRY(DDDD)V", at = At.ENTRY)
    public static void readableRectangle(@This Object canvas, @Arg(0) double x, @Arg(1) double y, @Arg(2) double width, @Arg(3) double height) {
        if (ReadableText.on) ReadableText.rectangle(canvas, x, y, width, height);
    }

    @Hook(id = "readable-rounded-rectangle", target = JXO.class, method = "cfM(DDDDDLjava/util/EnumSet;)V", at = At.ENTRY)
    public static void readableRoundedRectangle(@This Object canvas, @Arg(0) double x, @Arg(1) double y, @Arg(2) double width, @Arg(3) double height) {
        if (ReadableText.on) ReadableText.rectangle(canvas, x, y, width, height);
    }

    @Hook(id = "readable-fill", target = JXO.class, method = "wGc()V", at = At.ENTRY)
    public static void readableFill(@This Object canvas) {
        if (ReadableText.on) ReadableText.fill(canvas, false);
    }

    @Hook(id = "readable-fill-kept", target = JXO.class, method = "eLY()V", at = At.ENTRY)
    public static void readableFillKept(@This Object canvas) {
        if (ReadableText.on) ReadableText.fill(canvas, true);
    }

    @Hook(id = "readable-filled-rectangle", target = JXO.class, method = "cfM(DDDDI)V", at = At.ENTRY)
    public static void readableFilledRectangle(@This Object canvas, @Arg(0) double x, @Arg(1) double y, @Arg(2) double width, @Arg(3) double height, @Arg(4) int colour) {
        if (ReadableText.on) ReadableText.filledRectangle(canvas, x, y, width, height, colour);
    }

    @Hook(id = "readable-stripes", target = JXO.class, method = "cfM(JJIILiok;Liok;JI)V", at = At.ENTRY)
    public static void readableStripes(@This Object canvas, @Arg(0) long x, @Arg(1) long y, @Arg(2) int width, @Arg(3) int height) {
        if (ReadableText.on) ReadableText.pattern(canvas, x, y, width, height, false);
    }

    @Hook(id = "readable-lanes", target = JXO.class, method = "cfM(JJII[Z[F[IIZ)V", at = At.ENTRY)
    public static void readableLanes(@This Object canvas, @Arg(0) long x, @Arg(1) long y, @Arg(2) int width, @Arg(3) int height) {
        if (ReadableText.on) ReadableText.pattern(canvas, x, y, width, height, false);
    }

    @Hook(id = "readable-image", target = JXO.class, method = "cfM(Lcom/bitwig/graphics/xlG;DD)V", at = At.ENTRY)
    public static void readableImage(@This Object canvas, @Arg(0) Object image, @Arg(1) double x, @Arg(2) double y) {
        if (ReadableText.on) ReadableText.image(canvas, image, x, y);
    }

    @Hook(id = "readable-image-filtered", target = JXO.class, method = "cfM(Lcom/bitwig/graphics/qc1;DDLcom/bitwig/graphics/CHR;)V", at = At.ENTRY)
    public static void readableImageFiltered(@This Object canvas, @Arg(0) Object image, @Arg(1) double x, @Arg(2) double y) {
        if (ReadableText.on) ReadableText.image(canvas, image, x, y);
    }

    @Hook(id = "readable-text", target = JXO.class, method = "cfM(DDLjava/lang/String;Liok;)V", at = At.REPLACE_CALL,
          callOwner = Dgc.class, call = "cfM(Lcom/bitwig/graphics/render_commands/JXO;DDLjava/lang/String;Liok;)V")
    public static void readableText(Dgc font, JXO canvas, double x, double y, String text, iok colour) {
        font.cfM(canvas, x, y, text, ReadableText.on ? ReadableText.text(canvas, x, y, text, colour, false) : colour);
    }

    @Hook(id = "readable-text-upwards", target = JXO.class, method = "cfM(DDLjava/lang/String;Liok;Z)V", at = At.REPLACE_CALL,
          callOwner = Dgc.class, call = "cfM(Lcom/bitwig/graphics/render_commands/JXO;DDLjava/lang/String;Liok;Z)V")
    public static void readableTextUpwards(Dgc font, JXO canvas, double x, double y, String text, iok colour, boolean flag) {
        font.cfM(canvas, x, y, text, ReadableText.on ? ReadableText.text(canvas, x, y, text, colour, true) : colour, flag);
    }

    @Hook(id = "readable-icon-other", target = dqT.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "MRY(Liok;)V")
    public static void readableIconOther(SYo canvas, iok colour) {
        canvas.MRY(ReadableText.on ? ReadableText.icon(canvas, colour) : colour);
    }

    @Hook(id = "readable-icon", target = dqT.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL,
          callOwner = SYo.class, call = "Hnt(Liok;)V")
    public static void readableIcon(SYo canvas, iok colour) {
        canvas.Hnt(ReadableText.on ? ReadableText.icon(canvas, colour) : colour);
    }
}
