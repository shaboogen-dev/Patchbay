# Framework: Editor Server

Framework: Editor Server does nothing on its own, and it has no settings. If you installed it because another mod needs it, that mod's editor opens in your web browser and talks to Bitwig on this computer only; keep Bitwig open while you use it.

For modders, it lets a mod open an editor page (plain HTML, CSS and JavaScript the mod ships) in the user's default browser, served from inside Bitwig, and answer that page's requests with JSON routes that can read and change Bitwig. What the editor does, and what its routes accept, is the mod's choice.

- Mod ID: `editor-server-framework`. Java package: `bml.editor`.
- Built against Bitwig 6.1.4 (Windows x64). Will map to all Bitwig versions Patchbay supports on Windows, macOS and Linux.
- Needs Framework: Notifications 0.3.0-dev.1 or later (for the messages `open` shows in Bitwig) and Patchbay 0.36.0-dev.18 or later.
- Development version: the API may still change.

## Using it

A mod uses it in four steps.

**1. Register with the framework in `mod.json`** (this also makes the framework a prerequisite):

```json
"registrations": [
  {
    "id": "editor",
    "consumer": "editor-server-framework",
    "descriptor": "editor.properties",
    "jar": "helper.jar"
  }
]
```

**2. The descriptor**, `package/editor.properties` (any file name; the registration names it):

```properties
api.version=1
static.root=editor
provider.class=com.example.mymod.MyEditor
```

- `static.root`: the folder of the mod's pages, relative to the descriptor and inside the mod's folder. Without it the mod has routes only and can't be opened.
- `provider.class`: the class that declares the routes, public with a public no-argument constructor. Without it the pages are served with no routes. A descriptor needs at least one of the two.

**3. The provider** implements `EditorProvider`. Its `declare(Routes)` is called once, when the server first starts:

```java
public final class MyEditor implements EditorProvider {
    @Override
    public void declare(Routes routes) {
        routes.get("state", request -> Reply.json(currentStateAsJson(request.param("id"))));
        routes.postOnUiThread("apply", request -> {
            applyToBitwig(request.body());   // the body is the page's JSON text; parsing it is the mod's job
            return Reply.json("{\"ok\":true}");
        });
    }
}
```

| Method | Runs on | For |
|---|---|---|
| `get(name, handler)` | a server thread | reading |
| `post(name, handler)` | a server thread | changes that don't touch Bitwig's model (writing a file) |
| `postOnUiThread(name, handler)` | Bitwig's UI thread; the request waits up to 10 seconds, then gets 504 | changes to Bitwig's model |
| `folder(name, path)` | a server thread | showing a folder of the mod's own (its saved files) in Explorer, Finder or the Linux desktop's file manager, by a POST |

The folder is fixed when it is declared and made when it isn't there. Nothing in the request is read, so a page can't choose what is opened. In a page on the shared core, `EC.folderRow("layouts", "open-folder", ed.toast)` is the menu row for it, "Open layouts folder", worded alike in every editor.

A `Request` has the route's name (`route()`), its decoded query (`query()`, a map, or `param(name)`, the first value of each) and the `body` as UTF-8 text (`""` for a GET). A `Reply` is a status and JSON text: `Reply.json(text)` (200), `new Reply(status, text)`, or `Reply.error(status, message)` for `{"error": "..."}`. `Reply.quote(text)` makes a JSON string. A handler that throws is logged and answered with 500 and the exception's message. Route names are letters, digits, `-`, `_` and `/`; each name once for GET and once for POST, or the mod's editor is skipped and logged. A status is from 200 to 599.

**4. Open the editor**, from an action, for example:

```java
EditorServer.open("my-mod", "index.html", Map.of("id", someId), context.widget());
```

The page is a path under `static.root`; the map becomes its query (`?id=...`). It returns at once and works from any thread: the opening happens on a thread of its own. The last argument is optional: Bitwig's widget object (Actions and Menus' `ActionContext.widget()`), whose window's clipboard takes the address when the browser can't be opened. `open` throws `IllegalArgumentException` for a mod without pages or a page that isn't a plain relative path (an empty one, or one with `..`, `.`, a backslash or a leading `/`), and `IllegalStateException` when the server couldn't start.

## Addresses

Every address is `http://127.0.0.1:<port>/<token>/<mod-id>/<path>`:

- a page and its files: `<path>` under `static.root` (`index.html`, `app.js`, `images/logo.png`);
- a route: `api/<name>`.

