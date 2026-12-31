# Patchbay Mod Loader

> This document was initially drafted by an LLM (Claude). The document was then proofread and edited by shaboogen.

**Disclaimer: Patchbay Mod Loader is not affiliated with Bitwig Studio or Bitwig GmbH. If anyone from Bitwig has any issues with this software, please contact me at patchbayforbitwig@gmail.com.**

Patchbay is a mod loading platform for Bitwig Studio.

As opposed to previous modding solutions which edited Bitwig's core files on disk, Patchbay's approach is to mod code in memory as Bitwig starts. This allows all the benefits of modding your local Bitwig Studio install whilst not actually editing any of your locally installed files. This also means that if you load Bitwig without loading it through Patchbay, your original unmodded experience will be preserved.

- **Supported:** Bitwig Studio 6.0, 6.0.11, 6.1, 6.1.1, 6.1.2, 6.1.3, 6.1.4, 6.1.7 and 6.1.10 on Windows 10 or 11 (x64), Linux x64 (Bitwig installed from its `.deb` package) and macOS 12 or newer (Apple silicon and Intel). There is nothing else to install: Patchbay runs on Bitwig’s own Java.
  - The Linux version has only been tested offline (automated checks, without Bitwig running on a Linux computer), as I don't have one available to test on. If you find any issues, please [report them](https://github.com/shaboogen-dev/Patchbay/issues) and they'll be fixed.
  - Patchbay isn't signed with Apple so macOS blocks loading it at first. To remove the restriction, you will need to run a terminal line to remove the "downloaded" mark from the Patchbay folder. This restriction is only placed when downloading the Patchbay zip itself, it is not placed when Patchbay updates itself or when mods are installed. The line is in step 3 below.
- **Maps:** Each Bitwig version has its own map which Patchbay downloads for you. Mods written directly for this version work without translation. Maps provide best effort translation for mods written for all other supported versions.

## Using Patchbay

1. Download the ZIP for your system from the latest release on this repository’s **Releases** page: `Patchbay-<version>-windows.zip`, `Patchbay-<version>-linux.zip` or `Patchbay-<version>-macos.zip`.
2. Unpack it anywhere you can write to. You can rename or move the folder. On Windows, avoid `C:\Program Files`, as Patchbay keeps its mods, maps and logs in its own folder.
3. Start Patchbay (with Bitwig closed). The Patchbay window opens:
   - **Windows:** double-click `patchbay.cmd` in that folder.
   - **Linux:** in a terminal, run `sh <folder>/patchbay.sh`, e.g. `sh ~/Patchbay-<version>-linux/patchbay.sh`.
   - **macOS:** Patchbay is unsigned, so the first start of each download is one line in Terminal (Applications → Utilities → Terminal), e.g. `sh ~/Downloads/Patchbay-<version>-macos/patchbay.sh`. It removes macOS’s download mark from Patchbay’s own folder only. After that, double-click `Patchbay.command` in the folder, and leave the Terminal window it opens running while you use Patchbay. A newly downloaded version needs the Terminal line once again, with its own folder name.
