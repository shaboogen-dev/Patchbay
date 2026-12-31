package bml.editor.internal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import bml.editor.Reply;

/**
 * A development server outside Bitwig: serves Designer: Shell's static root, Framework: Shell's Shell-control kit and
 * the shared editor core, with Designer: Shell's two routes stood in (api/edit returns the given sheet and panel; api/save writes the body to a file), and
 * prints the address; "OFFER <url>" on stdin offers an address to the Designer window and prints its answer. For checking the designer in a real browser, whose Origin and Sec-Fetch-Site
 * headers then go through the real Gate.
 *
 *   java -cp <classes>;bml-api.jar bml.editor.internal.DevServe <designer root> <kit root> <core> <sheet.json> [panel.json] <save-to.json>
 */
public final class DevServe {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toRealPath();
        Site kit = new Site("plugin-panels-framework", Path.of(args[1]).toRealPath());
        String sheet = Files.readString(Path.of(args[3]), StandardCharsets.UTF_8);
        String panel = args.length > 5 ? Files.readString(Path.of(args[4]), StandardCharsets.UTF_8) : null;
        Path saveTo = Path.of(args[args.length - 1]);
        Site site = new Site("designer-shell", root);
        site.get("edit", r -> "dev".equals(r.param("id"))
                ? Reply.json("{\"sheet\":" + sheet + ",\"panel\":" + (panel == null ? "null" : panel) + ",\"panel_file\":" + (panel == null ? "null" : "\"dev panel.json\"") + "}")
                : Reply.error(404, "This editor link has expired: choose Edit Panel on the plug-in again."));
        site.postOnUiThread("save", r -> {
            Files.writeString(saveTo, r.body(), StandardCharsets.UTF_8);
            return Reply.json("{\"ok\":true,\"message\":\"Panel saved (dev: " + r.body().length() + " bytes)\",\"file\":\"dev.json\"}");
        });
        Server s = Server.start(Map.of("designer-shell", site, "plugin-panels-framework", kit, Editors.FRAMEWORK, Editors.core(Path.of(args[2]))), Runnable::run);
        System.out.println("DEV_URL " + s.url("designer-shell", "index.html", Map.of("edit", "dev")));
        System.out.println("DEV_PORT " + s.port());
        System.out.flush();
        // "OFFER <url>" on stdin: offered to the Designer window, as an open from Bitwig would be
        var in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (String line; (line = in.readLine()) != null; ) {
            if (!line.startsWith("OFFER ")) continue;
            System.out.println("OFFERED " + s.window().offer("designer-shell", line.substring(6).trim()));
            System.out.flush();
        }
        Thread.sleep(Long.MAX_VALUE);
    }
}
