// Offline test of the editor core's reordering of columns, rows and bands (arrange.js: moveColumn, moveRow, moveBand):
// what each carries goes with it, what stands in it is renumbered to follow it, and shown dividers stay where they are.
//
//   node test/core/reorder_test.js
//
// Prints REORDER_TEST_PASS / _FAIL and exits 0 / 1.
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
const copy = (x) => JSON.parse(JSON.stringify(x));
const ids = (items) => items.map((it) => it.section);

// columns: the third moved first, with its pin, size and rows; dividers stay at their places
{
  const spec = { columns: [{ rows: [1] }, { rows: [1, 1], divider: true, pin: 5 }, { rows: [1, 2, 1], size: 2, pins: [null, 3] }] };
  const r = A.moveColumn(copy(spec), 2, 0);
  check("a column moved first carries its rows, size and pins", r.spec.columns.map((c) => [c.rows, c.size, c.pin, c.pins]), [[[1, 2, 1], 2, undefined, [null, 3]], [[1], undefined, undefined, undefined], [[1, 1], undefined, 5, undefined]]);
  check("dividers stay at their places", r.spec.columns.map((c) => c.divider), [undefined, true, undefined]);
  const items = [{ section: "c1r1" }, { section: "c2r2" }, { section: "c3r3" }, { section: "c3r1" }, {}];
  A.renumber(items, r.map);
  check("what stands in the columns follows them", ids(items), ["c2r1", "c3r2", "c1r3", "c1r1", undefined]);
  check("the moved column's place", [r.col, r.band], [0, 0]);
  const back = A.moveColumn(copy(r.spec), 0, 2);
  const canon = (x) => JSON.parse(JSON.stringify(x, (k, v) => (v && typeof v === "object" && !Array.isArray(v) ? Object.fromEntries(Object.keys(v).sort().map((n) => [n, v[n]])) : v)));
  check("moved back: as it was", canon(back.spec), canon(spec));
}
// a column moved one to the right (the second of three onto the third's place)
{
  const r = A.moveColumn({ columns: [{ rows: [1] }, { rows: [1] }, { rows: [1] }] }, 0, 1);
  check("one to the right", [r.map.c1r1, r.map.c2r1, r.map.c3r1], ["c2r1", "c1r1", "c3r1"]);
}
// rows: pins go with the row, row dividers stay, a builder's per-row cut sizes go with it; other columns untouched
{
  const spec = { columns: [{ rows: [1, 1, 3], pins: [10], row_dividers: [false, true], fits: [10, 4, 12] }, { rows: [1, 1] }] };
  const r = A.moveRow(copy(spec), 0, 0, 2);
  const c = r.spec.columns[0];
  check("a row moved last carries its weight and pin", [c.rows, c.pins], [[1, 3, 1], [null, null, 10]]);
  check("row dividers stay at their places", c.row_dividers, [false, true]);
  check("cut sizes go with their rows", c.fits, [4, 12, 10]);
  const items = [{ section: "c1r1" }, { section: "c1r2" }, { section: "c1r3" }, { section: "c2r2" }];
  A.renumber(items, r.map);
  check("what stands in the rows follows them; another column's stay", ids(items), ["c1r3", "c1r1", "c1r2", "c2r2"]);
  const up = A.moveRow(copy(r.spec), 0, 2, 0);
  check("moved back: pins as they were (no trailing empties)", up.spec.columns[0].pins, [10]);
  check("a pin on a row moved off the end is tidied", A.moveRow({ columns: [{ rows: [1, 1], pins: [null, 4] }] }, 0, 1, 0).spec.columns[0].pins, [4]);
  check("pins all empty after the move: left out", A.moveRow({ columns: [{ rows: [1, 1], pins: [null] }] }, 0, 1, 0).spec.columns[0].pins, undefined);
  check("cut sizes of another length are left alone", A.moveRow({ columns: [{ rows: [1, 1], fits: [3] }] }, 0, 0, 1).spec.columns[0].fits, [3]);
}
// in a band after the first: only that band's IDs change
{
  const spec = { bands: [{ columns: [{ rows: [1] }, { rows: [1] }] }, { columns: [{ rows: [1, 1] }, { rows: [1] }], pin: 9, divider: true }] };
  const r = A.moveColumn(copy(spec), 1, 0, 1);
  check("a band's column: its band's IDs only", [r.map.b2c1r1, r.map.b2c1r2, r.map.b2c2r1, r.map.c1r1, r.map.c2r1], ["b2c2r1", "b2c2r2", "b2c1r1", "c1r1", "c2r1"]);
  const rr = A.moveRow(copy(spec), 0, 1, 0, 1);
  check("a band's row", [rr.map.b2c1r1, rr.map.b2c1r2], ["b2c1r2", "b2c1r1"]);
  // bands: the second moved first, with its pin and columns; the divider stays below the first
  const b = A.moveBand(copy(spec), 1, 0);
  check("a band moved first carries its columns and pin", b.spec.bands.map((g) => [g.columns.length, g.pin]), [[2, 9], [2, undefined]]);
  check("band dividers stay at their places", b.spec.bands.map((g) => g.divider), [undefined, true]);
  const items = [{ section: "c1r1" }, { section: "b2c1r2" }, { section: "b2c2r1" }];
  A.renumber(items, b.map);
  check("what stands in the bands follows them", ids(items), ["b2c1r1", "c1r2", "c2r1"]);
}
// refusals
check("no such column", A.moveColumn({ columns: [{}, {}] }, 0, 2).why, "there is no such column");
check("no such row", A.moveRow({ columns: [{ rows: [1, 1] }] }, 0, 2, 0).why, "there is no such row");
check("no bands", A.moveBand({ columns: [{}] }, 0, 1).why, "there is no such band");
check("a layout with no columns written: one column, nothing to move", A.moveColumn(null, 0, 1).why, "there is no such column");

console.log(failed ? `REORDER_TEST_FAIL ${failed}` : "REORDER_TEST_PASS");
process.exit(failed ? 1 : 0);
