package patchbay.loader;

import javax.swing.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.List;

public final class BmlControlApp {
    public static void main(String[] args) throws Exception {
        // Before any AWT class loads: Windows must not fill uncovered window area with the
        // default (white) background while a resize waits for Swing to repaint.
        System.setProperty("sun.awt.noerasebackground", "true");
        // Windows: Java's Direct3D pipeline shows nothing of a live resize until the drag stops
        // (the new area stays black, measured on Bitwig's Java 25); the GDI pipeline paints as the
        // window grows. A -Dsun.java2d.d3d given on the command line still wins.
        if (BmlPaths.WINDOWS && System.getProperty("sun.java2d.d3d") == null) System.setProperty("sun.java2d.d3d", "false");
        BmlPaths paths = BmlPaths.fromRuntime();
        if (args.length > 0 && "--status".equals(args[0])) {
            printStatus(new BmlService(paths));
            return;
        }
        if (args.length > 0 && "--self-test".equals(args[0])) {
            SelfTest.run();
            return;
        }
        // An update that stopped halfway is finished or undone before anything reads the install's files.
        PatchbayUpdate updater = new PatchbayUpdate(paths.root);
        PatchbayUpdate.Outcome updated;
        updater.holdInstall(); // a swap under way finishes first; none starts while this window is open
        try {
            updater.recover();
            updated = updater.takeResult();
        } catch (IOException | RuntimeException ex) {
            updated = new PatchbayUpdate.Outcome("failed", "", "", "An update was interrupted and couldn't be sorted out: " + ex.getMessage()
                + ". The install's update folder has a log (update" + java.io.File.separator + "update.log).");
        }
        updater.cleanHelpers();
        PatchbayUpdate.Outcome outcome = updated;
        // macOS: the menu bar names the application (the Dock name comes from -Xdock:name in patchbay.sh).
        System.setProperty("apple.awt.application.name", AppText.NAME);
        System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua");
        SwingUtilities.invokeLater(() -> {
            try {
                BmlService service = new BmlService(paths);
                Skins.applyChosen(service); // the chosen look, before anything is built from the palette
                PatchbayStyle.install();
                PatchbayWindow window = new PatchbayWindow(service);
                window.show();
                window.updateOutcome(outcome);
            } catch (Exception ex) {
                ex.printStackTrace();
                String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                try {
                    PromptDialog.inform(null, AppText.NAME + " couldn't start", message);
                } catch (RuntimeException | Error dialogFailed) {
                    // Swing itself may be what failed: fall back to the platform's message box.
                    JOptionPane.showMessageDialog(null, message, AppText.NAME + " couldn't start", JOptionPane.ERROR_MESSAGE);
                }
            }
        });
    }

    private static void printStatus(BmlService service) throws Exception {
        List<ModInfo> mods = service.discoverMods();
        Map<String,Boolean> enabled = service.loadEnabled(mods);
        System.out.println(AppText.NAME + " " + BmlService.VERSION);
        System.out.println("root=" + service.paths().root);
        System.out.println("platform=" + service.platform().name());
        System.out.println("launch_supported=" + service.platform().launchSupported());
        System.out.println("bitwig=" + service.config().bitwigExecutable());
        System.out.println("mods=" + mods.size());
        PackageInventory.Snapshot snapshot=PackageInventory.inspect(service.paths());
        System.out.println("installed_packages=" + snapshot.entries().size() + " blocking_issues=" + snapshot.errors());
        for(PackageInventory.Issue issue:snapshot.issues()) System.out.println("issue="+issue.severity()+" "+issue.packagePath()+" "+issue.code()+" "+issue.message());
        for (ModInfo m : mods) System.out.println("mod=" + m.id() + " enabled=" + enabled.getOrDefault(m.id(), true) + " version=" + m.version());
        Optional<SessionInfo> session = service.reconcileCurrentSession();
        System.out.println("session=" + (session.isPresent()
                ? session.get().id + " status=" + session.get().status + " pid=" + session.get().pid + " alive=" + session.get().processAlive() + " debug=" + session.get().traceEnabled
                : "none"));
    }

