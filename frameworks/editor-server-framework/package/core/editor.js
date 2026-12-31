/*
 * Shared editor core: the editor itself. A page gives EditorCore.editor its target (what is edited) and then calls
 * start(). The core builds the page: a menu bar, then three panes (the Outline with a Parameters tab, the canvas, the
 * Inspector), the messages drawer and a panel over the canvas for the JSON and the target's tabs. It does selection,
 * undo, drag and drop, the keyboard (P: Edit / Preview), files and autosave. The target supplies:
 *
 *   id              where the work is kept in the browser
 *   title           the designer's name (beside the logo); subtitle (optional); docName() what is open, or ""
 *   tools           the menu bar, left to right: {id, text, title, on, primary, hidden}, {text, menu: () => [[text, on,
 *                   title, {hint, disabled, checked, group, sub: () => [...]}]]} (a menu), "undo", "redo", "|" (a
 *                   line), ">" (the rest goes right), "saved" (Saved or Not saved), "add" (+ Add: the palette's items),
 *                   "show" (the Show menu), "zoom", "overlay", "show:<key>", "messages" (the drawer's button), "mode"
 *                   (Edit / Preview), or an element. The bar is one row: short of room the name shrinks first,
 *                   then the parts in `squeeze` are hidden (selectors, least needed first), then the core's own
 *                   (Saved, Fit, the lines, − and +), and last the tools left of ">" are cut; the messages button stays
 *   palette         what + Add lists, in order (each entry may name its folder: {folder}; a menu's entries too, in
 *                   their options), a text (a group's name), {add, text, title} (target.add(add)), {id,
 *                   text, title, on, hidden} or {id, text, title, menu} (its entries listed in place); the buttons are
 *                   kept, hidden, so a target can still show and hide them
 *   canvasBar       the bar over the canvas: the same parts as tools (the preview's own choices)
 *   tabs            more tabs in the panel over the canvas: [{id, text, render(box)}] (after JSON; ed.showTab(id))
 *                   The JSON is the Outline's last entry (path ["#json"], the core's): selected, it fills the canvas area.
 *   bottom          that panel's height (40% by default)
 *   show            what the canvas can show while editing: [[key, text, title, on, where]] (surface.show); where
 *                   "bar": not in the Show menu but its own on/off button, placed in `tools` as "show:<key>"
 *   zoom            {values: [[zoom, text]], initial, label, title, wheel}; with buttons: {fit} it is − value + Fit.
 *                   view: {title}: a view zoom besides it (− 100% + Fit, Ctrl+wheel around the pointer), the editor's
 *                   own, over the zoom, which stays as set (Framework: Shell: Bitwig's UI scale)
 *   canvas          nodes are placed freely: see canvas.js (ed.canvas); a "snap" in show turns its snapping on and off
 *   paramsTitle     the parameter list's heading, filterHint its search field's, clearParams {title, on} its ×, and
 *                   paramFilters [[value, text]] what it can be narrowed to
 *   files           {accept, hint (shown while files are dragged over the page), open([[name, text]]),
 *                   raw(files) (optional: gets the files themselves first; true when it took them)}
 *   pasted(text)    JSON pasted on the page
 *
 *   prepare()               puts the document in order before everything is drawn (what its edits leave to it)
 *   doc(), setDoc(o)        the document, as undo keeps it
 *   saved(), restore(o)     what is kept in the browser (restore gets null the first time)
 *   exists(path)            whether a path is still a node (after undo)
 *   nodeOf(path)            the node a deeper path points into; pathOf(object) the path of one of its objects
 *   add(kind), drop(payload, path, into), dropsInto(payload, path, fraction), dropOnPreview(payload, path, element, event)
 *                           a payload is {path} of a node, or what a parameter row carries
 *   sectionsMoved()         optional: a band, column or row was reordered in the Outline (canvas.moveEntry), with what
 *                           stands in it; called in that edit, before it is drawn. A target that keeps nodes in their
 *                           sections (arrange.keeper) resets it here, as after undo: where they stand now is their place
 *   remove(), duplicate(), moveBy(+1 | -1), nudge(dx, dy, big), selectAll(), up(), save()
 *   fineNudge(dx, dy)       optional: Alt+arrow, a finer step; false when it doesn't apply (then Alt+Up/Down is moveBy)
 *                           the keyboard's commands (Delete, Ctrl+D, Alt+up / down, arrows, Ctrl+A, Escape, Ctrl+S);
 *                           each may be left out, or return false when it doesn't apply
 *   multi                   several nodes can be selected (Shift or Ctrl click)
 *
 * For a designer whose left pane lists what can be set rather than what is on a panel (Designer: Themes), all optional:
 *   docMenu()               the name beside the logo is a button that opens this menu (fields.menu's entries): what to edit
 *   sideTabs                [[id, text, title]]: the left pane's tabs, in place of Outline and Parameters. Each shows the
 *                           Outline of that tab: outline() reads ed.side. A tab picked selects the root; ed.setSide(id)
 *                           shows one without changing the selection (for selected())
 *   outlineFilter           {hint, choices(side)}: a search field over the Outline and what it can be narrowed to
 *                           ([[value, text]]; none: no field on that tab). outline(text, choice) gets both
 *   deselects               a click on the selected Outline row deselects it
 *   source                  the Outline's last entry in place of the JSON: {kind, name, badge, about (its Inspector),
 *                           build(box) once, render()}. Selected, it fills the canvas area
 *   dirty()                 whether there is unsaved work, when the document's text alone doesn't say
 *   previewNote             the line over the canvas in Preview
 *   zoom.follow()           the zoom that fits the window: kept to as the window changes until another zoom is chosen;
 *                           Fit (ed.surface.follow()) goes back to it
 *
 *   outline(), params(filter), problems(), noProblems(), json(), applyJson(value)    see panes.js
 *   renderPreview()         draws into ed.surface (surface.js); hovered() the mouse went to another node
 *   inspect(box)            fills the inspector and returns its title; null when there is nothing to inspect
 *   renderTop()             whatever else of the page depends on the state
 *   onError(error)          an error the editor caught while drawing or handling the mouse (each part of a render is
 *                           guarded, so one that throws leaves the others drawn); without it, the console
 *   colour(name)            a colour's CSS, or null
 *   refused()               after drawing: why the document can't be kept as it is (it doesn't fit), or null. An edit
 *                           that makes it so is undone and the reason shown; one made while it already was is kept.
 *                           So is one that makes two nodes overlap (canvas.js: under)
 *   wide()                  whether an edit now is layout-wide (the selection is such an entry): it is never refused.
 *                           wideStart() before it and fit() after it (true when fit changed something) let the target
 *                           make room where the change took it; its problems say what still doesn't fit
 *   outlineTools            buttons in the outline's heading: [{id, text, title, on}]
 *   selected(changed)       the selection was set
 *   previewMode(on)         optional: Preview was turned on or off (ed.preview); the core hides its own marks
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;
  const { $, el, esc } = EC;

  /**
   * What `doc` holds now, in its own objects: the function returned puts it all back in them and returns it. For a typed
   * change that is refused: the inspector's fields write to those objects, and go on doing so.
   */
  const holding = (doc) => {
    const held = [];
    const note = (v) => { if (v && typeof v === "object") { held.push([v, Array.isArray(v) ? v.slice() : Object.assign({}, v)]); Object.values(v).forEach(note); } };
    note(doc);
    return () => {
      for (const [v, was] of held) {
        for (const k of Object.keys(v)) delete v[k]; // all of them: the keys go back in the order they had, as the document's text is compared
        if (Array.isArray(v)) v.length = 0;
        Object.assign(v, was);
      }
      return doc;
    };
  };

  // ---------- the page ----------

  const titleAttr = (t) => (t ? ` title="${esc(t)}"` : "");

  /** The Designer logo (the module: a knob between two ports, a teal cable leaving the output), in the editor's ink. */
  const LOGO = '<svg class="logo" viewBox="0 0 16 16" fill="none" aria-hidden="true"><g stroke="#E4E5E7" stroke-width="1.5"><rect x="1.75" y="3.25" width="12.5" height="9.5" rx="2"/><circle cx="8" cy="8" r="2.4"/><path d="M8 8 L9.4 6.6" stroke-linecap="round"/><circle cx="4.1" cy="8" r="0.9"/><circle cx="11.9" cy="8" r="0.9"/></g><path d="M11.9 8 C14.5 8 13.75 13.75 16 13.75" stroke="#2EC4B6" stroke-width="1.5" stroke-linecap="round"/></svg>';

  /** What the core hides from the menu bar when it is short of room, least needed first (after the target's squeeze). */
  const SQUEEZE = ["#saved", "#zoom-fit, #view-fit", ".sep", "#zoom-out, #zoom-in, #view-out, #view-in"];

  /**
   * Keeps the menu bar on one row: with no room, hides the squeeze list's parts one by one until it fits, and past the
   * end cuts the tools left of ">" (squeeze-all). Checked again when the window or a tool's text or visibility changes.
   */
  function fitBar(top, levels) {
    const tools = top.querySelector(".tools");
    let queued = false;
    const fit = () => {
      queued = false;
      top.classList.remove("squeeze-all");
      for (const n of tools.querySelectorAll(".squeezed")) n.classList.remove("squeezed");
      const over = () => top.scrollWidth > top.clientWidth + 1;
      for (const sel of levels) {
        if (!over()) return;
        for (const n of tools.querySelectorAll(":scope > :is(" + sel + "), :scope > * :is(" + sel + ")")) n.classList.add("squeezed");
      }
      if (over()) top.classList.add("squeeze-all");
    };
    const later = () => { if (!queued) { queued = true; requestAnimationFrame(fit); } };
    new ResizeObserver(() => fit()).observe(top); // after layout, before paint: the bar is never drawn on two rows
    new MutationObserver(later).observe(tools, { subtree: true, childList: true, characterData: true, attributes: true, attributeFilter: ["hidden"] });
    later();
  }

  function buildPage(t) {
    const zoom = t.zoom, files = t.files;
    const header = el("header", "top");
    header.innerHTML = `<h1 class="brand">${LOGO}<span class="brand-name">${esc(t.title)}</span>${t.docMenu ? '<span class="doc-dot">·</span><button id="doc-name" class="doc-name doc-pick" type="button"><span class="doc-text"></span><span class="doc-caret">▾</span></button>' : '<span id="doc-name" class="doc-name"></span>'}${t.subtitle ? ` <span class="sub">${esc(t.subtitle)}</span>` : ""}</h1><div class="tools"></div>` +
      (files ? `<input id="file-input" type="file" accept="${esc(files.accept)}" multiple hidden>` : "");
    const main = el("main", "grid");
    // Three panes: the Outline (with Parameters) left, the canvas, the Inspector right. Nothing under the canvas: the
    // messages and problems are in the drawer; the JSON and a target's own tabs open in a panel over the canvas.
    main.innerHTML = `
      <aside class="left" id="left">
        <div class="side-head"><div class="side-tabs${t.sideTabs && t.sideTabs.length > 3 ? " many" : ""}">${t.sideTabs ? t.sideTabs.map(([id, text, title], i) => `<button data-side="${esc(id)}"${i ? "" : ' class="on"'}${titleAttr(title)}><span>${esc(text)}</span></button>`).join("") : `<button data-side="outline" class="on" title="Ctrl-click Parameters to show both"><span>Outline</span><span class="side-x" title="Close the Outline: Parameters fills the pane" hidden>×</span></button><button data-side="params" title="Ctrl-click to show it under the Outline"><span>${esc(t.paramsTitle || "Parameters")}</span><span class="side-x" title="Close it: the Outline fills the pane" hidden>×</span></button>`}</div><button id="b-left-shut" class="flat side-shut" title="Collapse the Outline">‹</button></div>
        <section class="panel outline-panel${t.outlineFilter ? " finds" : ""}" id="outline-panel"><h2><span class="h2-tools" id="outline-tools"></span></h2>${t.outlineFilter ? `<div class="ptools" id="outline-find"><input id="outline-filter" type="search" placeholder="${esc(t.outlineFilter.hint || "Search")}"><select id="outline-which"></select></div>` : ""}<div id="outline" class="outline"></div></section>
        <section class="panel params-panel" id="params-panel" hidden>
          <h2><span id="sheet-name" class="muted"></span>${t.clearParams ? ` <button id="b-sheet-clear" class="small"${titleAttr(t.clearParams.title)} hidden>×</button>` : ""}</h2>
          ${t.paramFilters ? '<div class="ptools">' : ""}<input id="param-filter" type="search" placeholder="${esc(t.filterHint || "Filter parameters")}">${t.paramFilters ? `<select id="param-which">${t.paramFilters.map(([v, text]) => `<option value="${esc(v)}">${esc(text)}</option>`).join("")}</select></div>` : ""}
          <div id="params" class="params"></div>
        </section>
        <div class="side-divider" id="side-divider" title="Drag to change the width"></div>
        <button id="b-left-open" class="rail" title="Show the Outline" hidden><span>Outline</span></button>
      </aside>
      <section class="center">
        <div class="canvas-bar"><span id="canvas-tools" class="canvas-tools"></span><span id="preview-note" class="preview-note" hidden>${esc(t.previewNote || "Preview: exactly what Bitwig builds. No editor marks.")}</span></div>
        <div class="palette" hidden></div>
        <div id="stage" class="stage"><div id="preview-wrap" class="preview-wrap"><div id="preview" class="preview"></div></div><div id="stage-note" class="stage-note"></div></div>
        <div class="dock" id="bottom" hidden>
          <div class="tabs"><button data-tab="json" class="on">${esc(t.source ? t.source.name : "JSON")}</button>${(t.tabs || []).map((x) => `<button data-tab="${esc(x.id)}">${esc(x.text)}</button>`).join("")}<span class="grow"></span><button id="b-bottom" class="flat" title="Back to the canvas (Esc)">×</button></div>
          <div id="tab-json" class="tab">${t.source ? "" : '<textarea id="json" spellcheck="false"></textarea><div class="json-tools"><button id="b-json-apply">Apply edited JSON</button><span id="json-msg" class="muted"></span></div>'}</div>${(t.tabs || []).map((x) => `<div id="tab-${esc(x.id)}" class="tab" hidden></div>`).join("")}
          <div class="dock-divider" id="bottom-divider" title="Drag to change its height"></div>
        </div>
      </section>
      <aside class="right" id="right">
        <div class="insp-divider" id="insp-divider" title="Drag to change the width"></div>
        <section class="panel"><h2><span id="insp-title">Inspector</span><button id="b-right-shut" class="flat side-shut" title="Collapse the Inspector">›</button></h2><div id="inspector" class="inspector"></div></section>
        <button id="b-right-open" class="rail" title="Show the Inspector" hidden><span>Inspector</span></button>
      </aside>
      <aside class="drawer" id="drawer" hidden>
        <div class="drawer-head"><h2>Messages</h2><span class="grow"></span><button id="b-clear-all" class="small" title="Clear every message (problems stay until they're fixed)">Clear all</button><button id="b-drawer-shut" class="flat" title="Close (Esc)">×</button></div>
        <div class="drawer-body"><ul id="problems" class="problems"></ul><ul id="messages" class="messages"></ul><div id="no-messages" class="empty-note">No messages.</div></div>
      </aside>`;
    const hint = el("div", "drop-hint", files ? files.hint : "");
    hint.id = "drop-hint";
    hint.hidden = true;
    const toast = el("div", "toast");
    toast.id = "toast";
    toast.hidden = true;
    document.body.prepend(header, main);
    document.body.append(hint, toast);

    const parts = {
      undo: '<button id="b-undo" title="Undo (Ctrl+Z)">Undo</button>',
      redo: '<button id="b-redo" title="Redo (Ctrl+Y)">Redo</button>',
      saved: '<span id="saved" class="muted"></span>',
      zoom: zoom.buttons ? `<span class="zoomer"${titleAttr(zoom.title)}><button id="zoom-out" title="Zoom out">−</button><select id="zoom">${zoom.values.map(([v, text]) => `<option value="${v}">${esc(text)}</option>`).join("")}</select><button id="zoom-in" title="Zoom in">+</button><button id="zoom-fit" title="Zoom so that all of it fits">Fit</button></span>`
        : `<label class="muted"${titleAttr(zoom.title)}>${esc(zoom.label)} <select id="zoom">${zoom.values.map(([v, text]) => `<option value="${v}">${esc(text)}</option>`).join("")}</select></label>` +
          (zoom.view ? `<span class="zoomer" title="${esc(zoom.view.title || "View zoom: the editor only")}. Ctrl+wheel over the preview also zooms."><button id="view-out" title="Zoom out">−</button><button id="view-pct" class="flat" title="Back to 100%">100%</button><button id="view-in" title="Zoom in">+</button><button id="view-fit" title="Zoom so that all of it fits">Fit</button></span>` : ""),
      // Show: a menu of what the canvas shows (the same switches, kept as they were)
      show: `<span class="show-menu"><button id="b-show" class="menu-btn" title="What the canvas shows while editing (Preview hides all of it)">Show ▾</button><span id="show-pop" class="show-pop" hidden>${t.show.filter((s) => s[4] !== "bar").map(([k, text, title]) => `<label${titleAttr(title)}><input id="g-${k}" type="checkbox"> ${esc(text)}</label>`).join("")}</span></span>`,
      ...Object.fromEntries(t.show.filter((s) => s[4] === "bar").map(([k, text, title]) => [`show:${k}`, `<label class="bar-toggle"${titleAttr(title)}><input id="g-${k}" type="checkbox"><span>${esc(text)}</span></label>`])), // one of `show` on the toolbar, as an on/off button
      overlay: '<button id="b-overlay" title="Put a Bitwig screenshot over the preview to compare (at the same UI scale)">Overlay…</button>' +
        '<span id="overlay-tools" hidden><input id="overlay-opacity" type="range" min="0" max="1" step="0.05" value="0.5" title="Opacity"> x <input id="overlay-x" type="number" value="0" style="width:52px"> y <input id="overlay-y" type="number" value="0" style="width:52px"> <button id="overlay-clear">×</button></span>' +
        '<input id="overlay-input" type="file" accept="image/*" hidden>',
      // + Add: the palette's items (each kept as it was, hidden), listed in a menu
      add: '<button id="b-add" class="menu-btn add-btn" title="Add to the layout">+ Add ▾</button>',
      messages: '<button id="b-messages" class="messages-btn" title="Messages and problems"><span class="msg-icon" aria-hidden="true">≡</span><span id="msg-count" class="msg-count"></span></button>',
      mode: '<span class="mode" title="Edit, or see exactly what Bitwig builds without the editor\'s marks (P)"><button id="b-edit" class="on">Edit</button><button id="b-preview">Preview (P)</button></span>',
    };
    const fill = (host, list, add) => {
      for (const x of list) {
        if (x === "|") host.append(el("span", "sep"));
        else if (x === ">") host.append(el("span", "grow"));
        else if (typeof x === "string" && parts[x]) host.insertAdjacentHTML("beforeend", parts[x]);
        else if (typeof x === "string") host.append(el("span", "muted", x));
        else if (x instanceof Node) host.append(x);
        else if (x.menu) {
          const b = EC.el("button", "menu-btn" + (x.primary ? " primary" : ""), x.text + " ▾");
          if (x.id) b.id = x.id;
          if (x.title) b.title = x.title;
          if (x.folder) b.dataset.folder = x.folder;
          b.menu = x.menu;
          host.append(b);
        } else {
          const b = EC.button(x.text, x.on || (() => add(x.add)), x.title, x.primary ? "primary" : x.small ? "small" : "");
          if (x.id) b.id = x.id;
          if (x.add) b.dataset.add = x.add;
          if (x.folder) b.dataset.folder = x.folder;
          b.hidden = !!x.hidden;
          host.append(b);
        }
      }
    };
    fill(header.querySelector(".tools"), t.tools);
    const mb = header.querySelector("#b-messages"); // the messages: the far right corner, after Build, apart from Saved
    if (mb) header.querySelector(".tools").append(mb);
    fitBar(header, (t.squeeze || []).concat(SQUEEZE));
    fill(main.querySelector(".palette"), t.palette || [], (kind) => t.add(kind));
    fill($("canvas-tools"), t.canvasBar || []);
    fill(main.querySelector("#outline-tools"), (t.outlineTools || []).map((x) => Object.assign({ small: true }, x)));
  }

  /**
   * The + Add menu (fields.openCascade): the palette's buttons in order (a hidden one is left out). A text before them
   * is a group (Grid, Panel), and a button's folder ({folder} in the palette) the folder in it; a button with a menu
   * of its own lists its entries in that folder, or in the one an entry names ({folder} in its options). A folder with
   * nothing in it at the current level isn't shown.
   */
  function addItems() {
    const out = [];
    let group;
    for (const n of document.querySelectorAll(".palette > *")) {
      if (n.classList.contains("muted") && n.tagName === "SPAN") { group = n.textContent; continue; }
      if (n.tagName !== "BUTTON" || n.hidden) continue;
      const folder = n.dataset.folder;
      if (n.menu) {
        const name = n.textContent.replace(/\s*▾$/, "");
        for (const [text, on, title, o] of n.menu()) out.push({ path: [group, (o && o.folder) || folder || name].filter(Boolean), text, on, title, disabled: o && o.disabled });
      } else out.push({ path: [group, folder].filter(Boolean), text: n.textContent, on: () => n.click(), title: n.title });
    }
    return out;
  }

  /** A labelled control for the palette or the top bar. */
  EC.labelled = (text, ctl, title, id) => {
    const l = el("label", "muted", text + " ");
    if (title) l.title = title;
    if (id) l.id = id;
    l.append(ctl);
    return l;
  };

  /** A bar that shares room between the element before it and what is after: `size(px)` takes the new size. */
  function splitter(bar, size, done) {
    bar.addEventListener("pointerdown", (e) => {
      e.preventDefault();
      const move = (ev) => size(ev.clientY, ev.clientX);
      const up = () => { removeEventListener("pointermove", move); removeEventListener("pointerup", up); done(); };
      addEventListener("pointermove", move);
      addEventListener("pointerup", up);
    });
  }

  // ---------- the editor ----------

  EC.editor = (t) => {
    buildPage(t);
    const store = EC.store(t.id);
    const { key, same } = EC.path;
    const JSON_PATH = ["#json"], isJson = (p) => Array.isArray(p) && p.length === 1 && p[0] === "#json";
    /** The JSON entry's Inspector: what it is; the JSON itself fills the canvas area. */
    const jsonInspector = (box) => { if (t.source) { box.append(el("p", "muted", t.source.about)); return t.source.name; } box.append(el("p", "muted", "The document as it is saved. It is shown in the canvas area: edit it there and press Apply edited JSON. Select anything else, or press Esc, to go back to the canvas.")); return "JSON"; };
    const view = EC.store(t.id + "-view"); // the page's own proportions
    // savedDoc: the document as last marked saved, kept for this tab so a reload (which restores the work) still knows it
    const SAVED_KEY = "editor-core-saved:" + location.pathname;
    const keptSaved = () => { try { return sessionStorage.getItem(SAVED_KEY); } catch (e) { return null; } };
    let dragged = null, toastTimer = 0, savedDoc = keptSaved(), refusedField = false, inspected = null;
    const live = new WeakSet(); // fields that write to the document as they are typed in (fieldEdit)
    const ORDER = { error: 0, warning: 1, info: 2 };

    const ed = {
      target: t,
      selection: [[]], // the selected nodes' paths, at least one; the root's is []
      problems: null,
      levels: new Map(), // path key: "error" or "warning", for nodes with problems

      /** The left pane's tab, with target.sideTabs. */
      side: t.sideTabs ? t.sideTabs[0][0] : null,
      /** The selected node (the first of several). */
      get sel() { return ed.selection[0]; },
      set sel(path) { ed.selection = [path]; },
      isSelected: (path) => ed.selection.some((p) => same(p, path)),
      /** The JSON's Outline entry (the core's, last in the Outline): selected, the JSON fills the canvas area. */
      JSON_PATH,
      isJson,
      jsonShown: () => ed.selection.length === 1 && isJson(ed.sel),
      /** Whether a path is there: the target's, or the JSON entry. */
      exists: (p) => isJson(p) || t.exists(p),

      /** Selects a path, or a list of paths. `quiet`: without drawing again. */
      select(what, quiet) {
        const list = Array.isArray(what[0]) ? what : [what];
        const changed = list.length !== ed.selection.length || list.some((p, i) => !same(p, ed.selection[i]));
        ed.selection = list;
        ed.history.endField();
        if (t.selected) t.selected(changed);
        if (!quiet) ed.renderAll();
      },

      /** A click on a node: selects it; with Shift or Ctrl, adds it to or takes it out of the selection. */
      pick(path, e) {
        if (t.deselects && path.length && !isJson(path) && ed.selection.length === 1 && ed.isSelected(path)) return ed.select([]);
        if (!(t.multi && path.length && (e.shiftKey || e.ctrlKey || e.metaKey))) return ed.select(path);
        const others = ed.selection.filter((p) => p.length && !same(p, path));
        const list = ed.isSelected(path) ? others : others.concat([path]);
        ed.select(list.length ? list : []);
      },

      // ---------- edits ----------

      /**
       * A change made by a button or a drop: one undo step, then everything is drawn again. Selects `sel`, or the object
       * `fn` returns. opts.after(): once drawn (sizes known), before the change is checked; true when it changed
       * something (a new node moved clear of the others), which is drawn again. opts.whole: the document is replaced
       * (opened, its JSON edited): never refused and nothing in it moved; its problems are listed. An edit that changed
       * nothing leaves no step.
       */
      edit(fn, sel, opts) {
        opts = opts || {};
        const was = JSON.stringify(t.doc()), before = ed.mark(), keep = ed.selection, wide = !opts.whole && ed.wide();
        if (wide && t.wideStart) t.wideStart();
        ed.history.snapshot(was);
        ed.history.endField();
        const r = fn();
        if (sel !== undefined) ed.select(sel, true);
        else if (r && typeof r === "object" && !Array.isArray(r)) ed.select(t.pathOf(r) || ed.selection, true);
        ed.renderAll();
        if (opts.after && opts.after()) ed.renderAll();
        if (!opts.whole) {
          if (wide) ed.fitWide();
          else if (!ed.guard(was, before)) return ed.select(keep.filter((p) => !p.length || ed.exists(p)).length ? keep.filter((p) => !p.length || ed.exists(p)) : []);
        }
        ed.dropIfSame(was);
      },
      /** Takes the last undo step back when the document is as it was before it (`was`, its text). */
      dropIfSame(was) { if (JSON.stringify(t.doc()) === was) { ed.history.drop(); ed.renderState(); } },

      /** A change typed in a field: one undo step per field visit; the inspector keeps its focus. */
      fieldEdit(id, fn) {
        const was = JSON.stringify(t.doc()), before = ed.mark(), wide = ed.wide(), back = holding(t.doc());
        if (wide && t.wideStart) t.wideStart();
        const fresh = ed.history.field(id);
        if (document.activeElement) live.add(document.activeElement);
        fn();
        ed.renderAll({ inspector: false });
        if (wide) ed.fitWide({ inspector: false });
        else if (!ed.guard(was, before, { drop: fresh, field: back })) { refusedField = true; return; }
        if (fresh) ed.dropIfSame(was);
      },
      /** A field is left. show(): puts the value kept in it, when the one typed was refused; without it the whole inspector is drawn again (and a click on its way to another field is lost). */
      endField(show) {
        ed.history.endField();
        if (!refusedField) return;
        refusedField = false;
        if (typeof show === "function") show(); else ed.renderInspector(); // called as a listener too: then it gets the event
      },

      /** Why the document can't be kept as it is, as last drawn (target.refused and the canvas's sections), or null. */
      why: null,
      /** The nodes that overlap, as last drawn (canvas.clashes). */
      clash: [],
      /** The state an edit is checked against: {why, clash}, as last drawn. */
      mark: () => ({ why: ed.why, clash: ed.clash, keys: ed.canvas && ed.canvas.keys ? ed.canvas.keys() : null }),
      /**
       * After a change: when the target refuses it (target.refused, and it didn't before), or it made two nodes overlap
       * that didn't (canvas.js, under), it is undone (`was`, its text before) and the reason shown. False when it was.
       * Space never refuses: what doesn't fit its section or container is the target's to list in Problems (and its
       * build to refuse), and a node the change added may overlap others (it was placed where there was no room).
       * before: ed.mark() before the change (a reason alone, as before, checks only that). opts: drop (the undo step
       * made for it goes; default true), field (typed: the field keeps what was typed until it is left; what puts the
       * document back in its own objects, holding(), as the inspector goes on writing to them).
       */
      guard(was, before, opts) {
        opts = opts || {};
        if (was === null || was === undefined) return true;
        const b = before && typeof before === "object" ? before : { why: before, clash: null };
        const added = b.clash && ed.canvas && ed.canvas.added ? ed.canvas.added(ed.clash, b.clash, b.keys) : null;
        if (!(ed.why && !b.why) && !added) return true;
        const why = ed.why && !b.why ? ed.why : ed.canvas.inTheWay(added), about = ed.sel;
        t.setDoc(opts.field ? opts.field() : JSON.parse(was));
        const left = ed.selection.filter((p) => !p.length || ed.exists(p)); // what the change added is gone again
        if (left.length !== ed.selection.length) ed.select(left.length ? left : [], true);
        if (opts.drop !== false) ed.history.drop();
        ed.renderAll(opts.field ? { inspector: false } : undefined);
        ed.toast("Can't do that: " + why, { level: "refused", path: about });
        return false;
      },

      /** Whether an edit now is layout-wide (target.wide): never refused. */
      wide: () => !!(t.wide && t.wide()),
      /** After a layout-wide edit: target.fit makes room where it took room away, in the same step. Never refused. */
      fitWide(opts) {
        if (t.fit && t.fit()) ed.renderAll(opts);
      },

      undo() { if (ed.history.undo()) ed.renderAll(); },
      redo() { if (ed.history.redo()) ed.renderAll(); },

      /** The node a deeper path points into. */
      nodeOf: (path) => (t.nodeOf ? t.nodeOf(path) : path),

      // ---------- drawing ----------

      /** The document in order, and its problems. */
      check() {
        if (t.prepare) t.prepare();
        const list = t.problems();
        ed.problems = list && list.sort((a, b) => ORDER[a.level] - ORDER[b.level]);
        ed.levels = new Map();
        for (const p of ed.problems || []) {
          if (!p.path || p.level === "info") continue;
          for (const path of [p.path].concat(p.also || [])) {
            const k = key(ed.nodeOf(path));
            if (!ed.levels.has(k) || p.level === "error") ed.levels.set(k, p.level);
          }
        }
      },
      /** While a drag goes on: the preview and the inspector only. */
      renderLive() {
        ed.check();
        ed.renderPreview();
        ed.renderInspector();
      },
      /** Why the target refuses the document as it is, now (after drawing). Space isn't a reason: canvas.why() says it, for Problems. */
      whyNow: () => (t.refused ? t.refused() : null) || null,
      /** An error caught while drawing or handling the mouse: to the target (onError), else the console. Never throws. */
      reportError(e) {
        try { if (t.onError) t.onError(e); else console.error(e); } catch (e2) { console.error(e, e2); }
      },
      /** fn(), or the error reported and `fallback` returned: one part of a render that throws leaves the others drawn. */
      guarded(fn, fallback) {
        try { return fn(); } catch (e) { ed.reportError(e); return fallback; }
      },
      /** Saved or not, and whether there is a step to undo or redo. */
      renderState() {
        if ($("saved")) $("saved").textContent = ed.dirty ? "Not saved" : "Saved";
        if ($("b-undo")) $("b-undo").disabled = !ed.history.canUndo;
        if ($("b-redo")) $("b-redo").disabled = !ed.history.canRedo;
      },
      renderAll(opts) {
        opts = opts || {};
        const g = ed.guarded;
        g(() => ed.check());
        ed.renderState();
        if (t.docName) g(() => { const n = t.docName(); if (t.docMenu) $("doc-name").querySelector(".doc-text").textContent = n; else $("doc-name").textContent = n ? " · " + n : ""; });
        if (t.renderTop) g(() => t.renderTop());
        g(() => ed.outline.render());
        g(() => ed.syncJson());
        g(() => ed.renderPreview());
        ed.why = g(() => ed.whyNow(), null);
        ed.clash = g(() => (ed.canvas && ed.canvas.clashes ? ed.canvas.clashes() : []), []);
        g(() => ed.problemsPane.render());
        g(() => ed.json.render());
        if (t.params) g(() => ed.params.render());
        if (opts.inspector !== false) g(() => ed.renderInspector());
        g(() => ed.save());
      },
      renderPreview() {
        if (ed.surface.following) { ed.surface.zoom = t.zoom.follow(); ed.surface.sync(); }
        t.renderPreview();
        if (ed.canvas) ed.canvas.drawn();
      },
      renderInspector() {
        ed.fields.closePicker();
        const box = $("inspector");
        // The same selection drawn again (after an edit) keeps its scroll position; a new one starts at the top.
        const now = JSON.stringify(ed.selection), again = now === inspected;
        inspected = now;
        const draw = () => { box.innerHTML = ""; return ed.jsonShown() ? jsonInspector(box) : t.inspect(box); };
        const title = again ? EC.keepScroll(box, draw) : draw();
        $("insp-title").textContent = title === null ? "Inspector" : title;
        if (title === null) return;
        const here = (ed.problems || []).filter((p) => p.path && ed.selection.length === 1 && same(ed.nodeOf(p.path), ed.sel));
        if (here.length) {
          box.append(ed.fields.h3("Problems here"));
          for (const p of here) box.append(ed.fields.help(`${p.level}: ${p.message}`));
        }
      },
      save: () => store.save(t.saved()),

      /** Whether the document differs from what was last marked saved. */
      get dirty() { return t.dirty ? !!t.dirty() : savedDoc !== JSON.stringify(t.doc()); },
      /** Whether the designer has marked a document saved (in this tab, reloads included): until then the Designer window takes no unsaved work as lost. */
      get everSaved() { return savedDoc !== null; },
      /** Marks the document saved. `doc`: what was saved, when that isn't the document as it is now (edited while it was sent). */
      markSaved(doc) {
        savedDoc = JSON.stringify(doc || t.doc());
        try { sessionStorage.setItem(SAVED_KEY, savedDoc); } catch (e) { /* no session storage: known until a reload */ }
        if ($("saved")) $("saved").textContent = doc && ed.dirty ? "Not saved" : "Saved";
      },

      /** Draws a target's own tab again. */
      renderTab(id) {
        const x = t.tabs.find((y) => y.id === id), box = $("tab-" + id);
        box.innerHTML = "";
        x.render(box);
      },
      /** A notice across the page, under the top bar; null takes it away. */
      banner(node) {
        const old = $("banner");
        if (old) old.remove();
        document.body.classList.toggle("has-banner", !!node);
        if (!node) return;
        const b = el("div", "banner");
        b.id = "banner";
        b.append(...[].concat(node));
        document.querySelector("main").before(b);
      },

      /**
       * A message: shown briefly, then kept in the messages drawer. opts: level ("notice", "refused", "done",
       * "error"), path (the item it is about: clicking it in the drawer selects it), quiet (kept, not shown).
       */
      toast(text, opts) {
        opts = opts || {};
        ed.problemsPane.add(text, opts.level || (/^Can't /.test(text) ? "refused" : "notice"), opts.path);
        if (opts.quiet) return;
        const e = $("toast");
        e.textContent = text;
        e.hidden = false;
        clearTimeout(toastTimer);
        toastTimer = setTimeout(() => { e.hidden = true; }, 3200);
      },
      /** Opens the panel over the canvas at a tab: "json" or one of the target's. */
      showTab(name) {
        $("bottom").hidden = false;
        document.querySelectorAll(".dock .tabs [data-tab]").forEach((b) => b.classList.toggle("on", b.dataset.tab === name));
        document.querySelectorAll(".dock > .tab").forEach((p) => { p.hidden = p.id !== "tab-" + name; });
      },
      closeTab() { if (ed.jsonShown()) return ed.select([]); $("bottom").hidden = true; },
      /** The JSON fills the canvas area while its Outline entry is selected; it goes when something else is. */
      syncJson() {
        const on = ed.jsonShown(), b = $("bottom");
        if (on) { ed.showTab("json"); b.classList.add("full"); }
        else if (b.classList.contains("full")) { b.classList.remove("full"); b.hidden = true; }
      },
      /**
       * The left pane's tabs, "outline" and "params": one fills the pane, or both stacked (Ctrl-click the other tab).
       * how: "only" (a plain click), "toggle" (Ctrl-click: shown with the other, or closed if both are), "close"; left
       * out (a call from code), the tab is shown, beside the other if both are already.
       */
      showSide(name, how) {
        if (t.sideTabs) { if (name !== ed.side) { ed.setSide(name); ed.select([]); } return; }
        const shown = ["outline", "params"].filter((s) => !$(s + "-panel").hidden);
        let on;
        if (how === "close") on = shown.filter((s) => s !== name);
        else if (how === "toggle") on = shown.includes(name) ? shown.filter((s) => s !== name) : shown.concat(name);
        else if (how === "only") on = [name];
        else on = shown.includes(name) ? shown : [name];
        if (!on.length) on = [name === "outline" ? "params" : "outline"];
        const both = on.length > 1;
        document.querySelectorAll(".side-tabs [data-side]").forEach((b) => {
          b.classList.toggle("on", on.includes(b.dataset.side));
          const x = b.querySelector(".side-x");
          if (x) x.hidden = !both;
        });
        $("outline-panel").hidden = !on.includes("outline");
        $("params-panel").hidden = !on.includes("params");
        $("left").classList.toggle("both-sides", both);
      },
      /** Shows a tab of target.sideTabs, its search cleared; the selection stays, and nothing is drawn. */
      setSide(name) {
        ed.side = name;
        document.querySelectorAll(".side-tabs [data-side]").forEach((b) => b.classList.toggle("on", b.dataset.side === name));
        const text = t.sideTabs.find((x) => x[0] === name)[1];
        $("b-left-open").firstChild.textContent = text;
        $("b-left-open").title = "Show " + text;
        ed.outline.narrow();
      },
      /** Edit or Preview: Preview shows exactly what Bitwig builds, without the editor's marks. */
      preview: false,
      setPreview(on) {
        on = !!on;
        if (on === ed.preview) return;
        ed.preview = on;
        document.body.classList.toggle("previewing", on);
        $("b-edit").classList.toggle("on", !on);
        $("b-preview").classList.toggle("on", on);
        $("preview-note").hidden = !on;
        if (t.previewMode) ed.guarded(() => t.previewMode(on));
        ed.renderPreview();
      },

      // ---------- dragging nodes and parameters ----------

      get dragged() { return dragged; },
      startDrag(e, payload, text) {
        dragged = payload;
        e.dataTransfer.setData("text/plain", text);
        document.body.classList.add("dragging");
      },
      endDrag() {
        dragged = null;
        document.body.classList.remove("dragging");
        document.querySelectorAll(".drop-before, .drop-into, .drop-after, .pv-drop").forEach((n) => n.classList.remove("drop-before", "drop-into", "drop-after", "pv-drop"));
      },

      // ---------- files ----------

      chooseFiles: () => $("file-input").click(),
      openFiles(files) {
        if (t.files.raw && t.files.raw(Array.from(files || []))) return;
        Promise.all(Array.from(files || []).map((f) => f.text().then((text) => [f.name, text]))).then((list) => t.files.open(list));
      },
      /** Saves a text as a file, as the browser does. */
      download(text, name) {
        const a = document.createElement("a");
        a.href = URL.createObjectURL(new Blob([text], { type: "application/json" }));
        a.download = name;
        document.body.append(a);
        a.click();
        setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 1000);
      },
      /** Copies a text; when the browser won't, shows it selected in the JSON tab. */
      copy(text, done) {
        (navigator.clipboard ? navigator.clipboard.writeText(text) : Promise.reject()).then(() => ed.toast(done), () => {
          ed.json.show(text);
          ed.toast("Copy it from the JSON tab (Ctrl+C)");
        });
      },

      /** Brings back the kept work and draws everything. */
      start() {
        t.restore(store.load());
        ed.surface.sync();
        for (const x of t.tabs || []) ed.renderTab(x.id);
        ed.renderAll();
      },
    };

    // The page's proportions and panes: the side panes' widths, whether each is collapsed, the panel over the canvas.
    // A narrow window gives the canvas its room: under NARROW the Outline collapses (opened, it lies over the canvas),
    // under NARROWER the Inspector lies over the canvas too (collapsed, it is a strip at the edge).
    const NARROW = 1180, NARROWER = 900;
    const V = Object.assign({ bottom: null, side: null, insp: null, leftShut: false, rightShut: false, view: 1 }, view.load());
    const left = $("left"), right = $("right"), bottom = $("bottom"), grid = document.querySelector("main.grid");
    const over = { left: false, right: true }; // in a narrow window: whether the pane is open over the canvas (not kept)
    /** The side panes' width limits: wide enough for the Outline's tools, never more than 45% of the window. */
    const sideLimits = () => [220, Math.max(220, Math.min(640, Math.round(innerWidth * 0.45)))];
    const inspLimits = () => [260, Math.max(260, Math.min(640, Math.round(innerWidth * 0.45)))];
    // No width dragged: wide enough for the Outline's tools on one line, measured as drawn (each editor's own tools,
    // in its font), with room kept for the Outline's scroll bar (it comes and goes as the Outline grows) and a little
    // to spare; never under the stylesheet's 280.
    const SIDE_SPARE = 12;
    const scrollBar = () => { const d = document.createElement("div"); d.style.cssText = "position:absolute;visibility:hidden;width:100px;height:100px;overflow:scroll"; document.body.append(d); const w = d.offsetWidth - d.clientWidth; d.remove(); return w; };
    const outlinePanel = $("outline-panel");
    const fitSide = () => {
      if (V.side) return;
      const h2 = outlinePanel.querySelector("h2"), tools = $("outline-tools");
      if (!h2 || !tools || !h2.offsetWidth || outlinePanel.hidden || !left.offsetWidth) return; // no tools, no heading: nothing to fit
      grid.style.removeProperty("--side");
      const keep = tools.style.flexWrap;
      tools.style.flexWrap = "nowrap"; // the tools on one line: their full width
      const cs = getComputedStyle(h2);
      const need = parseFloat(cs.paddingLeft) + tools.scrollWidth + parseFloat(cs.paddingRight);
      tools.style.flexWrap = keep;
      const bar = outlinePanel.offsetWidth - outlinePanel.clientWidth ? 0 : scrollBar(); // a scroll bar showing now is already out of clientWidth
      const short = need + bar + SIDE_SPARE - h2.clientWidth, base = left.getBoundingClientRect().width;
      if (short > 0) grid.style.setProperty("--side", Math.min(sideLimits()[1], Math.ceil(base + short)) + "px");
    };
    new MutationObserver(() => fitSide()).observe($("outline-tools"), { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ["hidden", "class"] }); // not style: fitSide sets it
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(() => fitSide());
    /** How each side pane shows now: "open", "shut" (a strip) or "over" (open over the canvas). */
    const sides = () => {
      const narrow = innerWidth < NARROW, narrower = innerWidth < NARROWER;
      const l = narrow ? (over.left ? "over" : "shut") : V.leftShut ? "shut" : "open";
      const r = narrower ? (over.right ? "over" : "shut") : V.rightShut ? "shut" : "open";
      return { left: l, right: r };
    };
    const proportions = () => {
      const s = sides();
      if (V.side) { const [lo, hi] = sideLimits(); grid.style.setProperty("--side", Math.max(lo, Math.min(hi, V.side)) + "px"); }
      if (V.insp) { const [lo, hi] = inspLimits(); grid.style.setProperty("--insp", Math.max(lo, Math.min(hi, V.insp)) + "px"); }
      for (const [pane, how] of [[left, s.left], [right, s.right]]) {
        pane.classList.toggle("shut", how === "shut");
        pane.classList.toggle("over", how === "over");
      }
      grid.classList.toggle("left-shut", s.left !== "open");
      grid.classList.toggle("right-shut", s.right !== "open");
      $("b-left-open").hidden = s.left !== "shut";
      $("b-right-open").hidden = s.right !== "shut";
      bottom.style.height = V.bottom ? V.bottom + "px" : t.bottom || "";
      if (!V.side && s.left !== "shut") fitSide();
    };
    /** Opens or collapses a side pane ("left", "right"): kept, unless the window is narrow (then only until it isn't). */
    const setSide = (which, open) => {
      const s = sides()[which], narrow = which === "left" ? innerWidth < NARROW : innerWidth < NARROWER;
      if (narrow) over[which] = open;
      else V[which + "Shut"] = !open;
      if (s !== sides()[which] || !narrow) { proportions(); view.save(V); }
      if (which === "left" && open) ed.outline.reveal(); // what was selected while it was shut
    };
    let wasNarrow = [innerWidth < NARROW, innerWidth < NARROWER];
    addEventListener("resize", () => {
      const now = [innerWidth < NARROW, innerWidth < NARROWER];
      if (now[0] !== wasNarrow[0]) over.left = false; // narrowed: the Outline goes first
      if (now[1] !== wasNarrow[1]) over.right = true; // narrower: the Inspector lies over the canvas, still open
      wasNarrow = now;
      proportions();
    });
    splitter($("bottom-divider"), (y) => { const r = bottom.parentNode.getBoundingClientRect(); V.bottom = Math.round(Math.max(90, Math.min(r.height - 80, r.bottom - y))); proportions(); }, () => view.save(V));
    splitter($("side-divider"), (y, x) => { const [lo, hi] = sideLimits(); V.side = Math.round(Math.max(lo, Math.min(hi, x - left.getBoundingClientRect().left))); proportions(); }, () => view.save(V));
    splitter($("insp-divider"), (y, x) => { const [lo, hi] = inspLimits(); V.insp = Math.round(Math.max(lo, Math.min(hi, right.getBoundingClientRect().right - x))); proportions(); }, () => view.save(V));
    $("b-left-shut").addEventListener("click", () => setSide("left", false));
    $("b-left-open").addEventListener("click", () => setSide("left", true));
    $("b-right-shut").addEventListener("click", () => setSide("right", false));
    $("b-right-open").addEventListener("click", () => setSide("right", true));
    $("b-bottom").addEventListener("click", () => ed.closeTab());
    proportions();
    ed.sides = { get: sides, set: setSide };

    ed.history = EC.history({
      get: t.doc,
      set(o) {
        t.setDoc(o);
        ed.selection = ed.selection.filter((p) => ed.exists(p));
        if (!ed.selection.length) ed.selection = [[]];
      },
    });
    ed.fields = EC.fields(ed);
    ed.outline = EC.outline(ed);
    ed.params = EC.params(ed);
    ed.problemsPane = EC.problems(ed);
    ed.json = EC.json(ed);
    ed.surface = EC.surface(ed);
    if (t.sideTabs) ed.setSide(ed.side);
    if (t.docMenu) ed.fields.menu($("doc-name"), t.docMenu);
    if (t.canvas) ed.canvas = EC.canvas(ed, t.canvas);
    document.querySelectorAll(".top button, .canvas-bar button, .palette button").forEach((b) => { if (b.menu) ed.fields.menu(b, b.menu); });
    if ($("b-add")) $("b-add").addEventListener("click", () => { const pop = document.querySelector(".picker.cascade"); if (pop) ed.fields.closePicker(); else ed.fields.openCascade($("b-add"), addItems()); });
    /** The view zoom (target.zoom.view): kept with the page's proportions, not with the work. */
    ed.viewZoom = { get: () => V.view || 1, set: (v) => { V.view = v; view.save(V); } };
    if (t.zoom.view) {
      $("view-out").addEventListener("click", () => ed.surface.stepView(-1));
      $("view-in").addEventListener("click", () => ed.surface.stepView(1));
      $("view-pct").addEventListener("click", () => ed.surface.setView(1));
      $("view-fit").addEventListener("click", () => ed.surface.fitView());
    }
    if (t.zoom.buttons) {
      $("zoom-out").addEventListener("click", () => ed.surface.stepZoom(-1));
      $("zoom-in").addEventListener("click", () => ed.surface.stepZoom(1));
      $("zoom-fit").addEventListener("click", t.zoom.buttons.fit);
    }

    // ---------- events ----------

    if ($("b-undo")) $("b-undo").addEventListener("click", ed.undo);
    if ($("b-redo")) $("b-redo").addEventListener("click", ed.redo);
    document.querySelectorAll(".dock .tabs [data-tab]").forEach((b) => b.addEventListener("click", () => ed.showTab(b.dataset.tab)));
    document.querySelectorAll(".side-tabs [data-side]").forEach((b) => b.addEventListener("click", (e) => {
      if (e.target.closest(".side-x")) return ed.showSide(b.dataset.side, "close");
      ed.showSide(b.dataset.side, e.ctrlKey || e.metaKey ? "toggle" : "only");
    }));
    if ($("b-edit")) {
      $("b-edit").addEventListener("click", () => ed.setPreview(false));
      $("b-preview").addEventListener("click", () => ed.setPreview(true));
    }
    if ($("b-messages")) $("b-messages").addEventListener("click", () => ed.problemsPane.open(!ed.problemsPane.isOpen));
    $("b-drawer-shut").addEventListener("click", () => ed.problemsPane.open(false));
    $("b-clear-all").addEventListener("click", () => ed.problemsPane.clearAll());
    if ($("b-show")) {
      const pop = $("show-pop");
      $("b-show").addEventListener("click", () => { pop.hidden = !pop.hidden; $("b-show").classList.toggle("on", !pop.hidden); });
      document.addEventListener("mousedown", (e) => { if (!pop.hidden && !e.target.closest(".show-menu")) { pop.hidden = true; $("b-show").classList.remove("on"); } });
    }
    if (t.clearParams) $("b-sheet-clear").addEventListener("click", t.clearParams.on);
    document.addEventListener("dragend", ed.endDrag);

    if (t.files) {
      $("file-input").addEventListener("change", (e) => { ed.openFiles(e.target.files); e.target.value = ""; });
      let depth = 0;
      const isFiles = (e) => e.dataTransfer && Array.from(e.dataTransfer.types || []).includes("Files");
      addEventListener("dragenter", (e) => { if (isFiles(e)) { depth++; $("drop-hint").hidden = false; } });
      addEventListener("dragleave", (e) => { if (isFiles(e) && --depth <= 0) { depth = 0; $("drop-hint").hidden = true; } });
      addEventListener("dragover", (e) => { if (isFiles(e)) e.preventDefault(); });
      addEventListener("drop", (e) => {
        if (!isFiles(e)) return;
        e.preventDefault();
        depth = 0;
        $("drop-hint").hidden = true;
        ed.openFiles(e.dataTransfer.files);
      });
    }
    if (t.pasted) addEventListener("paste", (e) => {
      if (e.target.closest && e.target.closest("input, textarea")) return;
      const text = e.clipboardData && e.clipboardData.getData("text");
      if (text && text.trim().startsWith("{")) t.pasted(text);
    });

    // ---- Ctrl+Z, Ctrl+Shift+Z and Ctrl+Y with a field focused ----
    // What is half typed there goes first, alone; with nothing half typed they are the editor's, as anywhere on the page,
    // and the focus stays in the field. A field that writes to the document at every key (live) has its typing in the
    // editor's undo: one step a visit. In any other (a search, a name asked for) the browser takes the typing back.
    const arrived = new WeakMap(); // field -> its value when it got the focus, or was last committed
    let browsers = null;           // the field whose typing the browser took back last: its redo is the browser's too
    const TEXT = /^(text|search|number|url|email|tel|password|textarea)$/;
    for (const type of ["focusin", "change"]) document.addEventListener(type, (e) => { if (e.target.type) arrived.set(e.target, e.target.value); }, true);
    document.addEventListener("input", (e) => { if (!/^history/.test(e.inputType || "")) browsers = null; }, true);
    /** The same field, before and after the page is drawn again: by its place among those of its kind and label. */
    const placeOf = (n) => {
      const root = n.closest("dialog[open]") || n.closest("#inspector") || document.body;
      const sign = (x) => { const l = x.closest("label") || (x.closest(".field") && x.closest(".field").querySelector("label")); return [x.type, x.id, x.dataset.focus || "", l ? l.textContent : ""].join("|"); };
      const all = () => [...root.querySelectorAll("input, textarea, select")], mine = sign(n), at = all().filter((x) => sign(x) === mine).indexOf(n);
      return () => (n.isConnected ? n : all().filter((x) => sign(x) === mine)[at]);
    };
    function stepInField(e, n, redo) {
      const text = TEXT.test(n.type), again = placeOf(n);
      const back = () => { const now = again(); if (now && !now.disabled) { now.focus({ preventScroll: true }); arrived.set(now, now.value); if (TEXT.test(now.type) && now.type !== "textarea") now.select(); } };
      if (text && n.halfTyped && n.halfTyped()) { e.preventDefault(); if (!redo) { n.untype(); n.select(); } return; }
      if (text && !n.halfTyped && !live.has(n) && (redo ? browsers === n : n.value !== arrived.get(n))) { browsers = n; return; }
      e.preventDefault();
      const refused = refusedField && !redo; // typed, taken and refused: it was never in the document
      browsers = null;
      n.blur(); // its visit ends; the JSON shown is written again only without the focus
      if (refused) { ed.endField(); return back(); }
      if (redo) ed.redo(); else ed.undo();
      back();
    }

    document.addEventListener("keydown", (e) => {
      const typing = e.target.closest && e.target.closest("input, textarea, select");
      const mod = e.ctrlKey || e.metaKey, k = e.key.toLowerCase();
      const run = (fn, ...args) => { if (fn && fn(...args) !== false) e.preventDefault(); };
      if (ed.canvas && ed.canvas.dragging()) { // Escape puts everything back; no other command runs, as it would change what is being dragged
        if (/^(Control|Meta|Shift|Alt|AltGraph)$/.test(e.key)) return; // the drag's own
        e.preventDefault();
        if (e.key === "Escape") ed.canvas.cancelDrag();
        return;
      }
      if (mod && k === "s") return run(t.save);
      if (typing) { if (mod && (k === "z" || k === "y") && !e.altKey) stepInField(e, typing, k === "y" || e.shiftKey); return; }
      const arrow = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key];
      if (mod && k === "z") { e.preventDefault(); if (e.shiftKey) ed.redo(); else ed.undo(); }
      else if (mod && k === "y") { e.preventDefault(); ed.redo(); }
      else if (ed.jsonShown() && !(e.key === "Escape" || (k === "p" && !mod && !e.altKey))) return; // the JSON entry: no node to delete, copy or move
      else if (e.key === "Delete" || e.key === "Backspace") run(t.remove);
      else if (mod && k === "d") run(t.duplicate);
      else if (mod && k === "a") { if (ed.canvas && ed.canvas.selectSiblings && ed.canvas.selectSiblings()) e.preventDefault(); else run(t.selectAll); } // sections selected: all their siblings
      else if (e.altKey && arrow && !mod && t.fineNudge && t.fineNudge(arrow[0], arrow[1]) !== false) e.preventDefault(); // optional: a finer step (the target says when it applies)
      else if (e.altKey && arrow && arrow[1]) run(t.moveBy, arrow[1]);
      else if (arrow && !mod && !e.altKey) run(t.nudge, arrow[0], arrow[1], e.shiftKey);
      else if (k === "p" && !mod && !e.altKey) { e.preventDefault(); ed.setPreview(!ed.preview); }
      else if (e.key === "Escape" && $("show-pop") && !$("show-pop").hidden) { $("show-pop").hidden = true; $("b-show").classList.remove("on"); }
      else if (e.key === "Escape" && ed.problemsPane.isOpen) ed.problemsPane.open(false);
      else if (e.key === "Escape" && !$("bottom").hidden) ed.closeTab();
      else if (e.key === "Escape" && t.up) t.up();
    });

    EC.current = ed; // the page's editor (the Designer window asks it about unsaved work)
    return ed;
  };
})(window);
