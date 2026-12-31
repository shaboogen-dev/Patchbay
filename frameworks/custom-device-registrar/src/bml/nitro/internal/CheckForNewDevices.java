package bml.nitro.internal;

import java.util.ArrayList;
import java.util.List;

import bml.actions.ActionProvider;
import bml.actions.Actions;
import bml.actions.Menu;
import bml.nitro.NitroDevices;
import bml.notifications.Notifications;
import bml.notifications.Severity;

/**
 * "Check for New Devices": a refresh from the Commander, the browser item right-click and the
 * browser's Locations right-click (beside Bitwig's own Reindex), reported through Notifications.
 */
public final class CheckForNewDevices implements ActionProvider {
    @Override
    public void declare(Actions actions) {
        actions.action("custom_device_registrar_check_for_new_devices", "Check for New Devices")
            .category("browser")
            .in(Menu.BROWSER_ITEM, Menu.BROWSER_LOCATION)
            .onRun(context -> check());
    }

    private static void check() {
        NitroDevices.refresh().thenAccept(result -> {
            try {
                Notifications.toast(summary(result.devices(), result.modulators(), result.modules()));
                if (!result.problems().isEmpty())
                    Notifications.post(result.restartNeeded() ? Severity.INFORMATION : Severity.WARNING,
                        "Check for New Devices", String.join("\n", result.problems()));
            } catch (Throwable t) {
                RegistrarConfig.report("check notification", t);
            }
        });
    }

    /**
     * What a check registered, by kind: "2 new devices registered", "1 new modulator registered",
     * "1 new device, 1 modulator and 1 Grid module registered", "No new devices, modulators or Grid modules".
     */
    static String summary(int devices, int modulators, int modules) {
        List<String> parts = new ArrayList<>();
        if (devices > 0) parts.add(count(devices, "device", "devices"));
        if (modulators > 0) parts.add(count(modulators, "modulator", "modulators"));
        if (modules > 0) parts.add(count(modules, "Grid module", "Grid modules"));
        if (parts.isEmpty()) return "No new devices, modulators or Grid modules";
        String first = parts.get(0);
        parts.set(0, first.substring(0, first.indexOf(' ')) + " new" + first.substring(first.indexOf(' ')));
        String joined = parts.size() == 1 ? parts.get(0)
            : String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
        return joined + " registered";
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
