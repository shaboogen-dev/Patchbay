/*
 * Shared editor core: the outline, the parameter list, the problems and the JSON tab.
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;
  const { $, el } = EC;

  // ---------- outline ----------

  /**
   * target.outline(): {empty: html} or {rows, note (a line under them)}. A row: {path, kind, name, badge, draggable, kids}. `kids` (rows, and
   * {zone: path} where something can be dropped at the end of a container) makes an indented block under it, which its
   * handle (the triangle before it) folds away and opens again; Alt+click on a handle does the same to everything under
   * it. A row can also have: swatch (a colour's CSS, or null), dim (muted: not set), mark ([class, title]: a dot after
   * the name, as "set" or "unsaved"), title (its tooltip), heading (a group's name: a click folds it), open (kept
   * open, as while searching), shut (folded away until it is opened). No kind: no column for one. A row folded away while something under it is selected (from the preview, say) opens again. Folding is the
   * page's alone: nothing in the layout changes.
   */
  EC.outline = (ed) => {
    const box = $("outline");
    const folded = new Set(); // the keys of the rows folded away
    const met = new Set(); // the rows with `shut` drawn before: from then on they are as the user left them
    let opened = false; // the selection changed since the last drawing: rows holding it open again

    /** Whether a row, or anything under it, is selected. */
    const holds = (r) => !r.zone && (ed.isSelected(r.path) || (r.kids || []).some(holds));
    /** Every key under a row, itself included. */
    const keysOf = (r, out) => { if (r.zone) return out; if (r.kids) { out.push(EC.path.key(r.path)); r.kids.forEach((k) => keysOf(k, out)); } return out; };

    const rowOf = (r) => {
      const level = ed.levels.get(EC.path.key(r.path));
      const e = el("div", "on-row" + (ed.isSelected(r.path) ? " sel" : "") + (level ? " " + level : ""));
      e.dataset.path = EC.path.text(r.path);
      e.title = r.title !== undefined ? r.title : [r.kind, r.name, r.badge].filter((x) => x !== undefined && x !== null && x !== "").join(" "); // in full, when the row cuts it short
      if (r.dim) e.classList.add("dim");
      const fold = el("span", "on-fold");
      if (r.kids && r.kids.some((k) => !k.zone)) {
        const shut = !r.open && folded.has(EC.path.key(r.path));
        fold.classList.add(shut ? "shut" : "open"); // the triangle is the stylesheet's: the row's text stays its own
        fold.title = (shut ? "Open" : "Fold away") + " what is under it (Alt+click: everything under it too)";
        if (r.heading) e.classList.add("heading");
        (r.heading ? e : fold).addEventListener("click", (ev) => {
          ev.stopPropagation();
          const keys = ev.altKey ? keysOf(r, []) : [EC.path.key(r.path)];
          for (const k of keys) { if (shut) folded.delete(k); else folded.add(k); }
          render();
        });
      }
      e.append(fold);
      if (r.kind !== undefined) e.append(el("span", "kind", r.kind));
      if (r.swatch !== undefined) { const s = el("span", "on-swatch" + (r.swatch ? "" : " none")); if (r.swatch) s.style.setProperty("--c", r.swatch); e.append(s); }
      e.append(el("span", "name", r.name));
      if (r.mark) { const m = el("span", "on-mark " + r.mark[0]); m.title = r.mark[1]; e.append(m); }
      if (r.badge) e.append(el("span", "badge muted", r.badge));
      if (r.draggable) {
        e.draggable = true;
        e.addEventListener("dragstart", (ev) => ed.startDrag(ev, { path: r.path }, "node"));
      }
      return e;
    };
    const into = (host, rows) => {
      for (const r of rows) {
        if (r.zone) {
          const z = el("div", "on-zone");
          z.dataset.path = EC.path.text(r.zone);
          z.dataset.into = "1";
          host.append(z);
          continue;
        }
        if (r.shut && !met.has(EC.path.key(r.path))) { met.add(EC.path.key(r.path)); folded.add(EC.path.key(r.path)); }
        if (r.kids && opened && folded.has(EC.path.key(r.path)) && r.kids.some(holds)) folded.delete(EC.path.key(r.path));
        host.append(rowOf(r));
        if (!r.kids || (!r.open && folded.has(EC.path.key(r.path)))) continue;
        const kids = el("div", "on-children");
        into(kids, r.kids);
        host.append(kids);
      }
    };

    const targetOf = (e) => e.target.closest(".on-row, .on-zone");
    /** Whether a drop on `t` goes inside it: always for a zone; else as the target says, by where on the row it is. */
    const goesInto = (t, e) => {
      if (t.dataset.into) return true;
      const r = t.getBoundingClientRect();
      return ed.target.dropsInto(ed.dragged, EC.path.parse(t.dataset.path), (e.clientY - r.top) / r.height);
    };
    box.addEventListener("click", (e) => {
      const r = e.target.closest(".on-row");
      if (r) ed.pick(EC.path.parse(r.dataset.path), e);
    });
    // A band, column or row dragged (the layout model's entries, canvas.js), here in the core for every builder: onto
    // another of its kind, it goes before it (after it on its lower half), in the same parent or another (a row into
    // another column, a column into another band, in this container or another one); onto a column (a row) or a band
    // (a column), at its end; onto a group or a page, at the end of its last column (a row) or band (a column). A view
    // not shown (target.across: another page, the Inspector) is shown, and it goes there. One undo step.
    const entryDragged = () => (ed.dragged && ed.dragged.path && ed.canvas && ed.canvas.entryOf && ed.canvas.entryOf(ed.dragged.path) ? ed.dragged.path : null);
    const lowerHalf = (t, e) => { if (t.dataset.into) return false; const r = t.getBoundingClientRect(); return (e.clientY - r.top) / r.height > 0.5; };
    /** Where the dragged entry would go: {why}, {same}, {reorder, target, after}, {to}, or {across} (a view not shown: checked once it is). */
    const entryPlan = (t, e) => {
      const path = EC.path.parse(t.dataset.path), acr = ed.target.across ? ed.target.across(path, entryDragged()) : null;
      if (acr) return acr.why ? { why: acr.why } : { across: acr };
      return ed.canvas.spot(entryDragged(), path, lowerHalf(t, e));
    };
    /** Into its parent at the end (a column, a band, a group, a page), or beside the entry it is on. */
    const markOf = (plan, t, e) => (t.dataset.into || (plan.to && plan.to.at === null) || (plan.across && plan.across.into) ? "drop-into" : lowerHalf(t, e) ? "drop-after" : "drop-before");
    const clearMarks = () => box.querySelectorAll(".drop-before, .drop-into, .drop-after").forEach((n) => n.classList.remove("drop-before", "drop-into", "drop-after"));
    /** A move as one edit: fn returns the moved entry's path, or {why} (then what it changed is put back, and the edit leaves no step). */
    const moved = (fn) => {
      const was = JSON.stringify(ed.target.doc());
      let why = null;
      ed.edit(() => {
        const r = fn();
        if (r && r.why) { why = r.why; ed.target.setDoc(JSON.parse(was)); return; }
        if (ed.target.sectionsMoved) ed.target.sectionsMoved();
        if (Array.isArray(r)) ed.select(r, true);
      });
      if (why) ed.toast("Can't move it there: " + why);
    };
    box.addEventListener("dragover", (e) => {
      const t = targetOf(e);
      if (!t || !ed.dragged) return;
      e.preventDefault();
      clearMarks();
      if (entryDragged()) { const plan = entryPlan(t, e); if (!plan.why && !plan.same) t.classList.add(markOf(plan, t, e)); return; } // marked only where it can go
      t.classList.add(goesInto(t, e) ? "drop-into" : "drop-before");
    });
    box.addEventListener("dragleave", (e) => { const t = targetOf(e); if (t) t.classList.remove("drop-before", "drop-into", "drop-after"); });
    box.addEventListener("drop", (e) => {
      const t = targetOf(e);
      if (!t || !ed.dragged) return;
      e.preventDefault();
      const src = entryDragged();
      if (src) {
        const plan = entryPlan(t, e), after = lowerHalf(t, e), C = ed.canvas;
        ed.endDrag();
        if (plan.same) return;
        if (plan.why) return ed.toast("Can't move it there: " + plan.why);
        if (plan.reorder) return ed.edit(() => { C.moveEntry(src, plan.target, plan.after); if (ed.target.sectionsMoved) ed.target.sectionsMoved(); }, plan.reorder.path);
        if (plan.to) return moved(() => C.moveInto(src, plan));
        return moved(() => { // another view: lifted here, then that view is shown and it goes there
          const parcel = C.take(src);
          if (parcel.why) return parcel;
          plan.across.show();
          const spot = C.spotFor({ kind: parcel.kind }, null, plan.across.path, after);
          if (spot.why || !spot.to) return { why: spot.why || "it can't go there" };
          return C.place(parcel, spot.to);
        });
      }
      const path = EC.path.parse(t.dataset.path), inside = goesInto(t, e), what = ed.dragged;
      ed.endDrag();
      ed.target.drop(what, path, inside);
    });

    let shown = null; // the selection last drawn
    const find = $("outline-filter"), which = $("outline-which");
    if (find) for (const [i, type] of [[find, "input"], [which, "change"]]) i.addEventListener(type, () => render());
    /** The search cleared, and the choices of the tab shown (target.outlineFilter). */
    const narrow = () => {
      if (!find) return;
      const list = ed.target.outlineFilter.choices(ed.side) || [];
      find.value = "";
      which.innerHTML = "";
      for (const [v, text] of list) which.add(new Option(text, v));
      $("outline-find").hidden = !list.length;
    };
    const render = () => {
        const now = JSON.stringify(ed.selection);
        opened = now !== shown;
        EC.keepScroll(box, () => {
          box.innerHTML = "";
          const o = ed.target.outline(find ? find.value.trim().toLowerCase() : "", which ? which.value : ""), last = ed.target.source;
          if (o.rows) into(box, o.rows);
          else box.innerHTML = `<div class="empty-note">${o.empty}</div>`;
          if (o.note) box.append(el("div", "empty-note", o.note));
          box.append(rowOf(last ? { path: ed.JSON_PATH, kind: last.kind, name: last.name, badge: last.badge } : { path: ed.JSON_PATH, kind: "json", name: "JSON", badge: "the saved file" })); // the core's, always last, also with no rows
        });
        opened = false;
        // A new selection (from the canvas, say) is scrolled to, only as far as needed.
        if (now !== shown) { shown = now; reveal(); }
    };
    /** The selected row in view. In a pane that isn't showing, it waits for the pane to open (editor.js calls this then). */
    const reveal = () => {
      const s = box.querySelector(".on-row.sel");
      if (!s || !s.offsetWidth) return;
      s.scrollIntoView({ block: "nearest" });
      // Not left under the heading, which stays at the top of the pane.
      const pane = box.parentElement, head = pane && pane.querySelector(":scope > h2");
      if (head && getComputedStyle(head).position === "sticky") {
        const under = head.getBoundingClientRect().bottom - s.getBoundingClientRect().top;
        if (under > 0) pane.scrollTop -= under;
      }
    };
    return { render, folded, narrow, reveal };
  };

  // ---------- parameters ----------

  /**
   * target.params(filter, which): {name, empty: html} or {name, rows}; `name` is what the list is of. A row: {key, index,
   * name, value, range, tags: [[class, text, title]], used, title, payload (what a drag carries), quick: [title, fn]
   * (a + on hover), more: () => element (shown when the row is open)}. Without an index a row is plain: no line
   * between rows, the tags beside the range. A group: {group: key, name, index, note,
   * tags, title, button: [text, title, fn] (or buttons: a list of them), sub (a lesser heading), shut (closed until opened), open (kept open, as
   * while searching), rows}.
   */
  EC.params = (ed) => {
    const box = $("params"), filter = $("param-filter"), which = $("param-which");
    const open = new Set(); // rows' keys
    const groups = {}; // group key: opened or closed by hand

    const tagsOf = (host, tags) => {
      for (const [cls, text, title] of tags || []) {
        const s = el("span", "tag " + cls, text);
        s.title = title || "";
        host.append(s);
      }
    };
    const rowOf = (p) => {
      const d = el("div", "param" + (p.used ? " used" : "") + (p.index === undefined ? " plain" : ""));
      if (p.title) d.title = p.title;
      if (p.payload) {
        d.draggable = true;
        d.addEventListener("dragstart", (e) => ed.startDrag(e, p.payload, "param"));
      }
      const top = el("div", "ptop");
      if (p.index !== undefined) top.append(el("span", "pidx", p.index));
      top.append(el("span", "pname", p.name), el("span", "ptext", p.value));
      if (p.quick) top.append(EC.button("+", (e) => { e.stopPropagation(); p.quick[1](); }, p.quick[0], "small pquick"));
      const tags = el(p.index === undefined ? "span" : "div", "ptags"), range = el("div", "prange", p.range);
      tagsOf(tags, p.tags);
      d.append(top, range);
      if (p.index === undefined) { if (p.tags && p.tags.length) range.append(tags); } else d.append(tags);
      if (p.more && open.has(p.key)) d.append(p.more());
      d.addEventListener("click", (e) => {
        if (e.target.closest("button")) return;
        if (open.has(p.key)) open.delete(p.key); else open.add(p.key);
        P.render();
      });
      return d;
    };
    const into = (host, rows) => {
      for (const r of rows) {
        if (r.group === undefined) { host.append(rowOf(r)); continue; }
        const isOpen = r.open || (groups[r.group] === undefined ? !r.shut : groups[r.group]);
        const g = el("div", "pgroup" + (r.sub ? " lesser" : "")), h = el("div", "pghead");
        if (r.title) h.title = r.title;
        h.append(el("span", "tw", isOpen ? "▾" : "▸"));
        if (r.index !== undefined) h.append(el("span", "pidx", r.index));
        h.append(el("span", "pgname", r.name));
        if (r.note) h.append(el("span", "muted", r.note));
        tagsOf(h, r.tags);
        const bs = r.buttons || (r.button ? [r.button] : []);
        if (bs.length) h.append(el("span", "grow"), ...bs.map((b) => EC.button(b[0], (e) => { e.stopPropagation(); b[2](); }, b[1])));
        h.addEventListener("click", () => { groups[r.group] = !isOpen; P.render(); ed.save(); });
        g.append(h);
        if (isOpen) into(g, r.rows);
        host.append(g);
      }
    };

    filter.addEventListener("input", () => P.render());
    if (which) which.addEventListener("change", () => P.render());
    const P = {
      open, groups,
      clearFilter() { filter.value = ""; if (which) which.value = ""; },
      render() {
        EC.keepScroll(box, () => {
          box.innerHTML = "";
          const o = ed.target.params(filter.value.trim().toLowerCase(), which ? which.value : "");
          $("sheet-name").textContent = o.name || "";
          if (o.rows) into(box, o.rows);
          else box.innerHTML = `<div class="empty-note">${o.empty}</div>`;
        });
      },
    };
    return P;
  };

  // ---------- problems ----------

  // ---------- the messages drawer: problems at the top, then the messages, newest first ----------

  /**
   * target.problems(): null (no document) or [{level: "error" | "warning" | "info", message, path, where}]. `path`
   * may point deeper than a node, or be null when it can't be gone to; `also`: other nodes it marks; `button`: [label, fn, title], a button on its line; `where` is shown beside it (the path by
   * default). target.noProblems(): what to say when there are none; target.problemCount(errors, warnings): the
   * messages button's count in words, if not the usual.
   */
  /**
   * Like Notification History: a message shows briefly (ed.toast), then stays here until it is cleared, on its own or
   * with Clear all. The document's problems (target.problems) are entries too: at the top, with no clear button; they
   * survive Clear all and go when their cause is fixed. An entry about an item selects it when clicked.
   */
  EC.problems = (ed) => {
    const ul = $("problems"), msgs = $("messages"), drawer = $("drawer");
    const history = []; // {text, level, path, time}, newest first
    const LEVEL = { notice: "note", refused: "refused", done: "done", error: "error", warning: "warning" };
    const clock = (d) => [d.getHours(), d.getMinutes(), d.getSeconds()].map((n) => String(n).padStart(2, "0")).join(":");
    const selectable = (path) => path && (!path.length || ed.exists(path));
    const D = {
      history,
      add(text, level, path) {
        history.unshift({ text, level: level || "notice", path: path ? path.slice() : null, time: new Date() });
        if (history.length > 200) history.length = 200;
        D.render();
      },
      clear(entry) {
        const i = history.indexOf(entry);
        if (i >= 0) history.splice(i, 1);
        D.render();
      },
      clearAll() { history.length = 0; D.render(); },
      get isOpen() { return !drawer.hidden; },
      open(on) {
        drawer.hidden = !on;
        if ($("b-messages")) $("b-messages").classList.toggle("on", !!on);
      },
      render() {
        ul.innerHTML = "";
        const list = ed.problems;
        const count = (level) => (list || []).filter((p) => p.level === level).length;
        const errors = count("error"), warnings = count("warning");
        if (list && !list.length) ul.append(el("li", "ok", ed.target.noProblems()));
        for (const p of list || []) {
          const li = el("li", "problem " + p.level);
          li.append(el("span", "lvl", p.level.toUpperCase()), " ", el("span", "text", p.message), " ", el("span", "where", p.where !== undefined ? p.where : p.path ? p.path.join(".") : "")); // spaced: read the same in the closed drawer
          if (p.button) li.append(EC.button(p.button[0], (e) => { e.stopPropagation(); p.button[1](); }, p.button[2], "small")); // a fix the editor offers
          if (p.path) li.addEventListener("click", () => ed.select(ed.nodeOf(p.path)));
          ul.append(li);
        }
        msgs.innerHTML = "";
        for (const m of history) {
          const li = el("li", "msg " + (LEVEL[m.level] || "note"));
          li.append(el("span", "time", clock(m.time)), " ", el("span", "text", m.text));
          const x = EC.button("×", (e) => { e.stopPropagation(); D.clear(m); }, "Clear this message", "flat small");
          li.append(x);
          if (selectable(m.path)) { li.classList.add("go"); li.title = "Select what it is about"; li.addEventListener("click", () => ed.select(m.path)); }
          msgs.append(li);
        }
        $("no-messages").hidden = history.length > 0;
        $("b-clear-all").disabled = !history.length;
        const btn = $("b-messages"), c = $("msg-count");
        if (!btn) return;
        const n = errors + warnings + history.length;
        c.textContent = String(n); // muted at 0; teal with messages; the error colour while there are problems
        btn.classList.toggle("problems", errors + warnings > 0);
        btn.classList.toggle("has", n > 0 && errors + warnings === 0);
        btn.title = "Messages and problems" + (list ? ": " + (ed.target.problemCount ? ed.target.problemCount(errors, warnings) : `${errors} errors, ${warnings} warnings`) : "") + (history.length ? `, ${history.length} message${history.length === 1 ? "" : "s"}` : "");
      },
    };
    return D;
  };

  // ---------- JSON ----------

  /** target.json(): the document's text. target.applyJson(value): takes an edited one; returns why it can't, or nothing. */
  EC.json = (ed) => {
    if (ed.target.source) { // the target's own files in its place
      ed.target.source.build($("tab-json"));
      return { render() { if (ed.jsonShown() && !$("tab-json").contains(document.activeElement)) ed.target.source.render(); } };
    }
    const text = $("json"), msg = $("json-msg");
    const J = {
      render() {
        if (document.activeElement === text) return;
        text.value = ed.target.json();
        msg.textContent = "";
      },
      /** Shows the text selected, to be copied by hand. */
      show(t) {
        text.value = t;
        ed.showTab("json");
        text.select();
      },
    };
    $("b-json-apply").addEventListener("click", () => {
      let json;
      try { json = JSON.parse(text.value); } catch (e) { msg.textContent = "Not valid JSON: " + e.message; return; }
      const err = ed.target.applyJson(json);
      if (err) { msg.textContent = err; return; }
      text.blur();
      J.render();
      ed.toast("Edited JSON applied");
    });
    return J;
  };
})(window);