A shared core for editor pages (a page frame, panes, inspector fields, menus, a window over the page, preview surface, control drawing, dragging, snapping and lining up of freely placed items, and sections as guides, in plain scripts and a stylesheet) is served at `../editor-server-framework/` from an editor's page. It is the Designer editors' shared look: a menu bar on one row (short of room, the open document's name shrinks first, then the least needed tools go; the messages button always stays), then the Outline (with a Parameters tab), the canvas and the Inspector, side panes that resize and collapse, a messages drawer, the document's JSON as the Outline's last entry (selected, it fills the canvas area), and Edit / Preview on P; its own controls are Patch Teal in Outfit (SIL Open Font License, bundled with its licence in `core/fonts`), and the preview keeps Bitwig's look. A page loads it with `core.css` and `load.js` from that address. It is optional, isn't a public API yet, and may change in any version.

Use relative addresses in the page: from `index.html`, `fetch("api/state?id=1")` and `<script src="app.js">`. A POST sends JSON:

```js
fetch("api/apply", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(data) });
```

The browser adds the `Origin` header itself. A page that should also work as a plain file (opened from disk or a website) can check `location.protocol === "http:"` before using its routes.

## One window for each editor

A page that loads the shared core from the server is reused. While one of the mod's pages is open in the browser, the next `open` for that mod goes to it (the page focused last, when there are several) instead of a new tab, and Bitwig shows "The Designer window has been updated", since a browser tab can't bring itself to the front. With none open, or none that answers within a few seconds, the browser opens a new tab. Each mod has its own window.

A page with unsaved work isn't replaced: it asks first, **Open it** (the changes are lost) or **Stay here**, and Bitwig shows "The Designer window has unsaved changes: choose there whether to open it". A page says whether it has unsaved work with `EditorCore.unsaved = () => true` or `false`. On the page opened after the user chose to lose the changes, `EditorCore.takeOpenAccepted()` is true once, so the page doesn't need to ask again.

A page that doesn't load the shared core always opens in a new tab.

## Security

The server answers only this computer, and only the pages it opened:

- **Loopback only**, on a port the system picks when the server starts. Nothing on the network can reach it.
- **A token in every address**: 128 random bits, new each Bitwig session, compared in constant time. A request without it, or with a wrong one, gets 404. Other programs and other websites can't guess an address.
- **Host check**: the `Host` header must be exactly `127.0.0.1:<port>` or `localhost:<port>`, so a website can't reach the server through a DNS name it controls (DNS rebinding).
- **POSTs only from the server's own pages**: the `Origin` header must be present, not `null`, and equal to `http://` + the request's host; `Sec-Fetch-Site`, when the browser sends it, must be `same-origin`; and the body must be `Content-Type: application/json`. A form or a script on another site can't send one (cross-site request forgery).
- **No CORS**: no `Access-Control-*` headers and no answers to preflight `OPTIONS` requests (405), so other sites can't read what the server sends.
- Bodies over 2 MB are refused (413). Static paths with `..`, `.`, empty segments, backslashes, colons or control characters are refused, and a file is served only if it is inside `static.root` (or, for the shared core, the framework's `core` folder) once links are followed. Folders aren't listed.
- Every answer has `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer` (the token never leaves in a `Referer`), `X-Frame-Options: DENY` and `Cross-Origin-Resource-Policy: same-origin`.
- The log names addresses with `<token>` in place of the token.
- The server's threads are daemon threads, and it stops when Bitwig closes.

What it doesn't protect against: a program running as the same user on the same computer can read Bitwig's memory or the browser's history, and the address is on the browser command's command line for a moment.

## Opening the browser

The browser is opened with the system's own command, never Java's desktop classes: `rundll32 url.dll,FileProtocolHandler` on Windows, `open` on macOS, `xdg-open` on Linux. When the command fails, Bitwig's notification centre gets a message with a **Copy URL** button (when `open` was given a widget) or the address itself.

## Behaviour and failures

- One server per Bitwig session, started by the first `open`. Registrations are read then: a mod enabled later in the session isn't served until Bitwig starts again.
- One editor per mod; a second registration from the same mod is logged and skipped.
- A registration whose descriptor can't be read, whose `static.root` isn't a folder inside the mod, or whose provider fails is logged and left out; the other mods' editors still work.
- A route that gives no reply is answered with 500. A path that doesn't exist, or a route the mod didn't declare, gets 404; the log says why a request was refused.
- If the server can't start, `open` throws, and the next `open` throws again without retrying.
