package bml.browser.internal;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.bitwig.flt.document.file.OCK; // who asked for a file's details
import bitwig.obf.SbG; // a file type
import bitwig.obf.wt; // a row of a result list
import bitwig.obf.cBP; // the browsers' shared actions
import bitwig.obf.cDd; // the details pane
import bitwig.obf.aXu; // the pop-up browser
import bitwig.obf.AWA; // the preview player
import bitwig.obf.CH; // a browser result
import bitwig.obf.DC; // a browser filter
import bitwig.obf.DD; // a browser filter's state (DC's base)
import bitwig.obf.EE; // the shared library (collections, favourites, ...)
import bitwig.obf.EX; // a location in the library
import bitwig.obf.Fq; // the library's surroundings: its index folder
import bitwig.obf.GK; // a collection, such as the favourites
import bitwig.obf.YO; // the Quick Sources list
import bitwig.obf.Jp; // a browser session
import bitwig.obf.cCe; // the search field's suggestion policy
import bitwig.obf.cCk; // a browser (side or pop-up)
import bitwig.obf.cCl; // the browsers' base
import bitwig.obf.cDj; // a browser's result list
import bitwig.obf.cEz; // the pop-up browser
import bitwig.obf.cFV; // the side browser
import bitwig.obf.cFt; // a browser's search field widget
import bitwig.obf.dVz; // a splitter
import bitwig.obf.dWb; // a row or column of widgets
import bitwig.obf.dmQ; // a registered action
import bitwig.obf.dnF; // a padded widget
import bitwig.obf.dve; // a widget
import bitwig.obf.dyC; // a splitter's child
import bitwig.obf.ecF; // a suggestion
import bitwig.obf.qD; // a file kind
import bitwig.obf.qH; // a browser configuration
import bitwig.obf.sO; // a device-like result
import bitwig.obf.tz; // a list filter
import bitwig.obf.wz; // a browser session, as a result model provider
import com.bitwig.base.io.z2y; // a file, or a file in a package
import com.bitwig.flt.document.core.iface.pHd; // a document (a project)
import com.bitwig.flt.document.core.master.file_preview.hgq; // the cue player

import bml.api.Arg;
import bml.api.At;
import bml.api.Hook;
import bml.api.Return;
import bml.api.This;
import bml.browser.Feature;
import bml.browser.Scope;

/**
 * Where the framework hooks into Bitwig. Every hook contains its own failures and falls back to
 * Bitwig's behaviour.
 *
 * <p>Suggestions: Bitwig's policy method tries each kind in turn and returns the first match. The
 * hooks gate the calls each kind starts with, so a switched-off kind finds nothing and the next
 * kind is tried. The browser asking (side or pop-up) is noted by the policy's only caller.
 */
public final class BrowserHooks {
    /** The suggestion policy: (session, typed text) → the first suggestion, or null. */
    private static final String POLICY = "cfM(LJp;Ljava/lang/String;)LecF;";
    /** The policy's helper for one filter's values. */
    private static final String FILTER_VALUE = "cfM(Lwz;Ltz;Ljava/lang/String;[Ljava/lang/String;)LecF;";
    /** The side browser lays out its rows. */
    private static final String SIDE_LAYOUT =
            "MRY(Lcom/bitwig/flt/document/core/iface/pHd;LJp;Lcom/bitwig/flt/document_view_settings/hgq;)V";

    /** The browser asking for a suggestion: {@link Scope#SIDE}, {@link Scope#POPUP}, or null for another. */
    private static final ThreadLocal<Scope> ASKING = new ThreadLocal<>();

    private BrowserHooks() {
    }

    // ---------------------------------------------------------------------
    // Suggestions
    // ---------------------------------------------------------------------

    @Hook(target = cCk.class, method = "MRY(Ljava/lang/String;)LecF;", at = At.ENTRY, id = "note-asking-browser")
    public static void suggestionAsked(@This cCk browser) {
        ASKING.set(browser instanceof cFV ? Scope.SIDE : browser instanceof cEz ? Scope.POPUP : null);
    }

