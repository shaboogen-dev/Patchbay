/*
 * Framework: Shell's Shell-control kit: the layout schema, its validation, parameter references,
 * hints from a parameter sheet, and the JSON writer. No DOM here, so Node can run it too
 * (test/roundtrip.js).
 *
 * The validation follows the framework's own reader (Layouts.read, ValueMap.parse and the
 * parameter resolver): what it refuses is an error (Bitwig's own page is shown instead), what it
 * ignores or leaves out is a warning.
 */
(function (root) {
  "use strict";

  const KINDS = ["knob", "dropdown", "options", "toggle", "value", "number", "slider", "meter", "text", "row", "envelope", "spacer", "canvas", "box", "line", "page", "button", "view"]; // Layouts.KINDS
  const ENVELOPE_KEYS = ["delay", "attack", "hold", "decay", "sustain", "release"]; // Layouts.ENVELOPE_KEYS, in drawing order
  const ENVELOPE_SCALES = ["linear", "log"];
  const MODE_TARGETS = ["stripe", "knob_arc", "header", "divider", "background_tint", "envelope", "toolbar"]; // Layouts.MODE_TARGETS
  const STRIPE_HEIGHT = 2; // Layouts.Stripe.DEFAULT_HEIGHT
  const TOOLBAR_PARTS = ["pages", "sidechain", "outputs", "search", "position", "style", "size", "gap",
    "list", "order", "align", "background", "divider", "page_pieces"]; // Layouts.TOOLBAR_PARTS
  const RIGHT_ONLY = ["style", "size", "gap", "list", "order", "align", "background", "divider"]; // Layouts.RIGHT_ONLY
  const BAR_ORDER = ["layout", "list", "programs", "sidechain", "outputs", "spacer", "container"]; // Layouts.Toolbar.ORDER
  const BAR_ENTRIES = ["layout", "list", "programs", "sidechain", "outputs", "container", "spacer", "pages", "page_pieces"]; // ORDER_ENTRIES ("pages": layout, programs)
  const PAGE_PIECES = ["previous", "next", "tabs", "menu"]; // Layouts.Toolbar.PAGE_PIECES: the layout's page buttons in the toolbar
  const PAGE_CHOOSERS = ["tabs", "dropdown", "none"];
  const BAR_TINT = 0.25; // the mode colour mixed into the bar's background (mode target "toolbar")
  const MODE_MIX = { background_tint: 0.12, toolbar: 0.25 }; // mode_colors.mix defaults; every other target 1

  /** Layouts.order(): "pages" stands for "layout", "programs". */
  const expandOrder = (list) => list.flatMap((e) => (e === "pages" ? ["layout", "programs"] : [e]));
  const TOOLBAR_PIECES = ["pages", "sidechain", "outputs", "search"]; // the pieces a layout can leave out
  const BAR_SIZE = 21, BAR_GAP = 2; // Layouts.Toolbar.SIZE, GAP: the right-hand bar's buttons and spacing
  const BAR_BACKGROUND = "Device Header"; // Layouts.BAR_BACKGROUND: the bar's fill without its own (the unselected device title bar)
  // Bitwig's dropdown styles (framework README; a theme sheet's dropdown_styles replaces them)
  const DROPDOWN_STYLES = ["Default", "Borderless", "Borderless (accent)", "Plain", "Stepper", "Underline", "Flat"];
  // Bitwig's button group chooser styles (an option list's style; the theme's), and the space each puts between its
  // buttons (eeJ: the style's spacing; -1 when it sets none, neighbours sharing a border)
  const OPTION_STYLES = ["Default Button Group Chooser", "Borderless Big", "Borderless Subtle", "Icon Only", "Rounded flat", "Wide Underline",
    "Solid when selected", "Narrow Button Group Chooser", "Display Button Group Chooser", "Inside Display Button Group Chooser", "View Button Group Chooser",
    "Rubber Button Group Chooser", "Slider Button Group Chooser Style", "Toolbar Button Group Chooser Style", "Timeline Toolbar Button Group Chooser Style"];
  const OPTION_SPACING = { "borderless big": 3, "borderless subtle": 0, "icon only": 2, "rounded flat": 5, "wide underline": 8 };
  const OPTION_WIDTH = 40; // Panels.OPTION_WIDTH: a button's width when the list has no width

  /**
   * Which toolbar pieces stay (Layouts.layout): {row, pages, sidechain, outputs, search}. The container
   * button (the arrow) always stays: in the row, or on the title line without one.
   */
  function toolbarParts(L) {
    const t = isObj(L) ? L.toolbar : undefined;
    if (t === false) return { row: false, right: false, pages: false, sidechain: false, outputs: false, search: false, parameters: false, programs: false };
    const o = isObj(t) ? t : {};
    const right = typeof o.position === "string" && o.position.trim().toLowerCase() === "right";
    const r = {
      row: true, right, pages: o.pages !== false, sidechain: o.sidechain !== false, outputs: o.outputs !== false,
      search: !right && o.search !== false && !(isObj(L) && L.search === false),
      // the right-hand bar: its buttons' style and size, the gap between them and beside the shell
      style: right ? (typeof o.style === "string" ? o.style.trim() : "Borderless") : "",
      size: right ? (isNum(o.size) ? Math.round(o.size) : BAR_SIZE) : 0,
      gap: right ? (isNum(o.gap) ? Math.round(o.gap) : BAR_GAP) : 0,
      list: right && o.list === true,
      order: right && Array.isArray(o.order) ? expandOrder(o.order.filter(textLike).map((e) => String(e).trim().toLowerCase())) : BAR_ORDER.slice(),
      align: right && typeof o.align === "string" ? (o.align.trim().toLowerCase() === "centre" ? "center" : o.align.trim().toLowerCase()) : "top",
      background: right ? (typeof o.background === "string" && o.background.trim()) || BAR_BACKGROUND : "", // none or empty: Bitwig's device title bar
      divider: right && o.divider === true,
      // the layout's page pieces, in order (valid ones): shown only while the layout has two pages or more
      pagePieces: Array.isArray(o.page_pieces) ? [...new Set(o.page_pieces.filter(textLike).map((e) => String(e).trim().toLowerCase()).filter((e) => PAGE_PIECES.includes(e) && !(right && e === "menu")))] : [],
    };
    // PanelHooks.bar: an order without page_pieces gets them after the Layout button
    if (right && r.pagePieces.length && !r.order.includes("page_pieces")) r.order.splice(r.order.indexOf("layout") + 1, 0, "page_pieces");
    // Layouts.Toolbar.barWidth: the buttons' size, the gap before the bar and, with a divider, the line and its gap
    r.barWidth = right ? r.size + r.gap + (r.divider ? 1 + r.gap : 0) : 0;
    if (right) { // PanelHooks.bar: a button shows when it's on and in the order
      const inOrder = (k) => r.order.includes(k);
      r.showPrograms = r.pages && inOrder("programs");
      r.showSidechain = r.sidechain && inOrder("sidechain");
      r.showOutputs = r.outputs && inOrder("outputs");
      r.showList = r.list && inOrder("list");
      // the Layout button: in the order, or put first when another page or the list can show (the way back)
      r.forcedLayout = !inOrder("layout") && (r.list || r.showPrograms || r.showSidechain || r.showOutputs);
      r.showLayout = inOrder("layout") || r.forcedLayout;
      r.modes = r.list; // with the list: Layout, List, Programs, sidechain, outputs act as radio buttons
    }
    // the Parameters tab stays while sidechain or outputs stays (their pages switch back through it); only
    // the Programs tab goes with pages: false
    r.programs = r.pages;
    r.parameters = r.pages || r.sidechain || r.outputs;
    return r;
  }
  const KNOB_SIZES = ["tiny", "small", "normal", "large", "huge"];
  const REFRESH = ["none", "settle"];
  const TYPING = ["plugin", "mapping", "normalised"];
  const PRESSES = ["flip", "momentary"];
  const BUTTON_REFUSED = ["choices", "values", "typing", "value_format", "refresh", "size", "knob_style", "value_font", "value_color"]; // Layouts.press() // a parameter button: each press switches 0 and 1 (left out), or 1 while held
  const FORMATS = ["VST2", "VST3", "CLAP"];
  const METER_SOURCES = ["output", "input"]; // Panels.meter(): the device's output, the level going into it
  const METER_STYLES = ["bar", "level"]; // Panels.meter(): Bitwig's own ("needle", of earlier versions, is drawn as the bar)
  const NUMBER_LOOKS = ["white", "normal", "display"], TEXT_ALIGNS = ["left", "center", "right"], DIRECTIONS = ["horizontal", "vertical"], BAR_EDGES = ["bottom", "top", "left"]; // Layouts.Field
  const KNOB_STYLES = ["default", "Lighter", "Lightest", "Darkest", "Direct Monitoring"];
  const FONTS = ["Default", "Small", "Tiny", "Bold", "Bold Smaller", "Italic", "Italic Smaller", "Light Large",
    "Section Header", "Uppercase header", "Title", "Title large", "Number display", "Menu", "Tree", "Console",
    "Alert Regular", "Alert Medium", "Alert Bold"];
  const COLOURS = ["Grey 1", "Grey 2", "Grey 3", "Grey 4", "Grey 5", "Grey 6", "Panel body", "Panel Orange"];
  const BUTTON_STYLES = ["Borderless", "Borderless Bold", "Brighter Tag Pill"];

  // Keys per level, in the order the designer writes new keys (existing keys keep their place).
  const LAYOUT_KEYS = ["name", "match", "width", "padding", "gap", "dividers", "background", "title", "toolbar", "search",
    "page_chooser", "page_wrap", "min_resolved", "refresh", "typing", "title_font", "title_color", "header_font", "header_color",
    "label_font", "label_color", "value_font", "value_color", "header_height", "label_height", "value_height",
    "footer_gap", "fill_height", "stripe", "mode_colors", "columns", "pages", "footer"];
  const PAGE_KEYS = ["name", "columns", "footer"];
  const FILE_KEYS = ["name", "layouts"]; // a file with several layouts: the shell's name, then its layouts
  const COLUMN_KEYS = ["header", "header_font", "header_color", "width", "padding", "gap", "align", "valign", "divider", "background", "visible_if", "enabled_if", "items"];
  const ITEM_KEYS = KINDS.concat(["x", "y", "size", "label", "font", "color", "value_font", "value_color", "value_format",
    "knob_style", "style", "press", "choices", "values", "refresh", "typing", "width", "height", "gap", "background", "align",
    "valign", "align_knobs", "padding", "scale", "points", "fill_color", "display_color", "frame", "frame_width", "radius", "sections", "section", "alternatives", "snap", "visible_if", "enabled_if",
    "look", "bar", "bar_edge", "text_align", "direction", "roles"]);
  const VALUES_KEYS = ["min", "max", "unit", "curve", "points", "steps", "normalised"];
  // value_format as an object: the plug-in's text with a prefix and suffix ("text": "plugin"), a range (with a curve,
  // or points in its place) or a map
  const FORMAT_KEYS = ["text", "prefix", "range", "points", "curve", "decimals", "unit", "suffix", "map"];

  // Which item keys mean something for which kind (others are read but have no effect: a warning).
  const KIND_KEYS = {
    knob: ["label", "font", "color", "value_font", "value_color", "value_format", "size", "knob_style", "values", "refresh", "typing", "alternatives", "snap", "choices"],
    dropdown: ["label", "font", "color", "choices", "style", "alternatives"],
    options: ["label", "font", "color", "choices", "style", "direction", "alternatives"], // Bitwig's button group chooser
    toggle: ["label", "font", "color", "style", "alternatives"],
    value: ["label", "font", "color", "value_font", "value_color", "value_format", "refresh", "alternatives"],
    number: ["label", "font", "color", "value_font", "value_color", "value_format", "values", "typing", "choices", "snap", "alternatives", "look", "bar", "bar_edge", "text_align"],
    slider: ["direction", "alternatives", "label", "font", "color", "value_font", "value_color", "value_format", "snap"], // all but direction and alternatives: a vertical fader's
    meter: ["style"],
    text: ["font", "color"],
    row: ["gap", "valign", "align_knobs"],
    envelope: ["scale", "points", "color", "fill_color", "display_color"],
    spacer: [],
    canvas: ["sections"],
    box: ["frame", "frame_width", "radius"],
    line: ["color"],
    page: ["label", "font", "color", "style"],
    view: ["roles"], // a custom view: its roles, each assigned to a parameter or to none
    button: ["label", "style", "press", "alternatives"], // Bitwig's push button: no label font or colour (as Layouts reads it)
  };
  const REF_KINDS = ["knob", "dropdown", "options", "toggle", "value", "number", "slider", "button"]; // Panels.controls(): their key names a parameter
  const COMMON_ITEM_KEYS = ["width", "height", "background", "align", "valign", "visible_if", "enabled_if"]; // every item but a spacer

  // ---------- small helpers ----------

  const isObj = (v) => v !== null && typeof v === "object" && !Array.isArray(v);
  const isNum = (v) => typeof v === "number" && isFinite(v);
  const has = (o, k) => isObj(o) && Object.prototype.hasOwnProperty.call(o, k);

  /** The kind key of an item, or null. */
  function kindOf(item) {
    if (!isObj(item)) return null;
    for (const k of KINDS) if (has(item, k)) return k;
    return null;
  }

  /** Sets o[key] = value, keeping existing keys in place and putting a new key where `order` says. */
  function setKey(o, key, value, order) {
    if (value === undefined) {
      delete o[key];
      return o;
    }
    if (has(o, key) || !order) {
      o[key] = value;
      return o;
    }
    const at = order.indexOf(key);
    const keys = Object.keys(o);
    let before = -1;
    if (at >= 0) {
      for (let i = 0; i < keys.length; i++) {
        const j = order.indexOf(keys[i]);
        if (j > at) { before = i; break; }
      }
    }
    if (before < 0) {
      o[key] = value;
      return o;
    }
    const tail = keys.slice(before).map((k) => [k, o[k]]);
    for (const [k] of tail) delete o[k];
    o[key] = value;
    for (const [k, v] of tail) o[k] = v;
    return o;
  }

  /** The key order a node's new keys follow, from its level. */
  function orderFor(level) {
    return { file: FILE_KEYS, layout: LAYOUT_KEYS, page: PAGE_KEYS, column: COLUMN_KEYS, item: ITEM_KEYS, values: VALUES_KEYS, format: FORMAT_KEYS, envelope: ENVELOPE_KEYS, rule: ALT_KEYS }[level] || null;
  }

  // ---------- validation ----------

  /**
   * Checks a layout file (one layout, or {"layouts": [...]}) as the framework reads it.
   * Returns [{level: "error"|"warning"|"info", path: [...], message}]; paths are into the file's JSON.
   * `sheet` (optional) is a parameter sheet: references are then resolved against it.
   */
  function validate(file, sheet) {
    const out = [];
    const err = (path, message) => out.push({ level: "error", path, message });
    const warn = (path, message) => out.push({ level: "warning", path, message });
    if (!isObj(file)) {
      err([], "the file must be an object");
      return out;
    }
    if (has(file, "layouts")) {
      if (!Array.isArray(file.layouts)) err(["layouts"], "layouts must be a list");
      else file.layouts.forEach((l, i) => validateLayout(l, ["layouts", i], sheet, err, warn));
      for (const k of Object.keys(file)) if (k !== "layouts" && k !== "name") warn([k], `"${k}" beside "layouts" is ignored`);
      typeChecks(err).str(file.name, ["name"], "name");
    } else {
      validateLayout(file, [], sheet, err, warn);
    }
    return out;
  }

  function validateLayout(o, p, sheet, err, warn) {
    if (!isObj(o)) return err(p, "a layout must be an object");
    const T = typeChecks(err);
    unknownKeys(o, LAYOUT_KEYS, p, warn, "layout");
    if (!p.length) T.str(o.name, ["name"], "name"); // the shell's name (the Shells page lists it): on the file
    else if (has(o, "name")) warn(p.concat("name"), "a layout's name is ignored in a file with several layouts: name the file (beside \"layouts\")");
    if (!isObj(o.match)) err(p.concat("match"), "match must be an object with a name");
    else {
      unknownKeys(o.match, ["name", "vendor", "format", "id"], p.concat("match"), warn, "match");
      if (T.str(o.match.name, p.concat("match", "name"), "match.name", true) && String(o.match.name).trim() === "")
        err(p.concat("match", "name"), "match.name is empty");
      T.str(o.match.vendor, p.concat("match", "vendor"), "match.vendor");
      T.str(o.match.id, p.concat("match", "id"), "match.id");
      if (T.str(o.match.format, p.concat("match", "format"), "match.format") && o.match.format !== undefined &&
        String(o.match.format).trim() !== "" && !FORMATS.includes(String(o.match.format).trim().toUpperCase()))
        warn(p.concat("match", "format"), `match.format "${o.match.format}" matches no plug-in format (VST2, VST3, CLAP)`);
      if (sheet && sheet.plugin && typeof o.match.name === "string" && !matchesPlugin(o.match, sheet.plugin))
        warn(p.concat("match"), `match doesn't match the loaded sheet's plug-in (${sheet.plugin.vendor} / ${sheet.plugin.name} / ${sheet.plugin.format})`);
    }
    if (o.width !== undefined) T.num(o.width, p.concat("width"), "width");
    if (has(o, "pages")) {
      if (has(o, "columns")) {
        err(p, "a layout has either columns or pages, not both");
        validateColumns(o.columns, p.concat("columns"), T, err, warn);
      }
      if (has(o, "footer")) err(p.concat("footer"), "with pages, each page has its own footer");
      if (!Array.isArray(o.pages)) err(p.concat("pages"), "pages must be a list");
      else {
        if (o.pages.length === 0) err(p.concat("pages"), "no pages");
        o.pages.forEach((pg, i) => {
          const pp = p.concat("pages", i);
          if (!isObj(pg)) return err(pp, "a page must be an object");
          unknownKeys(pg, PAGE_KEYS, pp, warn, "page");
          T.str(pg.name, pp.concat("name"), "page name", true);
          validateColumns(pg.columns, pp.concat("columns"), T, err, warn);
          if (pg.footer !== undefined) validateItems(pg.footer, pp.concat("footer"), T, err, warn);
        });
      }
    } else {
      validateColumns(o.columns, p.concat("columns"), T, err, warn);
      if (o.footer !== undefined) validateItems(o.footer, p.concat("footer"), T, err, warn);
    }
    if (o.page_chooser !== undefined && T.str(o.page_chooser, p.concat("page_chooser"), "page_chooser")) {
      const c = String(o.page_chooser).trim().toLowerCase();
      if (c !== "" && !PAGE_CHOOSERS.includes(c)) err(p.concat("page_chooser"), "page_chooser must be tabs, dropdown or none");
    }
    if (o.page_wrap !== undefined) T.bool(o.page_wrap, p.concat("page_wrap"), "page_wrap"); // PageButtons.step: past the last page to the first, and back
    // Layouts.pageButtons: a page number must be one of the layout's pages
    const pageCount = Array.isArray(o.pages) ? o.pages.length : 1;
    for (const b of pageButtons(o)) {
      const a = pageAction(b.item.page);
      if (isNum(a) && a > pageCount) err(p.concat(b.path, "page"), `a page button goes to page ${a}, but the layout has ${pageCount} ${pageCount === 1 ? "page" : "pages"}`);
    }
    for (const k of ["title_font", "title_color", "header_font", "header_color", "label_font", "label_color", "value_font", "value_color", "background"])
      T.str(o[k], p.concat(k), k);
    if (o.min_resolved !== undefined && T.num(o.min_resolved, p.concat("min_resolved"), "min_resolved")) {
      const m = Math.round(o.min_resolved);
      if (m < 1 || m > 100) err(p.concat("min_resolved"), "min_resolved must be 1 to 100 (percent)");
    }
    for (const k of ["header_height", "label_height", "value_height", "footer_gap"]) T.size(o[k], p.concat(k), k);
    T.padding(o.padding, p.concat("padding"), "padding");
    for (const k of ["dividers", "title", "search", "fill_height"]) T.bool(o[k], p.concat(k), k);
    // a column's valign places its content in the spare height of fill_height
    const colsOf = (pg) => (isObj(pg) && Array.isArray(pg.columns) ? pg.columns : []);
    if (o.fill_height !== true) (Array.isArray(o.pages) ? o.pages.flatMap(colsOf) : colsOf(o)).forEach((c, i) => {
      if (isObj(c) && c.valign !== undefined && !(Array.isArray(c.items) && c.items.some((it) => kindOf(it) === "spacer"))) warn(p.concat(Array.isArray(o.pages) ? [] : ["columns", i], "valign"), 'a column\'s valign works with the layout\'s "fill_height": true');
    });
    // Layouts.layout(): toolbar true, false, or {pages, sidechain, outputs, search}
    if (o.toolbar !== undefined && o.toolbar !== null && typeof o.toolbar !== "boolean") {
      if (!isObj(o.toolbar)) err(p.concat("toolbar"), "toolbar must be an object");
      else {
        const t = o.toolbar;
        for (const [k, v] of Object.entries(t)) {
          if (!TOOLBAR_PARTS.includes(k)) err(p.concat("toolbar", k), `toolbar: unknown key '${k}' (${TOOLBAR_PARTS.join(", ")})`);
          else if (TOOLBAR_PIECES.includes(k)) T.bool(v, p.concat("toolbar", k), "toolbar." + k);
        }
        if (t.page_pieces !== undefined && t.page_pieces !== null) { // Layouts.pagePieces
          const pr = typeof t.position === "string" && t.position.trim().toLowerCase() === "right", seen = [];
          if (!Array.isArray(t.page_pieces)) err(p.concat("toolbar", "page_pieces"), "toolbar.page_pieces must be a list");
          else for (const e of t.page_pieces) {
            const v = textLike(e) ? String(e).trim().toLowerCase() : null;
            if (v === null || !PAGE_PIECES.includes(v)) err(p.concat("toolbar", "page_pieces"), `toolbar.page_pieces: '${e}' is not one of [${PAGE_PIECES.join(", ")}]`);
            else if (seen.includes(v)) err(p.concat("toolbar", "page_pieces"), `toolbar.page_pieces: '${v}' twice`);
            else if (pr && v === "menu") err(p.concat("toolbar", "page_pieces"), 'toolbar.page_pieces: no menu with "position": "right" (it is for the top row)');
            if (v !== null) seen.push(v);
          }
          if (Array.isArray(t.page_pieces) && t.page_pieces.length && !Array.isArray(o.pages)) warn(p.concat("toolbar", "page_pieces"), "the page buttons show only in a layout of two pages or more");
        }
        // a lone ◂ or ▸ turns one way only: useful only when the pages wrap around
        const steps = Array.isArray(t.page_pieces) ? ["previous", "next"].filter((k) => t.page_pieces.some((e) => String(e).trim().toLowerCase() === k)) : [];
        if (steps.length === 1 && o.page_wrap !== true)
          warn(p.concat("toolbar", "page_pieces"), `${steps[0] === "next" ? "▸ next page" : "◂ previous page"} alone turns the pages one way and stops at the ${steps[0] === "next" ? "last" : "first"}: tick both, or turn on Pages › wrap around`);
        if (Array.isArray(t.order) && t.order.some((e) => String(e).trim().toLowerCase() === "page_pieces") && !(Array.isArray(t.page_pieces) && t.page_pieces.length))
          warn(p.concat("toolbar", "order"), "page buttons are in the bar's order, but none is ticked: tick ◂ previous page and ▸ next page under Toolbar › page buttons");
        T.choice(t.position, p.concat("toolbar", "position"), "toolbar.position", ["top", "right"]);
        const right = typeof t.position === "string" && t.position.trim().toLowerCase() === "right";
        if (!right) for (const k of RIGHT_ONLY) if (has(t, k)) err(p.concat("toolbar", k), `toolbar: ${k} is for "position": "right"`);
        if (right) {
          T.bool(t.list, p.concat("toolbar", "list"), "toolbar.list");
          T.bool(t.divider, p.concat("toolbar", "divider"), "toolbar.divider");
          T.str(t.background, p.concat("toolbar", "background"), "toolbar.background");
          // Layouts.order(): entries from the top, each once but spacer
          let order = BAR_ORDER;
          if (t.order !== undefined && t.order !== null) {
            if (!Array.isArray(t.order)) err(p.concat("toolbar", "order"), "toolbar.order must be a list");
            else {
              order = [];
              for (const e of t.order) {
                if (!textLike(e)) { err(p.concat("toolbar", "order"), "toolbar.order must be text"); continue; }
                const v = String(e).trim().toLowerCase();
                if (!BAR_ENTRIES.includes(v)) { err(p.concat("toolbar", "order"), `toolbar.order: '${v}' is not one of [${BAR_ENTRIES.join(", ")}]`); continue; }
                for (const one of expandOrder([v])) {
                  if (one !== "spacer" && order.includes(one)) err(p.concat("toolbar", "order"), `toolbar.order: '${one}' twice`);
                  order.push(one);
                }
              }
              if (!order.includes("container")) warn(p.concat("toolbar", "order"), "toolbar.order leaves out the container button: it goes at the end (it is always shown)");
              if (order.includes("list") && t.list !== true) warn(p.concat("toolbar", "order"), `"list" in the order shows only with "list": true`);
              const tp = toolbarParts(o);
              if (tp.forcedLayout) warn(p.concat("toolbar", "order"), "toolbar.order leaves out the Layout button while other pages or the list can show: it goes first");
            }
          }
          // Layouts.align(): top, center or bottom, for an order without a spacer
          if (t.align !== undefined && t.align !== null) {
            if (!textLike(t.align)) err(p.concat("toolbar", "align"), "toolbar.align must be text");
            else {
              const a = String(t.align).trim().toLowerCase();
              if (!["top", "center", "centre", "bottom"].includes(a)) err(p.concat("toolbar", "align"), "toolbar.align must be top, center or bottom");
              else if (order.includes("spacer")) err(p.concat("toolbar", "align"), "toolbar.align: the order has a spacer (the default order has one); give an order without spacers to align the buttons");
            }
          }
        }
        if (right && (t.search === true || o.search === true))
          err(p.concat("toolbar", "search"), 'toolbar: no search field with "position": "right" (leave search out)');
        if (t.size !== undefined) {
          if (!isNum(t.size)) err(p.concat("toolbar", "size"), "toolbar.size must be a number");
          else if (Math.round(t.size) < 12 || Math.round(t.size) > 60) err(p.concat("toolbar", "size"), "toolbar.size must be 12 to 60");
        }
        if (t.gap !== undefined) {
          if (!isNum(t.gap)) err(p.concat("toolbar", "gap"), "toolbar.gap must be a number");
          else if (Math.round(t.gap) < 0 || Math.round(t.gap) > 20) err(p.concat("toolbar", "gap"), "toolbar.gap must be 0 to 20");
        }
        T.str(t.style, p.concat("toolbar", "style"), "toolbar.style");
      }
    }
    T.gap(o.gap, p.concat("gap"), "gap");
    T.choice(o.refresh, p.concat("refresh"), "refresh", REFRESH);
    T.choice(o.typing, p.concat("typing"), "typing", TYPING);
    validateStripe(o.stripe, p.concat("stripe"), T, err);
    if (o.mode_colors !== undefined && o.mode_colors !== null) validateModes(o, p.concat("mode_colors"), T, err, warn);
    // references are checked only against the sheet of the plug-in the layout matches
    const forSheet = sheet && isObj(o.match) && typeof o.match.name === "string" && (!sheet.plugin || matchesPlugin(o.match, sheet.plugin));
    if (forSheet) checkReferences(o, p, sheet, err, warn);
    if (forSheet && isObj(o.mode_colors)) checkModes(o, p.concat("mode_colors"), sheet, err, warn);
    // Panels.typedValues(): a knob whose typing is "mapping" (its own, else the layout's) needs values
    walkItems(o, p, (item, path) => {
      if (kindOf(item) !== "knob") return;
      const typing = String(item.typing || o.typing || (item.values !== undefined ? "mapping" : "plugin")).trim().toLowerCase();
      if (typing === "mapping" && item.values === undefined)
        err(path, `"typing": "mapping"${item.typing ? "" : " (the layout's)"} needs "values" on this knob`);
    });
    // Panels.font(): a size above 200 is ignored
    const fontSize = (v, q) => {
      if (typeof v !== "string") return;
      const m = /\s(\d+(?:\.\d+)?)$/.exec(v.trim());
      if (m && parseFloat(m[1]) > 200) warn(q, `font size ${m[1]} too large: the font's own size is used`);
    };
    for (const k of ["title_font", "header_font", "label_font", "value_font"]) fontSize(o[k], p.concat(k));
    walkItems(o, p, (item, path) => { fontSize(item.font, path.concat("font")); fontSize(item.value_font, path.concat("value_font")); });
  }

  /** Layouts.stripe(): true, false or absent, or {color, height} (height 1 to 20). */
  function validateStripe(v, p, T, err) {
    if (v === undefined || v === null || typeof v === "boolean") return;
    if (!isObj(v)) return err(p, "stripe must be an object");
    for (const k of Object.keys(v)) if (k !== "color" && k !== "height") err(p.concat(k), `stripe: unknown key '${k}' (color, height)`);
    if (v.height !== undefined && v.height !== null) {
      if (!isNum(v.height)) err(p.concat("height"), "stripe.height must be a number");
      else if (Math.round(v.height) < 1 || Math.round(v.height) > 20) err(p.concat("height"), "stripe.height must be 1 to 20");
    }
    T.str(v.color, p.concat("color"), "stripe.color");
  }

  const hasStripe = (L) => isObj(L) && L.stripe !== undefined && L.stripe !== null && L.stripe !== false;

  /** Layouts.modes(): {param, map, apply}; the stripe and background_tint need the layout's stripe and background. */
  function validateModes(L, p, T, err, warn) {
    const m = L.mode_colors;
    if (!isObj(m)) return err(p, "mode_colors must be an object");
    for (const k of Object.keys(m)) if (!["param", "map", "apply", "mix"].includes(k)) err(p.concat(k), `mode_colors: unknown key '${k}' (param, map, apply, mix)`);
    if (!textLike(m.param)) err(p.concat("param"), "mode_colors.param must be text");
    else if (String(m.param).trim() === "" || isAuto(m.param)) err(p.concat("param"), "mode_colors.param must name a parameter");
    if (!isObj(m.map)) err(p.concat("map"), "mode_colors.map must be an object");
    else {
      const apply = modeTargets(L);
      for (const [k, v] of Object.entries(m.map)) {
        const w = `mode_colors.map.${k}`;
        if (isObj(v)) { // a colour per target
          for (const [t, c] of Object.entries(v)) {
            if (!MODE_TARGETS.includes(t)) err(p.concat("map", k, t), `${w}: '${t}' is not one of [${MODE_TARGETS.join(", ")}]`);
            else if (!textLike(c)) err(p.concat("map", k, t), `${w}.${t} must be text`);
            else if (String(c).trim() === "") err(p.concat("map", k, t), `${w}.${t} is empty`);
            else if (!apply.has(t)) err(p.concat("map", k, t), `${w}.${t}: ${t} is not in apply`);
          }
          if (!Object.keys(v).length) err(p.concat("map", k), `${w} is empty`);
        } else if (!textLike(v)) err(p.concat("map", k), `${w} must be text`);
        else if (String(v).trim() === "") err(p.concat("map", k), `${w} is empty`);
      }
      if (!Object.keys(m.map).length) err(p.concat("map"), "mode_colors.map is empty");
    }
    if (m.apply !== undefined && m.apply !== null) {
      if (!Array.isArray(m.apply)) return err(p.concat("apply"), "mode_colors.apply must be a list");
      for (const a of m.apply) {
        if (!textLike(a)) { err(p.concat("apply"), "mode_colors.apply must be text"); continue; }
        const t = String(a).trim().toLowerCase();
        if (!MODE_TARGETS.includes(t)) err(p.concat("apply"), `mode_colors.apply: '${t}' is not one of [${MODE_TARGETS.join(", ")}]`);
      }
      if (!m.apply.length) err(p.concat("apply"), "mode_colors.apply is empty");
    }
    const apply = modeTargets(L);
    if (m.mix !== undefined && m.mix !== null) {
      if (!isObj(m.mix)) err(p.concat("mix"), "mode_colors.mix must be an object");
      else for (const [t, v] of Object.entries(m.mix)) {
        if (!apply.has(t)) err(p.concat("mix", t), `mode_colors.mix.${t}: not a target in apply [${[...apply].join(", ")}]`);
        else if (!isNum(v)) err(p.concat("mix", t), `mode_colors.mix.${t} must be a number`);
        else if (v < 0 || v > 1) err(p.concat("mix", t), `mode_colors.mix.${t} must be 0 to 1`);
      }
    }
    if (apply.has("stripe") && !hasStripe(L)) err(p.concat("apply"), "mode_colors.apply: stripe needs the layout's stripe");
    if (apply.has("background_tint") && !(typeof L.background === "string" && L.background.trim()) && !hasSectionFill(L))
      err(p.concat("apply"), "mode_colors.apply: background_tint needs a background: the layout's, or a band's, column's or row's");
    if (apply.has("toolbar")) {
      const tb = toolbarParts(L);
      if (!tb.right) err(p.concat("apply"), "mode_colors.apply: toolbar needs a right-hand toolbar");
    }
  }

  /** The parts mode colours show on: the layout's apply, else stripe (with a stripe) and knob_arc. */
  function modeTargets(L) {
    const m = isObj(L) && isObj(L.mode_colors) ? L.mode_colors : null;
    if (!m) return new Set();
    if (Array.isArray(m.apply)) return new Set(m.apply.filter(textLike).map((a) => String(a).trim().toLowerCase()));
    return new Set(hasStripe(L) ? ["stripe", "knob_arc"] : ["knob_arc"]);
  }

  /**
   * Panels.modeColours() and ModeColours: the modes of the layout's mode_colors parameter (the choices of the
   * first dropdown with choices on it, else its step names) and the one shown: `override` when given, else
   * the nearest to the parameter's value. Without a sheet the dropdown is found by its reference text.
   * Returns {param, names: [{name, value}], current, colour, apply} or null.
   */
  /**
   * The named options of a parameter (mode_colors' modes, alternatives' `values`): the choices of the first dropdown with
   * choices on it in the layout (any page or footer), else its step names; [{name, value}], [] when it has none.
   * Without a sheet the dropdown is found by its reference text.
   */
  function optionsOf(L, params, ref) {
    ref = String(ref).trim();
    const p = params && params.length ? resolveRef(ref, params) : null;
    const resolved = params && params.length ? resolveLayout(L, params) : null;
    let names = null;
    walkItems(L, [], (it, path) => {
      const k = kindOf(it);
      if (names || (k !== "dropdown" && k !== "options") || !Array.isArray(it.choices) || !it.choices.length) return;
      const same = p ? resolved.get(path.join("/")) === p : String(it[k]).trim().toLowerCase() === ref.toLowerCase();
      if (!same) return;
      names = it.choices.filter(Array.isArray).map((e) => (typeof e[0] === "string" ? { name: e[0], value: e[1] } : { name: String(e[1]), value: e[0] }));
    });
    if (!names && p && (p.step_names || []).length) {
      const n = p.step_names.length;
      names = p.step_names.map((s, i) => ({ name: s, value: n > 1 ? i / (n - 1) : 0 }));
    }
    return names || [];
  }

  function currentMode(L, params, override) {
    const m = isObj(L) && isObj(L.mode_colors) ? L.mode_colors : null;
    if (!m || !textLike(m.param)) return null;
    const ref = String(m.param).trim();
    const p = params && params.length ? resolveRef(ref, params) : null;
    const names = optionsOf(L, params, ref);
    let current = null;
    if (override && names.some((x) => x.name === override)) current = override;
    else if (p && isNum(p.value) && names.length) {
      let best = names[0];
      for (const x of names) if (Math.abs(x.value - p.value) < Math.abs(best.value - p.value)) best = x;
      current = best.name;
    } else if (names.length) current = names[0].name;
    let entry = null;
    if (current !== null && isObj(m.map))
      for (const [k, v] of Object.entries(m.map)) if (k.trim().toLowerCase() === String(current).trim().toLowerCase()) entry = v;
    const apply = modeTargets(L);
    // a mode's colour for a target: one colour for every target, or its own per target (left out: none)
    const colourFor = (t) => {
      if (!apply.has(t) || entry === null) return null;
      if (isObj(entry)) return textLike(entry[t]) && String(entry[t]).trim() ? String(entry[t]).trim() : null;
      return textLike(entry) ? String(entry).trim() : null;
    };
    const mixFor = (t) => (isObj(m.mix) && isNum(m.mix[t]) ? m.mix[t] : MODE_MIX[t] !== undefined ? MODE_MIX[t] : 1);
    return { param: p, ref, names, current, colour: isObj(entry) ? null : colourFor([...apply][0]), colourFor, mixFor, apply };
  }

  /** With a sheet: the parameter, its modes, and map names that aren't modes. */
  function checkModes(L, p, sheet, err, warn) {
    const m = L.mode_colors;
    if (!textLike(m.param) || !String(m.param).trim() || isAuto(m.param)) return;
    const params = sheet.parameters || [];
    const mode = currentMode(L, params, null);
    if (!mode.param) {
      const min = isNum(L.min_resolved) ? Math.round(L.min_resolved) : 100;
      if (min >= 100) err(p.concat("param"), `mode_colors: unknown parameter '${m.param}': the whole layout falls back to Bitwig's page`);
      else warn(p.concat("param"), `mode_colors: unknown parameter '${m.param}': no mode colours`);
      return;
    }
    if (!mode.names.length) return err(p.concat("param"), `mode_colors: '${m.param}' has no dropdown with choices and no step names to name its modes`);
    const known = new Set(mode.names.map((x) => String(x.name).trim().toLowerCase()));
    if (isObj(m.map)) for (const k of Object.keys(m.map)) if (!known.has(k.trim().toLowerCase()))
      warn(p.concat("map", k), `"${k}" isn't a mode of '${m.param}': never shown`);
  }

  function validateColumns(cols, p, T, err, warn) {
    if (!Array.isArray(cols)) return err(p, (p[p.length - 1] === "columns" ? "columns" : "") + " must be a list");
    if (cols.length === 0) err(p, "no columns");
    cols.forEach((c, i) => {
      const cp = p.concat(i);
      if (!isObj(c)) return err(cp, "a column must be an object");
      unknownKeys(c, COLUMN_KEYS, cp, warn, "column");
      for (const k of ["header", "header_font", "header_color", "background"]) T.str(c[k], cp.concat(k), k);
      T.bool(c.divider, cp.concat("divider"), "divider");
      T.size(c.width, cp.concat("width"), "width");
      T.place(c, cp);
      T.padding(c.padding, cp.concat("padding"), "padding");
      validateConditions(c, cp, warn, "column");
      // Panels.columns(): a column with spacers gives them its spare height; its valign isn't used
      if (c.valign !== undefined && Array.isArray(c.items) && c.items.some((it) => kindOf(it) === "spacer"))
        warn(cp.concat("valign"), "valign has no effect on a column with spacers: they take its spare height");
      validateItems(c.items, cp.concat("items"), T, err, warn);
    });
  }

  function validateItems(items, p, T, err, warn) {
    if (!Array.isArray(items)) return err(p, "must be a list");
    items.forEach((it, i) => validateItem(it, p.concat(i), T, err, warn));
  }

  /** Layouts.position(): an item's place on its canvas, required, -2000 to 2000. */
  function validatePosition(v, p, k, err) {
    if (v === undefined || v === null) err(p.concat(k), `${k} is missing (an item on a canvas needs x and y)`);
    else if (!isNum(v)) err(p.concat(k), `${k} must be a number`);
    else if (Math.round(v) < -2000 || Math.round(v) > 2000) err(p.concat(k), `${k} must be between -2000 and 2000`);
  }

  /** Layouts.item(): a canvas and its items; what stands outside it by the sizes the layout gives is a warning (outside()). */
  function validateCanvas(o, p, T, err, warn) {
    if (has(o, "fill_height")) err(p.concat("fill_height"), "no fill_height on a canvas (it is as tall as its height)");
    for (const k of ["width", "height"]) {
      if (o[k] === undefined || o[k] === null) err(p.concat(k), "a canvas needs width and height");
      else T.size(o[k], p.concat(k), k);
    }
    for (const k of Object.keys(o)) if (ITEM_KEYS.includes(k) && !["canvas", "x", "y", "padding", "sections"].concat(COMMON_ITEM_KEYS).includes(k)) warn(p.concat(k), `"${k}" has no effect on a canvas`);
    if (has(o, "sections")) validateSections(o.sections, p.concat("sections"), err, warn);
    validateItems(o.canvas, p.concat("canvas"), T, err, warn);
    if (!Array.isArray(o.canvas) || !isNum(o.width) || !isNum(o.height)) return;
    o.canvas.forEach((it, i) => {
      if (!isObj(it) || !isNum(it.x) || !isNum(it.y) || !kindOf(it) || kindOf(it) === "spacer") return;
      const n = (v) => (isNum(v) ? Math.round(v) : 0);
      const w = Math.max(1, n(it.width), n(it.size)), h = Math.max(1, n(it.height), n(it.size));
      if (n(it.x) < 0 || n(it.y) < 0 || n(it.x) + w > n(o.width) || n(it.y) + h > n(o.height))
        warn(p.concat("canvas", i), `it runs outside its canvas (${n(o.width)} x ${n(o.height)}); that part isn't shown`);
    });
  }

  /**
   * A canvas's columns and rows, for the designer ({"columns": [{"size": 1, "rows": [1, 1], "pin": 120, "pins": [null, 40], "row_dividers": [false, true]}, ...], "lines": false}); with lines true the framework draws the inner dividers. Sizes are weights; pin (a column's width) and pins (its rows' heights) are pinned sizes in units; a column's divider (its left edge) and row_dividers (each row's top, across the column) are lines Bitwig draws.
   * Or bands, top to bottom, each with its own columns: {"bands": [{"columns": [...], "size": 1, "pin": 40, "divider": true}, ...]} (two or more).
   */
  function validateSections(o, p, err, warn) {
    if (!isObj(o)) return err(p, "sections must be an object");
    for (const k of Object.keys(o)) if (!["columns", "lines", "bands"].includes(k)) warn(p.concat(k), `unknown key "${k}" in sections`);
    if (has(o, "lines") && typeof o.lines !== "boolean") err(p.concat("lines"), "lines must be true or false");
    if (has(o, "bands")) {
      if (has(o, "columns")) err(p.concat("columns"), "sections have either columns or bands, not both");
      if (!Array.isArray(o.bands) || o.bands.length < 2) return err(p.concat("bands"), "bands must be a list of two or more (one band is written as its columns)");
      if (o.bands.length > 64) err(p.concat("bands"), "at most 64 bands");
      o.bands.forEach((b, k) => {
        const q = p.concat("bands", k);
        if (!isObj(b)) return err(q, "a band must be an object");
        for (const key of Object.keys(b)) if (!["columns", "size", "pin", "divider", "background"].includes(key)) warn(q.concat(key), `unknown key "${key}" in a band`);
        sectionFill(b.background, q.concat("background"), err);
        if (b.size !== undefined && (!isNum(b.size) || b.size <= 0)) err(q.concat("size"), "a size must be a number above 0");
        if (b.pin !== undefined && b.pin !== null && (!Number.isInteger(b.pin) || b.pin < 1)) err(q.concat("pin"), "a pinned size must be a whole number of units, at least 1");
        if (has(b, "divider") && typeof b.divider !== "boolean") err(q.concat("divider"), "divider must be true or false (a line across the page at the band's top)");
        if (has(b, "columns")) validateGrid(b, q, err, warn);
      });
      return;
    }
    validateGrid(o, p, err, warn);
  }
  /** A band's or a column's background: a colour (a theme colour name or #rrggbb[aa]); left out for none. */
  function sectionFill(v, q, err) {
    if (v !== undefined && v !== null && typeof v !== "string") err(q, "a background must be a colour: a theme colour name or #rrggbb");
  }
  /** Whether a layout has a section background anywhere (a band's, column's or row's). */
  function hasSectionFill(o) {
    if (Array.isArray(o)) return o.some(hasSectionFill);
    if (!isObj(o)) return false;
    if (isObj(o.sections)) {
      const s = o.sections, bands = Array.isArray(s.bands) ? s.bands : [s];
      if (bands.some((b) => isObj(b) && ((Array.isArray(s.bands) && typeof b.background === "string" && b.background.trim()) || (Array.isArray(b.columns) && b.columns.some((c) => isObj(c) && ((typeof c.background === "string" && c.background.trim()) || (Array.isArray(c.row_backgrounds) && c.row_backgrounds.some((v) => typeof v === "string" && v.trim()))))))))
        return true;
    }
    return Object.values(o).some((v) => (isObj(v) || Array.isArray(v)) && hasSectionFill(v));
  }
  /** A grid of sections: its columns, each with its rows. */
  function validateGrid(o, p, err, warn) {
    if (!Array.isArray(o.columns) || !o.columns.length) return err(p.concat("columns"), "sections need a list of columns");
    if (o.columns.length > 64) err(p.concat("columns"), "at most 64 columns");
    const weight = (v, q) => { if (v !== undefined && (!isNum(v) || v <= 0)) err(q, "a size must be a number above 0"); };
    o.columns.forEach((c, i) => {
      const q = p.concat("columns", i);
      if (!isObj(c)) return err(q, "a column of sections must be an object");
      for (const k of Object.keys(c)) if (!["size", "rows", "pin", "pins", "divider", "row_dividers", "background", "row_backgrounds"].includes(k)) warn(q.concat(k), `unknown key "${k}" in a column of sections`);
      sectionFill(c.background, q.concat("background"), err);
      if (has(c, "row_backgrounds")) {
        if (!Array.isArray(c.row_backgrounds) || !c.row_backgrounds.every((v) => v === null || typeof v === "string")) err(q.concat("row_backgrounds"), "row_backgrounds must be a list of colours (or null for none), one per row");
        else if (c.row_backgrounds.length > (Array.isArray(c.rows) && c.rows.length ? c.rows.length : 1)) warn(q.concat("row_backgrounds"), "row_backgrounds is longer than rows: the extra ones are left out");
      }
      weight(c.size, q.concat("size"));
      if (has(c, "divider") && typeof c.divider !== "boolean") err(q.concat("divider"), "divider must be true or false (a line along the column's left edge)");
      const pin = (v, r) => { if (v !== null && v !== undefined && (!Number.isInteger(v) || v < 1)) err(r, "a pinned size must be a whole number of units, at least 1"); };
      pin(c.pin, q.concat("pin"));
      if (has(c, "row_dividers")) {
        if (!Array.isArray(c.row_dividers) || !c.row_dividers.every((v) => typeof v === "boolean")) err(q.concat("row_dividers"), "row_dividers must be a list of true or false: a line at each row's top");
        else if (c.row_dividers[0] === true) warn(q.concat("row_dividers", 0), "the first row has nothing above it: its divider is not drawn");
      }
      if (has(c, "pins")) {
        if (!Array.isArray(c.pins)) err(q.concat("pins"), "pins must be a list: each row's pinned height, or null");
        else c.pins.forEach((v, j) => pin(v, q.concat("pins", j)));
      }
      if (has(c, "rows")) {
        if (!Array.isArray(c.rows) || !c.rows.length) return err(q.concat("rows"), "rows must be a list of sizes");
        if (c.rows.length > 64) err(q.concat("rows"), "at most 64 rows");
        c.rows.forEach((v, j) => weight(v, q.concat("rows", j)));
      }
    });
  }

  /**
   * The section of its canvas an item is kept in (the designer only: Bitwig reads x and y): "c2r1", column and row from 1.
   * Which section is checked when the canvas is (one whose section is gone is dropped on the next edit).
   */
  function validatePin(s, p, onCanvas, err, warn) {
    if (!onCanvas) return warn(p, "section has no effect outside a canvas");
    if (isObj(s) && Number.isInteger(s.col) && Number.isInteger(s.row)) return warn(p, `section in the old form: the designer writes it as "c${s.col + 1}r${s.row + 1}" on the next edit`);
    if (typeof s !== "string" || !/^(b[1-9]\d*)?c[1-9]\d*r[1-9]\d*$/.test(s)) err(p, 'section must be a section of the canvas, as "c<column>r<row>" from 1 (such as "c2r1"), in a band after the first "b<band>c<column>r<row>"');
  }


  /** Layouts.shape(): a box or a line, on a canvas only. */
  function validateShape(kind, o, p, T, err, warn) {
    const used = new Set(KIND_KEYS[kind].concat(["width", "height", "x", "y", "section", "visible_if", "enabled_if", kind], kind === "box" ? ["background"] : []));
    for (const k of Object.keys(o)) if (ITEM_KEYS.includes(k) && k !== "padding" && !used.has(k)) warn(p.concat(k), `"${k}" has no effect on a ${kind}`);
    for (const k of ["width", "height", "frame_width"]) T.size(o[k], p.concat(k), k);
    if (kind === "box") {
      if (o.box !== true) err(p.concat("box"), "box must be true");
      if (!isNum(o.width) || !isNum(o.height)) err(p, "a box needs width and height");
      T.str(o.frame, p.concat("frame"), "frame");
      T.gap(o.radius, p.concat("radius"), "radius");
      const empty = (v) => v === undefined || v === null || String(v).trim() === "";
      if (empty(o.frame) && empty(o.background)) err(p, "a box needs a background or a frame");
    } else {
      const v = textLike(o.line) ? String(o.line).trim().toLowerCase() : null;
      if (!["horizontal", "vertical"].includes(v)) err(p.concat("line"), "line must be one of [horizontal, vertical]");
      else if (!isNum(v === "horizontal" ? o.width : o.height)) err(p, v === "horizontal" ? "a horizontal line needs width" : "a vertical line needs height");
      T.str(o.color, p.concat("color"), "color");
    }
  }

  function validateItem(o, p, T, err, warn) {
    if (!isObj(o)) return err(p, "an item must be an object");
    const kinds = KINDS.filter((k) => has(o, k));
    if (kinds.length === 0) return err(p, `an item needs one of ${KINDS.join(", ")}; found [${Object.keys(o).join(", ")}]`);
    if (kinds.length > 1) return err(p, `an item has both ${kinds[0]} and ${kinds[1]}`);
    const kind = kinds[0];
    const onCanvas = p[p.length - 2] === "canvas";
    if (onCanvas) { // Layouts.placed()
      if (kind === "spacer") return err(p, "no spacer on a canvas (items stand at their x and y)");
      if (has(o, "fill_height")) err(p.concat("fill_height"), "no fill_height on a canvas (give the item a height)");
      for (const k of ["x", "y"]) validatePosition(o[k], p, k, err);
    } else for (const k of ["x", "y"]) if (has(o, k) && kind !== "spacer") warn(p.concat(k), `"${k}" places an item on a canvas only; the framework ignores it`);
    // Layouts.item(): {"spacer": true}, nothing else
    if (kind === "spacer") {
      if (o.spacer !== true) err(p.concat("spacer"), "spacer must be true");
      for (const k of Object.keys(o)) if (k !== "spacer") err(p.concat(k), `a spacer takes no other keys (found ${k})`);
      return;
    }
    unknownKeys(o, ITEM_KEYS, p, warn, "item");
    T.str(o.background, p.concat("background"), "background");
    T.place(o, p);
    validateConditions(o, p, warn, "item");
    // Layouts.item(): padding is for rows (and columns)
    if (kind !== "row" && has(o, "padding")) err(p.concat("padding"), "padding is for rows and columns (put the item in a row)");
    // Layouts.item() and press(): press only on a button, and a button takes only what a push button can use
    if (kind !== "button" && has(o, "press")) err(p.concat("press"), "press is for a button");
    if (kind === "button") for (const k of BUTTON_REFUSED) if (has(o, k)) err(p.concat(k), `a button takes no ${k}`);
    if (has(o, "section")) validatePin(o.section, p.concat("section"), onCanvas, err, warn);
    if (kind === "canvas") return validateCanvas(o, p, T, err, warn);
    if (kind === "box" || kind === "line") {
      if (!onCanvas) return err(p, `a ${kind} is for a canvas`);
      return validateShape(kind, o, p, T, err, warn);
    }
    if (kind === "envelope") return validateEnvelope(o, p, T, err, warn);
    if (kind === "view") return validateView(o, p, T, err, warn);
    if (kind === "row") {
      validateItems(o.row, p.concat("row"), T, err, warn);
      T.size(o.width, p.concat("width"), "width");
      T.padding(o.padding, p.concat("padding"), "padding");
      if (o.height !== undefined) warn(p.concat("height"), heightIgnored(o));
      for (const k of Object.keys(o)) if (!["row", "gap", "valign", "align_knobs", "padding", "height", "x", "y"].concat(COMMON_ITEM_KEYS).includes(k))
        warn(p.concat(k), `"${k}" has no effect on a row`);
      return;
    }
    const used = new Set(KIND_KEYS[kind].concat(COMMON_ITEM_KEYS, [kind, "x", "y", "section"]));
    for (const k of Object.keys(o)) if (ITEM_KEYS.includes(k) && k !== "padding" && !used.has(k)) warn(p.concat(k), `"${k}" has no effect on a ${kind}`);
    if (o.height !== undefined && heightIgnored(o) && !(onCanvas && kind === "text")) warn(p.concat("height"), heightIgnored(o));
    if (o.label !== undefined) {
      const l = o.label;
      if (l === true) err(p.concat("label"), "label: text, an object, or false (no label)");
      else if (isObj(l)) {
        unknownKeys(l, ["icon", "text", "size"], p.concat("label"), warn, "label");
        T.str(l.text, p.concat("label", "text"), "label.text");
        T.str(l.icon, p.concat("label", "icon"), "label.icon");
        T.size(l.size, p.concat("label", "size"), "label.size");
        if (!l.icon) warn(p.concat("label"), "a label object without an icon shows its text only");
      } else if (l !== false) T.str(l, p.concat("label"), "label");
    }
    if (o.size !== undefined) {
      if (isNum(o.size)) T.size(o.size, p.concat("size"), "size");
      else if (T.str(o.size, p.concat("size"), "size")) {
        const s = String(o.size).trim().toLowerCase();
        if (s !== "" && !KNOB_SIZES.includes(s)) err(p.concat("size"), `size must be a number or one of ${KNOB_SIZES.join(", ")}`);
      }
    }
    if (kind === "page") {
      if (o.page === 0) err(p.concat("page"), "no page chosen for this button (its page was deleted): choose previous, next or a page");
      else if (pageAction(o.page) === null) err(p.concat("page"), "page must be previous, next or a page number (1 and up)");
    } else if (T.str(o[kind], p.concat(kind), kind, true) && kind !== "text" && String(o[kind]).trim() === "")
      err(p.concat(kind), "no parameter given");
    for (const k of ["style", "knob_style", "font", "color", "value_font", "value_color"]) T.str(o[k], p.concat(k), k);
    if (kind === "meter" && typeof o.meter === "string" && !METER_SOURCES.includes(o.meter.trim().toLowerCase()))
      err(p.concat("meter"), `unknown meter source '${o.meter}' (${METER_SOURCES.join(", ")})`); // Panels.meter()
    if (kind === "meter" && typeof o.style === "string" && o.style.trim().toLowerCase() === "needle")
      warn(p.concat("style"), "the needle style is no longer offered: Bitwig draws this meter as its bar meter, at the bar's own size (choose bar or level)");
    else if (kind === "meter" && typeof o.style === "string" && o.style.trim() !== "" && !METER_STYLES.includes(o.style.trim().toLowerCase()))
      err(p.concat("style"), `unknown meter style '${o.style}' (bar, level)`);
    validateFormat(o.value_format, p.concat("value_format"), err, warn);
    if (o.choices !== undefined) validateChoices(o.choices, p.concat("choices"), err);
    if (o.values !== undefined) validateValues(o.values, p.concat("values"), err, warn);
    if (kind === "knob" || kind === "number" || kind === "slider") validateSnap(o, p, err, warn);
    // Layouts.field(): look, bar, bar_edge and text_align on a number only; direction on a slider or an option list only (refused elsewhere)
    for (const k of ["look", "bar", "bar_edge", "text_align"]) if (has(o, k) && kind !== "number") err(p.concat(k), `${k} is for a number`);
    if (has(o, "direction") && kind !== "slider" && kind !== "options") err(p.concat("direction"), "direction is for a slider or an option list");
    T.choice(o.look, p.concat("look"), "look", NUMBER_LOOKS);
    T.choice(o.text_align, p.concat("text_align"), "text_align", TEXT_ALIGNS);
    T.choice(o.direction, p.concat("direction"), "direction", DIRECTIONS);
    T.choice(o.bar_edge, p.concat("bar_edge"), "bar_edge", BAR_EDGES);
    if (has(o, "bar") && typeof o.bar !== "boolean") err(p.concat("bar"), "bar: true or false");
    if (kind === "slider" && !isVertical(o)) for (const k of ["label", "font", "color", "value_font", "value_color", "value_format", "snap"])
      if (has(o, k)) warn(p.concat(k), `"${k}" has no effect on a horizontal slider (Bitwig's own row): it is for a vertical fader`);
    T.choice(o.refresh, p.concat("refresh"), "refresh", REFRESH);
    T.choice(o.typing, p.concat("typing"), "typing", TYPING);
    T.choice(o.press, p.concat("press"), "press", PRESSES);
    T.size(o.width, p.concat("width"), "width");
    T.size(o.height, p.concat("height"), "height");
    if (o.alternatives !== undefined && KIND_KEYS[kind] && KIND_KEYS[kind].includes("alternatives")) validateAlternatives(o.alternatives, p.concat("alternatives"), kind, T, err, warn);
  }

  const ALT_KEYS = ["when", "bind", "values", "typing", "choices"], WHEN_KEYS = ["param", "values", "range"];
  /** What a rule may carry for its own parameter, by the control's kind (Layouts: a knob's choices are names to type). */
  const RULE_OWN = { knob: ["values", "typing", "choices"], dropdown: ["choices"], options: ["choices"] };
  /**
   * A control's `alternatives`: rules [{when: {param, values | range}, bind}] that bind it to another parameter while
   * `when.param` is one of the options `values` names (the same names as mode_colors' modes) or its value is in
   * `range` ([lo, hi], 0 to 1, both ends included). An option is current when the parameter's text is its name, else
   * by the nearest value. The first that matches wins; none: the control's own parameter. While a rule is active its own
   * `values`, `typing` and `choices` apply (as on the control, by its kind), and none of the control's.
   */
  function validateAlternatives(list, p, kind, T, err, warn) {
    if (!Array.isArray(list)) return err(p, "alternatives must be a list of rules");
    if (!list.length) warn(p, "alternatives is empty: it does nothing");
    const ref = (v, q, need, name) => {
      if (!textLike(v) || String(v).trim() === "") err(q, need);
      else if (isAuto(v)) err(q, `${name} must name a parameter (not ${v})`);
    };
    list.forEach((r, i) => {
      const rp = p.concat(i);
      if (!isObj(r)) return err(rp, "a rule must be an object: {when, bind}");
      unknownKeys(r, ALT_KEYS, rp, err, "rule");
      ref(r.bind, rp.concat("bind"), 'a rule needs "bind": the parameter to use', '"bind"');
      const w = r.when, wp = rp.concat("when");
      if (!isObj(w)) return err(wp, 'a rule needs "when": {param, values or range}');
      unknownKeys(w, WHEN_KEYS, wp, err, "condition");
      ref(w.param, wp.concat("param"), '"when" needs "param": the parameter whose value decides', '"param"');
      const hasV = has(w, "values"), hasR = has(w, "range");
      if (hasV === hasR) err(wp, hasV ? '"when" has "values" or "range", not both' : '"when" needs "values" (option names) or "range" ([lo, hi])');
      if (hasV && (!Array.isArray(w.values) || !w.values.length || w.values.some((n) => !textLike(n) || String(n).trim() === "")))
        err(wp.concat("values"), '"values" must be a list of option names');
      if (hasR) {
        const g = w.range;
        if (!Array.isArray(g) || g.length !== 2 || !g.every(isNum)) err(wp.concat("range"), '"range" must be [lo, hi]: two numbers');
        else if (g[0] < 0 || g[1] > 1 || g[0] > g[1]) err(wp.concat("range"), '"range" must run from lo to hi within 0 to 1');
      }
      for (const k of ["values", "typing", "choices"]) if (r[k] !== undefined && !(RULE_OWN[kind] || []).includes(k)) err(rp.concat(k), `"${k}" isn't allowed on a rule of a ${kind}`);
      if (r.choices !== undefined) validateChoices(r.choices, rp.concat("choices"), err);
      if (r.values !== undefined) validateValues(r.values, rp.concat("values"), err, warn);
      T.choice(r.typing, rp.concat("typing"), "typing", TYPING);
      if (kind === "knob" && typeof r.typing === "string" && r.typing.trim().toLowerCase() === "mapping" && r.values === undefined)
        err(rp.concat("typing"), `"typing": "mapping" needs "values" on this rule (a rule takes none of the control's)`);
    });
  }

  /** A page button's action (Layouts.pageAction): "previous", "next" or a page number from 1, or null. */
  function pageAction(v) {
    if (isNum(v)) return v === Math.round(v) && v >= 1 && v <= 99 ? v : null;
    if (typeof v !== "string") return null;
    const s = v.trim().toLowerCase();
    return s === "prev" || s === "previous" ? "previous" : s === "next" ? "next" : null;
  }

  /** The page buttons anywhere in a layout: [{item, path}] (Layouts.pageButtons). */
  function pageButtons(L) {
    const out = [];
    walkItems(L, [], (it, path) => { if (kindOf(it) === "page") out.push({ item: it, path }); });
    return out;
  }

  /**
   * How the title line offers the pages (Layouts.layout): "tabs", "dropdown" or "none". Left out, tabs, unless the
   * layout has page buttons or toolbar page pieces. Only a layout of two pages or more shows a chooser at all.
   */
  function chooserOf(L) {
    const c = isObj(L) && typeof L.page_chooser === "string" ? L.page_chooser.trim().toLowerCase() : "";
    if (PAGE_CHOOSERS.includes(c)) return c;
    return pageButtons(L).length || toolbarParts(L).pagePieces.length ? "none" : "tabs";
  }

  /**
   * Why an item's `height` does nothing (Panels.java), or null when it applies: a knob with a number `size` is a
   * fixed cell (cell(): only its width; the knob is `size` high), a text and a row have no size of their own.
   */
  /** A slider standing up (Layouts.field: direction "vertical"); left out, Bitwig's horizontal row. */
  const isVertical = (o) => isObj(o) && typeof o.direction === "string" && o.direction.trim().toLowerCase() === "vertical";

  function heightIgnored(o) {
    const k = kindOf(o);
    if (k === "knob" && isNum(o.size)) return "height has no effect on a knob cell (a number size): the knob is exactly size high, the label and value lines take the layout's label_height and value_height";
    if (k === "text") return "height has no effect on a text: it is its font's height";
    if (k === "row") return "height has no effect on a row: it is as tall as its tallest item";
    return null;
  }

  /**
   * Layouts.view(): a custom view, {"view": "<kind>", "roles": {"<role>": <role>}}, a role being a reference, null, or
   * {"param": <reference or null>, "min", "max", "scale"} (the shell's own real units, over the view's declared ones),
   * with width, height, background and placement only. Which views exist comes from the sheet (custom_views): a view it doesn't list is shown
   * as missing in Bitwig (a warning, since the sheet may be older than the mods).
   */
  function validateView(o, p, T, err, warn) {
    const allowed = new Set(["view", "roles", "width", "height", "background", "align", "valign", "x", "y", "section", "fill_height", "visible_if", "enabled_if"]);
    for (const k of Object.keys(o)) if (!allowed.has(k)) err(p.concat(k), `a view takes no ${k}`);
    if (typeof o.view !== "string" || !o.view.trim()) err(p.concat("view"), "no view chosen");
    T.size(o.width, p.concat("width"), "width");
    T.size(o.height, p.concat("height"), "height");
    if (o.roles === undefined) return;
    if (!isObj(o.roles)) return err(p.concat("roles"), "roles must be an object from role to a parameter reference (or null)");
    for (const [role, v] of Object.entries(o.roles)) {
      if (v === null) continue;
      const rp = p.concat("roles", role);
      if (isObj(v)) { // Layouts.viewRole(): {param, min, max, scale}
        for (const k of Object.keys(v)) if (!["param", "min", "max", "scale"].includes(k)) err(rp.concat(k), `a role takes no ${k} (param, min, max, scale)`);
        if (v.param !== undefined && v.param !== null && typeof v.param !== "string") err(rp.concat("param"), "param is a parameter reference or null");
        else if (typeof v.param === "string" && isAuto(v.param)) err(rp.concat("param"), "a role takes a named reference, not auto:");
        for (const k of ["min", "max"]) if (v[k] !== undefined && v[k] !== null && !(isNum(v[k]) && Number.isFinite(v[k]))) err(rp.concat(k), `${k} must be a number`);
        const scale = typeof v.scale === "string" ? v.scale.trim().toLowerCase() : v.scale;
        if (scale !== undefined && scale !== null && scale !== "" && !VIEW_SCALES.includes(scale)) err(rp.concat("scale"), "scale must be linear or log");
        if (isNum(v.min) && v.min === v.max) err(rp, "min and max must differ");
        if (scale === "log" && ((isNum(v.min) && v.min <= 0) || (isNum(v.max) && v.max <= 0))) err(rp, "a log scale needs min and max above 0");
      } else if (typeof v !== "string") err(rp, "a role is a parameter reference, null, or {param, min, max, scale}");
      else if (isAuto(v)) err(rp, "a role takes a named reference, not auto:");
    }
  }

  const VIEW_SCALES = ["linear", "log"];

  /** A role's parameter reference ("" for none), from a reference or {param, ...}. */
  const roleRef = (v) => (typeof v === "string" ? v.trim() : isObj(v) && typeof v.param === "string" ? v.param.trim() : "");

  /**
   * A role's real units, as Bitwig's view reads them: the shell's own (min, max, scale) over the view's declared ones
   * (Nitro Devices: ViewSource.Units.over), or null when neither gives a usable map. `declared`: the sheet's role entry.
   */
  function roleUnits(v, declared) {
    const own = isObj(v) ? v : {}, d = isObj(declared) ? declared : {};
    const pick = (k) => (isNum(own[k]) ? own[k] : isNum(d[k]) ? d[k] : NaN);
    const min = pick("min"), max = pick("max");
    const s = typeof own.scale === "string" && own.scale.trim() ? own.scale.trim().toLowerCase() : typeof d.scale === "string" ? d.scale : "linear";
    const log = s === "log";
    if (!Number.isFinite(min) || !Number.isFinite(max) || min === max || (log && (min <= 0 || max <= 0))) return null;
    return {
      min, max, log, unit: d.unit || "",
      real: (n) => { const c = Math.max(0, Math.min(1, n)); return log ? min * Math.pow(max / min, c) : min + c * (max - min); },
    };
  }

  /** A view's assigned roles: [{role, ref}] (null and empty left out). */
  function viewRoles(item) {
    const r = isObj(item) && isObj(item.roles) ? item.roles : {};
    return Object.entries(r).map(([role, v]) => ({ role, ref: roleRef(v) })).filter((x) => x.ref);
  }

  /**
   * Nitro: Panel Items' 3-band EQ view (EqCurve.java), ported 1:1 for the preview: three flat band levels joined by two
   * smooth steps in log frequency, each centred on its split, in dB. Its test (EqCurveTest) checks both give the same numbers.
   */
  const EQ3 = {
    WIDTH: 0.91, F_MIN: 20, F_MAX: 20000, SPAN_MIN: 6, SPAN_MAX: 48, SPAN_DEFAULT: 24, DEFAULT_SPLIT1: 200, DEFAULT_SPLIT2: 2000,
    ROLES: ["Low gain", "Mid gain", "High gain", "Split 1", "Split 2"],
    step: (x) => (1 + Math.tanh(x)) / 2,
    db(f, low, mid, high, s1, s2) {
      return low + (mid - low) * EQ3.step(Math.log(f / s1) / Math.LN2 / EQ3.WIDTH) + (high - mid) * EQ3.step(Math.log(f / s2) / Math.LN2 / EQ3.WIDTH);
    },
    frequencyAt: (share) => EQ3.F_MIN * Math.pow(EQ3.F_MAX / EQ3.F_MIN, share),
    shareOf: (f) => Math.log(f / EQ3.F_MIN) / Math.log(EQ3.F_MAX / EQ3.F_MIN),
    span: (widest) => (Number.isNaN(widest) ? EQ3.SPAN_DEFAULT : Math.max(EQ3.SPAN_MIN, Math.min(EQ3.SPAN_MAX, widest))),
  };

  /** Layouts.envelope(): the envelope object, its keys and their order rules, values on time keys, scale. */
  function validateEnvelope(o, p, T, err, warn) {
    const used = new Set(KIND_KEYS.envelope.concat(COMMON_ITEM_KEYS, ["envelope", "font", "x", "y"]));
    for (const k of Object.keys(o)) if (ITEM_KEYS.includes(k) && k !== "padding" && !used.has(k)) warn(p.concat(k), `"${k}" has no effect on an envelope`);
    T.size(o.width, p.concat("width"), "width");
    T.size(o.height, p.concat("height"), "height");
    for (const k of ["color", "fill_color", "display_color", "font"]) T.str(o[k], p.concat(k), k);
    T.bool(o.points, p.concat("points"), "points");
    const w = p.concat("envelope");
    const e = o.envelope;
    if (!isObj(e)) return err(w, "envelope must be an object");
    for (const k of Object.keys(e)) if (!ENVELOPE_KEYS.includes(k)) err(w.concat(k), `unknown key '${k}' (${ENVELOPE_KEYS.join(", ")})`);
    let timed = 0, mapped = 0;
    for (const k of ENVELOPE_KEYS) {
      const v = e[k];
      if (v === undefined || v === null) continue;
      const kw = w.concat(k);
      let ref = v;
      let values = null;
      if (isObj(v)) {
        for (const mk of Object.keys(v)) if (mk !== "param" && mk !== "values") err(kw.concat(mk), `unknown key '${mk}' (param, values)`);
        ref = v.param;
        if (!textLike(ref)) { err(kw.concat("param"), "param must be text"); continue; }
        if (v.values !== undefined && v.values !== null) {
          if (k === "sustain") err(kw.concat("values"), "a level takes no values (it is drawn at its normalised value)");
          else {
            values = v.values;
            validateValues(values, kw.concat("values"), err, warn);
            const unit = isObj(values) && typeof values.unit === "string" ? values.unit.replace(/ /g, "").toLowerCase() : "";
            if (!["ms", "s", "sec"].includes(unit)) err(kw.concat("values", "unit"), "values.unit must be ms or s");
          }
        }
      } else if (!textLike(v)) { err(kw, `${k} must be text`); continue; }
      ref = String(ref).trim();
      if (ref === "") err(kw, `${k} is empty`);
      else if (isAuto(ref)) err(kw, "an envelope takes named references, not auto:");
      if (k !== "sustain") {
        timed++;
        if (values) mapped++;
      }
    }
    const hasKey = (k) => e[k] !== undefined && e[k] !== null;
    if (!hasKey("attack")) err(w, "envelope needs attack");
    if (hasKey("sustain") && !hasKey("decay")) err(w, "sustain needs decay");
    if (hasKey("release") && hasKey("decay") && !hasKey("sustain")) err(w, "release after decay needs sustain");
    if (mapped !== 0 && mapped !== timed) err(w, "values on every time key or on none");
    T.choice(o.scale, p.concat("scale"), "scale", ENVELOPE_SCALES);
    if (typeof o.scale === "string" && o.scale.trim().toLowerCase() === "log" && mapped === 0) err(p.concat("scale"), "scale: log needs values on every time key");
  }

  /** ValueMap.display(): the displayed value at normalised n, for a values mapping (null when it can't be read). */
  function displayValue(v, n) {
    if (!isObj(v)) return null;
    n = Math.max(0, Math.min(1, n));
    if (Array.isArray(v.points)) {
      const p = v.points.filter((e) => Array.isArray(e) && isNum(e[0]) && isNum(e[1])).slice().sort((a, b) => a[1] - b[1]);
      if (p.length < 2) return null;
      for (let i = 1; i < p.length; i++) {
        const a = p[i - 1], b = p[i];
        if (n <= b[1]) return n <= a[1] ? a[0] : a[0] + ((b[0] - a[0]) * (n - a[1])) / (b[1] - a[1]);
      }
      return p[p.length - 1][0];
    }
    if (!isNum(v.min) || !isNum(v.max)) return null;
    const c = v.curve;
    if (typeof c === "string" && ["log", "exp"].includes(c.trim().toLowerCase())) return v.min * Math.pow(v.max / v.min, n);
    if (isObj(c) && isNum(c.pow)) return v.min + (v.max - v.min) * Math.pow(n, c.pow);
    return v.min + (v.max - v.min) * n;
  }

  /**
   * EnvelopeDisplay.points(): the breakpoints from (0, 0), x across `width`, y as level 0..1. Delay flat
   * at 0, attack to 1, hold flat at 1, decay to the sustain level (or 0), the held level a fifth of the
   * width (all of it when every time is 0), release to 0. values[key]: each segment's normalised value.
   */
  function envelopePoints(item, values, width) {
    const PLATEAU = 0.2; // EnvelopeDisplay.PLATEAU
    const segs = envelopeSegments(item);
    const log = typeof item.scale === "string" && item.scale.trim().toLowerCase() === "log";
    const has = (k) => segs.some((s) => s.key === k);
    const size = segs.map((s) => {
      if (s.key === "sustain") return 0;
      const n = isNum(values[s.key]) ? values[s.key] : 0;
      if (!s.values) return Math.max(0, n);
      const d = displayValue(s.values, n);
      const unit = String(s.values.unit || "").replace(/ /g, "").toLowerCase();
      const seconds = Math.max(0, d === null ? 0 : unit === "ms" ? d / 1000 : d);
      return log ? Math.log10(1 + seconds * 1000) : seconds;
    });
    const total = size.reduce((a, b) => a + b, 0);
    const plateauShape = has("sustain") || (has("release") && !has("decay"));
    const plateau = !plateauShape ? 0 : total > 0 ? width * PLATEAU : width;
    const scale = total > 0 ? (width - plateau) / total : 0;
    const sustain = has("sustain") ? Math.max(0, Math.min(1, isNum(values.sustain) ? values.sustain : 0)) : has("decay") ? 0 : 1;
    const pts = [[0, 0]];
    let x = 0, y = 0;
    segs.forEach((s, i) => {
      if (s.key === "sustain") return;
      if (s.key === "release" && plateau > 0) pts.push([(x += plateau), y]);
      x += size[i] * scale;
      y = s.key === "attack" || s.key === "hold" ? 1 : s.key === "decay" ? sustain : 0;
      pts.push([x, y]);
    });
    if (plateau > 0 && !has("release")) pts.push([x + plateau, y]);
    return pts;
  }

  /** An envelope's segments that are present, in drawing order: [{key, ref, values}]. */
  function envelopeSegments(item) {
    const e = isObj(item) && isObj(item.envelope) ? item.envelope : {};
    const out = [];
    for (const k of ENVELOPE_KEYS) {
      const v = e[k];
      if (v === undefined || v === null) continue;
      const ref = isObj(v) ? v.param : v;
      out.push({ key: k, ref: ref === undefined || ref === null ? "" : String(ref).trim(), values: isObj(v) && isObj(v.values) ? v.values : null });
    }
    return out;
  }

  function validateFormat(o, p, err, warn) {
    if (o === undefined) return;
    if (typeof o === "string") {
      const s = o.trim().toLowerCase();
      if (s !== "percent" && s !== "plugin") err(p, 'value_format must be "percent", "plugin" or an object');
      return;
    }
    if (!isObj(o)) return err(p, "value_format must be an object");
    if (has(o, "text")) { // Layouts.format(): the plug-in's own text, with a prefix and suffix
      if (o.text !== "plugin") err(p.concat("text"), 'text must be "plugin" (the plug-in\'s own text)');
      for (const k of ["prefix", "suffix"]) if (o[k] !== undefined && !textLike(o[k])) err(p.concat(k), `${k} must be text`);
      for (const k of Object.keys(o)) if (!["text", "prefix", "suffix"].includes(k)) err(p.concat(k), `the plug-in's text takes only prefix and suffix, not ${k}`);
      return;
    }
    for (const k of ["prefix", "suffix"]) if (has(o, k)) err(p.concat(k), `${k} goes with "text": "plugin" (the plug-in's text)`);
    if (has(o, "map")) {
      for (const k of ["curve", "points"]) if (has(o, k)) err(p.concat(k), `${k} is for a range, not a map`);
      return validateChoices(o.map, p.concat("map"), err);
    }
    if (has(o, "points")) { // the points give the scale: a range and a curve beside them are read but not used
      checkPoints(o.points, p.concat("points"), err);
      for (const k of ["range", "curve"]) if (has(o, k)) warn(p.concat(k), `${k} is ignored when points are given`);
    } else if (has(o, "range")) {
      if (!Array.isArray(o.range)) err(p.concat("range"), "range must be a list");
      else if (o.range.length !== 2) err(p.concat("range"), "range must be [low, high]");
      else if (!o.range.every(isNum)) err(p.concat("range"), "range must be numbers");
      else if (has(o, "curve")) {
        if (o.range[0] === o.range[1]) err(p.concat("range"), "range: low and high are the same");
        else checkCurve(o.curve, o.range[0], o.range[1], p.concat("curve"), p, "range", err);
      }
    } else if (has(o, "curve")) err(p.concat("curve"), "a curve needs a range");
    if (o.decimals !== undefined) {
      if (!isNum(o.decimals)) err(p.concat("decimals"), "decimals must be a number");
      else if (Math.round(o.decimals) < 0 || Math.round(o.decimals) > 6) err(p.concat("decimals"), "decimals must be 0 to 6");
    }
    if (o.unit !== undefined && !textLike(o.unit)) err(p.concat("unit"), "unit must be text");
  }

  function validateChoices(o, p, err) {
    if (!Array.isArray(o)) return err(p, "must be a list");
    if (o.length === 0) err(p, "is empty");
    o.forEach((e, i) => {
      const w = p.concat(i);
      if (!Array.isArray(e)) return err(w, "must be a list");
      if (e.length !== 2) return err(w, "must be [name, value]");
      const [a, b] = e;
      const name = typeof a === "string" ? a : b;
      const value = typeof a === "string" ? b : a;
      if (!textLike(name)) return err(w, "must be text");
      if (!isNum(value)) return err(w, "must be a number");
      if (value < 0 || value > 1) err(w, "values are normalised, 0 to 1");
    });
  }

  /**
   * snap (a knob, off when left out): where a drag lands, through Bitwig's knob quantiser; the parameter stays continuous
   * underneath (modulation, drawn automation). A number: that many evenly spaced positions from 0 to 1, both ends
   * included (11 = tenths). {"step": size}: steps of that size in the knob's values units, through their curve.
   * "choices": only the knob's choices ([name, normalised value] pairs, as a dropdown's).
   */
  function snapMode(it) {
    const v = isObj(it) ? it.snap : undefined;
    return v === undefined || v === false ? null : isNum(v) ? "steps" : isObj(v) ? "step" : v === "choices" ? "choices" : "?";
  }
  /**
   * A knob's snap problems, [{level, path (under the item), message}], for both designers (Designer: Grid checks its
   * Shell controls with it). param: the sheet's parameter when known.
   */
  function snapProblems(o, param) {
    const out = [], m = snapMode(o), e = (path, message) => out.push({ level: "error", path, message }), w = (path, message) => out.push({ level: "warning", path, message });
    if (o.choices !== undefined && m !== "choices") w(["choices"], `a knob's choices are only used with snap "choices"`);
    if (!m) return out;
    if (m === "?") e(["snap"], 'snap: a number of steps (2 or more), {"step": size} or "choices"');
    else if (m === "steps" && !(Number.isInteger(o.snap) && o.snap >= 2 && o.snap <= 1000)) e(["snap"], "snap: a whole number of steps, 2 to 1000");
    else if (m === "step") {
      for (const k of Object.keys(o.snap)) if (k !== "step") w(["snap", k], `"${k}" isn't a snap key and is ignored`);
      if (!(isNum(o.snap.step) && o.snap.step > 0)) e(["snap", "step"], "snap step: a size above 0, in the knob's values units");
      else if (!isObj(o.values) || !(has(o.values, "points") || (isNum(o.values.min) && isNum(o.values.max)))) e(["snap"], "a step in units needs the knob's values (min and max, or points)");
    } else if (m === "choices" && !(Array.isArray(o.choices) && o.choices.length >= 2)) e(["snap"], "snap to choices needs the knob's choices (2 or more)");
    if (param && param.steps > 0) w(["snap"], `"${param.name}" already steps (${param.steps}): Bitwig's knob snaps it, and snap is ignored`);
    return out;
  }
  function validateSnap(o, p, err, warn) {
    for (const q of snapProblems(o)) (q.level === "error" ? err : warn)(p.concat(q.path), q.message);
  }

  function validateValues(o, p, err, warn) {
    if (!isObj(o)) return err(p, "values must be an object");
    unknownKeys(o, VALUES_KEYS, p, warn, "values");
    const steps = isNum(o.steps) ? Math.round(o.steps) : 0;
    if (o.steps !== undefined && !isNum(o.steps)) warn(p.concat("steps"), "steps isn't a number and is ignored");
    if (steps === 1 || steps < 0) err(p.concat("steps"), "steps must be 2 or more");
    if (o.unit !== undefined && typeof o.unit !== "string") warn(p.concat("unit"), "unit isn't text and is ignored");
    if (o.normalised !== undefined && typeof o.normalised !== "boolean") warn(p.concat("normalised"), "normalised isn't true or false; read as false");
    if (has(o, "points")) {
      if (!checkPoints(o.points, p.concat("points"), err)) return;
      for (const k of ["min", "max", "curve"]) if (has(o, k)) warn(p.concat(k), `"${k}" is ignored when points are given`);
      return;
    }
    if (!isNum(o.min) || !isNum(o.max)) return err(p, "values needs min and max (display values at 0 and 1), or points");
    if (o.min === o.max) return err(p, "values: min and max are the same");
    checkCurve(o.curve, o.min, o.max, p.concat("curve"), p, "values", err);
  }

  /** Points [[display, normalised 0..1], ...] (ValueMap): at least two, display values rising or falling all the way. */
  function checkPoints(pts, p, err) {
    if (!Array.isArray(pts) || pts.length < 2) { err(p, "points must be a list of at least two [display, normalised] pairs"); return false; }
    const list = [];
    for (const e of pts) {
      if (!Array.isArray(e) || e.length !== 2 || !isNum(e[0]) || !isNum(e[1]) || e[1] < 0 || e[1] > 1) { err(p, "points: each is [display, normalised 0..1]"); return false; }
      list.push(e);
    }
    list.sort((a, b) => a[1] - b[1]);
    for (let i = 1; i < list.length; i++) {
      if (list[i][1] === list[i - 1][1]) { err(p, `points: two points at normalised ${list[i][1]}`); return false; }
      if (Math.sign(list[i][0] - list[i - 1][0]) !== Math.sign(list[list.length - 1][0] - list[0][0])) { err(p, "points: the display values must rise (or fall) all the way"); return false; }
    }
    return true;
  }

  /** A curve from lo to hi (ValueMap): linear, log, exp or {"pow": k}; log and exp need both ends above 0. */
  function checkCurve(c, lo, hi, p, whole, what, err) {
    let log = false;
    if (typeof c === "string") {
      const s = c.trim().toLowerCase();
      if (s === "log" || s === "exp") log = true;
      else if (s !== "linear") return err(p, 'curve must be linear, log, exp or {"pow": k}');
    } else if (isObj(c)) {
      if (!(isNum(c.pow) && c.pow > 0)) return err(p, 'curve must be linear, log, exp or {"pow": k}');
    } else if (c !== undefined && c !== null) return err(p, 'curve must be linear, log, exp or {"pow": k}');
    if (log && (lo <= 0 || hi <= 0)) err(whole, `${what}: a log curve needs ${what === "range" ? "both ends" : "min and max"} above 0`);
  }

  /** The framework reads a whole number where text is expected as its digits. */
  function textLike(v) {
    return typeof v === "string" || (isNum(v) && v === Math.round(v));
  }

  function typeChecks(err) {
    return {
      str(v, p, what, required) {
        if (v === undefined || v === null) {
          if (required) err(p, `${what} must be text`);
          return !required && v === undefined;
        }
        if (!textLike(v)) {
          err(p, `${what} must be text`);
          return false;
        }
        return true;
      },
      num(v, p, what) {
        if (!isNum(v)) {
          err(p, `${what} must be a number`);
          return false;
        }
        return true;
      },
      bool(v, p, what) {
        if (v !== undefined && v !== null && typeof v !== "boolean") err(p, `${what} must be true or false`);
      },
      size(v, p, what) {
        if (v === undefined || v === null) return;
        if (!isNum(v)) return err(p, `${what} must be a number`);
        const n = Math.round(v);
        if (n <= 0 || n > 2000) err(p, `${what} must be between 1 and 2000`);
      },
      gap(v, p, what) {
        if (v === undefined || v === null) return;
        if (!isNum(v)) return err(p, `${what} must be a number`);
        const n = Math.round(v);
        if (n < 0 || n > 2000) err(p, `${what} must be between 0 and 2000`);
      },
      choice(v, p, what, allowed) {
        if (v === undefined || v === null) return;
        if (!textLike(v)) return err(p, `${what} must be text`);
        if (!allowed.includes(String(v).trim().toLowerCase())) err(p, `${what} must be one of [${allowed.join(", ")}]`);
      },
      /** Layouts.padding(): a number, or [left, right, top, bottom]; each 0 to 200. */
      padding(v, p, what) {
        if (v === undefined || v === null) return;
        if (isNum(v)) {
          const n = Math.round(v);
          if (n < 0 || n > 200) err(p, `${what} must be 0 to 200`);
        } else if (Array.isArray(v)) {
          if (v.length !== 4) err(p, `${what} must be a number or [left, right, top, bottom]`);
          else v.forEach((n) => {
            if (!isNum(n)) err(p, `${what} must be a number`);
            else if (Math.round(n) < 0 || Math.round(n) > 200) err(p, `${what} must be 0 to 200`);
          });
        } else err(p, `${what} must be a number or [left, right, top, bottom]`);
      },
      place(o, p) {
        for (const [k, a, b, c] of [["align", "left", "center", "right"], ["valign", "top", "center", "bottom"]]) {
          if (o[k] === undefined || o[k] === null) continue;
          if (!textLike(o[k])) { err(p.concat(k), `${k} must be text`); continue; }
          const v = String(o[k]).trim().toLowerCase();
          if (![a, b, c, "centre"].includes(v)) err(p.concat(k), `${k} must be ${a}, ${b} or ${c}`);
        }
        this.gap(o.gap, p.concat("gap"), "gap");
        this.bool(o.align_knobs, p.concat("align_knobs"), "align_knobs");
      },
    };
  }

  function unknownKeys(o, known, p, warn, what) {
    for (const k of Object.keys(o)) if (!known.includes(k)) warn(p.concat(k), `"${k}" isn't a ${what} key; the framework ignores it`);
  }

  function matchesPlugin(match, plugin) {
    const id = String(match.id || "").trim();
    if (id) return id.toLowerCase() === String(plugin.id || "").trim().toLowerCase();
    const name = String(match.name || "").trim();
    if (name !== "*" && name.toLowerCase() !== String(plugin.name || "").trim().toLowerCase()) return false;
    const vendor = String(match.vendor || "").trim();
    if (vendor && vendor.toLowerCase() !== String(plugin.vendor || "").trim().toLowerCase()) return false;
    const format = String(match.format || "").trim();
    return !format || format.toLowerCase() === String(plugin.format || "").toLowerCase();
  }

  // ---------- parameter references ----------

  const loose = (s) => String(s).replace(/[ _-]/g, "").toLowerCase();

  /** The sheet parameter an explicit reference names, as the framework resolves it; null when none. */
  function resolveRef(ref, params) {
    if (typeof ref !== "string") ref = String(ref);
    ref = ref.trim();
    if (isAuto(ref)) return null;
    if (ref.indexOf("|") < 0) return resolveOne(ref, params);
    for (const alt of ref.split("|")) {
      if (alt.trim() === "") continue;
      const p = resolveOne(alt.trim(), params);
      if (p) return p;
    }
    return null;
  }

  function resolveOne(ref, params) {
    if (ref.startsWith("#")) {
      const n = /^\s*-?\d+\s*$/.test(ref.substring(1)) ? parseInt(ref.substring(1), 10) : NaN;
      return n >= 1 && n <= params.length ? params[n - 1] : null;
    }
    const id = /^id:/i.test(ref) ? ref.substring(3).trim() : ref;
    for (const p of params) if (String(p.id).toLowerCase() === id.toLowerCase()) return p;
    for (const p of params) if (String(p.name).trim().toLowerCase() === ref.toLowerCase()) return p;
    const key = loose(ref);
    if (key) for (const p of params) if (loose(p.name) === key) return p;
    return null;
  }

  const isAuto = (ref) => /^auto:/i.test(String(ref).trim());

  /**
   * Resolves every reference of a layout against a sheet, in the framework's order (explicit ones
   * first, then automatic ones take the next unused parameter). Returns a Map path-string -> param|null.
   */
  function resolveLayout(layout, params) {
    const result = new Map();
    const refs = [];
    walkItems(layout, [], (item, path) => {
      const k = kindOf(item);
      if (k === "envelope") {
        for (const s of envelopeSegments(item)) refs.push({ item, path: path.concat("envelope", s.key), kind: k, ref: s.ref });
        return;
      }
      if (k === "view") {
        for (const r of viewRoles(item)) refs.push({ item, path: path.concat("roles", r.role), kind: k, ref: r.ref });
        return;
      }
      if (!k || !REF_KINDS.includes(k)) return;
      refs.push({ item, path, kind: k, ref: item[k] });
    });
    const used = new Set();
    for (const r of refs) if (!isAuto(r.ref)) {
      const p = resolveRef(r.ref, params);
      if (p) used.add(p);
      result.set(r.path.join("/"), p);
    }
    for (const r of refs) if (isAuto(r.ref) && r.kind !== "envelope" && r.kind !== "view") {
      const kind = String(r.ref).trim().toLowerCase();
      const p = params.find((q) => !used.has(q) && (
        kind === "auto:knob" ? q.steps === 0 :
          kind === "auto:list" ? q.steps >= 3 && (q.step_names || []).length >= 3 :
            kind === "auto:toggle" ? q.steps === 2 : false)) || null;
      if (p) used.add(p);
      result.set(r.path.join("/"), p);
    }
    return result;
  }

  // ---------- conditions: visible_if and enabled_if ----------

  /** Each comparison as the designers word it, by what is compared: a switch, named options, a number. */
  const COND_OPS = { bool: [["on", "is On"], ["off", "is Off"]], enum: [["is", "is"], ["is_not", "is not"]],
    number: [["is", "is"], ["is_not", "is not"], ["above", "is above"], ["below", "is below"], ["at_least", "is at least"], ["at_most", "is at most"], ["between", "is between"]] };
  const COND_KEYS = [["visible_if", "Visible if"], ["enabled_if", "Enabled if"]];
  const COND_NUMBERS = ["above", "below", "at_least", "at_most"], COND_EXACT = 1e-6; // Conditions.NUMBERS, EXACT
  const share = (v) => isNum(v) && v >= 0 && v <= 1;
  const sameName = (a, b) => String(a).trim().toLowerCase() === String(b).trim().toLowerCase();

  /** One condition's comparison key and value, {op, value}, or null when it can't be read (Conditions.test()). */
  function conditionOf(c) {
    if (!isObj(c) || typeof c.param !== "string" || !c.param.trim() || isAuto(c.param)) return null;
    const keys = Object.keys(c).filter((k) => k !== "param");
    if (keys.length !== 1) return null;
    const op = keys[0], value = c[op];
    const ok = op === "on" ? typeof value === "boolean"
      : op === "is" || op === "is_not" ? share(value) || (typeof value === "string" && value.trim() !== "")
        : op === "between" ? Array.isArray(value) && value.length === 2 && value.every(share)
          : COND_NUMBERS.includes(op) && share(value);
    return ok ? { op, value } : null;
  }
  /** A visible_if or enabled_if as {any, list} (the list itself), or null when its shape can't be read (Conditions.rule()). */
  function ruleOf(v) {
    if (!isObj(v)) return null;
    const keys = Object.keys(v);
    return keys.length === 1 && (keys[0] === "all" || keys[0] === "any") && Array.isArray(v[keys[0]]) ? { any: keys[0] === "any", list: v[keys[0]] } : null;
  }

  /** What the framework can't read of a rule: it leaves the whole rule out, so these are warnings. */
  function validateConditions(o, p, warn, what) {
    for (const [k, label] of COND_KEYS) {
      if (o[k] === undefined || o[k] === null) continue;
      const out = `the rule is left out, and the ${what} is always ${k === "visible_if" ? "shown" : "enabled"}`;
      const rule = ruleOf(o[k]);
      if (!rule) { warn(p.concat(k), `${label} must be {"all": [conditions]} or {"any": [conditions]}: ${out}`); continue; }
      if (!rule.list.length) { warn(p.concat(k), `${label} has no conditions: it does nothing`); continue; }
      rule.list.forEach((c, i) => {
        if (conditionOf(c)) return;
        const named = isObj(c) && typeof c.param === "string" && c.param.trim();
        warn(p.concat(k, i), named ? `${label}: the condition on '${c.param}' needs one comparison it can read (${["on", "is", "is_not"].concat(COND_NUMBERS, "between").join(", ")}): ${out}`
          : `${label}: a condition has no parameter: ${out}`);
      });
    }
  }

  /** The option a parameter is at: the one its text names, else the nearest by value (Alternatives.current()). */
  function optionAt(p, opts) {
    const text = opts.find((o) => sameName(o.name, p.text === undefined || p.text === null ? "" : p.text));
    if (text) return text;
    let best = null;
    if (isNum(p.value)) for (const o of opts) if (!best || Math.abs(o.value - p.value) < Math.abs(best.value - p.value)) best = o;
    return best;
  }

  /** Whether one condition holds at the sheet's values; null when it can't be told (Conditions.Test.holds()). */
  function conditionHolds(L, params, c) {
    const t = conditionOf(c), p = t && resolveRef(c.param, params);
    if (!p) return null;
    if (typeof t.value === "string") {
      const opts = optionsOf(L, params, c.param);
      if (!opts.some((o) => sameName(o.name, t.value))) return null;
      const now = optionAt(p, opts);
      return now ? sameName(now.name, t.value) === (t.op === "is") : null;
    }
    if (!isNum(p.value)) return null;
    const n = p.value, v = t.value, near = Math.abs(n - v) < (p.steps > 1 ? 0.5 / (p.steps - 1) : 0.0005);
    switch (t.op) {
      case "on": return (n >= 0.5) === v;
      case "is": return near;
      case "is_not": return !near;
      case "above": return n > v + COND_EXACT;
      case "below": return n < v - COND_EXACT;
      case "at_least": return n >= v - COND_EXACT;
      case "at_most": return n <= v + COND_EXACT;
      default: return n >= Math.min(...v) - COND_EXACT && n <= Math.max(...v) + COND_EXACT;
    }
  }
  /** Whether a rule holds: a missing one, or one with anything in it that can't be read or found, always does (null in place of true). */
  function ruleHolds(L, params, v) {
    const rule = ruleOf(v);
    if (!rule || !rule.list.length) return null;
    const each = rule.list.map((c) => conditionHolds(L, params, c));
    return each.includes(null) ? null : rule.any ? each.includes(true) : !each.includes(false);
  }
  /**
   * The rule that holds while both do (a container's and an item's in it), undefined for none, or null when the format
   * can't say it: all of one and any of the other's several.
   */
  function bothRules(a, b) {
    const x = ruleOf(a), y = ruleOf(b), none = (v, q) => v === undefined || (q && !q.list.length);
    if (none(a, x)) return none(b, y) ? undefined : b;
    if (none(b, y) || sameJson(a, b)) return a;
    if (!x || !y || (x.any && x.list.length > 1) || (y.any && y.list.length > 1)) return null;
    return { all: x.list.concat(y.list) };
  }
  /**
   * What `items` stood in is going: its conditions go on to each of them (a spacer takes none). Returns copies, or null
   * when one of them can't carry both.
   */
  function handDown(from, items) {
    const out = [];
    for (const it of items) {
      const n = JSON.parse(JSON.stringify(it));
      if (isObj(n) && kindOf(n) !== "spacer") for (const [k] of COND_KEYS) {
        const both = bothRules(from[k], n[k]);
        if (both === null) return null;
        if (both !== undefined) setKey(n, k, JSON.parse(JSON.stringify(both)), ITEM_KEYS);
      }
      out.push(n);
    }
    return out;
  }
  /** "hidden", "off" (greyed out) or null (as usual): how an item or a column is drawn at the sheet's values. */
  function conditionState(L, params, o) {
    if (!isObj(o) || (o.visible_if === undefined && o.enabled_if === undefined)) return null;
    return ruleHolds(L, params, o.visible_if) === false ? "hidden" : ruleHolds(L, params, o.enabled_if) === false ? "off" : null;
  }

  /** Calls fn(column, path) for every column of a layout. */
  function walkColumns(layout, base, fn) {
    if (!isObj(layout)) return;
    const cols = (list, p) => Array.isArray(list) && list.forEach((c, i) => isObj(c) && fn(c, p.concat(i)));
    if (Array.isArray(layout.pages)) layout.pages.forEach((pg, i) => isObj(pg) && cols(pg.columns, base.concat("pages", i, "columns")));
    else cols(layout.columns, base.concat("columns"));
  }
  /** Calls fn(item or column, path) for everything of a layout that has a condition. */
  function walkConditions(layout, base, fn) {
    const one = (o, p) => { if ((o.visible_if !== undefined || o.enabled_if !== undefined) && kindOf(o) !== "spacer") fn(o, p); };
    walkColumns(layout, base, one);
    walkItems(layout, base, one);
  }

  const ON_OFF = [["off", "on"], ["false", "true"], ["0", "1"], ["no", "yes"], ["disabled", "enabled"]];
  /** What a condition on a parameter compares: "bool" (a switch), "enum" (named options) or "number". */
  function conditionKind(L, params, ref) {
    const opts = optionsOf(L, params, ref), p = params && params.length ? resolveRef(ref, params) : null;
    const plain = opts.length === 2 && ON_OFF.some(([a, b]) => sameName(opts[0].name, a) && sameName(opts[1].name, b));
    if (opts.length && !plain) return "enum";
    if (plain) return "bool";
    if (p) return p.steps === 2 || paramHints(p).toggle ? "bool" : "number";
    let toggle = false; // no sheet: what the layout has on it
    walkItems(L, [], (it) => { const k = kindOf(it); if ((k === "toggle" || k === "button") && sameName(it[k], ref)) toggle = true; });
    return toggle ? "bool" : "number";
  }

  /**
   * How a parameter's values are shown, where the shell knows it: a values mapping of a control on it, else its sheet's
   * range when its texts bear the curve out. {unit, min, max, show(n), read(shown)} or null (then: the normalised value).
   */
  function conditionScale(L, params, ref) {
    const p = params && params.length ? resolveRef(ref, params) : null;
    if (!p) return null;
    const resolved = resolveLayout(L, params);
    let map = null;
    walkItems(L, [], (it, path) => {
      const k = kindOf(it);
      if (!map && REF_KINDS.includes(k) && isObj(it.values) && resolved.get(path.join("/")) === p) map = it.values;
    });
    const h = paramHints(p);
    if (!map && h.values && h.curve) map = { min: h.values.min, max: h.values.max, unit: h.values.unit, curve: h.curve };
    if (!map && h.integers) {
      const t = parseText(p.text), at = (n) => h.integers.from + (h.integers.to - h.integers.from) * n;
      if (t && isNum(p.value) && p.value > 0.02 && p.value < 0.98 && Math.abs(at(p.value) - t.n) < 0.5) map = { min: h.integers.from, max: h.integers.to, unit: h.integers.unit };
    }
    const at = (n) => displayValue(map, n), lo = map ? at(0) : null, hi = map ? at(1) : null;
    if (!isNum(lo) || !isNum(hi) || lo === hi) return null;
    const up = hi > lo;
    return {
      unit: typeof map.unit === "string" ? map.unit : "", min: Math.min(lo, hi), max: Math.max(lo, hi),
      show: (n) => { const d = at(n); return Number(d.toPrecision(5)); },
      read: (d) => { // the normalised value shown as d
        if (d <= Math.min(lo, hi)) return up ? 0 : 1;
        if (d >= Math.max(lo, hi)) return up ? 1 : 0;
        let a = 0, b = 1;
        for (let i = 0; i < 48; i++) { const m = (a + b) / 2; if ((at(m) < d) === up) a = m; else b = m; }
        return round((a + b) / 2, 7);
      },
    };
  }

  /** A condition in words: "Cutoff is above 1000 Hz". */
  function conditionWords(L, params, c) {
    const t = conditionOf(c);
    if (!t) return `${(isObj(c) && c.param) || "?"} ?`;
    if (t.op === "on") return `${c.param} is ${t.value ? "On" : "Off"}`;
    const s = typeof t.value === "string" ? null : conditionScale(L, params, c.param);
    const v = (n) => (typeof n === "string" ? n : s ? `${s.show(n)}${s.unit ? " " + s.unit : ""}` : fmt(n));
    const op = COND_OPS.number.find(([k]) => k === t.op)[1];
    return `${c.param} ${op} ${t.op === "between" ? `${v(t.value[0])} and ${v(t.value[1])}` : v(t.value)}`;
  }

  /** With a sheet: a condition's parameter or option the plug-in hasn't (Panels.bound(): the rule is left out). */
  function checkConditions(layout, p, params, warn) {
    walkConditions(layout, p, (o, path) => {
      for (const [k, label] of COND_KEYS) {
        const rule = ruleOf(o[k]);
        if (!rule) continue;
        const out = `the rule is left out, and it is always ${k === "visible_if" ? "shown" : "enabled"}`;
        rule.list.forEach((c, i) => {
          const t = conditionOf(c);
          if (!t) return;
          if (!resolveRef(c.param, params)) return warn(path.concat(k, i), `${label}: the plug-in has no parameter '${c.param}': ${out}`);
          if (typeof t.value !== "string") return;
          const opts = optionsOf(layout, params, c.param);
          if (!opts.some((x) => sameName(x.name, t.value)))
            warn(path.concat(k, i), `${label}: "${t.value}" isn't an option of '${c.param}'${opts.length ? ` (${opts.map((x) => x.name).join(", ")})` : ""}: ${out}`);
        });
      }
    });
  }

  /** Calls fn(item, path) for every item of a layout (columns, footers, rows, canvases), depth first. */
  function walkItems(layout, base, fn) {
    const items = (list, p) => {
      if (!Array.isArray(list)) return;
      list.forEach((it, i) => {
        if (!isObj(it)) return;
        fn(it, p.concat(i));
        if (Array.isArray(it.row)) items(it.row, p.concat(i, "row"));
        if (Array.isArray(it.canvas)) items(it.canvas, p.concat(i, "canvas"));
      });
    };
    const cols = (list, p) => {
      if (!Array.isArray(list)) return;
      list.forEach((c, i) => isObj(c) && items(c.items, p.concat(i, "items")));
    };
    if (!isObj(layout)) return;
    if (Array.isArray(layout.pages)) layout.pages.forEach((pg, i) => {
      if (!isObj(pg)) return;
      cols(pg.columns, base.concat("pages", i, "columns"));
      items(pg.footer, base.concat("pages", i, "footer"));
    });
    else {
      cols(layout.columns, base.concat("columns"));
      items(layout.footer, base.concat("footer"));
    }
  }

  function checkReferences(layout, p, sheet, err, warn) {
    const params = sheet.parameters || [];
    const resolved = resolveLayout(layout, params);
    let explicit = 0, matched = 0;
    const missing = [];
    const empty = [];
    walkItems(layout, p, (item, path) => {
      const k = kindOf(item);
      if (k === "envelope") { // each reference counts; a missing one leaves the display empty (Panels.resolve)
        for (const s of envelopeSegments(item)) {
          if (!s.ref || isAuto(s.ref)) continue;
          explicit++;
          if (resolved.get(path.slice(p.length).concat("envelope", s.key).join("/"))) matched++;
          else empty.push([path.concat("envelope", s.key), s.ref]);
        }
        return;
      }
      if (k === "view") { // each assigned role counts, as Panels.resolve counts it; an unknown one leaves the role unassigned
        for (const r of viewRoles(item)) {
          explicit++;
          if (resolved.get(path.slice(p.length).concat("roles", r.role).join("/"))) matched++;
          else empty.push([path.concat("roles", r.role), r.ref]);
        }
        return;
      }
      if (!k || !REF_KINDS.includes(k)) return;
      const param = resolved.get(path.slice(p.length).join("/"));
      if (isAuto(item[k])) {
        if (!["auto:knob", "auto:list", "auto:toggle"].includes(String(item[k]).trim().toLowerCase()))
          err(path.concat(k), `unknown automatic reference '${item[k]}' (auto:knob, auto:list, auto:toggle)`);
        else if (!param) warn(path.concat(k), `no parameter left for ${item[k]}; the item is left out`);
        return;
      }
      explicit++;
      if (param) {
        matched++;
        if ((k === "dropdown" || k === "options") && item.choices === undefined && (param.step_names || []).length < 2 && !(param.steps >= 2))
          err(path, `'${param.name}' is continuous: a${k === "options" ? "n option list" : " dropdown"} on it needs "choices" (the layout falls back to Bitwig's page)`);
        if (k === "knob" && snapMode(item) && param.steps > 0) for (const q of snapProblems({ snap: item.snap }, param).filter((x) => /already steps/.test(x.message))) warn(path.concat(q.path), q.message);
        if ((k === "toggle" || k === "button") && param.steps > 2) warn(path, `"${param.name}" has ${param.steps} steps; a ${k} only sets 0 or 1`);
      } else missing.push(path.concat(k));
      if (Array.isArray(item.alternatives)) item.alternatives.forEach((r, i) => {
        if (!isObj(r)) return;
        const rp = path.concat("alternatives", i);
        // A rule whose parameters are missing is left out (the control keeps its own); it doesn't count towards min_resolved.
        if (textLike(r.bind) && String(r.bind).trim() && !isAuto(r.bind) && !resolveRef(r.bind, params))
          warn(rp.concat("bind"), `unknown parameter '${r.bind}': this rule is left out`);
        const bound = textLike(r.bind) && !isAuto(r.bind) ? resolveRef(r.bind, params) : null;
        if (bound && (k === "dropdown" || k === "options") && r.choices === undefined && (bound.step_names || []).length < 2 && !(bound.steps >= 2))
          warn(rp, `'${bound.name}' is continuous: while this rule is active the ${k === "options" ? "option list" : "dropdown"} has nothing to show; give the rule "choices"`);
        const w = r.when;
        if (!isObj(w) || !textLike(w.param) || !String(w.param).trim() || isAuto(w.param)) return;
        const wp = rp.concat("when");
        if (!resolveRef(w.param, params)) return warn(wp.concat("param"), `unknown parameter '${w.param}': this rule is left out`);
        if (!Array.isArray(w.values)) return;
        const opts = optionsOf(layout, params, w.param);
        if (!opts.length) return err(wp.concat("values"), `'${w.param}' has no named options: give it a dropdown with choices (as for Mode), or use a range`);
        const known = new Set(opts.map((x) => String(x.name).trim().toLowerCase()));
        for (const n of w.values) if (textLike(n) && !known.has(String(n).trim().toLowerCase())) warn(wp.concat("values"), `"${n}" isn't an option of '${w.param}' (${opts.map((x) => x.name).join(", ")}): it never matches`);
      });
    });
    checkConditions(layout, p, params, warn);
    const min = isNum(layout.min_resolved) ? Math.round(layout.min_resolved) : 100;
    const share = explicit ? (100 * matched) / explicit : 100;
    for (const m of missing) {
      const ref = getAt(layout, m.slice(p.length));
      if (min >= 100) err(m, `unknown parameter '${ref}': the whole layout falls back to Bitwig's page (set min_resolved to allow it)`);
      else warn(m, `unknown parameter '${ref}': the item is left out`);
    }
    for (const [m, ref] of empty) {
      if (min >= 100) err(m, `unknown parameter '${ref}': the whole layout falls back to Bitwig's page (set min_resolved to allow it)`);
      else warn(m, m.includes("roles") ? `unknown parameter '${ref}': the role is left unassigned` : `unknown parameter '${ref}': the envelope is drawn empty`);
    }
    if ((missing.length || empty.length) && min < 100 && share < min)
      err(p, `only ${Math.round(share)}% of references match this sheet (min_resolved ${min}): the layout falls back to Bitwig's page`);
  }

  // ---------- paths ----------

  function getAt(o, path) {
    for (const k of path) {
      if (o === null || o === undefined) return undefined;
      o = o[k];
    }
    return o;
  }

  // ---------- parameter sheet hints ----------

  /** "66.3 %" -> {n: 66.3, unit: "%", int: false}; null when the text isn't a number with a unit. */
  function parseText(t) {
    if (typeof t !== "string") return null;
    const m = /^\s*([+-]?(?:\d+\.?\d*|\.\d+))\s*([A-Za-z%°]*)\s*$/.exec(t.replace("−", "-"));
    if (!m) return null;
    return { n: parseFloat(m[1]), unit: m[2], int: !/[.]/.test(m[1]), raw: t };
  }

  const UNIT_SCALE = { ms: ["ms", 1], s: ["ms", 1000], sec: ["ms", 1000], hz: ["Hz", 1], khz: ["Hz", 1000] };

  /** Two parsed ends in one unit: ms/s and Hz/kHz convert, "sec" reads as s. Null when they can't. */
  function commonUnit(a, b) {
    if (a.unit.toLowerCase() === b.unit.toLowerCase()) {
      const u = a.unit.toLowerCase() === "sec" ? "s" : a.unit;
      return { min: a.n, max: b.n, unit: u };
    }
    const ua = UNIT_SCALE[a.unit.toLowerCase()], ub = UNIT_SCALE[b.unit.toLowerCase()];
    if (!ua || !ub || ua[0] !== ub[0]) return null;
    // Keep the larger unit when both ends read well in it (5 ms .. 10 s -> ms keeps 5 exact).
    return { min: a.n * ua[1], max: b.n * ub[1], unit: ua[0] };
  }

  const round = (x, d) => {
    const f = Math.pow(10, d === undefined ? 6 : d);
    return Math.round(x * f) / f;
  };

  /**
   * ValueMap: the display value at normalised n, from lo to hi along a curve (linear, log or exp: lo × (hi/lo)^n,
   * {"pow": k}: lo + (hi − lo) × n^k), or along points [[display, normalised], ...] (interpolated, held at the ends).
   */
  function displayAt(n, lo, hi, curve, points) {
    if (Array.isArray(points) && points.length >= 2) {
      const pts = points.filter((e) => Array.isArray(e) && isNum(e[0]) && isNum(e[1])).slice().sort((a, b) => a[1] - b[1]);
      if (pts.length >= 2) {
        if (n <= pts[0][1]) return pts[0][0];
        for (let i = 1; i < pts.length; i++) if (n <= pts[i][1]) {
          const [d0, n0] = pts[i - 1], [d1, n1] = pts[i];
          return d0 + ((d1 - d0) * (n - n0)) / (n1 - n0);
        }
        return pts[pts.length - 1][0];
      }
    }
    const c = typeof curve === "string" ? curve.trim().toLowerCase() : curve;
    if ((c === "log" || c === "exp") && lo > 0 && hi > 0) return lo * Math.pow(hi / lo, n);
    if (isObj(c) && isNum(c.pow) && c.pow > 0) return lo + (hi - lo) * Math.pow(n, c.pow);
    return lo + (hi - lo) * n;
  }

  /** A value in the parameter's own unit at normalised n, for a curve. */
  function curveAt(min, max, n, curve) {
    if (curve === "log") return min * Math.pow(max / min, n);
    return min + (max - min) * n;
  }

  /**
   * What the sheet says about one parameter, as hints the user may act on; nothing is decided.
   * Returns {unreliable, noAnswer, currentOnly, toggle, integers: {from, to, count}|null, values: {min,max,unit}|null,
   * curveNote, stepped, notes: [text]}. currentOnly: the sheet's "texts": "current_only" (the plug-in answers every
   * text request with its current text, so its texts at 0 and 1 are unknown and written as null).
   */
  function paramHints(p) {
    const h = { unreliable: false, noAnswer: false, currentOnly: false, toggle: false, integers: null, values: null, curve: null, stepped: false, notes: [] };
    if (!p) return h;
    if (p.texts === "current_only") {
      h.currentOnly = true;
      h.notes.push("The plug-in only reports its current text for this parameter, so its range can't be read from the sheet: check its values in Bitwig.");
    } else if (p.min_text === null || p.max_text === null || p.min_text === undefined || p.max_text === undefined) {
      h.noAnswer = true;
      h.notes.push("The plug-in didn't answer for its texts at 0 or 1: check it in Bitwig.");
    } else if (p.min_text === p.max_text) {
      h.unreliable = true;
      h.notes.push(`Texts at 0 and 1 are both "${p.min_text}": the plug-in's text isn't reliable (late or not asked). Check it in Bitwig; "refresh": "settle" and a values mapping usually help.`);
    }
    if (p.steps > 0) {
      h.stepped = true;
      if (p.steps === 2) h.toggle = true;
      h.notes.push(p.steps === 2 ? "Two steps: a toggle fits." :
        `${p.steps} steps${(p.step_names || []).length ? " with names" : ""}: a dropdown or stepped knob shows them without choices.`);
      return h;
    }
    if (h.unreliable || h.noAnswer || h.currentOnly) return h;
    const a = parseText(p.min_text), b = parseText(p.max_text);
    const onOff = /^(off|on)$/i;
    if ((a && b && a.unit === "" && b.unit === "" && a.n === 0 && b.n === 1) ||
      (onOff.test(p.min_text.trim()) && onOff.test(p.max_text.trim()) && p.min_text.trim().toLowerCase() !== p.max_text.trim().toLowerCase())) {
      h.toggle = true;
      h.notes.push(`Ends are exactly ${p.min_text} and ${p.max_text}: if it is an on/off switch, a toggle fits (check in Bitwig that it only ever sits at 0 or 1).`);
      return h;
    }
    if (a && b && a.int && b.int && a.unit === "" && b.unit === "" && Math.abs(b.n - a.n) >= 2 && Math.abs(b.n - a.n) <= 64) {
      const count = Math.abs(b.n - a.n) + 1;
      h.integers = { from: a.n, to: b.n, count, unit: a.unit };
      let fit = "";
      const t = parseText(p.text);
      if (t && t.int && isNum(p.value)) {
        const expect = a.n + (b.n - a.n) * p.value;
        fit = Math.abs(expect - t.n) < 0.5 ? ` The current value (${round(p.value, 4)} → "${p.text}") fits evenly spaced steps.` :
          ` The current value (${round(p.value, 4)} → "${p.text}") doesn't fit evenly spaced steps: check it.`;
      }
      h.notes.push(`Continuous, but its texts are whole numbers ${a.n} to ${b.n}: probably ${count} choices. A dropdown or a stepped knob may fit.${fit}`);
    }
    if (a && b && !h.integers) {
      const v = commonUnit(a, b);
      if (v && v.min !== v.max) {
        h.values = { min: round(v.min), max: round(v.max), unit: v.unit };
        const t = parseText(p.text);
        if (t && isNum(p.value) && p.value > 0.02 && p.value < 0.98) {
          const tv = commonUnit(t, t) && commonUnit(a, t) ? commonUnit(a, t).max : null;
          if (tv !== null) {
            const lin = curveAt(v.min, v.max, p.value, "linear");
            const fits = [`linear gives ${fmt(lin)}`];
            let best = Math.abs(lin - tv) <= Math.max(Math.abs(tv) * 0.03, 0.02 * Math.abs(v.max - v.min)) ? "linear" : null;
            if (v.min > 0 && v.max > 0) {
              const lg = curveAt(v.min, v.max, p.value, "log");
              fits.push(`log gives ${fmt(lg)}`);
              if (!best && Math.abs(lg - tv) <= Math.abs(tv) * 0.03) best = "log";
            }
            h.curve = best;
            h.notes.push(`At its current value ${round(p.value, 4)} the text is "${p.text}" (${fmt(tv)}${v.unit ? " " + v.unit : ""}); ${fits.join(", ")}` +
              (best ? `: "${best}" fits.` : ": neither fits; try points."));
          }
        }
      } else if (!v) {
        h.notes.push(`Ends "${p.min_text}" and "${p.max_text}" aren't in one unit the designer can read.`);
      }
    } else if (!a || !b) {
      if (/[-−]\s*∞|-inf/i.test(p.min_text + p.max_text)) h.notes.push(`An end is "-∞": a min/max mapping can't express it; use points, or leave typing to the plug-in.`);
    }
    return h;
  }

  function fmt(x) {
    const a = Math.abs(x);
    return String(a >= 100 ? round(x, 1) : a >= 1 ? round(x, 3) : round(x, 4));
  }

  /** Dropdown choices for whole-number texts from..to: [["0", 0], ["1", 0.034483], ...]. */
  function integerChoices(from, to, unit) {
    const out = [];
    const count = Math.abs(to - from);
    for (let i = 0; i <= count; i++) {
      const n = from + Math.sign(to - from) * i;
      out.push([String(n) + (unit ? " " + unit : ""), round(i / count)]);
    }
    return out;
  }

  // ---------- JSON writer ----------

  const BLOCK_KEYS = new Set(["columns", "items", "pages", "footer", "layouts", "row", "canvas"]);

  /**
   * Writes JSON the way the hand-written layouts are: short objects and lists on one line
   * ("{ "knob": "Mix", "size": 34 }"), longer ones over several lines, lists of items always so.
   */
  function stringify(value, width) {
    width = width || 140;
    const inline = (v) => {
      if (Array.isArray(v)) return v.length === 0 ? "[]" : "[" + v.map(inline).join(", ") + "]";
      if (isObj(v)) {
        const ks = Object.keys(v);
        return ks.length === 0 ? "{}" : "{ " + ks.map((k) => JSON.stringify(k) + ": " + inline(v[k])).join(", ") + " }";
      }
      return JSON.stringify(v === undefined ? null : v);
    };
    const containsBlock = (v) => isObj(v) && Object.keys(v).some((k) => BLOCK_KEYS.has(k) && Array.isArray(v[k]) && v[k].length && v[k].some(isObj));
    const write = (v, indent, keyLen, forceBlock) => {
      const one = inline(v);
      if (!forceBlock && !containsBlock(v) && indent.length + keyLen + one.length <= width) return one;
      const next = indent + "  ";
      if (Array.isArray(v)) {
        if (v.length === 0) return "[]";
        if (!v.some(isObj) && v.every((e) => !Array.isArray(e) || inline(e).length <= 40)) {
          // numbers, text or short pairs ([name, value]): wrapped like words
          const lines = [];
          let line = "";
          for (const e of v.map(inline)) {
            if (line && next.length + line.length + e.length + 2 > width) { lines.push(line + ","); line = ""; }
            line += (line ? ", " : "") + e;
          }
          lines.push(line);
          return "[\n" + lines.map((l) => next + l).join("\n") + "\n" + indent + "]";
        }
        return "[\n" + v.map((e) => next + write(e, next, 0, false)).join(",\n") + "\n" + indent + "]";
      }
      if (isObj(v)) {
        const ks = Object.keys(v);
        if ((ks[0] === "row" || ks[0] === "canvas") && Array.isArray(v[ks[0]]) && v[ks[0]].length) {
          // { "row": [ items, one per line ], "gap": 8 }, as layouts are written by hand
          const rest = ks.slice(1).map((k) => ", " + JSON.stringify(k) + ": " + inline(v[k])).join("");
          return "{ \"" + ks[0] + "\": [\n" + v[ks[0]].map((e) => next + write(e, next, 0, false)).join(",\n") + "\n" + indent + "]" + rest + " }";
        }
        return "{\n" + ks.map((k) => {
          const key = JSON.stringify(k) + ": ";
          const block = BLOCK_KEYS.has(k) && Array.isArray(v[k]) && v[k].some(isObj);
          return next + key + write(v[k], next, key.length, block);
        }).join(",\n") + "\n" + indent + "}";
      }
      return one;
    };
    return write(value, "", 0, true) + "\n";
  }

  /** Deep equality with key order ignored; numbers compared as numbers. */
  function sameJson(a, b) {
    if (Array.isArray(a)) return Array.isArray(b) && a.length === b.length && a.every((x, i) => sameJson(x, b[i]));
    if (isObj(a)) {
      if (!isObj(b)) return false;
      const ka = Object.keys(a).sort(), kb = Object.keys(b).sort();
      return sameJson(ka, kb) && ka.every((k) => sameJson(a[k], b[k]));
    }
    return a === b;
  }

  /** Whether two objects list their keys in the same order, all the way down. */
  function sameKeyOrder(a, b) {
    if (Array.isArray(a)) return Array.isArray(b) && a.every((x, i) => sameKeyOrder(x, b[i]));
    if (isObj(a)) {
      const ka = Object.keys(a), kb = Object.keys(b || {});
      return ka.join("\u0000") === kb.join("\u0000") && ka.every((k) => sameKeyOrder(a[k], b[k]));
    }
    return true;
  }

  /** Whether a parsed JSON value is a parameter sheet. */
  function isSheet(o) {
    return isObj(o) && o.sheet === "plugin-panels-parameter-sheet" && Array.isArray(o.parameters);
  }

  root.PPB = {
    KINDS, PAGE_PIECES, PAGE_CHOOSERS, pageAction, pageButtons, chooserOf, KNOB_SIZES, REFRESH, TYPING, PRESSES, FORMATS, FORMAT_KEYS, displayAt, METER_STYLES, KNOB_STYLES, FONTS, COLOURS, BUTTON_STYLES,
    LAYOUT_KEYS, PAGE_KEYS, COLUMN_KEYS, ITEM_KEYS, VALUES_KEYS, KIND_KEYS, COMMON_ITEM_KEYS,
    isObj, isNum, has, kindOf, setKey, orderFor, validate, resolveRef, resolveLayout, walkItems, isAuto, getAt,
    ENVELOPE_KEYS, ENVELOPE_SCALES, envelopeSegments, viewRoles, roleRef, roleUnits, EQ3, VIEW_SCALES, MODE_TARGETS, STRIPE_HEIGHT, TOOLBAR_PARTS, TOOLBAR_PIECES, BAR_SIZE, BAR_GAP, BAR_ORDER, BAR_ENTRIES, BAR_TINT, MODE_MIX, expandOrder, heightIgnored, isVertical, NUMBER_LOOKS, TEXT_ALIGNS, DIRECTIONS, DROPDOWN_STYLES, OPTION_STYLES, OPTION_SPACING, OPTION_WIDTH, toolbarParts, currentMode, modeTargets, hasStripe, envelopePoints, displayValue,
    COND_OPS, COND_KEYS, conditionOf, conditionHolds, conditionKind, conditionScale, conditionWords, ruleOf, ruleHolds, handDown, conditionState, walkConditions, optionAt,
    optionsOf, parseText, paramHints, snapMode, snapProblems, integerChoices, stringify, sameJson, sameKeyOrder, isSheet, matchesPlugin, round,
  };
})(typeof window !== "undefined" ? window : globalThis);
