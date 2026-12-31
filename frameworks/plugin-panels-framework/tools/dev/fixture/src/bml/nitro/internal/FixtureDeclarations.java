package bml.nitro.internal;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Test-only: reads one descriptor's custom views as Framework: Nitro Devices reads an enabled mod's (never shipped). */
public final class FixtureDeclarations {
    private FixtureDeclarations() {
    }

    public static List<PanelItemDeclarations.CustomView> read(Path descriptor, Consumer<String> log) {
        return PanelItemDeclarations.readCustomViews("fixture", descriptor, log);
    }
}