    /** Sources: collections whose names match. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = EE.class, call = "Cuu",
          id = "gate-collections")
    @SuppressWarnings("rawtypes")
    public static List collections(EE library) {
        List all = library.Cuu(); // the collections
        return on(Feature.SUGGEST_SOURCES, false) ? all : List.of();
    }

    /** Sources: the configuration's other sources whose names match. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = qH.class,
          call = "FzB()Ljava/util/stream/Stream;", id = "gate-sources")
    @SuppressWarnings("rawtypes")
    public static Stream sources(qH configuration) {
        Stream all = configuration.FzB(); // the configuration's sources
        if (on(Feature.SUGGEST_SOURCES, false)) return all;
        all.close();
        return Stream.empty();
    }

    /** Instrument kinds: tried only when the configuration offers presets. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = Set.class, call = "contains",
          occurrence = 1, id = "gate-instrument-kinds")
    @SuppressWarnings("rawtypes")
    public static boolean instrumentKinds(Set kinds, Object presets) {
        return kinds.contains(presets) && on(Feature.SUGGEST_INSTRUMENT_KINDS, true);
    }

    /** Categories in other sources: tried only when the configuration offers presets. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = Set.class, call = "contains",
          occurrence = 2, id = "gate-other-categories")
    @SuppressWarnings("rawtypes")
    public static boolean otherCategories(Set kinds, Object presets) {
        return kinds.contains(presets) && on(Feature.SUGGEST_OTHER_CATEGORIES, true);
    }

    /** Everything: tried only when the configuration may switch sources. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = qH.class, call = "IwV()Z",
          occurrence = 2, id = "gate-everything")
    public static boolean everything(qH configuration) {
        return configuration.IwV() && on(Feature.SUGGEST_EVERYTHING, false);
    }

    /** Filter values: the Drum Loop category. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = cCe.class, call = FILTER_VALUE,
          occurrence = 1, id = "gate-drum-loop")
    public static ecF drumLoop(wz session, tz filter, String text, String[] words) {
        return filterValue(session, filter, text, words);
    }

    /** Filter values: Category. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = cCe.class, call = FILTER_VALUE,
          occurrence = 2, id = "gate-category")
    public static ecF category(wz session, tz filter, String text, String[] words) {
        return filterValue(session, filter, text, words);
    }

    /** Filter values: Creator. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = cCe.class, call = FILTER_VALUE,
          occurrence = 3, id = "gate-creator")
    public static ecF creator(wz session, tz filter, String text, String[] words) {
        return filterValue(session, filter, text, words);
    }

    /** Filter values: Vendor. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = cCe.class, call = FILTER_VALUE,
          occurrence = 4, id = "gate-vendor")
    public static ecF vendor(wz session, tz filter, String text, String[] words) {
        return filterValue(session, filter, text, words);
    }

    /** Filter values: Tags. */
    @Hook(target = cCe.class, method = POLICY, at = At.REPLACE_CALL, callOwner = cCe.class, call = FILTER_VALUE,
          occurrence = 5, id = "gate-tags")
    public static ecF tags(wz session, tz filter, String text, String[] words) {
        return filterValue(session, filter, text, words);
    }

    private static ecF filterValue(wz session, tz filter, String text, String[] words) {
        return on(Feature.SUGGEST_FILTER_VALUES, true) ? cCe.cfM(session, filter, text, words) : null;
    }

    /**
     * True when {@code kind} is on for the browser asking; a kind that sets a filter also needs
     * filtering in the side browser. Unknown browsers and failures keep Bitwig's behaviour.
     */
    private static boolean on(Feature kind, boolean setsFilter) {
        try {
            Scope browser = ASKING.get();
            if (browser == null) return true;
            State state = State.get();
            if (!state.get(kind, browser)) return false;
            return !setsFilter || browser != Scope.SIDE || state.get(Feature.FILTERING, Scope.SIDE);
        } catch (Throwable t) {
            State.LOG.log("reading " + kind.id() + " failed", t);
            return true;
        }
    }

    // ---------------------------------------------------------------------
    // Drill-down arrows
    // ---------------------------------------------------------------------

    /** The result list building a row. */
    private static final ThreadLocal<cDj> ROW_LIST = new ThreadLocal<>();

    @Hook(target = cDj.class, method = "cfM(Lwt;LdWb;)V", at = At.ENTRY, id = "note-result-row")
    public static void resultRowStarts(@This cDj list) {
        ROW_LIST.set(list);
    }

