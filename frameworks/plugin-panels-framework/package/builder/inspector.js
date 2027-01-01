/*
 * Framework: Shell's item inspector, shared: a control's kind, parameter, label, size, styles, fonts and colours, value
 * format, choices, values, snap, alternatives, hints and placement, and an envelope's segments. Designer: Shell
 * and Designer: Grid both draw a control's inspector from here, so the two can't drift apart.
 * PPBInspector(ctx) returns the functions; ctx gives what they work on (the editor, its fields, the layout, the
 * sheet's parameters) and the parts that stay each editor's own (a spacer's and a canvas's inspector, Align).
 * ctx.conditions (optional): draws Visible if and Enabled if; the parameters at the values the preview shows ([] without a sheet).
 * ctx.source (optional): what owns the parameters, for the texts; Framework: Shell's is the plug-in (Designer: Grid: "module").
 */
(function () {
  "use strict";
  window.PPBInspector = function (ctx) {
    const PPB = window.PPB, EC = window.EditorCore, PT = EC.theme;
    const { isObj, isNum, has, kindOf, getAt, setKey } = PPB;
    const { $, fmt, el } = EC;
    const { key } = EC.path;
    const { S, ed, F, layout, params, usesPages, setVal, fText, fNum, fSelect, tri, smallButton, fontList, colourList, buttonStyleList, dropdownStyleList, optionStyleList, knobStyleList,
      inspectSpacer, inspectCanvas, alignSection, NOT_YET, KNOB_SIZE, ARROW_WIDTH } = ctx;
    // Optional, for an editor whose parameters are named its own way (Designer: Grid's): paramField(box, it, kind)
    // draws the parameter part and returns the parameter (a sheet entry) or null; paramOf(it, kind) is that parameter;
    // kinds, the kinds an item may be changed to. Left out, Framework: Shell's own.
    const paramOf = ctx.paramOf || (() => PPB.resolveLayout(layout(), params()).get(key(ed.sel)) || null);
    const KIND_CHOICES = ctx.kinds || PPB.KINDS.filter((k) => !["row", "spacer", "canvas", "box", "line", "page", "view"].includes(k));
    const { edit, fieldEdit, renderInspector, toast } = ed;
    const { h3, help, field, input, combo } = F;
    /** The inspector, its texts naming ctx.source where they say "plug-in" (Framework: Shell's own texts are unchanged). */
    function inspectItem(box, it, kind) {
      const before = box.childNodes.length, out = drawItem(box, it, kind);
      if (ctx.source) [...box.childNodes].slice(before).forEach(renameSource);
      return out;
    }
    function renameSource(n) {
      const swap = (t) => t.replace(/\bplug-ins?\b(?! Panels)/gi, (w) => (w[0] === "P" ? ctx.source[0].toUpperCase() + ctx.source.slice(1) : ctx.source) + (/s$/i.test(w) ? "s" : ""));
      const walk = document.createTreeWalker(n, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
      for (let e = n; e; e = walk.nextNode()) {
        if (e.nodeType === 3) { if (/plug-in/i.test(e.nodeValue)) e.nodeValue = swap(e.nodeValue); continue; }
        for (const k of ["title", "placeholder"]) if (e.hasAttribute(k) && /plug-in/i.test(e.getAttribute(k))) e.setAttribute(k, swap(e.getAttribute(k)));
      }
    }
    function drawItem(box, it, kind) {
      if (kind === "spacer") return inspectSpacer(box, it);
      if (kind === "canvas" || kind === "box" || kind === "line") return inspectCanvas(box, it, kind);
      if (kind === "view") return inspectView(box, it);
      // a horizontal slider is Bitwig's own row: only its direction and alternatives (a vertical fader takes the rest)
      const rel = new Set((kind === "slider" && !PPB.isVertical(it) ? ["direction", "alternatives"] : PPB.KIND_KEYS[kind]).concat(PPB.COMMON_ITEM_KEYS));
      // kind
      if (kind !== "page") { // a button stays a button: its action is its whole meaning
        const ks = document.createElement("select");
        for (const k of KIND_CHOICES.filter((k) => !NOT_YET.has(k) || k === kind)) ks.append(new Option(k === "slider" ? "fader" : k, k)); // a slider is offered as the fader
        ks.value = kind;
        ks.addEventListener("change", () => edit(() => changeKind(it, kind, ks.value), ed.sel));
        box.append(field("kind", ks));
      }
      if (kind === "envelope") return inspectEnvelope(box, it);
      // reference
      let param = null;
      if (kind === "text") box.append(fText(it, "text", "text", "item"));
      else if (kind === "page") pageActionField(box, it);
      else if (kind === "meter") box.append(fSelect(it, "meter", "source", "item", [["output", "output"], ["input", "input (the level going into the plug-in)"]]));
      else if (ctx.paramField) param = ctx.paramField(box, it, kind);
      else {
        const names = params().map((p) => p.name).concat(params().map((p) => "#" + p.index), ["auto:knob", "auto:list", "auto:toggle"]);
        box.append(fText(it, kind, "parameter", "item", { list: names, optional: false, title: "A name, names separated by |, id:<ID>, #N, or auto:knob / auto:list / auto:toggle" }));
        param = paramOf(it, kind);
        const r = document.createElement("div");
        r.className = "resolved" + (!param && S.sheet ? " bad" : "");
        r.textContent = !S.sheet ? "Load the sheet to check the reference." :
          param ? `→ #${param.index} ${param.name} (${param.id}): "${param.text}"${param.steps ? `, ${param.steps} steps` : ""}` :
            PPB.isAuto(it[kind]) ? "No parameter left for it." : "No parameter matches.";
        box.append(r);
      }
      hintsFor(box, it, kind, param);
      if (kind === "slider") box.append(F.select("direction", {
        get: () => (PPB.isVertical(it) ? "vertical" : "horizontal"),
        set: (v) => { // the box turns with it: a width and height given swap (a fader's length stays its length)
          const was = PPB.isVertical(it) ? "vertical" : "horizontal";
          setKey(it, "direction", v, PPB.orderFor("item"));
          if (v !== was && isNum(it.width) && isNum(it.height)) { const w = it.width; it.width = it.height; it.height = w; }
        },
      }, [["horizontal", "horizontal: Bitwig's parameter row"], ["vertical", "vertical: an upright fader"]],
        { title: "Horizontal: Bitwig's own parameter row (name, slider, value). Vertical: the label, Bitwig's slider standing up (its height is its length) and the value text" }));
      // label
      if (rel.has("label")) box.append(labelField(it, kind));
      if (kind === "knob") {
        box.append(sizeField(it));
        box.append(fSelect(it, "knob_style", "knob style", "item", [[undefined, "not set (default)"]].concat(knobStyleList().map((s) => [s, s]))));
      }
      if (kind === "toggle" || kind === "page" || kind === "button") box.append(fText(it, "style", "style", "item", { list: buttonStyleList(), placeholder: "Bitwig's default", title: "One of the theme's button styles" }));
      if (kind === "meter") box.append(fSelect(it, "style", "style", "item", [[undefined, "default (bar)"], ["bar", "bar"], ["level", "level"]]));
      if (rel.has("font")) box.append(fText(it, "font", kind === "text" ? "font" : "label font", "item", { list: fontList(), placeholder: `layout's: ${layout().label_font || "Default"}` }));
      if (rel.has("color")) box.append(fText(it, "color", kind === "text" ? "colour" : "label colour", "item", { list: colourList(), colour: true, placeholder: `layout's: ${layout().label_color || "theme text"}` }));
      if (rel.has("value_font")) {
        box.append(fText(it, "value_font", "value font", "item", { list: fontList(), placeholder: `layout's: ${layout().value_font || "Default"}` }));
        box.append(fText(it, "value_color", "value colour", "item", { list: colourList(), colour: true, placeholder: `layout's: ${layout().value_color || "theme text"}` }));
      }
      if (rel.has("value_format")) formatEditor(box, it, param);
      if (kind === "number") {
        box.append(h3("Field"));
        box.append(fSelect(it, "look", "look", "item", [[undefined, "white (default)"], ["white", "white"], ["normal", "normal"], ["display", "display"]],
          { title: "Bitwig's value field styles: white (its panels' light field), normal, or display (inside a display)" }));
        box.append(fSelect(it, "bar", "value bar", "item", tri("true"), { title: "The value bar along the field" }));
        if (it.bar !== false) box.append(fSelect(it, "bar_edge", "bar edge", "item", [[undefined, "bottom (default)"], ["bottom", "bottom"], ["top", "top"], ["left", "left"]],
          { title: "The edge the value bar runs along: bottom or top, lying down; left: Bitwig's own upright bar (the text moves 4 units right to make room)" }));
        box.append(fSelect(it, "text_align", "text align", "item", [[undefined, "right (default)"], ["left", "left"], ["center", "center"], ["right", "right"]],
          { title: "Where the number stands in the field (align places the field itself)" }));
        box.append(help("Drag it to change the value, or double-click it to type one. Its size is free: the value font sets the text size."));
      }
      if (kind === "dropdown") {
        box.append(fText(it, "style", "style", "item", { list: dropdownStyleList(), placeholder: "Default", title: "One of the theme's dropdown styles (not the button styles); the shown value's font and colour come from it" }));
        choicesEditor(box, it, "choices", param);
      }
      if (kind === "options") {
        box.append(fSelect(it, "direction", "direction", "item", [[undefined, "vertical (default)"], ["vertical", "vertical"], ["horizontal", "horizontal"]],
          { title: "vertical: the buttons stacked; horizontal: side by side. Each button gets an equal share of the width or height" }));
        box.append(fText(it, "style", "style", "item", { list: (optionStyleList || (() => PPB.OPTION_STYLES))(), placeholder: "Default Button Group Chooser", title: "One of the theme's button group chooser styles (Bitwig's own mode buttons use them)" }));
        choicesEditor(box, it, "choices", param);
        box.append(help("Bitwig's own option buttons: one per option, the current one lit. Clicking one chooses it (one undo step)."));
      }
      if (kind === "button") {
        box.append(h3("Behaviour"));
        box.append(fSelect(it, "press", "press", "item", [[undefined, "flip (default)"], ["flip", "flip"], ["momentary", "momentary"]],
          { title: "flip: each press switches the parameter between 0 and 1; momentary: 1 while held, 0 when let go" }));
      }
      if (kind === "knob" || kind === "value") {
        box.append(h3("Behaviour"));
        const L = layout();
        box.append(fSelect(it, "refresh", "refresh", "item", [[undefined, `layout's (${L.refresh || "none"})`], ["none", "none"], ["settle", "settle"]],
          { title: "settle: the plug-in's text is asked again 150, 500 and 1000 ms after each change, for text that lags or drifts" }));
        if (kind === "knob") {
          const def = L.typing || (it.values ? "mapping" : "plugin");
          box.append(fSelect(it, "typing", "typing", "item", [[undefined, `default (${def})`], ["plugin", "plugin"], ["mapping", "mapping"], ["normalised", "normalised"]],
            { title: "plugin: the plug-in converts typed text; mapping: converted by values; normalised: a number 0 to 1" }));
          valuesEditor(box, it, param);
          snapEditor(box, it, param);
        }
      }
      if (kind === "number") {
        box.append(h3("Behaviour"));
        const def = layout().typing || (it.values ? "mapping" : "plugin");
        box.append(fSelect(it, "typing", "typing", "item", [[undefined, `default (${def})`], ["plugin", "plugin"], ["mapping", "mapping"], ["normalised", "normalised"]],
          { title: "plugin: the plug-in converts typed text; mapping: converted by values; normalised: a number 0 to 1" }));
        valuesEditor(box, it, param);
        snapEditor(box, it, param);
      }
      if (kind === "slider" && PPB.isVertical(it)) { box.append(h3("Behaviour")); snapEditor(box, it, param); }
      if (["knob", "dropdown", "options", "toggle", "value", "number", "slider", "button"].includes(kind)) alternativesEditor(box, it, kind);
      box.append(h3("Placement"));
      box.append(fNum(it, "width", "width", "item"));
      const noHeight = PPB.heightIgnored(it);
      const hf = fNum(it, "height", "height", "item", noHeight ? { title: noHeight, placeholder: "no effect here" } : {});
      if (noHeight && it.height === undefined) { hf.querySelector("input").disabled = true; hf.querySelector("label").classList.add("unused"); }
      box.append(hf);
      if (noHeight) box.append(help(noHeight.charAt(0).toUpperCase() + noHeight.slice(1) + "."));
      box.append(fText(it, "background", "background", "item", { list: colourList(), colour: true, placeholder: "none" }));
      box.append(fSelect(it, "align", "align", "item", [[undefined, "default (the column's)"], ["left", "left"], ["center", "center"], ["right", "right"]], { title: "In a column: this item only" }));
      box.append(fSelect(it, "valign", "valign", "item", [[undefined, "default (the row's)"], ["top", "top"], ["center", "center"], ["bottom", "bottom"]], { title: "In a row: this item only" }));
      alignSection(box, ed.sel);
      conditionsEditor(box, it, "item");
      otherKeys(box, it, PPB.KINDS.concat([...rel], ["x", "y"]), "item"); // x and y: where a placed item stands (its Placement)
    }

    /**
     * A button's action: the previous or next page (Bitwig's push button with its arrow) or a page (its toggle button,
     * lit while that page shows, with the page's name). An arrow button is given Bitwig's row height as its width
     * (so the preview is exact); a page's button is as wide as its name.
     */
    function pageActionField(box, it) {
      const L = layout(), names = usesPages() ? L.pages.map((pg, i) => (isObj(pg) && pg.name) || `Page ${i + 1}`) : ["the page"];
      const options = [["previous", "Previous page"], ["next", "Next page"]].concat(names.map((n, i) => [i + 1, `Go to page ${i + 1}: ${n}`]));
      const cur = PPB.pageAction(it.page);
      box.append(F.select("action", {
        get: () => (cur === null ? it.page : cur), // not valid (0: its page was deleted): listed as it is
        set: (v) => {
          const arrow = (x) => x === "previous" || x === "next";
          it.page = v;
          if (arrow(v) && !isNum(it.width)) it.width = ARROW_WIDTH;
          if (!arrow(v) && it.width === ARROW_WIDTH) delete it.width;
        },
      }, options, { title: "What the button does in Bitwig" }));
      box.append(help(usesPages() ? "Previous and Next do nothing on the first and last page. A page's button stays lit while that page shows. With page buttons (in the layout or in the toolbar), Bitwig leaves the page choice off the title line." : "One page: Previous and Next do nothing until the layout has more pages (Add Page in Pages)."));
    }

    function changeKind(it, from, to) {
      let v = it[from];
      // an envelope's reference is its attack's; another kind's reference becomes the attack
      if (from === "envelope") { const a = PPB.envelopeSegments(it).find((s) => s.key === "attack"); v = a ? a.ref : ""; }
      if (to === "envelope") v = { attack: typeof v === "string" ? v : "" };
      const keys = Object.keys(it);
      const entries = keys.map((k) => (k === from ? [to, to === "meter" ? "output" : to === "text" && typeof v !== "string" ? "TEXT" : v] : [k, it[k]]));
      for (const k of keys) delete it[k];
      for (const [k, val] of entries) it[k] = val;
      // keys only one kind takes (refused on others): a number's field look, a slider's direction
      if (to !== "number") for (const k of ["look", "bar", "bar_edge", "text_align"]) delete it[k];
      if (to !== from) delete it.direction; // a slider's and an option list's direction mean different things
      if (to === "slider" && from !== "slider") setKey(it, "direction", "vertical", PPB.orderFor("item")); // offered as the fader: upright
    }

    /** Keys present that have no effect here: listed, with a way to remove them. */
    function otherKeys(box, o, known, level) {
      const extra = Object.keys(o).filter((k) => !known.includes(k) && k !== "section"); // a pin to a section: the Section part
      if (!extra.length) return;
      box.append(h3("Other keys"));
      for (const k of extra) {
        const b = document.createElement("button");
        b.className = "small";
        b.textContent = "Remove";
        const code = document.createElement("code");
        code.textContent = JSON.stringify(o[k]).slice(0, 60);
        const f = field(k, [code, b], "No effect here (see the problems list)", true);
        f.classList.add("other-keys");
        b.addEventListener("click", () => edit(() => delete o[k], ed.sel));
        box.append(f);
      }
    }

    function labelField(it, kind) {
      const l = it.label;
      const mode = l === undefined ? "param" : l === false ? "none" : isObj(l) ? "icon" : "text";
      const s = document.createElement("select");
      s.append(new Option(kind === "page" ? "default (arrow or page name)" : "parameter name", "param"), new Option("text", "text"), new Option("no label", "none"), new Option("Bitwig icon", "icon"));
      s.value = mode;
      s.addEventListener("change", () => edit(() => {
        const p = paramOf(it, kind);
        const v = s.value === "param" ? undefined : s.value === "none" ? false : s.value === "icon" ? { icon: "icons/device/stereo.svg", text: p ? p.name : "" } : (p ? p.name : String(it[kind] || "").split("|")[0]);
        setVal(it, "label", v, "item");
      }, ed.sel));
      const wrap = document.createElement("div");
      wrap.append(field("label", s, "Text that replaces the parameter's name, no label, or one of Bitwig's own icons (referenced by path, never copied)"));
      if (mode === "text") wrap.append(fText(it, "label", "text", "item"));
      if (mode === "icon") {
        const sub = document.createElement("div");
        sub.className = "sub";
        sub.append(fText(l, "icon", "icon path", null, { placeholder: "icons/device/stereo.svg", title: "A path in Bitwig's resources" }));
        sub.append(fText(l, "text", "tooltip", null));
        sub.append(fNum(l, "size", "size", null, { placeholder: "17" }));
        wrap.append(sub);
      }
      return wrap;
    }

    /** A knob's size in units: an exact size, or a theme size's (small when left out or unknown). */
    const knobPx = (v) => (isNum(v) ? v : ((PT.geometry(String(v || "small").trim().toLowerCase(), 0) || {}).w || KNOB_SIZE));
    /**
     * Before a knob's size changes to `to`: its width grows with the knob, keeping the room around it, so the box
     * never ends up narrower than what Bitwig draws (it cuts an item at its box). Never shrinks. A knob cell's height
     * is its label, the knob and its value (Panels.cell(): a height has no effect there), so only the width grows.
     */
    function growFor(it, to) {
      const from = knobPx(it.size), grow = knobPx(to) - from;
      if (!(grow > 0)) return;
      if (isNum(it.width)) it.width = Math.round(Math.max(it.width + grow, knobPx(to)));
    }

    function sizeField(it) {
      const id = F.id();
      const s = document.createElement("select");
      s.append(new Option("default (small)", ""));
      for (const k of PPB.KNOB_SIZES) s.append(new Option(k, k));
      s.append(new Option("exact (knob cell)", "#"));
      const cur = it.size;
      s.value = cur === undefined ? "" : isNum(cur) ? "#" : PPB.KNOB_SIZES.includes(String(cur).toLowerCase()) ? String(cur).toLowerCase() : "";
      const parts = [s];
      if (isNum(cur)) {
        const n = input("number", cur);
        n.addEventListener("input", () => { const v = Number(n.value); if (n.value !== "" && isFinite(v)) fieldEdit(id, () => { growFor(it, v); it.size = v; }); });
        parts.push(n);
      }
      s.addEventListener("change", () => edit(() => {
        const v = s.value === "" ? undefined : s.value === "#" ? 34 : s.value;
        growFor(it, v);
        setVal(it, "size", v, "item");
      }, ed.sel));
      return field("size", parts, "A theme size, or a number: a knob cell of that exact size (label, knob, value text)");
    }

    /**
     * A curve picker (Values, and a value format's range): linear (left out), linear, log, exp, or pow with its
     * exponent. With `points` ({to, from}), points too: picking them turns the curve into points, and a curve picked
     * while points are set turns them back.
     */
    function curveField(o, level, points, title) {
      const id = F.id(), c = o.curve, pts = !!points && has(o, "points");
      const cs = document.createElement("select");
      for (const [val, t] of [["", "linear (default)"], ["linear", "linear"], ["log", "log"], ["exp", "exp (same as log)"], ["pow", "pow"]].concat(points ? [["points", "points"]] : [])) cs.append(new Option(t, val));
      cs.value = pts ? "points" : c === undefined ? "" : isObj(c) ? "pow" : String(c).toLowerCase();
      const parts = [cs];
      if (!pts && isObj(c)) {
        const k = input("number", c.pow);
        k.step = "any";
        k.title = "exponent";
        k.addEventListener("input", () => { const n = Number(k.value); if (k.value !== "" && isFinite(n)) fieldEdit(id, () => { c.pow = n; }); });
        parts.push(k);
      }
      cs.addEventListener("change", () => edit(() => {
        if (cs.value === "points") return points.to();
        if (pts) points.from();
        setVal(o, "curve", cs.value === "" ? undefined : cs.value === "pow" ? { pow: 2 } : cs.value, level);
      }, ed.sel));
      return field("curve", parts, title);
    }

    /** Points [[display, normalised 0..1], ...] (Values, and a value format's range): each pair, × to remove, + Point. */
    function pointsEditor(sub, o) {
      const pts = Array.isArray(o.points) ? o.points : [];
      const pairs = document.createElement("div");
      pairs.className = "pairs";
      const id = F.id();
      pts.forEach((p, i) => {
        const d = input("number", Array.isArray(p) ? p[0] : ""), n = input("number", Array.isArray(p) ? p[1] : "");
        d.step = "any"; n.step = "0.01"; d.title = "display value"; n.title = "normalised 0..1";
        const x = document.createElement("button"); x.textContent = "×";
        const upd = () => { const a = Number(d.value), b = Number(n.value); if (d.value !== "" && n.value !== "" && isFinite(a) && isFinite(b)) fieldEdit(id + i, () => { pts[i] = [a, b]; }); };
        d.addEventListener("input", upd); n.addEventListener("input", upd);
        x.addEventListener("click", () => edit(() => pts.splice(i, 1), ed.sel));
        const r = document.createElement("div"); r.className = "pair"; r.append(d, n, x); pairs.append(r);
      });
      sub.append(help("Pairs of [display value, normalised 0..1], interpolated between them."));
      sub.append(pairs);
      const add = document.createElement("button"); add.className = "small"; add.textContent = "+ Point";
      add.addEventListener("click", () => edit(() => pts.push([0, 0.5]), ed.sel));
      sub.append(add);
    }

    /**
     * Value text (display only): the plug-in's text; the plug-in's text with a prefix and suffix ("text": "plugin");
     * percent; a range (with a curve, or points) with its decimals and unit; or a map. The parameter's detected range
     * (the sheet's ends and the curve that fits its current text) is one click.
     */
    function formatEditor(box, it, param) {
      const vf = it.value_format;
      const mode = vf === undefined || vf === "plugin" ? "plugin" : vf === "percent" ? "percent" : isObj(vf) && has(vf, "text") ? "affix" : isObj(vf) && has(vf, "map") ? "map" : "range";
      const h = param ? PPB.paramHints(param) : {};
      const F_KEYS = PPB.FORMAT_KEYS;
      const s = document.createElement("select");
      s.append(new Option("the plug-in's text", "plugin"), new Option("the plug-in's text + prefix/suffix", "affix"), new Option("percent", "percent"), new Option("range", "range"), new Option("map", "map"));
      s.value = mode;
      s.addEventListener("change", () => edit(() => setVal(it, "value_format",
        s.value === "plugin" ? undefined : s.value === "affix" ? { text: "plugin" } : s.value === "percent" ? "percent" : s.value === "range" ? { range: [0, 100], decimals: 0, unit: "" } : { map: [[0, "Min"], [1, "Max"]] }, "item"), ed.sel));
      box.append(h3("Value text"));
      box.append(field("value format", s, "Display only: the plug-in keeps its own values"));
      if (mode === "affix") {
        const sub = document.createElement("div");
        sub.className = "sub";
        sub.append(fText(vf, "prefix", "prefix", "format", { placeholder: "none", title: "Before the plug-in's text, exactly as written (spaces count)" }));
        sub.append(fText(vf, "suffix", "suffix", "format", { placeholder: "none, e.g. \" Hz\"", title: "After the plug-in's text, exactly as written: start it with a space for \"29 Hz\"" }));
        const unit = h.values && h.values.unit;
        if (unit && vf.suffix === undefined) sub.append(field("", smallButton(`Use the sheet's unit: " ${unit}"`, "The unit the plug-in shows at its ends, as the suffix", () => edit(() => setVal(vf, "suffix", " " + unit, "format"), ed.sel))));
        if (param) sub.append(help(`Shows "${String(vf.prefix === undefined ? "" : vf.prefix)}${param.text}${String(vf.suffix === undefined ? "" : vf.suffix)}" for the plug-in's "${param.text}".`));
        box.append(sub);
      }
      if (mode === "range") {
        const sub = document.createElement("div");
        sub.className = "sub";
        if (h.values) {
          const v = h.values, word = `${v.min}…${v.max}${v.unit ? " " + v.unit : ""}${h.curve ? " · " + h.curve : ""}`;
          sub.append(field("", smallButton(`Use the detected range: ${word}`, "The ends the plug-in reports, and the curve that fits its current text", () => edit(() => {
            delete vf.points;
            setKey(vf, "range", [v.min, v.max], F_KEYS);
            setVal(vf, "curve", h.curve && h.curve !== "linear" ? h.curve : undefined, "format");
            if (v.unit) setVal(vf, "unit", v.unit, "format");
          }, ed.sel))));
        }
        const points = { // a curve made points from its ends, and points made a curve from theirs
          to: () => { const r = Array.isArray(vf.range) ? vf.range : [0, 1]; delete vf.range; delete vf.curve; setKey(vf, "points", [[r[0], 0], [r[1], 1]], F_KEYS); },
          from: () => {
            const pts = (Array.isArray(vf.points) ? vf.points : []).filter((e) => Array.isArray(e) && isNum(e[0]) && isNum(e[1])).sort((a, b) => a[1] - b[1]);
            delete vf.points;
            setKey(vf, "range", pts.length >= 2 ? [pts[0][0], pts[pts.length - 1][0]] : [0, 1], F_KEYS);
          },
        };
        if (!has(vf, "points")) {
          const id = F.id();
          const lo = input("number", Array.isArray(vf.range) ? vf.range[0] : 0), hi = input("number", Array.isArray(vf.range) ? vf.range[1] : 1);
          const upd = () => { const a = Number(lo.value), b = Number(hi.value); if (isFinite(a) && isFinite(b) && lo.value !== "" && hi.value !== "") fieldEdit(id, () => setKey(vf, "range", [a, b], F_KEYS)); };
          lo.addEventListener("input", upd);
          hi.addEventListener("input", upd);
          sub.append(field("range", [lo, hi], "The value mapped from 0..1 to this range"));
        }
        sub.append(curveField(vf, "format", points, "log/exp: low × (high/low)^n (both above 0); pow: low + (high − low) × n^k; points: pairs of [display, normalised]"));
        if (has(vf, "points")) pointsEditor(sub, vf);
        sub.append(fNum(vf, "decimals", "decimals", "format", { placeholder: "0" }));
        sub.append(fText(vf, "unit", "unit", "format"));
        box.append(sub);
      }
      if (mode === "map") {
        const sub = document.createElement("div");
        sub.className = "sub";
        choicesEditor(sub, vf, "map", null, true);
        box.append(sub);
      }
    }

    /**
     * A control's Alternatives: rules that bind it to another parameter while a condition parameter is one of its
     * options (the choices of a dropdown on it, as for mode colours, or its step names) or in a value range. The first
     * rule that matches wins; none: the control's own parameter (its default).
     */
    function alternativesEditor(box, it, kind) {
      box.append(h3("Alternatives"));
      const list = Array.isArray(it.alternatives) ? it.alternatives : [];
      box.append(help(list.length
        ? "The first rule that matches binds this control to its parameter instead; when none matches, it uses its own (above). The preview shows its own. The control's format, values, typing and choices apply to its own parameter only: a rule has its own (in the rule), and without them the control shows the plug-in's text and uses its typing."
        : "Bind this control to another parameter while a condition holds, e.g. Delay_Ms while DelaySync is Msec, DelayNote while it is Note, Dotted or Triplet."));
      if (list.length && (it.label === undefined || it.label === null)) box.append(help("No label: the control shows the name of whichever parameter is bound. Give it a label (above) to keep one name."));
      const names = params().map((p) => p.name);
      const refOptions = (v) => [["", "choose…"]].concat(v && !names.includes(v) ? [[v, v]] : [], names.map((n) => [n, n]));
      const sel = (opts, value, on, title) => {
        const x = document.createElement("select");
        for (const [v, t] of opts) x.append(new Option(t, v));
        x.value = value === undefined || value === null ? "" : String(value);
        if (title) x.title = title;
        x.addEventListener("change", () => on(x.value));
        return x;
      };
      /** Keeps each rule's keys in the saved order (when: param, values or range; then bind), whatever was set last. */
      const order = (o, keys) => { if (isObj(o)) for (const k of keys) if (has(o, k)) { const x = o[k]; delete o[k]; o[k] = x; } };
      const tidy = (r) => { if (!isObj(r)) return; if (!isObj(r.when)) r.when = {}; order(r.when, ["param", "values", "range"]); order(r, ["when", "bind"]); };
      const change = (fn) => edit(() => { fn(); it.alternatives.forEach(tidy); if (!it.alternatives.length) delete it.alternatives; }, ed.sel);
      list.forEach((r, i) => {
        if (!isObj(r)) return;
        const w = isObj(r.when) ? r.when : {};
        const W = () => { if (!isObj(r.when)) r.when = {}; return r.when; };
        const sub = document.createElement("div");
        sub.className = "sub";
        const head = document.createElement("div");
        head.className = "node-tools";
        head.append(Object.assign(document.createElement("span"), { className: "muted", textContent: `Rule ${i + 1}` }));
        if (i > 0) head.append(smallButton("↑", "Check this rule earlier (the first that matches wins)", () => change(() => { const [x] = it.alternatives.splice(i, 1); it.alternatives.splice(i - 1, 0, x); })));
        head.append(smallButton("×", "Remove this rule", () => change(() => it.alternatives.splice(i, 1))));
        sub.append(head);
        sub.append(field("when", sel(refOptions(w.param), w.param, (v) => change(() => { if (v) W().param = v; else delete W().param; })), "The parameter whose value decides"));
        const mode = has(w, "range") ? "range" : "values";
        sub.append(field("", sel([["values", "is one of"], ["range", "is between"]], mode, (v) => change(() => {
          const ww = W();
          if (v === "range") { delete ww.values; ww.range = [0, 1]; } else { delete ww.range; ww.values = []; }
        }))));
        if (mode === "values") {
          const opts = w.param ? PPB.optionsOf(layout(), params(), w.param) : [];
          const chosen = Array.isArray(w.values) ? w.values.map((n) => String(n)) : [];
          const lower = new Set(chosen.map((n) => n.trim().toLowerCase()));
          const all = opts.map((o) => o.name).concat(chosen.filter((n) => !opts.some((o) => o.name.trim().toLowerCase() === n.trim().toLowerCase())));
          if (!w.param) sub.append(help("Choose the parameter first."));
          else if (!opts.length) sub.append(help(`${w.param} has no named options. Add a dropdown on ${w.param} with choices (its names and values, as for Mode), or use "is between".`));
          if (all.length) sub.append(F.field("", F.checks(all.map((n) => ({ text: n, on: lower.has(n.trim().toLowerCase()),
            title: opts.some((o) => o.name === n) ? `At ${fmt(opts.find((o) => o.name === n).value)}` : "Not an option of it now: it never matches",
            set: (on) => change(() => {
              const ww = W();
              const cur = Array.isArray(ww.values) ? ww.values.filter((x) => String(x).trim().toLowerCase() !== n.trim().toLowerCase()) : [];
              if (on) cur.push(n);
              ww.values = all.filter((x) => cur.some((c) => String(c).trim().toLowerCase() === x.trim().toLowerCase())); // in the options' order
            }) })), "one-col")));
        } else {
          const g = Array.isArray(w.range) ? w.range : [0, 1];
          const num = (j, t) => {
            const x = input("number", isNum(g[j]) ? g[j] : "", "");
            x.step = "any"; x.min = "0"; x.max = "1"; x.style.width = "70px"; x.title = t;
            x.addEventListener("change", () => { const v = Number(x.value); if (x.value !== "" && isFinite(v)) change(() => { const ww = W(); const rr = Array.isArray(ww.range) ? ww.range.slice() : [0, 1]; rr[j] = v; ww.range = rr; }); });
            return x;
          };
          const sp = document.createElement("span");
          sp.append(num(0, "From (normalised, included)"), Object.assign(document.createElement("span"), { className: "muted", textContent: " to " }), num(1, "To (normalised, included)"));
          sub.append(field("", sp));
        }
        sub.append(field("bind", sel(refOptions(r.bind), r.bind, (v) => change(() => { if (v) r.bind = v; else delete r.bind; })), "The parameter this control is bound to while the rule matches"));
        ruleOwn(sub, r, kind);
        box.append(sub);
      });
      box.append(smallButton("+ Add rule", "A rule: when a parameter is one of its options (or in a range), bind another parameter", () => edit(() => {
        setKey(it, "alternatives", list.concat([{ when: { values: [] } }]), PPB.orderFor("item"));
      }, ed.sel)));
    }

    /**
     * Visible if and Enabled if, as Designer: Grid has them: conditions on the plug-in's parameters (a switch is On or
     * Off, named options by name, a number compared), all or any of which must hold. `level`: "item" or "column".
     */
    function conditionsEditor(box, it, level) {
      if (!ctx.conditions) return;
      const s = F.section("Conditions");
      conditionField(s, it, level, "visible_if", "Visible if", "Shown only while this is true; its space stays either way");
      conditionField(s, it, level, "enabled_if", "Enabled if", "Always shown; greyed out (dimmed, and it can't be used) while this is false");
      box.append(s);
    }

    function conditionField(s, it, level, k, label, title) {
      const L = layout(), now = ctx.conditions(), rule = it[k] === undefined ? { any: false, list: [] } : PPB.ruleOf(it[k]);
      const head = el("div", "cond-head");
      head.title = title;
      head.append(el("span", "cond-label", label));
      s.append(head);
      const clear = () => edit(() => { delete it[k]; }, ed.sel);
      if (!rule) {
        s.append(help("The designer can't read this rule, and Bitwig leaves it out. Fix it in the JSON tab, or remove it."), field("", smallButton("Remove", "Remove this rule", clear)));
        return;
      }
      const write = (any, list) => { if (list.length) setKey(it, k, { [any ? "any" : "all"]: list }, PPB.orderFor(level)); else delete it[k]; };
      // each change starts from the rule as it is now: a typed number changes it without drawing these fields again
      const cur = () => PPB.ruleOf(it[k]) || rule, valueNow = (i) => (PPB.conditionOf(cur().list[i]) || {}).value;
      let note = null; // what it reads now: kept true while a number is typed
      const put = (i, c) => { write(cur().any, cur().list.map((x, j) => (j === i ? c : x))); if (note) note.textContent = conditionNow(it, k, now) || ""; };
      // the parameters, by name; one that shares its name with another, by its ID
      const list = params(), names = list.map((p) => String(p.name).trim().toLowerCase());
      const refOf = (p, i) => (names.indexOf(names[i]) === names.lastIndexOf(names[i]) && PPB.resolveRef(p.name, list) === p ? p.name : "id:" + p.id);
      const offered = list.map((p, i) => ({ value: refOf(p, i), text: p.name, hint: "#" + p.index }));
      const kindFor = (ref) => PPB.conditionKind(L, list, ref);
      const fresh = (ref) => {
        const kind = kindFor(ref), opts = kind === "enum" ? PPB.optionsOf(L, list, ref) : [], p = PPB.resolveRef(ref, now);
        return kind === "bool" ? { param: ref, on: true } : kind === "enum" ? { param: ref, is: ((p && PPB.optionAt(p, opts)) || opts[0]).name } : { param: ref, is_not: 0 };
      };
      if (!rule.list.length) s.append(el("p", "muted cond-none", k === "enabled_if" ? "Always enabled." : "Always shown."));
      if (rule.list.length > 1) s.append(F.select("When", { get: () => (rule.any ? "any" : "all"), set: (v) => write(v === "any", cur().list) },
        [["all", "all of these hold"], ["any", "any of these holds"]], { title: "All: every condition must hold. Any: one is enough" }));
      rule.list.forEach((c, i) => {
        const row = el("div", "cond-row"), t = PPB.conditionOf(c), ref = isObj(c) && typeof c.param === "string" ? c.param : undefined;
        const found = ref === undefined ? null : PPB.resolveRef(ref, list), at = list.indexOf(found);
        const value = offered.some((o) => o.value === ref) ? ref : at >= 0 ? offered[at].value : ref; // written another way: shown as the parameter it is
        const refs = value !== undefined && !offered.some((o) => o.value === value) ? [{ value, text: value + (list.length ? " (not in the plug-in)" : "") }].concat(offered) : offered;
        row.append(F.pick("Parameter", { get: () => value, set: (v) => put(i, fresh(v)) }, refs, {}));
        if (t) {
          const kind = t.op === "on" ? "bool" : typeof t.value === "string" ? "enum" : "number";
          const op = kind === "bool" ? (t.value ? "on" : "off") : t.op;
          const ops = PPB.COND_OPS[kind];
          row.append(F.select("", { get: () => op, set: (v) => {
            if (kind === "bool") return put(i, { param: c.param, on: v === "on" });
            const was = valueNow(i), one = Array.isArray(was) ? was[0] : was;
            put(i, { param: c.param, [v]: v === "between" ? [one, 1] : one });
          } }, ops, {}));
          if (kind === "enum") {
            const opts = PPB.optionsOf(L, list, c.param).map((o) => o.name), own = opts.find((n) => n.trim().toLowerCase() === t.value.trim().toLowerCase());
            row.append(F.pick("Value", { get: () => own || t.value, set: (v) => put(i, { param: c.param, [t.op]: v }) },
              (own ? [] : [{ value: t.value, text: t.value + (opts.length ? " (not an option)" : "") }]).concat(opts.map((n) => ({ value: n, text: n }))), {}));
          }
          if (kind === "number") {
            const scale = PPB.conditionScale(L, list, c.param), unit = scale ? (scale.unit ? ` (${scale.unit})` : "") : " (0 to 1)";
            const tip = scale ? `Its value, ${fmt(scale.min)} to ${fmt(scale.max)}${scale.unit ? " " + scale.unit : ""}` : "The normalised value: 0 is the parameter's lowest value, 1 its highest. Give a control on it a values mapping to write it as the plug-in shows it";
            const num = (text, j) => F.number(text + unit, {
              get: () => { const n = j < 0 ? valueNow(i) : valueNow(i)[j]; return scale ? scale.show(n) : n; },
              set: (v) => {
                if (!isNum(v)) return;
                const n = scale ? scale.read(v) : PPB.round(Math.max(0, Math.min(1, v)), 7);
                put(i, { param: c.param, [t.op]: j < 0 ? n : valueNow(i).map((x, m) => (m === j ? n : x)) });
              },
            }, { title: tip, step: "any", optional: false });
            if (t.op === "between") row.append(num("From", 0), num("To", 1)); else row.append(num("Value", -1));
          }
        } else row.append(help("The comparison can't be read: choose the parameter again, or fix it in the JSON tab."));
        row.append(smallButton("×", "Remove this condition", () => edit(() => write(cur().any, cur().list.filter((_, j) => j !== i)), ed.sel)));
        s.append(row);
      });
      if (offered.length) s.append(field("", smallButton("+ Condition", k === "enabled_if" ? "Greyed out (dimmed, and it can't be used) unless this holds" : "Hidden unless this holds", () => edit(() => {
        const last = rule.list.length ? rule.list[rule.list.length - 1].param : undefined;
        const first = offered.find((o) => o.value === last) || offered.find((o) => kindFor(o.value) !== "number") || offered[0];
        write(cur().any, cur().list.concat([fresh(first.value)]));
      }, ed.sel))));
      else s.append(help("Nothing to test yet: the plug-in's parameters aren't loaded. Open the shell with Edit Shell in Bitwig, or load the plug-in's sheet."));
      const said = conditionNow(it, k, now);
      if (said) s.append(note = help(said));
    }

    /** Under a rule: what it reads now (the preview's values), and what that does. */
    function conditionNow(it, k, now) {
      const rule = PPB.ruleOf(it[k]), L = layout();
      if (!rule || !rule.list.length || !now.length) return null;
      const reads = [...new Set(rule.list.map((c) => (isObj(c) && typeof c.param === "string" ? c.param.trim() : "")).filter(Boolean))], said = [], missing = [];
      for (const ref of reads) {
        const p = PPB.resolveRef(ref, now);
        if (!p) { missing.push(ref); continue; }
        const kind = PPB.conditionKind(L, now, ref), opt = kind === "enum" ? PPB.optionAt(p, PPB.optionsOf(L, now, ref)) : null;
        said.push(`${p.name} (now ${kind === "bool" && isNum(p.value) ? (p.value >= 0.5 ? "On" : "Off") : opt ? opt.name : p.text || fmt(p.value)})`);
      }
      const off = k === "enabled_if" ? "greyed out: Bitwig dims it, and it can't be used" : "hidden", as = k === "enabled_if" ? "enabled" : "shown";
      if (missing.length) return `${missing.join(", ")}: the plug-in has no such parameter, so Bitwig leaves this rule out and it is always ${as}.`;
      const holds = PPB.ruleHolds(L, now, it[k]);
      return (said.length ? `Reads ${said.join(", ")}. ` : "") + (holds === null ? `Bitwig can't read all of this rule, so it leaves it out and it is always ${as}.` : holds ? "True now, so it's shown as usual." : `False now, so it's ${off}.`);
    }

    /**
     * A rule's own typed-value settings, used while it is active: the same editors as the control's, by its kind (a knob:
     * typing and values; a dropdown: choices), for the rule's bound parameter. Nothing comes from the control.
     */
    function ruleOwn(sub, r, kind) {
      const p = r.bind ? PPB.resolveRef(r.bind, params()) : null;
      if (kind === "knob") {
        const def = r.values ? "mapping" : "plugin";
        sub.append(fSelect(r, "typing", "typing", "item", [[undefined, `default (${def})`], ["plugin", "plugin"], ["mapping", "mapping"], ["normalised", "normalised"]],
          { title: "While this rule is active. plugin: the plug-in converts typed text; mapping: converted by the rule's values; normalised: a number 0 to 1" }));
        valuesEditor(sub, r, p, "Values while this rule is active");
        choicesEditor(sub, r, "choices", p, false, "Names to type", "Typed names, tried first (any case; 1/8T, 1/8. and 1/8 all match 1/8): each sets its value. Then typing above.");
      } else if (kind === "dropdown" || kind === "options") choicesEditor(sub, r, "choices", p);
    }

    /**
     * A list of [name, value] pairs (dropdown choices) or [value, name] (a value_format map): the
     * pair order already in the file is kept.
     */
    function choicesEditor(box, obj, k, param, isMap, title, note) {
      const list = obj[k];
      if (!isMap) {
        box.append(h3(title || "Choices"));
        box.append(help(note || (param && param.steps > 0 && !list ? `Without choices the dropdown shows the parameter's ${param.steps} steps.` :
          param && param.steps === 0 && !list ? "A continuous parameter needs choices: each picks a normalised value." : "Presets: picking one sets the value (normalised 0..1).")));
      }
      const pairs = document.createElement("div");
      pairs.className = "pairs";
      const nameFirst = (e) => !Array.isArray(e) || typeof e[0] === "string" || (!isMap && typeof e[1] !== "string");
      const id = F.id();
      (Array.isArray(list) ? list : []).forEach((e, i) => {
        const nf = nameFirst(e);
        const name = input("text", Array.isArray(e) ? (nf ? e[0] : e[1]) : "");
        const val = input("number", Array.isArray(e) ? (nf ? e[1] : e[0]) : "");
        val.step = "0.01";
        const x = document.createElement("button");
        x.textContent = "×";
        x.title = "Remove";
        const upd = () => {
          const v = Number(val.value);
          if (val.value === "" || !isFinite(v)) return;
          fieldEdit(id + "-" + i, () => { list[i] = nf ? [name.value, v] : [v, name.value]; });
        };
        name.addEventListener("input", upd);
        val.addEventListener("input", upd);
        x.addEventListener("click", () => edit(() => { list.splice(i, 1); if (!list.length) delete obj[k]; }, ed.sel));
        const r = document.createElement("div");
        r.className = "pair";
        r.append(name, val, x);
        pairs.append(r);
      });
      box.append(pairs);
      const tools = document.createElement("div");
      tools.className = "pair-tools";
      const b = (t, fn, title) => { const x = document.createElement("button"); x.className = "small"; x.textContent = t; if (title) x.title = title; x.addEventListener("click", fn); tools.append(x); };
      b("+ Add", () => edit(() => {
        const cur = Array.isArray(obj[k]) ? obj[k] : [];
        const order = isMap ? ["map"] : PPB.ITEM_KEYS;
        const nf = cur.length ? nameFirst(cur[0]) : !isMap;
        cur.push(nf ? ["", 1] : [1, ""]);
        setKey(obj, k, cur, order);
      }, ed.sel));
      if (!isMap) {
        const n = input("number", "", "N");
        n.style.width = "46px";
        n.min = "2";
        n.title = "How many choices";
        // between: the first and the last choice's values (0 and 1 when left empty), both included
        const from = input("number", "", "0"), to = input("number", "", "1");
        for (const [e, t] of [[from, "The first choice's value (normalised, 0 when empty)"], [to, "The last choice's value (normalised, 1 when empty)"]]) {
          e.style.width = "58px"; e.step = "any"; e.min = "0"; e.max = "1"; e.title = t;
        }
        b("Evenly spaced", () => {
          const c = Math.round(Number(n.value));
          if (!(c >= 2 && c <= 512)) return toast("Enter how many choices (2 or more)");
          const lo = from.value === "" ? 0 : Number(from.value), hi = to.value === "" ? 1 : Number(to.value);
          if (!(isFinite(lo) && isFinite(hi) && lo >= 0 && hi <= 1 && lo !== hi)) return toast("Between: two different values from 0 to 1");
          edit(() => setVal(obj, k, Array.from({ length: c }, (_, i) => [String(i + 1), PPB.round(lo + (i * (hi - lo)) / (c - 1))]), "item"), ed.sel);
        }, "N choices evenly spaced between the two values, both included (0 and 1 when left empty)");
        tools.append(n);
        tools.append(Object.assign(document.createElement("span"), { className: "muted", textContent: "between" }), from, to);
        if (param && (param.step_names || []).length) b("From step names", () => edit(() => setVal(obj, k, param.step_names.map((s, i) => [s, PPB.round(i / Math.max(1, param.step_names.length - 1))]), "item"), ed.sel));
        const h = param && PPB.paramHints(param);
        if (h && h.integers) b(`Whole numbers ${h.integers.from}–${h.integers.to}`, () => edit(() => setVal(obj, k, PPB.integerChoices(h.integers.from, h.integers.to), "item"), ed.sel));
        if (param && param.steps === 0 && !h.integers && !h.unreliable && param.min_text !== null && param.max_text !== param.min_text)
          b("Ends from the sheet", () => edit(() => setVal(obj, k, [[param.min_text, 0], [param.max_text, 1]], "item"), ed.sel), "Two choices with the plug-in's texts at 0 and 1");
      }
      if (Array.isArray(list) && list.length) b("Sort by value", () => edit(() => list.sort((a, c) => (nameFirst(a) ? a[1] : a[0]) - (nameFirst(c) ? c[1] : c[0])), ed.sel));
      box.append(tools);
    }

    /**
     * Snap: where a drag on the knob lands (off by default). Bitwig's knob does the snapping; the parameter stays
     * continuous underneath, so modulation and drawn automation move smoothly. A parameter the plug-in already steps
     * snaps on its own: said, and the option is offered only to take a snap off.
     */
    const SNAP_WAS = new WeakMap();
    function snapEditor(box, it, param) {
      const mode = PPB.snapMode(it), native = param && param.steps > 0;
      box.append(h3("Snap"));
      if (native) box.append(help(`Stepped by the plug-in (${param.steps} steps): the knob already snaps to them.`));
      if (native && !mode) return;
      if (!SNAP_WAS.has(it)) SNAP_WAS.set(it, { steps: 11, step: { step: 1 } });
      const was = SNAP_WAS.get(it); // what each mode was, for going back to it
      box.append(F.select("snap", {
        get: () => mode,
        set: (m) => {
          if (m === mode) return;
          if (mode === "steps" || mode === "step") was[mode] = it.snap;
          setVal(it, "snap", m === "steps" ? was.steps : m === "step" ? Object.assign({}, was.step) : m === "choices" ? "choices" : undefined, "item");
          if (m !== "choices" && mode === "choices") delete it.choices;
        },
      }, [[null, "off (smooth)"], ["steps", "even steps"], ["step", "a step in values units"], ["choices", "the choices"]],
      { title: "Where a drag lands. The parameter stays continuous: modulation and drawn automation aren't snapped" }));
      if (mode === "steps") box.append(F.number("steps", { get: () => it.snap, set: (v) => setVal(it, "snap", isNum(v) ? Math.round(v) : was.steps, "item") },
        { title: "Positions from the knob's start to its end, both included (11 = tenths)" }));
      if (mode === "step") box.append(F.number("step", { get: () => it.snap.step, set: (v) => { if (isNum(v) && v > 0) it.snap.step = v; } },
        { title: "The step in the knob's values units (Values above), through their curve" }));
      if (mode === "choices") choicesEditor(box, it, "choices", param, false, "Choices", "The knob lands only on these (normalised 0..1); their names aren't shown.");
    }

    function valuesEditor(box, it, param, title) {
      const v = it.values;
      const pending = S.pending.get(it);
      box.append(h3(title || "Values (typed entry)"));
      if (pending && !v) {
        const d = document.createElement("div");
        d.className = "hint pending";
        const pv = pending.values;
        d.innerHTML = "<p></p><div class=actions></div>";
        d.querySelector("p").textContent = `Prefilled from the sheet, not in the layout until you confirm: min ${pv.min}, max ${pv.max}${pv.unit ? ", unit " + pv.unit : ""}${pv.curve ? ", curve " + pv.curve : ""}.`;
        const a = d.querySelector(".actions");
        const ok = document.createElement("button"); ok.className = "small primary"; ok.textContent = "Confirm";
        ok.addEventListener("click", () => edit(() => { setVal(it, "values", Object.assign({}, pv), "item"); S.pending.delete(it); }, ed.sel));
        const no = document.createElement("button"); no.className = "small"; no.textContent = "Dismiss";
        no.addEventListener("click", () => { S.pending.delete(it); renderInspector(); });
        a.append(ok, no);
        box.append(d);
      }
      const mode = v === undefined ? "none" : isObj(v) && has(v, "points") ? "points" : "range";
      const s = document.createElement("select");
      s.append(new Option("none", "none"), new Option("min / max", "range"), new Option("points", "points"));
      s.value = mode;
      s.addEventListener("change", () => edit(() => {
        const h = param ? PPB.paramHints(param) : {};
        setVal(it, "values", s.value === "none" ? undefined : s.value === "range" ? Object.assign({ min: 0, max: 100 }, h.values || {}) :
          { points: [[isObj(v) && isNum(v.min) ? v.min : 0, 0], [isObj(v) && isNum(v.max) ? v.max : 100, 1]] }, "item");
        S.pending.delete(it);
      }, ed.sel));
      box.append(field("values", s, "From the normalised value (0..1) to the value the plug-in displays; typed values are read in those units"));
      if (mode === "none") return;
      const sub = document.createElement("div");
      sub.className = "sub";
      if (mode === "range") {
        sub.append(fNum(v, "min", "min", "values", { step: "any", title: "Displayed value at 0" }));
        sub.append(fNum(v, "max", "max", "values", { step: "any", title: "Displayed value at 1" }));
        sub.append(curveField(v, "values", null, "log/exp: min × (max/min)^n (min and max above 0); pow: min + (max − min) × n^k"));
      } else pointsEditor(sub, v);
      sub.append(fText(v, "unit", "unit", "values", { list: ["%", "ms", "s", "Hz", "kHz", "dB", "X"], placeholder: "none", title: "ms/s and Hz/kHz convert into each other when typing; k multiplies by 1000" }));
      sub.append(fNum(v, "steps", "steps", "values", { placeholder: "continuous", title: "Typed values snap to the nearest of this many steps" }));
      sub.append(fSelect(v, "normalised", "normalised", "values", tri("false"), { title: "true: a bare number from 0 to 1 is also read as normalised" }));
      otherKeys(sub, v, PPB.VALUES_KEYS, "values");
      box.append(sub);
    }

    /**
     * An envelope (Layouts.envelope, EnvelopeDisplay): a reference per key, with or without a time
     * mapping; scale, points, colours and size.
     */
    /**
     * A custom view (Framework: Nitro Devices' registry): what it is, the levels it reads (supplied, nothing to assign),
     * and one row per role, each assigned to one of the plug-in's parameters or to none. The views come from the sheet
     * (custom_views, sent by Edit Shell).
     */
    function inspectView(box, it) {
      const views = (S.sheet && Array.isArray(S.sheet.custom_views)) ? S.sheet.custom_views : [];
      const v = views.find((x) => x.kind === it.view);
      box.append(h3("Custom view"));
      const levels = v && Array.isArray(v.levels) ? v.levels : [];
      box.append(help(v ? `${v.label}, from ${v.mod}.` + (levels.length ? ` It reads the ${levels.join(" and ")} level${levels.length > 1 ? "s" : ""}, supplied for you: nothing to assign.` : "")
        : S.sheet ? `'${it.view}' isn't offered now: Bitwig shows it greyed as missing until the mod that offers it is on.` : "Open the designer with Edit Shell to see the view's roles."));
      const declared = v && Array.isArray(v.roles) ? v.roles : [];
      const extra = Object.keys(isObj(it.roles) ? it.roles : {}).filter((r) => !declared.some((d) => d.name === r));
      if (declared.length || extra.length) box.append(h3("Roles"));
      if (declared.length) box.append(help("Assign each role to a parameter of the plug-in, or leave it on none: the view then draws it as missing."));
      const names = params().map((p) => p.name);
      // A role is a reference, or {param, min, max, scale} once the shell sets its own units; it goes back to the plain
      // reference (or null) when they are all cleared.
      const setRole = (role, change) => edit(() => {
        if (!isObj(it.roles)) it.roles = {};
        const v = it.roles[role];
        const o = isObj(v) ? Object.assign({}, v) : { param: typeof v === "string" && v ? v : null };
        change(o);
        for (const k of ["min", "max", "scale"]) if (o[k] === undefined || o[k] === null || o[k] === "") delete o[k];
        it.roles[role] = Object.keys(o).some((k) => k !== "param") ? Object.assign({ param: o.param || null }, o) : o.param || null;
      }, ed.sel);
      const roleRow = (role, hint, unknown, decl) => {
        const cur = isObj(it.roles) ? PPB.roleRef(it.roles[role]) : "";
        const s = document.createElement("select");
        s.append(new Option("none", ""));
        if (cur && !names.includes(cur)) s.append(new Option(cur + (S.sheet ? " (not in the sheet)" : ""), cur));
        for (const n of names) s.append(new Option(n, n));
        s.value = cur || "";
        s.addEventListener("change", () => setRole(role, (o) => { o.param = s.value || null; }));
        const f = field(role + (hint ? ` (${hint})` : ""), s, unknown ? "Not a role of this view: Bitwig ignores it" : hint ? `The view expects a ${hint} parameter here` : "", unknown);
        box.append(f);
        if (!decl || !isNum(decl.min)) return; // the view reads this role in real units: the shell may give its own map
        const own = isObj(it.roles) && isObj(it.roles[role]) ? it.roles[role] : {};
        const unit = decl.unit ? ` (${decl.unit})` : "";
        const num = (k, label) => {
          const n = document.createElement("input");
          n.type = "number"; n.step = "any"; n.placeholder = `view's: ${decl[k]}`;
          if (isNum(own[k])) n.value = String(own[k]);
          n.addEventListener("change", () => setRole(role, (o) => { o[k] = n.value.trim() === "" ? null : Number(n.value); }));
          box.append(field(`  ${label}${unit}`, n, `The ${role} parameter's value at ${k === "min" ? "0 %" : "100 %"}, in real units. Empty: the view's (${decl[k]})`));
        };
        num("min", "min"); num("max", "max");
        const sc = document.createElement("select");
        sc.append(new Option(`view's (${decl.scale || "linear"})`, ""), new Option("linear", "linear"), new Option("log", "log"));
        sc.value = typeof own.scale === "string" ? own.scale : "";
        sc.addEventListener("change", () => setRole(role, (o) => { o.scale = sc.value || null; }));
        box.append(field("  scale", sc, "How the parameter's 0 to 100 % spreads between min and max: linear, or log (equal steps per octave). Empty: the view's"));
      };
      if (declared.some((r) => isNum(r.min))) box.append(help("A role in real units has a min, max and scale: the view's own unless set here, for a plug-in whose parameter covers another range."));
      for (const r of declared) roleRow(r.name, r.hint || "", false, r);
      for (const r of extra) roleRow(r, "", true);
      box.append(h3("Placement"));
      box.append(fNum(it, "width", "width", "item", { placeholder: v ? String(v.width) : "the view's" }));
      box.append(fNum(it, "height", "height", "item", { placeholder: v ? String(v.height) : "the view's" }));
      box.append(fText(it, "background", "background", "item", { list: colourList(), colour: true, placeholder: "none" }));
      box.append(fSelect(it, "align", "align", "item", [[undefined, "default (the column's)"], ["left", "left"], ["center", "center"], ["right", "right"]], { title: "In a column: this item only" }));
      box.append(fSelect(it, "valign", "valign", "item", [[undefined, "default (the row's)"], ["top", "top"], ["center", "center"], ["bottom", "bottom"]], { title: "In a row: this item only" }));
      conditionsEditor(box, it, "item");
    }

    function inspectEnvelope(box, it) {
      if (!isObj(it.envelope)) {
        box.append(help("The envelope must be an object; fix it in the JSON tab, or press the button."));
        const b = document.createElement("button");
        b.className = "small";
        b.textContent = "Start an envelope";
        b.addEventListener("click", () => edit(() => { it.envelope = { attack: "" }; }, ed.sel));
        box.append(b);
        return;
      }
      const e = it.envelope;
      box.append(help("Drawn in this order: delay, attack (required), hold, decay, sustain, release. sustain needs decay; release after decay needs sustain. Each segment is as wide as its normalised value, or with values on every time key as wide as its time (ms or s)."));
      const resolved = PPB.resolveLayout(layout(), params());
      const names = params().map((p) => p.name).concat(params().map((p) => "#" + p.index));
      const order = PPB.ENVELOPE_KEYS;
      for (const k of order) {
        const v = e[k];
        const mode = v === undefined ? "none" : isObj(v) ? (isObj(v.values) ? "values" : "object") : "ref";
        box.append(h3(k));
        const s = document.createElement("select");
        s.append(new Option("not used", "none"), new Option("parameter", "ref"));
        if (k !== "sustain") s.append(new Option("parameter + time mapping", "values"));
        if (mode === "object") s.append(new Option("parameter (object)", "object"));
        s.value = mode;
        s.addEventListener("change", () => edit(() => {
          const ref = isObj(e[k]) ? e[k].param : e[k];
          const nv = s.value === "none" ? undefined : s.value === "ref" ? String(ref || "") :
            { param: String(ref || ""), values: isObj(e[k]) && isObj(e[k].values) ? e[k].values : { min: 1, max: 10000, unit: "ms", curve: "log" } };
          if (nv === undefined) delete e[k];
          else setKey(e, k, nv, PPB.ENVELOPE_KEYS); // an empty reference is kept, to be filled in
        }, ed.sel));
        box.append(field("use", s));
        if (mode === "none") continue;
        const holder = isObj(v) ? v : e;
        const refKey = isObj(v) ? "param" : k;
        box.append(fText(holder, refKey, "parameter", null, { list: names, optional: false, placeholder: "required", title: "A name, names separated by |, id:<ID> or #N (not auto:)" }));
        const p = resolved.get(key(ed.sel.concat("envelope", k))) || null;
        const r = document.createElement("div");
        r.className = "resolved" + (!p && S.sheet ? " bad" : "");
        r.textContent = !S.sheet ? "Load the sheet to check the reference." : p ? `→ #${p.index} ${p.name}: "${p.text}" (value ${PPB.round(p.value, 4)})` : "No parameter matches.";
        box.append(r);
        if (mode === "values") {
          const sub = document.createElement("div");
          sub.className = "sub";
          valuesEditor(sub, v, p, "Time mapping (unit ms or s)");
          box.append(sub);
        }
      }
      const timed = order.filter((k) => k !== "sustain" && e[k] !== undefined);
      const mapped = timed.filter((k) => isObj(e[k]) && isObj(e[k].values));
      if (mapped.length && mapped.length < timed.length) {
        const src = e[mapped[0]].values;
        const b = document.createElement("button");
        b.className = "small";
        b.textContent = `Use ${mapped[0]}'s mapping on every time key`;
        b.title = "Values on every time key or on none";
        b.addEventListener("click", () => edit(() => {
          for (const k of timed) if (!(isObj(e[k]) && isObj(e[k].values)))
            e[k] = { param: String((isObj(e[k]) ? e[k].param : e[k]) || ""), values: JSON.parse(JSON.stringify(src)) };
        }, ed.sel));
        box.append(field("", b));
      }
      box.append(h3("Display"));
      box.append(fSelect(it, "scale", "scale", "item", [[undefined, "default (linear)"], ["linear", "linear"], ["log", "log"]],
        { title: "log: each segment as wide as log10(1 + its time in ms); needs values on every time key" }));
      box.append(fSelect(it, "points", "points", "item", tri("true"), { title: "Dots on the breakpoints" }));
      box.append(fText(it, "color", "line colour", "item", { list: colourList().concat(["Display Waveform"]), colour: true, placeholder: "Display Waveform" }));
      box.append(fText(it, "fill_color", "fill colour", "item", { list: colourList(), colour: true, placeholder: "the line, faint" }));
      box.append(fText(it, "display_color", "display colour", "item", { list: ["none", "Display Background"].concat(colourList()), colour: true, placeholder: "Display Background", title: "none: no background" }));
      box.append(h3("Placement"));
      box.append(fNum(it, "width", "width", "item", { placeholder: "120" }));
      box.append(fNum(it, "height", "height", "item", { placeholder: "50" }));
      box.append(fText(it, "background", "background", "item", { list: colourList(), colour: true, placeholder: "none", title: "Fills the display's own box, behind it" }));
      box.append(fSelect(it, "align", "align", "item", [[undefined, "default (the column's)"], ["left", "left"], ["center", "center"], ["right", "right"]], { title: "In a column: this item only" }));
      box.append(fSelect(it, "valign", "valign", "item", [[undefined, "default (the row's)"], ["top", "top"], ["center", "center"], ["bottom", "bottom"]], { title: "In a row: this item only" }));
      conditionsEditor(box, it, "item");
      otherKeys(box, it, ["envelope", "scale", "points", "color", "fill_color", "display_color", "font", "width", "height", "background", "align", "valign", "x", "y", "visible_if", "enabled_if"], "item");
    }

    /** What the sheet says about the item's parameter, with buttons; nothing is applied without a click. */
    function hintsFor(box, it, kind, p) {
      if (!p) return;
      const h = PPB.paramHints(p);
      const actions = [];
      const L = layout();
      const refresh = it.refresh || L.refresh || "none";
      if (h.unreliable && refresh !== "settle" && (kind === "knob" || kind === "value"))
        actions.push(["Set refresh: settle", () => edit(() => setVal(it, "refresh", "settle", "item"), ed.sel)]);
      if (h.toggle && kind !== "toggle" && kind !== "button") actions.push(["Make it a toggle", () => edit(() => changeKind(it, kind, "toggle"), ed.sel)]);
      if (h.integers && kind !== "dropdown" && kind !== "button")
        actions.push([`Dropdown with ${h.integers.count} choices`, () => edit(() => { changeKind(it, kind, "dropdown"); setVal(it, "choices", PPB.integerChoices(h.integers.from, h.integers.to), "item"); }, ed.sel)]);
      if (h.integers && kind === "knob" && !(isObj(it.values) && it.values.steps))
        actions.push([`Stepped knob (${h.integers.count} steps)`, () => edit(() => setVal(it, "values", { min: h.integers.from, max: h.integers.to, steps: h.integers.count }, "item"), ed.sel)]);
      if (h.values && kind === "knob" && !S.pending.get(it)) {
        const v = it.values;
        const same = isObj(v) && v.min === h.values.min && v.max === h.values.max && (v.unit || "") === h.values.unit;
        if (!same) actions.push([`Values ${h.values.min}…${h.values.max}${h.values.unit ? " " + h.values.unit : ""} from the sheet`, () => edit(() => {
          const nv = isObj(it.values) && !has(it.values, "points") ? it.values : {};
          setKey(nv, "min", h.values.min, PPB.VALUES_KEYS); setKey(nv, "max", h.values.max, PPB.VALUES_KEYS);
          setVal(nv, "unit", h.values.unit || undefined, "values");
          setVal(it, "values", nv, "item");
        }, ed.sel)]);
        if (h.curve === "log" && !(isObj(v) && v.curve === "log") && isObj(v) && !has(v, "points"))
          actions.push(["Use curve log", () => edit(() => setVal(v, "curve", "log", "values"), ed.sel)]);
      }
      if (!h.notes.length) return;
      const d = document.createElement("div");
      d.className = "hint";
      for (const n of h.notes) { const q = document.createElement("p"); q.textContent = n; d.append(q); }
      if (actions.length) {
        const a = document.createElement("div");
        a.className = "actions";
        for (const [t, fn] of actions) { const b = document.createElement("button"); b.className = "small"; b.textContent = t; b.addEventListener("click", fn); a.append(b); }
        d.append(a);
      }
      box.append(d);
    }

    return { inspectItem, conditionsEditor, pageActionField, changeKind, otherKeys, labelField, knobPx, growFor, sizeField, curveField, pointsEditor, formatEditor,
      alternativesEditor, ruleOwn, choicesEditor, snapEditor, valuesEditor, inspectEnvelope, hintsFor };
  };
})();
