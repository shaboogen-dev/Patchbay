// Offline test of the editor core's columns and rows (arrange.js): the even split, pinned sizes, growing to hold what
// stands in a cell, the reasons given when it can't, and adding and removing columns and rows.
//
//   node test/core/sizing_test.js
//
// Prints SIZING_TEST_PASS / _FAIL and exits 0 / 1.
"use strict";
const fs = require("fs"), path = require("path"), vm = require("vm");

const core = path.join(__dirname, "..", "..", "package", "core");
const window = { EditorCore: {} };
vm.runInNewContext(fs.readFileSync(path.join(core, "base.js"), "utf8"), { window, document: {}, navigator: {}, setTimeout, clearTimeout, console });
vm.runInNewContext(fs.readFileSync(path.join(core, "arrange.js"), "utf8"), { window });
const EC = window.EditorCore, A = EC.arrange;

let failed = 0;
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
function check(name, got, want) {
  if (same(got, want)) return;
  failed++;
  console.log(`FAIL ${name}\n  got  ${JSON.stringify(got)}\n  want ${JSON.stringify(want)}`);
}
const room = (w, h) => ({ x: 0, y: 0, w, h });
const sizes = (r) => ({ w: [...new Set(r.cells.map((c) => `${c.col}:${c.w}`))].map((s) => +s.split(":")[1]), h: r.cells.map((c) => c.h), why: r.why });

// the even split, as before (no pins, nothing in the cells)
check("even columns", A.lengths([{}, {}, {}].map((e, i) => ({ name: "c" + i })), 100, "columns").sizes, [33, 34, 33]);
check("weights as before", A.lengths([{ weight: 1 }, { weight: 3 }], 100, "columns").sizes, A.cuts([1, 3], 100).slice(1).map((v, i, a) => v - (i ? a[i - 1] : 0)));
check("no sections: nothing without all", A.sections(null, room(100, 50)).cells.length, 0);
check("no sections, all: one cell", A.sections(null, room(100, 50), { all: true }).cells, [{ x: 0, y: 0, w: 100, h: 50, col: 0, row: 0 }]);
check("old spec unchanged", sizes(A.sections({ columns: [{ size: 1, rows: [1, 1] }, { size: 2 }] }, room(90, 60))), { w: [30, 60], h: [30, 30, 60], why: null });

// pinned sizes: the others share what is left evenly
check("pinned column", A.lengths([{ pin: 40, name: "Column 1" }, { name: "Column 2" }, { name: "Column 3" }], 100, "columns").sizes, [40, 30, 30]);
check("pinned row", sizes(A.sections({ columns: [{ rows: [1, 1, 1], pins: [null, 20, null] }] }, room(50, 100), { all: true })).h, [40, 20, 40]);
check("all pinned: the last takes the rest", A.lengths([{ pin: 10, name: "a" }, { pin: 20, name: "b" }], 50, "rows").sizes, [10, 40]);
check("pins too big", A.lengths([{ pin: 60, name: "Row 1" }, { pin: 50, name: "Row 2" }], 100, "rows").why, "the pinned rows add up to 110, more than the 100 there is: unpin a row, or make one shorter");

// growing to hold what stands in a cell
const need = (m) => (i, j) => m[`${i},${j}`];
check("a row grows", sizes(A.sections({ columns: [{ rows: [1, 1] }] }, room(50, 100), { all: true, needs: need({ "0,0": { w: 10, h: 70 } }) })).h, [70, 30]);
check("a column grows", sizes(A.sections({ columns: [{}, {}, {}] }, room(90, 40), { all: true, needs: need({ "1,0": { w: 50, h: 5 } }) })).w, [20, 50, 20]);
check("grows around a pin", sizes(A.sections({ columns: [{ rows: [1, 1, 1], pins: [30, null, null] }] }, room(50, 100), { all: true, needs: need({ "0,2": { w: 1, h: 50 } }) })).h, [30, 20, 50]);
check("fits: no reason", A.sections({ columns: [{ rows: [1, 1] }] }, room(50, 100), { all: true, needs: need({ "0,0": { w: 1, h: 60 }, "0,1": { w: 1, h: 40 } }) }).why, null);

// the older A.share (equal gaps) is still there
check("A.share untouched", A.share(10, 3), A.share(10, 3).length === 3 ? A.share(10, 3) : null);
check("spread", A.spread([{ x: 0, y: 0, w: 10, h: 5 }, { x: 0, y: 0, w: 10, h: 5 }, { x: 0, y: 0, w: 10, h: 5 }], { x: 0, y: 0, w: 70, h: 5 }, "x").map((r) => r.x), [10, 30, 50]);