4. Patchbay finds your Bitwig by itself. If it doesn’t, or you want to use another version, go to **Settings** and click **Locate…** or **Change…** under **Bitwig Studio**.
5. Click the **Maps** section in the sidebar and click **Get Map** (click **Check Now** first if that is what it shows). Patchbay downloads the map for your Bitwig version, checks it and installs it. If your computer is offline, download the map from the [maps release](https://github.com/shaboogen-dev/Patchbay/releases/tag/maps) on another one and click **Import Map…**.
6. Patchbay comes with the shaboogen-dev GitHub already added, so this allows you to start adding mods straight away in the **Available** tab of the **Mods** section.
   - To add more sources, go to the **Settings** menu and add a GitHub source in the **Sources** section.
   - To install a mod directly from a link, click the **Install from Link** button in the **Mods** menu.
   - To install a mod you've downloaded yourself, click the **Install from File** button in the **Mods** menu.
7. Tick the mods you want and click **Load**. Patchbay prepares them and starts Bitwig. Start Bitwig from the Patchbay window whenever you want to use mods. If you want the original experience, load Bitwig without Patchbay. Projects that use custom devices or modules are the exception: they will crash Bitwig if you open them without Patchbay.

The release contains the loader, the eleven frameworks, the mod kit and the documents in `docs/`. Maps are on the [maps release](https://github.com/shaboogen-dev/Patchbay/releases/tag/maps). Mods are on the [Mods releases page](https://github.com/shaboogen-dev/Mods/releases), which is Patchbay’s built-in source, and their source code is in the [Mods](https://github.com/shaboogen-dev/Mods) repository.

More about using Patchbay:

- [Getting mods](docs/get-mods.md): sources, updates, installing from a file or a link, and publishing your own mods.
- [Devices](docs/devices.md): device files and device folders.
- [Themes, fonts and icons](docs/themes.md).
- [Patchbay skins](docs/skins.md): the colours of the Patchbay window.
- [Updating Patchbay](docs/updating.md), and going back to the version before.
- [The command line](docs/command-line.md), for tools that drive Patchbay.

## When something goes wrong

- **Load is greyed out:** a ticked mod can’t load. The **Errors** page says which one and how to fix it.
- **Bitwig doesn’t start, or a mod misbehaves:** report it on [GitHub](https://github.com/shaboogen-dev/Patchbay/issues) with your system, your Bitwig version, the mods you had ticked, what you did, and the session’s log. To get the log, go to **Sessions**, select the latest session and click **ZIP Session**.
- **For more detail in the log:** turn on **Settings › Troubleshooting › Show Debug Mode beside Load**, tick **Debug Mode** next to **Load**, and load again.
- **macOS, Stop / Quit does nothing:** macOS asks once whether Terminal may control Bitwig Studio. If you declined, allow it in System Settings → Privacy & Security → Automation.

## Security and access

- **What mods can do:** a mod runs inside Bitwig with the same access to your computer that Bitwig has, as a VST or CLAP plug-in does. Nothing confines it to Bitwig. Patchbay checks that a mod is valid and can run on your Bitwig instance, not what it does. It is important to make sure you either have an understanding of what you're about to run, trust in who you're downloading your mod from or both before you run mods through Patchbay.
- **What Patchbay does:** it changes Bitwig in memory and never modifies Bitwig’s own files. It does not require administrator rights to do this and therefore cannot do anything on your system that would require them (unless you choose to run it as Administrator).
- **When it goes online:** Patchbay checks GitHub for new versions when it opens, and downloads what you ask for. Nothing is installed without your click. To turn the check off, use **Settings › Updates › Check for updates when Patchbay opens**. Each source can be turned off in **Settings › Sources**. Mods can go online themselves.
- **AI:** Claude was used to write Patchbay’s code and documents. Patchbay itself does not contain any actively running or dormant AI, nor is this a plan for the future.
  - This does not stop modders from providing access to Bitwig via an MCP, or running AI models within mods themselves. Once again, you need to be aware of what you're about to run, or have trust in the modder you are downloading from before you run anything.

## Where Patchbay keeps things

Mods, map packs, sessions and logs are kept in Patchbay’s own folder. Settings and files required by your mods are kept in easily accessible userspace so that they survive new Patchbay installs.

- **Windows:** `%LOCALAPPDATA%\Patchbay`
- **macOS:** `~/Library/Application Support/Patchbay`
- **Linux:** `$XDG_CONFIG_HOME/patchbay`, or `~/.config/patchbay` if that isn’t set

If you would like to remove this folder, use **Settings → Troubleshooting → Delete Patchbay’s settings → Delete…** in the Patchbay window with Bitwig closed (Patchbay closes afterwards), or delete the folder by hand. **Settings folder → Open** above it shows the folder.

**Devices, modules and modulators** installed by Patchbay are installed in the folders defined in the **Settings** menu. These folders are initially set within the userspace, but you can update these if you like under **Settings › Device folders**. Please note that deleting Patchbay's settings folder will delete any devices that you've made using Designer, or downloaded via Patchbay if the location is not updated.

## Write mods

Start with the [modder guide](docs/sdk/README.md). It covers what a mod is, writing one with the mod kit, the frameworks, building and checking a mod, and converting existing mods (including mods that ship a modified `bitwig.jar`).

[`docs/maps.md`](docs/maps.md) describes the map pack format and how Patchbay uses map packs, for anyone writing their own mapping tool.

## What is in this repository

| Folder        | What                                                                                                                                                                |
| ------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `loader/`     | The loader: the Patchbay window, the preparer and the native agent. `python loader/build.py` builds it ([`loader/README.md`](loader/README.md)).                    |
| `modkit/`     | The mod kit: `@Hook` annotations, the runtime API `bml.api.Bml`, and the tool that writes a mod’s hooks into its manifest ([`modkit/README.md`](modkit/README.md)). |
| `frameworks/` | The eleven frameworks: Actions and Menus, Settings, Inspector, Themes, Nitro Devices, Interface, Browser, Notifications, Piano Roll, Editor Server, Shell.          |
| `docs/`       | The guides to using Patchbay (above), the modder guide (`docs/sdk/`) and the map pack format (`docs/maps.md`).                                                      |
| `tools/`      | Build and check tools: building mods, test installs and the release, the source porter, the map validator ([`tools/README.md`](tools/README.md)).                   |

The build tools expect a workspace: one folder holding this repository as `BML/`, the [Mods](https://github.com/shaboogen-dev/Mods) repository as `Mods/` beside it, and Bitwig’s jars in `bitwig/jars/<version>/` ([`tools/README.md`](tools/README.md)). Map packs go in `maps/<build>/` (`maps/6.1.4/` for Windows, `maps/linux-6.1.4/`, `maps/macos-6.1.4/`): unpack `Patchbay-<version>-workspace-maps.zip` from the release into the workspace folder.

Building needs JDK 25.0.4.1 (`javac --release 21`), Python 3 and, for the native agents, MSVC from Visual Studio Build Tools 2026 (Windows), GCC 13.3.0 in WSL Ubuntu 24.04 (Linux) and, on a Mac, Xcode Command Line Tools 26.6 (macOS; `loader/build.py --mac-kit` packs what the Mac build needs). Never commit Bitwig’s files or anything built: `.gitignore` keeps them out.

## Licence

MIT ([`LICENSE`](LICENSE)). Framework: Themes builds on Berikai’s [Bitwig Theme Editor](https://github.com/Berikai/bitwig-theme-editor), and the Patchbay window uses the Outfit and JetBrains Mono fonts. Their notices are in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