    /**
     * A device or plug-in row adds its drill-down arrow ("show presets for", which sets the Device
     * filter): left out of the side browser's rows while filtering is off.
     */
    @Hook(target = cDj.class, method = "cfM(Lwt;LdWb;)V", at = At.REPLACE_CALL, callOwner = dWb.class,
          call = "HL(Ldve;)V", occurrence = 2, id = "gate-drill-down-arrow")
    public static void addDrillDownArrow(dWb row, dve arrow) {
        cDj list = ROW_LIST.get();
        ROW_LIST.remove();
        if (list != null && !drillDownAllowed(list.bB())) return;
        row.HL(arrow);
    }

    /** The drill-down arrow is clicked (a row built before filtering was turned off). */
    @Hook(target = cDj.class, method = "cfM(LsO;)V", at = At.REPLACE_CALL, callOwner = Jp.class,
          call = "cfM(LsO;)V", id = "gate-drill-down")
    public static void drillDown(Jp session, sO device) {
        if (drillDownAllowed(session)) session.cfM(device);
    }

    private static boolean drillDownAllowed(Jp session) {
        try {
            return !SideBrowsers.isSideSession(session) || State.get().get(Feature.FILTERING, Scope.SIDE);
        } catch (Throwable t) {
            State.LOG.log("checking the drill-down failed", t);
            return true;
        }
    }

    // ---------------------------------------------------------------------
    // Actions
    // ---------------------------------------------------------------------

    /** The browser running a Quick Sources shortcut. */
    private static final ThreadLocal<cCk> QUICK = new ThreadLocal<>();

    /**
     * Bitwig asks a browser whether one of its actions is available. After its own checks (each a
     * "no"), the browser asks its widget base, which always answers yes ({@code dve.cfM(dmQ)});
     * the framework answers in its place, so an action whose feature is off is unavailable in the
     * side browser.
     */
    @Hook(target = cCk.class, method = "cfM(LdmQ;)Z", at = At.REPLACE_CALL, callOwner = cCl.class,
          call = "cfM(LdmQ;)Z", id = "gate-browser-actions")
    public static boolean actionAvailable(cCl browser, dmQ action) {
        try {
            return !(browser instanceof cCk b) || Actions.allowed(b, action);
        } catch (Throwable t) {
            State.LOG.log("checking a browser action failed", t);
            return true;
        }
    }

    /** A Quick Sources shortcut (F1-F9) runs. */
    @Hook(target = cCk.class, method = "cfM(I)V", at = At.ENTRY, id = "note-quick-source")
    public static void quickSource(@This cCk browser) {
        QUICK.set(browser);
    }

    /** The Quick Sources list's size: none while the shortcuts are off, so the shortcut does nothing. */
    @Hook(target = cCk.class, method = "cfM(I)V", at = At.REPLACE_CALL, callOwner = YO.class, call = "tp2()I",
          id = "gate-quick-source")
    public static int quickSources(YO sources) {
        int count = sources.tp2(); // the number of Quick Sources
        return quickAllowed() ? count : 0;
    }

    /** A Quick Sources sub-source shortcut runs. */
    @Hook(target = cCk.class, method = "Hnt(I)V", at = At.ENTRY, id = "note-quick-sub-source")
    public static void quickSubSource(@This cCk browser) {
        QUICK.set(browser);
    }

    /** The sub-sources' count: none while the shortcuts are off. */
    @Hook(target = cCk.class, method = "Hnt(I)V", at = At.REPLACE_CALL, callOwner = ArrayList.class, call = "size()I",
          id = "gate-quick-sub-source")
    @SuppressWarnings("rawtypes")
    public static int quickSubSources(ArrayList subSources) {
        int count = subSources.size();
        return quickAllowed() ? count : 0;
    }

    private static boolean quickAllowed() {
        cCk browser = QUICK.get();
        QUICK.remove();
        try {
            return browser == null || Actions.quickSourcesAllowed(browser);
        } catch (Throwable t) {
            State.LOG.log("checking a Quick Sources shortcut failed", t);
            return true;
        }
    }

    // ---------------------------------------------------------------------
    // Side browser rows
    // ---------------------------------------------------------------------

