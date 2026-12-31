// Offline test of the editor core's moves into another parent (arrange.js: takeRow, putRow, takeColumn, putColumn,
// takeBand, putBand): what each carries goes with it, what stays is renumbered, the last row or column leaves a plain
// one behind, and a piece put elsewhere renumbers what it lands among.
//
//   node test/core/move_test.js
//
// Prints MOVE_TEST_PASS / _FAIL and exits 0 / 1.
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

// a row taken from a column of three: its weight and pin go, the rows below move up, its dividers' neighbours keep theirs
{
  const spec = { columns: [{ rows: [1, 2, 3], pins: [null, 7, null], row_dividers: [false, true, true] }, { rows: [1] }] };
  const r = A.takeRow(copy(spec), 0, 1, 0);
  check("the row's weight and pin go with it", [r.piece.weight, r.piece.pin], [2, 7]);
  check("the column keeps the others, the pin list gone with it", [r.spec.columns[0].rows, r.spec.columns[0].pins], [[1, 3], undefined]);
  const items = [{ section: "c1r1" }, { section: "c1r3" }, { section: "c2r1" }];
  A.renumber(items, r.map);
  check("what stays follows its row", ids(items), ["c1r1", "c1r2", "c2r1"]);
  check("its own ID maps to nothing", r.map.c1r2, undefined);
  check("not the last: nothing left behind", r.left, false);
}
// the only row of a column: the column keeps a plain row
{
  const r = A.takeRow({ columns: [{ rows: [4], pins: [9] }, { rows: [1, 1] }] }, 0, 0, 0);
  check("the last row leaves a plain one", [r.spec.columns[0].rows, r.spec.columns[0].pins, r.left, r.piece.pin, r.piece.weight], [[1], undefined, true, 9, 4]);
}
// put into another column: after its first row, pinned
{
  const r = A.putRow({ columns: [{ rows: [1] }, { rows: [1, 1] }] }, 1, 1, 0, { weight: 2, pin: 6 });
  check("the row goes where it is put, with its weight and pin", [r.spec.columns[1].rows, r.spec.columns[1].pins, r.row, r.col], [[1, 2, 1], [null, 6, null], 1, 1]);
  const items = [{ section: "c2r1" }, { section: "c2r2" }, { section: "c1r1" }];
  A.renumber(items, r.map);
  check("what was below it moves down", ids(items), ["c2r1", "c2r3", "c1r1"]);
  const end = A.putRow({ columns: [{ rows: [1, 1] }] }, 0, null, 0, { weight: 1, pin: null });
  check("at the end, without a pin: no pin list", [end.spec.columns[0].rows, end.spec.columns[0].pins, end.row], [[1, 1, 1], undefined, 2]);
}
// a column taken from a band of three, put into another band
{
  const spec = { bands: [{ columns: [{ rows: [1] }, { rows: [1, 1], pin: 20, pins: [null, 5], divider: true }, { rows: [1], divider: true }] }, { columns: [{ rows: [1] }, { rows: [1] }] }] };
  const t = A.takeColumn(copy(spec), 1, 0);
  check("the column carries its rows, pin and pins, not its divider", [t.piece.rows, t.piece.pin, t.piece.pins, t.piece.divider], [[1, 1], 20, [null, 5], undefined]);
  check("the others keep their own dividers", t.spec.bands[0].columns.map((c) => c.divider), [undefined, true]);
  const items = [{ section: "c1r1" }, { section: "c3r1" }, { section: "b2c2r1" }];
  A.renumber(items, t.map);
  check("columns after it move left", ids(items), ["c1r1", "c2r1", "b2c2r1"]);
  const p = A.putColumn(t.spec, 1, 1, t.piece);
  check("put into band 2, second", [p.spec.bands[1].columns.map((c) => c.rows.length), p.spec.bands[1].columns[1].pin, p.col, p.band], [[1, 2, 1], 20, 1, 1]);
  A.renumber(items, p.map);
  check("what was there moves right", ids(items), ["c1r1", "c2r1", "b2c3r1"]);
}
// the only column of a group: a plain one stays
{
  const r = A.takeColumn({ columns: [{ rows: [1, 1], pins: [3] }] }, 0, 0);
  check("the last column leaves a plain one", [r.spec.columns, r.left, r.piece.rows], [[{ rows: [1] }], true, [1, 1]]);
  check("a plain one tidies away", A.tidy(r.spec), null);
}
// a column put into a container with no sections: it becomes Column 2
{
  const r = A.putColumn(null, null, 0, { rows: [1, 1] });
  check("into a container without columns: after its one column", [r.spec.columns.map((c) => c.rows), r.col], [[[1], [1, 1]], 1]);
  const row = A.putRow({}, 0, null, 0, { weight: 1 });
  check("a row into a container without rows: Row 2", [row.spec.columns[0].rows, row.row], [[1, 1], 1]);
}
// bands: taken from three, put into a page of one band (it becomes bands)
{
  const spec = { bands: [{ columns: [{ rows: [1] }] }, { pin: 30, divider: true, columns: [{ rows: [1] }, { rows: [1] }] }, { divider: true }] };
  const t = A.takeBand(copy(spec), 1);
  check("the band carries its columns and pin, not its divider", [t.piece.columns.length, t.piece.pin, t.piece.divider], [2, 30, undefined]);
  const items = [{ section: "c1r1" }, { section: "b3c1r1" }];
  A.renumber(items, t.map);
  check("bands after it move up", ids(items), ["c1r1", "b2c1r1"]);
  const p = A.putBand({ columns: [{ rows: [1, 1] }] }, null, t.piece);
  check("into a page of one band: two bands, the page's own first", [p.spec.bands.length, p.spec.bands[0].columns[0].rows, p.spec.bands[1].pin, p.band, p.spec.columns], [2, [1, 1], 30, 1, undefined]);
  const first = A.putBand({ columns: [{ rows: [1] }] }, 0, t.piece);
  const its = [{ section: "c1r1" }];
  A.renumber(its, first.map);
  check("put first: the page's own band becomes band 2", [first.band, ids(its)], [0, ["b2c1r1"]]);
  check("taking one of two: refused only below two", A.takeBand({ columns: [{}] }, 0).why, "there is no such band");
}

console.log(failed ? `MOVE_TEST_FAIL ${failed}` : "MOVE_TEST_PASS");
process.exit(failed ? 1 : 0);
