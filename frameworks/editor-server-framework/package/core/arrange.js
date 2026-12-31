/*
 * Shared editor core: the sums behind guides, snapping and the commands for several nodes, on plain rectangles
 * {x, y, w, h} in whole units. No page here. `axis` is "x" or "y". A rectangle may carry its mark, `mx` and `my`: the
 * point of it that stands on centre lines, from its own start (a knob's dial, not the middle of the knob and its label);
 * the middle when left out.
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;
  const LEN = { x: "w", y: "h" }, OTHER = { x: "y", y: "x" };
  const near = (a, b) => Math.abs(a - b) < 1e-6;
  const A = EC.arrange = {};

  // ---------- lines to stand on ----------

  /** Where a rectangle's mark is along an axis, from its start. */
  const mark = (r, axis) => (EC.isNum(r["m" + axis]) ? r["m" + axis] : r[LEN[axis]] / 2);
  A.mark = mark;
  /** A rectangle's edges and centre (its mark) along an axis: [{at, mid}]. Edges stand on edges, centres on centres. */
  const parts = (r, axis) => [{ at: r[axis], mid: false }, { at: r[axis] + mark(r, axis), mid: true }, { at: r[axis] + r[LEN[axis]], mid: false }];
  /** Half a unit apart counts as on a centre line: whole units can't do better. */
  const HALF = 0.5 + 1e-6;
  /** The nearest whole place; half a unit goes to the start (a centre between two units). */
  const down = (v) => Math.ceil(v - 0.5 - 1e-6);

  /**
   * The lines of `others`, of the space they are in and of its sections (`extra`, rectangles that guide like the space):
   * [{at, mid, rects (what stands on it), spaces (the space or sections it is a line of)}]. A space without a size along
   * the axis has none.
   */
  function lines(others, space, axis, extra) {
    const all = [];
    const add = ({ at, mid }, r, isSpace) => {
      let l = all.find((x) => x.mid === mid && near(x.at, at));
      if (!l) all.push(l = { at, mid, rects: [], spaces: [] });
      (isSpace ? l.spaces : l.rects).push(r);
    };
    for (const r of others) for (const part of parts(r, axis)) add(part, r);
    for (const sp of [space].concat(extra || [])) if (sp && EC.isNum(sp[LEN[axis]])) for (const part of parts(sp, axis)) add(part, sp, true);
    return all;
  }

  /** The nodes a rectangle has beside it along an axis: those that share some of its extent across, before and after it, nearest first. */
  function beside(r, others, axis) {
    const b = OTHER[axis], len = LEN[axis], across = others.filter((o) => o[b] < r[b] + r[LEN[b]] && r[b] < o[b] + o[LEN[b]]);
    const end = (o) => o[axis] + o[len];
    return {
      before: across.filter((o) => end(o) <= r[axis]).sort((p, q) => end(q) - end(p)),
      after: across.filter((o) => o[axis] >= end(r)).sort((p, q) => p[axis] - q[axis]),
    };
  }

  /** The gap between the nearest of `list` and the next beyond it: {gap, a, b}; null when there is none. */
  function nextGap(list, axis, after) {
    if (!list.length) return null;
    const len = LEN[axis], a = list[0];
    const b = list.find((o) => (after ? o[axis] > a[axis] + a[len] : o[axis] + o[len] < a[axis]));
    return b ? { a, b, gap: after ? b[axis] - a[axis] - a[len] : a[axis] - b[axis] - b[len] } : null;
  }

  /** The nearest whole place to `raw` among `list`, no further than `reach`; the first of equals. Null when there is none. */
  function closest(list, raw, reach) {
    let best = null;
    for (const p of list) {
      if (!near(p, Math.round(p))) continue; // between two units: it can't stand there
      const v = Math.round(p), d = Math.abs(v - raw);
      if (d <= reach && (best === null || d < Math.abs(best - raw) - 1e-9)) best = v;
    }
    return best;
  }

  // ---------- snapping ----------

  /**
   * Where a rectangle being moved stands along an axis: on a line of the others or of their space, or with equal gaps
   * to its neighbours, when one is within `reach` of it; else on the nearest whole unit. `r`'s own place is where the
   * mouse has it (any number).
   */
  A.move = (r, others, space, axis, reach, extra) => {
    const len = LEN[axis], raw = r[axis], list = [];
    for (const l of lines(others, space, axis, extra)) {
      if (l.mid) list.push(down(l.at - mark(r, axis))); // a centre between two units: as near as whole units go
      else for (const part of [0, r[len]]) list.push(l.at - part);
    }
    const { before, after } = beside(Object.assign({}, r, { [axis]: Math.round(raw) }), others, axis);
    if (before.length && after.length) list.push((before[0][axis] + before[0][len] + after[0][axis] - r[len]) / 2);
    const prev = nextGap(before, axis, false), next = nextGap(after, axis, true);
    if (prev && prev.gap > 0) list.push(prev.a[axis] + prev.a[len] + prev.gap);
    if (next && next.gap > 0) list.push(next.a[axis] - next.gap - r[len]);
    const p = closest(list, raw, reach);
    return p === null ? Math.round(raw) : p;
  };

  /** The size of a rectangle whose end is being dragged: its end snaps as `move` does; `raw` is the size the mouse gives it. */
  A.resize = (r, raw, others, space, axis, reach, extra) => {
    const len = LEN[axis], list = lines(others, space, axis, extra).filter((l) => !l.mid).map((l) => l.at - r[axis]);
    const now = Object.assign({}, r, { [len]: Math.max(1, Math.round(raw)) });
    const { before, after } = beside(now, others, axis);
    const gap = before.length ? r[axis] - before[0][axis] - before[0][len] : 0;
    if (gap > 0 && after.length) list.push(after[0][axis] - gap - r[axis]);
    const next = nextGap(after, axis, true);
    if (next && next.gap > 0) list.push(next.a[axis] - next.gap - r[axis]);
    const p = closest(list.filter((v) => v >= 1), raw, reach);
    return p === null ? Math.max(1, Math.round(raw)) : p;
  };

  /**
   * What a rectangle stands on along an axis: {lines: [{at, from, to}] (from and to: the extent across of everything
   * on it), gaps: [{from, to, across, gap}] (the equal gaps beside it, with where across to draw them)}. `ends`: only
   * its end (a resize).
   */
  A.guides = (r, others, space, axis, ends, extra) => {
    const b = OTHER[axis], len = LEN[axis], blen = LEN[b], out = { lines: [], gaps: [] };
    const mine = parts(r, axis).slice(ends ? 2 : 0);
    for (const l of lines(others, space, axis, extra)) {
      if (!mine.some((m) => m.mid === l.mid && (l.mid ? Math.abs(m.at - l.at) <= HALF : near(m.at, l.at)))) continue;
      const rects = l.rects.concat([r], l.spaces.filter((sp) => EC.isNum(sp[blen])));
      out.lines.push({ at: l.at, from: Math.min(...rects.map((o) => o[b])), to: Math.max(...rects.map((o) => o[b] + o[blen])), section: !l.rects.length && l.spaces.some((sp) => sp !== space) });
    }
    const { before, after } = beside(r, others, axis), seen = [];
    const between = (p, q) => { // p before q
      const from = p[axis] + p[len], to = q[axis], lo = Math.max(p[b], q[b]), hi = Math.min(p[b] + p[blen], q[b] + q[blen]);
      return { from, to, gap: to - from, across: (lo + hi) / 2 };
    };
    const equal = (p, q) => { if (p && q && p.gap > 0 && near(p.gap, q.gap)) for (const g of [p, q]) if (!seen.some((x) => near(x.from, g.from) && near(x.to, g.to))) seen.push(g); };
    const left = before.length ? between(before[0], r) : null, right = after.length ? between(r, after[0]) : null;
    const prev = nextGap(before, axis, false), next = nextGap(after, axis, true);
    equal(left, right);
    if (!ends) equal(prev && between(prev.b, prev.a), left);
    equal(right, next && between(next.a, next.b));
    out.gaps = seen;
    return out;
  };

  // ---------- commands: each returns the new rectangles, in the order given ----------

  const set = (rects, axis, place) => rects.map((r, i) => Object.assign({}, r, { [axis]: place(r, i) }));

  /** Lines them up along an axis with the rectangle around all of them: at its start (0), centre (0.5) or end (1). Half a unit goes to the start. */
  A.align = (rects, axis, at) => {
    const len = LEN[axis], b = EC.geo.bounds(rects);
    return set(rects, axis, (r) => b[axis] + Math.floor((b[len] - r[len]) * at));
  };

  /**
   * Equal gaps along an axis. The outermost two stay. A remainder that doesn't share out goes to the middle gaps first,
   * one unit each. Items that don't fit between the two have their centres spaced evenly instead, and overlap.
   */
  A.distribute = (rects, axis) => {
    const len = LEN[axis], end = (r) => r[axis] + r[len], n = rects.length;
    if (n < 3) return rects.map((r) => Object.assign({}, r));
    const order = rects.map((_, i) => i);
    const first = order.reduce((a, i) => (rects[i][axis] < rects[a][axis] ? i : a), 0);
    const rest = order.filter((i) => i !== first);
    const last = rest.reduce((a, i) => (end(rects[i]) > end(rects[a]) || (end(rects[i]) === end(rects[a]) && rects[i][axis] > rects[a][axis]) ? i : a), rest[0]);
    const mid = rest.filter((i) => i !== last).sort((i, j) => rects[i][axis] + rects[i][len] / 2 - rects[j][axis] - rects[j][len] / 2 || i - j);
    const room = rects[last][axis] - end(rects[first]) - mid.reduce((s, i) => s + rects[i][len], 0);
    const out = rects.map((r) => Object.assign({}, r));
    if (room < 0) {
      const b = EC.geo.bounds(rects), mark = (r) => r[axis] + r[len] / 2, from = mark(rects[first]), to = mark(rects[last]);
      mid.forEach((i, k) => {
        const at = Math.floor(from + ((to - from) * (k + 1)) / (n - 1) - rects[i][len] / 2);
        out[i][axis] = Math.max(b[axis], Math.min(b[axis] + b[len] - rects[i][len], at));
      });
      return out;
    }
    const gaps = A.share(room, n - 1);
    let at = end(rects[first]);
    mid.forEach((i, k) => { at += gaps[k]; out[i][axis] = at; at += rects[i][len]; });
    return out;
  };

  /** `room` shared into `n` whole gaps: the remainder one each, from the middle out (the first of two as near). */
  A.share = (room, n) => {
    const base = Math.floor(room / n), gaps = Array(n).fill(base), middle = (n - 1) / 2;
    const order = gaps.map((_, i) => i).sort((i, j) => Math.abs(i - middle) - Math.abs(j - middle) || i - j);
    for (let k = 0; k < room - base * n; k++) gaps[order[k]]++;
    return gaps;
  };

  /**
   * Equal gaps along an axis inside a space, both ends included (the first and last don't touch its edges). A remainder
   * that doesn't share out goes to the middle gaps first. When they don't fit, their centres are spaced evenly instead.
   */
  A.spread = (rects, space, axis) => {
    const len = LEN[axis], n = rects.length, out = rects.map((r) => Object.assign({}, r));
    const order = rects.map((_, i) => i).sort((i, j) => rects[i][axis] + rects[i][len] / 2 - rects[j][axis] - rects[j][len] / 2 || i - j);
    const room = space[len] - rects.reduce((s, r) => s + r[len], 0);
    if (room < 0) {
      order.forEach((i, k) => { out[i][axis] = space[axis] + Math.floor((space[len] * (k + 0.5)) / n - rects[i][len] / 2); });
      return out;
    }
    const gaps = A.share(room, n + 1);
    let at = space[axis];
    order.forEach((i, k) => { at += gaps[k]; out[i][axis] = at; at += rects[i][len]; });
    return out;
  };

  /**
   * Moves all of them together so that the rectangle around them is in the middle of a space (one alone: its mark);
   * half a unit goes to the start, or with `toEnd` to the end (a space that grows with them then grows by that unit,
   * and the gaps come out equal).
   */
  A.centre = (rects, space, axis, toEnd) => {
    const b = EC.geo.bounds(rects), len = LEN[axis], near = toEnd ? (v) => Math.floor(v + 0.5 + 1e-6) : down;
    const d = rects.length === 1 ? near(space[axis] + space[len] / 2 - mark(rects[0], axis)) - rects[0][axis] : near(space[axis] + (space[len] - b[len]) / 2) - b[axis];
    return set(rects, axis, (r) => r[axis] + d);
  };

  // ---------- sections: guides that split a container into columns, and a column into rows ----------
  //
  // A container's sections: {columns: [{size, rows: [size, ...]}], lines}. Sizes are weights (1 when left out). A
  // divider stands at the length times the running sum of the weights over their total, rounded to the nearest whole
  // unit, halves up. Bitwig draws the dividers (with `lines`) by the same rule.

  const weight = (v) => (EC.isNum(v) && v > 0 ? v : 1);

  /** The places where `weights` cut a length: [start, ..., length], whole units. */
  A.cuts = (weights, length) => {
    const total = weights.reduce((s, v) => s + weight(v), 0), out = [0];
    let sum = 0;
    for (const v of weights) { sum += weight(v); out.push(Math.floor((length * sum) / total + 0.5)); }
    out[out.length - 1] = length;
    return out;
  };

  /** A whole number above 0, or null: a pinned size. */
  const pinOf = (v) => (EC.isNum(v) && v >= 1 ? Math.round(v) : null);
  A.pinOf = pinOf;

  /**
   * Lengths for a line of sections (the columns across, or one column's rows down) that share `length`: entries
   * [{pin, weight, need, name}]. A pinned one is its pin; the others share what is left by weight (evenly when none is
   * given), each at least its need (what stands in it grows it). {sizes} (whole units, adding up to the length), or
   * {sizes, why} when it can't be done: why in words. What doesn't fit leaves the pins as they are, the others sharing
   * the rest by weight, as the build cuts them; pins that add up to more than the length: the plain split by weight.
   */
  A.lengths = (entries, length, what) => {
    const n = entries.length;
    if (!n) return { sizes: [] };
    const plain = () => { const c = A.cuts(entries.map((e) => e.weight), length); return entries.map((_, i) => c[i + 1] - c[i]); };
    const misfit = (why) => { // what is in them doesn't fit: the sizes asked for all the same
      const open = entries.map((_, i) => i).filter((i) => pinOf(entries[i].pin) === null), c = A.cuts(open.map((i) => entries[i].weight), rest);
      open.forEach((i, k) => { sizes[i] = c[k + 1] - c[k]; });
      return { sizes, why };
    };
    const dim = what === "columns" ? "wide" : "high", noun = what === "columns" ? "width" : "height", less = what === "columns" ? "narrower" : "shorter";
    const one = what.slice(0, -1); // "column", "row", "band"
    const who = (e) => e.who || `what is in ${e.name}`; // the item that needs the most, by name
    const sizes = new Array(n).fill(null);
    let rest = length;
    entries.forEach((e, i) => {
      const p = pinOf(e.pin);
      if (p !== null) { sizes[i] = p; rest -= p; }
    });
    if (rest < 0) return { sizes: plain(), why: `the pinned ${what} add up to ${length - rest}, more than the ${length} there is: unpin a ${one}, or make one ${less}` };
    let free = entries.map((_, i) => i).filter((i) => sizes[i] === null);
    if (!free.length && rest > 0) { sizes[n - 1] += rest; rest = 0; } // all pinned: the last one takes what is left over, so the line still fills its length
    for (let i = 0; i < n; i++) { // a pinned one is the size it is drawn at (the last, when all are pinned, with the rest)
      const e = entries[i], need = Math.ceil(e.need || 0);
      if (sizes[i] !== null && need > sizes[i]) return misfit(e.who
        ? `${e.who} would be ${need} ${dim}, and ${e.name} is pinned at ${sizes[i]}: unpin the ${one}, or make ${e.who} ${less}`
        : `${e.name} is pinned at ${sizes[i]}, and what is in it needs ${need}: unpin the ${one}, or make what is in it ${less}`);
    }
    if (!free.length) return { sizes };
    const needs = free.reduce((s, i) => s + Math.ceil(entries[i].need || 0), 0);
    if (needs > rest) {
      const full = free.filter((i) => entries[i].need > 0), names = full.map((i) => entries[i].name);
      const named = full.every((i) => entries[i].who), items = named ? full.map((i) => entries[i].who) : names;
      const pinned = rest < length; // unpinning helps only where something is pinned; one section alone isn't named
      const where = named && n > 1 ? ` (in ${names.join(" and ")})` : "", other = pinned ? `, or make another ${one} ${less}` : ""; // in plain words: what is too big, the room left, what to do
      return misfit(full.length > 1
        ? `${items.join(" and ")} need ${needs} ${dim} together${where}, and ${pinned ? `only ${rest} is left for them` : `there is only ${rest}`}: make one of them ${less} first${other}`
        : `${items[0]} ${named ? "is" : "needs"} ${needs} ${dim}${where}, and ${pinned ? `only ${rest} is left for it` : `there is only ${rest}`}: make ${named ? "it" : "what is in it"} ${less} first${other}`);
    }
    for (;;) { // the even split; one that is too small for what is in it is given that, and the others share the rest again
      const c = A.cuts(free.map((i) => entries[i].weight), rest), small = free.filter((i, k) => c[k + 1] - c[k] < Math.ceil(entries[i].need || 0));
      if (!small.length) { free.forEach((i, k) => { sizes[i] = c[k + 1] - c[k]; }); break; }
      for (const i of small) { sizes[i] = Math.ceil(entries[i].need); rest -= sizes[i]; }
      free = free.filter((i) => !small.includes(i));
      if (!free.length) { sizes[small[small.length - 1]] += rest; break; }
    }
    return { sizes };
  };

  /**
   * A container's sections in a room {x, y, w, h}: {cells: [{x, y, w, h, col, row}], dividers: [{axis, at, from, to,
   * col, index}], why} (axis "x": a line between columns index and index + 1; "y": between rows index and index + 1 of
   * col). A column's `pin` and its rows' `pins` are pinned sizes; the others share what is left by weight. A column's
   * `divider` (a line at its left edge) and its rows' `row_dividers` (true: a line at that row's top, across the
   * column; never on the first row) are lines Bitwig draws: `shown` on the divider. opts: all
   * (one cell for no sections too; without it, nothing for no sections or one column without rows), needs(col, row)
   * ({w, h}: what stands in that section, which it grows to hold). `why` says why the sizes can't be kept (the cells
   * are then cut as A.lengths says).
   */
  A.sections = (spec, room, opts) => {
    const g = opts && EC.isNum(opts.grain) && opts.grain > 1 ? opts.grain : 1;
    if (g > 1) return grained(spec, room, opts, g);
    if (spec && Array.isArray(spec.bands) && spec.bands.length > 1) return bandSections(spec, room, opts || {});
    return gridSections(spec && Array.isArray(spec.bands) ? spec.bands[0] : spec, room, opts);
  };

  /**
   * opts.grain (more than 1): the sections are cut in whole grains of `grain` units (Designer: Grid: a cell, 4 layout
   * units). Pins are in grains, the room is the whole grains it holds, what stands in a section needs the grains it
   * covers; cells and dividers come back in units, from the room's origin.
   */
  function grained(spec, room, opts, g) {
    const n = (v) => (EC.isNum(v) ? Math.floor(v / g + 1e-9) : v);
    const needs = opts.needs ? (i, j, b) => { const m = opts.needs(i, j, b); return m && Object.assign({}, m, { w: Math.ceil((m.w || 0) / g - 1e-9), h: Math.ceil((m.h || 0) / g - 1e-9) }); } : undefined;
    const out = A.sections(spec, { x: 0, y: 0, w: n(room.w), h: n(room.h) }, Object.assign({}, opts, { grain: 1, needs }));
    const X = (v) => (room.x || 0) + v * g, Y = (v) => (room.y || 0) + v * g;
    out.cells = out.cells.map((c) => Object.assign({}, c, { x: X(c.x), y: Y(c.y), w: c.w * g, h: c.h * g }));
    out.dividers = out.dividers.map((d) => Object.assign({}, d, d.axis === "x" ? { at: X(d.at), from: Y(d.from), to: Y(d.to) } : { at: Y(d.at), from: X(d.from), to: X(d.to) }));
    return out;
  }

  // ---------- backgrounds: a colour filling a band, a column or a row ----------
  //
  // A band's and a column's `background`, and a column's `row_backgrounds` (one per row, parallel to `rows`; null or ""
  // for none): a theme colour name or "#rrggbb[aa]", as an item's background. Each fills its section's whole rectangle,
  // the one arrange.sections cuts (the same the dividers stand on). A band's counts only while there are two bands or
  // more (one band is the page's own background).

  /** A background as written: a colour (trimmed text), or null for none. */
  const fillOf = (v) => (typeof v === "string" && v.trim() ? v.trim() : null);
  A.fillOf = fillOf;

  /**
   * The backgrounds of a sections spec in a room, in drawing order: every band's, then every column's, then every row's
   * (a row over its column over its band). [{kind: "band" | "column" | "row", colour, x, y, w, h, band, col, row}]; the
   * rectangles as arrange.sections cuts them (opts as there: grain, needs).
   */
  A.backgrounds = (spec, room, opts) => {
    if (!EC.isObj(spec)) return [];
    const bands = A.bandsOf(spec), many = Array.isArray(spec.bands) && spec.bands.length > 1;
    const any = bands.some((g) => EC.isObj(g) && ((many && fillOf(g.background)) || (Array.isArray(g.columns) && g.columns.some((c) => EC.isObj(c) && (fillOf(c.background) || (Array.isArray(c.row_backgrounds) && c.row_backgrounds.some(fillOf)))))));
    if (!any) return [];
    const cells = A.sections(spec, room, Object.assign({}, opts, { all: true })).cells;
    const union = (cs) => { const x = Math.min(...cs.map((c) => c.x)), y = Math.min(...cs.map((c) => c.y)); return { x, y, w: Math.max(...cs.map((c) => c.x + c.w)) - x, h: Math.max(...cs.map((c) => c.y + c.h)) - y }; };
    const bandCells = (k) => cells.filter((c) => (c.band || 0) === k);
    const out = [], cols = [], rows = [];
    bands.forEach((g, k) => {
      if (!EC.isObj(g)) return;
      const bc = bandCells(k);
      if (!bc.length) return;
      if (many && fillOf(g.background)) out.push(Object.assign({ kind: "band", colour: fillOf(g.background), band: k, col: null, row: null }, union(bc)));
      (Array.isArray(g.columns) ? g.columns : []).forEach((c, i) => {
        if (!EC.isObj(c)) return;
        const cc = bc.filter((x) => x.col === i);
        if (!cc.length) return;
        if (fillOf(c.background)) cols.push(Object.assign({ kind: "column", colour: fillOf(c.background), band: k, col: i, row: null }, union(cc)));
        const list = Array.isArray(c.row_backgrounds) ? c.row_backgrounds : [];
        cc.forEach((x) => { const f = fillOf(list[x.row]); if (f) rows.push(Object.assign({ kind: "row", colour: f, band: k, col: i, row: x.row }, { x: x.x, y: x.y, w: x.w, h: x.h })); });
      });
    });
    return out.concat(cols, rows);
  };

  /**
   * Footprints: what stands at unit precision among things that keep to whole grains (Designer: Grid's Framework:
   * Shell controls among Grid slots). Each rect ({x, y, w, h} in units) is rounded out to whole grains; rects whose
   * rounded areas share a grain, or that touch or overlap themselves (edges and corners count), are one cluster, rounded
   * out again around all of them, until no two clusters share a grain. Returns [{x, y, w, h (in grains), members
   * (indices into rects, ascending)}], top to bottom, then left to right. The build makes one region per cluster (Track B's
   * Java follows this rule exactly).
   */
  A.footprints = (rects, grain) => {
    const g = grain || 1, out = (r) => { const x0 = Math.floor(r.x / g + 1e-9), y0 = Math.floor(r.y / g + 1e-9); return { x: x0, y: y0, w: Math.ceil((r.x + r.w) / g - 1e-9) - x0, h: Math.ceil((r.y + r.h) / g - 1e-9) - y0 }; };
    const touch = (a, b) => a.x <= b.x + b.w && b.x <= a.x + a.w && a.y <= b.y + b.h && b.y <= a.y + a.h;
    const share = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
    let list = rects.map((r, i) => ({ f: out(r), members: [i] }));
    for (let merged = true; merged;) {
      merged = false;
      for (let i = 0; i < list.length && !merged; i++) for (let j = i + 1; j < list.length && !merged; j++) {
        const a = list[i], b = list[j];
        if (!share(a.f, b.f) && !a.members.some((p) => b.members.some((q) => touch(rects[p], rects[q])))) continue;
        const x = Math.min(a.f.x, b.f.x), y = Math.min(a.f.y, b.f.y);
        a.f = { x, y, w: Math.max(a.f.x + a.f.w, b.f.x + b.f.w) - x, h: Math.max(a.f.y + a.f.h, b.f.y + b.f.h) - y };
        a.members = a.members.concat(b.members).sort((p, q) => p - q);
        list.splice(j, 1);
        merged = true;
      }
    }
    return list.map((c) => Object.assign({}, c.f, { members: c.members })).sort((a, b) => a.y - b.y || a.x - b.x || a.members[0] - b.members[0]);
  };

  // ---------- bands: a stack of grids down the container, each with its own columns and rows ----------
  //
  // {bands: [{columns, size, pin, divider}, ...]} in place of {columns}; two or more (one band is written as {columns}).
  // Band heights: weights (`size`) and a pinned height (`pin`) only, as Bitwig cuts them; what is too tall for its band
  // is refused (`why`), never grown into.
  // Inside a band its columns and rows are laid out as above, in the band's rectangle. A band's `divider` is a line
  // at its top, across the container (not on the first). Cells and dividers carry `band` (from 0).

  /** The bands of a sections spec: its `bands`, or the spec itself as the one band. */
  A.bandsOf = (spec) => (spec && Array.isArray(spec.bands) && spec.bands.length ? spec.bands : [spec || {}]);
  function bandSections(spec, room, opts) {
    const out = { cells: [], dividers: [], why: null };
    if (!EC.isNum(room.w) || !EC.isNum(room.h)) return out;
    const bands = spec.bands.map((b) => (EC.isObj(b) ? b : {}));
    const need = (i, j, k) => (opts.needs && opts.needs(i, j, k)) || { w: 0, h: 0 };
    const rowsOf = (c) => (Array.isArray((c || {}).rows) && c.rows.length ? c.rows : [1]);
    const colsOf = (b) => (Array.isArray(b.columns) && b.columns.length ? b.columns : [{}]);
    const tall = (k) => Math.max(0, ...colsOf(bands[k]).map((c, i) => rowsOf(c).reduce((t, _, j) => t + Math.ceil(need(i, j, k).h || 0), 0)));
    const tallest = (k) => { let best = null; colsOf(bands[k]).forEach((c, i) => rowsOf(c).forEach((_, j) => { const n = need(i, j, k); if (n.h && (!best || n.h > best.h)) best = n; })); return best && best.wh; };
    // Heights by pins and weights only, as Bitwig cuts them: a band never grows, and what is too tall for it is refused.
    const down = A.lengths(bands.map((b, k) => ({ pin: b.pin, weight: b.size, need: 0, name: `Band ${k + 1}` })), room.h, "bands");
    out.why = down.why || null;
    if (!out.why) {
      const k = down.sizes.findIndex((v, k) => tall(k) > v);
      if (k >= 0) out.why = (tallest(k) ? `${tallest(k)} would need ${tall(k)} high, and Band ${k + 1} is ${down.sizes[k]} high` : `Band ${k + 1} is ${down.sizes[k]} high, and what is in it needs ${tall(k)}`) +
        `: make the band taller (drag the line above or below it), or make ${tallest(k) || "what is in it"} shorter`;
    }
    const ys = [0];
    down.sizes.forEach((v, k) => ys.push(ys[k] + v));
    bands.forEach((b, k) => {
      const g = gridSections(b, { x: room.x, y: room.y + ys[k], w: room.w, h: ys[k + 1] - ys[k] }, { all: true, needs: (i, j) => need(i, j, k), band: k });
      if (g.why && !out.why) out.why = `in band ${k + 1}, ${g.why}`;
      out.cells.push(...g.cells);
      out.dividers.push(...g.dividers);
      if (k) out.dividers.push({ axis: "y", at: room.y + ys[k], from: room.x, to: room.x + room.w, col: null, band: k, index: k - 1, kind: "band", shown: b.divider === true });
    });
    return out;
  }

  function gridSections(spec, room, opts) {
    opts = opts || {};
    const band = opts.band || 0;
    const out = { cells: [], dividers: [], why: null };
    let cols = spec && Array.isArray(spec.columns) ? spec.columns : [];
    const rows0 = (cols[0] || {}).rows;
    if (!EC.isNum(room.w) || !EC.isNum(room.h)) return out;
    if (!cols.length || (cols.length === 1 && !(Array.isArray(rows0) && rows0.length > 1))) {
      if (!opts.all) return out;
      if (!cols.length) cols = [{}];
    }
    const need = (i, j) => (opts.needs && opts.needs(i, j)) || { w: 0, h: 0 };
    const rowsOf = (c) => (Array.isArray((c || {}).rows) && c.rows.length ? c.rows : [1]);
    const widest = (i, rows) => rows.map((_, j) => need(i, j)).reduce((b, n) => (n.w && (!b || n.w > b.w) ? n : b), null);
    const across = A.lengths(cols.map((c, i) => ({ pin: (c || {}).pin, weight: (c || {}).size, need: Math.max(0, ...rowsOf(c).map((_, j) => need(i, j).w)), who: (widest(i, rowsOf(c)) || {}).ww, name: `Column ${i + 1}` })), room.w, "columns");
    out.why = across.why || null;
    const xs = [0];
    across.sizes.forEach((v, i) => xs.push(xs[i] + v));
    cols.forEach((c, i) => {
      const x = room.x + xs[i], w = xs[i + 1] - xs[i], rows = rowsOf(c), pins = Array.isArray((c || {}).pins) ? c.pins : [];
      const tall = A.lengths(rows.map((v, j) => ({ pin: pins[j], weight: v, need: need(i, j).h, who: need(i, j).wh, name: cols.length > 1 ? `Row ${j + 1} of column ${i + 1}` : `Row ${j + 1}` })), room.h, "rows");
      if (tall.why && !out.why) out.why = tall.why;
      const ys = [0];
      tall.sizes.forEach((v, j) => ys.push(ys[j] + v));
      rows.forEach((_, j) => out.cells.push({ x, y: room.y + ys[j], w, h: ys[j + 1] - ys[j], col: i, row: j, band }));
      const own = Array.isArray((c || {}).row_dividers) ? c.row_dividers : []; // shown: the row's own "show divider", along its top across its column
      for (let j = 1; j < rows.length; j++) out.dividers.push({ axis: "y", at: room.y + ys[j], from: x, to: x + w, col: i, band, index: j - 1, shown: own[j] === true });
      if (i) out.dividers.push({ axis: "x", at: room.x + xs[i], from: room.y, to: room.y + room.h, col: null, band, index: i - 1, shown: !!c && c.divider === true }); // shown: the column's own "show divider"
    });
    if (opts.band !== undefined) { for (const c of out.cells) c.band = band; } else { for (const c of out.cells) delete c.band; for (const d of out.dividers) delete d.band; } // one band: as before
    return out;
  }

  /**
   * Changes to a container's columns and rows, in its sections spec (made when there is none): add, remove. Section
   * IDs of what stands in them (`section` on the items) follow: renumber(items) after each, with the map it returns.
   * Every function returns {spec, map: old ID -> new ID} or {why}.
   */
  const gridOf = (g) => { // a band's columns, each with its rows, written out
    if (!Array.isArray(g.columns) || !g.columns.length) g.columns = [{}];
    g.columns = g.columns.map((c) => (EC.isObj(c) ? c : {}));
    for (const c of g.columns) if (!Array.isArray(c.rows) || !c.rows.length) c.rows = [1];
    return g;
  };
  const specOf = (spec) => {
    const s = EC.isObj(spec) && ((Array.isArray(spec.columns) && spec.columns.length) || (Array.isArray(spec.bands) && spec.bands.length)) ? spec : { columns: [{}] };
    if (Array.isArray(s.bands) && s.bands.length) { s.bands = s.bands.map((b) => gridOf(EC.isObj(b) ? b : {})); delete s.columns; } else gridOf(s);
    return s;
  };
  const pre = (b) => (b ? `b${b + 1}` : ""); // a band's part of its sections' IDs (none for the first)
  const idsIn = (g, b) => g.columns.flatMap((c, i) => c.rows.map((_, j) => `${pre(b)}c${i + 1}r${j + 1}`));
  const idsOf = (s) => A.bandsOf(s).flatMap((g, b) => idsIn(g, b));
  const bandOf = (s, band) => A.bandsOf(s)[band || 0];
  /** The size a new section takes beside others: their mean, so that it shares as they do; undefined when none has one. */
  const mean = (sizes) => (sizes.some((v) => EC.isNum(v) && v > 0) ? Math.round((sizes.reduce((t, v) => t + weight(v), 0) / sizes.length) * 100) / 100 : undefined);
  /**
   * A column in band `band` (from 0; left out: the first) after `after` (from 0; -1 first, null last), with one row, as
   * wide as the others are on average; with `least` (a container as wide as its columns, which it then fits): the least.
   */
  A.addColumn = (spec, after, band, least) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), map = {};
    if (!g) return { why: "there is no such band" };
    const at = after === null || after === undefined ? g.columns.length : after + 1;
    g.columns.forEach((c, i) => c.rows.forEach((_, j) => { map[`${pre(b)}c${i + 1}r${j + 1}`] = `${pre(b)}c${(i >= at ? i + 2 : i + 1)}r${j + 1}`; }));
    const size = least ? undefined : mean(g.columns.map((c) => c.size));
    g.columns.splice(at, 0, size === undefined ? { rows: [1] } : { size, rows: [1] });
    return { spec: s, map, band: b, col: at, row: 0 };
  };
  /** A row in column `col` (from 0) of band `band`, after `after` (null last), as high as the others are on average. */
  A.addRow = (spec, col, after, band) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), c = g && g.columns[col], map = {};
    if (!c) return { why: "there is no such column" };
    const at = after === null || after === undefined ? c.rows.length : after + 1;
    for (const id of idsOf(s)) map[id] = id;
    c.rows.forEach((_, j) => { map[`${pre(b)}c${col + 1}r${j + 1}`] = `${pre(b)}c${col + 1}r${j >= at ? j + 2 : j + 1}`; });
    c.rows.splice(at, 0, mean(c.rows) || 1);
    if (Array.isArray(c.pins)) { if (c.pins.length > at) c.pins.splice(at, 0, null); }
    if (Array.isArray(c.row_dividers)) { if (c.row_dividers.length > at) c.row_dividers.splice(at, 0, false); }
    if (Array.isArray(c.row_backgrounds)) { if (c.row_backgrounds.length > at) c.row_backgrounds.splice(at, 0, null); }
    return { spec: s, map, band: b, col, row: at };
  };
  /** Removes a column (row null) or a row of band `band`; what stood in it goes to the one before it (the next for the first). removed(id): whether an old ID was in it. */
  A.removeSection = (spec, col, row, band) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), map = {}, P = pre(b);
    if (!g) return { why: "there is no such band" };
    if (row === null || row === undefined) {
      if (g.columns.length < 2) return { why: A.bandsOf(s).length > 1 ? "a band keeps at least one column" : "a layout keeps at least one column" };
      const to = col ? col - 1 : 1, rowsTo = g.columns[to].rows.length, after = (i) => (i > col ? i - 1 : i); // a column's index once it is gone
      g.columns.forEach((c, i) => c.rows.forEach((_, j) => {
        map[`${P}c${i + 1}r${j + 1}`] = i === col ? `${P}c${after(to) + 1}r${Math.min(j, rowsTo - 1) + 1}` : `${P}c${after(i) + 1}r${j + 1}`;
      }));
      g.columns.splice(col, 1);
      return { spec: s, map, removed: (id) => new RegExp(`^${P}c${col + 1}r`).test(id) };
    }
    const c = g.columns[col];
    if (!c || c.rows.length < 2) return { why: "a column keeps at least one row" };
    const to = row ? row - 1 : 1, after = (j) => (j > row ? j - 1 : j);
    for (const id of idsOf(s)) map[id] = id;
    c.rows.forEach((_, j) => { map[`${P}c${col + 1}r${j + 1}`] = `${P}c${col + 1}r${after(j === row ? to : j) + 1}`; });
    c.rows.splice(row, 1);
    if (Array.isArray(c.pins)) { c.pins.splice(row, 1); if (!c.pins.some((v) => pinOf(v) !== null)) delete c.pins; }
    if (Array.isArray(c.row_dividers)) { c.row_dividers.splice(row, 1); tidyRowDividers(c); }
    if (Array.isArray(c.row_backgrounds)) { c.row_backgrounds.splice(row, 1); tidyRowBackgrounds(c); }
    return { spec: s, map, removed: (id) => id === `${P}c${col + 1}r${row + 1}` };
  };
  /** A band after `after` (from 0; -1 first, null last), as high as the others are on average, with one column and one row. The spec becomes {bands} (tidy folds one band back). */
  A.addBand = (spec, after) => {
    const s0 = specOf(spec), bands = A.bandsOf(s0).slice(), map = {};
    const at = after === null || after === undefined ? bands.length : after + 1;
    bands.forEach((g, b) => g.columns.forEach((c, i) => c.rows.forEach((_, j) => { map[`${pre(b)}c${i + 1}r${j + 1}`] = `${pre(b >= at ? b + 1 : b)}c${i + 1}r${j + 1}`; })));
    if (!Array.isArray(s0.bands)) { // the one band was the spec itself: its columns (and what a band keeps) move into bands[0]
      const first = { columns: s0.columns };
      delete s0.columns;
      bands[0] = first;
    }
    const size = mean(bands.map((g) => g.size));
    bands.splice(at, 0, gridOf(size === undefined ? {} : { size }));
    s0.bands = bands;
    return { spec: s0, map, band: at };
  };
  /** Removes band `band`; what stood in it goes to the band above (below for the first), into the cell at the same column and row or the nearest. */
  A.removeBand = (spec, band) => {
    const s = specOf(spec), bands = A.bandsOf(s), map = {};
    if (bands.length < 2) return { why: "a layout keeps at least one band" };
    const to = band ? band - 1 : 1, after = (b) => (b > band ? b - 1 : b), into = bands[to];
    bands.forEach((g, b) => g.columns.forEach((c, i) => c.rows.forEach((_, j) => {
      if (b !== band) { map[`${pre(b)}c${i + 1}r${j + 1}`] = `${pre(after(b))}c${i + 1}r${j + 1}`; return; }
      const ci = Math.min(i, into.columns.length - 1);
      map[`${pre(b)}c${i + 1}r${j + 1}`] = `${pre(after(to))}c${ci + 1}r${Math.min(j, into.columns[ci].rows.length - 1) + 1}`;
    })));
    s.bands.splice(band, 1);
    return { spec: s, map, removed: (id) => (band ? new RegExp(`^b${band + 1}c`).test(id) : /^c/.test(id)) };
  };
  // Reordering: a band, column or row moved from index `from` to `to` (both from 0; `to` is where it ends up), whole,
  // with what it carries (a column its rows, size and pin; a row its weight and pin; a band its columns and pin). What
  // stands in it goes with it: the map renumbers every section of the band (or every band). Shown dividers stay where
  // they are: a divider is the line between two places, and the first place never has one.
  const keepLines = (list, key, empty) => { const was = list.map((x) => x[key]); return () => list.forEach((x, i) => { if (was[i] === undefined || was[i] === empty) delete x[key]; else x[key] = was[i]; }); };
  const newIndex = (n, from, to) => { const order = [...Array(n).keys()]; order.splice(from, 1); order.splice(to, 0, from); const out = []; order.forEach((old, i) => { out[old] = i; }); return out; }; // old index -> new
  const shift = (list, from, to) => { const [x] = list.splice(from, 1); list.splice(to, 0, x); };
  const okMove = (n, from, to) => Number.isInteger(from) && Number.isInteger(to) && from >= 0 && to >= 0 && from < n && to < n;
  /** Moves column `from` of band `band` to `to`. */
  A.moveColumn = (spec, from, to, band) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), map = {};
    if (!g || !okMove(g.columns.length, from, to)) return { why: "there is no such column" };
    const now = newIndex(g.columns.length, from, to);
    for (const id of idsOf(s)) map[id] = id;
    g.columns.forEach((c, i) => c.rows.forEach((_, j) => { map[`${pre(b)}c${i + 1}r${j + 1}`] = `${pre(b)}c${now[i] + 1}r${j + 1}`; }));
    const lines = keepLines(g.columns, "divider");
    shift(g.columns, from, to);
    lines();
    return { spec: s, map, band: b, col: to };
  };
  /**
   * Moves row `from` of column `col` (band `band`) to `to`. Its per-row lists go with it: pins, and a builder's own
   * cut sizes (`fits`, when it has one per row), and its background. row_dividers stay where they are.
   */
  A.moveRow = (spec, col, from, to, band) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), c = g && g.columns[col], map = {};
    if (!c || !okMove(c.rows.length, from, to)) return { why: "there is no such row" };
    const n = c.rows.length, now = newIndex(n, from, to);
    for (const id of idsOf(s)) map[id] = id;
    c.rows.forEach((_, j) => { map[`${pre(b)}c${col + 1}r${j + 1}`] = `${pre(b)}c${col + 1}r${now[j] + 1}`; });
    shift(c.rows, from, to);
    if (Array.isArray(c.pins)) { while (c.pins.length < n) c.pins.push(null); shift(c.pins, from, to); }
    if (Array.isArray(c.fits) && c.fits.length === n) shift(c.fits, from, to);
    if (Array.isArray(c.row_backgrounds)) { while (c.row_backgrounds.length < n) c.row_backgrounds.push(null); shift(c.row_backgrounds, from, to); tidyRowBackgrounds(c); }
    if (Array.isArray(c.pins)) { while (c.pins.length && pinOf(c.pins[c.pins.length - 1]) === null) c.pins.pop(); if (!c.pins.length) delete c.pins; }
    tidyRowDividers(c);
    return { spec: s, map, band: b, col, row: to };
  };
  /** Moves band `from` to `to` (only while there are two or more). */
  A.moveBand = (spec, from, to) => {
    const s = specOf(spec), map = {};
    if (!Array.isArray(s.bands) || !okMove(s.bands.length, from, to)) return { why: "there is no such band" };
    const now = newIndex(s.bands.length, from, to);
    s.bands.forEach((g, b) => g.columns.forEach((c, i) => c.rows.forEach((_, j) => { map[`${pre(b)}c${i + 1}r${j + 1}`] = `${pre(now[b])}c${i + 1}r${j + 1}`; })));
    const lines = keepLines(s.bands, "divider");
    shift(s.bands, from, to);
    lines();
    return { spec: s, map, band: to };
  };
  // Moving into another parent: a row into another column, a column into another band, a band into another container
  // (in the same container or another). take* lifts the entry out of its spec, as a piece that carries what it had (a
  // row its weight, pin and cut size; a column its rows, size, pin and their lists; a band its columns and pin);
  // put* inserts a piece. A piece arrives without its divider (the line at its edge where it was); the others keep theirs. The
  // last row of a column, the last column of a band, leaves a plain one behind, so the parent stays valid. Each returns
  // {spec, map, ...} (map: old ID -> new ID of what stays; the taken entry's own IDs map to nothing) or {why}.
  const clone = (v) => JSON.parse(JSON.stringify(v));
  const blankCol = () => ({ rows: [1] });
  /** Lifts row `row` of column `col` (band `band`). piece: {weight, pin, fit}; left: a plain row was left in its place. */
  A.takeRow = (spec, col, row, band) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), c = g && g.columns[col], map = {}, P = pre(b);
    if (!c || !Number.isInteger(row) || row < 0 || row >= c.rows.length) return { why: "there is no such row" };
    const n = c.rows.length, pins = Array.isArray(c.pins) ? c.pins : [], fits = Array.isArray(c.fits) && c.fits.length === n ? c.fits : null;
    const piece = { weight: c.rows[row], pin: pinOf(pins[row]), fit: fits ? fits[row] : undefined, background: fillOf((Array.isArray(c.row_backgrounds) ? c.row_backgrounds : [])[row]) || undefined };
    for (const id of idsOf(s)) map[id] = id;
    delete map[`${P}c${col + 1}r${row + 1}`];
    if (n === 1) { c.rows = [1]; delete c.pins; delete c.row_backgrounds; if (fits) delete c.fits; return { spec: s, map, piece, left: true }; }
    c.rows.forEach((_, j) => { if (j > row) map[`${P}c${col + 1}r${j + 1}`] = `${P}c${col + 1}r${j}`; });
    c.rows.splice(row, 1);
    if (Array.isArray(c.pins)) { c.pins.splice(row, 1); if (!c.pins.some((v) => pinOf(v) !== null)) delete c.pins; }
    if (fits) fits.splice(row, 1);
    if (Array.isArray(c.row_dividers)) { c.row_dividers.splice(row, 1); tidyRowDividers(c); }
    if (Array.isArray(c.row_backgrounds)) { c.row_backgrounds.splice(row, 1); tidyRowBackgrounds(c); }
    return { spec: s, map, piece, left: false };
  };
  /** Inserts a row piece into column `col` (band `band`) at `at` (null: at the end). */
  A.putRow = (spec, col, at, band, piece) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), c = g && g.columns[col], map = {}, P = pre(b);
    if (!c) return { why: "there is no such column" };
    const n = c.rows.length, i = at === null || at === undefined ? n : Math.max(0, Math.min(n, at));
    for (const id of idsOf(s)) map[id] = id;
    c.rows.forEach((_, j) => { if (j >= i) map[`${P}c${col + 1}r${j + 1}`] = `${P}c${col + 1}r${j + 2}`; });
    const hadFits = Array.isArray(c.fits) && c.fits.length === n;
    c.rows.splice(i, 0, EC.isNum(piece && piece.weight) && piece.weight > 0 ? piece.weight : 1);
    const pin = piece ? pinOf(piece.pin) : null;
    if (pin !== null || Array.isArray(c.pins)) { const ps = Array.isArray(c.pins) ? c.pins : []; while (ps.length < n) ps.push(null); ps.splice(i, 0, pin); c.pins = ps; if (!ps.some((v) => pinOf(v) !== null)) delete c.pins; }
    if (hadFits) c.fits.splice(i, 0, piece && piece.fit !== undefined ? piece.fit : null);
    if (Array.isArray(c.row_dividers) && c.row_dividers.length > i) { c.row_dividers.splice(i, 0, false); tidyRowDividers(c); }
    const fill = piece ? fillOf(piece.background) : null;
    if (fill !== null || Array.isArray(c.row_backgrounds)) { const bs = Array.isArray(c.row_backgrounds) ? c.row_backgrounds : []; while (bs.length < n) bs.push(null); bs.splice(i, 0, fill); c.row_backgrounds = bs; tidyRowBackgrounds(c); }
    return { spec: s, map, band: b, col, row: i };
  };
  /** Lifts column `col` of band `band`. piece: the column, with its rows and their lists (its divider stays behind). */
  A.takeColumn = (spec, col, band) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), map = {}, P = pre(b);
    if (!g || !Number.isInteger(col) || col < 0 || col >= g.columns.length) return { why: "there is no such column" };
    const piece = clone(g.columns[col]);
    delete piece.divider;
    for (const id of idsOf(s)) map[id] = id;
    g.columns[col].rows.forEach((_, j) => { delete map[`${P}c${col + 1}r${j + 1}`]; });
    if (g.columns.length === 1) { g.columns[0] = blankCol(); return { spec: s, map, piece, left: true }; }
    g.columns.forEach((c, i) => { if (i > col) c.rows.forEach((_, j) => { map[`${P}c${i + 1}r${j + 1}`] = `${P}c${i}r${j + 1}`; }); });
    g.columns.splice(col, 1); // the others keep their own dividers (tidy drops the first's)
    return { spec: s, map, piece, left: false };
  };
  /** Inserts a column piece into band `band` at `at` (null: at the end). */
  A.putColumn = (spec, at, band, piece) => {
    const s = specOf(spec), b = band || 0, g = bandOf(s, b), map = {}, P = pre(b);
    if (!g) return { why: "there is no such band" };
    const n = g.columns.length, i = at === null || at === undefined ? n : Math.max(0, Math.min(n, at));
    for (const id of idsOf(s)) map[id] = id;
    g.columns.forEach((c, k) => { if (k >= i) c.rows.forEach((_, j) => { map[`${P}c${k + 1}r${j + 1}`] = `${P}c${k + 2}r${j + 1}`; }); });
    const col = gridOf({ columns: [EC.isObj(piece) ? clone(piece) : {}] }).columns[0];
    delete col.divider;
    g.columns.splice(i, 0, col);
    return { spec: s, map, band: b, col: i };
  };
  /** Lifts band `band` (only while there are two or more). piece: the band, with its columns (its divider stays behind). */
  A.takeBand = (spec, band) => {
    const s = specOf(spec), bands = A.bandsOf(s), map = {};
    if (!Array.isArray(s.bands) || bands.length < 2 || !Number.isInteger(band) || band < 0 || band >= bands.length) return { why: "there is no such band" };
    const piece = clone(bands[band]);
    delete piece.divider;
    bands.forEach((g, k) => { if (k !== band) g.columns.forEach((c, i) => c.rows.forEach((_, j) => { map[`${pre(k)}c${i + 1}r${j + 1}`] = `${pre(k > band ? k - 1 : k)}c${i + 1}r${j + 1}`; })); });
    s.bands.splice(band, 1); // the others keep their own dividers (tidy drops the first's)
    return { spec: s, map, piece, left: false };
  };
  /** Inserts a band piece at `at` (null: at the end); a spec of one band becomes {bands} (as addBand). */
  A.putBand = (spec, at, piece) => {
    const s0 = specOf(spec), bands = A.bandsOf(s0).slice(), map = {};
    const i = at === null || at === undefined ? bands.length : Math.max(0, Math.min(bands.length, at));
    bands.forEach((g, k) => g.columns.forEach((c, x) => c.rows.forEach((_, j) => { map[`${pre(k)}c${x + 1}r${j + 1}`] = `${pre(k >= i ? k + 1 : k)}c${x + 1}r${j + 1}`; })));
    if (!Array.isArray(s0.bands)) { const first = { columns: s0.columns }; delete s0.columns; bands[0] = first; } // the one band was the spec itself (as addBand)
    const g = gridOf(EC.isObj(piece) ? clone(piece) : {});
    delete g.divider;
    bands.splice(i, 0, g);
    s0.bands = bands;
    return { spec: s0, map, band: i };
  };

  /** Gives items ({section}) their new section IDs after a change (an item without one keeps none). */
  A.renumber = (items, map) => {
    for (const it of items) {
      const id = EC.isObj(it) && A.sectionRef(it.section);
      if (id && map[id]) it.section = map[id];
    }
  };
  /** A column's row_dividers as written: true or false per row, none on the first, no trailing false, left out when none is shown. */
  function tidyRowDividers(c) {
    if (c.row_dividers === undefined) return;
    const n = Array.isArray(c.rows) && c.rows.length ? c.rows.length : 1;
    const v = (Array.isArray(c.row_dividers) ? c.row_dividers : []).slice(0, n).map((d, j) => j > 0 && d === true);
    while (v.length && !v[v.length - 1]) v.pop();
    if (v.length) c.row_dividers = v; else delete c.row_dividers;
  }
  /** A column's row_backgrounds as written: a colour or null per row, no trailing null, left out when none is set. */
  function tidyRowBackgrounds(c) {
    if (c.row_backgrounds === undefined) return;
    const n = Array.isArray(c.rows) && c.rows.length ? c.rows.length : 1;
    const v = (Array.isArray(c.row_backgrounds) ? c.row_backgrounds : []).slice(0, n).map(fillOf);
    while (v.length && v[v.length - 1] === null) v.pop();
    if (v.length) c.row_backgrounds = v; else delete c.row_backgrounds;
  }
  /** Sets (colour) or clears (null, "") a row's background: row `row` of column object `c`. */
  A.setRowBackground = (c, row, colour) => {
    const n = Array.isArray(c.rows) && c.rows.length ? c.rows.length : 1, v = Array.isArray(c.row_backgrounds) ? c.row_backgrounds.slice() : [];
    while (v.length < n) v.push(null);
    v[row] = fillOf(colour);
    c.row_backgrounds = v;
    tidyRowBackgrounds(c);
  };
  /** A spec as written: none for one column with one row and nothing pinned (then the whole container is one section). */
  A.tidy = (spec) => {
    const s = specOf(spec);
    const grid = (g) => {
      for (const c of g.columns) {
        if (Array.isArray(c.pins) && !c.pins.some((v) => pinOf(v) !== null)) delete c.pins;
        if (c.pin !== undefined && pinOf(c.pin) === null) delete c.pin;
        if (c.divider !== undefined && c.divider !== true) delete c.divider;
        if (c.background !== undefined) { if (fillOf(c.background)) c.background = fillOf(c.background); else delete c.background; }
        tidyRowDividers(c);
        tidyRowBackgrounds(c);
      }
      if (g.columns[0].divider) delete g.columns[0].divider; // nothing before the first column
      const c0 = g.columns[0];
      return g.columns.length === 1 && c0.rows.length === 1 && c0.pin === undefined && !c0.pins && c0.size === undefined && c0.background === undefined && !c0.row_backgrounds;
    };
    if (Array.isArray(s.bands)) {
      if (s.bands.length === 1) { // one band is written as its columns; its background (only drawn with two bands or more) goes to those without their own
        const fill = fillOf(s.bands[0].background);
        s.columns = s.bands[0].columns;
        delete s.bands;
        if (fill) for (const c of s.columns) if (EC.isObj(c) && !fillOf(c.background)) c.background = fill;
      } else {
        s.bands.forEach((g, k) => {
          if (g.background !== undefined) { if (fillOf(g.background)) g.background = fillOf(g.background); else delete g.background; }
          if (g.pin !== undefined && pinOf(g.pin) === null) delete g.pin;
          if (g.divider !== undefined && (g.divider !== true || !k)) delete g.divider; // nothing above the first band
          if (g.columns.length === 1) { delete g.columns[0].pin; delete g.columns[0].size; } // a band's only column is the band's full width: a pin or size means nothing
          if (grid(g)) delete g.columns; // one column, one row: left out
        });
        return s;
      }
    }
    grid(s);
    const one = s.columns.length === 1 && s.columns[0].rows.length === 1 && s.columns[0].pin === undefined && !s.columns[0].pins && s.columns[0].background === undefined && !s.columns[0].row_backgrounds;
    return one && !s.lines ? null : s;
  };

  // ---------- assigned nodes: a node kept inside one section ----------
  //
  // A node assigned to a section keeps `section: "c1r2"` (column 1, row 2; counted from 1). It stays inside that
  // section: moved, nudged, typed or resized, it stops at the section's edges. When the section changes size or place
  // (a divider dragged, the container resized, rows or columns changed), the node keeps its centre at the same fraction
  // of the section across and down, then stays inside. One bigger than its section isn't shrunk: A.oversize names it.
  // Bitwig never reads it: the node's own place is written as always.

  /** A section's ID: "c<column>r<row>", from 1; in a band after the first "b<band>c<column>r<row>". */
  A.sectionId = (cell) => `${pre(cell.band || 0)}c${cell.col + 1}r${cell.row + 1}`;
  /** An assignment's ID, also from the first form ({col, row, band, ...}, from 0); null when it isn't one. "b1c2r1" is "c2r1". */
  A.sectionRef = (v) => {
    if (typeof v === "string") { const m = /^(?:b([1-9]\d*))?c([1-9]\d*)r([1-9]\d*)$/.exec(v); return m ? A.sectionId({ band: m[1] ? +m[1] - 1 : 0, col: +m[2] - 1, row: +m[3] - 1 }) : null; }
    if (EC.isObj(v) && Number.isInteger(v.col) && Number.isInteger(v.row) && v.col >= 0 && v.row >= 0 && (v.band === undefined || (Number.isInteger(v.band) && v.band >= 0))) return A.sectionId(v);
    return null;
  };
  /** A section ID's {band, col, row} (from 0), or null. */
  A.sectionParts = (v) => {
    const id = A.sectionRef(v), m = id && /^(?:b(\d+))?c(\d+)r(\d+)$/.exec(id);
    return m ? { band: m[1] ? +m[1] - 1 : 0, col: +m[2] - 1, row: +m[3] - 1 } : null;
  };
  A.cellById = (cells, id) => cells.find((c) => A.sectionId(c) === id) || null;
  /** A section's name for people: "Column 2, row 1", or "Column 2" when its column has no rows, "Row 1" with one column. */
  A.sectionName = (cells, cell) => {
    const b = cell.band || 0, mine = cells.filter((c) => (c.band || 0) === b), banded = cells.some((c) => c.band);
    const cols = new Set(mine.map((c) => c.col)).size, rows = mine.some((c) => c.col === cell.col && c.row > 0);
    const name = cols > 1 && rows ? `Column ${cell.col + 1}, row ${cell.row + 1}` : cols > 1 ? `Column ${cell.col + 1}` : `Row ${cell.row + 1}`;
    return banded ? `Band ${b + 1}, ${name[0].toLowerCase()}${name.slice(1)}` : name;
  };
  /** Why a rectangle can't fit its section, in words; null when it fits. */
  A.oversize = (cell, r) => {
    const wide = r.w > cell.w, tall = r.h > cell.h;
    return wide || tall ? `${wide && tall ? "wider and taller" : wide ? "wider" : "taller"} than its section (${cell.w} × ${cell.h})` : null;
  };

  /**
   * Keeps assigned nodes inside their sections, across edits: one per editor. run(key, cells, list) for each container
   * (`key` names it; cells in its own units), list [{node, rect, resizable}] (rect changed in place: x, y, and w, h when
   * resizable). opts.fromLeft: across, a node keeps its distance from its section's left edge (not the fraction of
   * the way across), for sections sized to what stands in them; opts.fromTop: down, likewise from its top edge. Returns the entries whose section is gone (their
   * assignment should go). reset() after the document
   * was replaced (undo, redo, opening): the next run moves nothing for a section's change. forget(nodes): these stay
   * where they stand on the next run (moved into another section, as when theirs was removed).
   */
  A.keeper = () => {
    let seen = new Map(); // key -> {id: {x, y, w, h}}, the sections as last run
    let frac = new WeakMap(); // node -> {id, w, h, fx, fy}: its size, and where its centre is in its section, as last placed by hand
    const same = (a, b) => a.x === b.x && a.y === b.y && a.w === b.w && a.h === b.h;
    return {
      reset() { seen = new Map(); frac = new WeakMap(); },
      /** The sections of `key` as last run ({id: {x, y, w, h}}), or null: where its nodes were last kept. */
      last(key) { return seen.get(key) || null; },
      /** Nodes moved into another section by a change of the columns and rows: they stay where they stand (inside it). */
      forget(nodes) { for (const n of nodes) if (n && typeof n === "object") frac.delete(n); },
      run(key, cells, list, opts) {
        const before = seen.get(key) || {}, now = {}, gone = [];
        for (const c of cells) now[A.sectionId(c)] = { x: c.x, y: c.y, w: c.w, h: c.h };
        for (const e of list) {
          const id = A.sectionRef(e.node.section);
          if (id && e.node.section !== id) e.node.section = id; // the first form
          const cell = id && now[id];
          if (!cell) { gone.push(e); continue; }
          const r = e.rect, was = before[id], f = frac.get(e.node), moved = was && !same(was, cell);
          if (!EC.isNum(r.x)) r.x = cell.x;
          if (!EC.isNum(r.y)) r.y = cell.y;
          const byHand = f && (r.x !== f.lx || r.y !== f.ly); // moved since the last run: where it was put wins (its section may have changed with it)
          const keep = moved && f && f.id === id && !byHand;
          if (keep) { // the section changed: the centre at the same fraction of it
            r.x = opts && opts.fromLeft ? cell.x + f.ox : down(cell.x + f.fx * cell.w - f.w / 2); // by the size its place was taken with (a size read from a drawing that was out of date then moves nothing along a side that didn't change)
            r.y = opts && opts.fromTop ? cell.y + f.oy : down(cell.y + f.fy * cell.h - f.h / 2);
          } else if (was && e.resizable && f && f.id === id) { // already in it, made bigger by hand: no bigger than the section
            if (r.w > cell.w && r.w > f.w) r.w = Math.max(1, cell.w, f.w);
            if (r.h > cell.h && r.h > f.h) r.h = Math.max(1, cell.h, f.h);
          }
          r.x = r.w > cell.w ? cell.x : Math.max(cell.x, Math.min(cell.x + cell.w - r.w, r.x));
          r.y = r.h > cell.h ? cell.y : Math.max(cell.y, Math.min(cell.y + cell.h - r.h, r.y));
          if (!keep) frac.set(e.node, { id, w: r.w, h: r.h, fx: cell.w ? (r.x + r.w / 2 - cell.x) / cell.w : 0.5, ox: r.x - cell.x, oy: r.y - cell.y, fy: cell.h ? (r.y + r.h / 2 - cell.y) / cell.h : 0.5 });
          const g = frac.get(e.node);
          if (g) { g.lx = r.x; g.ly = r.y; } // where it was left
        }
        seen.set(key, now);
        return gone;
      },
    };
  };

  /** The cell a rectangle belongs to: the one its centre is in, else the one it overlaps most; null when there are none. */
  A.cellOf = (cells, r) => {
    const cx = r.x + r.w / 2, cy = r.y + r.h / 2;
    const hit = cells.find((c) => cx >= c.x && cx < c.x + c.w && cy >= c.y && cy < c.y + c.h);
    if (hit) return hit;
    let best = null, most = 0;
    for (const c of cells) {
      const a = Math.max(0, Math.min(r.x + r.w, c.x + c.w) - Math.max(r.x, c.x)) * Math.max(0, Math.min(r.y + r.h, c.y + c.h) - Math.max(r.y, c.y));
      if (a > most) { most = a; best = c; }
    }
    return best;
  };
})(window);