// refusals, with the reason
check("too tall for the column", A.sections({ columns: [{ rows: [1, 1] }] }, room(50, 100), { all: true, needs: need({ "0,0": { w: 1, h: 60 }, "0,1": { w: 1, h: 50 } }) }).why,
  "Row 1 and Row 2 need 110 high together, and there is only 100: make one of them shorter first");
check("a pin leaves too little", A.sections({ columns: [{ rows: [1, 1], pins: [60, null] }] }, room(50, 100), { all: true, needs: need({ "0,1": { w: 1, h: 50 } }) }).why,
  "Row 2 needs 50 high, and only 40 is left for it: make what is in it shorter first, or make another row shorter");
check("bigger than its pin", A.sections({ columns: [{ pin: 20 }, {}] }, room(100, 50), { all: true, needs: need({ "0,0": { w: 30, h: 1 } }) }).why,
  "Column 1 is pinned at 20, and what is in it needs 30: unpin the column, or make what is in it narrower");
check("rows of several columns are named by column", A.sections({ columns: [{}, { rows: [1, 1] }] }, room(100, 50), { all: true, needs: need({ "1,0": { w: 1, h: 40 }, "1,1": { w: 1, h: 20 } }) }).why,
  "Row 1 of column 2 and Row 2 of column 2 need 60 high together, and there is only 50: make one of them shorter first");
check("doesn't fit its pin: the pin stays, the others share the rest", A.lengths([{ pin: 20, need: 30, name: "a" }, { name: "b" }, { weight: 3, name: "c" }], 100, "columns").sizes, [20, 20, 60]);
check("doesn't fit beside a pin: the same", A.lengths([{ pin: 60, name: "a" }, { need: 50, name: "b" }], 100, "rows").sizes, [60, 40]);
check("all pinned, one too small: the last still takes the rest", A.lengths([{ pin: 10, need: 15, name: "a" }, { pin: 20, name: "b" }], 50, "rows").sizes, [10, 40]);
check("refused: the plain split stays", sizes(A.sections({ columns: [{ rows: [1, 1] }] }, room(50, 100), { all: true, needs: need({ "0,0": { w: 1, h: 90 }, "0,1": { w: 1, h: 90 } }) })).h, [50, 50]);

// adding and removing: the spec and the cells' IDs
const items = (...ids) => ids.map((section) => ({ section }));
let r = A.addColumn(null, null);
check("first added column", A.tidy(r.spec), { columns: [{ rows: [1] }, { rows: [1] }] });
r = A.addColumn({ columns: [{ rows: [1, 1] }, { rows: [1] }] }, 0);
let its = items("c1r1", "c1r2", "c2r1"); A.renumber(its, r.map);
check("column added after the first", [r.spec.columns.map((c) => c.rows.length), its.map((i) => i.section), r.col], [[2, 1, 1], ["c1r1", "c1r2", "c3r1"], 1]);
r = A.addRow({ columns: [{ rows: [1, 1], pins: [null, 20] }] }, 0, 0);
its = items("c1r1", "c1r2"); A.renumber(its, r.map);
check("row added after the first", [r.spec.columns[0].rows, r.spec.columns[0].pins, its.map((i) => i.section)], [[1, 1, 1], [null, null, 20], ["c1r1", "c1r3"]]);
// a new one takes the others' mean, so that it shares as they do (`least`: a container that is fitted to its columns after)
check("a row added to sized ones", A.addRow({ columns: [{ rows: [30, 20] }] }, 0, null).spec.columns[0].rows, [30, 20, 25]);
check("a column added to sized ones", A.addColumn({ columns: [{ size: 40, rows: [1] }, { size: 20, rows: [1] }] }, null).spec.columns.map((c) => c.size), [40, 20, 30]);
check("the same, the least", A.addColumn({ columns: [{ size: 40, rows: [1] }, { size: 20, rows: [1] }] }, null, 0, true).spec.columns[2], { rows: [1] });
check("a band added to sized ones", A.addBand({ bands: [{ size: 10, columns: [{ rows: [1] }] }, { size: 30, columns: [{ rows: [1] }] }] }, 0).spec.bands.map((b) => b.size), [10, 20, 30]);
r = A.removeSection({ columns: [{ rows: [1] }, { rows: [1, 1] }, { rows: [1] }] }, 1, null);
its = items("c1r1", "c2r1", "c2r2", "c3r1"); A.renumber(its, r.map);
check("middle column removed: its items to the one before", [r.spec.columns.length, its.map((i) => i.section)], [2, ["c1r1", "c1r1", "c1r1", "c2r1"]]);
r = A.removeSection({ columns: [{ rows: [1, 1] }, { rows: [1] }] }, 0, null);
its = items("c1r1", "c1r2", "c2r1"); A.renumber(its, r.map);
check("first column removed: its items to the next", its.map((i) => i.section), ["c1r1", "c1r1", "c1r1"]);
r = A.removeSection({ columns: [{ rows: [1, 1, 1], pins: [10, null, 30] }] }, 0, 0);
its = items("c1r1", "c1r2", "c1r3"); A.renumber(its, r.map);
check("first row removed: its items to the next", [r.spec.columns[0].pins, its.map((i) => i.section)], [[null, 30], ["c1r1", "c1r1", "c1r2"]]);
check("the last column stays", A.removeSection({ columns: [{ rows: [1, 1] }] }, 0, null).why, "a layout keeps at least one column");
check("the last row stays", A.removeSection({ columns: [{}, {}] }, 1, 0).why, "a column keeps at least one row");
check("one column, one row: no spec", A.tidy({ columns: [{ rows: [1] }] }), null);
check("a pin keeps the spec", A.tidy({ columns: [{ rows: [1], pin: 40 }] }), { columns: [{ rows: [1], pin: 40 }] });

