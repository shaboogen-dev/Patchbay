/*
 * Shared editor core: the preview surface. It holds what the target draws, at a zoom, with rulers, guide lines
 * and a screenshot over it to compare. What is shown (`show`) and the zoom are kept with the work.
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;
  const { $, el, draw } = EC;

  /** The view zoom's steps. */
  const VIEW = [0.25, 0.33, 0.5, 0.67, 0.75, 0.9, 1, 1.1, 1.25, 1.5, 1.75, 2, 2.5, 3, 4];

  EC.surface = (ed) => {
    const t = ed.target;
    const box = $("preview"), wrap = $("preview-wrap"), stage = $("stage"), note = $("stage-note");

    const sf = {
      zoom: t.zoom.initial,
      show: Object.fromEntries(t.show.map(([k, , , on]) => [k, !!on])),
      overlay: { src: null, opacity: 0.5, x: 0, y: 0 }, // not kept between visits
      origin: [0, 0], // where the overlay starts, in screen px from the wrap's corner
      following: !!t.zoom.follow, // at the zoom that fits the window, until another is chosen
      hover: null, // the path of the node under the mouse

      /** Empties the preview; with nothing to draw, takes no room. */
      clear(nothing) {
        box.innerHTML = "";
        if (nothing) { note.textContent = ""; wrap.style.width = wrap.style.height = "0"; }
      },
      note(text) { note.textContent = text; },

      /** `node` in a frame with room around it: {top, right, bottom, left}, scaled with it. */
      frame(node, margin) {
        const f = el("div", "pv-frame");
        f.style.padding = `${margin.top}px ${margin.right}px ${margin.bottom}px ${margin.left}px`;
        f.append(node);
        box.append(f);
        f.margin = margin;
        return f;
      },

      /**
       * Draws the frame scaled by the zoom (1 for a target that draws at the zoom itself) times the view zoom, and gives
       * it its room on the stage.
       */
      place(frame, scale) {
        sf.base = scale === undefined ? sf.zoom : scale;
        const s = sf.base * sf.view();
        box.style.transform = `scale(${s})`;
        const w = frame.offsetWidth, h = frame.offsetHeight;
        wrap.style.width = w * s + "px";
        wrap.style.height = h * s + "px";
        sf.origin = [frame.margin.left * s, frame.margin.top * s];
      },

      /**
       * The view zoom (target.zoom.view): the editor's own magnification over the target's zoom, which stays as it is
       * (Framework: Shell: Bitwig's UI scale). Everything on the stage is measured as drawn, so guides and figures hold.
       */
      view: () => (t.zoom.view && ed.viewZoom ? ed.viewZoom.get() : 1),
      /** Sets the view zoom, between 25% and 400%; `at` (a pointer event) stays over the same point of the drawing. */
      setView(v, at) {
        v = Math.max(VIEW[0], Math.min(VIEW[VIEW.length - 1], Math.round(v * 100) / 100));
        if (v === sf.view()) return;
        anchored(at, () => { ed.viewZoom.set(v); sf.syncView(); ed.renderPreview(); });
      },
      stepView(d, at) {
        const v = sf.view(), next = d > 0 ? VIEW.find((z) => z > v + 1e-6) : VIEW.filter((z) => z < v - 1e-6).pop();
        if (next) sf.setView(next, at);
      },
      /** The largest view zoom, in steps of 5%, at which the whole drawing fits the stage. */
      fitView() {
        const f = box.firstElementChild;
        if (!f) return;
        const [aw, ah] = room(), b = sf.base || 1;
        sf.setView(Math.floor(Math.min(aw / (f.offsetWidth * b), ah / (f.offsetHeight * b)) * 20) / 20);
        stage.scrollLeft = stage.scrollTop = 0;
      },
      syncView() { if ($("view-pct")) $("view-pct").textContent = Math.round(sf.view() * 100) + "%"; },

      setZoom(z) {
        sf.following = false;
        sf.zoom = z;
        sf.sync();
        ed.renderPreview();
        ed.save();
      },

      /** The zoom that fits the window again (target.zoom.follow), kept to as it changes. */
      follow() {
        sf.following = true;
        ed.renderPreview();
        ed.save();
      },

      /** The next of the target's zooms up (1) or down (-1). */
      stepZoom(d) {
        const all = t.zoom.values.map((z) => z[0]), next = d > 0 ? all.find((z) => z > sf.zoom) : all.filter((z) => z < sf.zoom).pop();
        if (next) sf.setZoom(next);
      },

      /** The largest zoom, in steps of 5% between the target's least and greatest, at which a frame of w x h units fits the stage. */
      fit(w, h) {
        const [aw, ah] = room();
        const all = t.zoom.values.map((z) => z[0]).sort((a, b) => a - b);
        const z = Math.floor(Math.min(aw / w, ah / h) * 20) / 20;
        sf.setZoom(Math.max(all[0], Math.min(all[all.length - 1], z)));
      },

      /**
       * Rulers along `host` (a positioned element), from its top left: {width, height, extra: [x, y] (past the end),
       * left and top (the rulers' places), step, major, unit (px per unit: 1), mark: {x, y, w, h} (an extent shown on
       * them)}. The width is marked at its end.
       */
      rulers(host, o) {
        const u = o.unit || 1, [ex, ey] = o.extra || [0, 0];
        const ticks = (ruler, length, side) => {
          for (let v = 0; v <= length; v += o.step) {
            const big = v % o.major === 0;
            const e = draw.box(big ? "tick big" : "tick", `${side}:${v * u}px`);
            if (big && (ex || Math.abs(v - o.width) >= o.major / 2 || side !== "left")) e.textContent = String(v); // not under the width's own mark
            ruler.append(e);
          }
        };
        const across = draw.box("pv-ruler pv-ruler-x", `width:${(o.width + ex) * u}px;` + (o.top === undefined ? "" : `top:${o.top}px;`));
        ticks(across, o.width + ex, "left");
        const mark = draw.box("pv-ruler-mark", `left:${o.width * u}px`);
        mark.textContent = EC.fmt(o.width);
        across.append(mark);
        const down = draw.box("pv-ruler pv-ruler-y" + (o.top === undefined ? "" : " placed"), `height:${(o.height + ey) * u}px;left:${o.left}px`);
        ticks(down, o.height + ey, "top");
        if (o.mark) {
          across.prepend(draw.box("pv-ruler-sel", `left:${o.mark.x * u}px;width:${o.mark.w * u}px`));
          down.prepend(draw.box("pv-ruler-sel", `top:${o.mark.y * u}px;height:${o.mark.h * u}px`));
        }
        host.append(across, down);
      },

      /**
       * Horizontal guide lines across `host`: lines [{y, text, cls}] (cls: "", "hover", "align", "align target",
       * with "key" for a main edge). Their labels are in a column at `labelX`, right of the host (`width` wide) and
       * never over it, joined to their lines by a faint lead.
       */
      guides(host, lines, { width, labelX }) {
        for (const g of host.querySelectorAll(".pv-guide, .pv-guide-label, .pv-guide-lead")) g.remove();
        for (const l of lines) host.append(draw.box("pv-guide " + l.cls + (l.key ? " key" : ""), `top:${l.y}px`));
        const labels = lines.slice().sort((a, b) => a.y - b.y);
        const at = EC.geo.spread(labels.map((l) => l.y), 8);
        labels.forEach((l, i) => {
          host.append(draw.box("pv-guide-lead " + l.cls, `left:${width}px;width:${labelX - width}px;top:${l.y}px`));
          const e = draw.box("pv-guide-label " + l.cls, `left:${labelX}px;top:${at[i]}px`);
          e.textContent = l.text;
          host.append(e);
        });
      },

      /** A screenshot over the preview, at its own pixels. */
      renderOverlay() {
        const old = wrap.querySelector(".pv-overlay");
        if (old) old.remove();
        const o = sf.overlay;
        if (!o.src) return;
        const img = el("img", "pv-overlay");
        img.src = o.src;
        img.style.opacity = String(o.opacity);
        img.style.left = sf.origin[0] + o.x + "px";
        img.style.top = sf.origin[1] + o.y + "px";
        wrap.append(img);
      },
      clearOverlay() {
        sf.overlay.src = null;
        $("overlay-tools").hidden = true;
        sf.renderOverlay();
      },

      /** The controls show the state (after it was restored). */
      sync() {
        const zoom = $("zoom"), own = zoom.querySelector("[data-own]"); // a zoom that isn't one of the list's
        if (own) own.remove();
        zoom.value = String(sf.zoom);
        if (zoom.selectedIndex < 0) {
          const o = new Option(Math.round(sf.zoom * 100) + "%", sf.zoom, false, true);
          o.dataset.own = "";
          zoom.prepend(o);
        }
        for (const [k] of t.show) $("g-" + k).checked = !!sf.show[k];
        sf.syncView();
      },

      /** The innermost element drawn for `path` (elements carry their node's path in data-path). */
      nodeAt(path, within) {
        const p = EC.path.text(path);
        const all = [...box.querySelectorAll((within || "") + " [data-path]")].filter((n) => n.dataset.path === p);
        return all[all.length - 1] || null;
      },
    };

    /** The stage's room for the drawing: its size less its padding and what else stands on it (the note). */
    function room() {
      const cs = getComputedStyle(stage);
      const aw = stage.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
      const others = [...stage.children].filter((e) => e !== wrap).reduce((n, e) => { const m = getComputedStyle(e); return n + e.offsetHeight + parseFloat(m.marginTop) + parseFloat(m.marginBottom); }, 0);
      return [aw, stage.clientHeight - parseFloat(cs.paddingTop) - parseFloat(cs.paddingBottom) - others];
    }
    /** Runs `fn` (a zoom) and scrolls the stage so the point under the pointer `e` stays under it. */
    function anchored(e, fn) {
      if (!e || !EC.isNum(e.clientX)) return fn();
      const r = wrap.getBoundingClientRect(), fx = r.width ? (e.clientX - r.left) / r.width : 0, fy = r.height ? (e.clientY - r.top) / r.height : 0;
      fn();
      const n = wrap.getBoundingClientRect();
      stage.scrollLeft += n.left + fx * n.width - e.clientX;
      stage.scrollTop += n.top + fy * n.height - e.clientY;
    }

    // ---------- events ----------

    $("zoom").addEventListener("change", (e) => sf.setZoom(parseFloat(e.target.value)));
    if (t.zoom.wheel || t.zoom.view) stage.addEventListener("wheel", (e) => { // around the pointer
      if (!e.ctrlKey && !e.metaKey) return;
      e.preventDefault();
      if (t.zoom.view) sf.stepView(e.deltaY < 0 ? 1 : -1, e);
      else anchored(e, () => sf.stepZoom(e.deltaY < 0 ? 1 : -1));
    }, { passive: false });
    for (const [k] of t.show) $("g-" + k).addEventListener("change", (e) => { sf.show[k] = e.target.checked; ed.renderPreview(); ed.save(); });

    // a node's drawn elements carry its path in data-path: click selects it, a drag can be dropped on it
    const under = (e) => e.target.closest("[data-path]");
    if (!t.canvas) box.addEventListener("click", (e) => {
      const n = under(e);
      if (n) ed.pick(ed.nodeOf(EC.path.parse(n.dataset.path)), e);
    });
    const entry = () => !!(ed.dragged && ed.dragged.path && ed.canvas && ed.canvas.entryOf && ed.canvas.entryOf(ed.dragged.path)); // a band, column or row: moved in the Outline only
    box.addEventListener("dragover", (e) => {
      const n = ed.dragged && !entry() && under(e);
      if (!n) return;
      e.preventDefault();
      box.querySelectorAll(".pv-drop").forEach((x) => x.classList.remove("pv-drop"));
      n.classList.add("pv-drop");
    });
    box.addEventListener("drop", (e) => {
      const n = ed.dragged && !entry() && under(e);
      if (!n) return;
      e.preventDefault();
      const what = ed.dragged;
      ed.endDrag();
      t.dropOnPreview(what, EC.path.parse(n.dataset.path), n, e);
    });
    // the hovered node, for its guides
    const hover = (path) => {
      if ((path ? EC.path.key(path) : "") === (sf.hover ? EC.path.key(sf.hover) : "")) return;
      sf.hover = path;
      if (t.hovered) t.hovered();
    };
    box.addEventListener("mouseover", (e) => { const n = e.target.closest(".pv-body [data-path]"); hover(n ? EC.path.parse(n.dataset.path) : null); });
    box.addEventListener("mouseleave", () => hover(null));

    // overlay
    if (t.zoom.follow) new ResizeObserver(() => { if (sf.following && ed.surface && t.zoom.follow() !== sf.zoom) ed.renderPreview(); }).observe(stage);

    if (!$("b-overlay")) return sf;
    const o = sf.overlay;
    $("b-overlay").addEventListener("click", () => $("overlay-input").click());
    $("overlay-input").addEventListener("change", (e) => {
      const f = e.target.files && e.target.files[0];
      e.target.value = "";
      if (!f) return;
      const r = new FileReader();
      r.onload = () => { o.src = r.result; $("overlay-tools").hidden = false; sf.renderOverlay(); };
      r.readAsDataURL(f);
    });
    $("overlay-opacity").addEventListener("input", (e) => { o.opacity = parseFloat(e.target.value); sf.renderOverlay(); });
    $("overlay-x").addEventListener("input", (e) => { o.x = parseFloat(e.target.value) || 0; sf.renderOverlay(); });
    $("overlay-y").addEventListener("input", (e) => { o.y = parseFloat(e.target.value) || 0; sf.renderOverlay(); });
    $("overlay-clear").addEventListener("click", sf.clearOverlay);

    return sf;
  };
})(window);