    private static final class SelfTest {
        private static boolean same(Path found,String expected){return found!=null&&found.toString().replace('\\','/').equals(expected);}
        static void run() throws Exception {
            Path root = Files.createTempDirectory("patchbay-selftest-");
            try {
                BmlPaths p = new BmlPaths(root);
                Files.createDirectories(p.mods.resolve("alpha"));
                Files.createDirectories(p.mods.resolve("beta"));
                Files.writeString(p.mods.resolve("alpha/mod.json"), manifest("alpha","Alpha","1.0"));
                Files.writeString(p.mods.resolve("beta/mod.json"), manifest("beta","Beta","2.0"));
                List<ModInfo> mods = new ModRegistry(p).discover();
                require(mods.size() == 2, "mod discovery");
                require("Self Test".equals(mods.get(0).author()) && "Self-test manifest".equals(mods.get(0).description()), "manifest metadata discovery");
                require(TextOrder.compareHumanText("Alpha", "beta") < 0, "name/author sort comparator");
                require(TextOrder.compareNatural("1.2.9", "1.10.0") < 0, "natural version sort comparator");

                EnabledModStore store = new EnabledModStore(p);
                Map<String,Boolean> state = new LinkedHashMap<>();
                state.put("alpha", false); state.put("beta", true);
                store.save(state);
                Map<String,Boolean> loaded = store.load(mods);
                require(!loaded.get("alpha") && loaded.get("beta"), "enabled state persistence");

                SessionInfo session = new SessionInfo();
                session.id="test-session"; session.mode="modded"; session.pid=123; session.status="running"; session.modIds="beta"; session.traceEnabled=true;
                session.save(p.currentSessionFile);
                SessionInfo roundTrip = SessionInfo.load(p.currentSessionFile);
                require("test-session".equals(roundTrip.id) && roundTrip.pid == 123 && "beta".equals(roundTrip.modIds) && roundTrip.traceEnabled, "session persistence");

                BmlService service = new BmlService(p);
                SessionInfo live = new SessionInfo();
                live.id="live-selftest"; live.mode="plain"; live.pid=ProcessHandle.current().pid(); live.status="running"; live.traceEnabled=false;
                live.captureProcessIdentity(); live.save(p.currentSessionFile);
                SessionInfo liveRoundTrip = service.reconcileCurrentSession().orElseThrow();
                require(liveRoundTrip.processAlive() && "running".equals(liveRoundTrip.status), "live session reconciliation");

                SessionInfo dead = new SessionInfo();
                dead.id="dead-selftest"; dead.mode="modded"; dead.pid=Long.MAX_VALUE; dead.status="running"; dead.traceEnabled=false;
                dead.save(p.currentSessionFile);
                SessionInfo deadRoundTrip = service.reconcileCurrentSession().orElseThrow();
                require(!deadRoundTrip.processAlive() && "exited-unverified".equals(deadRoundTrip.status), "dead session reconciliation");

                bitwigExit(root.resolve("bitwig-log"));

                areaAndHomepage(root.resolve("area"));
                unusedSettings(root.resolve("unused-settings"));

                // A tool's folder list: found through the manifest, the rest of the file left as it is.
                require(FolderListConfig.find(p.mods,"folders-test")==null,"no folder list declared yet");
                Files.createDirectories(p.mods.resolve("gamma/resources"));
                Files.writeString(p.mods.resolve("gamma/mod.json"),"{\"manifest_version\":2,\"mod\":{\"id\":\"gamma\",\"version\":\"1.0\",\"name\":\"Gamma\",\"author\":\"a\",\"description\":\"d\"},"
                    +"\"bml_tools\":{\"folders-test\":{\"resource\":\"config\",\"key\":\"folders\"}},\"resources\":{\"config\":{\"kind\":\"file\",\"path\":\"resources/config.json\",\"persistence\":\"preserve\"}}}");
                Path listFile=p.modData("gamma").resolve("config.json");
                FolderListConfig folderList=FolderListConfig.find(p.mods,"folders-test");
                require(folderList!=null&&"Gamma".equals(folderList.modName)&&folderList.read().isEmpty(),"a missing list file lists none");
                folderList.write(List.of("C:\\My \"Devices\"","/home/ü/devices"));
                require(folderList.read().equals(List.of("C:\\My \"Devices\"","/home/ü/devices")),"folder list round trip");
                Files.writeString(listFile,"{\"schema_version\":1,\"keep\":{\"a\":[1,2.5,true,null],\"b\":{}},\"folders\":[]}");
                folderList.write(List.of("x"));
                Map<String,Object> kept=SimpleJson.object(SimpleJson.parse(Files.readString(listFile)));
                require(Files.readString(listFile).contains("\"schema_version\": 1,")&&kept.get("keep").equals(Map.of("a",java.util.Arrays.asList(1.0,2.5,true,null),"b",Map.of())),"folder list keeps the rest of the file");
                require(!Files.exists(listFile.resolveSibling("config.json.tmp")),"folder list leaves no temp file");
                String broken="{not json";Files.writeString(listFile,broken);
                boolean refused=false;
                try{folderList.write(List.of("y"));}catch(IOException expected){refused=true;}
                require(refused&&broken.equals(Files.readString(listFile)),"a list file that can't be read is left alone");

                // Device Folders: available only when a mod declares it; a gone folder is a problem, whatever the disks do.
                DeviceFoldersTool devices=new DeviceFoldersTool();
                require(devices.unavailable(p.mods)!=null&&devices.problems(p.mods).isEmpty(),"no mod declares device-folders");
                Files.createDirectories(p.mods.resolve("delta/resources"));
                Files.writeString(p.mods.resolve("delta/mod.json"),"{\"manifest_version\":2,\"mod\":{\"id\":\"delta\",\"version\":\"1.0\",\"name\":\"Delta\",\"author\":\"a\",\"description\":\"d\"},"
                    +"\"bml_tools\":{\"device-folders\":{\"resource\":\"config\",\"key\":\"folders\"}},\"resources\":{\"config\":{\"kind\":\"file\",\"path\":\"resources/config.json\",\"persistence\":\"preserve\"}}}");
                require(devices.unavailable(p.mods)==null,"a mod declares device-folders");
                FolderListConfig deviceList=FolderListConfig.find(p.mods,"device-folders");
                String there=root.toString(),gone=root.resolve("gone").toString(),aFile=p.mods.resolve("delta/mod.json").toString();
                deviceList.write(List.of(there,gone,aFile,gone));
                List<BmlTools.Problem> found=devices.problems(p.mods);
                require(found.size()==2&&found.get(0).subject().equals(gone)&&found.get(1).subject().equals(aFile)
                    &&found.get(0).modId().equals("delta")&&found.get(0).issue().blocking()&&found.get(0).issue().message().contains(gone)
                    &&found.get(0).issue().code().equals("DEVICE_FOLDER_MISSING")&&found.get(0).issue().packagePath().endsWith("delta"),"gone folders are problems, once each");
                require(devices.problems(p.mods).equals(found),"the same problems compare equal, so nothing refreshes needlessly");
                List<BmlTools.Problem> unreadable=devices.problems(deviceList,Map.of(there,FolderListConfig.FolderState.UNREADABLE));
                require(unreadable.get(0).issue().code().equals("DEVICE_FOLDER_UNREADABLE")&&unreadable.get(0).issue().blocking(),"an unreadable folder is a problem");
                Files.createDirectories(p.mods.getParent().resolve("components/nitro/here"));
                deviceList.write(List.of("nitro/here","nitro/missing","../outside"));
                List<BmlTools.Problem> relative=devices.problems(p.mods);
                require(relative.size()==2&&relative.get(0).subject().equals("nitro/missing")&&relative.get(1).subject().equals("../outside"),
                    "a relative folder is read from components/, and one leading out of it counts as missing");
                Path shownComponents=p.mods.toAbsolutePath().normalize().getParent().resolve("components");
                require(deviceList.absolute("nitro/here").equals(shownComponents.resolve("nitro").resolve("here").toString())
                    &&deviceList.absolute(there).equals(there)&&deviceList.absolute("../outside")==null,
                    "Device folders shows a relative folder's full path in the components folder, an absolute one as it is");
                // A mod that reads bml.api.Paths ("paths": "portable"): folders inside Patchbay's folders are saved relative
                // to the innermost, old absolute entries are rewritten at the next save, and every form reads back the same.
                String plainManifest=Files.readString(p.mods.resolve("delta/mod.json"));
                Files.writeString(p.mods.resolve("delta/mod.json"),plainManifest.replace("\"key\":\"folders\"}","\"key\":\"folders\",\"paths\":\"portable\"}"));
                FolderListConfig portableList=FolderListConfig.find(p.mods,"device-folders");
                Path settingsDevices=Files.createDirectories(p.configDir.resolve("mods/delta/devices"));
                Path elsewhere=Files.createTempDirectory("patchbay-elsewhere").toAbsolutePath().normalize();
                portableList.write(List.of(settingsDevices.toString(),shownComponents.resolve("nitro/here").toString(),"nitro/here",elsewhere.toString(),"../outside"));
                List<String> portableRead=portableList.read();
                require(portableList.portable&&portableRead.equals(List.of("${settings}/mods/delta/devices","${components}/nitro/here",elsewhere.toString(),"../outside")),
                    "portable folders: saved relative to the innermost folder, old absolute and relative entries rewritten once, others kept: "+portableRead);
                require(portableList.absolute("${settings}/mods/delta/devices").equals(settingsDevices.toString())
                    &&portableList.absolute("${install}/mods").equals(p.mods.toAbsolutePath().normalize().toString())
                    &&portableList.absolute("${settings}/../x")==null&&portableList.absolute("${nowhere}/x")==null,
                    "portable folders read back to their full paths; leading out or an unknown folder is missing");
                require(DeviceFoldersTool.add(portableList,settingsDevices)==null&&DeviceFoldersTool.listed(portableList,portableRead,settingsDevices.toString()).equals("${settings}/mods/delta/devices"),
                    "a folder listed in the portable form is found by its full path");
                Files.writeString(p.mods.resolve("delta/mod.json"),plainManifest);
                Files.delete(elsewhere);
                deviceList.write(List.of(there,gone,aFile,gone));
                java.util.concurrent.CountDownLatch answer=new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.atomic.AtomicInteger probes=new java.util.concurrent.atomic.AtomicInteger();
                java.util.function.Function<String,FolderListConfig.FolderState> hanging=f->{
                    probes.incrementAndGet();
                    try{answer.await();}catch(InterruptedException ex){}
                    return FolderListConfig.FolderState.OK;
                };
                long started=System.nanoTime();
                Map<String,FolderListConfig.FolderState> timedOut=FolderListConfig.check(List.of("dead-a","dead-b"),200,hanging);
                FolderListConfig.check(List.of("dead-a"),50,hanging);
                long took=(System.nanoTime()-started)/1_000_000;
                require(timedOut.get("dead-a")==FolderListConfig.FolderState.MISSING&&timedOut.get("dead-b")==FolderListConfig.FolderState.MISSING&&took<2000,"a folder that doesn't answer counts as missing, within the limit");
                require(probes.get()==2,"a folder still not answering gets no second check");
                answer.countDown();
                for(int wait=0;wait<100&&FolderListConfig.check(List.of("dead-a"),2000,hanging).get("dead-a")!=FolderListConfig.FolderState.OK;wait++)Thread.sleep(10);
                require(FolderListConfig.check(List.of("dead-a"),2000,hanging).get("dead-a")==FolderListConfig.FolderState.OK,"it counts again once it answers");
                List<String> kept2=new ArrayList<>(deviceList.read());kept2.removeIf(gone::equals);deviceList.write(kept2);
                require(devices.problems(p.mods).size()==1,"removing a folder from the list clears its problem");

                // A "preserve" resource lives in the data folder: seeded, a user's copy kept, the mod's folder untouched.
                Path eps=p.mods.resolve("epsilon");
                Files.createDirectories(eps.resolve("resources/layouts/sub"));
                Files.writeString(eps.resolve("resources/app.properties"),"a=shipped\n");
                Files.writeString(eps.resolve("resources/layouts/one.json"),"one shipped");
                Files.writeString(eps.resolve("resources/layouts/sub/two.json"),"two shipped");
                Files.writeString(eps.resolve("mod.json"),"{\"manifest_version\":2,\"mod\":{\"id\":\"epsilon\",\"version\":\"1.0\",\"name\":\"Epsilon\",\"author\":\"a\",\"description\":\"d\"},\"resources\":{"
                    +"\"app\":{\"kind\":\"file\",\"path\":\"resources/app.properties\",\"persistence\":\"preserve\"},"
                    +"\"layouts\":{\"kind\":\"directory\",\"path\":\"resources/layouts\",\"persistence\":\"preserve\"},"
                    +"\"icon\":{\"kind\":\"file\",\"path\":\"resources/app.properties\"}}}");
                ModData.seedAll(p,p.mods);
                Path data=p.modData("epsilon");
                require(Files.readString(data.resolve("app.properties")).equals("a=shipped\n")&&Files.readString(data.resolve("layouts/sub/two.json")).equals("two shipped"),"shipped files seed the data folder");
                require(!Files.exists(p.modData("alpha")),"a mod with nothing preserved gets no data folder");
                Files.writeString(data.resolve("app.properties"),"a=user\n");
                Files.writeString(data.resolve("layouts/one.json"),"one user");
                Files.writeString(data.resolve("layouts/mine.json"),"mine");
                Files.writeString(eps.resolve("resources/layouts/one.json"),"one newer shipped");
                Files.writeString(eps.resolve("resources/layouts/new.json"),"new shipped");
                ModData.seedAll(p,p.mods);
                require(Files.readString(data.resolve("app.properties")).equals("a=user\n")&&Files.readString(data.resolve("layouts/one.json")).equals("one user")&&Files.readString(data.resolve("layouts/mine.json")).equals("mine"),"seeding never overwrites a user's file");
                require(Files.readString(data.resolve("layouts/new.json")).equals("new shipped"),"a newly shipped file arrives");
                require(Files.readString(eps.resolve("resources/layouts/one.json")).equals("one newer shipped"),"the mod's folder is left as it is");
                try(java.util.stream.Stream<Path> left=Files.walk(data)){require(left.noneMatch(f->f.getFileName().toString().endsWith(".seeding")),"seeding leaves no temp file");}
                boolean clash=false;
                try{ModData.checkName("epsilon","r","x/settings.properties",new HashSet<>());}catch(IOException expected){clash=true;}
                require(clash,"a preserve resource can't take the settings file's place");
                clash=false;
                try{Set<String> taken=new HashSet<>();ModData.checkName("epsilon","r","a/x.json",taken);ModData.checkName("epsilon","s","b/X.json",taken);}catch(IOException expected){clash=true;}
                require(clash,"two preserve resources can't share a place");

                // A list file a user kept in the mod's folder before the tool first runs comes across.
                Files.createDirectories(p.mods.resolve("zeta/resources"));
                Files.writeString(p.mods.resolve("zeta/resources/config.json"),"{\"folders\":[\"old-place\"]}");
                Files.writeString(p.mods.resolve("zeta/mod.json"),"{\"manifest_version\":2,\"mod\":{\"id\":\"zeta\",\"version\":\"1.0\",\"name\":\"Zeta\",\"author\":\"a\",\"description\":\"d\"},"
                    +"\"bml_tools\":{\"zeta-tool\":{\"resource\":\"config\",\"key\":\"folders\"}},\"resources\":{\"config\":{\"kind\":\"file\",\"path\":\"resources/config.json\",\"persistence\":\"preserve\"}}}");
                FolderListConfig zeta=FolderListConfig.find(p.mods,"zeta-tool");
                require(zeta.read().equals(List.of("old-place")),"a tool finds the list kept in the mod's folder");
                zeta.write(List.of("new-place"));
                require(Files.readString(p.modData("zeta").resolve("config.json")).contains("new-place")&&Files.readString(p.mods.resolve("zeta/resources/config.json")).contains("old-place"),"a tool writes the data folder, never the mod's folder");

                // A "created" resource: the mod's own file in its data folder, nothing shipped; a tool writes it there.
                Files.createDirectories(p.mods.resolve("eta"));
                Files.writeString(p.mods.resolve("eta/mod.json"),manifest("eta","Eta","1.0").replace("\"targets\":{}",
                    "\"targets\":{},\"bml_tools\":{\"eta-tool\":{\"resource\":\"config\",\"key\":\"folders\"}},\"resources\":{\"config\":{\"kind\":\"file\",\"path\":\"config.json\",\"persistence\":\"created\"}}"));
                PackageInventory.Entry eta=PackageInventory.inspect(p.mods).find("eta");
                require(eta.loadable()&&eta.issues.isEmpty(),"a created resource needs nothing shipped");
                FolderListConfig etaList=FolderListConfig.find(p.mods,"eta-tool");
                require(etaList.read().isEmpty()&&!Files.exists(p.modData("eta").resolve("config.json")),"a created file that isn't there yet lists none, and nothing is seeded");
                etaList.write(List.of("here"));
                require(Files.readString(p.modData("eta").resolve("config.json")).contains("here")&&!Files.exists(p.mods.resolve("eta/config.json")),"a tool writes a created file in the data folder");
                Files.writeString(p.mods.resolve("eta/mod.json"),Files.readString(p.mods.resolve("eta/mod.json")).replace("\"path\":\"config.json\"","\"path\":\"resources/config.json\""));
                PackageInventory.Entry etaBad=PackageInventory.inspect(p.mods).find("eta");
                require(etaBad==null||!etaBad.loadable(),"a created resource's path is a plain name");
                deleteTree(p.mods.resolve("eta"));
                for(String bad:List.of("a/b.json","..","",".\\x"," x.json","c:x")){
                    boolean refusedName=false;
                    try{ModData.checkCreatedName("eta","r",bad);}catch(IOException expected){refusedName=true;}
                    require(refusedName,"a created resource refuses the path '"+bad+"'");
                }
                ModData.checkCreatedName("eta","r","config.json");

                // Seeding record: a deleted file of a folder stays deleted; a new one still arrives; a file resource comes back.
                Files.delete(data.resolve("layouts/sub/two.json"));
                Files.delete(data.resolve("app.properties"));
                Files.writeString(eps.resolve("resources/layouts/newer.json"),"newer shipped");
                ModData.seedAll(p,p.mods);
                require(!Files.exists(data.resolve("layouts/sub/two.json")),"a deleted shipped file stays deleted");
                require(Files.exists(data.resolve("layouts/newer.json")),"a file new to a version still arrives");
                require(Files.readString(data.resolve("app.properties")).equals("a=shipped\n"),"a deleted preserve file resource starts again from its default");
                require(Files.readString(data.resolve("seeded-files.txt")).contains("layouts/sub/two.json"),"the record lists what was seeded");
                clash=false;
                try{ModData.checkName("epsilon","r","x/seeded-files.txt",new HashSet<>());}catch(IOException expected){clash=true;}
                require(clash,"a preserve resource can't take the record's place");

                // The per-user folder on each platform, from the inputs given.
                java.util.function.Function<String,String> noEnv=k->null;
                require(same(BmlPaths.perUserRoot("Windows 11",k->k.equals("LOCALAPPDATA")?"C:\\Users\\u\\AppData\\Local":null,"C:\\Users\\u"),"C:/Users/u/AppData/Local/Patchbay"),"Windows: %LOCALAPPDATA%");
                require(same(BmlPaths.perUserRoot("Windows 11",noEnv,"C:\\Users\\u"),"C:/Users/u/AppData/Local/Patchbay"),"Windows without the variable");
                require(same(BmlPaths.perUserRoot("Windows 11",k->"relative",  "C:\\Users\\u"),"C:/Users/u/AppData/Local/Patchbay"),"Windows ignores a relative variable");
                require(same(BmlPaths.perUserRoot("Mac OS X",k->"/xdg","/Users/u"),"/Users/u/Library/Application Support/Patchbay"),"macOS");
                require(same(BmlPaths.perUserRoot("Linux",k->k.equals("XDG_CONFIG_HOME")?"/xdg":null,"/home/u"),"/xdg/patchbay"),"Linux: $XDG_CONFIG_HOME");
                require(same(BmlPaths.perUserRoot("Linux",noEnv,"/home/u"),"/home/u/.config/patchbay"),"Linux without it");
                require(same(BmlPaths.perUserRoot("Linux",k->"",  "/home/u"),"/home/u/.config/patchbay")&&same(BmlPaths.perUserRoot("Linux",k->"rel/ative","/home/u"),"/home/u/.config/patchbay"),"Linux ignores an empty or relative one");
                require(BmlPaths.perUserRoot("Linux",noEnv,"")==null&&BmlPaths.perUserRoot("Mac OS X",noEnv,"?")==null,"no home: the install keeps its settings");
                require(same(BmlPaths.legacyPerUserRoot("Windows 11",noEnv,"C:\\Users\\u"),"C:/Users/u/AppData/Local/BML")&&same(BmlPaths.legacyPerUserRoot("Linux",noEnv,"/home/u"),"/home/u/.config/bml"),"BML's old folder");
                // The move: one copy only. BML's folder renamed; when the rename fails, copied, checked and deleted;
                // when both exist, BML's removed; an existing Patchbay folder is never overwritten.
                {
                    Path base=Files.createTempDirectory("patchbay-move");
                    Path old=base.resolve("BML"),now=base.resolve("Patchbay");
                    java.util.function.Consumer<String> seed=v->{try{
                        Files.createDirectories(old.resolve("mods/x"));Files.createDirectories(old.resolve("traces"));
                        Files.writeString(old.resolve("bml.properties"),v);Files.writeString(old.resolve("mods/x/s.txt"),"s");
                        Files.writeString(old.resolve("traces/t.txt"),"trace");
                    }catch(IOException e){throw new java.io.UncheckedIOException(e);}};
                    java.util.function.Supplier<String> log=()->{try{return Files.readString(now.resolve(BmlPaths.MOVE_LOG));}catch(IOException e){return "";}};
                    seed.accept("a=1\n");
                    require(BmlPaths.moveOnce(old,now).equals(now)&&!Files.exists(old)&&Files.readString(now.resolve("mods/x/s.txt")).equals("s")
                        &&Files.readString(now.resolve("traces/t.txt")).equals("trace"),"rename: BML's folder becomes Patchbay's, traces included, no copy left");
                    require(log.get().contains("(renamed)"),"rename: logged");
                    require(BmlPaths.moveOnce(old,now).equals(now)&&Files.readString(now.resolve("bml.properties")).equals("a=1\n"),"after the move: nothing more to do");
                    // Both exist (left by dev.18-38, which copied): Patchbay's is kept, BML's removed and logged.
                    seed.accept("a=old\n");
                    require(BmlPaths.moveOnce(old,now).equals(now)&&!Files.exists(old)&&Files.readString(now.resolve("bml.properties")).equals("a=1\n"),"both exist: Patchbay's kept, BML's removed");
                    require(log.get().contains("deleted "+old+", 3 files (both folders exist"),"both exist: what was removed is logged");
                    // The rename fails (another drive): copied, every file checked, BML's deleted.
                    deleteTree(now);seed.accept("a=3\n");
                    BmlPaths.renameFailsForTests=true;
                    try{
                        require(BmlPaths.moveOnce(old,now).equals(now)&&!Files.exists(old)&&Files.readString(now.resolve("bml.properties")).equals("a=3\n")
                            &&Files.readString(now.resolve("traces/t.txt")).equals("trace"),"rename fails: copied, checked, BML's deleted");
                        require(log.get().contains("checked every file")&&log.get().contains("(copied across)"),"rename fails: logged");
                        // ...and the delete fails too: logged, BML's left, removed at the next start.
                        deleteTree(now);seed.accept("a=4\n");
                        BmlPaths.deleteFailsForTests=true;
                        require(BmlPaths.moveOnce(old,now).equals(now)&&Files.exists(old)&&Files.readString(now.resolve("bml.properties")).equals("a=4\n")
                            &&log.get().contains("couldn't delete "+old),"delete fails: Patchbay's in use, the failure logged");
                        BmlPaths.deleteFailsForTests=false;
                        require(BmlPaths.moveOnce(old,now).equals(now)&&!Files.exists(old),"delete fails: retried and done at the next start");
                    }finally{BmlPaths.renameFailsForTests=false;BmlPaths.deleteFailsForTests=false;}
                    try(java.util.stream.Stream<Path> left=Files.list(base)){require(left.count()==1,"no temporary folder left");}
                    // Paths into BML's folder kept in mods' settings are rewritten to Patchbay's, in every spelling.
                    {
                        String o=old.toString(),w=now.toString();
                        boolean win=o.contains("\\");
                        java.util.function.Function<String,String> esc=s->s.replace("\\","\\\\"),fwd=s->s.replace('\\','/'),prop=s->esc.apply(s).replace(":","\\:");
                        java.util.function.Consumer<Path> seedPaths=dir->{try{
                            Files.createDirectories(dir.resolve("mods/reg"));Files.createDirectories(dir.resolve("traces"));
                            Files.writeString(dir.resolve("mods/reg/config.json"),"{\"folders\": [\""+esc.apply(o)+esc.apply("\\mods\\gdb\\devices")+"\", \""+esc.apply(o)+"2\\\\x\"]}\r\n");
                            Files.writeString(dir.resolve("mods/reg/settings.properties"),"a="+fwd.apply(o)+"/mods/p.json\nb="+prop.apply(o)+esc.apply("\\mods\\q.json")+"\n");
                            Files.writeString(dir.resolve("mods/reg/notes.txt"),(win?o.toUpperCase(Locale.ROOT):o)+"\\mods\\é.txt\n");
                            Files.writeString(dir.resolve("mods/reg/data.bin"),o);
                            Files.writeString(dir.resolve("traces/t.txt"),o);
                        }catch(IOException e){throw new java.io.UncheckedIOException(e);}};
                        java.util.function.Supplier<Boolean> rewritten=()->{try{
                            String j=Files.readString(now.resolve("mods/reg/config.json")),pr=Files.readString(now.resolve("mods/reg/settings.properties")),t=Files.readString(now.resolve("mods/reg/notes.txt"));
                            return j.equals("{\"folders\": [\""+esc.apply(w)+esc.apply("\\mods\\gdb\\devices")+"\", \""+esc.apply(o)+"2\\\\x\"]}\r\n")
                                &&pr.equals("a="+fwd.apply(w)+"/mods/p.json\nb="+prop.apply(w)+esc.apply("\\mods\\q.json")+"\n")
                                &&t.equals(w+"\\mods\\é.txt\n")
                                &&Files.readString(now.resolve("mods/reg/data.bin")).equals(o)&&Files.readString(now.resolve("traces/t.txt")).equals(o);
                        }catch(IOException e){return false;}};
                        // Renamed.
                        deleteTree(now);seedPaths.accept(old);
                        require(BmlPaths.moveOnce(old,now).equals(now)&&rewritten.get(),"paths rewritten after a rename: doubled backslashes (JSON), forward slashes and the properties writer's C\\: form, plain"+(win?" in another case":"")+"; a sibling folder's name, other files and traces untouched; line ends and other bytes kept");
                        require(log.get().contains("rewrote 1 path")&&log.get().contains("in "+Path.of("mods","reg","config.json")),"each file rewritten is logged");
                        // Copied (the rename fails).
                        deleteTree(now);seedPaths.accept(old);
                        BmlPaths.renameFailsForTests=true;
                        try{require(BmlPaths.moveOnce(old,now).equals(now)&&!Files.exists(old)&&rewritten.get(),"paths rewritten after a copy");}
                        finally{BmlPaths.renameFailsForTests=false;}
                        // Both exist (dev.18-38 left the paths in Patchbay's copy).
                        deleteTree(now);seedPaths.accept(now);Files.createDirectories(old);Files.writeString(old.resolve("bml.properties"),"x");
                        require(BmlPaths.moveOnce(old,now).equals(now)&&!Files.exists(old)&&rewritten.get(),"paths rewritten when both folders existed");
                    }
                    deleteTree(base);
                }

                // patchbay.properties: a bml.properties from before 1.0 is renamed when it is the only one; an existing
                // patchbay.properties stays the one in use. Sessions: patchbay.log, and bml.log for a session from before 1.0.
                {
                    Path cf=root.resolve("config-file");Files.createDirectories(cf);
                    Files.writeString(cf.resolve("bml.properties"),"a=1\n");
                    require(BmlPaths.configFile(cf).equals(cf.resolve("patchbay.properties"))&&Files.readString(cf.resolve("patchbay.properties")).equals("a=1\n")
                        &&!Files.exists(cf.resolve("bml.properties")),"bml.properties is renamed to patchbay.properties");
                    Files.writeString(cf.resolve("bml.properties"),"b=2\n");
                    require(BmlPaths.configFile(cf).equals(cf.resolve("patchbay.properties"))&&Files.readString(cf.resolve("patchbay.properties")).equals("a=1\n"),
                        "an existing patchbay.properties stays the one in use");
                    require(new BmlPaths(cf.getParent().resolve("cf-install"),cf).configFile.equals(cf.resolve("patchbay.properties")),"BmlPaths reads patchbay.properties");
                    Path s=root.resolve("session-log");Files.createDirectories(s);
                    require(SessionArchive.logFile(s).getFileName().toString().equals("patchbay.log"),"a new session logs to patchbay.log");
                    Files.writeString(s.resolve("bml.log"),"x");
                    require(SessionArchive.logFile(s).getFileName().toString().equals("bml.log"),"a session from before 1.0 is read from its bml.log");
                }

                // The marker. Only worked out here, never created: this test touches no real per-user folder.
                Path install=root.resolve("install");
                Files.createDirectories(install.resolve("loader/app"));
                require(!new BmlPaths(install).perUser,"a folder that isn't an install never uses the per-user folder");
                Files.writeString(install.resolve("loader/app/patchbay.jar"),"");
                require(new BmlPaths(install).perUser,"an install without the marker uses it");
                Files.createDirectories(install.resolve("config"));
                Files.writeString(install.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER),"");
                BmlPaths marked=new BmlPaths(install);
                require(!marked.perUser&&marked.configDir.equals(install.toAbsolutePath().normalize().resolve("config"))&&marked.enabledModsFile.startsWith(install.toAbsolutePath().normalize().resolve("state")),"the marker keeps everything in the install");
                SettingsFolder.ready(marked);
                require(!Files.exists(marked.stateDir.resolve("settings-imported")),"a marked install has nothing to set up");
                Files.delete(install.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER));

