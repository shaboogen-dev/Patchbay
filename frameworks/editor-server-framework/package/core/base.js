/*
 * Shared editor core: small helpers, paths, rectangles, browser storage and the page's routes.
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore = root.EditorCore || {};

  EC.isObj = (v) => v !== null && typeof v === "object" && !Array.isArray(v);
  EC.isNum = (v) => typeof v === "number" && isFinite(v);
  /**
   * The narrowest fixed width a layout may have, in layout units: about one standard knob (the user, 5 Dec). Grid:
   * rounded up to whole cells (15).
   */
  EC.MIN_WIDTH = 60;
  EC.has = (o, k) => EC.isObj(o) && Object.prototype.hasOwnProperty.call(o, k);
  EC.$ = (id) => document.getElementById(id);

  /** A number with at most one decimal. */
  EC.fmt = (v) => String(Math.round(v * 10) / 10);

  EC.el = (tag, cls, text) => {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined) e.textContent = text;
    return e;
  };

  /**
   * Runs `fn` (which empties and refills `box`) and puts back the scroll position of `box` and of every scrolling
   * box around it, so a pane drawn again stays where it was.
   */
  EC.keepScroll = (box, fn) => {
    const kept = [];
    for (let n = box; n && n !== document.documentElement; n = n.parentElement) {
      if (n.scrollTop || n.scrollLeft) kept.push([n, n.scrollTop, n.scrollLeft]);
    }
    const out = fn();
    for (const [n, top, left] of kept) { n.scrollTop = top; n.scrollLeft = left; }
    return out;
  };

  EC.button = (text, fn, title, cls) => {
    const b = EC.el("button", cls === undefined ? "small" : cls, text);
    if (title) b.title = title;
    b.addEventListener("click", fn);
    return b;
  };

  /**
   * A window in the middle of the page, over the editor, with its own Done: what is in it applies as it is picked.
   * o: {title, cls, draw(body, win), closed()}. draw fills it, again at every win.redraw() (a change, an undo): the
   * keyboard focus stays on what has the same data-focus and the same place among those with it, else goes to the first
   * with data-focus="home", else to Done. A button pressed keeps its place on screen (the next of its kind is there), so
   * a second click does the same, never another thing. Done and Esc close it. Menus (fields.js) opened from it open above it. Keys
   * stay in it, but for undo, redo and save. The returned win: {el, redraw(), close(), isOpen}.
   */
  EC.openWindow = (o) => {
    const d = EC.el("dialog", "ed-window" + (o.cls ? " " + o.cls : "")), head = EC.el("h2", "", o.title), body = EC.el("div", "ew-body"), foot = EC.el("div", "ew-foot");
    const done = EC.button("Done", () => win.close(), "Close this window (Esc)", "primary");
    head.id = "ew-title";
    d.setAttribute("aria-labelledby", head.id);
    foot.append(done);
    d.append(head, body, foot);
    /** Opens in the middle; after that its top stays, so what is under the pointer moves as little as it can. */
    const place = (middle) => {
      const room = innerHeight - 12 - d.offsetHeight;
      d.style.top = Math.max(12, middle ? Math.round((room + 12) / 2) : Math.min(parseFloat(d.style.top) || 12, room)) + "px";
    };
    const resized = () => place(true);
    const win = {
      el: d, isOpen: true,
      redraw() {
        if (!win.isOpen) return;
        const at = d.contains(document.activeElement) ? document.activeElement : null, kind = at && at.dataset.focus;
        const of = (k) => [...d.querySelectorAll("[data-focus]")].filter((n) => n.dataset.focus === k && !n.disabled), i = kind ? of(kind).indexOf(at) : -1, y = body.scrollTop, was = at ? at.getBoundingClientRect().top : 0;
        body.innerHTML = "";
        o.draw(body, win);
        if (!win.isOpen) return;
        body.scrollTop = y;
        place();
        if (at && d.contains(at)) return;
        const now = kind ? of(kind) : [], next = now[Math.min(i, now.length - 1)];
        (next || of("home")[0] || done).focus({ preventScroll: true });
        if (next) { d.style.top = parseFloat(d.style.top) + was - next.getBoundingClientRect().top + "px"; place(); }
      },
      close() {
        if (!win.isOpen) return;
        win.isOpen = false;
        removeEventListener("resize", resized);
        if (d.open) d.close();
        d.remove();
        if (o.closed) o.closed();
      },
    };
    d.addEventListener("cancel", (e) => { e.preventDefault(); win.close(); });
    d.addEventListener("keydown", (e) => { if (!((e.ctrlKey || e.metaKey) && /^[zys]$/i.test(e.key))) e.stopPropagation(); });
    for (const k of ["copy", "cut", "paste"]) d.addEventListener(k, (e) => e.stopPropagation());
    document.body.append(d);
    d.showModal();
    done.blur(); // (the browser gives it the focus: nothing else is in the window yet)
    win.redraw();
    place(true);
    addEventListener("resize", resized);
    return win;
  };

  // ---------- questions ----------

  let last = null; // the last question asked, until it is answered
  /** Whether a question is open or waits for its turn. */
  EC.asking = () => !!last;
  /** Waits until no question is open: what arrives meanwhile (from Bitwig, a file being read) is applied after its answer. */
  EC.answered = async () => { while (last) await last.catch(() => null); };
  /**
   * A question over the page: its lines, then a button for each choice ([text, title, value]) and Cancel. Resolves to the
   * value chosen, or null for Cancel and Escape. Enter takes the first choice, unless another button has the focus (Tab).
   * o.back, o.backTitle: the Cancel button's text and title. A line that is an array is a list, which scrolls when long: each entry a
   * text, or {text, title, cls, on}, a click on which answers Cancel and then calls on(). o.state: a function giving what
   * the answer is about, as text; when that changed while the question was open, the answer counts as Cancel and
   * o.changed() is called. A question asked while another is open waits for its turn. Until it is answered, no key, paste
   * or dropped file reaches the page, and the Enter that opened it doesn't answer it.
   */
  EC.ask = (lines, choices, o = {}) => {
    const q = (last || Promise.resolve()).catch(() => null).then(() => new Promise((done) => {
      const was = o.state ? o.state() : null, d = EC.el("dialog", "ed-ask"), row = EC.el("p", "buttons");
      d.tabIndex = -1; // a click on its text keeps the keys in it
      let open = true, pressed = false; // pressed: a key went down since it opened
      const keys = (e) => {
        e.stopImmediatePropagation();
        if (e.type === "keydown" && !e.repeat) pressed = true;
        if (e.type === "keydown" && e.key === "Enter" && !e.repeat && !(d.contains(e.target) && e.target.closest("button"))) { e.preventDefault(); return buttons[0].click(); } // also after a click on its text or its list
        if (!pressed || e.repeat || ((e.ctrlKey || e.metaKey) && !/^[ac]$/i.test(e.key)) || (!d.contains(e.target) && e.key !== "Escape" && e.key !== "Tab")) e.preventDefault();
      };
      const clip = (e) => { e.stopImmediatePropagation(); if (!d.contains(e.target) || e.type !== "copy") e.preventDefault(); };
      const files = (e) => { e.stopImmediatePropagation(); e.preventDefault(); if (e.dataTransfer && e.type === "dragover") e.dataTransfer.dropEffect = "none"; };
      const hold = [...["keydown", "keypress", "keyup"].map((n) => [n, keys]), ...["copy", "cut", "paste"].map((n) => [n, clip]), ...["dragenter", "dragleave", "dragover", "drop"].map((n) => [n, files])];
      const end = (v) => {
        if (!open) return;
        open = false;
        if (last === q) last = null;
        for (const [n, f] of hold) removeEventListener(n, f, true);
        if (d.open) d.close();
        d.remove();
        if (v !== null && o.state && o.state() !== was) { if (o.changed) o.changed(); v = null; }
        done(v);
      };
      const listed = (list) => {
        const ul = EC.el("ul", "ask-list");
        for (const p of list) {
          const li = EC.el("li", "", typeof p === "string" ? p : undefined);
          if (typeof p !== "string") li.append(EC.button(p.text, () => { end(null); p.on(); }, p.title, p.cls || ""));
          ul.append(li);
        }
        if (!ul.querySelector("button")) ul.tabIndex = 0; // the arrow keys scroll it
        return ul;
      };
      const buttons = choices.concat([[o.back || "Cancel", o.backTitle || "Nothing changes", null]]).map(([text, title, v]) => EC.button(text, () => end(v), title));
      row.append(...buttons);
      d.append(...lines.map((x) => (Array.isArray(x) ? listed(x) : EC.el("p", "", x))), row);
      d.addEventListener("cancel", (e) => { e.preventDefault(); end(null); });
      d.addEventListener("close", () => end(null));
      for (const [n, f] of hold) addEventListener(n, f, true);
      document.body.append(d);
      d.showModal();
      buttons[0].focus();
    }));
    last = q;
    q.catch(() => { if (last === q) last = null; });
    return q;
  };

  EC.esc = (t) => String(t).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);

  /**
   * Paths. Every node of an editor's document is named by its path: an array of keys from the document's root
   * (["columns", 0, "items", 2]). The empty path is the root (the panel or the device itself).
   */
  EC.path = {
    key: (p) => p.join("/"),
    same: (p, q) => p.length === q.length && p.every((k, i) => k === q[i]),
    startsWith: (p, q) => q.length <= p.length && q.every((k, i) => p[i] === k),
    parse: (text) => JSON.parse(text),
    text: (p) => JSON.stringify(p),
  };

  // ---------- rectangles (for guides and measuring), in the units of an element drawn at any CSS scale ----------

  EC.geo = {
    /** Screen pixels per unit of `el` (1 CSS px of its own = 1 unit). */
    scale: (el) => el.getBoundingClientRect().height / el.offsetHeight || 1,

    /** `el`'s rectangle in `host`'s units, from its top left. */
    rect(el, host) {
      const s = EC.geo.scale(host), r = el.getBoundingClientRect(), h = host.getBoundingClientRect();
      return { x: (r.left - h.left) / s, y: (r.top - h.top) / s, w: r.width / s, h: r.height / s };
    },

    /** Screen y to `host`'s units, for things inside `inner`, which `host` draws zoomed by `zoom` from its top. */
    yIn(host, inner, zoom) {
      const h = host.getBoundingClientRect(), i = inner.getBoundingClientRect(), s = EC.geo.scale(host);
      return (y) => (i.top - h.top) / s + (y - i.top) / (s * zoom);
    },

    /** A rectangle's edges across (top, centre, bottom) or along (left, centre, right): [{name, at}]. */
    edges(r, along) {
      const [a, len, names] = along ? [r.x, r.w, ["left", "centre", "right"]] : [r.y, r.h, ["top", "centre", "bottom"]];
      return names.map((name, i) => ({ name, at: a + (len * i) / 2 }));
    },

    /** The rectangle around all of `rects`. */
    bounds(rects) {
      const x = Math.min(...rects.map((r) => r.x)), y = Math.min(...rects.map((r) => r.y));
      return { x, y, w: Math.max(...rects.map((r) => r.x + r.w)) - x, h: Math.max(...rects.map((r) => r.y + r.h)) - y };
    },

    /** Label positions for `wanted`, in the order given, each at least `gap` after the one before. */
    spread(wanted, gap) {
      let next = -Infinity;
      return wanted.map((w) => { const at = Math.max(w, next); next = at + gap; return at; });
    },
  };

  // ---------- browser storage (kept between visits; nothing kept when it is unavailable) ----------

  EC.store = (key) => ({
    load() {
      try { return JSON.parse(localStorage.getItem(key) || "null"); } catch (e) { return null; }
    },
    save(o) {
      try { localStorage.setItem(key, JSON.stringify(o)); } catch (e) { /* storage unavailable */ }
    },
  });

  // ---------- routes (Framework: Editor Server) ----------

  const answer = (r) => r.json().then((json) => ({ ok: r.ok, status: r.status, json }));
  EC.api = {
    /** GET api/<path>: {ok, status, json}; rejects when the server doesn't answer. */
    get: (path) => fetch("api/" + path).then(answer),
    /** POST api/<path> with a JSON text or an object. */
    post: (path, body) => fetch("api/" + path, { method: "POST", headers: { "Content-Type": "application/json" }, body: typeof body === "string" ? body : JSON.stringify(body) }).then(answer),
  };

  /**
   * The menu row (fields.openMenu's) that shows the folder a mod keeps its saved files in, worded alike in every editor:
   * "Open layouts folder" for what = "layouts". `route` is one the mod declared with Routes.folder: the server opens
   * its own fixed folder; nothing about the folder is sent from here. `say(text)` shows a message (ed.toast).
   */
  EC.folderRow = (what, route, say, opts) => ["Open " + what + " folder", () => EC.api.post(route, {})
    .then((r) => { if (!r.ok) say((r.json && r.json.error) || `The ${what} folder couldn't be opened`); })
    .catch(() => say("Bitwig doesn't answer: is it still running?")),
  `Show the folder your saved ${what} are in, in the system's file manager`, opts || {}];
})(window);
