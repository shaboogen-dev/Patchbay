package patchbay.loader;

/**
 * The window's name and the longer words it shows (About, the Maps note), in one
 * place so they can be edited without touching layout code.
 */
final class AppText {
    private AppText(){}

    /** The name the window shows. Folders, jars, scripts and IDs keep the name "bml" for now. */
    static final String NAME = "Patchbay";

    /** Opened by About's "Open on GitHub". */
    static final String GITHUB = "https://github.com/shaboogen-dev/Patchbay";
    /** Where the map packs are published: the permanent maps release carries one ZIP per Bitwig build. */
    static final String MAPS = GITHUB + "/releases/tag/maps";

    static final String TAGLINE = "Made with love for Bitwig. Not by Bitwig.";
    static final String NOT_AFFILIATED = NAME + " is not affiliated with Bitwig Studio or Bitwig GmbH";

    /** What a map does: said exactly this way wherever the map is described (the Maps page, Debug Mode's card). */
    static final String MAP_PROVIDES = "Mods written directly for this version work without translation. Map provides best effort translation for mods written for all other supported versions";

    static final String ABOUT =
        NAME + " loads mods into Bitwig Studio. It changes Bitwig in memory as it "
        + "starts and never changes Bitwig's own files. Mods are written for one Bitwig version; "
        + "each version has its own map. " + MAP_PROVIDES + ".";

    static final String DISCLAIMER =
        NAME + " is an independent project. It is not affiliated with, endorsed by or supported by Bitwig GmbH.";

    /** The Maps page's explanation in Debug Mode, under the list. */
    static final String MAPS_NOTE =
        "Each Bitwig version has its own map. " + MAP_PROVIDES + ". " + NAME + " checks GitHub for the installed Bitwig's map, and for updates, each time it opens.";
}