                // First run, into a scratch per-user folder: this install's own settings come across, once, and stay where they were.
                Files.createDirectories(install.resolve("config/mods/m/layouts"));
                Files.writeString(install.resolve("config/mods/m/settings.properties"),"a=1\n");
                Files.writeString(install.resolve("config/mods/m/layouts/l.json"),"own");
                Files.writeString(install.resolve("config/bml.properties"),"bitwig.executable=x\n");
                Files.createDirectories(install.resolve("state"));
                Files.writeString(install.resolve("state/enabled-mods.properties"),"mod.m=false\n");
                Files.writeString(install.resolve("state/selected-components.properties"),"component.a.group.b.ids=c\n");
                Path scratch=root.resolve("per-user/BML");
                BmlPaths user=new BmlPaths(install,scratch);
                require(user.modData("m").equals(scratch.toAbsolutePath().normalize().resolve("mods/m"))&&user.configFile.startsWith(scratch.toAbsolutePath().normalize())&&user.enabledModsFile.startsWith(scratch.toAbsolutePath().normalize()),"settings live in the per-user folder");
                require(user.sessionsDir.startsWith(install.toAbsolutePath().normalize())&&user.runtimeDir.startsWith(install.toAbsolutePath().normalize())&&user.stateDir.startsWith(install.toAbsolutePath().normalize()),"sessions, runtime and state stay in the install");
                SettingsFolder.ready(user);
                require(Files.readString(user.modData("m").resolve("settings.properties")).equals("a=1\n")&&Files.readString(user.modData("m").resolve("layouts/l.json")).equals("own"),"first run brings the mod's data across");
                require(Files.readString(user.configFile).contains("bitwig.executable=x")&&Files.readString(user.enabledModsFile).contains("mod.m=false")&&!Files.exists(scratch.resolve("selected-components.properties")),"first run brings Patchbay's own choices across, but no component choice");
                require(Files.exists(install.resolve("config/mods/m/settings.properties"))&&Files.exists(install.resolve("state/enabled-mods.properties")),"what was copied from stays");
                Files.writeString(user.modData("m").resolve("settings.properties"),"a=2\n");
                Files.writeString(install.resolve("config/mods/m/settings.properties"),"a=3\n");
                SettingsFolder.ready(user);
                require(Files.readString(user.modData("m").resolve("settings.properties")).equals("a=2\n"),"an existing per-user folder wins");
                try(java.util.stream.Stream<Path> left=Files.list(scratch.getParent())){require(left.count()==1,"setting up leaves nothing beside the folder");}

