/*
 * The Designer window, one per designer (per mod). A designer page served by Editor Server keeps one request waiting
 * on the server; when Bitwig opens that designer again (a device, a module, a panel, a theme...), its page focused
 * last takes the new address instead of a new tab opening. With unsaved work it asks first (EditorCore.ask): open it (the unsaved work is lost) or
 * stay. A designer says whether it has unsaved work with EditorCore.unsaved = () => true | false; without one, the
 * core's editor answers (ed.dirty, once the designer has marked a document saved), else there is none.
 * Once that is accepted, the opened page is told so: EditorCore.takeOpenAccepted() is true once there, and the
 * designer skips its own "unsaved changes are lost" question for that open.
 * Opened from disk (no server), it does nothing.
 */
(function (root) {
  "use strict";
  const EC = root.EditorCore = root.EditorCore || {};
  const m = /^\/([0-9a-f]{32})\/([^/]+)\//.exec(location.pathname);
  const ACCEPTED = "editor-core-accepted:" + location.pathname.replace(/\/[^/]*$/, "/");
  /** True once, on the page opened after the user accepted the question: the unsaved work was already given up. */
  EC.takeOpenAccepted = () => {
    try { const v = sessionStorage.getItem(ACCEPTED); sessionStorage.removeItem(ACCEPTED); return v === "1"; } catch (e) { return false; }
  };
  if (location.protocol !== "http:" || !m) return;
  const base = "/" + m[1] + "/editor-server-framework/api/window/";
  const id = Array.from(crypto.getRandomValues(new Uint8Array(12)), (b) => (b % 36).toString(36)).join("");
  let focus = document.hasFocus() ? Date.now() : 0, pending = null;

  const unsaved = () => {
    try {
      if (typeof EC.unsaved === "function") return !!EC.unsaved();
      const ed = EC.current;
      return !!(ed && ed.everSaved && ed.dirty);
    } catch (e) {
      return false;
    }
  };
  const answer = (result) => fetch(base + "answer", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ id, result }) }).catch(() => {});

  /** Bitwig asked to open another item while this one has unsaved work: one question, about the item asked for last. */
  let next = null;
  async function ask(url) {
    const open = next !== null;
    next = url;
    if (open) return;
    await EC.answered();
    const lose = unsaved(), go = !lose || await EC.ask(["Bitwig asked to open another item here, and this one has unsaved changes. Open it and lose them?"], [["Open it", "The unsaved changes are lost", true]], { back: "Stay here" }), to = next;
    next = null;
    if (!go) return;
    if (lose) try { sessionStorage.setItem(ACCEPTED, "1"); } catch (e) { /* the designer asks once more */ }
    EC.leaving = true;
    location.assign(to);
  }

  async function loop() {
    for (;;) {
      pending = new AbortController();
      let reply = null;
      try {
        const r = await fetch(base + "wait?id=" + id + "&mod=" + m[2] + "&focus=" + focus, { signal: pending.signal, cache: "no-store" });
        reply = r.ok ? await r.json() : null;
        if (!r.ok) await new Promise((ok) => setTimeout(ok, 5000));
      } catch (e) {
        if (e && e.name === "AbortError") continue; // focused: asked again with the new time
        await new Promise((ok) => setTimeout(ok, 2000)); // the server is gone (Bitwig closed): try now and then
        continue;
      }
      if (reply && typeof reply.go === "string") {
        if (unsaved()) {
          answer("asking");
          ask(reply.go);
        } else {
          await answer("switched");
          EC.leaving = true;
          location.assign(reply.go);
          return;
        }
      }
    }
  }
  root.addEventListener("focus", () => { focus = Date.now(); if (pending) pending.abort(); });
  EC.window = { id };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", loop);
  else loop();
})(window);
