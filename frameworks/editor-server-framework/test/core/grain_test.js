// Offline test of the editor core's whole-grain sections and footprints (arrange.js, opts.grain and A.footprints): Grid
// Device Builder cuts its panel in whole cells (4 layout units) and keeps Grid slots out of the cells its Framework: Shell
// controls take.
//
//   node test/core/grain_test.js [--vectors <out.json>]
//
// Prints GRAIN_TEST_PASS / _FAIL and exits 0 / 1. With --vectors, also writes 2000 random control layouts and their
// footprints, for the Java build's own test (it must find the same clusters).
"use strict";
const fs = require("fs"), path = require("path"), vm = require("vm");

const core = path.join(__dirname, "..", "..", "package", "core");
const window = { EditorCore: {} };
vm.runInNewContext(fs.readFileSync(path.join(core, "base.js"), "utf8"), { window, document: {}, navigator: {}, setTimeout, clearTimeout, console });
vm.runInNewContext(fs.readFileSync(path.join(core, "arrange.js"), "utf8"), { window });
const A = window.EditorCore.arrange;

let failed = 0;
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
function check(name, got, want) {
  if (same(got, want)) return;
  failed++;
  console.log(`FAIL ${name}\n  got  ${JSON.stringify(got)}\n  want ${JSON.stringify(want)}`);
}
const room = (w, h) => ({ x: 0, y: 0, w, h });
const xs = (r) => r.cells.map((c) => [c.x, c.w]);
const ys = (r) => r.cells.map((c) => [c.y, c.h]);

// sections in whole grains
check("grain 1 is the plain split", A.sections({ columns: [{}, {}] }, room(10, 4), { grain: 1, all: true }), A.sections({ columns: [{}, {}] }, room(10, 4), { all: true }));
check("two columns of 68 units cut at a whole cell", xs(A.sections({ columns: [{}, {}] }, room(68, 8), { grain: 4, all: true })), [[0, 36], [36, 32]]); // 17 cells: 9 and 8
check("cells start at the room's origin", A.sections({ columns: [{}] }, { x: 8, y: 12, w: 20, h: 8 }, { grain: 4, all: true }).cells, [{ x: 8, y: 12, w: 20, h: 8, col: 0, row: 0 }]);
check("a part cell of room is left over", xs(A.sections({ columns: [{}] }, room(22, 8), { grain: 4, all: true })), [[0, 20]]);
check("pins are in grains", xs(A.sections({ columns: [{ pin: 5 }, {}] }, room(40, 8), { grain: 4, all: true })), [[0, 20], [20, 20]]);
check("rows pinned in grains", ys(A.sections({ columns: [{ rows: [1, 1], pins: [null, 3] }] }, room(8, 40), { grain: 4, all: true })), [[0, 28], [28, 12]]);
const need = (m) => (i, j) => m[`${i},${j}`];
check("a need is the grains it covers", xs(A.sections({ columns: [{}, {}] }, room(40, 8), { grain: 4, all: true, needs: need({ "0,0": { w: 25, h: 1 } }) })), [[0, 28], [28, 12]]);
check("a refusal counts in grains", A.sections({ columns: [{ pin: 5 }, {}] }, room(40, 8), { grain: 4, all: true, needs: need({ "0,0": { w: 25, h: 1 } }) }).why,
  "Column 1 is pinned at 5, and what is in it needs 7: unpin the column, or make what is in it narrower");
const d = A.sections({ columns: [{ rows: [1, 1] }, {}], divider: true }, room(40, 40), { grain: 4, all: true }).dividers;
check("dividers fall on whole cells", d.every((v) => v.at % 4 === 0 && v.from % 4 === 0 && v.to % 4 === 0), true);
const b = A.sections({ bands: [{ columns: [{}] }, { columns: [{}, {}] }] }, room(40, 42), { grain: 4, all: true });
check("bands in whole grains", b.cells.every((c) => c.x % 4 === 0 && c.y % 4 === 0 && c.w % 4 === 0 && c.h % 4 === 0), true);

// footprints
const R = (x, y, w, h) => ({ x, y, w, h });
check("none", A.footprints([], 4), []);
check("one control, rounded out", A.footprints([R(1, 2, 54, 30)], 4), [{ x: 0, y: 0, w: 14, h: 8, members: [0] }]);
check("on whole cells: exactly its cells", A.footprints([R(8, 4, 16, 8)], 4), [{ x: 2, y: 1, w: 4, h: 2, members: [0] }]);
check("apart by a cell: two", A.footprints([R(0, 0, 10, 10), R(14, 0, 10, 10)], 4).map((f) => f.members), [[0], [1]]);
check("sharing a cell once rounded: one", A.footprints([R(0, 0, 10, 10), R(11, 0, 10, 10)], 4), [{ x: 0, y: 0, w: 6, h: 3, members: [0, 1] }]);
check("touching edges on a cell line: one", A.footprints([R(0, 0, 8, 8), R(8, 0, 8, 8)], 4), [{ x: 0, y: 0, w: 4, h: 2, members: [0, 1] }]);
check("touching corners: one", A.footprints([R(0, 0, 8, 8), R(8, 8, 8, 8)], 4), [{ x: 0, y: 0, w: 4, h: 4, members: [0, 1] }]);
check("cells on a line apart: two", A.footprints([R(0, 0, 8, 8), R(9, 0, 7, 8)], 4).map((f) => f.members), [[0], [1]]);
// the third shares a cell only with the first two's merged footprint, not with either of them
check("a merge that reaches a third: one", A.footprints([R(0, 0, 6, 4), R(7, 2, 4, 4), R(0, 5, 3, 3)], 4).map((f) => f.members), [[0, 1, 2]]);
check("reading order: top, then left", A.footprints([R(40, 0, 4, 4), R(0, 20, 4, 4), R(0, 0, 4, 4)], 4).map((f) => f.members), [[2], [0], [1]]);
check("a box under controls takes them in", A.footprints([R(0, 0, 60, 40), R(4, 4, 20, 20), R(30, 4, 20, 20)], 4).map((f) => f.members), [[0, 1, 2]]);

// the rule holds on random layouts: no two footprints share a cell, every control is inside its own
let seed = 20261206;
const rnd = (n) => { seed = (seed * 1103515245 + 12345) % 2147483648; return Math.floor((seed / 2147483648) * n); };
const vectors = [];
for (let t = 0; t < 2000; t++) {
  const rects = Array.from({ length: 1 + rnd(8) }, () => R(rnd(240), rnd(200), 4 + rnd(70), 4 + rnd(60)));
  const fps = A.footprints(rects, 4);
  vectors.push({ rects, footprints: fps });
  const bad = fps.some((a, i) => fps.some((b2, j) => j > i && a.x < b2.x + b2.w && b2.x < a.x + a.w && a.y < b2.y + b2.h && b2.y < a.y + a.h))
    || fps.some((f) => f.members.some((m) => { const r = rects[m]; return r.x < f.x * 4 || r.y < f.y * 4 || r.x + r.w > (f.x + f.w) * 4 || r.y + r.h > (f.y + f.h) * 4; }))
    || fps.reduce((n, f) => n + f.members.length, 0) !== rects.length;
  if (bad) { check(`random layout ${t}`, fps, "footprints apart, each holding its controls"); break; }
}

const at = process.argv.indexOf("--vectors");
if (at > 0) fs.writeFileSync(process.argv[at + 1], JSON.stringify({ grain: 4, rule: "arrange.js A.footprints", cases: vectors }));
console.log(failed ? `GRAIN_TEST_FAIL (${failed})` : "GRAIN_TEST_PASS");
process.exit(failed ? 1 : 0);