// a column's own divider (its left edge), and the keeper keeping a distance from the left
check("divider shown", A.sections({ columns: [{}, { divider: true }, {}] }, room(90, 10)).dividers.filter((d) => d.axis === "x").map((d) => d.shown), [true, false]);
check("no divider before the first", A.tidy({ columns: [{ rows: [1], divider: true }, { rows: [1], divider: true }] }), { columns: [{ rows: [1] }, { rows: [1], divider: true }] });
check("a divider alone keeps no spec", A.tidy({ columns: [{ rows: [1], divider: true }] }), null);
{
  const k = A.keeper(), node = { section: "c1r1" }, rect = { x: 10, y: 10, w: 20, h: 20 };
  k.run("p", [{ x: 0, y: 0, w: 100, h: 100, col: 0, row: 0 }], [{ node, rect }], { fromLeft: true });
  k.run("p", [{ x: 0, y: 0, w: 200, h: 100, col: 0, row: 0 }], [{ node, rect }], { fromLeft: true });
  check("from the left: wider cell", [rect.x, rect.y], [10, 10]);
  k.run("p", [{ x: 50, y: 0, w: 200, h: 200, col: 0, row: 0 }], [{ node, rect }], { fromLeft: true });
  check("from the left: moved cell, taller (down: the same fraction)", [rect.x, rect.y], [60, 30]);
  rect.x = 40; // moved by hand, and its section narrows with it (a column fitted to what stands in it)
  k.run("p", [{ x: 50, y: 0, w: 150, h: 200, col: 0, row: 0 }], [{ node, rect }], { fromLeft: true });
  check("moved by hand while its section changed: where it was put", [rect.x, rect.y], [50, 30]);
}

// centre makes the column grow: a column fitted to what stands in it (Framework: Shell's fit to columns) has the same space
// seen on both sides of its contents; Centre (canvas.js, settle) repeats until nothing moves. One press lands, a second
// changes nothing, and the gaps seen are equal to within a unit; where whole units allow, exactly (a half unit goes to
// the end, and the column grows by it).
{
  const fitW = (rs, L, R) => { const s = Math.min(...rs.map((r) => r.x)), reach = Math.max(...rs.map((r) => r.x + r.w)); return Math.max(Math.ceil(reach - 1e-6), Math.round(reach + Math.max(0, s) + L - R)); };
  const press = (rs, L, R, Lc, Rc) => { // Lc, Rc: what the centre counts (the same as the fit's, unless testing a mismatch)
    let w = fitW(rs, L, R);
    for (let k = 0; k < 5; k++) {
      const next = A.centre(rs, { x: -Lc, y: 0, w: w + Lc + Rc, h: 100 }, "x", true), nw = fitW(next, L, R);
      if (same(next, rs) && nw === w) break;
      rs = next; w = nw;
    }
    return { rs, w };
  };
  const knob = (x, y) => ({ x, y, w: 54, h: 62 });
  const gaps = (r, L, R) => { const b = EC.geo.bounds(r.rs); return [b.x + L, r.w - (b.x + b.w) + R]; };
  for (const [name, rs, L, R] of [
    ["one knob, first column (Bitwig's edge)", [knob(0, 0)], 8 / 3, 0],
    ["two knobs, first column", [knob(0, 0), knob(9, 100)], 8 / 3, 0],
    ["one knob, last column (divider, bar gap)", [knob(1, 0)], -1, 2],
    ["one knob far in, last column", [knob(20, 0)], -1, 8 / 3],
  ]) {
    const one = press(rs, L, R, L, R), two = press(one.rs, L, R, L, R), g = gaps(one, L, R);
    check(`centre, fitted: ${name}: a second press changes nothing`, [two.rs, two.w], [one.rs, one.w]);
    check(`centre, fitted: ${name}: equal gaps`, Math.abs(g[0] - g[1]) <= 1, true);
  }
  // the user's TAL Dry / Wet (round 8): after the divider line, before the bar's gap; 1 and 2 units would be the
  // nearest the other way, but the column can grow: 2 and 2
  {
    const one = press([knob(1, 0)], -1, 2, -1, 2), g = gaps(one, -1, 2);
    check("centre, fitted: Dry / Wet lands exactly centred", [g[0], g[1], one.rs[0].x, one.w], [2, 2, 3, 57]);
  }
  // the round 7 fault: the centre counting no edge while the fit counts Bitwig's: every press widens the column
  const a = press([knob(0, 0), knob(0, 100)], 8 / 3, 0, 0, 0), b = press(a.rs, 8 / 3, 0, 0, 0);
  check("centre and fit counting different sides drift (why both count the same)", b.w > a.w, true);
}