                // A tick of a mod not here isn't lost, and a new mod still starts ticked.
                EnabledModStore ticks=new EnabledModStore(user);
                ticks.save(Map.of("alpha",false));
                require(Files.readString(user.enabledModsFile).contains("mod.m=false")&&Files.readString(user.enabledModsFile).contains("mod.alpha=false"),"saving keeps the ticks of absent mods");
                Map<String,Boolean> ticked=ticks.load(mods);
                require(!ticked.get("alpha")&&ticked.get("beta")&&ticked.size()==2,"only present mods are listed; a newly found one starts ticked");

                // Deleting: refused while Bitwig runs and for a test install; only that folder goes.
                String deleteRefused=null;
                try{SettingsFolder.delete(user,true);}catch(IOException expected){deleteRefused=expected.getMessage();}
                require(deleteRefused!=null&&Files.isDirectory(scratch),"delete refused while Bitwig is running");
                deleteRefused=null;
                Files.writeString(install.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER),"");
                try{SettingsFolder.delete(new BmlPaths(install),false);}catch(IOException expected){deleteRefused=expected.getMessage();}
                require(deleteRefused!=null&&Files.exists(install.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER)),"a test install's folder and marker are never deleted");
                Files.delete(install.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER));
                deleteRefused=null;
                try{SettingsFolder.delete(new BmlPaths(install,root),false);}catch(IOException expected){deleteRefused=expected.getMessage();}
                require(deleteRefused!=null,"a folder Patchbay itself is inside is never deleted");
                Path beside=scratch.resolveSibling("beside.txt");Files.writeString(beside,"keep");
                SettingsFolder.delete(user,false);
                require(!Files.exists(scratch)&&Files.exists(beside)&&Files.exists(install.resolve("config/patchbay.properties")),"delete removes only that folder");
                Files.delete(beside);
                SettingsFolder.ready(user);
                require(Files.isDirectory(scratch)&&!Files.exists(user.modData("m").resolve("settings.properties")),"after a delete, this install's old settings don't come back");

                componentsPassThrough(root.resolve("components"));
                disabledMods(root.resolve("disabled"));

                System.out.println("SELF_TEST_OK mods=2 selection=ok unused_settings=ok state=ok session=ok reconcile=ok area_homepage=ok folder_list=ok device_folders=ok mod_data=ok created_resources=ok settings_folder=ok components_pass_through=ok disabled_mods=ok");
            } finally {
                deleteTree(root);
            }
        }

        /** mod.area and mod.homepage: optional; the area falls back to the name's prefix, then "Other". */
        /** How Bitwig ended, from synthetic Bitwig logs shaped like the real ones (Windows 6.1.7, Linux 6.1.4). */
        private static void bitwigExit(Path dir) throws Exception {
            Files.createDirectories(dir);
            java.time.ZoneId zone=java.time.ZoneId.of("Europe/London");
            java.time.Instant start=java.time.LocalDateTime.of(2026,11,28,17,37,48).atZone(zone).toInstant();
            String head="[2026-11-28 17:37:48.570 info] Initializing application user model id\n"
                +"Java arguments: -XX:+UseZGC \"-XX:ErrorFile="+dir.resolve("jvm crash.log")+"\" -DinstallationRoot=.\n"
                +"[2026-11-28 17:37:50.000 float-main-app info] Found engine crash report file BITWIG_ENGINE.mdmp.\n";
            Path log=dir.resolve(BitwigExit.LOG),prev=dir.resolve(BitwigExit.PREVIOUS_LOG);
            Files.writeString(log,head+"[2026-11-28 17:38:16.428 gui-toolkit-core info] Application event loop has finished\n");
            require(BitwigExit.classify(dir,start,zone).kind()==BitwigExit.Kind.NORMAL,"exit: normal close (an engine crash doesn't count)");
            Files.writeString(log,head+"[2026-11-28 17:38:00.000 float-main-app error] Application crashing in subsystem GUI\n");
            BitwigExit.Result crash=BitwigExit.classify(dir,start,zone);
            require(crash.kind()==BitwigExit.Kind.CRASH&&crash.line().startsWith("Bitwig exit: CRASH")&&crash.line().contains("GUI"),"exit: Bitwig's own crash line");
            Files.writeString(log,head);
            BitwigExit.Result killed=BitwigExit.classify(dir,start,zone);
            require(killed.kind()==BitwigExit.Kind.CRASH&&killed.line().contains("ended without closing"),"exit: log ends without shutdown (killed)");
            Path jvm=dir.resolve("jvm crash.log");
            Files.writeString(jvm,"# A fatal error has been detected by the Java Runtime Environment\n");
            Files.setLastModifiedTime(jvm,java.nio.file.attribute.FileTime.from(start.plusSeconds(30)));
            Files.writeString(log,head+"[2026-11-28 17:38:16.428 gui-toolkit-core info] Application event loop has finished\n");
            require(BitwigExit.classify(dir,start,zone).line().contains("fatal error"),"exit: JVM fatal-error file written during the run");
            Files.setLastModifiedTime(jvm,java.nio.file.attribute.FileTime.from(start.minusSeconds(3600)));
            require(BitwigExit.classify(dir,start,zone).kind()==BitwigExit.Kind.NORMAL,"exit: an older fatal-error file is ignored");
            require(BitwigExit.classify(dir,start.plusSeconds(600),zone).kind()==BitwigExit.Kind.UNKNOWN,"exit: a log of another run isn't used");
            Files.move(log,prev,StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(log,"[2026-11-4 19:18:25.975 info] stdout successfully redirected\n");
            require(BitwigExit.classify(dir,start,zone).kind()==BitwigExit.Kind.NORMAL,"exit: the run is found in the previous-run log");
            require(BitwigExit.classify(dir,null,zone).kind()==BitwigExit.Kind.UNKNOWN,"exit: no start time");
            Path unpadded=dir.resolve("unpadded.log");
            Files.writeString(unpadded,"[2026-11-25 8:40:6.821 info] Initializing application user model id\n");
            require(BitwigExit.firstStamp(unpadded,zone).equals(java.time.LocalDateTime.of(2026,11,25,8,40,6,821_000_000).atZone(zone).toInstant()),"exit: unpadded time fields");
            require(BitwigExit.firstStamp(log,zone).equals(java.time.LocalDateTime.of(2026,11,4,19,18,25,975_000_000).atZone(zone).toInstant()),"exit: unpadded Linux timestamp");
            require("/x y/c.log".equals(BitwigExit.errorFileOption("Java arguments: -a \"-XX:ErrorFile=/x y/c.log\" -b"))
                &&"/h/.BitwigStudio/log/c.log".equals(BitwigExit.errorFileOption("Java arguments: -a -XX:ErrorFile=/h/.BitwigStudio/log/c.log -b")),"exit: ErrorFile quoted and plain");
        }

        private static void areaAndHomepage(Path root) throws Exception {
            Path mods=root.resolve("mods");
            String base=manifest("a1","Arranger: Add Points","1.0");
            Files.createDirectories(mods.resolve("a1"));Files.writeString(mods.resolve("a1/mod.json"),base);
            Files.createDirectories(mods.resolve("a2"));Files.writeString(mods.resolve("a2/mod.json"),manifest("a2","Plain Name","1.0")
                .replace("\"description\":\"Self-test manifest\"","\"description\":\"Self-test manifest\",\"area\":\"arranger\",\"homepage\":\"https://example.com/a2\""));
            Files.createDirectories(mods.resolve("a3"));Files.writeString(mods.resolve("a3/mod.json"),manifest("a3","Loose","1.0")
                .replace("\"description\":\"Self-test manifest\"","\"description\":\"Self-test manifest\",\"homepage\":\"file:///etc/passwd\""));
            PackageInventory.Snapshot s=PackageInventory.inspect(mods);
            PackageInventory.Entry a1=s.find("a1"),a2=s.find("a2"),a3=s.find("a3");
            require(a1.area().equals("Arranger")&&a1.shortName().equals("Add Points")&&a1.homepage==null&&a1.issues.isEmpty(),"area from the name's prefix");
            require(a2.area().equals("arranger")&&a2.shortName().equals("Plain Name")&&a2.homepage!=null&&a2.homepage.getHost().equals("example.com"),"declared area and homepage");
            require(a3.area().equals("Other")&&a3.homepage==null&&a3.issues.stream().anyMatch(i->i.code().equals("INVALID_HOMEPAGE")&&!i.blocking())&&a3.loadable(),"a homepage that isn't http(s) is a warning and ignored");
        }

        /**
         * components/ is passed through as it is: Patchbay doesn't read it, so a component manifest
         * naming a parent or group no mod declares, a stray file and a mod that still declares
         * component_groups make no issue, and the mod stays loadable.
         */
        private static void componentsPassThrough(Path root) throws Exception {
            Path mods=root.resolve("mods"),components=root.resolve("components");
            Files.createDirectories(mods.resolve("framework"));
            Files.writeString(mods.resolve("framework/mod.json"),manifest("framework","Framework","1.0")
                .replace("\"manifest_version\":2","\"manifest_version\":3,\"package_type\":\"mod\",\"component_groups\":{\"themes\":{\"name\":\"Themes\",\"selection\":\"single\"}}"));
            Files.createDirectories(components.resolve("old-theme"));
            Files.writeString(components.resolve("old-theme/mod.json"),"{\"manifest_version\":3,\"package_type\":\"component\",\"component\":{\"id\":\"old-theme\",\"name\":\"Old\",\"version\":\"1\",\"author\":\"x\",\"description\":\"x\",\"parent\":\"nobody\",\"group\":\"nothing\",\"interface_version\":\"9\"},\"resources\":{}}");
            Files.writeString(components.resolve("stray.bte"),"Accent: #FF0000");
            Files.writeString(components.resolve("broken.json"),"{ not json");
            PackageInventory.Snapshot s=PackageInventory.inspect(mods);
            require(s.issues().isEmpty(),"components/ makes no issue: "+s.issues());
            require(s.find("framework").loadable(),"a mod that still declares component_groups loads");
        }

        private static String manifest(String id,String name,String version) {
            return "{\"manifest_version\":2,\"mod\":{\"id\":\""+id+"\",\"version\":\""+version+"\",\"name\":\""+name+"\",\"author\":\"Self Test\",\"description\":\"Self-test manifest\"},\"built_against\":{\"bitwig_version\":\"6.1.3\",\"platform\":\"windows\",\"architecture\":\"x64\"},\"targets\":{},\"hooks\":[],\"trace_targets\":[{\"id\":\"self\",\"class\":\"example.Helper\",\"method\":\"run\",\"descriptor\":\"()V\"}]}";
        }
        /** Settings that nothing reads any more (development builds' signing settings) are dropped when
         *  the settings are read, so saving leaves none behind; the rest stay. */
        private static void unusedSettings(Path root) throws Exception {
            Files.createDirectories(root.resolve("config"));
            Files.writeString(root.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER),"");
            BmlPaths p=new BmlPaths(root);
            Files.writeString(p.configFile,String.join("\n","mods.signatures=warn","ui.mods.show_unsigned=false",
                "mods.key.alpha=RWQraxUDC4/RpLmXTUQZPtNzhGBMEd3dcIKLW8VA6X1touCCyfcgjkvJ","mods.trusted_copy.beta=abc","mods.favourites=alpha",""));
            BmlConfig c=new BmlConfig(p);c.load();c.save();
            String saved=Files.readString(p.configFile);
            require(!saved.contains("mods.signatures")&&!saved.contains("show_unsigned")&&!saved.contains("mods.key.")&&!saved.contains("trusted_copy"),"unused settings are dropped: "+saved);
            require(saved.contains("mods.favourites=alpha"),"the rest stay: "+saved);
        }
        /** Disable Mod: the stored list, what a ticked mod keeps from being disabled, and the issues hidden. */
        private static void disabledMods(Path root) throws IOException {
            require(DisabledMods.parse(" b, a,,b ").equals(new TreeSet<>(List.of("a","b")))&&DisabledMods.format(List.of("b","a","b")).equals("a,b"),"disabled list parse and format");
            Files.createDirectories(root.resolve("config"));
            Files.writeString(root.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER),"");
            BmlPaths p=new BmlPaths(root);
            BmlConfig c=new BmlConfig(p);c.load();
            require(c.disabledMods().isEmpty()&&c.modsShow().equals("All"),"nothing disabled by default");
            c.setDisabledMods(List.of("theme","not-installed"));c.setModsShow("Disabled");c.save();
            BmlConfig again=new BmlConfig(p);again.load();
            require(again.disabledMods().equals(new TreeSet<>(List.of("not-installed","theme")))&&again.modsShow().equals("Disabled"),"disabled list kept in the install's patchbay.properties");
            require(Files.readString(p.configFile).contains("mods.disabled=not-installed,theme"),"stored as mods.disabled");
            PackageInventory.Entry a=entry(root,"a"),b=entry(root,"b"),cc=entry(root,"c"),d=entry(root,"d");
            a.requires=Map.of("b","");b.requires=Map.of("c","");
            List<PackageInventory.Entry> all=List.of(a,b,cc,d);
            Map<String,List<String>> needed=DisabledMods.neededBy(all,e->e==a);
            require(needed.keySet().equals(Set.of("b","c"))&&needed.get("c").equals(List.of("A")),"a ticked mod's prerequisites, direct and through another, can't be disabled");
            require(DisabledMods.neededBy(all,e->false).isEmpty(),"with nothing ticked, anything can be disabled");
            d.issue("INVALID_MANIFEST",PackageInventory.Severity.BLOCKING,"broken","fix");
            a.issue("INVALID_AREA",PackageInventory.Severity.WARNING,"area","fix");
            List<PackageInventory.Issue> issues=List.of(d.issues.get(0),a.issues.get(0));
            List<PackageInventory.Issue> shown=DisabledMods.visible(issues,all,Set.of("d"));
            require(shown.equals(List.of(a.issues.get(0))),"a disabled mod's issues are hidden");
            require(DisabledMods.visible(issues,all,Set.of("gone")).size()==2,"an ID that isn't installed hides nothing");
        }
        private static PackageInventory.Entry entry(Path root,String id){
            PackageInventory.Entry e=new PackageInventory.Entry(root.resolve("mods").resolve(id));e.id=id;e.name=id.toUpperCase(Locale.ROOT);return e;
        }
        private static void require(boolean ok,String label) { if (!ok) throw new IllegalStateException("Self-test failed: " + label); }
        private static void deleteTree(Path root) throws IOException {
            if (!Files.exists(root)) return;
            try (var s = Files.walk(root)) {
                for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
