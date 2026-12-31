/*
 * Shared editor core: the inspector's parts. A field edits through a binding, {get(), set(value)}; set(undefined)
 * means "not set" (the document's key goes). Typing in a field is one undo step per visit; picking from a list
 * is one step each. `ed.target.colour(name)` gives a colour's CSS (or null) for swatches and colour pickers.
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;
  const { el } = EC;

  EC.fields = (ed) => {
    let seq = 0;
    let picker = null; // the open list: {pop, field}
    const host = (anchor) => anchor.closest("dialog[open]") || document.body; // a menu opened from a window: in it, so above it
    const colour = (name) => (ed.target.colour ? ed.target.colour(name) : null);

    const F = {
      /** An ID for a field's undo step, where a field is made by hand (ed.fieldEdit). */
      id: () => "f" + seq++,
      h3: (t) => el("h3", "", t),
      help: (t) => el("div", "help", t),

      /** A labelled line: `ctl` is a control or several. `unused`: what it edits has no effect here. */
      field(label, ctl, title, unused) {
        const f = el("div", "field"), l = el("label", unused ? "unused" : "", label), c = el("div", "ctl");
        if (title) l.title = title;
        for (const x of [].concat(ctl)) c.append(x);
        f.append(l, c);
        // a double-click beside a slider is one on it: its label, or its value where that is only text
        f.addEventListener("dblclick", (e) => { const r = c.querySelector("input.has-default"); if (r && !e.target.closest("input, select, button, textarea")) r.toDefault(); });
        return f;
      },

      /** A slider, filled from `neutral` to its value (from its low end without one). A double-click puts it back to `neutral`.
       *  Set its value by script: then call its redraw(). */
      slider(min, max, value, neutral) {
        const r = document.createElement("input"), at = (v) => (max > min ? Math.max(0, Math.min(1, (v - min) / (max - min))) : 0);
        r.type = "range"; r.className = "slider"; r.min = min; r.max = max; r.value = value;
        r.classList.toggle("low", neutral === undefined || neutral <= min);
        r.redraw = () => { r.style.setProperty("--from", at(neutral === undefined ? min : neutral)); r.style.setProperty("--at", at(Number(r.value))); };
        r.addEventListener("input", r.redraw);
        r.redraw();
        return neutral === undefined ? r : F.hasDefault(r, neutral);
      },
      /**
       * Gives a slider its default: a double-click on it, or on its label, sets it as a drag there would ("input", then
       * "change"), and is one undo step with what its first click changed. Where the default counts as not set, the
       * slider's own listeners see to that.
       */
      hasDefault(r, value) {
        r.classList.add("has-default");
        r.title = "Double-click: back to " + value;
        r.toDefault = (mark = ed.history.mark()) => {
          r.value = value;
          for (const type of ["input", "change"]) r.dispatchEvent(new Event(type, { bubbles: true }));
          ed.endField();
          ed.history.join(mark);
          ed.renderAll();
        };
        return r;
      },

      /** `field` with a dot after its label when its value isn't the default. */
      changed(field, on) { field.classList.toggle("changed", !!on); return field; },

      input(type, value, placeholder) {
        const i = document.createElement("input");
        i.type = type;
        if (value !== undefined && value !== null) i.value = typeof value === "object" ? JSON.stringify(value) : String(value);
        if (placeholder) i.placeholder = placeholder;
        if (type === "number") F.onCommit(i);
        return i;
      },

      /**
       * A number field's "input" listeners hear only a committed value: Enter, leaving the field or a step of its
       * arrows. A value is never applied or checked half typed ("1" on the way to "150").
       */
      onCommit(i) {
        let committing = false, last = i.value;
        i.addEventListener("input", (e) => { if (!committing) e.stopImmediatePropagation(); });
        /** Shows a value that wasn't typed here: the one kept when the one typed was refused. */
        i.show = (v) => { i.value = v === undefined || v === null ? "" : String(v); last = i.value; };
        const commit = () => {
          if (i.value === last) return;
          last = i.value;
          committing = true;
          try { i.dispatchEvent(new Event("input")); } finally { committing = false; }
        };
        /** Whether something is typed that isn't taken yet, and taking only that back (Ctrl+Z, editor.js). */
        i.halfTyped = () => i.value !== last || !!(i.validity && i.validity.badInput);
        i.untype = () => { i.value = ""; i.value = last; };
        i.addEventListener("change", commit);
        i.addEventListener("keydown", (e) => { if (e.key === "Enter") commit(); });
        return i;
      },

      /**
       * A list under a field: every option, whatever the field holds, the current one marked. Picking gives its
       * value (undefined: the default). Closes on a pick, Escape, or a click elsewhere.
       */
      openPicker(field, options, current, onPick) {
        F.closePicker();
        const pop = el("div", "picker");
        const r = field.getBoundingClientRect();
        pop.style.left = r.left + "px";
        pop.style.top = r.bottom + 2 + "px";
        pop.style.minWidth = r.width + "px";
        let mark = null, group;
        for (const o of options) {
          if (o.group !== undefined && o.group !== group) { group = o.group; pop.append(el("div", "picker-group", group)); } // a heading over each group
          const row = el("div", "picker-row" + (o.value === undefined ? " def" : ""));
          if (o.title) row.title = o.title;
          if (o.swatch !== undefined) {
            const sw = el("span", "picker-swatch" + (o.swatch ? "" : " none"));
            if (o.swatch) sw.style.background = o.swatch;
            row.append(sw);
          }
          row.append(document.createTextNode(o.text));
          if (o.value === current || (o.value === undefined && (current === undefined || current === ""))) { row.classList.add("on"); mark = row; }
          row.addEventListener("mousedown", (e) => { e.preventDefault(); F.closePicker(); onPick(o.value); });
          pop.append(row);
        }
        host(field).append(pop);
        const spare = innerHeight - r.bottom - 8; // open upwards when there's more room above
        if (pop.offsetHeight > spare && r.top > spare) { pop.style.top = ""; pop.style.bottom = innerHeight - r.top + 2 + "px"; }
        pop.style.maxHeight = Math.max(120, Math.max(spare, r.top - 8)) + "px";
        if (mark) mark.scrollIntoView({ block: "nearest" });
        picker = { pop, field };
      },

      closePicker() {
        if (picker && picker.unhover) picker.unhover();
        if (picker) picker.pop.remove();
        picker = null;
      },

      /**
       * Makes a text input a combobox: type freely, or open the full list (its ▾ button, a click in the field, or
       * Arrow Down), first "default (placeholder)" unless opts.optional is false; colours get swatches. Returns the
       * button. `pick(value)` gets undefined for the default. An entry is a value, or {value, text, group, title, swatch}:
       * entries with a group are listed under its heading (F.colourGroups sorts a theme's colours so). Typing in the field
       * narrows the open list to the entries that contain the text (free text is still taken as typed).
       */
      /**
       * A theme's colour names grouped by kind, for a colour field's list: the colours most used on a panel first (the
       * theme's text and accent, the panel colours, black and white), then greys, text, backgrounds, strokes and lines,
       * buttons, knobs, meters, modulation and automation, selection, and the rest; each group sorted by name (numbers
       * in order: Grey 0 to Grey 6). Names a theme doesn't have are left out.
       */
      colourGroups(names, first) {
        const all = [...new Set((names || []).filter((n) => typeof n === "string"))], have = new Set(all);
        const COMMON = ["Default text", "Accent (default)", "Light Text", "Dark Text", "Panel Red", "Panel Orange", "Panel Yellow", "Panel Lime", "Panel Green", "Panel Mint", "Panel Turquoise", "Panel Blue", "Panel Purple", "White", "Black"];
        const KINDS = [["Greys", /^(grey|gray)\b|^transparent$|^brighter$|^shadow$/i], ["Text", /text|font/i], ["Buttons", /button|toggle|checkbox/i], ["Knobs", /knob|led\b/i], ["Meters", /meter/i],
          ["Modulation and automation", /modulation|automation|mapping|expression|send/i], ["Selection", /select|cursor|focus|hover|rollover/i], ["Backgrounds", /background|fill|bg\b/i],
          ["Strokes and lines", /stroke|line|separator|frame|border|grid/i], ["Displays", /display|waveform|marker|scope/i]];
        const natural = (a, b) => a.localeCompare(b, undefined, { numeric: true, sensitivity: "base" });
        const out = (first || []).map((o) => Object.assign({ group: "Common" }, o)).concat(COMMON.filter((n) => have.has(n)).map((n) => ({ value: n, group: "Common" })));
        const placed = new Set(out.map((o) => o.value)), groups = KINDS.map(([g]) => [g, []]), rest = [];
        for (const n of all) {
          if (placed.has(n)) continue;
          const k = KINDS.findIndex(([, re]) => re.test(n));
          (k < 0 ? rest : groups[k][1]).push(n);
        }
        for (const [g, list] of groups) for (const n of list.sort(natural)) out.push({ value: n, group: g });
        for (const n of rest.sort(natural)) out.push({ value: n, group: "Other" });
        return out;
      },

      combo(i, list, opts, current, pick) {
        // a colour list of plain names is grouped by kind (F.colourGroups); entries given as objects lead its Common group
        if (opts.colour && !list.some((v) => v && typeof v === "object" && v.group !== undefined && v.group !== "Common")) list = F.colourGroups(list, list.filter((v) => v && typeof v === "object"));
        const seen = new Set(), entries = [];
        for (const v of list) { const o = v && typeof v === "object" ? v : { value: v }; if (seen.has(o.value)) continue; seen.add(o.value); entries.push(o); }
        const options = (opts.optional === false ? [] : [{ value: undefined, text: `default (${opts.placeholder || "not set"})`, swatch: opts.colour ? null : undefined }])
          .concat(entries.map((o) => ({ value: o.value, text: o.text || o.value, group: o.group, title: o.title, swatch: o.swatch !== undefined ? o.swatch : opts.colour ? colour(o.value) || null : undefined })));
        const chosen = (v) => { i.value = v === undefined ? "" : v; pick(v); };
        const open = (q) => {
          const s = String(q || "").trim().toLowerCase();
          const shown = s ? options.filter((o) => o.value !== undefined && [o.text, o.value].some((x) => x && String(x).toLowerCase().includes(s))) : options;
          if (s && !shown.length) { F.closePicker(); return; }
          F.openPicker(i, shown, current(), chosen);
        };
        const mine = () => picker && picker.field === i;
        const b = el("button", "small picker-open", "▾");
        b.type = "button";
        b.title = "Choose from the list";
        b.addEventListener("mousedown", (e) => { e.preventDefault(); if (mine()) F.closePicker(); else open(); });
        i.addEventListener("mousedown", () => { if (!mine()) setTimeout(open); });
        i.addEventListener("keydown", (e) => {
          if (e.key === "Escape") F.closePicker();
          if (e.key === "ArrowDown" && !picker) { e.preventDefault(); open(); }
        });
        i.addEventListener("input", () => (options.length > 12 ? open(i.value) : F.closePicker())); // typing: free text, and a long list narrows to it
        i.addEventListener("blur", F.closePicker);
        return b;
      },

      /**
       * A list to choose from, under `anchor`: options {value, text, hint, title, group, disabled}; the groups' names
       * are headings. A long one has a search field. `onPick(value)`. Closes on a pick, Escape, or a click elsewhere.
       * An option's hover(on), when given, is told as the pointer goes over its row and leaves it (and when the list closes).
       */
      openList(anchor, options, current, onPick) {
        F.closePicker();
        let lit = null; // the option whose row the pointer is over (its hover)
        const light = (o) => { if (lit === o) return; if (lit) lit.hover(false); lit = o && o.hover ? o : null; if (lit) lit.hover(true); };
        const pop = el("div", "picker list"), search = el("input", "picker-search"), rows = el("div", "picker-rows");
        search.type = "search";
        search.placeholder = "Search";
        if (options.length > 10) pop.append(search);
        pop.append(rows);
        const pick = (o) => { F.closePicker(); onPick(o.value); };
        const fill = () => {
          const q = search.value.trim().toLowerCase();
          rows.innerHTML = "";
          let group;
          const shown = options.filter((o) => !q || [o.text, o.hint, o.group].some((x) => x && String(x).toLowerCase().includes(q)));
          for (const o of shown) {
            if (o.group !== undefined && o.group !== group) { group = o.group; rows.append(el("div", "picker-group", group)); }
            const row = el("div", "picker-row" + (o.disabled ? " off" : "") + (o.value === current ? " on" : ""));
            if (o.title) row.title = o.title;
            if (o.check !== undefined) row.append(el("span", "pk", o.check ? "\u2713" : "")); // the tick's column, kept on every row so the texts line up
            row.append(el("span", "pt", o.text));
            if (o.hint) row.append(el("span", "ph", o.hint));
            if (o.sub) row.append(el("span", "pchev", "\u203a"));
            if (!o.disabled) row.addEventListener("mousedown", (e) => { e.preventDefault(); pick(o); });
            if (o.hover) { row.addEventListener("mouseenter", () => light(o)); row.addEventListener("mouseleave", () => light(null)); }
            rows.append(row);
          }
          if (!shown.length) rows.append(el("div", "picker-row off", "Nothing matches"));
          return shown;
        };
        fill();
        search.addEventListener("input", fill);
        search.addEventListener("keydown", (e) => {
          if (e.key === "Escape") { e.preventDefault(); e.stopPropagation(); F.closePicker(); anchor.focus(); } // a window it opened from stays open
          if (e.key === "Enter") { const first = fill().find((o) => !o.disabled); if (first) pick(first); }
        });
        host(anchor).append(pop);
        // an anchor out of sight (a palette button, listed in + Add): the list opens under + Add
        const at = anchor.getClientRects().length ? anchor : document.getElementById("b-add") || anchor;
        const r = at.getBoundingClientRect(), below = innerHeight - r.bottom - 10, above = r.top - 10;
        pop.style.minWidth = Math.max(r.width, 160) + "px";
        pop.style.maxHeight = Math.min(420, Math.max(160, Math.max(below, above))) + "px";
        if (pop.offsetHeight > below && above > below) pop.style.bottom = innerHeight - r.top + 2 + "px";
        else pop.style.top = r.bottom + 2 + "px";
        pop.style.left = Math.max(6, Math.min(r.left, innerWidth - pop.offsetWidth - 6)) + "px";
        picker = { pop, field: anchor, unhover: () => light(null) };
        const on = rows.querySelector(".on");
        if (on) on.scrollIntoView({ block: "nearest" });
        if (options.length > 10) search.focus();
      },

      /**
       * A button that opens a list under it (and closes it): `items()` gives [text, on, title, opts]; opts (optional):
       * hint (beside it: a key), disabled, checked (true or false: a tick, or room for one), group (a heading over it
       * and the entries after it), sub (() => more entries: picked, they open in its place), hover (on => …: the pointer
       * went over the entry, or left it).
       */
      menu(button, items) {
        button.addEventListener("click", () => {
          if (picker && picker.field === button) return F.closePicker();
          F.openMenu(button, items());
        });
        return button;
      },
      openMenu(button, list) {
        const o = (i) => list[i][3] || {};
        F.openList(button, list.map(([text, , title], i) => ({
          value: i, title, hint: o(i).hint, disabled: o(i).disabled, group: o(i).group, hover: o(i).hover,
          check: o(i).checked === undefined ? undefined : !!o(i).checked, sub: !!o(i).sub, text,
        })), null, (i) => (o(i).sub ? setTimeout(() => F.openMenu(button, o(i).sub())) : list[i][1]()));
        if (picker) picker.pop.classList.add("menu");
      },

      /**
       * A menu of folders under `anchor` (+ Add): entries {path: ["Grid", "Controls"], text, title, on, disabled}. Each
       * level is its own floating panel, sized to what it holds, beside the row that opened it (as a desktop menu's
       * submenu); folders and entries are listed alphabetically together. Hovering or clicking a folder opens it. A
       * search field on top: typing lists every entry that matches, flat and alphabetical, each with its folder in muted
       * text ("Grid › Controls"); Enter picks the first. The arrow keys move through it. A level with one folder only (a designer with no groups) is skipped.
       */
      openCascade(anchor, entries) {
        F.closePicker();
        let list = entries.filter((x) => x && x.text);
        while (list.length && list.every((x) => x.path.length && x.path[0] === list[0].path[0])) list = list.map((x) => Object.assign({}, x, { path: x.path.slice(1) }));
        const abc = (a, b) => a.localeCompare(b, undefined, { sensitivity: "base", numeric: true });
        // the root holds the panels (so a press in any of them is inside the menu); each panel places itself
        const pop = el("div", "picker cascade"), first = el("div", "cascade-panel"), search = el("input", "picker-search"), cols = el("div", "cascade-cols"), flat = el("div", "picker-rows cascade-flat");
        search.type = "search";
        search.placeholder = "Search";
        flat.hidden = true;
        first.append(search, cols, flat);
        pop.append(first);
        const subs = []; // the open submenus' panels, by depth (1 on)
        const pick = (x) => { F.closePicker(); x.on(); };
        const acts = new Map(); // a row -> what Enter does on it (and Right, on a folder)
        const leaf = (x, where) => {
          const row = el("div", "picker-row" + (x.disabled ? " off" : ""));
          if (x.title) row.title = x.title;
          row.append(el("span", "pt", x.text));
          if (where) row.append(el("span", "ph", where));
          if (!x.disabled) row.addEventListener("mousedown", (e) => { e.preventDefault(); pick(x); });
          if (!x.disabled) acts.set(row, () => pick(x));
          return row;
        };
        const closeFrom = (depth) => { while (subs.length >= depth && subs.length) subs.pop().remove(); };
        /** A panel beside `row` (its parent's right edge, a small gap; flipped left where there is no room), kept on screen. */
        const place = (panel, row) => {
          const pr = row.closest(".cascade-panel").getBoundingClientRect(), rr = row.getBoundingClientRect(), gap = 4;
          panel.style.maxHeight = innerHeight - 12 + "px";
          const w = panel.offsetWidth, h = panel.offsetHeight;
          panel.style.left = (pr.right + gap + w <= innerWidth - 6 ? pr.right + gap : Math.max(6, pr.left - gap - w)) + "px";
          panel.style.top = Math.max(6, Math.min(rr.top - 5, innerHeight - 6 - h)) + "px";
        };
        /** What is in the folder `at` (a path): its folders and entries, alphabetically, as one column. */
        const column = (at, depth) => {
          const col = el("div", "cascade-col"), items = [], seen = new Set();
          for (const x of list) {
            if (at.some((p, i) => x.path[i] !== p)) continue;
            if (x.path.length === at.length) { items.push([x.text, () => leaf(x)]); continue; }
            const name = x.path[at.length];
            if (seen.has(name)) continue;
            seen.add(name);
            items.push([name, () => {
              const row = el("div", "picker-row folder");
              row.append(el("span", "pt", name), el("span", "pchev", "\u203a"));
              row.dataset.folder = name;
              const open = () => {
                if (row.classList.contains("open")) return;
                col.querySelectorAll(".folder.open").forEach((r) => r.classList.remove("open"));
                row.classList.add("open");
                closeFrom(depth + 1);
                const panel = el("div", "cascade-panel cascade-sub");
                panel.append(column(at.concat(name), depth + 1));
                pop.append(panel);
                subs.push(panel);
                place(panel, row);
              };
              row.addEventListener("mouseenter", open);
              row.addEventListener("mousedown", (e) => { e.preventDefault(); open(); });
              acts.set(row, () => { open(); go(panel(depth + 1), 0); });
              return row;
            }]);
          }
          items.sort((a, b) => abc(a[0], b[0]));
          for (const [, make] of items) {
            const row = make();
            if (!row.classList.contains("folder")) row.addEventListener("mouseenter", () => { col.querySelectorAll(".folder.open").forEach((r) => r.classList.remove("open")); closeFrom(depth + 1); });
            col.append(row);
          }
          return col;
        };
        cols.append(column([], 0));
        const matches = (q) => list.filter((x) => [x.text, x.title].some((s) => s && String(s).toLowerCase().includes(q))).sort((a, b) => abc(a.text, b.text) || abc(a.path.join(), b.path.join()));
        search.addEventListener("input", () => {
          const q = search.value.trim().toLowerCase();
          closeFrom(1);
          cols.querySelectorAll(".folder.open").forEach((r) => r.classList.remove("open"));
          cols.hidden = !!q;
          flat.hidden = !q;
          flat.innerHTML = "";
          if (!q) return;
          const shown = matches(q);
          for (const x of shown) flat.append(leaf(x, x.path.join(" \u203a ")));
          if (!shown.length) flat.append(el("div", "picker-row off", "Nothing matches"));
        });
        // the keyboard: Down and Up along a list, Right or Enter into a folder, Left back out, Enter picks
        const panel = (depth) => (depth ? subs[depth - 1] : flat.hidden ? cols : flat), cur = () => { const n = pop.querySelector(".cur"); return n && n.offsetHeight ? n : null; };
        const go = (from, step) => {
          const rows = [...from.querySelectorAll(".picker-row:not(.off)")], at = rows.indexOf(cur()), n = rows[at < 0 ? (step < 0 ? rows.length - 1 : 0) : Math.max(0, Math.min(rows.length - 1, at + step))];
          pop.querySelectorAll(".cur").forEach((r) => r.classList.remove("cur"));
          if (n) { n.classList.add("cur"); n.scrollIntoView({ block: "nearest" }); }
        };
        search.addEventListener("keydown", (e) => {
          const row = cur(), depth = row ? subs.findIndex((p) => p.contains(row)) + 1 : 0, taken = (fn) => { e.preventDefault(); e.stopPropagation(); fn(); };
          if (e.key === "ArrowDown") return taken(() => go(panel(depth), 1));
          if (e.key === "ArrowUp") return taken(() => go(panel(depth), -1));
          if (row && row.classList.contains("folder") && (e.key === "ArrowRight" || e.key === "Enter")) return taken(acts.get(row));
          if (row && depth && e.key === "ArrowLeft") return taken(() => {
            const up = panel(depth - 1).querySelector(".folder.open");
            closeFrom(depth);
            row.classList.remove("cur");
            if (up) up.classList.remove("open"), up.classList.add("cur");
          });
          if (row && e.key === "Enter") return taken(acts.get(row));
          if (e.key === "Escape" || e.key === "Tab") return taken(() => { F.closePicker(); anchor.focus(); }); // a window it opened from stays open
          if (e.key === "Enter" && search.value.trim()) { const first = matches(search.value.trim().toLowerCase()).find((x) => !x.disabled); if (first) pick(first); }
        });
        host(anchor).append(pop);
        const r = anchor.getBoundingClientRect();
        const h = first.offsetHeight, up = h > innerHeight - r.bottom - 10 && r.top > innerHeight - r.bottom; // no room under it, and more above
        const top = up ? Math.max(6, r.top - 4 - h) : r.bottom + 4;
        first.style.top = top + "px";
        first.style.left = Math.max(6, Math.min(r.left, innerWidth - first.offsetWidth - 6)) + "px";
        first.style.maxHeight = up ? innerHeight - top - 6 + "px" : Math.max(200, innerHeight - r.bottom - 12) + "px";
        picker = { pop, field: anchor };
        search.focus();
      },

      /** A field that shows its choice by name and opens the list of all of them (openList's options). */
      pick(label, bind, options, opts) {
        opts = opts || {};
        const cur = options.find((o) => o.value === bind.get());
        const b = el("button", "pick", cur ? cur.text : opts.placeholder || (bind.get() === undefined ? "Choose…" : String(bind.get())));
        b.type = "button";
        if (!cur) b.classList.add("unset");
        b.title = cur && cur.hint ? cur.text + " · " + cur.hint : b.textContent;
        b.addEventListener("click", () => {
          if (picker && picker.field === b) return F.closePicker();
          F.openList(b, options, bind.get(), (v) => ed.edit(() => bind.set(v), ed.selection));
        });
        return F.field(label, b, opts.title, opts.unused);
      },

      /** A titled group of fields. */
      section(title, ...nodes) {
        const s = el("div", "sect");
        if (title) s.append(F.h3(title));
        s.append(...nodes.filter(Boolean));
        return s;
      },

      /**
       * Colour swatches, the chosen one's name under them: items {value, colour, name, title?, mark?, gap?}. A value
       * without a colour is drawn hatched (automatic). `mark`: "module", a module's outline over its colour, or "clear",
       * crossed out (nothing painted). `gap`: a little room before it. `title`: more than the name, on hover.
       */
      swatches(label, bind, items, title) {
        const wrap = el("div", "swatches"), now = bind.get(), chosen = items.find((it) => it.value === now);
        for (const it of items) {
          const b = el("button", "swatch" + (it.mark ? " " + it.mark : it.colour ? "" : " none") + (it === chosen ? " on" : "") + (it.gap ? " gap" : ""));
          b.type = "button";
          b.title = it.title || it.name;
          b.setAttribute("aria-label", it.name || it.title);
          b.setAttribute("aria-pressed", String(it === chosen));
          if (it.colour) b.style.backgroundColor = it.colour;
          b.addEventListener("click", () => ed.edit(() => bind.set(it.value), ed.selection));
          wrap.append(b);
        }
        wrap.append(el("div", "swatch-name", chosen ? chosen.name || chosen.title : String(now)));
        return F.field(label, wrap, title);
      },

      /** A colour input showing `value`'s colour (or `none`); `on(hex)` as #RRGGBB. */
      swatch(value, none, on) {
        const c = F.input("color");
        const cur = colour(value);
        c.value = cur ? cur.slice(0, 7) : none;
        c.addEventListener("input", () => on(c.value.toUpperCase()));
        return c;
      },

      /** A fixed colour's "#rrggbb" part, as written ("#rgb" written out); null when `v` isn't #rgb, #rrggbb or #rrggbbaa. */
      hexOf(v) {
        const s = typeof v === "string" ? v.trim() : "";
        if (/^#([0-9a-f]{6}|[0-9a-f]{8})$/i.test(s)) return s.slice(0, 7);
        const m = /^#([0-9a-f])([0-9a-f])([0-9a-f])$/i.exec(s);
        return m ? "#" + m[1] + m[1] + m[2] + m[2] + m[3] + m[3] : null;
      },
      /** The "aa" of a "#rrggbbaa" colour, as written; null for any other value (fully opaque). */
      alphaOf(v) {
        const m = /^#[0-9a-f]{6}([0-9a-f]{2})$/i.exec(typeof v === "string" ? v.trim() : "");
        return m ? m[1] : null;
      },
      /** Shows `v`'s opacity in a % field: 0-100 for a fixed colour (100 without "aa"); off for anything else. */
      showOpacity(op, v) {
        const fixed = !!F.hexOf(v), a = F.alphaOf(v);
        op.disabled = !fixed;
        op.value = fixed ? String(a ? Math.round((parseInt(a, 16) * 100) / 255) : 100) : "";
        op.placeholder = fixed ? "" : "-";
        op.title = fixed ? "Opacity in %: 100 is solid, 0 is clear. Written into the colour as #rrggbbaa"
          : "Opacity in %, for a fixed colour: pick one or type #rrggbb. A theme or palette colour is solid";
      },

      /** Text. opts: placeholder, title, unused, list (a combobox of suggestions), optional, colour (with a picker). */
      text(label, bind, opts) {
        opts = opts || {};
        const id = F.id();
        const i = F.input("text", bind.get(), opts.placeholder);
        const parts = [i];
        if (opts.list) parts.push(F.combo(i, opts.list, opts, bind.get, (v) => {
          ed.fieldEdit(id, () => bind.set(v));
          ed.endField();
          ed.renderInspector();
        }));
        let op = null;
        if (opts.colour) {
          // opts.alpha: the colour may carry an opacity (#rrggbbaa); picking a colour keeps it, and the % field sets it
          const c = F.swatch(bind.get(), "#3b3b3b", (hex) => {
            const a = opts.alpha ? F.alphaOf(i.value) : null, v = a ? hex + a : hex;
            i.value = v; ed.fieldEdit(id, () => bind.set(v)); if (op) F.showOpacity(op, v);
          });
          c.title = opts.alpha ? "Pick a fixed colour (#rrggbb); its opacity is kept" : "Pick a fixed colour (#rrggbb)";
          parts.push(c);
          if (opts.alpha) {
            op = F.input("number");
            op.className = "opacity"; op.min = 0; op.max = 100; op.step = 1;
            F.showOpacity(op, bind.get());
            op.addEventListener("input", () => {
              const n = Number(op.value), base = F.hexOf(i.value);
              if (op.value.trim() === "" || !Number.isFinite(n) || !base) return;
              const p = Math.max(0, Math.min(100, Math.round(n))), v = p >= 100 ? base : base + Math.round((p * 255) / 100).toString(16).padStart(2, "0").toUpperCase();
              i.value = v; ed.fieldEdit(id, () => bind.set(v));
            });
            op.addEventListener("blur", () => { ed.endField(); F.showOpacity(op, i.value); });
            parts.push(op, el("span", "unit", "%"));
          }
        }
        i.addEventListener("input", () => { ed.fieldEdit(id, () => bind.set(i.value === "" ? undefined : i.value)); if (op) F.showOpacity(op, i.value); });
        i.addEventListener("blur", () => ed.endField(() => { const v = bind.get(); i.value = v === undefined || v === null ? "" : String(v); if (op) F.showOpacity(op, i.value); }));
        return F.field(label, parts, opts.title, opts.unused);
      },

      /** A number; text that isn't one is marked and not taken. opts: placeholder, title, unused, step, min. */
      number(label, bind, opts) {
        opts = opts || {};
        const id = F.id();
        const i = F.input("number", bind.get(), opts.placeholder);
        if (opts.step) i.step = opts.step;
        if (opts.min !== undefined) i.min = opts.min;
        i.addEventListener("input", () => {
          const s = i.value.trim();
          if (s === "") return ed.fieldEdit(id, () => bind.set(undefined));
          const n = Number(s);
          i.classList.toggle("bad", !isFinite(n));
          if (isFinite(n)) ed.fieldEdit(id, () => bind.set(n));
        });
        i.addEventListener("blur", () => ed.endField(() => i.show(bind.get())));
        return F.field(label, i, opts.title, opts.unused);
      },

      /** A select; options are [value, text]; undefined is "not set". A current value not listed is kept as an option. */
      select(label, bind, options, opts) {
        opts = opts || {};
        const s = document.createElement("select");
        const cur = bind.get();
        const curStr = cur === undefined ? "" : JSON.stringify(cur);
        let found = false;
        for (const [v, t, o] of options) { // o: {disabled, title}, an option that shows why it can't be chosen
          const val = v === undefined ? "" : JSON.stringify(v), op = new Option(t, val);
          if (val === curStr) found = true;
          if (o && o.disabled) op.disabled = true;
          if (o && o.title) op.title = o.title;
          s.append(op);
        }
        if (!found) s.append(new Option(`${JSON.stringify(cur)} (not valid)`, curStr));
        s.value = curStr;
        s.addEventListener("change", () => ed.edit(() => bind.set(s.value === "" ? undefined : JSON.parse(s.value)), ed.selection));
        return F.field(label, s, opts.title, opts.unused);
      },

      /** A list of checkboxes with their labels beside them: items {text, on, disabled, title, set(checked)}. */
      checks(items, cls) {
        const wrap = el("div", "apply-list" + (cls ? " " + cls : ""));
        for (const it of items) {
          const l = document.createElement("label"), cb = document.createElement("input");
          cb.type = "checkbox";
          cb.checked = !!it.on;
          cb.disabled = !!it.disabled;
          if (it.title) l.title = it.title;
          if (it.set) cb.addEventListener("change", () => ed.edit(() => it.set(cb.checked), ed.selection));
          l.append(cb, " " + it.text);
          wrap.append(l);
        }
        return wrap;
      },

      /** Short labelled numbers on one line (the sides of a padding, x y w h), each a field of its own: items {label, title, get, set, min, disabled}. */
      numbers(items) {
        const line = el("div", "sides");
        for (const it of items) {
          const id = F.id();
          const n = F.input("number", it.get());
          n.title = it.title || "";
          if (it.min !== undefined) n.min = it.min;
          if (it.step !== undefined) n.step = it.step;
          n.disabled = !!it.disabled;
          n.addEventListener("input", () => { const v = Number(n.value); if (n.value !== "" && isFinite(v)) ed.fieldEdit(id, () => it.set(v)); });
          n.addEventListener("blur", () => ed.endField(() => n.show(it.get())));
          const l = document.createElement("label");
          l.title = n.title;
          l.append(it.label, n);
          line.append(l);
        }
        return line;
      },

      /**
       * A container's sections (canvas.js, arrange.js), kept in `holder.sections`: how many columns, how many rows in each,
       * sizes made equal again, and whether Bitwig draws the dividers. Changing a count makes those sections equal; one
       * column without rows is no sections, and the key goes. opts: what (the container, in words), lines (the
       * checkbox's help), changed() (called in the same undo step after a count changes).
       */
      sections(holder, opts) {
        opts = opts || {};
        const what = opts.what || "the page", MAX = 16;
        const spec = () => holder.sections || (holder.sections = { columns: [{}] });
        const cols = () => (holder.sections && Array.isArray(holder.sections.columns) && holder.sections.columns.length ? holder.sections.columns : [{}]);
        const tidy = () => {
          const sp = holder.sections;
          if (sp && sp.columns.length === 1 && !(Array.isArray(sp.columns[0].rows) && sp.columns[0].rows.length > 1)) delete holder.sections;
          if (opts.changed) opts.changed();
        };
        const count = (v) => Math.max(1, Math.min(MAX, Math.round(v)));
        const choices = Array.from({ length: MAX }, (_, i) => [i + 1, String(i + 1)]);
        const columns = F.select("Columns", {
          get: () => cols().length,
          set: (v) => {
            if (v === undefined || !isFinite(v)) return;
            const sp = spec(), n = count(v), old = sp.columns;
            sp.columns = Array.from({ length: n }, (_, i) => { const c = Object.assign({}, old[i] || {}); delete c.size; return c; });
            tidy();
          },
        }, choices, { title: `Split ${what} into equal columns. Guides only: nothing is placed by them` });
        const parts = [columns];
        if (cols().length > 1 || (cols()[0].rows || []).length > 1) {
          parts.push(F.field("Rows", F.numbers(cols().map((c, i) => ({
            label: cols().length > 1 ? String(i + 1) : "",
            title: cols().length > 1 ? `Rows in column ${i + 1}` : "Rows",
            min: 1,
            get: () => (Array.isArray(c.rows) && c.rows.length ? c.rows.length : 1),
            set: (v) => {
              const col = spec().columns[i] || (spec().columns[i] = {}), n = count(v);
              if (n > 1) col.rows = Array(n).fill(1); else delete col.rows;
              tidy();
            },
          }))), "How many equal rows each column is split into"));
        } else {
          parts.push(F.select("Rows", {
            get: () => 1,
            set: (v) => { if (v === undefined || !isFinite(v)) return; const n = count(v), c = spec().columns[0]; if (n > 1) c.rows = Array(n).fill(1); else delete c.rows; tidy(); },
          }, choices, { title: `Split ${what} into equal rows` }));
        }
        if (holder.sections) {
          const custom = holder.sections.columns.some((c) => c.size !== undefined || (Array.isArray(c.rows) && c.rows.some((r) => r !== 1)));
          const eq = EC.button("Make equal", () => ed.edit(() => { for (const c of holder.sections.columns) { delete c.size; if (Array.isArray(c.rows)) c.rows = c.rows.map(() => 1); } }, ed.selection), "Give every column the same width, and every row in a column the same height");
          eq.disabled = !custom;
          parts.push(F.field("Sizes", eq, "Drag a divider on the canvas to change sizes"));
          parts.push(F.field("", F.checks([{ text: "show as divider lines in Bitwig", on: !!holder.sections.lines, title: opts.lines || "Bitwig draws a thin line on each divider, in the theme's separator colour. Off: the sections are guides in the editor only", set: (on) => { if (on) spec().lines = true; else delete spec().lines; } }], "one-col")));
        }
        return F.section("Sections", ...parts);
      },

      tri: (def) => [[undefined, `default (${def})`], [true, "true"], [false, "false"]],
    };

    // a slider's double-click. The first click can draw the inspector again, with the slider a new one and elsewhere, so the second is
    // the pressed slider's wherever it lands
    let pressed = null; // the slider last pressed: {r, name, mark}
    const nameOf = (r) => { const f = r.closest(".field"); return f ? f.querySelector("label").textContent : ""; };
    document.addEventListener("mousedown", (e) => {
      if (e.detail < 2 || !pressed) {
        const r = e.button === 0 && e.target.closest ? e.target.closest("input.has-default") : null;
        pressed = r && !r.disabled ? { r, name: nameOf(r), mark: ed.history.mark() } : null;
        return;
      }
      const r = pressed.r.isConnected ? pressed.r : [...document.querySelectorAll("input.has-default")].find((x) => nameOf(x) === pressed.name);
      if (!r) return;
      e.preventDefault();
      e.stopPropagation();
      if (e.target !== r) { // nor does it press what is there now
        const not = (c) => { c.preventDefault(); c.stopPropagation(); };
        addEventListener("click", not, { capture: true, once: true });
        addEventListener("mouseup", () => setTimeout(() => removeEventListener("click", not, true)), { capture: true, once: true });
      }
      r.focus();
      r.toDefault(pressed.mark);
    }, true);

    document.addEventListener("mousedown", (e) => {
      if (picker && !picker.pop.contains(e.target) && !(picker.field.closest(".ctl") || picker.field).contains(e.target)) F.closePicker();
    });
    // a list closes when the inspector scrolls or re-renders under it
    document.addEventListener("scroll", (e) => { if (!(picker && picker.pop.contains(e.target))) F.closePicker(); }, true);
    addEventListener("resize", F.closePicker);
    return F;
  };
})(window);