// bands (round 9): a stack of grids, each with its own columns and rows; one band is today's spec
{
  const sm = { bands: [{ columns: [{}, {}, {}, {}, {}].map(() => ({ rows: [1, 1] })) }, { divider: true, pin: 40, columns: [{ pin: 150 }, {}] }] };
  const r = A.sections(sm, room(250, 201), { all: true });
  const b1 = r.cells.filter((c) => c.band === 0), b2 = r.cells.filter((c) => c.band === 1);
  check("bands: heights (band 2 pinned at 40)", [b1[0].y, Math.max(...b1.map((c) => c.y + c.h)), b2[0].y, b2[0].h], [0, 161, 161, 40]);
  check("bands: band 1 has 5 columns of 2 rows", [new Set(b1.map((c) => c.col)).size, b1.length], [5, 10]);
  check("bands: band 2's columns", b2.map((c) => [c.x, c.w]), [[0, 150], [150, 100]]);
  check("bands: a column divider runs its band's height only", r.dividers.filter((d) => d.axis === "x" && d.band === 1).map((d) => [d.at, d.from, d.to]), [[150, 161, 201]]);
  check("bands: the band divider runs across, shown", r.dividers.filter((d) => d.kind === "band").map((d) => [d.at, d.from, d.to, d.shown]), [[161, 0, 250, true]]);
  check("bands: IDs", [A.sectionId(b1[3]), A.sectionId(b2[1]), A.sectionRef("b1c2r1"), A.sectionRef("b2c1r1"), A.sectionRef("b0c1r1")], ["c2r2", "b2c2r1", "c2r1", "b2c1r1", null]);
  check("bands: one band is as before", A.sections({ bands: [{ columns: [{ size: 1 }, { size: 2 }] }] }, room(90, 60)).cells, A.sections({ columns: [{ size: 1 }, { size: 2 }] }, room(90, 60)).cells);
  const grown = A.sections({ bands: [{}, {}] }, room(100, 100), { all: true, needs: (i, j, b) => (b === 1 ? { w: 10, h: 70 } : null) });
  check("bands: a band never grows; what is too tall for it is refused", [grown.cells.map((c) => c.h), grown.why], [[50, 50], "Band 2 is 50 high, and what is in it needs 70: make the band taller (drag the line above or below it), or make what is in it shorter"]);
  // a band of one pinned column: it is drawn the band's full width, and what fits that width is kept (the r11 refusal)
  const one = A.sections({ bands: [{}, { columns: [{ pin: 187 }] }] }, room(307, 100), { all: true, needs: (i, j, b) => (b === 1 ? { w: 200, h: 20, ww: "Mode" } : null) });
  check("bands: a lone pinned column fills its band and holds what fits that", [one.cells.filter((c) => c.band === 1).map((c) => c.w), one.why], [[307], null]);
  const named = A.sections({ columns: [{ pin: 187 }, {}] }, room(307, 100), { all: true, needs: (i) => (i === 0 ? { w: 200, h: 20, ww: "Mode" } : null) });
  check("a refusal names the item", named.why, "Mode would be 200 wide, and Column 1 is pinned at 187: unpin the column, or make Mode narrower");
  check("tidy: a band's only column drops its pin and size", A.tidy({ bands: [{ columns: [{}, {}] }, { columns: [{ pin: 187, size: 189, rows: [1] }] }] }).bands[1], {});
  const fits = A.sections({ bands: [{}, {}] }, room(100, 100), { all: true, needs: (i, j, b) => (b === 1 ? { w: 10, h: 50 } : null) });
  check("bands: what fits its band is kept", [fits.cells.map((c) => c.h), fits.why], [[50, 50], null]);
  const pinned = A.sections({ bands: [{}, { pin: 70 }] }, room(100, 100), { all: true, needs: (i, j, b) => (b === 1 ? { w: 10, h: 70 } : null) });
  check("bands: a pinned band holds what is as tall as its pin", [pinned.cells.map((c) => c.h), pinned.why], [[30, 70], null]);
  // adding and removing bands; IDs follow
  const items = [{ section: "c1r1" }, { section: "c2r1" }];
  let s = { columns: [{}, {}] };
  let a = A.addBand(s, null); A.renumber(items, a.map); s = A.tidy(a.spec);
  check("add band: below, IDs of band 1 kept", [s.bands.length, a.band, items.map((i) => i.section)], [2, 1, ["c1r1", "c2r1"]]);
  check("add band: the new band is one column, one row", s.bands[1], {});
  a = A.addBand(s, -1); A.renumber(items, a.map); s = A.tidy(a.spec);
  check("add band above the first: band 1 becomes band 2", items.map((i) => i.section), ["b2c1r1", "b2c2r1"]);
  a = A.addColumn(s, null, 2); A.renumber(items, a.map); s = A.tidy(a.spec);
  check("add column in band 3", [s.bands[2].columns.length, a.band, a.col], [2, 2, 1]);
  a = A.removeBand(s, 0); A.renumber(items, a.map); s = A.tidy(a.spec);
  check("remove band 1: the others move up", [s.bands.length, items.map((i) => i.section)], [2, ["c1r1", "c2r1"]]);
  const moving = [{ section: "c2r1" }, { section: "b2c2r1" }];
  a = A.removeBand(s, 0); A.renumber(moving, a.map); s = A.tidy(a.spec);
  check("remove band to one: folds back to columns; what stood in it goes below", [Object.keys(s), moving.map((i) => i.section)], [["columns"], ["c2r1", "c2r1"]]);
  check("remove the last band: refused", !!A.removeBand({ columns: [{}] }, 0).why, true);
  check("tidy: no divider on the first band", A.tidy({ bands: [{ divider: true }, { divider: true }] }).bands.map((b) => b.divider), [undefined, true]);
}