    /** The first row: the Quick Sources toolbar. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = dWb.class, call = "HL(Ldve;)V",
          occurrence = 1, id = "note-quick-sources")
    public static void addToolbar(dWb column, dve toolbar) {
        column.HL(toolbar); // add the row
        try {
            SideBrowsers.toolbarAdded(toolbar);
        } catch (Throwable t) {
            State.LOG.log("noting the Quick Sources toolbar failed", t);
        }
    }

    /** The second row: the separator under the toolbar. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = dWb.class, call = "HL(Ldve;)V",
          occurrence = 2, id = "note-toolbar-separator")
    public static void addSeparator(dWb column, dve separator) {
        column.HL(separator); // add the row
        try {
            SideBrowsers.separatorAdded(separator);
        } catch (Throwable t) {
            State.LOG.log("noting the toolbar separator failed", t);
        }
    }

    /** The side browser adds its results column under the filter area: with a view's results slot, the view's widget. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = dVz.class, call = "MRY(LdyC;)V",
          id = "results-slot")
    public static void addResultsColumn(dVz splitter, dyC column) {
        splitter.MRY(Slots.results(column));
    }

    /**
     * The search field is padded for its row: with the All Sources button, the button and the field
     * side by side are; with a view's search-row slot, what the view returns, or an empty row, hidden.
     */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = dnF.class, call = "cfM(Ldve;IIII)LdnF;",
          id = "search-row")
    public static dnF padSearchRow(dve search, int left, int right, int top, int bottom) {
        dve row;
        try {
            row = Slots.searchRow(search);
        } catch (Throwable t) {
            State.LOG.log("placing the search row failed; the search field is shown alone", t);
            row = search;
        }
        if (row == null) { // the view placed the field itself: an empty row, hidden, so the layout closes the gap
            dnF empty = dnF.cfM(dWb.cfM(0, new dve[0]), left, right, top, bottom);
            empty.t_(false);
            return empty;
        }
        return dnF.cfM(row, SideBrowsers.isButtonRow(row) ? SideBrowsers.ROW_INSET : left, right, top, bottom);
    }

    /** The source header, built by the side browser's own method. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = cFV.class, call = "UNj(LJp;)Ldve;",
          id = "note-source-header")
    public static dve buildHeader(cFV browser, Jp session) {
        dve header = browser.UNj(session); // the source header
        try {
            SideBrowsers.headerBuilt(header);
        } catch (Throwable t) {
            State.LOG.log("noting the source header failed", t);
        }
        return header;
    }

    /** The filter area, built by the browsers' shared method. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = cFV.class, call = "IwV(LJp;)Ldve;",
          id = "note-filter-area")
    public static dve buildFilters(cFV browser, Jp session) {
        dve filters = browser.IwV(session); // the filter area
        try {
            SideBrowsers.filtersBuilt(filters);
        } catch (Throwable t) {
            State.LOG.log("noting the filter area failed", t);
        }
        return filters;
    }

    /** The details pane under the results, built by the side browser's own method: with a view's details slot, what the view returns. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = cFV.class, call = "DNo()Ldve;",
          id = "note-details-pane")
    public static dve addDetails(cFV browser) {
        dve details = browser.DNo(); // the details pane
        dve placed;
        try {
            placed = Slots.details(browser, details);
        } catch (Throwable t) {
            State.LOG.log("placing the details pane failed; it is placed as Bitwig's", t);
            placed = details;
        }
        try {
            SideBrowsers.detailsAdded(placed);
        } catch (Throwable t) {
            State.LOG.log("noting the details pane failed", t);
        }
        return placed;
    }

    /**
     * The side browser starts laying out its rows, before its first read of the session (the results
     * list, next): with a view's setup, the view sets up for this side browser.
     */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.ENTRY, id = "side-browser-starts")
    public static void sideBrowserStarts(@This cFV browser, @Arg(0) pHd document, @Arg(1) Jp session) {
        try {
            SideBrowsers.starts(browser);
        } catch (Throwable t) {
            State.LOG.log("noting a side browser failed", t);
        }
        try {
            Instances.starts(browser, document, session);
        } catch (Throwable t) {
            State.LOG.log("setting up a view for a side browser failed", t);
        }
    }

    /** The side browser is built. Bitwig's frame keeps no locals at this return, so the browser comes from the entry. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.BEFORE_RETURN, id = "side-browser-built")
    public static void sideBrowserBuilt() {
        Instances.built();
        try {
            SideBrowsers.built();
        } catch (Throwable t) {
            State.LOG.log("applying the switches to a side browser failed", t);
        }
    }

    // ---------------------------------------------------------------------
    // Search-field accessories (Accessories)
    // ---------------------------------------------------------------------

    /** A browser's shared setup, where it makes its search field. */
    private static final String BROWSER_SETUP = "cfM(Lcom/bitwig/flt/document/core/iface/pHd;LJp;)V";

    /** A browser (side or pop-up) starts its shared setup. */
    @Hook(target = cCk.class, method = BROWSER_SETUP, at = At.ENTRY, id = "note-browser-setup")
    public static void browserSetupStarts(@This cCk browser) {
        Accessories.setupStarts(browser);
    }

    /** The browser makes its search field: the field widget then sets its content with the browser noted. */
    @Hook(target = cCk.class, method = BROWSER_SETUP, at = At.REPLACE_CALL, callOwner = cFt.class,
          call = "cfM(Lwz;)LcFt;", id = "note-browser-search-field")
    public static cFt makeSearchField(wz session) {
        return Accessories.makeField(() -> cFt.cfM(session));
    }

    /** A search field widget sets Bitwig's text field as its content: for a browser's, with the accessories. */
    @Hook(target = cFt.class, method = "MRY(Lwz;)V", at = At.REPLACE_CALL, callOwner = cFt.class,
          call = "cfM(LdyC;)V", id = "search-field-accessories")
    public static void setSearchFieldContent(cFt field, dyC textField) {
        dyC content;
        try {
            content = Accessories.content(field, textField);
        } catch (Throwable t) {
            State.LOG.log("adding the search accessories failed; the search field is Bitwig's", t);
            content = textField;
        }
        field.cfM(content);
    }

    /** The pop-up browser places its search field in its row: then the widgets beside it. */
    @Hook(target = cEz.class, method = "cfM(Lcom/bitwig/flt/document/core/iface/pHd;LJp;LaXu;LJp;Ljava/lang/Runnable;Ljava/lang/Runnable;Z)V",
          at = At.REPLACE_CALL, callOwner = dWb.class, call = "cfM(Ldve;F)V", occurrence = 1, id = "popup-search-row")
    public static void placePopupSearch(dWb row, dve field, float share) {
        Accessories.placeInPopup(row, field, share);
    }

    /** The pop-up browser is disposed (it closed): its search accessories' dispose actions run. */
    @Hook(target = cEz.class, method = "iy_()V", at = At.ENTRY, id = "popup-browser-disposed")
    public static void popupBrowserDisposed(@This cEz browser) {
        try {
            Accessories.disposed(browser);
        } catch (Throwable t) {
            State.LOG.log("disposing the pop-up browser's search accessories failed", t);
        }
    }

    // ---------------------------------------------------------------------
    // A view's own content (Contents)
    // ---------------------------------------------------------------------

    /** The side browser sets its content, last in its build: with a content view, a stack with the view's widget. */
    @Hook(target = cFV.class, method = SIDE_LAYOUT, at = At.REPLACE_CALL, callOwner = cFV.class, call = "cfM(LdyC;)V",
          occurrence = 1, id = "view-content")
    public static void setContent(cFV browser, dyC content) {
        browser.cfM(Contents.content(browser, content));
    }

    /** A side browser is disposed (its window is rebuilt or closed): a view's panel in it too. */
    @Hook(target = cFV.class, method = "iy_()V", at = At.ENTRY, id = "side-browser-disposed")
    public static void sideBrowserDisposed(@This cFV browser) {
        try {
            Contents.disposed(browser);
            Slots.disposed(browser);
            Instances.disposed(browser);
            Accessories.disposed(browser);
        } catch (Throwable t) {
            State.LOG.log("disposing a view's content failed", t);
        }
    }

    /** A cue player finished loading a file (its only return): a view that asked for it hears. */
    @Hook(target = hgq.class, method = "cfM(Ljava/lang/String;ZLSbG;Z)V", at = At.BEFORE_RETURN, id = "preview-loaded")
    public static void previewLoaded(@This hgq player) {
        try {
            Contents.previewLoaded(player);
        } catch (Throwable t) {
            State.LOG.log("telling a view about a loaded preview failed", t);
        }
    }

    // ---------------------------------------------------------------------
    // Filter changes
    // ---------------------------------------------------------------------

    /** A filter gets or loses a value: a hidden filter area shows while any filter applies. */
    @Hook(target = DD.class, method = "FzB(Z)V", at = At.BEFORE_RETURN, id = "filter-value-changed")
    public static void filterValueChanged(@This DD filter) {
        filterChanged(filter);
    }

    /** A filter is offered or no longer offered for the current source (switching sources). */
    @Hook(target = DD.class, method = "hUR(Z)V", at = At.BEFORE_RETURN, id = "filter-offered-changed")
    public static void filterOfferedChanged(@This DD filter) {
        filterChanged(filter);
    }

    /**
     * A session builds its filter list: from then on the declared file kinds are allowed
     * ({@link Kinds#allowed}). The providers have declared (and the chosen view is active) before
     * any filter list is built, so a view's own hooks on the list, which a session builds while it
     * is restored, before any side browser, see the view as it is.
     */
    @Hook(target = Jp.class, method = "zpW", at = At.ENTRY, id = "note-filter-list-session")
    public static void filterListStarts() {
        try {
            State.get(); // the providers have declared
        } catch (Throwable t) {
            State.LOG.log("loading the browser providers failed", t);
        }
        Kinds.filtersListed();
    }

    /** The file kinds a configuration allows: Everything's with the file kinds mods declare ({@link Kinds}). */
    @Hook(target = qH.class, method = "MRY()Ljava/util/Set;", at = At.WRAP_RETURN, id = "kinds-allowed")
    @SuppressWarnings("rawtypes")
    public static Set kindsAllowed(@Return Set stock, @This qH configuration) {
        try {
            return Kinds.allowed(stock, configuration);
        } catch (Throwable t) {
            State.LOG.log("adding the declared file kinds failed", t);
            return stock;
        }
    }

    /** The file kind value whose icon is asked for ({@code CB.Ucl()}). */
    private static final ThreadLocal<bitwig.obf.CB> ICON_OF = new ThreadLocal<>();

    @Hook(target = bitwig.obf.CB.class, method = "Ucl", at = At.ENTRY, id = "note-kind-icon")
    public static void kindIconAsked(@This bitwig.obf.CB value) {
        ICON_OF.set(value);
    }

    /**
     * A file kind's small icon, by name (the file kind filter's values): a declared kind's own. The
     * value comes from the entry above: {@code CB.Ucl()}'s stack map drops {@code this} before its
     * final return, so a return hook can't take it.
     */
    @Hook(target = bitwig.obf.CB.class, method = "Ucl", at = At.WRAP_RETURN, id = "kind-icon-name")
    public static String kindIconName(@Return String icon) {
        bitwig.obf.CB value = ICON_OF.get();
        ICON_OF.remove();
        try {
            return value == null ? icon : Kinds.iconName(icon, value.E3());
        } catch (Throwable t) {
            return icon;
        }
    }

    /** Bitwig's source registry, as a stream: then the kinds of the file kinds mods add ({@link Kinds}). */
    @Hook(target = bitwig.obf.Vv.class, method = "MRY()Ljava/util/stream/Stream;", at = At.WRAP_RETURN, id = "registry-kinds")
    @SuppressWarnings("rawtypes")
    public static Stream registryWithKinds(@Return Stream registry) {
        try {
            return Kinds.withKinds(registry);
        } catch (Throwable t) {
            State.LOG.log("adding the kinds to the sources failed", t);
            return registry;
        }
    }

    /** The source name the registry is asked for (a saved session's source being restored). */
    private static final ThreadLocal<String> SOURCE_NAME = new ThreadLocal<>();

    @Hook(target = bitwig.obf.Vv.class, method = "cfM(Ljava/lang/String;)LVu;", at = At.ENTRY, id = "note-source-name")
    public static void sourceNameAsked(@bml.api.Arg(0) String name) {
        SOURCE_NAME.set(name);
    }

    /** Bitwig's lookup by name found nothing: one of the added kinds, if it has that name. */
    @Hook(target = bitwig.obf.Vv.class, method = "cfM(Ljava/lang/String;)LVu;", at = At.WRAP_RETURN, id = "registry-kind-by-name")
    public static bitwig.obf.Vu sourceNamed(@Return bitwig.obf.Vu found) {
        String name = SOURCE_NAME.get();
        SOURCE_NAME.remove();
        if (found != null) return found;
        try {
            return Kinds.named(name);
        } catch (Throwable t) {
            State.LOG.log("finding the kind " + name + " failed", t);
            return null;
        }
    }

    private static void filterChanged(DD filter) {
        if (!(filter instanceof DC dc)) return;
        try {
            SideBrowsers.filterChanged(dc);
        } catch (Throwable t) {
            State.LOG.log("updating the filter area failed", t);
        }
    }

    // ---------------------------------------------------------------------
    // Wavetable folders (WavetableLibrary) and widgets for one file kind (KindWidgets)
    // ---------------------------------------------------------------------

    /** A location makes its indexes: where their state goes. */
    @Hook(target = EX.class, method = "H_()V", at = At.REPLACE_CALL, callOwner = Fq.class, call = "hUR()Ljava/io/File;", id = "wavetable-index-state")
    public static File stateFolder() { return WavetableLibrary.indexFolder(Fq.hUR()); }

    /** A location makes an index: where it goes. */
    @Hook(target = EX.class, method = "cfM(LPi;)LMB;", at = At.REPLACE_CALL, callOwner = Fq.class, call = "hUR()Ljava/io/File;", id = "wavetable-index-file")
    public static File indexFolder() { return WavetableLibrary.indexFolder(Fq.hUR()); }

    /** The loaded file a session looks for in its results. */
    private static final ThreadLocal<z2y> LOADED = new ThreadLocal<>();
    private static final String RESULT_OF = "MRY(Lcom/bitwig/base/io/z2y;Lcom/bitwig/flt/library/metadata/master/iyP;)LCH;";

    @Hook(target = Jp.class, method = RESULT_OF, at = At.ENTRY, id = "note-loaded-file")
    public static void loadedFile(@Arg(0) z2y file) { LOADED.set(file); }

    @Hook(target = Jp.class, method = RESULT_OF, at = At.WRAP_RETURN, allReturns = true, id = "loaded-wavetable")
    public static CH loadedResult(@Return CH result, @This Jp session) {
        z2y file = LOADED.get();
        LOADED.remove();
        try {
            return file == null || !KindWidgets.shows(session, qD.iHb) ? result : WavetableLibrary.result(result, file);
        } catch (Throwable t) {
            State.LOG.log("finding the loaded wavetable failed", t);
            return result;
        }
    }

    /** The kinds of a file in a collection, which Bitwig takes from its type: in one of our folders a .wav is a wavetable too. */
    private static final ThreadLocal<z2y> COLLECTED = new ThreadLocal<>();
    private static final String KINDS_OF = "FzB(Lcom/bitwig/base/io/z2y;)Ljava/util/Set;";

    @Hook(target = GK.class, method = KINDS_OF, at = At.ENTRY, id = "note-collected-file")
    public static void collectedFile(@Arg(0) z2y file) { COLLECTED.set(file); }

    @Hook(target = GK.class, method = KINDS_OF, at = At.WRAP_RETURN, allReturns = true, id = "collected-wavetable")
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Set collectedKinds(@Return Set kinds) {
        z2y file = COLLECTED.get();
        COLLECTED.remove();
        try {
            if (file == null || !WavetableLibrary.lists(file.cfM())) return kinds;
            Set all = EnumSet.of(qD.iHb);
            all.addAll(kinds);
            return all;
        } catch (Throwable t) {
            State.LOG.log("a collected wavetable's kind failed", t);
            return kinds;
        }
    }

    /** A session's source or filters changed: the widgets shown for one kind only. */
    @Hook(target = Jp.class, method = "DxJ()V", at = At.BEFORE_RETURN, id = "session-kinds-changed")
    public static void sessionChanged(@This Jp session) {
        try {
            KindWidgets.changed(session);
        } catch (Throwable t) {
            State.LOG.log("showing the widgets for a file kind failed", t);
        }
    }

    // Our wavetables are .wav files, and Bitwig goes by a file's type when a result is selected: a .wav gets a sample's details
    // and goes to the preview player. These give a result of ours what a .wt gets. The same file in one of Bitwig's own
    // locations is another result, and stays a sample.

    private static final ThreadLocal<CH> SELECTED = new ThreadLocal<>();

    @Hook(target = Jp.class, method = "Hnt(LCH;)V", at = At.ENTRY, id = "note-selected-result")
    public static void selected(@This Jp session) { SELECTED.set(session.evx()); }   // evx(): the selected result

    /** The selected file's details are asked for. */
    @Hook(target = Jp.class, method = "Hnt(LCH;)V", at = At.REPLACE_CALL, callOwner = Fq.class,
          call = "cfM(Lcom/bitwig/base/io/z2y;Lcom/bitwig/flt/document/file/OCK;)V", id = "wavetable-details")
    public static void readDetails(z2y file, OCK asker) {
        CH result = SELECTED.get();
        SELECTED.remove();
        if (WavetableLibrary.isOurs(result)) WavetableLibrary.readDetails(file, asker);
        else Fq.cfM(file, asker);
    }

    /** Whether the preview player is being given a wavetable of ours. */
    private static final ThreadLocal<Boolean> WAVETABLE = new ThreadLocal<>();
    private static final String SHOW_IN_POPUP = "cfM(Ljava/lang/String;Z)V", SHOW_IN_DETAILS = "cfM(Lcom/bitwig/base/io/z2y;Z)V";

    @Hook(target = aXu.class, method = SHOW_IN_POPUP, at = At.ENTRY, id = "note-popup-selection")
    public static void popupSelection(@This aXu popup) { noteWavetable(popup.UNj()); }   // UNj(): its session

    @Hook(target = aXu.class, method = SHOW_IN_POPUP, at = At.REPLACE_CALL, callOwner = AWA.class, call = "MRY(Ljava/lang/String;)V",
          occurrence = 1, id = "popup-player-first")
    public static void playerFirst(AWA player, String path) { player.MRY(playerPath(path)); }

    @Hook(target = aXu.class, method = SHOW_IN_POPUP, at = At.REPLACE_CALL, callOwner = AWA.class, call = "MRY(Ljava/lang/String;)V",
          occurrence = 2, id = "popup-player")
    public static void player(AWA player, String path) { player.MRY(playerPath(path)); }

    @Hook(target = cDd.class, method = SHOW_IN_DETAILS, at = At.ENTRY, id = "note-details-selection")
    public static void detailsSelection(@This cDd details) { noteWavetable(details.MYI()); }   // MYI(): its session

    @Hook(target = cDd.class, method = SHOW_IN_DETAILS, at = At.REPLACE_CALL, callOwner = AWA.class, call = "cfM(Ljava/lang/String;Z)V",
          id = "details-player")
    public static void detailsPlayer(AWA player, String path, boolean play) { player.cfM(playerPath(path), play); }

    private static void noteWavetable(Object session) {
        WAVETABLE.remove();
        if (session instanceof Jp browser && WavetableLibrary.isOurs(browser.evx())) WAVETABLE.set(true);
    }

    /** The player goes by the path's ending alone: given a .wt it stops what it plays, loads nothing and hides. */
    private static String playerPath(String path) {
        boolean wavetable = WAVETABLE.get() != null && !path.isEmpty();
        WAVETABLE.remove();
        return wavetable ? path + ".wt" : path;
    }

    /** A sample's row has a play button. */
    private static final ThreadLocal<wt> ROW = new ThreadLocal<>();

    @Hook(target = cDj.class, method = "cfM(Lwt;)Ldve;", at = At.ENTRY, id = "note-row-with-player")
    public static void rowWithPlayer(@Arg(0) wt row) { ROW.set(row); }

    @Hook(target = cDj.class, method = "cfM(Lwt;)Ldve;", at = At.REPLACE_CALL, callOwner = cBP.class, call = "cfM(LSbG;)Z", id = "row-play-button")
    public static boolean rowPlays(SbG type) {
        wt row = ROW.get();
        ROW.remove();
        return cBP.cfM(type) && !(row instanceof CH result && WavetableLibrary.isOurs(result));
    }
}
