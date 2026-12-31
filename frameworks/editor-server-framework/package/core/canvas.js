/*
 * Shared editor core: nodes placed freely on the preview. A press selects, a drag moves the selection (or resizes one
 * node by its corner, an element with the class pv-handle: it goes before the layout's own size handles, class pv-size-grip), a drag on the empty panel selects what it touches, and a
 * drag with Alt held puts the selection into the container under the mouse. What is moved or resized snaps to the
 * others in its container, to the container and to equal gaps (arrange.js), in whole units, with guides drawn; not with
 * Ctrl or Cmd held during the drag, nor when the target's "snap" is off. A bar over the preview lines up, spaces and
 * sizes what is selected; its first node is the one sizes are taken from. A target asks for it with target.canvas:
 *
 *   host()            the element positions are measured from (drawn nodes inside it carry data-path)
 *   unit              its own px per unit of the document (the surface may scale it further)
 *   rect(path)        the node's {x, y, w, h}, changed in place; relative to its container
 *   containers()      the paths of nodes that hold others (the root not included)
 *   children(path)    the paths of a container's nodes ([]: the root's)
 *   size(path, but)   a container's {w, h} ([]: the root's) if the nodes `but` weren't in it; null for a side it doesn't have
 *   origin(path)      a container's own origin on the host, in units
 *   nodes()           [{path, x, y, w, h}] on the host, what a selection rectangle can touch
 *   resizable(path)   whether its size can be changed; fit(path, w, h, snap) sets it (the smallest that is allowed; snap: whether Snap is on for this drag)
 *   put(paths, into)  moves nodes into a container ([]: the root), where they stand; returns their new paths
 *   called(path)      a node's name, and what the container is ([]: the root), in a sentence
 *   sections(path)    optional: a container's sections ({columns: [{size, rows}], lines}, arrange.js), the object in the
 *                     document itself (a divider's drag changes its sizes), or null for none
 *   sectionRoom(path) optional: the {w, h} the sections split ([]: the root); else size(path, [])
 *   step(path, snap)  optional: a dragged node lands on multiples of this many units of its container (its rect's x and
 *                     y; Grid's controls: a whole cell, a quarter with Snap off); else anywhere
 *   movable(path)     optional: whether a drawn node is placed freely; one that isn't is only selected by a press
 *                     (with Shift or Ctrl added to the selection), never moved, and a drag that starts on it does nothing
 *   mark(path)        optional: the {x, y} of the node, from its own start, that stands on centre lines (a knob's dial);
 *                     else its middle
 *   item(path)        optional: the document's object for a node, where the section it is kept in is noted
 *                     (`section`, arrange.js); a node without one can't be kept in a section. The target keeps such
 *                     nodes inside their sections in prepare() (EditorCore.arrange.keeper), wherever its sections are
 *   key(path)         optional: what stays the same for a node across an edit (its document object), when item() gives
 *                     none; tells an overlap that was already there from one an edit made, after a delete shifts paths
 *   under(path)       optional: whether a node may sit under others (a box, a line, a background). Every other node
 *                     keeps clear of its neighbours: an edit that makes two overlap is refused (ed.guard), naming the one
 *                     in the way, and a drag stops at them. Overlaps already there are kept (the target lists them)
 *   stands(a, b)      optional: whether the pair may overlap where under() doesn't say so: b stands on a (an item on a
 *                     background group, drawn above it). Asked both ways
 *   named(path)       optional: a node's name for messages ("the knob Cutoff"); else called(path)
 *   contextItems(e)   optional: more entries for the canvas's right-click menu (F.openMenu's [text, on, title, opts]),
 *                     after Select, which lists every node under the pointer, topmost first (type and name as the
 *                     Outline shows them; hovering one marks it on the canvas and in the Outline)
 *   grows(path)       optional: true when a container is as wide as what stands in it (its width follows them):
 *                     centring across it has no place to stay, so the bar offers its sections' centres instead; a
 *                     column divider dragged widens or narrows the column and the container with it (the others keep
 *                     their sizes), checked against the width it will have
 *   seen(path)        optional: {left, right, top, bottom, line(divider)}: in units, the empty space seen beyond a
 *                     container's edges in the host (its padding, the host's own edge, a gap before a bar), and how
 *                     thick a divider between its sections is drawn (0: not drawn). Every section then centres on
 *                     the space seen around it, so a node on its centre is as far from what is on each side: its
 *                     centre guides, the centres it snaps to, and Centre and Spread in the bar. Its edges stay.
 *                     And optional before(divider): the space seen from a section's end to the line that follows it,
 *                     for a target that draws the line further in than the cut (then line(divider) is how far past the
 *                     cut the line ends, that space included)
 *   cells             optional, true: the layout model. Every container (not the root) is columns and rows, one of each
 *                     when it has no sections; every node stands in one; a section grows to hold what stands in it, and
 *                     a column or row can be pinned to a size (arrange.js). Needs setSections(path, spec) (null: none),
 *                     and forget(items): the keeper's forget, for items moved into another section
 *   needs(path)       optional, with cells: what a container's sections need, (col, row, band) -> {w, h, ww, wh} (ww, wh:
 *                     what needs it, by name), where the target cuts them itself and by more than the widest and the
 *                     tallest of what stands in them; null: those
 *   shares(path)      optional, with cells: true where a container's sections are shares of it and nothing else, as
 *                     a window shared by its sections' sizes: what stands in a section never grows it (what doesn't fit
 *                     is the target's to flag), the inspector offers no pins, and a divider dragged changes the sizes of
 *                     the two sections beside it (every size written as drawn, so the others keep their shares) and pins
 *                     nothing
 *
 * Sections are guides only: they split a container into columns, and a column into rows. Each shows its edges and
 * centres, nodes snap to them, a divider can be dragged (the sizes become the sections' lengths in units), and the bar
 * centres or spreads the selection within its section. Not drawn when the target's "sections" show option is off.
 * A node can be kept in one section (C.sectionFields, for the inspector): it stays inside it, and keeps its place in it
 * when the section changes size.
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore;
  const { $, el } = EC;
  const A = EC.arrange, REACH = 7; // how near (screen px) something snaps

  EC.canvas = (ed, o) => {
    const stage = $("stage");
    const C = { into: null }; // the container a drag would drop into, while dragging
    let dragging = false;

    /** A pointer event's place on the host, in units. */
    C.point = (e) => {
      const host = o.host(), r = host.getBoundingClientRect(), s = EC.geo.scale(host) * o.unit;
      return { x: (e.clientX - r.left) / s, y: (e.clientY - r.top) / s };
    };
    /** Nodes of the selection that aren't inside another selected one. */
    C.top = () => ed.selection.filter((p) => p.length && !ed.selection.some((q) => q.length && q.length < p.length && EC.path.startsWith(p, q)));
    /** The innermost container at a place, other than `skip` and what they hold; [] for the root. */
    C.containerAt = (pt, skip) => {
      let best = [];
      for (const p of o.containers()) {
        if ((skip || []).some((q) => EC.path.startsWith(p, q)) || p.length < best.length) continue;
        const a = o.origin(p), r = o.rect(p);
        if (pt.x >= a.x && pt.y >= a.y && pt.x < a.x + r.w && pt.y < a.y + r.h) best = p;
      }
      return best;
    };

    let cancel = null; // ends the drag under way without its change
    /**
     * A drag from a press to the pointer's release: move(e) at each step, up(e, cancelled) at the end; cancelled (Escape): it puts back
     * what it changed (C.takeBack). The page's own drags go through it too, so that no command runs during one.
     */
    C.drag = (move0, up0) => {
      // a step or the end that throws is reported, and the drag still ends on the pointer's release
      const move = (e) => ed.guarded(() => move0(e));
      const end = (e, cancelled) => {
        removeEventListener("pointermove", move); removeEventListener("pointerup", drop); removeEventListener("pointercancel", drop);
        if (cancel === give) cancel = null;
        ed.guarded(() => up0(e, cancelled));
      };
      const drop = (e) => end(e, false), give = () => end(null, true);
      cancel = give;
      addEventListener("pointermove", move);
      addEventListener("pointerup", drop);
      addEventListener("pointercancel", drop);
    };
    /** Whether the pointer is held in a drag, moved yet or not. */
    C.dragging = () => !!cancel;
    C.cancelDrag = () => { if (cancel) cancel(); };
    /** For a cancelled drag: the document as it was before it (`was`, its text), without the drag's undo step. */
    C.takeBack = (was) => { ed.target.setDoc(JSON.parse(was)); ed.history.drop(); ed.renderAll(); };

    /** A node's rectangle, read once (the target may measure what is drawn at each read), or null. */
    const boxOf = (p) => { const r = o.rect(p); return r ? { x: r.x, y: r.y, w: r.w, h: r.h } : null; };
    /** A container's origin on the host, a node's rectangle there, and the space a container gives its nodes. */
    const origin = (p) => (p.length ? o.origin(p) : { x: 0, y: 0 });
    /** A node's rectangle in its container, with its mark when the target gives one. */
    const rectOf = (path) => {
      const r = o.rect(path), out = { x: r.x, y: r.y, w: r.w, h: r.h }, m = o.mark ? o.mark(path) : null;
      if (m && EC.isNum(m.x)) out.mx = m.x;
      if (m && EC.isNum(m.y)) out.my = m.y;
      return out;
    };
    const onHost = (path) => { const a = origin(parentOf(path)), r = rectOf(path); r.x += a.x; r.y += a.y; return r; };
    /** What a drag snaps: one node with its mark, several by the rectangle around them. */
    const leadRect = (paths) => (paths.length === 1 ? onHost(paths[0]) : EC.geo.bounds(paths.map(onHost)));
    const space = (p, but) => { const a = origin(p), s = o.size(p, but); return { x: a.x, y: a.y, w: s.w, h: s.h }; };
    /** Of a rectangle on the host in container p: what is seen beyond p's outer edges beside it ({L, R}), or null. */
    // Of a rectangle on the host in container p (a section, or the whole space): the empty space seen beside each
    // edge ({L, R, T, B}; less than 0 where a divider line is drawn inside it), or null. At the container's edges what
    // seen(p) gives; inside, a divider drawn from its cut on takes its thickness from the section after it.
    const seenOf = (p, c) => {
      const s = o.seen && o.seen(p);
      if (!s || !c || !EC.isNum(c.w) || !EC.isNum(c.h)) return null;
      const a = origin(p), room = o.sectionRoom ? o.sectionRoom(p) : o.size(p, []), near = (u, v) => Math.abs(u - v) < 1e-6;
      const sec = s.line ? sectionsOf(p) : null;
      const line = (axis, at, f) => {
        const d = sec && f && sec.dividers.find((q) => q.axis === axis && near(q.at, at) && (axis === "x" ? q.from < c.y + c.h - 1e-6 && c.y < q.to - 1e-6 : q.from < c.x + c.w - 1e-6 && c.x < q.to - 1e-6));
        return d ? f(d) || 0 : 0;
      };
      const v = {
        L: near(c.x, a.x) ? s.left || 0 : -line("x", c.x, s.line),
        R: EC.isNum(room.w) && near(c.x + c.w, a.x + room.w) ? s.right || 0 : line("x", c.x + c.w, s.before),
        T: near(c.y, a.y) ? s.top || 0 : -line("y", c.y, s.line),
        B: EC.isNum(room.h) && near(c.y + c.h, a.y + room.h) ? s.bottom || 0 : line("y", c.y + c.h, s.before),
      };
      return v.L || v.R || v.T || v.B ? v : null;
    };
    /** A section (or the space) as it guides: its centres on the space seen, its edges where they are. */
    const guideCell = (p, c) => { const v = seenOf(p, c); return v ? Object.assign({}, c, { mx: (c.w + v.R - v.L) / 2, my: (c.h + v.B - v.T) / 2 }) : c; };
    /** A section (or the space) as Centre and Spread see it: the space seen, from what is beside it to what is beside it. */
    const seenSpace = (p, c) => { const v = seenOf(p, c); return v ? Object.assign({}, c, { x: c.x - v.L, w: c.w + v.L + v.R, y: c.y - v.T, h: c.h + v.T + v.B }) : c; };
    const inside = (path, list) => list.some((q) => EC.path.startsWith(path, q));
    const snapOn = () => ed.surface.show.snap !== false;
    // o.cells: true (every container but the root is columns and rows), or a function of a container's path saying
    // whether it is (Designer: Grid: the panel, the root, and not its groups). o.grain: sections are cut in whole
    // grains of that many units (Grid: a cell, 4 layout units); pins are in grains.
    const cellsAt = (p) => (typeof o.cells === "function" ? !!o.cells(p) : !!o.cells && p.length > 0);
    const GRAIN = EC.isNum(o.grain) && o.grain > 1 ? o.grain : 1;
    const GRAINS = o.grainWord || "units"; // what sizes in the inspector are counted in (pins are in grains)
    const sectionsOn = () => ed.surface.show.sections !== false;
    /** Whether a container's sections are shares and nothing else (o.shares): no pins, nothing grows them. */
    const sharesAt = (p) => !!(o.shares && o.shares(p));
    /** A container's sections on the host: {cells, dividers} (arrange.js), or null. */
    const sectionsOf = (p) => {
      const spec = o.sections ? o.sections(p) : null;
      if (!spec && !cellsAt(p)) return null;
      const a = origin(p), s = o.sectionRoom ? o.sectionRoom(p) : o.size(p, []);
      const out = A.sections(spec, { x: a.x, y: a.y, w: s.w, h: s.h }, cellsAt(p) ? { all: true, needs: sharesAt(p) ? undefined : needsIn(p), grain: GRAIN } : { grain: GRAIN });
      return out.cells.length ? out : null;
    };
    /** What stands in each of a container's sections, as the size it needs: (col, row) -> {w, h}. */
    function needsIn(p) {
      const own = o.needs && o.needs(p);
      if (own) return own;
      const m = {};
      if (o.item) for (const q of o.children(p)) {
        const it = o.item(q), id = it && A.sectionRef(it.section);
        if (!id) continue;
        const r = o.rect(q), e = m[id] || (m[id] = { w: 0, h: 0 });
        if (r.w > e.w) { e.w = r.w; e.ww = C.named(q); } // ww, wh: the widest and the tallest, by name (for refusals)
        if (r.h > e.h) { e.h = r.h; e.wh = C.named(q); }
      }
      return (i, j, b) => m[A.sectionId({ band: b || 0, col: i, row: j })];
    }
    C.sectionsOf = sectionsOf;
    /** Why the layout can't be kept as it is (a container's sections can't hold what stands in them), or null. */
    C.why = () => {
      for (const p of [[]].concat(o.containers())) {
        const sec = sectionsOf(p);
        if (sec && sec.why) return `in ${o.called(p)}, ${sec.why}`;
      }
      return null;
    };

    // ---------- no overlap: nodes keep clear of each other, except those that may sit under others ----------

    const under = (p) => !!(o.under && o.under(p));
    const keyOf = (p) => (o.key && o.key(p)) || (o.item && o.item(p)) || EC.path.text(p); // the same node across an edit (the document's object)
    const hits = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
    const stands = (a, b) => !!(o.stands && (o.stands(a, b) || o.stands(b, a))); // a pair the target lets overlap
    /** A node's name for messages. */
    C.named = (p) => (o.named && o.named(p)) || o.called(p);
    /** Every pair of nodes in one container that overlap (neither may sit under the other): [{a, b, ka, kb}]. */
    C.clashes = () => {
      const out = [];
      for (const p of [[]].concat(o.containers())) {
        const list = o.children(p).filter((q) => !under(q)).map((q) => ({ q, r: boxOf(q) })).filter((e) => e.r);
        for (let i = 0; i < list.length; i++) for (let j = i + 1; j < list.length; j++)
          if (hits(list[i].r, list[j].r) && !stands(list[i].q, list[j].q)) out.push({ a: list[i].q, b: list[j].q, ka: keyOf(list[i].q), kb: keyOf(list[j].q) });
      }
      return out;
    };
    /** Every node's key, as C.clashes() names them: what was there before an edit (ed.mark). */
    C.keys = () => new Set([[]].concat(o.containers()).flatMap((p) => o.children(p).map(keyOf)));
    /**
     * The first pair in `now` that isn't in `before` (both C.clashes()): the overlap an edit made, or null. With `keys`
     * (C.keys() before the edit), a pair with a node the edit added doesn't count: adding is never refused for want of room.
     */
    C.added = (now, before, keys) => now.find((c) => (!keys || (keys.has(c.ka) && keys.has(c.kb))) && !before.some((d) => (d.ka === c.ka && d.kb === c.kb) || (d.ka === c.kb && d.kb === c.ka))) || null;
    /** What a new overlap says: the node in the way is the one that isn't selected (else the second). */
    C.inTheWay = (c) => {
      const sel = (p) => ed.selection.some((q) => EC.path.startsWith(p, q) && q.length);
      const p = sel(c.a) && !sel(c.b) ? c.b : c.a;
      return `${C.named(p)} is in the way (items can't overlap; boxes, lines and backgrounds may sit under others)`;
    };
    /**
     * For a drag: the nodes that stay where they are, beside each one moved, and whether they overlapped already.
     * clear() is the one a moved node would newly overlap, or null.
     */
    const keepClear = (moving) => {
      const of = moving.map((p) => {
        if (under(p)) return [];
        const r = boxOf(p);
        return o.children(parentOf(p)).filter((q) => !under(q) && !inside(q, moving)).map((q) => Object.assign({ q }, boxOf(q)))
          .filter((f) => EC.isNum(f.w)).map((f) => Object.assign(f, { was: hits(r, f), p }));
      });
      return () => {
        for (let i = 0; i < moving.length; i++) {
          if (!of[i].length) continue;
          const r = boxOf(moving[i]), f = of[i].find((g) => !g.was && hits(r, g) && !stands(g.q, g.p));
          if (f) return f.q;
        }
        return null;
      };
    };
    /**
     * From `ok` (where it stood clear) towards `want` ({x, y}): the nearest to `want` that is clear, sliding along a
     * neighbour where the straight way is blocked. fine(v) puts it at v and says whether it is clear.
     */
    const reachClear = (ok, want, fine) => {
      const walk = (from, to) => {
        const n = Math.max(Math.abs(to.x - from.x), Math.abs(to.y - from.y));
        let best = from;
        for (let k = 1; k <= n; k++) {
          const v = { x: from.x + Math.round(((to.x - from.x) * k) / n), y: from.y + Math.round(((to.y - from.y) * k) / n) };
          if (!fine(v)) break;
          best = v;
        }
        return best;
      };
      const d = (v) => Math.abs(v.x - want.x) + Math.abs(v.y - want.y);
      const line = walk(ok, want), ax = walk(ok, { x: want.x, y: ok.y }), ay = walk(ok, { x: ok.x, y: want.y });
      const tries = [line, ax, ay, walk(ax, { x: ax.x, y: want.y }), walk(ay, { x: want.x, y: ay.y }), walk(line, { x: want.x, y: line.y }), walk(line, { x: line.x, y: want.y })];
      const best = tries.reduce((a, b) => (d(b) < d(a) ? b : a));
      fine(best);
      return best;
    };

    function grab(e, path, resize, tap) {
      // Ctrl (Cmd) reaches through the items under the pointer (press() passes the one selected there, else the topmost, and
      // a tap that selects the next one down): a drag moves the selection with Snap turned the other way. Shift adds to or
      // takes from the selection.
      const deep = (e.ctrlKey || e.metaKey) && !e.shiftKey && !resize;
      if (e.shiftKey && !resize) return ed.pick(path, e);
      if (deep && !tap && ed.isSelected(path) && ed.selection.length > 1) tap = () => ed.select(path);
      if (!ed.isSelected(path) || resize) ed.select(path);
      const from = C.point(e), moving = resize ? [path] : C.top();
      const start = moving.map((p) => Object.assign({}, o.rect(p)));
      const home = parentOf(moving.find((p) => EC.path.startsWith(path, p)) || path);
      const lead = moving.filter((p) => EC.path.same(parentOf(p), home)); // what snaps: the ones in the container of the node held
      const held = leadRect(lead);
      const least = { x: -Math.min(...start.map((r) => r.x)), y: -Math.min(...start.map((r) => r.y)) }; // none goes over its container's start
      let moved = false, last = null, was = null;
      const before = ed.mark(), clear = keepClear(moving);
      let ok = { x: 0, y: 0 }, okSize = { x: start[0].w, y: start[0].h }; // the last offset (or size) that kept clear
      const step = (ev) => {
        last = ev;
        const pt = C.point(ev), dx = pt.x - from.x, dy = pt.y - from.y;
        if (!moved) {
          if (!Math.round(dx) && !Math.round(dy)) return;
          moved = dragging = true;
          was = JSON.stringify(ed.target.doc());
          ed.history.snapshot(was);
          ed.history.endField();
        }
        const at = !resize && ev.altKey ? C.containerAt(pt, moving) : null;
        C.into = at && !moving.every((p) => EC.path.same(parentOf(p), at)) ? at : null;
        const where = C.into || home, snap = snapOn() !== !!(ev.ctrlKey || ev.metaKey); // Ctrl (Cmd) turns Snap the other way for this drag; overlap is each node's own (o.under)
        const others = o.children(where).filter((p) => !inside(p, moving)).map(onHost), room = guideCell(where, space(where, moving));
        const sec = sectionsOf(where), extra = sec ? sec.cells.map((c) => guideCell(where, c)) : [];
        const reach = REACH / (EC.geo.scale(o.host()) * o.unit);
        if (resize) {
          const w = snap ? A.resize(held, held.w + dx, others, room, "x", reach, extra) : Math.round(held.w + dx);
          const h = snap ? A.resize(Object.assign({}, held, { w }), held.h + dy, others, room, "y", reach, extra) : Math.round(held.h + dy);
          o.fit(path, w, h, snap);
          if (clear()) okSize = reachClear(okSize, { x: w, y: h }, (v) => { o.fit(path, v.x, v.y, snap); return !clear(); });
          else okSize = { x: w, y: h };
        } else {
          const to = Object.assign({}, held, { x: held.x + dx, y: held.y + dy });
          if (snap) {
            const across = A.move(to, others, room, "x", reach, extra);
            to.y = A.move(Object.assign({}, to, { x: across }), others, room, "y", reach, extra);
            to.x = across;
          }
          const by = { x: Math.max(least.x, Math.round(to.x - held.x)), y: Math.max(least.y, Math.round(to.y - held.y)) };
          const stepOf = (p) => { const k = o.step ? o.step(p, snap) : 1; return EC.isNum(k) && k > 1 ? k : 1; };
          const on = (v, k) => (k > 1 ? Math.round(v / k) * k : v); // a node with a step lands on it
          const put = (v) => moving.forEach((p, i) => { const r = o.rect(p), k = stepOf(p); r.x = on(start[i].x + v.x, k); r.y = on(start[i].y + v.y, k); });
          put(by);
          ok = by; // over others too while it moves: the drop is checked (ed.guard refuses one that overlaps, and it goes back)
          if (o.cells && o.item && !C.into) { // each goes into the section its middle is over
            const cells = cellsIn(where);
            if (cells) for (const p of moving) { const it = o.item(p), c = it && A.cellOf(cells, o.rect(p)); if (c) it.section = A.sectionId(c); }
          }
        }
        ed.renderLive();
        if (snap) drawGuides(leadRect(lead), others, room, resize, extra);
      };
      const key = (ev) => { if (last && (ev.key === "Control" || ev.key === "Meta")) step({ clientX: last.clientX, clientY: last.clientY, altKey: ev.altKey, ctrlKey: ev.ctrlKey, metaKey: ev.metaKey }); };
      addEventListener("keydown", key);
      addEventListener("keyup", key);
      C.drag(step, (ev, cancelled) => {
        removeEventListener("keydown", key);
        removeEventListener("keyup", key);
        dragging = false;
        const into = C.into;
        C.into = null;
        if (cancelled) { if (moved) C.takeBack(was); return; }
        if (!moved) { if (tap) tap(); return; }
        if (into) { for (const p of moving) { const it = o.item && o.item(p); if (it && it.section) delete it.section; } ed.selection = o.put(moving, into); }
        ed.renderAll();
        ed.guard(was, before);
      });
    }

    /** A container's sections in its own units (as nodes are placed in it), or null. */
    const cellsIn = (p) => {
      const sec = sectionsOf(p);
      if (!sec) return null;
      const a = origin(p);
      return sec.cells.map((c) => Object.assign({}, c, { x: c.x - a.x, y: c.y - a.y }));
    };
    /**
     * The inspector's part for keeping a node in a section: Section, none or one of its container's. A node in a section
     * stays inside it (the target keeps it there in prepare(), EditorCore.arrange.keeper); chosen while outside, it is
     * moved in, to the nearest place it fits. Null when the node can't be kept in one or its container has no sections.
     */
    C.sectionFields = (path) => {
      const it = o.item && o.item(path), F = ed.fields;
      if (!it || !path.length || (o.movable && !o.movable(path))) return null;
      const cells = cellsIn(parentOf(path));
      if (!cells) return null;
      const id = A.sectionRef(it.section), cell = id && A.cellById(cells, id);
      if (o.cells && cells.length < 2) return null;
      const parts = [o.cells ? F.select("Cell", {
        get: () => (cell ? id : undefined),
        set: (v) => { if (v !== undefined) it.section = v; },
      }, cells.map((c) => [A.sectionId(c), cellName(c)]),
      { title: "The column and row it stands in: it stays inside, and keeps its place there when the cell changes size. Dragging it over another cell moves it there" })
        : F.select("Section", {
          get: () => (cell ? id : undefined),
          set: (v) => { if (v === undefined) delete it.section; else it.section = v; },
        }, [[undefined, "None: placed freely"]].concat(cells.map((c) => [A.sectionId(c), A.sectionName(cells, c)])),
        { title: "In a section, it stays inside it: dragged, nudged, typed or resized, it stops at the section's edges, and when the section changes size it keeps its place in it. None: placed freely" })];
      const big = cell && A.oversize(cell, rectOf(path));
      if (big) parts.push(F.help(`It is ${big}: make it smaller to fit.`));
      return F.section(o.cells ? "Cell" : "Section", ...parts);
    };

    /** The guides of a rectangle on the host: the lines it stands on and the equal gaps beside it. */
    function drawGuides(r, others, room, ends, extra) {
      const host = o.host(), u = o.unit, px = 1 / EC.geo.scale(host); // px: a screen pixel in the host's own
      for (const axis of ["x", "y"]) {
        const g = A.guides(r, others, room, axis, ends, extra), x = axis === "x";
        for (const l of g.lines) host.append(EC.draw.box("pv-snap", x
          ? `left:${l.at * u - px / 2}px;top:${l.from * u}px;width:${px}px;height:${(l.to - l.from) * u}px`
          : `top:${l.at * u - px / 2}px;left:${l.from * u}px;height:${px}px;width:${(l.to - l.from) * u}px`));
        for (const s of g.gaps) {
          const e = EC.draw.box("pv-snap gap " + axis, (x ? `left:${s.from * u}px;width:${(s.to - s.from) * u}px;top:${s.across * u}px;height:0` : `top:${s.from * u}px;height:${(s.to - s.from) * u}px;left:${s.across * u}px;width:0`) + `;--line:${px}px;font-size:${10 * px}px`);
          e.append(el("span", "", EC.fmt(s.gap)));
          host.append(e);
        }
      }
    }

    /** The container a node is in: the nearest one its path goes through. */
    function parentOf(path) {
      let best = [];
      for (const p of o.containers()) if (p.length < path.length && p.length > best.length && EC.path.startsWith(path, p)) best = p;
      return best;
    }

    // ---------- sections: drawn over the nodes, dividers dragged ----------

    /** Every container's sections, drawn: each divider, each section's centres, and a handle on each divider. */
    function drawSections() {
      const host = o.host();
      if (!host || !sectionsOn()) return;
      const u = o.unit, px = 1 / EC.geo.scale(host), grip = 8 * px;
      const sel = C.top();
      for (const p of [[]].concat(o.containers())) {
        const sec = sectionsOf(p);
        if (!sec) continue;
        const tint = (c) => host.append(EC.draw.box("pv-section-pin", `left:${c.x * u}px;top:${c.y * u}px;width:${c.w * u}px;height:${c.h * u}px`));
        for (const q of sel) { // the section a selected node is kept in, tinted; a selected column or row
          const en = C.entryOf(q);
          if (en && EC.path.same(en.container, p)) { sec.cells.filter((c) => inEntry(en, c)).forEach(tint); continue; }
          const it = EC.path.same(parentOf(q), p) && o.item ? o.item(q) : null, id = it && A.sectionRef(it.section), c = id && A.cellById(sec.cells, id);
          if (c) tint(c);
        }
        for (const c of sec.cells) {
          const g = guideCell(p, c), mx = c.x + A.mark(g, "x"), my = c.y + A.mark(g, "y"); // on the space seen around it
          host.append(EC.draw.box("pv-section mid x", `left:${mx * u - px / 2}px;top:${c.y * u}px;width:${px}px;height:${c.h * u}px`));
          host.append(EC.draw.box("pv-section mid y", `top:${my * u - px / 2}px;left:${c.x * u}px;height:${px}px;width:${c.w * u}px`));
          if (o.cells) { const d = 7 * px; host.append(EC.draw.box("pv-section centre", `left:${mx * u - d / 2}px;top:${my * u - d / 2}px;width:${d}px;height:${d}px;--line:${px}px`)); }
        }
        for (const d of sec.dividers) {
          const x = d.axis === "x";
          host.append(EC.draw.box("pv-section div " + d.axis, x
            ? `left:${d.at * u - px / 2}px;top:${d.from * u}px;width:${px}px;height:${(d.to - d.from) * u}px`
            : `top:${d.at * u - px / 2}px;left:${d.from * u}px;height:${px}px;width:${(d.to - d.from) * u}px`));
          const h = EC.draw.box("pv-section-grip " + d.axis, x
            ? `left:${d.at * u - grip / 2}px;top:${d.from * u}px;width:${grip}px;height:${(d.to - d.from) * u}px`
            : `top:${d.at * u - grip / 2}px;left:${d.from * u}px;height:${grip}px;width:${(d.to - d.from) * u}px`);
          h.title = d.kind === "band" ? "Drag to change the bands' heights" : x ? "Drag to change the columns' widths" : "Drag to change the rows' heights";
          h.dataset.container = EC.path.text(p);
          h.dataset.axis = d.axis;
          h.dataset.index = String(d.index);
          h.dataset.col = d.col === null ? "" : String(d.col);
          h.dataset.band = String(d.band || 0);
          h.dataset.kind = d.kind || "";
          host.append(h);
        }
      }
    }

    /**
     * The selected node's resize handle (pv-handle) goes before the layout's own: every size handle a target draws for
     * its panel or view (class pv-size-grip) and every section divider has the part under it cut out, so hover, cursor,
     * tooltip and drag there are the node's, and the rest of the layout's handle works as before. With no node handle
     * drawn nothing is cut. Called when the preview is drawn, after everything in it stands.
     */
    function yieldGrips() {
      const host = o.host(), handles = host ? [...host.querySelectorAll(".pv-handle")] : [];
      if (!handles.length) return;
      for (const h of handles) if (!h.title) h.title = "Drag to resize";
      const s = EC.geo.scale(host), cuts = handles.map((h) => h.getBoundingClientRect()).filter((r) => r.width && r.height);
      for (const grip of document.querySelectorAll("#preview .pv-size-grip, #preview .pv-section-grip")) {
        const g = grip.getBoundingClientRect(), n = (v) => Math.round((v / s) * 1000) / 1000;
        const holes = cuts.filter((r) => r.left < g.right && r.right > g.left && r.top < g.bottom && r.bottom > g.top)
          .map((r) => `M${n(r.left - g.left)} ${n(r.top - g.top)}h${n(r.width)}v${n(r.height)}h${n(-r.width)}Z`);
        if (holes.length) grip.style.clipPath = `path(evenodd, "M-99 -99H${n(g.width) + 99}V${n(g.height) + 99}H-99Z${holes.join("")}")`; // drawn and hit alike; the outline is well outside the handle, so a cut at its very edge counts too
      }
    }

    /** Drags a divider: the two sections beside it change, the others stay; every size becomes its length in units. */
    function dragDivider(e, h) {
      const p = EC.path.parse(h.dataset.container), axis = h.dataset.axis, i = +h.dataset.index, band = +h.dataset.band || 0, isBand = h.dataset.kind === "band";
      const spec = o.sections(p), bands = A.bandsOf(spec), grid = bands[band] || spec;
      const col = h.dataset.col === "" ? null : grid.columns[+h.dataset.col];
      const a = origin(p), s = o.sectionRoom ? o.sectionRoom(p) : o.size(p, []);
      const x = axis === "x", length = x ? s.w : s.h;
      let cuts, start = x ? a.x : a.y, snaps = [], guide = null, span = null;
      if (o.cells) { // the cuts as drawn (pins and what is in them included)
        const sec = sectionsOf(p), bandOf = (c) => c.band || 0;
        if (isBand) cuts = [0].concat(bands.map((_, b) => Math.max(...sec.cells.filter((c) => bandOf(c) === b).map((c) => c.y + c.h)) - a.y));
        else {
          const cells = sec.cells.filter((c) => bandOf(c) === band && (x ? c.row === 0 : c.col === +h.dataset.col));
          if (!x) start = cells[0].y;
          cuts = [0].concat(cells.map((c) => (x ? c.x + c.w - a.x : c.y + c.h - start)));
          if (x && bands.length > 1) { // the column dividers of the bands directly above and below: a divider here snaps to them
            const near = [band - 1, band + 1].filter((b) => b >= 0 && b < bands.length);
            snaps = sec.dividers.filter((d) => d.axis === "x" && near.includes(d.band || 0)).map((d) => ({ at: d.at - a.x, band: d.band || 0 }));
            const ext = (b) => { const cs = sec.cells.filter((c) => bandOf(c) === b); return [Math.min(...cs.map((c) => c.y)), Math.max(...cs.map((c) => c.y + c.h))]; };
            span = (b) => { const u = ext(band), v = ext(b); return [Math.min(u[0], v[0]), Math.max(u[1], v[1])]; };
          }
        }
      } else cuts = A.cuts(x ? grid.columns.map((c) => (c || {}).size) : col.rows, length);
      // a container as wide as its columns (o.grows: fit to columns): a column divider widens or narrows the column before
      // it and the container with it; the columns after it keep their sizes (not clamped at the next divider)
      const grows = o.cells && x && !isBand && !!(o.grows && o.grows(p));
      let moved = false, was = null;
      const before = ed.mark();
      /** The layout model: the section before the divider is pinned at its new size; a pinned one after it gives what it takes. */
      const pinned = (to) => (sharesAt(p) && !grows ? shared(to) : pinnedAt(to));
      /**
       * Where the sections are shares (o.shares): every section's size written as drawn, the two beside the divider at
       * their new sizes, so the others keep their shares; a pin left in the data becomes a size.
       */
      const shared = (to) => {
        const list = isBand ? bands : x ? grid.columns : null, n = cuts.length - 1;
        if (!list) col.rows = Array.isArray(col.rows) ? col.rows : [];
        const was = list ? list.map((e) => (EC.isObj(e) ? [e.size, e.pin] : null)) : JSON.stringify({ rows: col.rows, pins: col.pins });
        const sizes = cuts.slice(1).map((v, k) => v - cuts[k]);
        sizes[i] = to - cuts[i]; sizes[i + 1] = cuts[i + 2] - to;
        for (let k = 0; k < n; k++) {
          const v = sizes[k] / GRAIN;
          if (list) { if (!EC.isObj(list[k])) list[k] = {}; list[k].size = v; delete list[k].pin; } else col.rows[k] = v;
        }
        if (!list) delete col.pins;
        const sec = sectionsOf(p);
        return true; // too small for what is in it too: what doesn't fit is the target's Problems
      };
      const pinnedAt = (to) => {
        const list = isBand ? bands : x ? grid.columns : null;
        const get = (k) => (list ? A.pinOf((list[k] || {}).pin) : A.pinOf((col.pins || [])[k]));
        const put = (k, v) => {
          if (list) { if (!EC.isObj(list[k])) list[k] = {}; if (v === null) delete list[k].pin; else list[k].pin = v; return; }
          if (!Array.isArray(col.pins)) col.pins = [];
          while (col.pins.length < col.rows.length) col.pins.push(null);
          col.pins[k] = v;
          if (!col.pins.some((q) => q !== null)) delete col.pins;
        };
        const keep = [get(i), get(i + 1)], size = to - cuts[i], next = cuts[i + 2] - to;
        put(i, size / GRAIN);
        if (keep[1] !== null && !grows) put(i + 1, next / GRAIN);
        return true; // too small for what is in it too: what doesn't fit is the target's Problems
      };
      const SNAP = 3; // units
      const showGuide = (sn) => {
        if (guide) { guide.remove(); guide = null; }
        if (!sn || !span) return;
        const host = o.host(), u = o.unit, px = 1 / EC.geo.scale(host), [t, b] = span(sn.band);
        guide = EC.draw.box("pv-snap band-line", `left:${(a.x + sn.at) * u - px / 2}px;top:${t * u}px;width:${px}px;height:${(b - t) * u}px`);
        host.append(guide);
      };
      C.drag((ev) => {
        let at = Math.round((C.point(ev)[axis] - start) / GRAIN) * GRAIN;
        const sn = snapOn() && snaps.length ? snaps.reduce((best, q) => (Math.abs(q.at - at) <= SNAP && (!best || Math.abs(q.at - at) < Math.abs(best.at - at)) ? q : best), null) : null;
        if (sn) at = Math.round(sn.at);
        const to = Math.max(cuts[i] + GRAIN, grows ? at : Math.min(cuts[i + 2] - GRAIN, at));
        const now = cuts.slice();
        now[i + 1] = to;
        if (!moved) {
          if (to === cuts[i + 1]) return;
          moved = dragging = true;
          was = JSON.stringify(ed.target.doc());
          ed.history.snapshot(was);
          ed.history.endField();
        }
        if (o.cells) pinned(to);
        else {
          const sizes = now.slice(1).map((v, k) => v - now[k]);
          if (x) grid.columns.forEach((c, k) => { if (!EC.isObj(grid.columns[k])) grid.columns[k] = {}; grid.columns[k].size = sizes[k]; });
          else col.rows = sizes;
        }
        ed.renderLive();
        showGuide(sn && to === at ? sn : null);
      }, (ev, cancelled) => {
        showGuide(null);
        dragging = false;
        if (moved && cancelled) C.takeBack(was);
        else if (moved) { ed.renderAll(); ed.guard(was, before); }
      });
    }

    /**
     * Ctrl-click or Shift-click on an empty spot: the section there joins the selection (or leaves it), the innermost
     * container's: its row where its column has rows, else its column, else its band (a band of one column).
     */
    function tapSection(at, e) {
      if (!sectionsOn() || !o.cells) return;
      let best = null;
      for (const p of [[]].concat(o.containers())) {
        const sec = sectionsOf(p), c = sec && sec.cells.find((q) => at.x >= q.x && at.x < q.x + q.w && at.y >= q.y && at.y < q.y + q.h);
        if (c && sec.cells.length > 1 && (!best || p.length > best.p.length)) best = { p, c, cs: sec.cells };
      }
      if (!best) return;
      const { p, c, cs } = best, band = c.band || 0, rows = cs.filter((q) => (q.band || 0) === band && q.col === c.col).length, cols = new Set(cs.filter((q) => (q.band || 0) === band).map((q) => q.col)).size;
      const path = rows > 1 ? C.entryPath(p, c.col, c.row, band) : cols > 1 ? C.entryPath(p, c.col, null, band) : banded(p) ? C.bandPath(p, band) : null;
      if (path) ed.pick(path, { shiftKey: true, ctrlKey: e.ctrlKey, metaKey: e.metaKey });
    }

    function marquee(e) {
      const add = e.shiftKey || e.ctrlKey || e.metaKey, base = add ? ed.selection.filter((p) => p.length) : [];
      if (!add && ed.sel.length) ed.select([]);
      const host = o.host(), from = C.point(e), box = el("div", "pv-marquee");
      let r = null;
      host.append(box);
      C.drag((ev) => {
        const to = C.point(ev);
        r = { x: Math.min(from.x, to.x), y: Math.min(from.y, to.y), w: Math.abs(to.x - from.x), h: Math.abs(to.y - from.y) };
        box.setAttribute("style", `left:${r.x * o.unit}px;top:${r.y * o.unit}px;width:${r.w * o.unit}px;height:${r.h * o.unit}px`);
      }, (ev, cancelled) => {
        box.remove();
        if (cancelled) return;
        if (!r || (r.w <= 0.5 && r.h <= 0.5)) { if (add) tapSection(from, e); return; }
        const hit = o.nodes().filter((n) => n.x < r.x + r.w && r.x < n.x + n.w && n.y < r.y + r.h && r.y < n.y + n.h).map((n) => n.path);
        const list = base.concat(hit.filter((p) => !base.some((q) => EC.path.same(p, q))));
        ed.select(list.length ? list : []);
      });
    }

    // ---------- the bar over the preview: what can be done with the selection ----------

    const ICONS = {
      left: "M2 1.5v13M4.5 4h9v2.5h-9zM4.5 9.5h5V12h-5z", centre: "M8 1.5v13M3.5 4h9v2.5h-9zM5.5 9.5h5V12h-5z", right: "M14 1.5v13M2.5 4h9v2.5h-9zM6.5 9.5h5V12h-5z",
      top: "M1.5 2h13M4 4.5h2.5v9H4zM9.5 4.5H12v5H9.5z", middle: "M1.5 8h13M4 3.5h2.5v9H4zM9.5 5.5H12v5H9.5z", bottom: "M1.5 14h13M4 2.5h2.5v9H4zM9.5 6.5H12v5H9.5z",
      across: "M1.5 2v12M14.5 2v12M6.5 4h3v8h-3z", down: "M2 1.5h12M2 14.5h12M4 6.5h8v3H4z",
      width: "M2 2.5h12v3H2zM2 13h12M2 13l2-1.8M2 13l2 1.8M14 13l-2-1.8M14 13l-2 1.8M2 8.5h12v1.5H2z", height: "M2.5 2h3v12h-3zM13 2v12M13 2l-1.8 2M13 2l1.8 2M13 14l-1.8-2M13 14l1.8-2M8.5 2H10v12H8.5z", size: "M1.5 1.5h7v7h-7zM7.5 7.5h7v7h-7z",
      midX: "M1.5 1.5h13v13h-13zM8 3.5v9M5.5 6.5h5v3h-5z", midY: "M1.5 1.5h13v13h-13zM3.5 8h9M6.5 5.5h3v5h-3z",
      cellX: "M1.5 1.5h13v13h-13zM8 1.5v13M4.5 6.5h7v3h-7z", cellY: "M1.5 1.5h13v13h-13zM1.5 8h13M6.5 4.5h3v7h-3z",
      spreadX: "M1.5 1.5h13v13h-13zM3.5 6h2v4h-2zM7 6h2v4H7zM10.5 6h2v4h-2z", spreadY: "M1.5 1.5h13v13h-13zM6 3.5h4v2H6zM6 7h4v2H6zM6 10.5h4v2H6z",
    };
    const slot = el("div", "arrange off"), bar = el("div", "arrange-bar pv-card");
    slot.append(bar);
    stage.classList.add("free"); // room for the bar
    stage.prepend(slot);
    let shown = "";

    /** Changes the selected nodes' places or sizes: one undo step, none when nothing changes. */
    function change(paths, fn, settle) {
      const was = JSON.stringify(ed.target.doc()), before = ed.mark();
      fn(paths);
      if (ed.target.prepare) ed.target.prepare();
      if (JSON.stringify(ed.target.doc()) === was) return false;
      ed.history.snapshot(was);
      ed.history.endField();
      ed.renderAll();
      if (!ed.guard(was, before)) return false;
      // settle: the same again while it still moves something (the host may size a container by what is in it, and
      // so move the centre it was put on), in the same undo step: a second press then changes nothing
      for (let k = 0; settle && k < 4; k++) {
        const now = JSON.stringify(ed.target.doc()), mark = ed.mark();
        fn(C.top());
        if (ed.target.prepare) ed.target.prepare();
        if (JSON.stringify(ed.target.doc()) === now) break;
        ed.renderAll();
        if (!ed.guard(now, mark, { drop: false })) break;
      }
      return true;
    }
    const placed = (sums) => (paths) => sums(paths.map(rectOf)).forEach((r, i) => { const n = o.rect(paths[i]); n.x = r.x; n.y = r.y; });
    const sized = (w, h) => (paths) => {
      const first = o.rect(paths[0]), kept = paths.slice(1).filter((p) => !o.resizable(p)).length;
      for (const p of paths.slice(1)) if (o.resizable(p)) { const r = o.rect(p); o.fit(p, w ? first.w : r.w, h ? first.h : r.h); }
      if (kept) ed.toast(kept === 1 ? "One keeps its size: it is fixed" : `${kept} keep their size: it is fixed`);
    };

    function drawBar() {
      const paths = C.top(), home = paths.length ? parentOf(paths[0]) : null;
      if (paths.length > 1 && paths.every((p) => C.entryOf(p))) return entryBar(paths);
      // a path with no rectangle (one the target can't measure) gets no bar rather than an error
      const on = paths.length && !dragging && paths.every((p) => EC.path.same(parentOf(p), home) && (!o.movable || o.movable(p)) && !!o.rect(p));
      slot.classList.toggle("off", !on);
      if (!on) { shown = ""; return; }
      const n = paths.length, room = o.size(home, paths), b = EC.geo.bounds(paths.map((p) => o.rect(p))), it = n > 1 ? "them" : "it", inWhat = o.called(home);
      const sizes = n > 1 && paths.slice(1).some(o.resizable), fits = { x: EC.isNum(room.w) && b.w <= room.w, y: EC.isNum(room.h) && b.h <= room.h };
      const sec = sectionsOf(home), a0 = origin(home);
      const cell = sec ? A.cellOf(sec.cells, { x: b.x + a0.x, y: b.y + a0.y, w: b.w, h: b.h }) : null, grows = !!(o.grows && o.grows(home));
      const state = JSON.stringify([home, a0, n, o.called(paths[0]), inWhat, sizes, fits, grows, cell]); // all its buttons use: those of a container like this one aren't this one's
      if (state === shown) return;
      shown = state;
      bar.innerHTML = "";
      const add = (icon, title, fn, off, settle) => {
        const x = el("button");
        x.title = title;
        x.dataset.do = icon;
        x.disabled = !!off;
        x.innerHTML = `<svg viewBox="0 0 16 16"><path d="${ICONS[icon]}"/></svg>`;
        x.addEventListener("click", () => change(C.top(), fn, settle));
        bar.append(x);
      };
      const line = () => bar.append(el("span", "sep"));
      if (n > 1) {
        const at = (axis, where) => placed((rs) => A.align(rs, axis, where));
        add("left", "Align left", at("x", 0)); add("centre", "Align centres", at("x", 0.5), false, true); add("right", "Align right", at("x", 1));
        line();
        add("top", "Align tops", at("y", 0)); add("middle", "Align middles", at("y", 0.5), false, true); add("bottom", "Align bottoms", at("y", 1));
        line();
      }
      if (n > 2) {
        add("across", "Space evenly across: the outer two stay, what doesn't divide goes to the middle gaps", placed((rs) => A.distribute(rs, "x")));
        add("down", "Space evenly down: the outer two stay, what doesn't divide goes to the middle gaps", placed((rs) => A.distribute(rs, "y")));
        line();
      }
      if (n > 1) {
        const as = `as the first selected (${o.called(paths[0])})` + (sizes ? "" : ": the others' sizes are fixed");
        add("width", "Same width " + as, sized(true, false), !sizes); add("height", "Same height " + as, sized(false, true), !sizes); add("size", "Same size " + as, sized(true, true), !sizes);
        line();
      }
      const centre = (axis) => placed((rs) => { const s = o.size(home, C.top()), v = seenSpace(home, { x: a0.x, y: a0.y, w: s.w, h: s.h }); return A.centre(rs, { x: v.x - a0.x, y: v.y - a0.y, w: v.w, h: v.h }, axis); });
      add("midX", grows ? `${inWhat} is as wide as what stands in it: centre ${it} across ${o.cells ? "its cell" : "its section"}` : fits.x ? `Centre ${it} across ${inWhat}` : `Nothing to centre ${it} in across`, centre("x"), grows || !fits.x, true);
      add("midY", fits.y ? `Centre ${it} down ${inWhat}` : `Nothing to centre ${it} in down`, centre("y"), !fits.y, true);
      if (cell) {
        // the cell as it is when used (its size may follow what is in it): the space seen around it, whole units for Spread
        const now = () => {
          const s = sectionsOf(home), a = origin(home), rs = C.top().map((p) => o.rect(p)).filter(Boolean), bb = rs.length ? EC.geo.bounds(rs) : b;
          const c = (s && A.cellOf(s.cells, { x: bb.x + a.x, y: bb.y + a.y, w: bb.w, h: bb.h })) || cell, v = seenSpace(home, c);
          const seen = { x: v.x - a.x, y: v.y - a.y, w: v.w, h: v.h }, whole = (lo, len) => [Math.round(lo), Math.round(lo + len) - Math.round(lo)];
          const [sx, sw] = whole(seen.x, seen.w), [sy, sh] = whole(seen.y, seen.h);
          return { seen, spread: { x: sx, y: sy, w: sw, h: sh } };
        };
        line();
        const its = o.cells ? "its cell" : "its section";
        add("cellX", `Centre ${it} across ${its}`, placed((rs) => A.centre(rs, now().seen, "x", grows)), false, true); // growing: a half unit widens it, so the gaps come out equal
        add("cellY", `Centre ${it} down ${its}`, placed((rs) => A.centre(rs, now().seen, "y")), false, true);
        if (n > 1) {
          // a cell that grows with what is in it, too narrow for them side by side: spreading would only widen it
          const tight = grows && paths.map(o.rect).reduce((t, r) => t + r.w, 0) > now().seen.w;
          add("spreadX", tight ? `Too narrow to spread them across ${its}: put them side by side first, or pin its width` : `Spread across ${its}: equal gaps, the ends included`, placed((rs) => A.spread(rs, now().spread, "x")), tight, true);
          add("spreadY", `Spread down ${its}: equal gaps, the ends included`, placed((rs) => A.spread(rs, now().spread, "y")), false, true);
        }
      }
    }

    /**
     * The bar for two or more bands, columns or rows selected together: Same width (columns) or Same height (rows,
     * bands), as for items; greyed out, saying why, when they aren't siblings (C.entriesPlan).
     */
    function entryBar(paths) {
      const plan = C.entriesPlan(paths), state = JSON.stringify(["entries", paths, plan && plan.why, !!dragging]);
      slot.classList.toggle("off", !plan || dragging);
      if (!plan || dragging || state === shown) return;
      shown = state;
      bar.innerHTML = "";
      const across = plan.kind === "column", x = el("button");
      x.dataset.do = across ? "width" : "height";
      x.disabled = !!plan.why;
      x.title = plan.why || plan.title;
      x.innerHTML = `<svg viewBox="0 0 16 16"><path d="${ICONS[across ? "width" : "height"]}"/></svg>`;
      x.addEventListener("click", () => change(C.top(), (ps) => C.makeEqual(ps)));
      bar.append(x);
    }

    // ---------- the layout model: a container's columns and rows as entries (o.cells) ----------
    //
    // An entry's path is its container's path, then "sections", "columns", the column (from 0), and for a row "rows"
    // and the row. With bands (two or more) a column's path is "sections", "bands", the band, "columns", ...; a band's
    // ends at the band. It points into the sections spec, which may not be written yet (one column with one row).

    const cellName = (c) => `${c.band ? `Band ${c.band + 1}, column` : "Column"} ${c.col + 1}, row ${c.row + 1}`;
    const banded = (p) => { const s = o.sections ? o.sections(p) : null; return !!(s && Array.isArray(s.bands) && s.bands.length > 1); };
    /** Whether a cell is in an entry (a band, a column of it, or a row). */
    const inEntry = (en, c) => (c.band || 0) === en.band && (en.kind === "band" || (c.col === en.col && (en.row === null || c.row === en.row)));
    /** {container, band, col, row, kind ("band", "column", "row")} when a path is an entry's (col null for a band, row null for a band or a column); else null. */
    C.entryOf = (path) => {
      const k = path.lastIndexOf("sections");
      if (k < 0) return null;
      const container = path.slice(0, k);
      let i = k + 1, band = 0;
      if (path[i] === "bands") {
        if (!Number.isInteger(path[i + 1])) return null;
        band = path[i + 1];
        i += 2;
        if (path.length === i) return { container, band, col: null, row: null, kind: "band" };
      }
      if (path[i] !== "columns" || !Number.isInteger(path[i + 1])) return null;
      if (path.length === i + 2) return { container, band, col: path[i + 1], row: null, kind: "column" };
      if (path.length === i + 4 && path[i + 2] === "rows" && Number.isInteger(path[i + 3])) return { container, band, col: path[i + 1], row: path[i + 3], kind: "row" };
      return null;
    };
    /** A column's entry path (row null), or a row's; in band `band` (left out: the first). */
    C.entryPath = (p, col, row, band) => (banded(p) ? p.concat("sections", "bands", band || 0) : p.concat("sections")).concat("columns", col).concat(row === null || row === undefined ? [] : ["rows", row]);
    /**
     * Sections selected together, when every path is a band's, a column's or a row's: {ens, kind, title, why}. why (in
     * words) when they can't be given one size: of different kinds, containers, bands or columns. title: what Same width
     * / Same height does to them.
     * Null for anything else.
     */
    C.entriesPlan = (paths) => {
      const ens = paths.map(C.entryOf);
      if (paths.length < 2 || ens.some((e) => !e)) return null;
      const a = ens[0], kind = a.kind, many = { band: "bands", column: "columns", row: "rows" }[kind], word = kind === "column" ? "width" : "height";
      const out = { ens, kind, why: null, title: "" };
      if (ens.some((e) => e.kind !== kind)) out.why = "Same size works on one kind at a time: select only columns, only rows or only bands";
      else if (ens.some((e) => !EC.path.same(e.container, a.container))) out.why = `Select ${many} of one container: these are in different ones`;
      else if (kind !== "band" && ens.some((e) => e.band !== a.band)) out.why = `Select ${many} of one band: these are in different bands`;
      else if (kind === "row" && ens.some((e) => e.col !== a.col)) out.why = "Select rows of one column: these are in different columns";
      if (out.why) return out;
      const line = lineOf(a), pinned = ens.filter((e) => line.pin(indexIn(e)) !== null).length;
      out.title = sharesAt(a.container) ? `Same ${word}: the ${ens.length} selected ${many} share their ${word} equally; the others keep theirs`
        : `Same ${word}: every one is pinned at ` + (pinned ? `the first selected pinned one's ${word}` : `the first selected one's ${word} as drawn`)
          + (pinned && pinned < ens.length ? "; the ones not pinned are pinned too" : "");
      return out;
    };
    /** An entry's place in its line of siblings: a band's, a column's or a row's index. */
    const indexIn = (e) => (e.kind === "band" ? e.band : e.kind === "column" ? e.col : e.row);
    /**
     * The line of siblings an entry is in, read and written in its container's sections spec: pin(k), setPin(k, v),
     * weight(k) (1 when none is given), setWeight(k, v), drawn(k) (its length as drawn, in units).
     */
    function lineOf(en) {
      const p = en.container, spec = o.sections(p) || {}, bands = A.bandsOf(spec), grid = bands[en.band] || spec, sec = sectionsOf(p), cells = sec ? sec.cells : [];
      const weight = (v) => (EC.isNum(v) && v > 0 ? v : 1);
      const ext = (cs) => (cs.length ? Math.max(...cs.map((c) => c.y + c.h)) - Math.min(...cs.map((c) => c.y)) : 0);
      if (en.kind === "band") {
        const list = Array.isArray(spec.bands) ? spec.bands : [], at = (k) => (EC.isObj(list[k]) ? list[k] : (list[k] = {}));
        return { pin: (k) => A.pinOf((list[k] || {}).pin), setPin: (k, v) => { at(k).pin = v; }, weight: (k) => weight((list[k] || {}).size),
          setWeight: (k, v) => { delete at(k).pin; if (v === 1) delete at(k).size; else at(k).size = v; }, drawn: (k) => ext(cells.filter((c) => (c.band || 0) === k)) };
      }
      if (!Array.isArray(grid.columns)) grid.columns = [{ rows: [1] }];
      if (en.kind === "column") {
        const list = grid.columns, at = (k) => (EC.isObj(list[k]) ? list[k] : (list[k] = {}));
        return { pin: (k) => A.pinOf((list[k] || {}).pin), setPin: (k, v) => { at(k).pin = v; }, weight: (k) => weight((list[k] || {}).size),
          setWeight: (k, v) => { delete at(k).pin; if (v === 1) delete at(k).size; else at(k).size = v; }, drawn: (k) => { const c = cells.find((q) => (q.band || 0) === en.band && q.col === k); return c ? c.w : 0; } };
      }
      const col = EC.isObj(grid.columns[en.col]) ? grid.columns[en.col] : (grid.columns[en.col] = {});
      if (!Array.isArray(col.rows) || !col.rows.length) col.rows = [1];
      const pins = () => { if (!Array.isArray(col.pins)) col.pins = []; while (col.pins.length < col.rows.length) col.pins.push(null); return col.pins; };
      return { pin: (k) => A.pinOf((col.pins || [])[k]), setPin: (k, v) => { pins()[k] = v; }, weight: (k) => weight(col.rows[k]),
        setWeight: (k, v) => { col.rows[k] = v; if (Array.isArray(col.pins)) { col.pins[k] = null; if (!col.pins.some((q) => A.pinOf(q) !== null)) delete col.pins; } },
        drawn: (k) => { const c = cells.find((q) => (q.band || 0) === en.band && q.col === en.col && q.row === k); return c ? c.h : 0; } };
    }
    /**
     * Same width / Same height for sections selected together (C.entriesPlan, siblings only), one change (one undo
     * step). Every one is pinned at one length: the first selected pinned one's pin, or with none pinned the first
     * selected one's length as drawn; one that shares by its size (weight) becomes pinned too. Where the sections are
     * shares (o.shares: Designer: Grid's expanded view, which has no pins) they stay shares: their drawn lengths
     * are split in whole grains (what doesn't divide goes to the first ones), so the others keep theirs. Refused, with
     * a toast, when the container can't hold it; a container as wide as its columns (o.grows) is checked at the width
     * it will have, as a column divider's drag is.
     */
    C.makeEqual = (paths) => {
      const plan = C.entriesPlan(paths);
      if (!plan || plan.why) return false;
      const a = plan.ens[0], p = a.container, was = JSON.stringify(o.sections(p) || null);
      const line = lineOf(a), idx = plan.ens.map(indexIn), grows = plan.kind === "column" && !sharesAt(p) && !!(o.grows && o.grows(p));
      let widens = 0; // growing: what the container's width changes by
      if (!sharesAt(p)) {
        const first = idx.find((k) => line.pin(k) !== null);
        const v = first !== undefined ? line.pin(first) : A.pinOf(line.drawn(idx[0]) / GRAIN);
        if (v === null) return false;
        for (const k of idx) { widens += v * GRAIN - line.drawn(k); line.setPin(k, v); }
      }
      const pinned = idx.filter((k) => line.pin(k) !== null), free = idx.filter((k) => line.pin(k) === null);
      if (pinned.length) { const v = line.pin(pinned[0]); for (const k of pinned) line.setPin(k, v); }
      if (free.length > 1) {
        if (sharesAt(p)) {
          const total = free.reduce((t, k) => t + Math.round(line.drawn(k) / GRAIN), 0), n = free.length, base = Math.floor(total / n);
          let rest = total - base * n;
          for (const k of free.slice().sort((x, y) => x - y)) line.setWeight(k, base + (rest-- > 0 ? 1 : 0));
        } else {
          const mean = Math.round((free.reduce((t, k) => t + line.weight(k), 0) / free.length) * 100) / 100;
          for (const k of free) line.setWeight(k, mean);
        }
      }
      o.setSections(p, A.tidy(o.sections(p)));
      return true; // one size even where what is in them doesn't fit: the target's Problems say so
    };
    /** Ctrl+A with bands, columns or rows selected: every sibling of the first (its band's columns, its column's rows, the bands). False otherwise. */
    C.selectSiblings = () => {
      const en = ed.selection.length ? C.entryOf(ed.selection[0]) : null, sec = en && sectionsOf(en.container);
      if (!sec) return false;
      const p = en.container, cs = sec.cells;
      const list = en.kind === "band" ? [...new Set(cs.map((c) => c.band || 0))].map((b) => C.bandPath(p, b))
        : en.kind === "column" ? [...new Set(cs.filter((c) => (c.band || 0) === en.band).map((c) => c.col))].map((c) => C.entryPath(p, c, null, en.band))
          : cs.filter((c) => (c.band || 0) === en.band && c.col === en.col).map((c) => C.entryPath(p, en.col, c.row, en.band));
      if (list.length < 2) return false;
      ed.select(list);
      return true;
    };
    /** The inspector's part for bands, columns or rows selected together: what Same width / Same height on the bar does, or why it can't. Null otherwise. */
    C.entriesFields = (paths) => {
      const plan = C.entriesPlan(paths);
      if (!plan) return null;
      const F = ed.fields, kinds = new Set(plan.ens.map((e) => e.kind)), n = plan.ens.length;
      const what = kinds.size > 1 ? `${n} sections` : `${n} ${{ band: "bands", column: "columns", row: "rows" }[plan.kind]}`;
      return F.section(what, F.help(plan.why || `${plan.title}: the ${plan.kind === "column" ? "Same width" : "Same height"} button on the bar above the canvas.`),
        F.help("Ctrl-click or Shift-click in the Outline, or on an empty spot of a section on the canvas, adds one to the selection; Ctrl+A selects all of a selected one's siblings."));
    };
    /** A band's entry path (only while the container has two or more). */
    C.bandPath = (p, band) => p.concat("sections", "bands", band);
    /** Whether an entry's band, column or row is there. */
    C.entryExists = (path) => {
      const en = C.entryOf(path), sec = en && sectionsOf(en.container);
      if (!sec || (en.kind === "band" && !banded(en.container))) return false;
      return sec.cells.some((c) => inEntry(en, c));
    };
    /** The section a node stands in, as {container, band, col, row}; null when it is in none. */
    C.cellOfNode = (path) => {
      const it = o.item && o.item(path), m = it && A.sectionParts(it.section);
      return m ? { container: parentOf(path), band: m.band, col: m.col, row: m.row } : null;
    };
    /**
     * A node dragged in the Outline onto a band, column or row (into that cell: a band's or column's first row) or onto
     * another node (before it, in its cell), in its own container. Returns {why: "other"} (another container), {why:
     * "none"} (nowhere to go), {same: true} (onto itself), or {id (the cell), before (the node it goes before, or null:
     * after the last node in that cell), moved (whether its cell changes)}. Nothing is changed: the target moves it in
     * its own list in an edit, and calls C.settle when it moved.
     */
    C.dropPlan = (src, target) => {
      const p = parentOf(src), it = o.item && o.item(src);
      if (!it) return { why: "none" };
      let id = null, before = null;
      const en = C.entryOf(target);
      if (en) {
        if (!EC.path.same(en.container, p)) return { why: "other" };
        const cells = (cellsIn(p) || []).filter((c) => (c.band || 0) === (en.band || 0) && (en.col === null || en.col === undefined || c.col === en.col) && (en.row === null || en.row === undefined || c.row === en.row));
        const cell = cells.sort((a, b) => a.col - b.col || a.row - b.row)[0];
        if (!cell) return { why: "none" };
        id = A.sectionId(cell);
      } else {
        const t = o.item(target);
        if (!t) return { why: "none" };
        if (!EC.path.same(parentOf(target), p)) return { why: "other" };
        if (t === it) return { same: true };
        before = target;
        id = A.sectionRef(t.section);
      }
      if (!id) return { why: "none" };
      return { id, before, moved: A.sectionRef(it.section) !== id };
    };
    /** A node moved into cell `id` of its container (C.dropPlan): kept there, at the cell's start (one grain in, at least 4 units). */
    C.settle = (path, id) => {
      const it = o.item(path), cell = A.cellById(cellsIn(parentOf(path)) || [], id), r = o.rect(path), d = Math.max(4, GRAIN);
      it.section = id;
      if (cell) { r.x = cell.x + d; r.y = cell.y + d; }
    };
    /**
     * A copy placed below what it was copied from (clearSpot's opts.below, Duplicate), inside its cell as it is cut
     * now (neither wider nor taller: a host whose cells grow downwards gives them the room first): 1. directly below
     * `near`, where free; 2. unless its row (or band) is pinned, what stands below `near` in the cell moves down so the
     * copy fits there, the nearest a gap clear of it, all still inside the cell; 3. the first free place below `near` in
     * the cell, then anywhere free in it. False when none is found: clearSpot's own order then places it (beside
     * first: a cell that grows across, o.grows, widens), or opts.why says there is no room.
     */
    const belowFirst = (p, path, near, r, cell, id, GAP, free) => {
      const others = o.children(p).filter((q) => !EC.path.same(q, path) && !(o.under && o.under(q)) && o.item(q) && A.sectionRef(o.item(q).section) === id).map((q) => ({ q, r: o.rect(q) })).filter((e) => e.r);
      const within = (x) => x >= cell.x && x + r.w <= cell.x + cell.w + 1e-6, fitsDown = (y, h) => y + (h === undefined ? r.h : h) <= cell.y + cell.h + 1e-6;
      const put = (x, y) => { r.x = x; r.y = y; return true; };
      const bx = near.x, by = near.y + near.h + GAP;
      if (within(bx) && fitsDown(by) && free(bx, by)) return put(bx, by);
      // 2. the cell grows downwards unless its row (or band) is pinned
      const spec = o.sections(p), band = (A.bandsOf(spec)[cell.band || 0]) || {}, col = ((band.columns || [])[cell.col || 0]) || {};
      const pinned = !!spec && (A.pinOf(band.pin) !== null || (Array.isArray(col.pins) && A.pinOf(col.pins[cell.row || 0]) !== null));
      const below = others.filter((e) => e.r.y >= near.y + near.h - 1e-6);
      if (!pinned && below.length && within(bx)) {
        const step = Math.max(0, by + r.h + GAP - Math.min(...below.map((e) => e.r.y)));
        const moved = (e) => (below.includes(e) ? { x: e.r.x, y: e.r.y + step, w: e.r.w, h: e.r.h } : e.r);
        const hit = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
        const copy = { x: bx, y: by, w: r.w, h: r.h }, rest = others.map(moved).concat([near]);
        if (fitsDown(by) && below.every((e) => fitsDown(e.r.y + step, e.r.h)) && !rest.some((m) => hit(copy, m)) && !below.some((e) => others.some((f) => !below.includes(f) && hit(moved(e), f.r)))) {
          for (const e of below) e.r.y += step;
          return put(bx, by);
        }
      }
      // 3. the first free place below it, then anywhere free in the cell, no wider than the cell
      const rs = others.map((e) => e.r).concat([near]);
      const xs = [...new Set([bx, cell.x + GAP].concat(rs.map((m) => m.x), rs.map((m) => m.x + m.w + GAP)))].filter(within).sort((a, b) => a - b);
      const ys = [...new Set([by, cell.y + GAP].concat(rs.map((m) => m.y), rs.map((m) => m.y + m.h + GAP)))].sort((a, b) => a - b);
      const ok = (x, y) => y >= cell.y && fitsDown(y) && free(x, y) && !hitAny(x, y);
      const hitAny = (x, y) => near && x < near.x + near.w && near.x < x + r.w && y < near.y + near.h && near.y < y + r.h;
      for (const y of ys.filter((v) => v >= by).concat(ys.filter((v) => v < by))) for (const x of xs) if (ok(x, y)) return put(x, y);
      return false;
    };
    /**
     * A node that overlaps another in its cell goes to the first free place there (a column fitted to what stands in it
     * widens, o.grows), top to bottom, left to right: beside or under `near` first ({x, y, w, h}: what it was copied
     * from), then the cell's start, then beside or under each node there. Nodes that may sit under others stay where
     * they are. With opts.below (Duplicate), below `near` first, the cell growing downwards rather than across
     * (belowFirst). True when moved (the target's keeper should then take where it stands now as its place).
     */
    C.clearSpot = (path, near, opts) => {
      const it = o.item && o.item(path);
      if (!it || (o.under && o.under(path))) return false;
      const p = parentOf(path), GAP = Math.max(4, GRAIN), r = o.rect(path), id = A.sectionRef(it.section);
      const mine = o.children(p).filter((q) => !EC.path.same(q, path) && !(o.under && o.under(q)) && o.item(q) && A.sectionRef(o.item(q).section) === id).map((q) => Object.assign({}, o.rect(q)));
      const free = (x, y) => x >= 0 && y >= 0 && !mine.some((m) => x < m.x + m.w && m.x < x + r.w && y < m.y + m.h && m.y < y + r.h);
      if (free(r.x, r.y)) return false;
      const cells = cellsIn(p) || [], s = o.size(p, []), cell = A.cellById(cells, id) || cells[0] || { x: 0, y: 0, w: (s && s.w) || 0, h: (s && s.h) || 0 };
      const grows = !!(o.grows && o.grows(p)), fits = (x) => grows || x + r.w <= cell.x + cell.w;
      if (near && opts && opts.below) {
        if (belowFirst(p, path, near, r, cell, id, GAP, free)) return true;
        // no room in its cell: beside it where the cell grows across (o.grows), else no place at all
        const bx = near.x + near.w + GAP;
        if (grows && free(bx, near.y) && near.y + r.h <= cell.y + cell.h + 1e-6) { r.x = bx; r.y = near.y; return true; }
        r.x = near.x; r.y = near.y + near.h + GAP; // no room: made all the same, below it (over what is there, or past the cell: the target's Problems say so)
        return true;
      }
      const spots = [].concat(near ? [[near.x + near.w + GAP, near.y], [near.x, near.y + near.h + GAP]] : [], [[cell.x + GAP, cell.y + GAP]],
        mine.flatMap((m) => [[m.x + m.w + GAP, m.y], [m.x, m.y + m.h + GAP]]).sort((a, b) => a[1] - b[1] || a[0] - b[0]));
      const at = spots.find(([x, y]) => x >= cell.x && fits(x) && free(x, y)) || [cell.x + GAP, Math.max(cell.y, ...mine.map((m) => m.y + m.h)) + GAP];
      r.x = at[0];
      r.y = at[1];
      return true;
    };
    /** A container's columns and rows for the outline, each node under its row (row(path) gives the node's outline row). */
    C.outlineRows = (p, row) => {
      const sec = sectionsOf(p), spec = o.sections(p), kids = o.children(p);
      if (!sec) return kids.map(row);
      const idOf = (q) => { const it = o.item && o.item(q); return it && A.sectionRef(it.section); };
      const placed = new Set(), bands = A.bandsOf(spec), inBand = (b) => sec.cells.filter((c) => (c.band || 0) === b);
      const columns = (b) => [...new Set(inBand(b).map((c) => c.col))].map((i) => {
        const mine = inBand(b).filter((c) => c.col === i), col = ((bands[b] || {}).columns || [])[i] || {};
        const pin = A.pinOf(col.pin), pins = Array.isArray(col.pins) ? col.pins : [];
        return { path: C.entryPath(p, i, null, b), kind: "column", name: `${i + 1}`, badge: `${mine[0].w / GRAIN} wide${pin ? ", pinned" : ""}`, draggable: true, // reordered among its band's columns (C.moveEntry)
          kids: mine.map((c) => ({ path: C.entryPath(p, i, c.row, b), kind: "row", name: `${c.row + 1}`, badge: `${c.h / GRAIN} high${A.pinOf(pins[c.row]) ? ", pinned" : ""}`, draggable: true,
            kids: kids.filter((q) => idOf(q) === A.sectionId(c)).map((q) => { placed.add(q); return row(q); }) })) };
      });
      const list = banded(p)
        ? bands.map((bd, b) => { const cs = inBand(b), h = Math.max(...cs.map((c) => c.y + c.h)) - Math.min(...cs.map((c) => c.y));
          return { path: C.bandPath(p, b), kind: "band", name: `${b + 1}`, badge: `${h / GRAIN} high${A.pinOf((bd || {}).pin) ? ", pinned" : ""}`, draggable: true, kids: columns(b) }; })
        : columns(0);
      return list.concat(kids.filter((q) => !placed.has(q)).map(row));
    };
    /** Applies a change from arrange.js (addColumn, addRow, removeSection) to a container; returns the result. */
    const apply = (p, r) => {
      if (r.why) return r;
      const items = o.children(p).map((q) => o.item(q)).filter(Boolean), from = new Map(items.map((it) => [it, A.sectionRef(it.section)]));
      o.setSections(p, A.tidy(r.spec));
      A.renumber(items, r.map);
      if (o.forget && r.removed) o.forget(items.filter((it) => from.get(it) && r.removed(from.get(it)))); // from the removed one: they stay where they stand
      return r;
    };
    /** Adds a column to a container after `after` (null: at the end); returns its entry path, or {why}. */
    C.addColumn = (p, after, band) => { const r = apply(p, A.addColumn(o.sections(p), after, band, !!(o.grows && o.grows(p)))); return r.why ? r : C.entryPath(p, r.col, null, r.band); };
    /** Adds a row to a container's column after `after` (null: at the end), in band `band`; returns its entry path, or {why}. */
    C.addRow = (p, col, after, band) => { const r = apply(p, A.addRow(o.sections(p), col, after, band)); return r.why ? r : C.entryPath(p, r.col, r.row, r.band); };
    /** Adds a band after `after` (null: at the end), with one column and one row; returns its entry path, or {why}. */
    C.addBand = (p, after) => { const r = apply(p, A.addBand(o.sections(p), after)); return r.why ? r : C.bandPath(p, r.band); };
    /**
     * A band, column or row dragged in the Outline onto another of its kind: it goes before that one, or after it with
     * `after`. Only among its siblings: a column among its band's columns, a row in its own column, a band among the
     * page's bands, all in the same container. Returns {why}, {same: true} (it would stay where it is), or {en (the
     * dragged entry), from, to (indexes, `to` where it ends up), path (its entry path once moved)}. Nothing is changed.
     */
    C.movePlan = (src, target, after) => {
      const a = C.entryOf(src), b = C.entryOf(target);
      if (!a || !C.entryExists(src)) return { why: "there is nothing there to move" };
      const what = a.kind === "band" ? "A band" : a.kind === "column" ? "A column" : "A row";
      if (!b || b.kind !== a.kind) return { why: `${what} moves onto another ${a.kind}: drop it on one to put it before it (on its lower half: after it)` };
      if (!EC.path.same(a.container, b.container)) return { why: `${what} moves only among its own ${a.kind}s, in its own ${a.container.length ? "group" : "page"}: moving it into another isn't possible` };
      if (a.kind !== "band" && (a.band || 0) !== (b.band || 0)) return { why: `${what} moves only among the ${a.kind}s of its own band` };
      if (a.kind === "row" && a.col !== b.col) return { why: "A row moves only within its own column" };
      if (!C.entryExists(target)) return { why: "there is nothing there to move it to" };
      const index = (en) => (en.kind === "band" ? en.band : en.kind === "column" ? en.col : en.row);
      const from = index(a);
      let to = index(b) + (after ? 1 : 0);
      if (from < to) to--;
      if (to === from) return { same: true };
      const p = a.container;
      return { en: a, from, to, path: a.kind === "band" ? C.bandPath(p, to) : a.kind === "column" ? C.entryPath(p, to, null, a.band) : C.entryPath(p, a.col, to, a.band) };
    };
    /**
     * Moves a band, column or row (C.movePlan), with everything in it: its size, pin and dividers go with it, and what
     * stands in it keeps its place within it (clamped inside, should the cell now be smaller). Returns the plan.
     */
    C.moveEntry = (src, target, after) => {
      const plan = C.movePlan(src, target, after);
      if (plan.why || plan.same) return plan;
      const { en, from, to } = plan, p = en.container, before = cellsIn(p) || [];
      const items = o.children(p).map((q) => o.item(q)).filter(Boolean);
      const held = o.children(p).map((q) => {
        const it = o.item(q), id = it && A.sectionRef(it.section), c = id && A.cellById(before, id), r = c && o.rect(q);
        return r ? { it, r, dx: r.x - c.x, dy: r.y - c.y } : null;
      }).filter(Boolean);
      const spec = o.sections(p);
      const r = en.kind === "band" ? A.moveBand(spec, from, to) : en.kind === "column" ? A.moveColumn(spec, from, to, en.band) : A.moveRow(spec, en.col, from, to, en.band);
      if (r.why) return r;
      o.setSections(p, A.tidy(r.spec));
      A.renumber(items, r.map);
      const now = cellsIn(p) || [];
      for (const h of held) {
        const c = A.cellById(now, A.sectionRef(h.it.section));
        if (!c) continue;
        h.r.x = h.r.w > c.w ? c.x : Math.max(c.x, Math.min(c.x + c.w - h.r.w, c.x + h.dx));
        h.r.y = h.r.h > c.h ? c.y : Math.max(c.y, Math.min(c.y + c.h - h.r.h, c.y + h.dy));
      }
      return plan;
    };
    // ---------- moving a band, column or row into another parent ----------
    //
    // A row goes into another column, a column into another band, a band among another container's bands: in the same
    // container or another (a group, a page), with everything in it. What it carries goes with it (sizes, pins, cut
    // sizes); what stands in it keeps its place in it (from its cell's corner) and goes to the new container's list.
    // The container it goes into grows to hold it as it does for anything put in it (the designer's own rules, which may
    // refuse it with a reason); the one it left keeps a plain row or column when it was the last. One undo step.
    //
    // Optional builder hooks: o.holder(path): the container an Outline row or zone stands for (a page's entry: its
    // canvas), null for none, undefined to decide here. o.canHaveCells(p): a container without columns and rows may be
    // given them (its contents become Column 1 › Row 1). o.bandsIn(p): whether a container may have bands. o.take(paths)
    // lifts nodes out of their lists (their objects, in order); o.give(p, nodes) puts them in container p's list(s),
    // returning their paths.

    const KIND_HINT = {
      row: "a row goes before or after another row (drop it on one; on its lower half: after it), at the end of a column (drop it on the column), or into a group or page (drop it on it: at the end of its last column)",
      column: "a column goes before or after another column (drop it on one; on its lower half: after it), at the end of a band (drop it on the band), or into a group or page (drop it on it: after its last column)",
      band: "a band goes before or after another band (drop it on one; on its lower half: after it), on this page or another",
    };
    const canGrid = (p) => cellsAt(p) || !!(o.canHaveCells && o.canHaveCells(p));
    const bandsAllowed = (p) => (o.bandsIn ? !!o.bandsIn(p) : true);
    /** The container an Outline row or zone at `path` stands for, or null. */
    C.holderOf = (path) => {
      if (o.holder) { const h = o.holder(path); if (h !== undefined) return h; }
      if (!path.length) return canGrid([]) ? [] : null;
      return o.containers().some((c) => EC.path.same(c, path)) ? path : null;
    };
    /** The nodes standing in an entry, with their cells: [{path, node, cell}]. */
    const heldIn = (en) => {
      const p = en.container, cells = (cellsIn(p) || []).filter((c) => inEntry(en, c));
      if (!o.item) return [];
      return o.children(p).map((q) => {
        const it = o.item(q), id = it && A.sectionRef(it.section), cell = id && cells.find((c) => A.sectionId(c) === id);
        return cell ? { path: q, node: it, cell } : null;
      }).filter(Boolean);
    };
    /** A path once the nodes at `gone` are taken out of their lists (they all stood before it, or elsewhere). */
    const shifted = (path, gone) => {
      const out = path.slice();
      for (let k = 1; k < path.length; k++) {
        if (!Number.isInteger(path[k])) continue;
        const n = gone.filter((g) => g.length === k + 1 && Number.isInteger(g[k]) && g[k] < path[k] && EC.path.same(g.slice(0, k), path.slice(0, k))).length;
        out[k] -= n;
      }
      return out;
    };
    /**
     * Where a band, column or row `a` (C.entryOf; `src` its path, or null when it comes from a view not shown) goes when
     * dropped on `target` (`after`: on its lower half). Returns {why}, {same: true}, {reorder: plan, target, after}
     * (among its own siblings: C.moveEntry(src, target, after)), or {to: {container, band, col, at}} (`at` null: at the
     * end).
     */
    C.spotFor = (a, src, target, after_) => {
      const what = a.kind === "band" ? "A band" : a.kind === "column" ? "A column" : "A row", hint = KIND_HINT[a.kind];
      const b = C.entryOf(target);
      const own = (to) => !!src && EC.path.same(to.container, a.container) && (a.kind === "band" || (to.band || 0) === (a.band || 0)) && (a.kind !== "row" || to.col === a.col);
      const toEnd = (to) => { // into its own parent, at the end: a reorder
        const sec = sectionsOf(a.container), n = a.kind === "row" ? sec.cells.filter((c) => (c.band || 0) === (a.band || 0) && c.col === a.col).length : a.kind === "column" ? new Set(sec.cells.filter((c) => (c.band || 0) === (a.band || 0)).map((c) => c.col)).size : A.bandsOf(o.sections(a.container)).length;
        const last = a.kind === "row" ? C.entryPath(to.container, a.col, n - 1, a.band) : a.kind === "column" ? C.entryPath(to.container, n - 1, null, a.band) : C.bandPath(to.container, n - 1);
        const plan = C.movePlan(src, last, true);
        return plan.why || plan.same ? plan : { reorder: plan, target: last, after: true };
      };
      let to = null;
      if (b) {
        if (!C.entryExists(target)) return { why: "there is nothing there to move it to" };
        if (b.kind === a.kind) {
          to = { container: b.container, band: b.band, col: b.col, at: (a.kind === "band" ? b.band : a.kind === "column" ? b.col : b.row) + (after_ ? 1 : 0) };
          if (own(to)) { const plan = C.movePlan(src, target, after_); return plan.why || plan.same ? plan : { reorder: plan, target, after: after_ }; }
        } else if (a.kind === "row" && b.kind === "column") to = { container: b.container, band: b.band, col: b.col, at: null };
        else if (a.kind === "column" && b.kind === "band") to = { container: b.container, band: b.band, col: null, at: null };
        else return { why: hint };
        if (own(to)) return toEnd(to);
      } else {
        const h = C.holderOf(target);
        if (!h) return { why: hint };
        if (a.kind === "band") return { why: hint };
        if (!canGrid(h)) return { why: `${o.called(h)} has no columns or rows of its own: drop it on a group there, or on a ${a.kind === "row" ? "column or row" : "column"} in one` };
        const bands = A.bandsOf(o.sections(h)), band = bands.length - 1, cols = Array.isArray((bands[band] || {}).columns) && bands[band].columns.length ? bands[band].columns.length : 1;
        to = { container: h, band, col: a.kind === "row" ? cols - 1 : null, at: null };
        if (own(to)) return toEnd(to);
      }
      if (!o.take || !o.give) return { why: `${what} moves only among its own ${a.kind}s here` };
      if (a.kind === "band" && !bandsAllowed(to.container)) return { why: `${what} can't go into ${o.called(to.container)}: it has no bands` };
      if (!canGrid(to.container)) return { why: `${o.called(to.container)} has no columns or rows of its own` };
      if (src) { // nothing goes into what it holds
        const mine = heldIn(a).map((h) => h.path);
        if (mine.some((q) => EC.path.startsWith(to.container, q))) return { why: `${what} can't go into ${o.called(to.container)}: it holds it` };
      }
      return { to };
    };
    /** As spotFor, for an entry of the view shown. */
    C.spot = (src, target, after_) => {
      const a = C.entryOf(src);
      if (!a || !C.entryExists(src)) return { why: "there is nothing there to move" };
      return C.spotFor(a, src, target, after_);
    };
    /**
     * Lifts an entry out of its container (C.spot said where it goes): its spec piece, and what stands in it, taken out
     * of the container's lists with its place in its cell. Returns {kind, piece, held: [{node, col, row, dx, dy}], gone
     * (their paths before), from}. `to` (a path, optional) comes back as it is once they are gone.
     */
    C.take = (src, to) => {
      const en = C.entryOf(src), p = en.container, held = heldIn(en);
      const spec = o.sections(p);
      const r = en.kind === "row" ? A.takeRow(spec, en.col, en.row, en.band) : en.kind === "column" ? A.takeColumn(spec, en.col, en.band) : A.takeBand(spec, en.band);
      if (r.why) return r;
      const stay = o.children(p).filter((q) => !held.some((h) => EC.path.same(h.path, q))).map((q) => o.item && o.item(q)).filter(Boolean);
      const parts = held.map((h) => { const rr = o.rect(h.path); return { node: h.node, col: h.cell.col, row: h.cell.row, dx: rr.x - h.cell.x, dy: rr.y - h.cell.y }; });
      o.setSections(p, A.tidy(r.spec));
      if (o.taken && !r.left) o.taken(p, en.kind, r.piece); // what it was cut at goes with it: a container that fits its contents shrinks by it
      A.renumber(stay, r.map);
      const gone = held.map((h) => h.path);
      if (gone.length) o.take(gone);
      return { kind: en.kind, piece: r.piece, held: parts, gone, from: p, to: to ? shifted(to, gone) : undefined };
    };
    /**
     * Puts what C.take lifted at `to` ({container, band, col, at}): the piece into the spec, what stood in it into the
     * container, each in its cell at its place there. Returns the entry's path, or {why}.
     */
    C.place = (parcel, to) => {
      const p = to.container, spec = o.sections(p), k = parcel.kind;
      const r = k === "row" ? A.putRow(spec, to.col, to.at, to.band, parcel.piece) : k === "column" ? A.putColumn(spec, to.at, to.band, parcel.piece) : A.putBand(spec, to.at, parcel.piece);
      if (r.why) return r;
      const items = o.children(p).map((q) => o.item && o.item(q)).filter(Boolean);
      o.setSections(p, A.tidy(r.spec));
      if (!spec) for (const q of o.children(p)) { // it had none (an older group), so its items had no section: they stood in its one column and row
        const it = o.item && o.item(q);
        if (it && !A.sectionRef(it.section)) { it.section = "c1r1"; items.push(it); }
      }
      if (o.placed) o.placed(p, k, parcel.piece); // and grows by it where it lands
      A.renumber(items, r.map);
      const paths = parcel.held.length ? o.give(p, parcel.held.map((h) => h.node)) : [];
      if ((typeof o.widens === "function" ? o.widens(p) : o.widens) && k !== "band" && paths.length) widen(p, r.band, r.col, Math.max(...parcel.held.map((h, i) => Math.max(0, h.dx) + ((o.rect(paths[i]) || {}).w || 0))));
      const cells = cellsIn(p) || [];
      parcel.held.forEach((h, i) => {
        const id = A.sectionId(k === "row" ? { band: r.band, col: r.col, row: r.row } : k === "column" ? { band: r.band, col: r.col, row: h.row } : { band: r.band, col: h.col, row: h.row });
        const it = o.item && o.item(paths[i]);
        if (it) it.section = id;
        const c = A.cellById(cells, id), rr = o.rect(paths[i]);
        if (c && rr) { rr.x = Math.max(c.x, c.x + h.dx); rr.y = Math.max(c.y, c.y + h.dy); } // its place in its cell; the container grows to hold it, or the move is refused
      });
      return k === "band" ? C.bandPath(p, r.band) : C.entryPath(p, r.col, k === "row" ? r.row : null, r.band);
    };
    /**
     * A container that doesn't grow (o.widens: a page of fixed width): the column a row or column landed in widens to
     * hold what came with it as wide as it stood, by its weight (as a divider dragged), never past its pin or the room
     * the others leave. What still doesn't fit is the container's own Problems, as for a cell made smaller.
     */
    const widen = (p, band, col, need) => {
      const spec = o.sections(p), c = spec && (A.bandsOf(spec)[band || 0] || {}).columns && A.bandsOf(spec)[band || 0].columns[col];
      if (!EC.isObj(c) || c.pin !== undefined || A.bandsOf(spec)[band || 0].columns.length < 2) return;
      const width = () => { const cell = (cellsIn(p) || []).find((q) => (q.band || 0) === (band || 0) && q.col === col); return cell ? cell.w : 0; };
      if (width() >= need) return;
      const was = c.size, w0 = EC.isNum(was) && was > 0 ? was : 1;
      let lo = w0, hi = w0;
      for (let i = 0; i < 12 && width() < need; i++) { lo = hi; hi *= 2; c.size = hi; o.setSections(p, spec); }
      if (width() < need) { if (was === undefined) delete c.size; else c.size = was; o.setSections(p, spec); return; } // no room: as it was
      for (let i = 0; i < 20 && hi - lo > 0.01; i++) { const mid = (lo + hi) / 2; c.size = mid; o.setSections(p, spec); if (width() >= need) hi = mid; else lo = mid; }
      c.size = Math.ceil(hi * 100) / 100;
      o.setSections(p, spec);
    };
    /** Moves an entry of the view shown to where C.spot says (into another parent). Returns its new path, or {why}. */
    C.moveInto = (src, spot) => {
      const parcel = C.take(src, spot.to.container);
      if (parcel.why) return parcel;
      return C.place(parcel, Object.assign({}, spot.to, { container: parcel.to }));
    };

    /** Removes an entry; what stands in it goes to the one before it (the next for the first). Returns the entry selected after, or {why}. */
    C.removeEntry = (path) => {
      const en = C.entryOf(path), p = en.container;
      if (en.kind === "band") {
        const r = apply(p, A.removeBand(o.sections(p), en.band));
        if (r.why) return r;
        return banded(p) ? C.bandPath(p, Math.max(0, en.band - 1)) : C.entryPath(p, 0, null);
      }
      const r = apply(p, A.removeSection(o.sections(p), en.col, en.row, en.band));
      if (r.why) return r;
      return en.row === null ? C.entryPath(p, Math.max(0, en.col - 1), null, en.band) : C.entryPath(p, en.col, Math.max(0, en.row - 1), en.band);
    };
    /**
     * The layout model's outline, the same in every builder: under the root (what the layout is for: a plug-in, a device),
     * Layout (the layout-wide settings), then Pages, then the layout's other parts (t.entries, then t.after), side by side
     * as the layout file has them; each page holds its columns and rows (outlineRows) and what follows them. t: {root:
     * {path, kind, name, badge}, layout: {path, name, badge}, entries: [rows], after: [rows], pages: {path,
     * name, badge, list: [{path, name, badge, draggable, container (its columns and rows; null: kids), kids, after}],
     * zone}, item(path) (a node's row)}.
     */
    C.tree = (t) => {
      const page = (pg) => ({ path: pg.path, kind: "page", name: pg.name, badge: pg.badge || "", draggable: !!pg.draggable,
        kids: (pg.container ? C.outlineRows(pg.container, t.item) : pg.kids || []).concat(pg.after || []) });
      const pages = { path: t.pages.path, kind: "pages", name: t.pages.name || "", badge: t.pages.badge || "",
        kids: t.pages.list.map(page).concat(t.pages.zone ? [{ zone: t.pages.zone }] : []) };
      const layout = { path: t.layout.path, kind: "layout", name: t.layout.name || "", badge: t.layout.badge || "" };
      return [{ path: t.root.path, kind: t.root.kind, name: t.root.name, badge: t.root.badge || "", kids: [layout, pages].concat(t.entries || [], t.after || []) }];
    };

    /**
     * The inspector's part for a column or a row: its size, pinned or shared, and how many there are. opts.divider
     * (a column's): offer "show divider", the line at its left edge (`divider: true` on the column in the sections), with
     * this title. opts.rowDivider (a row's): the same for the line at the row's top, across its column (`row_dividers`
     * on the column, one per row).
     */
    C.entryFields = (path, opts) => {
      const en = C.entryOf(path), F = ed.fields, p = en.container, sec = sectionsOf(p);
      const tidy = () => o.setSections(p, A.tidy(o.sections(p)));
      // opts.background: offer a background ({list: colour names, title, help}; with an opacity % field unless alpha: false): a theme colour or #rrggbb[aa] filling the
      // whole band, column or row, under everything in it; a row's over its column's over its band's
      const bg = opts && opts.background, what0 = en.kind === "band" ? "band" : en.row === null ? "column" : "row";
      const fillField = (get, set) => F.text("background", { get, set: (v) => { set(A.fillOf(v)); tidy(); } },
        { list: (bg && bg.list) || [], colour: bg && bg.colour !== false, alpha: bg && bg.alpha !== false, placeholder: "none",
          title: (bg && bg.title) || `A colour filling this whole ${what0}, under everything in it. A row's is drawn over its column's, a column's over its band's` });
      if (en.kind === "band") {
        const cs = sec ? sec.cells.filter((c) => (c.band || 0) === en.band) : [];
        if (!cs.length) return null;
        const band = () => { const s = o.sections(p); if (!EC.isObj(s.bands[en.band])) s.bands[en.band] = {}; return s.bands[en.band]; };
        const h = (Math.max(...cs.map((c) => c.y + c.h)) - Math.min(...cs.map((c) => c.y))) / GRAIN, cols = new Set(cs.map((c) => c.col)).size, first = en.band === 0;
        const share = sharesAt(p) ? [F.field("Height", EC.el("span", "static", `${h}, a share of the window`), "Bands share the height by their sizes; drag a divider, or select several and use Same width or Same height on the bar")] : null;
        return F.section(`Band ${en.band + 1}`,
          ...(share || [F.number("pinned height", { get: () => A.pinOf(band().pin) || undefined, set: (v) => { if (A.pinOf(v) === null) delete band().pin; else band().pin = A.pinOf(v); tidy(); } },
            { placeholder: `shared (now ${h})`, title: `Fix this band's height in ${GRAINS}. Empty: it shares what the pinned ones leave evenly with the other bands. A band never grows: a change that leaves something taller than it is refused` })]),
          F.field("", F.checks([{ text: "show divider", on: !first && band().divider === true, disabled: first, title: first ? "The first band has nothing above it" : (opts && opts.bandDivider) || "A line across the page at this band's top",
            set: (on) => { if (on) band().divider = true; else delete band().divider; tidy(); } }], "one-col")),
          ...(bg ? [fillField(() => A.fillOf(band().background) || undefined, (v) => { if (v) band().background = v; else delete band().background; })] : []),
          ...(bg && bg.help ? [F.help(bg.help)] : []),
          F.help(`${cols} column${cols > 1 ? "s" : ""}; ${h} high. A band runs the page's full width with its own columns and rows. Add Column and Add Row in the Outline add to the selected band. Delete removes it; what stands in it goes to the band above (the one below for the first).`));
      }
      const cells = sec ? sec.cells.filter((c) => (c.band || 0) === en.band && c.col === en.col) : [], cell = en.row === null ? cells[0] : cells.find((c) => c.row === en.row);
      if (!cell) return null;
      const spec = () => { let s = o.sections(p); if (!s) { s = { columns: [{ rows: [1] }] }; o.setSections(p, s); } return s; };
      const grid = () => { const g = A.bandsOf(spec())[en.band]; if (!Array.isArray(g.columns) || !g.columns.length) g.columns = [{ rows: [1] }]; return g; };
      const column = () => { const g = grid(); if (!EC.isObj(g.columns[en.col])) g.columns[en.col] = {}; return g.columns[en.col]; };
      const shown = () => { const g = A.bandsOf(o.sections(p))[en.band]; return (g && Array.isArray(g.columns) && g.columns[en.col]) || {}; }; // read only: showing the fields writes nothing (column() makes what isn't there, to write in it)
      const pinField = en.row === null
        ? { get: () => A.pinOf(shown().pin) || undefined, set: (v) => { if (A.pinOf(v) === null) delete column().pin; else column().pin = A.pinOf(v); tidy(); } }
        : { get: () => A.pinOf((shown().pins || [])[en.row]) || undefined, set: (v) => {
          const c = column();
          if (!Array.isArray(c.rows)) c.rows = [1];
          if (!Array.isArray(c.pins)) c.pins = [];
          while (c.pins.length < c.rows.length) c.pins.push(null);
          c.pins[en.row] = A.pinOf(v);
          tidy();
        } };
      const what = en.row === null ? "width" : "height", size = (en.row === null ? cell.w : cell.h) / GRAIN;
      const own = banded(p) ? A.bandsOf(o.sections(p))[en.band] : null; // read only: drawing the inspector changes nothing
      const lone = en.row === null && !!own && !(Array.isArray(own.columns) && own.columns.length > 1); // a band's only column: always the page's full width
      if (lone) return F.section(`Column ${en.col + 1}`, F.help(`The band's only column: it runs the page's full width (${size}), so it has no width of its own to pin. ${cells.length} row${cells.length > 1 ? "s" : ""}. Add Column in the Outline splits the band.`));
      const parts = [
        sharesAt(p) ? F.field(en.row === null ? "Width" : "Height", EC.el("span", "static", `${size}, a share of the window`), `${en.row === null ? "Columns share the width" : "Rows share the column's height"} by their sizes; drag a divider, or select several and use Same width or Same height on the bar. What stands in it never makes it larger`) :
        F.number(`pinned ${what}`, pinField, { placeholder: `${(opts && opts.shared) || "shared"} (now ${size})`, title: `Fix this ${en.row === null ? "column's width" : "row's height"} in ${GRAINS}. Empty: ${(opts && opts.sharedTitle) || "it shares what the pinned ones leave evenly with the others"}, and grows to hold what stands in it` }),
        F.help(en.row === null
          ? `${cells.length} row${cells.length > 1 ? "s" : ""}; ${size} wide. Add Row in the Outline adds one to this column.${banded(p) ? " Its dividers snap to the columns of the bands above and below." : ""}`
          : `${size} high. Delete removes it; what stands in it goes to the row above (the one below for the first).`),
      ];
      if (en.row !== null && opts && opts.rowDivider) {
        const first = en.row === 0, list = () => { const c = shown(); return Array.isArray(c.row_dividers) ? c.row_dividers : []; };
        parts.splice(1, 0, F.field("", F.checks([{ text: "show divider", on: !first && list()[en.row] === true, disabled: first,
          title: first ? "The first row has nothing above it" : opts.rowDivider,
          set: (on) => { const c = column(), v = list().slice(); while (v.length <= en.row) v.push(false); v[en.row] = !!on; c.row_dividers = v; tidy(); } }], "one-col")));
      }
      if (en.row === null && opts && opts.divider) {
        const first = en.col === 0;
        parts.splice(1, 0, F.field("", F.checks([{ text: "show divider", on: !first && shown().divider === true, disabled: first,
          title: first ? "The first column has nothing before it" : opts.divider, set: (on) => { if (on) column().divider = true; else delete column().divider; tidy(); } }], "one-col")));
      }
      if (bg) {
        parts.splice(parts.length - 1, 0, en.row === null
          ? fillField(() => A.fillOf(shown().background) || undefined, (v) => { if (v) column().background = v; else delete column().background; })
          : fillField(() => A.fillOf((shown().row_backgrounds || [])[en.row]) || undefined, (v) => A.setRowBackground(column(), en.row, v)));
        if (bg.help) parts.push(F.help(bg.help));
      }
      return F.section(en.row === null ? `Column ${en.col + 1}` : `Row ${en.row + 1}`, ...parts);
    };
    /** The inspector's part for a container in the layout model: the dividers drawn in Bitwig, and how to give sections one size. opts: lines (false: no "show as divider lines" choice; else its title), help (the text over it). */
    C.containerFields = (p, opts) => {
      const F = ed.fields, s = o.sections(p);
      const parts = [F.help((opts && opts.help) || "Columns and rows: Add Column and Add Row in the Outline. They share the space evenly unless pinned, and grow to hold what stands in them.")];
      if (s && !(opts && opts.lines === false)) parts.push(F.field("", F.checks([{ text: "show as divider lines in Bitwig", on: !!s.lines, title: (opts && opts.lines) || "Bitwig draws a thin line on each divider. Off: guides in the editor only", set: (on) => { if (on) s.lines = true; else delete s.lines; } }], "one-col")));
      if (s) parts.push(F.help("To give some the same size, select them together (Ctrl-click or Shift-click in the Outline or on an empty spot of a section; Ctrl+A selects all of a selected one's siblings) and use Same width or Same height on the bar."));
      return F.section("Columns and rows", ...parts);
    };

    /** After the preview was drawn: the first selected is marked, and the bar shows what applies. */
    C.drawn = () => {
      const paths = C.top(), first = paths.length > 1 && ed.surface.nodeAt(paths[0]);
      if (first) first.classList.add("pv-first");
      drawSections();
      yieldGrips();
      drawBar();
    };

    /** Whether a point of the screen is within the outline of a drawn node: its own box, whatever its drawing covers. */
    const outlined = (n, x, y) => { const r = n.getBoundingClientRect(); return x >= r.left && x < r.right && y >= r.top && y < r.bottom; };
    /**
     * The movable nodes at a point of the screen, topmost first (each once): those whose outline holds it. Where none
     * does, the one that visibly draws there, past its outline (a long text); the empty part of a drawing (an svg's own
     * box) is nobody's.
     */
    C.stackAt = (x, y, host) => {
      const out = [];
      let past = null;
      for (const el of document.elementsFromPoint(x, y)) {
        const n = el.closest("[data-path]");
        if (!n || !host.contains(n)) continue;
        const p = EC.path.parse(n.dataset.path);
        if (!p.length || (o.movable && !o.movable(p)) || out.some((q) => EC.path.same(q, p))) continue;
        if (outlined(n, x, y)) out.push(p);
        else if (!past && el.localName !== "svg") past = p;
      }
      return out.length || !past ? out : [past];
    };
    /**
     * Alt-click (no drag): selects the next node under the pointer after the one selected, so a node under another
     * (an item on a box, the box under it) can be reached. Null without Alt, or with one node there.
     */
    const alt = (e, stack) => {
      if (!e.altKey || stack.length < 2) return null;
      const was = ed.selection.length === 1 ? ed.selection[0] : null;
      return () => {
        const i = was ? stack.findIndex((q) => EC.path.same(q, was)) : -1;
        if (i >= 0) ed.select(stack[(i + 1) % stack.length]);
      };
    };

    stage.addEventListener("pointerdown", (e) => ed.guarded(() => press(e)));

    // ---------- right-click: Select (every node under the pointer, topmost first), then the target's own entries ----------
    let ctxAnchor = null, hot = [];
    const unmark = () => { for (const n of hot) n.classList.remove("pv-hot", "hot"); hot = []; };
    const mark = (p) => {
      unmark();
      const t = EC.path.text(p), n = ed.surface && ed.surface.nodeAt ? ed.surface.nodeAt(p) : null;
      if (n) hot.push(n);
      for (const r of document.querySelectorAll("#outline .on-row")) if (r.dataset.path === t) hot.push(r);
      hot.forEach((x) => x.classList.add(x.classList.contains("on-row") ? "hot" : "pv-hot"));
    };
    /** The Outline's type and name for each node, by path. */
    const outlineNames = () => {
      const out = new Map(), walk = (rows) => { for (const r of rows || []) { if (r.zone) continue; out.set(EC.path.text(r.path), r); walk(r.kids); } };
      try { const o2 = ed.target.outline && ed.target.outline(); walk(o2 && o2.rows); } catch (err) { /* names from called() */ }
      return out;
    };
    stage.addEventListener("contextmenu", (e) => ed.guarded(() => {
      const host = o.host();
      if (e.defaultPrevented || !host || ed.preview || e.target.closest("button, input, select, label, .pv-card")) return;
      const stack = C.stackAt(e.clientX, e.clientY, host), more = (o.contextItems && o.contextItems(e)) || [];
      if (!stack.length && !more.length) return;
      e.preventDefault();
      const names = outlineNames();
      const list = stack.map((p, i) => {
        const r = names.get(EC.path.text(p)), text = r ? [r.kind, r.name].filter((s) => s !== undefined && s !== null && s !== "").join(" ") : o.called(p);
        return [text || EC.path.text(p), () => { unmark(); ed.select(p); }, i ? "Under the one above it" : "On top", { group: "Select", checked: ed.isSelected(p), hover: (on) => (on ? mark(p) : unmark()) }];
      });
      if (!ctxAnchor) { ctxAnchor = document.createElement("span"); ctxAnchor.className = "ec-ctx-anchor"; document.body.append(ctxAnchor); }
      ctxAnchor.style.left = e.clientX + "px"; ctxAnchor.style.top = e.clientY + "px";
      ed.fields.openMenu(ctxAnchor, list.concat(more.map((m, i) => (i === 0 && list.length ? [m[0], m[1], m[2], Object.assign({ group: "" }, m[3] || {})] : m))));
    }));
    function press(e) {
      const host = o.host();
      if (e.button || !host || e.target.closest("button, input, select, label, .pv-card")) return;
      if (e.target === stage && (e.offsetX >= stage.clientWidth || e.offsetY >= stage.clientHeight)) return; // its scroll bars
      e.preventDefault();
      if (document.activeElement && document.activeElement !== document.body) document.activeElement.blur();
      const div = e.target.closest(".pv-section-grip");
      if (div && host.contains(div)) return dragDivider(e, div);
      const n = e.target.closest("[data-path]");
      let path = n && host.contains(n) ? EC.path.parse(n.dataset.path) : [], tap = null;
      const handle = e.target.classList.contains("pv-handle");
      const plain = !e.altKey && !e.shiftKey && !e.ctrlKey && !e.metaKey;
      // what a node draws past its outline isn't it: the press is for what stands there, or for the empty spot
      if (path.length && !handle && e.target !== n && !outlined(n, e.clientX, e.clientY)) path = C.stackAt(e.clientX, e.clientY, host)[0] || [];
      if (path.length && !handle && (e.ctrlKey || e.metaKey) && !e.shiftKey) { // Ctrl (Cmd): down through the items there, one per click
        const stack = C.stackAt(e.clientX, e.clientY, host), at = stack.findIndex((q) => ed.isSelected(q));
        const next = stack.length ? stack[(at + 1) % stack.length] : path; // the one below the selected one, back to the top after the last
        if (stack.length) path = at >= 0 ? stack[at] : stack[0];
        if (o.movable && !o.movable(path)) return ed.select(ed.nodeOf(path));
        return grab(e, path, false, () => ed.select(next)); // a drag moves what is selected; a click selects the next one alone
      }
      const held = path.length && !handle && plain && !ed.isSelected(path) ? C.stackAt(e.clientX, e.clientY, host).find((q) => ed.isSelected(q)) : null;
      if (held) path = held; // a press within the selected node keeps it (and drags it), whatever stands in front
      else if (path.length && !handle && under(path)) {
        // a press on a box (or line, background) picks what stands on it there; Alt-click again for the next one under it
        const stack = C.stackAt(e.clientX, e.clientY, host);
        const at = stack.findIndex((q) => !under(q));
        if (at >= 0) path = stack[at];
        tap = alt(e, stack);
      } else if (path.length && !handle && e.altKey) tap = alt(e, C.stackAt(e.clientX, e.clientY, host));
      if (path.length && o.movable && !o.movable(path)) ed.pick(ed.nodeOf(path), e);
      else if (path.length) grab(e, path, handle && o.resizable(path), tap);
      else marquee(e);
    }

    return C;
  };
})(window);