// row dividers: a line at a row's top across its own column (row_dividers, beside rows and pins); as Layouts draws them
{
  const rowLines = (spec, w, h) => A.sections(spec, room(w, h)).dividers.filter((d) => d.axis === "y").map((d) => ({ at: d.at, from: d.from, to: d.to, shown: d.shown }));
  check("row divider: 81 high in 2 rows, at 41 (halves up), across its column only",
    rowLines({ columns: [{ rows: [1, 1], pin: 30, row_dividers: [false, true] }, {}] }, 100, 81), [{ at: 41, from: 0, to: 30, shown: true }]);
  check("row dividers: pinned [20, auto, auto] in 100, at 20 and 60",
    rowLines({ columns: [{ rows: [1, 1, 1], pins: [20, null, null], row_dividers: [false, true, true] }] }, 50, 100).map((d) => [d.at, d.shown]), [[20, true], [60, true]]);
  check("row dividers: only the ones set; a short list means false",
    rowLines({ columns: [{ rows: [1, 1, 1], row_dividers: [false, true] }] }, 50, 90).map((d) => d.shown), [true, false]);
  check("tidy: first row's dropped, trailing false trimmed, none left: no key",
    [A.tidy({ columns: [{ rows: [1, 1, 1], row_dividers: [true, true, false] }] }).columns[0].row_dividers,
      "row_dividers" in A.tidy({ columns: [{ rows: [1, 1], row_dividers: [true, false] }, {}] }).columns[0]], [[false, true], false]);
  let s = { columns: [{ rows: [1, 1], row_dividers: [false, true] }] };
  s = A.addRow(s, 0, 0).spec;
  check("a row added before it: the divider stays with its row", s.columns[0].row_dividers, [false, false, true]);
  s = A.tidy(A.removeSection(s, 0, 1).spec);
  check("the row before it removed: still with its row", s.columns[0].row_dividers, [false, true]);
  s = A.tidy(A.removeSection(s, 0, 0).spec);
  check("now the first row: no divider", s && s.columns ? "row_dividers" in s.columns[0] : false, false);
}

console.log(failed ? `SIZING_TEST_FAIL (${failed})` : "SIZING_TEST_PASS");
process.exit(failed ? 1 : 0);
