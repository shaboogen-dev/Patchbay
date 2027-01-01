/*
 * Framework: Shell's Shell-control kit: the preview. It builds the same tree of boxes the framework builds
 * (Panels.java: Builder.build, columns, add, widget, knob, cell, ...) with the same sizes and rules, in
 * layout units (1 CSS px = 1 unit; the page scales it to Bitwig's UI scale). Sizes that come from
 * Bitwig's theme, and the controls themselves (knob, dropdown, meter, envelope, ...), are the shared editor core's
 * (EditorCore.theme, EditorCore.draw).
 *
 * Bitwig's boxes (dWb) used by the framework: a vertical (qFI) or horizontal (ELS) list with a spacing
 * (TMF; BOX_GAP when not set) that places every child by the box's own cross alignment (UNj; start when
 * not set). Children keep their own size. The one box drawn here that doesn't set it is pageView()'s, of the
 * columns, the footer gap and the footer row.
 * heights() counts what Bitwig makes of the same boxes in whole pixels; the drawing itself doesn't round.
 * Every element carries data-path, the JSON path of the node it shows, for selecting it.
 */
(function (root) {
  "use strict";
  const PPB = root.PPB, TH = root.EditorCore.theme, draw = root.EditorCore.draw;
  const { isObj, isNum, kindOf } = PPB;

  // [framework] Panels.java constants, as TH.framework holds them (a theme sheet's "framework" replaces them):
  // padding, layout_gap, row_gap 4, column_gap 2, page_gap 3 (page.TMF), title_gap 8, tab_gap 2,
  // line_gap 1 (box.TMF(1) in knob, cell, dropdownBox, value), background_padding 2, icon_size 17, divider_width 1,
  // bar 13 x 56, level 4 x 56 (two, 1 apart), envelope 120 x 50.
  const F = () => TH.framework;
  const BOX_GAP = 2; // dWb's own default gap (dWc.MIO), between two children that aren't empty [Bitwig's class; VintageVerb's 190 units in Bitwig's log need it]
  const ENV_MARGIN = 2, ENV_DOT = 2, ENV_LINE = 1.5; // EnvelopeDisplay: MARGIN, DOT, line width 1.5 units

  const { font, colour } = TH;

  // ---------- DOM helpers ----------

  function box(vertical, spacing, align, path) {
    const e = document.createElement("div");
    e.className = vertical ? "pb pb-v" : "pb pb-h";
    e.style.gap = (spacing || 0) + "px";
    e.style.alignItems = align === undefined || align < 0 ? "flex-start" : align === 0.5 ? "center" : align >= 1 ? "flex-end" : "flex-start";
    if (path) e.dataset.path = JSON.stringify(path);
    return e;
  }

  function el(cls, path, style) {
    const e = document.createElement("div");
    e.className = cls;
    if (path) e.dataset.path = JSON.stringify(path);
    if (style) e.setAttribute("style", style);
    return e;
  }

  /** A text label: always its whole text (style(): label.a_(OpO.cfM())), one line of its font's height. */
  const label = draw.text;

  /** fixLine(): a line of a fixed width and/or height with the text centred in it; the label itself when neither. */
  const fixLine = draw.fixed;

  /** Bitwig's plug-in knob in a w x h box, with the theme's geometry for its size and the knob style's colours. */
  const knobSvg = draw.knob;

  /**
   * knob_arc: the mode colour on the value arc only (Bitwig's knob takes the arc colour in dNv.JqA(): the
   * knob's own colour, or the style's value_color; the framework sets both). The track, stroke ring, body and
   * pointer stay the knob style's; an unmapped mode keeps the style's value_color. [to confirm in Bitwig]
   */
  function arcFor(B, style) {
    return B.mode.on("knob_arc") ? Object.assign({}, style || {}, { arc: B.mode.tint("knob_arc", (style && style.arc) || TH.defaults.knobArc) }) : style;
  }

  const mix = draw.mix; // ModeColours.mix

  // ---------- the designer ----------

  /**
   * ctx: {layout, sheet, page, selected (path key), problems (Map key -> level)}.
   * Returns {node, body, page, pages, width, layoutHeight, toolbar}.
   */
  function render(ctx) {
    const L = ctx.layout;
    const params = (ctx.sheet && ctx.sheet.parameters) || [];
    const B = {
      L, params, resolved: PPB.resolveLayout(L, params), views: (ctx.sheet && Array.isArray(ctx.sheet.custom_views)) ? ctx.sheet.custom_views : [],
      texts: {
        title: [L.title_font, L.title_color], header: [L.header_font, L.header_color],
        label: [L.label_font, L.label_color], value: [L.value_font, L.value_color],
      },
      sizes: { header: L.header_height, label: L.label_height, value: L.value_height },
      cellWidth: 0, aligner: null,
      // mode colours (Panels.tinted / ModeColours): the current mode's colour on the parts the layout names
      mode: null,
    };
    // the sheet's plug-in when the layout matches it, else the layout's own name
    const sheetFits = ctx.sheet && ctx.sheet.plugin && isObj(L.match) && PPB.matchesPlugin(L.match, ctx.sheet.plugin);
    const plugin = sheetFits ? ctx.sheet.plugin : { name: (L.match && L.match.name) || "Plug-in", format: (L.match && L.match.format) || "" };
    const usePages = Array.isArray(L.pages);
    const pages = usePages ? L.pages : [{ columns: L.columns, footer: L.footer }];
    const pageIndex = Math.max(0, Math.min(ctx.page || 0, pages.length - 1));
    B.condition = (node, o) => { // Conditional: hidden, it keeps its space; greyed out, Bitwig's disabled look
      const state = params.length ? PPB.conditionState(L, params, o) : null;
      if (state) node.classList.add("pv-" + state);
      return node;
    };
    B.pages = pages; B.shown = pageIndex; // page buttons: which page is lit
    const base = usePages ? ["pages", pageIndex] : [];
    const D = TH.defaults;

    // Bitwig's device: left strip, then the plug-in body (approximate chrome, not part of the layout)
    const device = draw.device(plugin.name.toUpperCase(), TH.sizes.strip);

    const MC = PPB.currentMode(L, params, ctx.mode);
    // ModeColours: the current mode's colour for a target (a mode not in the map, or a target its colours leave
    // out: none), mixed into the part's own colour by the target's mix (background_tint 0.12, toolbar 0.25, else 1)
    const modeFor = (t) => (MC ? colour(MC.colourFor(t)) : null);
    B.mode = {
      on: (t) => !!modeFor(t),
      tint: (t, own) => { const c = modeFor(t); if (!c) return own; const a = MC.mixFor(t); return own && a < 1 ? mix(own, c, a) : c; },
    };
    // background_tint: the layout's background with 12% of the mode colour (Panels.BACKGROUND_TINT)
    const bodyBg = colour(L.background) ? B.mode.tint("background_tint", colour(L.background)) : D.body;
    const body = el("pv-body", [], `background:${bodyBg}`);
    const width = isNum(L.width) && Math.round(L.width) > 0 ? Math.round(L.width) : fixedWidth(L, pages);
    // Panels: the body is the layout's width plus the right-hand bar (size + gap)
    if (width > 0) body.style.width = width + PPB.toolbarParts(L).barWidth + "px";
    device.append(body);
    // Bitwig's toolbar (PanelHooks): Parameters and Programs tabs, sidechain, outputs, search, then the
    // container button (the arrow), which no option removes. Programs, sidechain and outputs only show for a
    // plug-in that has them: drawn faint, as the designer can't know.
    const parts = PPB.toolbarParts(L);
    const toolbar = parts.row && !parts.right; // the row on top
    if (toolbar) {
      const tb = el("pv-toolbar", ["#toolbar"], `height:${TH.sizes.toolbar}px`); // the Outline's Toolbar entry
      const piece = (cls, title) => { const e = el(cls); e.title = title; tb.append(e); };
      if (parts.parameters) piece("pv-tbicon", parts.pages ? "Parameters tab" : "Parameters tab: kept while sidechain or outputs stays");
      if (parts.programs) piece("pv-tbtab maybe", "Programs tab (only for a plug-in with programs)");
      if (parts.sidechain) piece("pv-tbbtn maybe", "Sidechain (only for a plug-in with a sidechain input)");
      if (parts.outputs) piece("pv-tbbtn maybe", "Outputs (only for a plug-in with several outputs)");
      if (parts.pagePieces.length && pages.length > 1) tb.append(pagePieces(L, parts.pagePieces, pages, pageIndex, false)); // PanelHooks.rowPagePieces: before the search field
      if (parts.search) {
        const s = el("pv-search", null, `background:${D.search}`);
        s.innerHTML = '<span class="pv-mag">⌕</span><span class="grow"></span><span class="pv-x">×</span>';
        tb.append(s);
      } else tb.append(el("grow")); // a filler keeps the arrow at the right
      tb.append(containerButton());
      body.append(tb);
    }

    // build(): padding, then the page: title line, the pages (only the shown one takes space); nothing under them
    const pad = padding(L);
    // ModeColours.Striped: the stripe along the top of the padded page, the top padding grown by its height
    const st = PPB.hasStripe(L) ? (isObj(L.stripe) ? L.stripe : {}) : null;
    const stripeH = st ? (isNum(st.height) ? Math.round(st.height) : PPB.STRIPE_HEIGHT) : 0;
    const padded = el("pv-padded", ["#layout"], `padding:${pad[2] + stripeH}px ${pad[1]}px ${pad[3]}px ${pad[0]}px`);
    if (st) {
      const own = st.color ? colour(st.color) : colour("Knob Value Color") || D.knobArc;
      const s = el("pv-stripe", null, `height:${stripeH}px;background:${B.mode.tint("stripe", own) || "transparent"}`);
      padded.append(s);
    }
    const page = box(true, F().page_gap);
    let top = null;
    const choose = pages.length > 1 && PPB.chooserOf(L) !== "none"; // Layouts: left out, no chooser beside page buttons or page pieces
    if (L.title !== false || choose || !parts.row) {
      top = box(false, F().title_gap, 0.5);
      top.classList.add("pv-titleline");
      if (L.title !== false) {
        const f = font(B.texts.title[0], "Default");
        top.append(label(plugin.name, f, colour(B.texts.title[1]) || D.title));
      }
      if (choose) top.append(chooser(L, pages, pageIndex));
      if (!parts.row) { // Panels.build(): a filler, then the container button at the line's right end
        top.style.alignSelf = "stretch";
        top.append(el("grow pv-titlefill"), containerButton());
      }
      page.append(top);
    }
    const pg = isObj(pages[pageIndex]) ? pages[pageIndex] : {};
    const view = pageView(B, pg, base);
    page.append(view);
    padded.append(page);
    if (parts.right) { // the shell and, beside it, the bar down the right edge
      const main = el("pv-main", null, `gap:${parts.gap}px`); // the shell, (a divider,) the bar, gap apart
      const view = ctx.view && ctx.view !== "layout" ? ctx.view : null; // another mode: its page in place of the layout
      // the pages' area beside the bar: the layout, or another mode's page over it (the device keeps one width)
      const area = el("pv-pagesarea");
      area.append(padded);
      if (view) { padded.style.visibility = "hidden"; area.append(otherView(view, params)); }
      main.append(area);
      if (parts.divider) main.append(el("pv-divider", null, `width:1px;background:${B.mode.tint("divider", TH.defaults.divider)}`));
      main.append(rightBar(parts, B, ctx.view || "layout", pages, pageIndex));
      body.append(main);
    } else body.append(padded);
    mark(device, ctx);
    const viewing = parts.right && ctx.view && ctx.view !== "layout" ? ctx.view : null;
    // the page's own canvas (a page of columns and rows): its section backgrounds are the body's to paint (edgeFills)
    const own = Array.isArray(pg.columns) && pg.columns.length === 1 && isObj(pg.columns[0]) && Array.isArray(pg.columns[0].items) && pg.columns[0].items.length === 1 && isObj(pg.columns[0].items[0]) && pg.columns[0].items[0].canvas !== undefined;
    const edges = own ? { canvas: view.classList.contains("pv-canvas") ? view : view.querySelector(".pv-canvas"), top: !top,
      bottom: !(Array.isArray(pg.footer) && pg.footer.length), rightToBody: !parts.right, topToBody: !toolbar } : null;
    return { node: device, body, padded, page: pageIndex, pages: pages.length, toolbar, titleLine: top, view, viewing, edges };
  }

  /**
   * SectionEdges: the body paints the page's section backgrounds, and one whose section touches the layout's edge runs
   * out through the layout's padding and Bitwig's edge to the body's edge on that side (top: not under a title line,
   * to the shell's top under the toolbar row; right: to the shell's right beside a right-hand bar; bottom: not over a
   * footer). Drawn under everything in the body, once the preview is on the page (it measures the canvas); the
   * canvas's own boxes stay, unseen, for the editor's measurements.
   */
  function edgeFills(res) {
    const E = res && res.edges;
    if (!E || !E.canvas || !E.canvas.isConnected) return;
    const fills = [...E.canvas.querySelectorAll(":scope > .pv-sectionfill")];
    if (!fills.length) return;
    const body = res.body, b = body.getBoundingClientRect(), k = b.width / body.offsetWidth || 1;
    const area = res.padded.getBoundingClientRect(); // the shell: its right beside a bar, its top under the toolbar row
    const layer = el("pv-edgefills");
    for (const f of fills) {
      const r = f.getBoundingClientRect(), s = f.dataset.sides || "";
      const x0 = (r.left - b.left) / k, x1 = (r.right - b.left) / k, y0 = (r.top - b.top) / k, y1 = (r.bottom - b.top) / k;
      const rightOut = !s.includes("r") ? false : E.rightToBody ? true : (area.right - b.left) / k;
      const topOut = s.includes("t") && E.top ? (E.topToBody ? 0 : (area.top - b.top) / k) : null;
      const left = s.includes("l") ? 0 : x0, top = topOut === null ? y0 : topOut;
      let css = `left:${left}px;top:${top}px;`;
      css += rightOut === true ? "right:0;" : `width:${(rightOut === false ? x1 : rightOut) - left}px;`;
      css += s.includes("b") && E.bottom ? "bottom:0;" : `height:${y1 - top}px;`;
      const x = el("pv-edgefill" + (f.classList.contains("pv-unknown-colour") ? " pv-unknown-colour" : ""), null, css + `background:${f.style.background}`);
      layer.append(x);
      f.style.visibility = "hidden";
    }
    body.prepend(layer);
  }

  /**
   * PanelHooks.bar: the toolbar's buttons in a bar down the right edge, `size` wide, in the layout's `order`
   * (spacers take the spare height; without one, `align` places the stack), `gap` apart, with `gap` above the
   * first and under the last, on the bar's own `background` (25% of the mode colour mixed in with the mode
   * target "toolbar"). The Parameters tab kept by its rule goes first; the container button is always shown,
   * at the end when the order leaves it out. Programs, sidechain and outputs are drawn faint: Bitwig shows
   * them only for a plug-in that has them.
   */
  function rightBar(parts, B, view, pages, shown) {
    const bg = colour(parts.background);
    const fill = bg ? B.mode.tint("toolbar", bg) : null; // an unmapped mode: the bar's own background
    const bar = el("pv-rightbar", ["#toolbar"], `width:${parts.size}px;gap:${parts.gap}px;padding:${parts.gap}px 0;` + (fill ? `background:${fill};` : ""));
    const btn = (cls, title, text, v) => {
      const b = el("pv-barbtn " + cls + (v && v === view ? " lit" : ""), null, `width:${parts.size}px;height:${parts.size}px`);
      b.title = title + (parts.style ? ` (style ${parts.style})` : "") + (v ? " — click to preview" : "");
      if (v) b.dataset.view = v;
      if (text) b.textContent = text;
      bar.append(b);
    };
    const order = parts.order.slice();
    if (!order.includes("container")) order.push("container");
    if (parts.forcedLayout) order.unshift("layout"); // the way back to the layout: first
    const spacers = order.includes("spacer");
    if (!spacers && parts.align !== "top") bar.append(el("grow")); // center, bottom: room above
    for (const e of order) {
      if (e === "spacer") bar.append(el("grow"));
      else if (e === "layout") btn("tab", parts.modes ? "Layout mode: the layout" : "Bitwig's Parameters tab", "", "layout");
      else if (e === "list" && parts.showList) btn("list", "List mode: Bitwig's full parameter list, with its search field", "≡", "list");
      else if (e === "programs" && parts.showPrograms) btn("maybe", "Programs tab (only for a plug-in with programs)", "", "programs");
      else if (e === "sidechain" && parts.showSidechain) btn("maybe", "Sidechain (only for a plug-in with a sidechain input)", "", "sidechain");
      else if (e === "outputs" && parts.showOutputs) btn("maybe", "Outputs (only for a plug-in with several outputs)", "", "outputs");
      else if (e === "container") btn("arrow", "Bitwig's container button: the plug-in's FX container (always shown)", "→");
      else if (e === "page_pieces" && parts.pagePieces.length && pages.length > 1) { // PanelHooks.barPagePieces: arrows, and a numbered button per page
        for (const piece of parts.pagePieces) {
          const one = (text, to, title, on) => {
            const b = el("pv-barbtn" + (on ? " lit" : ""), ["pages", to], `width:${parts.size}px;height:${parts.size}px`);
            b.textContent = text;
            b.title = title;
            bar.append(b);
          };
          if (piece === "previous") one(ARROW.previous, Math.max(0, shown - 1), "Previous page (the toolbar's page pieces)");
          else if (piece === "next") one(ARROW.next, Math.min(pages.length - 1, shown + 1), "Next page (the toolbar's page pieces)");
          else if (piece === "tabs") pages.forEach((pg, i) => one(String(i + 1), i, String((pg && pg.name) || `Page ${i + 1}`), i === shown));
        }
      }
    }
    if (!spacers && parts.align !== "bottom") bar.append(el("grow")); // top, center: room below
    return bar;
  }

  /**
   * Another page in place of the layout (the bar's modes): List (Bitwig's search field over its full
   * parameter list), Programs, sidechain or outputs (Bitwig's own pages, sketched). Not Bitwig's drawing.
   */
  function otherView(view, params) {
    // like Bitwig's list, it has no width of its own: it fills the pages' area beside the bar (the device keeps its width)
    const v = el("pv-otherview");
    if (view === "list") {
      const s = el("pv-search", null, `background:${TH.defaults.search};margin:4px`);
      s.innerHTML = '<span class="pv-mag">⌕</span><span class="grow"></span>';
      v.append(s);
      for (const p of params.slice(0, 9)) {
        v.append(draw.slider({ name: p.name, amount: isNum(p.value) ? p.value : 0, text: p.text, style: `margin:0 4px;height:${TH.sizes.row}px;`, font: font("", "Small") }));
      }
      if (!params.length) v.append(Object.assign(el("pv-empty"), { textContent: "Bitwig's parameter list (load the sheet to see it)" }));
    } else v.append(Object.assign(el("pv-empty"), { textContent: { programs: "Bitwig's Programs page", sidechain: "Bitwig's sidechain page", outputs: "Bitwig's outputs page" }[view] || view }));
    return v;
  }

  /** Bitwig's FX container button (the arrow) [approx size: Bitwig's row height]. */
  function containerButton() {
    const b = el("pv-arrow", null, `height:${TH.sizes.row}px;min-width:${TH.sizes.row * 0.8}px`);
    b.textContent = "→";
    b.title = "Bitwig's container button: the plug-in's FX container (always shown)";
    return b;
  }

  /** A dropdown style's look [approx: Bitwig draws each style from its theme; the designer suggests it]. */
  function dropdownStyleClass(style) {
    const s = String(style || "").trim().toLowerCase();
    if (!s || s === "default") return "";
    if (s.startsWith("borderless")) return " dd-borderless" + (s.includes("accent") ? " dd-accent" : "");
    if (s === "plain" || s === "flat") return " dd-flat";
    if (s === "underline") return " dd-underline";
    if (s === "stepper") return " dd-stepper";
    return "";
  }

  function padding(L) {
    if (Array.isArray(L.padding) && L.padding.length === 4) return L.padding.map((n) => Math.round(n));
    if (isNum(L.padding)) return [0, 0, 0, 0].map(() => Math.round(L.padding));
    return [F().padding, F().padding, F().padding, F().padding];
  }

  /** fixedWidth(): with every column of every page fixed, columns + gaps + left and right padding; else 0. */
  function fixedWidth(L, pages) {
    const gap = isNum(L.gap) ? Math.round(L.gap) : F().layout_gap;
    let widest = 0;
    for (const p of pages) {
      const cols = (isObj(p) && Array.isArray(p.columns)) ? p.columns : [];
      let w = 0;
      for (const c of cols) {
        if (!isObj(c) || !(isNum(c.width) && Math.round(c.width) > 0)) return 0;
        w += Math.round(c.width);
      }
      w += gap * Math.max(0, cols.length - 1);
      widest = Math.max(widest, w);
    }
    const pad = padding(L);
    return widest + pad[0] + pad[1];
  }

  const ARROW = { previous: "◂", next: "▸" }; // Bitwig's stepper_arrow_left / _right (drawn as text: no copies of its files)

  /**
   * The toolbar's page pieces (PageButtons.piece), one group, the tabs' gap apart: the previous and next arrows,
   * the page tabs (lit: the one shown), the page menu. Clicking one shows that page in the preview.
   */
  function pagePieces(L, list, pages, shown, numbered) {
    const g = box(false, F().tab_gap, 0.5);
    g.classList.add("pv-pagepieces");
    for (const piece of list) {
      if (piece === "previous" || piece === "next") {
        const to = piece === "previous" ? Math.max(0, shown - 1) : Math.min(pages.length - 1, shown + 1);
        const b = el("pv-button pv-arrow", ["pages", to], `height:${TH.sizes.row}px;width:${TH.sizes.row}px;` + font("", "Default").css);
        b.textContent = ARROW[piece];
        b.title = piece === "previous" ? "Previous page" : "Next page";
        g.append(b);
      } else if (piece === "tabs") {
        pages.forEach((p, i) => {
          const b = el("pv-button" + (i === shown ? " on" : ""), ["pages", i], `height:${TH.sizes.row}px;` + font("", "Default").css);
          b.textContent = numbered ? String(i + 1) : String((p && p.name) || i + 1);
          g.append(b);
        });
      } else if (piece === "menu") {
        const d = dropdownFace(String((pages[shown] && pages[shown].name) || shown + 1), 0, 0);
        d.dataset.path = JSON.stringify(["pages", shown]);
        g.append(d);
      }
    }
    return g;
  }

  /**
   * A page button (Panels.pageButton): Bitwig's push button with its stepper arrow for the previous or next page,
   * or its toggle button for page n, lit while that page shows, with the page's name (or number). A label's text
   * or icon replaces the arrow or the name. Bitwig's row height; as wide as what it shows unless given a width.
   */
  function pageButton(B, item, shown, pages) {
    const a = PPB.pageAction(item.page), style = String(item.style || "");
    const icon = isObj(item.label) && item.label.icon, s = icon && isNum(item.label.size) ? item.label.size : F().icon_size;
    const own = item.label === false ? "" : typeof item.label === "string" ? item.label : isObj(item.label) && typeof item.label.text === "string" ? item.label.text : null;
    const pg = isNum(a) ? pages[a - 1] : null;
    const text = a === "previous" || a === "next" ? (own !== null ? own : icon ? null : ARROW[a]) : own !== null ? own : icon ? null : String((pg && pg.name) || a || "?");
    const node = draw.toggle(text === null ? draw.icon(s) : text, {
      on: isNum(a) && a - 1 === shown, height: isNum(item.height) ? Math.round(item.height) : TH.sizes.row,
      width: isNum(item.width) ? Math.round(item.width) : a === "previous" || a === "next" ? TH.sizes.row : undefined,
      font: font(item.font || "", "Default"), cls: (/borderless/i.test(style) ? " borderless" : "") + (/pill/i.test(style) ? " pill" : ""),
    });
    node.title = a === "previous" ? "Previous page" : a === "next" ? "Next page" : isNum(a) ? `Go to page ${a}` + (pg && pg.name ? ` (${pg.name})` : "") : "A page button without a page";
    if (a === null) node.classList.add("pv-missing");
    return node;
  }

  /** chooser(): Bitwig's toggle buttons, 2 apart, Bitwig's row height; or its dropdown. */
  function chooser(L, pages, shown) {
    if (String(L.page_chooser || "tabs").trim().toLowerCase() === "dropdown") {
      const d = dropdownFace(String((pages[shown] && pages[shown].name) || ""), 0, 0);
      d.dataset.path = JSON.stringify(["pages", shown]);
      return d;
    }
    const tabs = box(false, F().tab_gap, -1);
    pages.forEach((p, i) => {
      const b = el("pv-button" + (i === shown ? " on" : ""), ["pages", i], `height:${TH.sizes.row}px;` + font("", "Default").css);
      b.textContent = String((p && p.name) || "");
      b.dataset.page = String(i);
      tabs.append(b);
    });
    return tabs;
  }

  /** pageView(): the columns; with a footer, a vertical box (its gap Bitwig's default) of the columns, the footer gap and the footer row. */
  function pageView(B, pg, base) {
    const columns = columnsView(B, pg, base);
    const footer = Array.isArray(pg.footer) ? pg.footer : [];
    if (!footer.length) return columns;
    const view = box(true, BOX_GAP);
    view.append(columns);
    if (isNum(B.L.footer_gap) && B.L.footer_gap > 0) view.append(el("pv-spacer pv-footergap", null, `width:1px;height:${Math.round(B.L.footer_gap)}px`));
    const fp = base.concat("footer");
    const row = box(false, isNum(B.L.gap) ? Math.round(B.L.gap) : F().layout_gap, 0.5, fp);
    row.classList.add("pv-footerrow");
    const outer = B.cellWidth;
    B.cellWidth = 0;
    footer.forEach((it, i) => add(B, row, it, true, fp.concat(i)));
    B.cellWidth = outer;
    view.append(row);
    return view;
  }

  /** columns(): a row of columns, gaps as spacers, a divider in the middle of its gap; every column the full height. */
  function columnsView(B, pg, base) {
    const L = B.L, D = TH.defaults;
    const cp = base.concat("columns");
    const row = box(false, 0, -1, cp);
    row.classList.add("pv-columnsrow");
    row.style.alignItems = "stretch"; // TtY(true)
    const cols = Array.isArray(pg.columns) ? pg.columns : [];
    const gap = isNum(L.gap) ? Math.round(L.gap) : F().layout_gap;
    const headers = cols.some((c) => isObj(c) && c.header !== undefined && String(c.header) !== "");
    cols.forEach((c, i) => {
      if (!isObj(c)) return;
      if (i > 0) {
        if (c.divider === true || L.dividers === true) {
          const before = Math.max(0, Math.floor((gap - F().divider_width) / 2));
          row.append(el("pv-spacer", null, `width:${before}px`));
          const dv = el("pv-divider", null, `width:${F().divider_width}px;background:${B.mode.tint("divider", D.divider)}`);
          dv.dataset.col = String(i); // the divider before column i (Release all reads where it stands)
          row.append(dv);
          row.append(el("pv-spacer", null, `width:${Math.max(0, gap - F().divider_width - before)}px`));
        } else row.append(el("pv-spacer", null, `width:${gap}px`));
      }
      const path = cp.concat(i);
      const outerW = isNum(c.width) && Math.round(c.width) > 0 ? Math.round(c.width) : 0;
      const cpad = sides(c.padding);
      // Panels.columns(): the padding is inside the width; header, items and cells get what's left
      const width = outerW > 0 ? Math.max(1, outerW - (cpad ? cpad[0] + cpad[1] : 0)) : 0;
      const align = alignValue(c.align, ["left", "center", "right"]);
      const items = box(true, isNum(c.gap) ? Math.round(c.gap) : F().column_gap, align >= 0 ? align : width > 0 ? 0.5 : -1, path.concat("items"));
      if (width > 0) items.style.width = width + "px";
      // Panels.spacers(): a column with spacers gives them its spare height (the row of columns stretches every
      // column to the tallest, TtY(true)); its valign isn't used
      const spacers = (Array.isArray(c.items) ? c.items : []).some((it) => kindOf(it) === "spacer");
      let col = items;
      if (headers) {
        col = box(true, 0);
        const f = font(c.header_font || L.header_font, "Default");
        const h = label(c.header === undefined || String(c.header) === "" ? " " : String(c.header), f, B.mode.tint("header", colour(c.header_color || L.header_color) || D.text));
        const hd = fixLine(h, width, isNum(B.sizes.header) ? Math.round(B.sizes.header) : 0);
        hd.classList.add("pv-colheader");
        hd.dataset.col = String(i);
        col.append(hd);
        col.append(items);
        if (spacers) items.style.flex = "1 0 auto"; // col.cfM(items, 1f): the items take the spare height
      }
      col.dataset.path = JSON.stringify(path);
      col.classList.add("pv-col");
      const outer = B.cellWidth;
      B.cellWidth = width;
      (Array.isArray(c.items) ? c.items : []).forEach((it, j) => add(B, items, it, false, path.concat("items", j)));
      B.cellWidth = outer;
      let full = col;
      if (L.fill_height === true && !spacers) { // Panels.columns(): the column as tall as its row, the spare height placed by valign
        full = el("pv-tall", null, `justify-content:${({ center: "center", centre: "center", bottom: "flex-end" })[String(c.valign || "").trim().toLowerCase()] || "flex-start"}`);
        full.append(col);
      }
      const pcol = padded(full, cpad);
      if (pcol !== col) { pcol.dataset.path = col.dataset.path; pcol.classList.add("pv-col"); col.classList.remove("pv-col"); delete col.dataset.path; }
      if (full !== col && pcol === full) { full.dataset.path = col.dataset.path || full.dataset.path; }
      row.append(conditional(B, background(pcol, c.background, true), c));
    });
    return row;
  }

  /** "left"/"center"/"right" (or top/center/bottom, "centre") as 0, 0.5, 1; -1 when absent. */
  function alignValue(v, names) {
    if (v === undefined || v === null) return -1;
    const s = String(v).trim().toLowerCase();
    if (s === names[0]) return 0;
    if (s === names[1] || s === "centre") return 0.5;
    if (s === names[2]) return 1;
    return -1;
  }

  /**
   * background(): the widget filled behind with the colour (Panels.background): an item's fills its own box and takes no
   * room; a column's (`column` true) has background_padding around it. A colour the designer doesn't know is drawn hatched.
   */
  function background(node, name, column) {
    if (name === undefined || name === null || String(name).trim() === "") return node;
    const c = colour(name);
    const wrap = el("pv-bg", null, `padding:${column ? F().background_padding : 0}px;` + (c ? `background:${c}` : ""));
    if (!c) wrap.classList.add("pv-unknown-colour");
    wrap.dataset.path = node.dataset.path || "";
    if (!wrap.dataset.path) delete wrap.dataset.path;
    wrap.append(node);
    return wrap;
  }

  /** A node as its item's (or column's) conditions show it; drawn as usual where there is no layout to read (canvas()). */
  const conditional = (B, node, o) => (B.condition ? B.condition(node, o) : node);

  /** add(): an item in a column or a row; its own alignment across the box gives it a box of its own. */
  function add(B, parent, item, inRow, path) {
    if (kindOf(item) === "spacer") { // Panels.add(): a Filler that takes the parent's spare length (several share it; none: 0)
      const s = el("pv-spaceritem " + (inRow ? "pv-spacer-h" : "pv-spacer-v"), path);
      parent.append(s);
      return;
    }
    const w = widget(B, item, path);
    if (!w) return;
    w.dataset.path = JSON.stringify(path);
    const placed = conditional(B, background(w, isObj(item) ? item.background : undefined), item);
    const across = isObj(item) ? (inRow ? alignValue(item.valign, ["top", "center", "bottom"]) : alignValue(item.align, ["left", "center", "right"])) : -1;
    if (across >= 0 && kindOf(item) !== "row") placed.style.alignSelf = across === 0 ? "flex-start" : across === 0.5 ? "center" : "flex-end";
    parent.append(placed);
  }

  function widget(B, item, path) {
    if (!isObj(item)) return el("pv-bad");
    const kind = kindOf(item);
    if (!kind) return el("pv-bad");
    if (kind === "row") return rowView(B, item, path);
    if (kind === "canvas") return canvasView(B, item, path);
    if (kind === "box" || kind === "line") return el("pv-bad"); // only on a canvas
    if (kind === "meter") return meter(item);
    if (kind === "view") return customView(B, item);
    if (kind === "envelope") return envelope(B, item, path);
    if (kind === "page") return pageButton(B, item, B.shown, B.pages);
    if (kind === "text") {
      const f = font(item.font || B.L.label_font, "Default");
      return label(String(item.text), f, colour(item.color || B.L.label_color) || TH.defaults.text);
    }
    const p = B.resolved.get(path.join("/")) || null;
    if (!p && PPB.isAuto(item[kind])) return null; // an automatic item with nothing left: left out
    const node = (() => {
      switch (kind) {
        case "knob": return isNum(item.size) ? cell(B, item, p) : knob(B, item, p);
        case "dropdown": return dropdown(B, item, p);
        case "options": return options(B, item, p);
        case "toggle": return toggle(B, item, p);
        case "button": return toggle(B, item, p, true);
        case "value": return value(B, item, p);
        case "number": return number(B, item, p);
        case "slider": return PPB.isVertical(item) ? fader(B, item, p) : slider(item, p);
        default: return el("pv-bad");
      }
    })();
    if (!p && B.params.length) {
      node.classList.add("pv-missing");
      node.title = `No parameter in the sheet matches '${item[kind]}'`;
    }
    return node;
  }

  /** A row: horizontal, its gap (4), its items' valign; a fixed width shared in equal cells. */
  function rowView(B, item, path) {
    const gap = isNum(item.gap) ? Math.round(item.gap) : F().row_gap;
    const line = box(false, gap, alignValue(item.valign, ["top", "center", "bottom"]));
    line.classList.add("pv-row");
    const kids = Array.isArray(item.row) ? item.row : [];
    const outerCell = B.cellWidth, outerAligner = B.aligner;
    const rpad = sides(item.padding);
    // Panels.widget(row): its width (or its cell's), less its left and right padding, shared in equal cells
    const outerWidth = isNum(item.width) && Math.round(item.width) > 0 ? Math.round(item.width) : B.cellWidth;
    const rowWidth = outerWidth > 0 ? Math.max(1, outerWidth - (rpad ? rpad[0] + rpad[1] : 0)) : 0;
    const n = kids.filter((c) => kindOf(c) !== "spacer").length; // the cells: spacers take only what is left
    if (rowWidth > 0) line.style.width = rowWidth + "px";
    B.cellWidth = rowWidth > 0 && n > 0 ? Math.max(1, Math.floor((rowWidth - gap * (n - 1)) / n)) : 0;
    const knobs = kids.some((c) => kindOf(c) === "knob");
    const fixedKnobs = kids.every((c) => kindOf(c) !== "knob" || isNum(c.size));
    B.aligner = knobs && !fixedKnobs && item.align_knobs !== false ? [] : null;
    kids.forEach((c, i) => add(B, line, c, true, path.concat("row", i)));
    if (B.aligner && B.aligner.length) align(B.aligner);
    B.cellWidth = outerCell;
    B.aligner = outerAligner;
    if (!kids.length) line.append(Object.assign(el("pv-empty"), { textContent: "empty row" }));
    const p = padded(line, rpad);
    if (p !== line) p.classList.add("pv-row");
    return p;
  }

  /**
   * A canvas: its items at their positions, later ones over earlier ones, cut at its edge (Canvas.java). Each placed
   * item carries its path (the editor moves and sizes it); the parts inside it don't, so a click selects the item.
   */
  function canvasView(B, item, path) {
    const size = (v, least) => (isNum(v) ? Math.max(least, Math.round(v)) : least);
    const view = el("pv-canvas", null, `width:${size(item.width, 1)}px;height:${size(item.height, 1)}px`);
    const outerCell = B.cellWidth, outerAligner = B.aligner;
    B.cellWidth = 0;
    B.aligner = null;
    // dividers: every inner one with `lines`, else each column's own (its left edge); behind the items, a divider's
    // width thick from the cut on, the separator's colour
    // backgrounds (Layouts.sectionFills): each band's, column's and row's, filling its section whole, under the dividers
    // and the items; a row's over its column's over its band's; the mode colours tint them as the layout's background
    if (isObj(item.sections)) {
      const W = size(item.width, 1), H = size(item.height, 1);
      for (const f of root.EditorCore.arrange.backgrounds(item.sections, { x: 0, y: 0, w: W, h: H })) {
        const c = colour(f.colour);
        const s = el("pv-shape pv-sectionfill", null, `left:${f.x}px;top:${f.y}px;width:${f.w}px;height:${f.h}px;` + (c ? `background:${B.mode.tint("background_tint", c)}` : ""));
        if (!c) s.classList.add("pv-unknown-colour");
        s.dataset.sides = (f.x <= 0 ? "l" : "") + (f.x + f.w >= W ? "r" : "") + (f.y <= 0 ? "t" : "") + (f.y + f.h >= H ? "b" : ""); // the canvas edges it touches (edgeFills)
        view.append(s);
      }
    }
    if (isObj(item.sections)) {
      const dw = F().divider_width, tint = B.mode.tint("divider", TH.defaults.divider), all = item.sections.lines === true;
      for (const d of root.EditorCore.arrange.sections(item.sections, { x: 0, y: 0, w: size(item.width, 1), h: size(item.height, 1) }).dividers) {
        if (!all && !d.shown) continue;
        view.append(el("pv-shape pv-sectionline", null, d.axis === "x"
          ? `left:${d.at}px;top:${d.from}px;width:${dw}px;height:${d.to - d.from}px;background:${tint}`
          : `top:${d.at}px;left:${d.from}px;height:${dw}px;width:${d.to - d.from}px;background:${tint}`));
      }
    }
    (Array.isArray(item.canvas) ? item.canvas : []).forEach((c, i) => {
      if (!isObj(c)) return;
      const kind = kindOf(c), p = path.concat("canvas", i);
      let w;
      if (kind === "box" || kind === "line") w = shape(B, c, kind, size);
      else if (kind === "spacer") return;
      else {
        w = widget(B, c, p);
        if (w && kind === "text" && (isNum(c.width) || isNum(c.height))) {
          w = fixLine(w, isNum(c.width) ? Math.round(c.width) : 0, isNum(c.height) ? Math.round(c.height) : 0);
          const at = (v, names) => ["flex-start", "center", "flex-end"][Math.round(2 * (alignValue(v, names) < 0 ? 0.5 : alignValue(v, names)))];
          w.style.justifyContent = at(c.align, ["left", "center", "right"]);
          w.style.alignItems = at(c.valign, ["top", "center", "bottom"]);
        }
        if (w) w = background(w, c.background);
      }
      if (!w) return;
      w.querySelectorAll("[data-path]").forEach((e) => delete e.dataset.path);
      w.dataset.path = JSON.stringify(p);
      w.pvItem = c; // the item drawn: its size stays its own when the list's order changes before the next drawing
      w.classList.add("pv-placed");
      conditional(B, w, c);
      w.style.left = (isNum(c.x) ? Math.round(c.x) : 0) + "px";
      w.style.top = (isNum(c.y) ? Math.round(c.y) : 0) + "px";
      view.append(w);
    });
    B.cellWidth = outerCell;
    B.aligner = outerAligner;
    return view;
  }

  /** CanvasShape.java: a box (fill, frame inside its edge, corner radius) or a line (its colour, else the separator's, with the divider's mode colour). */
  function shape(B, c, kind, size) {
    const fill = kind === "box" ? colour(c.background) : c.color ? colour(c.color) : B.mode.tint("divider", TH.defaults.divider);
    const frame = kind === "box" ? colour(c.frame) : null;
    const s = el("pv-shape", null, `width:${size(c.width, 1)}px;height:${size(c.height, 1)}px;` + (fill ? `background:${fill};` : "") +
      (frame ? `box-shadow:inset 0 0 0 ${size(c.frame_width, 1)}px ${frame};` : "") + (isNum(c.radius) ? `border-radius:${Math.round(c.radius)}px;` : ""));
    if (kind === "box" && ((c.background && !fill) || (c.frame && !frame))) s.classList.add("pv-unknown-colour");
    return s;
  }

  /** A column's or row's padding as [left, right, top, bottom]; null when none (Layouts.padding). */
  function sides(v) {
    if (isNum(v)) { const n = Math.round(v); return [n, n, n, n]; }
    if (Array.isArray(v) && v.length === 4 && v.every(isNum)) return v.map((n) => Math.round(n));
    return null;
  }

  /** Panels.padded(): a padding box around the widget (left, right, top, bottom); the widget itself without. */
  function padded(node, pad) {
    if (!pad) return node;
    const b = el("pv-padbox", null, `padding:${pad[2]}px ${pad[1]}px ${pad[3]}px ${pad[0]}px`);
    b.append(node);
    return b;
  }

  /** RowAligner: label lines bottom-aligned on the tallest, knob centres on the tallest knob's line. */
  function align(knobs) {
    const labelLine = Math.max(...knobs.map((k) => k.labelH)), knobLine = Math.max(...knobs.map((k) => k.knobH));
    for (const k of knobs) {
      const middle = Math.floor((knobLine - k.knobH) / 2);
      k.top.style.height = labelLine - k.labelH + "px";
      k.middle.style.height = middle + "px";
      k.bottom.style.height = knobLine - k.knobH - middle + "px";
      k.box.lines = knobs; // for heights()
    }
  }

  function labelFor(B, item, p, kind) {
    const text = typeof item.label === "string" || isNum(item.label) ? String(item.label) : p ? p.name : String(item[kind] || "").split("|")[0].replace(/^id:/i, "");
    if (isObj(item.label) && item.label.icon) {
      const s = isNum(item.label.size) && item.label.size > 0 ? Math.round(item.label.size) : F().icon_size;
      return { node: draw.icon(s, item.label.icon + (item.label.text ? " — " + item.label.text : "")), height: s };
    }
    const f = font(item.font || B.L.label_font, "Default");
    return { node: label(isObj(item.label) ? String(item.label.text || (p ? p.name : "")) : text, f, colour(item.color || B.L.label_color) || TH.defaults.text), height: f.height };
  }

  function valueLine(B, item, p) {
    const f = font(item.value_font || B.L.value_font, "Default");
    const n = label(valueText(item, p), f, colour(item.value_color || B.L.value_color) || TH.defaults.text);
    return { node: n, height: f.height };
  }

  /** knob(): label, Bitwig's plug-in knob at its theme size (or the item's width/height), the value; centred. */
  function knob(B, item, p) {
    const sz = TH.sizes.knob[String(item.size || "small").trim().toLowerCase()] || TH.sizes.knob.small;
    const w = isNum(item.width) && item.width > 0 ? Math.round(item.width) : sz.w;
    const h = isNum(item.height) && item.height > 0 ? Math.round(item.height) : sz.h;
    const k = el("pv-knob pv-sized", null, `width:${w}px;height:${h}px`); // what width and height size (the label and value line are around it)
    k.append(knobSvg(w, h, p ? p.value : 0.5, TH.geometry(String(item.size || "small").trim().toLowerCase(), 0), arcFor(B, TH.knobStyle(item.knob_style))));
    const lab = item.label === false ? null : labelFor(B, item, p, "knob");
    const val = valueLine(B, item, p);
    if (!B.aligner) {
      const b = box(true, F().line_gap, 0.5);
      if (lab) b.append(lab.node);
      b.append(k, val.node);
      return b;
    }
    const b = box(true, 0, 0.5);
    const top = el("pv-spacer"), middle = el("pv-spacer", null, "height:1px"), bottom = el("pv-spacer");
    b.append(top);
    if (lab) b.append(lab.node);
    b.append(middle, k, bottom, val.node);
    B.aligner.push({ labelH: lab ? lab.height : 0, knobH: h, top, middle, bottom, box: b, lab: lab && lab.node, knob: k });
    return b;
  }

  /** cell(): a knob cell of fixed size: label line, the knob at exactly `size`, value line, each the cell's width. */
  function cell(B, item, p) {
    const px = Math.round(item.size);
    const width = isNum(item.width) && item.width > 0 ? Math.round(item.width) : B.cellWidth;
    const b = box(true, F().line_gap, 0.5);
    if (width > 0) b.style.width = width + "px";
    if (item.label !== false) {
      const lab = labelFor(B, item, p, "knob");
      b.append(lab.node.classList.contains("pv-icon") ? lab.node : fixLine(lab.node, width, isNum(B.sizes.label) ? Math.round(B.sizes.label) : 0));
    }
    const k = el("pv-knob", null, `width:${px}px;height:${px}px`);
    k.append(knobSvg(px, px, p ? p.value : 0.5, TH.geometry("", px), arcFor(B, TH.knobStyle(item.knob_style))));
    b.append(k);
    b.append(fixLine(valueLine(B, item, p).node, width, isNum(B.sizes.value) ? Math.round(B.sizes.value) : 0));
    return b;
  }

  const dropdownFace = (text, w, h, style) => draw.dropdown(text, {
    width: w, minWidth: TH.sizes.dropdownWidth, height: h || TH.sizes.dropdown, font: font("", "Default"), cls: dropdownStyleClass(style),
  });

  /**
   * options(): Bitwig's button group chooser (Panels.options): a button per option, the current one lit, stacked (the
   * default) or side by side; its label above, 1 apart. The options as the dropdown's: the item's choices, else the
   * parameter's step names, else its steps numbered (Bitwig asks the plug-in for each step's text: the sheet has only the
   * current one); the current one the nearest the parameter's value. Each button gets its share of the list's size, the
   * style's spacing apart (the theme sheet's, else Bitwig's default theme's: -1 unless the style sets one); with no size,
   * Bitwig's row height along a stack and OPTION_WIDTH along a row. [approx: a style other than Bitwig's default draws as
   * the toggle's plain or borderless buttons]
   */
  function options(B, item, p) {
    let names = [], values = [];
    if (Array.isArray(item.choices) && item.choices.length) {
      for (const e of item.choices) {
        if (!Array.isArray(e)) continue;
        const [name, v] = typeof e[0] === "string" ? [e[0], e[1]] : [e[1], e[0]];
        names.push(String(name)); values.push(isNum(v) ? v : 0);
      }
    } else if (p && (p.step_names || []).length >= 2) names = p.step_names.map(String);
    else if (p && p.steps >= 2) names = Array.from({ length: p.steps }, (_, i) => String(i + 1));
    if (!values.length) values = names.map((_, i) => (names.length < 2 ? 0 : i / (names.length - 1)));
    if (!names.length) { names = ["—"]; values = [0]; }
    const at = p && isNum(p.value) ? p.value : 0;
    let current = 0, bd = Infinity;
    values.forEach((v, i) => { if (Math.abs(v - at) < bd) { bd = Math.abs(v - at); current = i; } });
    const vertical = String(item.direction || "vertical").trim().toLowerCase() !== "horizontal";
    const style = String(item.style || "").trim(), spacings = TH.optionSpacing || PPB.OPTION_SPACING;
    const spacing = isNum(spacings[(style || "Default Button Group Chooser").toLowerCase()]) ? spacings[(style || "Default Button Group Chooser").toLowerCase()] : -1;
    const W = isNum(item.width) ? Math.round(item.width) : null, H = isNum(item.height) ? Math.round(item.height) : null, n = names.length;
    const along = vertical ? H : W, across = vertical ? W : H;
    const cellAlong = along !== null ? Math.max(1, Math.trunc((along - (n - 1) * spacing) / n)) : vertical ? TH.sizes.row : PPB.OPTION_WIDTH;
    const cellAcross = across !== null ? across : vertical ? PPB.OPTION_WIDTH : TH.sizes.row;
    const list = draw.options({ names, current, vertical, spacing, width: W === null ? undefined : W, height: H === null ? undefined : H,
      cellWidth: vertical ? cellAcross : cellAlong, cellHeight: vertical ? cellAlong : cellAcross, font: font("", "Default"),
      cls: (/borderless|icon only/i.test(style) ? " borderless" : "") + (/pill/i.test(style) ? " pill" : "") });
    list.classList.add("pv-sized"); // what width and height size (the label is above it)
    if (item.label === false) return list;
    const b = box(true, F().line_gap);
    b.append(labelFor(B, item, p, "options").node, list);
    return b;
  }

  /** dropdown(): Bitwig's dropdown at its natural height (or the item's size); its label above, 1 apart. */
  function dropdown(B, item, p) {
    let shown = p ? p.text : "—";
    if (Array.isArray(item.choices) && item.choices.length) {
      const n = p && isNum(p.value) ? p.value : 0;
      let best = null, bd = Infinity;
      for (const e of item.choices) {
        if (!Array.isArray(e)) continue;
        const [name, v] = typeof e[0] === "string" ? [e[0], e[1]] : [e[1], e[0]];
        if (isNum(v) && Math.abs(v - n) < bd) { bd = Math.abs(v - n); best = name; }
      }
      if (best !== null) shown = String(best);
    } else if (p) shown = valueText({}, p);
    const menu = dropdownFace(shown, isNum(item.width) ? Math.round(item.width) : 0, isNum(item.height) ? Math.round(item.height) : 0, item.style);
    menu.classList.add("pv-sized"); // what width and height size (the label is above it)
    if (item.label === false) return menu;
    const b = box(true, F().line_gap);
    b.append(labelFor(B, item, p, "dropdown").node, menu);
    return b;
  }

  /**
   * toggle(): Bitwig's text toggle button, Bitwig's row height, lit at 0.5 and above. With `push` (a parameter
   * button): Bitwig's push button, never lit (flip or momentary, it shows no state). Both empty with "label": false.
   */
  function toggle(B, item, p, push) {
    const style = String(item.style || "");
    const icon = isObj(item.label) && item.label.icon;
    const s = icon && isNum(item.label.size) ? item.label.size : F().icon_size;
    const kind = push ? "button" : "toggle";
    return draw.toggle(icon ? draw.icon(s) : item.label === false ? "" : typeof item.label === "string" ? item.label : p ? p.name : String(item[kind]).split("|")[0], {
      on: !push && p && isNum(p.value) && p.value >= 0.5, height: isNum(item.height) ? Math.round(item.height) : TH.sizes.row, width: isNum(item.width) ? Math.round(item.width) : undefined,
      font: font("", "Default"), cls: (/borderless/i.test(style) ? " borderless" : "") + (/pill/i.test(style) ? " pill" : ""),
    });
  }

  /** value(): the label and the value text, 1 apart; the item's size on the value text. */
  function value(B, item, p) {
    const b = box(true, F().line_gap);
    if (item.label !== false) b.append(labelFor(B, item, p, "value").node);
    const v = valueLine(B, item, p).node;
    v.classList.add("pv-sized"); // what width and height size (the label is above it)
    if (isNum(item.width)) v.style.width = Math.round(item.width) + "px";
    if (isNum(item.height)) v.style.height = Math.round(item.height) + "px";
    b.append(v);
    return b;
  }

  /**
   * number(): the label and Bitwig's number field (Panels.number): the value as text in the field's look, with the value
   * bar (along its bar_edge: the bottom, the top, or Bitwig's own upright strip at the left) and the text where text_align puts it; the item's width and height on the field (natural: a cell wide, Bitwig's
   * row height [approx]). value_font and value_color are the field's own (the layout's are for value lines).
   */
  function number(B, item, p) {
    const f = font(item.value_font, "Default");
    const field = draw.number({
      text: p ? valueText(item, p) : "\u2014", amount: p && isNum(p.value) ? p.value : 0.5, look: String(item.look || "white").trim().toLowerCase(),
      bar: item.bar !== false, barEdge: String(item.bar_edge || "bottom").trim().toLowerCase(), align: String(item.text_align || "right").trim().toLowerCase(), font: f, colour: colour(item.value_color),
      width: isNum(item.width) && item.width > 0 ? Math.round(item.width) : TH.sizes.number[0], height: isNum(item.height) && item.height > 0 ? Math.round(item.height) : TH.sizes.number[1],
    });
    field.classList.add("pv-sized"); // what width and height size (the label is above it)
    if (item.label === false) return field;
    const b = box(true, F().line_gap);
    b.append(labelFor(B, item, p, "number").node, field);
    return b;
  }

  /**
   * fader(): a vertical slider (Panels.fader): the label, Bitwig's slider standing up at the item's width x height
   * (natural [approx]), the value text; centred.
   */
  function fader(B, item, p) {
    const bar = draw.fader({ amount: p && isNum(p.value) ? p.value : 0.5, vertical: true,
      width: isNum(item.width) && item.width > 0 ? Math.round(item.width) : TH.sizes.fader[0], height: isNum(item.height) && item.height > 0 ? Math.round(item.height) : TH.sizes.fader[1] });
    bar.classList.add("pv-sized");
    const b = box(true, F().line_gap, 0.5);
    if (item.label !== false) b.append(labelFor(B, item, p, "slider").node);
    b.append(bar, valueLine(B, item, p).node);
    return b;
  }

  /** slider(): Bitwig's parameter row from its list [approx size]. */
  function slider(item, p) {
    const [w0, h0] = TH.sizes.slider;
    return draw.slider({
      name: p ? p.name : String(item.slider), amount: p && isNum(p.value) ? p.value : 0.5, text: p ? valueText({}, p) : "—",
      style: `width:${isNum(item.width) ? Math.round(item.width) : w0}px;height:${isNum(item.height) ? Math.round(item.height) : h0}px;`, font: font("", "Small"),
    });
  }

  /**
   * customView(): a custom view is another mod's drawing, so the designer shows its place: a box of its size with its
   * label and each role's parameter [not Bitwig's drawing]. A view the sheet doesn't list is shown as Bitwig shows it:
   * greyed, "missing".
   */
  function customView(B, item) {
    const v = (B.views || []).find((x) => x.kind === item.view);
    const w = isNum(item.width) ? Math.round(item.width) : v ? v.width : 120, h = isNum(item.height) ? Math.round(item.height) : v ? v.height : 60;
    if (v && VIEW_DRAWINGS[v.kind]) return VIEW_DRAWINGS[v.kind](B, item, v, w, h);
    const e = el("pv-empty pv-view"); // pv-view: its height is its box's (heights)
    e.style.cssText = `width:${w}px;height:${h}px;box-sizing:border-box;overflow:hidden;display:flex;flex-direction:column;justify-content:center;align-items:center;gap:1px` + (v ? "" : ";opacity:.6");
    const line = (t) => { const s = document.createElement("div"); s.textContent = t; s.style.whiteSpace = "nowrap"; e.append(s); };
    line(v ? v.label : "missing: " + (item.view || "?"));
    if (v) for (const r of v.roles || []) line(`${r.name}: ${(isObj(item.roles) && item.roles[r.name]) || "none"}`);
    e.title = v ? `${v.label}, a custom view from ${v.mod}; Bitwig draws it` : "Not offered now: Bitwig shows it greyed as missing";
    return e;
  }

  /**
   * Views the designer draws as Bitwig does, by kind (their maths ported 1:1); any other view is shown as its place.
   * "eq-3-band": Nitro: Panel Items' EqView, at the UI scale's pixels, in its canvas unit (a shell cell, 4 layout
   * units: 6 px at 150 %): its lines 1 px, its curve a third of a unit wide, 2 units in from the top and bottom; with the
   * theme's colours, at the parameters' values in the sheet.
   */
  const VIEW_DRAWINGS = {
    "eq-3-band"(B, item, v, w, h) {
      const E = PPB.EQ3, k = TH.uiScale || 1.5, W = w * k, H = h * k, u = 4 * k; // Bitwig's canvas unit: a cell
      const decl = (name) => (v.roles || []).find((r) => r.name === name) || {};
      const role = (name) => (isObj(item.roles) ? item.roles[name] : null);
      const param = (name) => { const ref = PPB.roleRef(role(name)); return ref ? PPB.resolveRef(ref, B.params) : null; };
      const real = (name, fallback) => {
        const p = param(name), m = PPB.roleUnits(role(name), decl(name));
        return p && m && isNum(p.value) ? m.real(p.value) : fallback;
      };
      let widest = NaN;
      for (const g of ["Low gain", "Mid gain", "High gain"]) {
        const m = PPB.roleUnits(role(g), decl(g));
        if (m) widest = Number.isNaN(widest) ? Math.max(Math.abs(m.min), Math.abs(m.max)) : Math.max(widest, Math.abs(m.min), Math.abs(m.max));
      }
      const span = E.span(widest), inset = 2 * u;
      const y = (db) => H / 2 - (db / span) * (H / 2 - inset), x = (f) => E.shareOf(f) * W;
      const low = real("Low gain", 0), mid = real("Mid gain", 0), high = real("High gain", 0);
      const s1 = real("Split 1", NaN), s2 = real("Split 2", NaN);
      const f1 = Number.isNaN(s1) || s1 <= 0 ? E.DEFAULT_SPLIT1 : s1, f2 = Number.isNaN(s2) || s2 <= 0 ? E.DEFAULT_SPLIT2 : s2;
      const c = (name, fb) => TH.colour(name) || fb;
      const ns = "http://www.w3.org/2000/svg", mk = (t, a) => { const e = document.createElementNS(ns, t); for (const n in a) e.setAttribute(n, a[n]); return e; };
      const svg = mk("svg", { width: w, height: h, viewBox: `0 0 ${W} ${H}`, class: "pv-eqview" });
      svg.append(mk("rect", { x: 0, y: 0, width: W, height: H, fill: (item.background && TH.colour(item.background)) || c("Display Background", "#1c1c1c") })); // the item's background replaces the display's
      svg.append(mk("rect", { x: 0.5, y: 0.5, width: W - 1, height: H - 1, fill: "none", stroke: c("Display Stroke", "#0000003c"), "stroke-width": 1 }));
      const zy = Math.round(y(0)) + 0.5;
      svg.append(mk("line", { x1: 0, x2: W, y1: zy, y2: zy, stroke: c("Grey 5", "#494949"), "stroke-width": 1 }));
      for (const [name, f] of [["Split 1", f1], ["Split 2", f2]]) {
        if (!param(name)) continue; // no parameter: no line (Bitwig's view draws none either)
        const lx = Math.round(x(f)) + 0.5;
        svg.append(mk("line", { x1: lx, x2: lx, y1: 0, y2: H, stroke: c("Subtle Light Text", "#ffffff78"), "stroke-width": 1 }));
      }
      let d = "";
      const n = Math.ceil(W) + 1;
      for (let i = 0; i < n; i++) d += (i ? "L" : "M") + i + "," + y(E.db(E.frequencyAt(i / W), low, mid, high, f1, f2)).toFixed(2);
      svg.append(mk("path", { d, fill: "none", stroke: c("Automation Color", "#c8c8c8"), "stroke-width": u / 3, "stroke-linejoin": "round" }));
      const box = el("pv-empty pv-view");
      box.style.cssText = `width:${w}px;height:${h}px;padding:0;border:0;background:none;overflow:hidden;line-height:0`;
      box.title = `${v.label}, a custom view from ${v.mod}: drawn as Bitwig draws it, at the sheet's values`;
      box.append(svg);
      return box;
    },
  };

  /**
   * meter(): bar (default) 13 x 56 (or its size), level: two 4 x 56, 1 apart; at sample levels. "needle", a style of
   * earlier versions, is the bar at the bar's own size.
   */
  function meter(item) {
    const style = String(item.style || "").trim().toLowerCase();
    if (style === "level") {
      const pair = box(false, 1, -1);
      pair.append(draw.level(...F().level, 0.32), draw.level(...F().level, 0.25));
      return pair;
    }
    const size = F().bar, own = style !== "needle";
    return draw.meter("bar", own && isNum(item.width) ? Math.round(item.width) : size[0], own && isNum(item.height) ? Math.round(item.height) : size[1]);
  }

  /**
   * Panels.envelope() and EnvelopeDisplay: the display at the item's size (120 x 50), its background
   * (display_color; "none" for none), the shape filled (fill_color, else the line colour at 20%) and
   * outlined (color, 1.5 units), a dot (radius 2) on each breakpoint after the first unless points is false;
   * 4 units in from the edges (margin 2 + dot 2). A reference the sheet doesn't have: the display only.
   */
  function envelope(B, item, path) {
    const D = TH.defaults;
    const w = isNum(item.width) && item.width > 0 ? Math.round(item.width) : F().envelope[0];
    const h = isNum(item.height) && item.height > 0 ? Math.round(item.height) : F().envelope[1];
    const disp = String(item.display_color || "").trim();
    const back = disp.toLowerCase() === "none" ? null : disp ? colour(disp) : D.displayBackground;
    const own = item.color ? colour(item.color) || D.text : D.displayWaveform; // an unknown colour: the text colour
    const line = B.mode.tint("envelope", own);
    const fill = item.fill_color ? colour(item.fill_color) : null;
    const segs = PPB.envelopeSegments(item);
    const values = {};
    let empty = !segs.length;
    for (const s of segs) {
      const p = B.resolved.get(path.concat("envelope", s.key).join("/"));
      if (!p) empty = true;
      else values[s.key] = isNum(p.value) ? p.value : 0;
    }
    const m = ENV_MARGIN + ENV_DOT, left = m, right = w - m, top = m, bottom = h - m;
    const points = !empty && right - left >= 2 && bottom - top >= 2
      ? PPB.envelopePoints(item, values, right - left).map(([x, y]) => [left + x, bottom - y * (bottom - top)]) : null;
    const node = draw.envelope(w, h, { points, bottom, line, fill, background: back, dots: item.points !== false, width: ENV_LINE, dot: ENV_DOT });
    if (empty && B.params.length) node.title = "A reference the sheet doesn't have: Bitwig draws the display empty";
    return node;
  }

  /** The text a knob or value shows: its value_format (FormattedValue), else the plug-in's text from the sheet. */
  function valueText(item, p) {
    const vf = item.value_format;
    const n = p && isNum(p.value) ? p.value : 0.5;
    if (isObj(vf) && Array.isArray(vf.map) && vf.map.length) {
      let best = null, bd = Infinity;
      for (const e of vf.map) {
        if (!Array.isArray(e)) continue;
        const [name, v] = typeof e[0] === "string" ? [e[0], e[1]] : [e[1], e[0]];
        if (isNum(v) && Math.abs(v - n) < bd) { bd = Math.abs(v - n); best = name; }
      }
      if (best !== null) return String(best);
    }
    if (isObj(vf) && has(vf, "text")) { // the plug-in's own text, its prefix and suffix as written (spaces kept)
      const own = !p ? "—" : p.steps > 0 && (p.step_names || []).length ? p.step_names[Math.round(n * (p.steps - 1))] || p.text : p.text;
      return String(vf.prefix === undefined ? "" : vf.prefix) + own + String(vf.suffix === undefined ? "" : vf.suffix);
    }
    if ((typeof vf === "string" && vf.trim().toLowerCase() === "percent") || (isObj(vf) && !has(vf, "map"))) {
      const pc = typeof vf === "string";
      const lo = pc ? 0 : Array.isArray(vf.range) ? vf.range[0] : 0;
      const hi = pc ? 100 : Array.isArray(vf.range) ? vf.range[1] : 1;
      const dec = pc ? 0 : isNum(vf.decimals) ? Math.max(0, Math.min(6, Math.round(vf.decimals))) : 0;
      const unit = pc ? "%" : String(vf.unit || "");
      const num = (pc ? lo + n * (hi - lo) : PPB.displayAt(n, lo, hi, vf.curve, vf.points)).toFixed(dec);
      return unit === "" ? num : unit === "%" ? num + "%" : num + " " + unit;
    }
    if (!p) return "—";
    if (p.steps > 0 && (p.step_names || []).length) return p.step_names[Math.round(n * (p.steps - 1))] || p.text;
    return p.text;
  }
  const has = (o, k) => isObj(o) && Object.prototype.hasOwnProperty.call(o, k);

  // ---------- the shell's height as Bitwig counts it ----------

  /** dve.eLY (MVg): layout units in pixels at a UI scale, rounded down, as Bitwig rounds every size. The scale goes in quarters. */
  const pixels = (units, scale) => Math.floor(units * quarters(scale) / 4 + 1e-6);
  /** A UI scale as Bitwig has it, in quarters: 4 at 100%, 6 at 150%. */
  const quarters = (scale) => Math.max(1, Math.min(20, Math.round(scale * 4)));
  /** HeightFit: the zoom's steps at a UI scale, of 1 (100%) down to the last of at least `least`: [{at: the scale there, zoom}]. */
  function steps(scale, least) {
    const q = quarters(scale), list = [];
    for (let n = q; n >= Math.max(1, Math.ceil(least * q - 1e-6)); n--) list.push({ at: n / 4, zoom: n / q });
    return list;
  }

  // drawn with a size of their own: that size, in pixels
  const SIZED = "pv-canvas pv-knob pv-icon pv-meterbars pv-meterbar pv-envelope pv-dropdown pv-options pv-button pv-slider pv-number pv-fader pv-arrow pv-shape pv-view".split(" ");
  // no height of their own in their box
  const EMPTY = "pv-spaceritem pv-divider pv-spacer pv-stripe pv-titlefill grow".split(" ");

  /**
   * The heights of a rendered shell (render()'s result) in pixels as Bitwig lays it out at a UI scale: each size,
   * padding and gap rounded down to pixels, then added; a text its font's height rounded (duY). Text and dropdown
   * heights are the theme's, the rest the layout's and the framework's own. {layout, stripe, padTop, padBottom, title,
   * columns, footerGap, footer, gap (a page gap), boxGap}.
   */
  function heights(res, scale) {
    const px = (units) => pixels(units, scale);
    const is = (e, list) => list.some((c) => e.classList.contains(c));
    const num = (v) => parseFloat(v) || 0;
    const stacked = (list, gap) => { const s = list.filter((n) => n > 0); return s.reduce((a, b) => a + b, 0) + Math.max(0, s.length - 1) * gap; };

    function height(e) {
      if (is(e, EMPTY) && !e.classList.contains("pv-footergap")) return 0;
      if (e.classList.contains("pv-footergap") || (e.classList.contains("pv-fix") && e.style.height)) return px(num(e.style.height));
      if (e.classList.contains("pv-text")) return Math.round(num(e.style.height) * scale);
      if (is(e, SIZED) || !e.children.length) return px(e.style.height ? num(e.style.height) : e.offsetHeight);
      const kids = [...e.children];
      if (e.lines) // RowAligner: the label on its row's label line, the knob on its knob line, then the value
        return Math.max(...e.lines.map((k) => (k.lab ? height(k.lab) : 0))) + Math.max(...e.lines.map((k) => height(k.knob))) + height(e.lastElementChild);
      const pad = px(num(e.style.paddingTop)) + px(num(e.style.paddingBottom));
      if (e.classList.contains("pb-v") || e.classList.contains("pv-tall")) return pad + stacked(kids.map(height), px(num(e.style.gap)));
      return pad + Math.max(0, ...kids.map(height));
    }

    const view = res.view, find = (c) => (view.classList.contains(c) ? view : view.querySelector("." + c));
    const of = (e) => (e ? height(e) : 0);
    const stripe = res.padded.querySelector(".pv-stripe"), stripePx = stripe ? px(num(stripe.style.height)) : 0;
    return {
      layout: height(res.padded), stripe: stripePx, padTop: px(num(res.padded.style.paddingTop)) - stripePx, padBottom: px(num(res.padded.style.paddingBottom)),
      title: of(res.titleLine), columns: of(find("pv-columnsrow")), footerGap: of(view.querySelector(".pv-footergap")), footer: of(view.querySelector(".pv-footerrow")),
      gap: px(F().page_gap), boxGap: px(BOX_GAP),
    };
  }

  /** Marks the selected node and nodes with problems. */
  function mark(node, ctx) {
    node.querySelectorAll("[data-path]").forEach((e) => {
      const key = JSON.parse(e.dataset.path).join("/");
      if (((ctx.selected !== undefined && key === ctx.selected) || (ctx.selectedKeys && ctx.selectedKeys.has(key))) && !e.dataset.page) e.classList.add("pv-sel");
      const level = ctx.problems && ctx.problems.get(key);
      if (level) e.classList.add("pv-" + level);
    });
  }

  /**
   * A canvas on its own, outside a layout's page (Designer: Grid draws Shell controls on its device with it):
   * the same drawing as a canvas in render(). ctx: {layout (fonts and colours; may be {}), sheet ({parameters}: what
   * the items' references are resolved against), pages and shown? (a page button's page names, [{name}], and the page
   * shown, from 0)}; item: {canvas, width, height, sections?}; path: its path, which every
   * drawn item's data-path starts with (then "canvas", i).
   */
  function canvas(ctx, item, path) {
    const L = isObj(ctx.layout) ? ctx.layout : {}, params = (ctx.sheet && ctx.sheet.parameters) || [];
    const resolved = new Map();
    (Array.isArray(item.canvas) ? item.canvas : []).forEach((c, i) => {
      const k = isObj(c) ? kindOf(c) : null;
      if (k && c[k] !== true && (typeof c[k] === "string" || isNum(c[k]))) resolved.set(path.concat("canvas", i).join("/"), PPB.resolveRef(c[k], params));
    });
    const B = {
      L, params, resolved,
      texts: { title: [L.title_font, L.title_color], header: [L.header_font, L.header_color], label: [L.label_font, L.label_color], value: [L.value_font, L.value_color] },
      sizes: { header: L.header_height, label: L.label_height, value: L.value_height },
      cellWidth: 0, aligner: null, mode: { on: () => false, tint: (t, own) => own }, pages: Array.isArray(ctx.pages) ? ctx.pages : [{}], shown: ctx.shown | 0, // a page button's names and lit page: the caller's (Designer: Grid), else none
    };
    return canvasView(B, item, path);
  }

  /**
   * A placed item as {x, y, w, h} in layout units, changed in place: a size it doesn't write is the one it is drawn at.
   * node(): {n, host}, the element last drawn for it and the element positions are measured on, or null.
   * What is drawn around the part width and height size (.pv-sized: a dropdown's or value's label above it, a
   * theme-size knob's label and value line) is part of the item, as Bitwig lays it out, so centring, guides, snapping,
   * Spread and Align and its footprint count the whole of it; a size given (resizing) goes to the part. A knob cell (a
   * number size) is as tall as its label, knob and value line: a height there has no effect (Panels.cell()).
   */
  function itemRect(it, node) {
    const geo = root.EditorCore.geo;
    const drawn = () => { const d = node(); return d ? geo.rect(d.n, d.host) : { w: 20, h: 20 }; };
    const around = () => {
      const d = node(), part = d && d.n.querySelector(".pv-sized");
      if (!part) return { w: 0, h: 0 };
      const a = geo.rect(d.n, d.host), b = geo.rect(part, d.host);
      return { w: Math.max(0, Math.round(a.w - b.w)), h: Math.max(0, Math.round(a.h - b.h)) };
    };
    return {
      get x() { return isNum(it.x) ? Math.round(it.x) : 0; }, set x(v) { it.x = Math.round(v); },
      get y() { return isNum(it.y) ? Math.round(it.y) : 0; }, set y(v) { it.y = Math.round(v); },
      get w() { return isNum(it.width) ? Math.round(it.width) + around().w : Math.round(drawn().w); },
      get h() { return isNum(it.height) && !(kindOf(it) === "knob" && isNum(it.size)) ? Math.round(it.height) + around().h : Math.round(drawn().h); },
      set w(v) { it.width = Math.max(1, Math.round(v) - around().w); }, set h(v) { it.height = Math.max(1, Math.round(v) - around().h); },
    };
  }

  root.PPBPreview = { render, heights, pixels, steps, canvas, itemRect, edgeFills };
})(window);
