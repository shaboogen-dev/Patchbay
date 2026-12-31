package patchbay.loader;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Patchbay's update in place, offline: a normal update and going back, a swap stopped halfway (finished
 * from the update, and put back when the update is damaged), an install from before the file list, a
 * framework updated past the release's, a failure partway, Bitwig running, and checksums that don't match.
 * People's files (other mods, maps, settings, sessions, what Bitwig writes) must come through every case.
 * With a folder as its argument it also renders the update dialogs there.
 *
 * <p>Run: java -cp "patchbay.jar;<this compiled>" patchbay.loader.PatchbayUpdateSmoke [png folder]
 */
public final class PatchbayUpdateSmoke {
    static int failures;
    static void check(boolean ok,String what){System.out.println((ok?"ok  ":"FAIL ")+what);if(!ok)failures++;}

    static final Map<String,String> A=new TreeMap<>(Map.of(
        "loader/app/patchbay.jar","jar A","loader/a.txt","only in A","docs/d.md","doc A",
        "mods/fw/mod.json","{\"id\":\"fw\",\"version\":\"1.0.0\"}","mods/fw/fw.jar","fw A","bml-ui.cmd","ui",
        "RELEASE-MANIFEST.json","{\"loader_version\":\"1.0.0\"}"));
    static final Map<String,String> B=new TreeMap<>(Map.of(
        "loader/app/patchbay.jar","jar B","docs/d.md","doc B","docs/new.md","new in B",
        "mods/fw/mod.json","{\"id\":\"fw\",\"version\":\"1.1.0\"}","mods/fw/fw.jar","fw B","bml-ui.cmd","ui",
        "RELEASE-MANIFEST.json","{\"loader_version\":\"2.0.0\"}"));
    /** People's and Bitwig's files: never touched. */
    static final Map<String,String> KEEP=new TreeMap<>(Map.of(
        "maps/windows-6.1.10-map1/pack.json","map","mods/user-mod/mod.json","{\"id\":\"user-mod\",\"version\":\"1.0.0\"}",
        "config/patchbay.properties","bitwig.executable=x","sessions/s1/session.properties","s","loader/helper-cache/h.bin","cache",
        "loader/mod-runtime/build-info.txt","runtime","loader/jvmti/reports/r.txt","report","guard_selective.py","test tool"));

    public static void main(String[] args) throws Exception {
        if(args.length==1&&args[0].equals("--sleep")){Thread.sleep(30_000);return;} // a stand-in for a waiting helper
        Path base=Files.createTempDirectory("patchbay-update-smoke");
        try{
            normalAndBack(base.resolve("normal"));
            renamedFiles(base.resolve("renamed"));
            stopped(base.resolve("stop-finish"),false);
            stopped(base.resolve("stop-rollback"),true);
            stoppedBeforeChanges(base.resolve("stop-early"));
            noList(base.resolve("no-list"));
            newerFramework(base.resolve("newer-framework"));
            newerFrameworkV3(base.resolve("newer-framework-v3"));
            unlistedFile(base.resolve("unlisted"));
            failurePartway(base.resolve("failure"));
            bitwigRunning(base.resolve("bitwig"));
            installOnClose(base.resolve("on-close"));
            windowOpenWhileWaiting(base.resolve("window-open"));
            checksums(base.resolve("checksums"));
            releaseList();
            linkClosesFirst();
            if(args.length>0)render(Path.of(args[0]));
        }finally{PatchbayUpdate.deleteTree(base);}
        System.out.println(failures==0?"PATCHBAY_UPDATE_SMOKE_OK":"PATCHBAY_UPDATE_SMOKE_FAILED "+failures);
        System.exit(failures==0?0:1);
    }

    // ---- set-up ----

    static void write(Path root,Map<String,String> files) throws IOException {
        for(Map.Entry<String,String> e:files.entrySet()){
            Path f=root.resolve(e.getKey());Files.createDirectories(f.getParent());Files.writeString(f,e.getValue(),StandardCharsets.UTF_8);
        }
    }
    static void list(Path root,Map<String,String> files) throws IOException {
        Map<String,String> m=new TreeMap<>();
        for(String p:files.keySet())m.put(p,PatchbayUpdate.sha(root.resolve(p)));
        PatchbayUpdate.writeList(root.resolve(PatchbayUpdate.FILES),m);
    }
    static PatchbayUpdate install(Path root,boolean withList) throws IOException {
        write(root,A);write(root,KEEP);
        if(withList)list(root,A);
        return new PatchbayUpdate(root);
    }
    /** A release ZIP of B's files under one top folder; {@code damage}: one file differs from the list. */
    static Path releaseZip(Path where,Map<String,String> files,boolean damage) throws IOException {
        Path stage=where.resolve("release-stage");
        write(stage,files);list(stage,files);
        if(damage)Files.writeString(stage.resolve("docs/d.md"),"tampered");
        Path zip=where.resolve("Patchbay-2.0.0-windows.zip");
        try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(zip));Stream<Path> all=Files.walk(stage)){
            for(Path p:all.filter(Files::isRegularFile).sorted().toList()){
                z.putNextEntry(new ZipEntry("Patchbay-2.0.0-windows/"+stage.relativize(p).toString().replace('\\','/')));
                z.write(Files.readAllBytes(p));z.closeEntry();
            }
        }
        PatchbayUpdate.deleteTree(stage);
        return zip;
    }
    static boolean holds(Path root,Map<String,String> files) throws IOException {
        for(Map.Entry<String,String> e:files.entrySet()){
            Path f=root.resolve(e.getKey());
            if(!Files.isRegularFile(f)||!Files.readString(f).equals(e.getValue())){System.out.println("     differs: "+e.getKey());return false;}
        }
        return true;
    }
    static boolean exactly(Path root,Map<String,String> owned) throws IOException {
        if(!holds(root,owned)||!holds(root,KEEP))return false;
        try(Stream<Path> all=Files.walk(root)){
            for(Path f:all.filter(Files::isRegularFile).toList()){
                String p=root.relativize(f).toString().replace('\\','/');
                if(p.startsWith("update/")||p.equals(PatchbayUpdate.FILES))continue;
                if(!owned.containsKey(p)&&!KEEP.containsKey(p)){System.out.println("     extra: "+p);return false;}
            }
        }
        return true;
    }

    // ---- cases ----

    static void normalAndBack(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        Path zip=releaseZip(root.getParent().resolve("normal-zip"),B,false);
        check("2.0.0".equals(u.stage(zip))&&"2.0.0".equals(u.readyVersion()),"the download is unpacked into update/ready and checked against its list");
        PatchbayUpdate.Outcome o=u.swap(PatchbayUpdate.READY);
        check(o.kind().equals("updated")&&o.version().equals("2.0.0"),"update: "+o.message());
        check(exactly(root,B),"update: Patchbay's files are the new version's; a file only the old one had is gone; people's files untouched");
        check(PatchbayUpdate.manifest(root).keySet().equals(B.keySet()),"update: the install's list is the new version's");
        check(!Files.exists(u.ready)&&!Files.exists(u.marker)&&!Files.exists(u.backupPart),"update: nothing left halfway (no ready, marker or partial backup)");
        check("1.0.0".equals(u.previousVersion()),"update: the version before is kept whole in update/previous");
        PatchbayUpdate.Outcome said=u.takeResult();
        check(said!=null&&said.message().equals(AppText.NAME+" 2.0.0 is installed.")&&u.takeResult()==null,"update: the window is told once: "+(said==null?"nothing":said.message()));
        o=u.swap(PatchbayUpdate.PREVIOUS);
        check(o.kind().equals("restored")&&exactly(root,A),"restore previous version: the old version is back exactly");
        check("2.0.0".equals(u.previousVersion()),"restore previous version: the version left is now the previous one");
    }

    /** Files laid out as before 1.0 (bml-control.jar, the window as bml-ui, patchbay.cmd the command line), and after. */
    static final Map<String,String> OLD_NAMES=new TreeMap<>(Map.of(
        "loader/app/bml-control.jar","jar old","bml-ui.cmd","window","bml-ui.sh","window","patchbay.cmd","cli","patchbay.sh","cli",
        "launch-bitwig.cmd","launch","BML.command","mac","loader/api/bml-api.jar","api",
        "RELEASE-MANIFEST.json","{\"loader_version\":\"1.0.0\"}"));
    static final Map<String,String> NEW_NAMES=new TreeMap<>(Map.ofEntries(
        Map.entry("loader/app/patchbay.jar","jar new"),Map.entry("patchbay.cmd","window"),Map.entry("patchbay.sh","window"),
        Map.entry("patchbay-cli.cmd","cli"),Map.entry("patchbay-cli.sh","cli"),Map.entry("patchbay-launch.cmd","launch"),
        Map.entry("bml-ui.cmd","forwarder"),Map.entry("bml-ui.sh","forwarder"),Map.entry("BML.command","forwarder"),Map.entry("Patchbay.command","mac"),
        Map.entry("loader/api/patchbay-api.jar","api"),Map.entry("loader/api/bml-api.jar","api"),
        Map.entry("RELEASE-MANIFEST.json","{\"loader_version\":\"2.0.0\"}")));

    /** The update that renames Patchbay's files: the old ones go, the window opens with the launcher the version has. */
    static void renamedFiles(Path root) throws Exception {
        write(root,OLD_NAMES);write(root,KEEP);list(root,OLD_NAMES);
        PatchbayUpdate u=new PatchbayUpdate(root);
        check(u.windowLauncher(true).getFileName().toString().equals("bml-ui.cmd")&&u.windowLauncher(false).getFileName().toString().equals("bml-ui.sh"),
            "before 1.0 the window opens again with bml-ui (patchbay.cmd is the command line there)");
        u.stage(releaseZip(root.getParent().resolve("renamed-zip"),NEW_NAMES,false));
        PatchbayUpdate.Outcome o=u.swap(PatchbayUpdate.READY);
        check(o.kind().equals("updated")&&exactly(root,NEW_NAMES),"renamed files: the new names are in place, the old jar and launch-bitwig are gone, people's files untouched");
        check(u.windowLauncher(true).getFileName().toString().equals("patchbay.cmd")&&u.windowLauncher(false).getFileName().toString().equals("patchbay.sh"),
            "renamed files: the window opens again with patchbay.cmd / patchbay.sh");
        o=u.swap(PatchbayUpdate.PREVIOUS);
        check(o.kind().equals("restored")&&exactly(root,OLD_NAMES)&&u.windowLauncher(true).getFileName().toString().equals("bml-ui.cmd"),
            "renamed files: back to the version before, exactly, and its window opens with bml-ui again");
    }

    static void stopped(Path root,boolean damaged) throws Exception {
        PatchbayUpdate u=install(root,true);
        u.stage(releaseZip(root.getParent().resolve(root.getFileName()+"-zip"),B,false));
        PatchbayUpdate.stopAfterForTests=2;
        try{u.swap(PatchbayUpdate.READY);check(false,"the test stop happens");}catch(Error stoppedDead){}
        finally{PatchbayUpdate.stopAfterForTests=-1;}
        check(Files.exists(u.marker)&&!holds(root,A)&&!holds(root,B),"stopped swap: the marker is left and the install is half and half");
        if(damaged)Files.writeString(u.ready.resolve("docs/new.md"),"damaged");
        PatchbayUpdate.Outcome o=u.recover();
        if(!damaged){
            check(o!=null&&o.kind().equals("finished")&&exactly(root,B),"stopped swap, update whole: finished from update/ready: "+(o==null?"nothing":o.message()));
            check("1.0.0".equals(u.previousVersion()),"stopped swap, finished: the backup is the previous version");
        }else{
            check(o!=null&&o.kind().equals("rolled-back")&&exactly(root,A),"stopped swap, update damaged: the backup is put back: "+(o==null?"nothing":o.message()));
            check(PatchbayUpdate.manifest(root).keySet().equals(A.keySet()),"stopped swap, put back: the install's list is the old one again");
        }
        check(!Files.exists(u.marker)&&u.recover()==null,"stopped swap: the marker is gone, a second start finds nothing to do");
        PatchbayUpdate.Outcome said=u.takeResult();
        check(said!=null&&said.kind().equals(o.kind()),"stopped swap: the window says which it did");
    }

    static void stoppedBeforeChanges(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        u.stage(releaseZip(root.getParent().resolve("early-zip"),B,false));
        PatchbayUpdate.stopAfterForTests=0;
        try{u.swap(PatchbayUpdate.READY);}catch(Error stoppedDead){}
        finally{PatchbayUpdate.stopAfterForTests=-1;}
        PatchbayUpdate.deleteTree(u.ready);
        PatchbayUpdate.Outcome o=u.recover();
        check(o!=null&&o.kind().equals("rolled-back")&&exactly(root,A),"stopped before the first file, update gone: the install is as it was: "+(o==null?"nothing":o.message()));
    }

    static void noList(Path root) throws Exception {
        PatchbayUpdate u=install(root,false);
        write(root,Map.of("loader/old-tool.dll","old","docs/old.md","old doc","README.md","old readme"));
        u.stage(releaseZip(root.getParent().resolve("nolist-zip"),B,false));
        PatchbayUpdate.Plan plan=u.plan(u.ready);
        check(plan.derived()&&plan.before().containsKey("loader/old-tool.dll")&&plan.before().containsKey("README.md")
            &&!plan.before().containsKey("loader/helper-cache/h.bin")&&!plan.before().containsKey("guard_selective.py")&&!plan.before().containsKey("mods/user-mod/mod.json"),
            "install without a list: its files are worked out from its code folders, launchers and the frameworks the update ships");
        PatchbayUpdate.Outcome o=u.swap(PatchbayUpdate.READY);
        check(o.kind().equals("updated")&&exactly(root,B),"install without a list: updated; old code files gone; people's and Bitwig's files untouched");
        check(PatchbayUpdate.manifest(root)!=null,"install without a list: it has one now");
        o=u.swap(PatchbayUpdate.PREVIOUS);
        Map<String,String> before=new TreeMap<>(A);before.putAll(Map.of("loader/old-tool.dll","old","docs/old.md","old doc","README.md","old readme"));
        check(o.kind().equals("restored")&&exactly(root,before),"install without a list: restoring the previous version brings every old file back");
    }

    static void newerFramework(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        write(root,Map.of("mods/fw/mod.json","{\"id\":\"fw\",\"version\":\"3.0.0\"}","mods/fw/fw.jar","fw from Get Mods"));
        u.stage(releaseZip(root.getParent().resolve("fw-zip"),B,false));
        PatchbayUpdate.Outcome o=u.swap(PatchbayUpdate.READY);
        check(o.kind().equals("updated")&&Files.readString(root.resolve("mods/fw/fw.jar")).equals("fw from Get Mods")
            &&Files.readString(root.resolve("docs/d.md")).equals("doc B"),"a framework updated past the release's is left as it is; the rest updates");
    }

    /** The same with manifest v3, which keeps the version under "mod" (an update once put older frameworks back). */
    static void newerFrameworkV3(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        write(root,Map.of("mods/fw/mod.json","{\"manifest_version\":3,\"mod\":{\"id\":\"fw\",\"version\":\"3.0.0\"}}","mods/fw/fw.jar","fw from Get Mods"));
        u.stage(releaseZip(root.getParent().resolve("fw3-zip"),B,false));
        PatchbayUpdate.Outcome o=u.swap(PatchbayUpdate.READY);
        check(o.kind().equals("updated")&&Files.readString(root.resolve("mods/fw/fw.jar")).equals("fw from Get Mods"),
            "manifest v3: a framework updated past the release's is left as it is");
    }

    static void unlistedFile(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        write(root,Map.of("INSTALL.md","the install's own"));
        Map<String,String> b2=new TreeMap<>(B);b2.put("INSTALL.md","the release's");
        u.stage(releaseZip(root.getParent().resolve("unlisted-zip"),b2,false));
        u.swap(PatchbayUpdate.READY);
        check(Files.readString(root.resolve("INSTALL.md")).equals("the release's"),"a file the update ships where the install had one it didn't list: replaced");
        u.swap(PatchbayUpdate.PREVIOUS);
        check(Files.isRegularFile(root.resolve("INSTALL.md"))&&Files.readString(root.resolve("INSTALL.md")).equals("the install's own"),
            "restoring the previous version brings that file back as it was (it was in the backup)");
    }

    static void failurePartway(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        u.stage(releaseZip(root.getParent().resolve("fail-zip"),B,false));
        Files.createDirectories(root.resolve("docs/new.md/blocked"));Files.writeString(root.resolve("docs/new.md/blocked/x"),"in the way");
        Map<String,String> keep=new TreeMap<>(KEEP);
        PatchbayUpdate.Outcome o=u.swapWhenFree(()->false,java.time.Duration.ofMillis(10),PatchbayUpdate.READY);
        check(o.kind().equals("failed")&&holds(root,A)&&holds(root,keep),"a file that can't be replaced: the backup is put back at once, the install is as it was: "+o.message());
        check(!Files.exists(u.marker)&&u.recover()==null,"after a failure: no marker, nothing to recover");
        PatchbayUpdate.Outcome said=u.takeResult();
        check(said!=null&&said.kind().equals("failed"),"after a failure: the window is told");
    }

    /** "Install Later": the helper swaps and doesn't open Patchbay again; Install Now does. */
    static void installOnClose(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        u.stage(releaseZip(root.getParent().resolve("close-zip"),B,false));
        int[] reopened={0};
        PatchbayUpdate.Outcome o=PatchbayUpdate.helper(u,PatchbayUpdate.READY,false,()->false,java.time.Duration.ofMillis(10),()->reopened[0]++);
        check(o!=null&&o.kind().equals("updated")&&exactly(root,B)&&reopened[0]==0,"install on close: the update goes into place and Patchbay isn't reopened");
        check(Files.readString(u.log).contains("not reopening"),"install on close: the log says Patchbay wasn't reopened");
        PatchbayUpdate.deleteTree(root);
        u=install(root,true);
        u.stage(releaseZip(root.getParent().resolve("now-zip"),B,false));
        o=PatchbayUpdate.helper(u,PatchbayUpdate.READY,true,()->false,java.time.Duration.ofMillis(10),()->reopened[0]++);
        check(o!=null&&o.kind().equals("updated")&&reopened[0]==1,"Install Now: the update goes into place and Patchbay is opened again");
    }
    /** A Patchbay opened while the helper waits: the helper doesn't swap under it, and swaps once it has closed. */
    static void windowOpenWhileWaiting(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        u.stage(releaseZip(root.getParent().resolve("lock-zip"),B,false));
        check(u.holdInstall(),"a Patchbay holds the install while it runs");
        PatchbayUpdate.Outcome[] got={null};
        Thread t=new Thread(()->got[0]=PatchbayUpdate.helper(u,PatchbayUpdate.READY,false,()->false,java.time.Duration.ofMillis(20),()->{}));
        t.start();
        Thread.sleep(400);
        check(t.isAlive()&&got[0]==null&&exactly(root,A)&&!Files.exists(u.marker),"Patchbay open: the helper waits and changes nothing");
        PatchbayUpdate.releaseForTests();
        t.join(10_000);
        check(!t.isAlive()&&got[0]!=null&&got[0].kind().equals("updated")&&exactly(root,B),"Patchbay closed: then the helper swaps");
        // A helper still waiting is seen by a new window (the sidebar says "Update waiting", nothing else starts one).
        Process sleeper=sleeper();
        try{
            Files.writeString(u.dir.resolve("helper.pid"),String.valueOf(sleeper.pid()));
            check(u.helperWaiting(),"a new window sees a helper still waiting");
        }finally{sleeper.destroy();sleeper.waitFor();}
        check(!u.helperWaiting(),"a helper that has gone isn't waiting");
        Files.deleteIfExists(u.dir.resolve("helper.pid"));
    }
    static Process sleeper() throws IOException {
        String java=ProcessHandle.current().info().command().orElse("java");
        return new ProcessBuilder(java,"-cp",System.getProperty("java.class.path"),"patchbay.loader.PatchbayUpdateSmoke","--sleep").start();
    }
    static void bitwigRunning(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        u.stage(releaseZip(root.getParent().resolve("bitwig-zip"),B,false));
        int[] asked={0};boolean[] untouched={true};
        PatchbayUpdate.Outcome o=u.swapWhenFree(()->{
            try{if(!holds(root,A))untouched[0]=false;}catch(IOException ex){untouched[0]=false;}
            return ++asked[0]<4;
        },java.time.Duration.ofMillis(20),PatchbayUpdate.READY);
        check(asked[0]==4&&untouched[0],"Bitwig running: the swap waits, changing nothing, until Bitwig has closed");
        check(o.kind().equals("updated")&&exactly(root,B),"Bitwig closed: then it updates");
    }

    static void checksums(Path root) throws Exception {
        PatchbayUpdate u=install(root,true);
        Path zip=releaseZip(root.getParent().resolve("damaged-zip"),B,true);
        try{u.stage(zip);check(false,"a download that doesn't match its own list is refused");}
        catch(IOException ex){check(ex.getMessage().contains("damaged")&&!Files.exists(u.ready)&&exactly(root,A),"a download that doesn't match its own list is refused; nothing is staged or changed: "+ex.getMessage());}
        Path good=releaseZip(root.getParent().resolve("good-zip"),B,false);
        PatchbayReleases r=new PatchbayReleases(new BmlPaths(root,null));
        PatchbayReleases.AppAsset wrong=new PatchbayReleases.AppAsset("windows","2.0.0",good.getFileName().toString(),good.toUri().toString(),Files.size(good),"0".repeat(64));
        try{r.download(wrong,u.dir,n->{});check(false,"a download that doesn't match GitHub's checksum is refused");}
        catch(GitHub.Mismatch ex){
            boolean left;try(Stream<Path> s=Files.list(u.dir)){left=s.anyMatch(p->p.getFileName().toString().endsWith(".zip")||p.getFileName().toString().endsWith(".part"));}
            check(!left&&!Files.exists(u.ready)&&exactly(root,A),"a download that doesn't match GitHub's checksum is refused and deleted; nothing changes");
        }
        PatchbayReleases.AppAsset right=new PatchbayReleases.AppAsset("windows","2.0.0",good.getFileName().toString(),good.toUri().toString(),Files.size(good),PatchbayUpdate.sha(good));
        Path got=r.download(right,u.dir,n->{});
        check("2.0.0".equals(u.stage(got)),"the stand-in release (a file address) downloads and stages when the checksum matches");
        PatchbayReleases.AppAsset none=new PatchbayReleases.AppAsset("windows","2.0.0","x.zip",good.toUri().toString(),1,null);
        try{r.download(none,u.dir,n->{});check(false,"a release without GitHub's checksum isn't downloaded");}
        catch(IOException ex){check(ex.getMessage().contains("checksum"),"a release without GitHub's checksum isn't downloaded");}
    }

    static void releaseList(){
        String body="[{\"tag_name\":\"0.37.0-dev.19\",\"html_url\":\"https://example.test/r/19\",\"draft\":false,\"prerelease\":false,\"assets\":["
            +"{\"name\":\"BML-0.37.0-dev.19-windows.zip\",\"size\":3000000,\"digest\":\"sha256:"+"a".repeat(64)+"\",\"browser_download_url\":\"https://example.test/w.zip\"},"
            +"{\"name\":\"BML-0.37.0-dev.19-macos.zip\",\"size\":3000000,\"digest\":\"sha256:"+"b".repeat(64)+"\",\"browser_download_url\":\"https://example.test/m.zip\"},"
            +"{\"name\":\"BML-0.37.0-dev.18-linux.zip\",\"size\":3000000,\"browser_download_url\":\"https://example.test/old.zip\"}]},"
            +"{\"tag_name\":\"0.37.0-dev.18\",\"html_url\":\"https://example.test/r/18\",\"draft\":false,\"prerelease\":false,\"assets\":[]}]";
        PatchbayReleases.Info i=PatchbayReleases.parse(body,1);
        check("0.37.0-dev.19".equals(i.latest())&&i.app("windows")!=null&&i.app("windows").sha256().equals("a".repeat(64))
            &&i.app("macos")!=null&&i.app("linux")==null,"the newest release's download per platform is read, with GitHub's checksum");
    }

    /** One dialog at a time: Release notes closes the Update dialog before its link confirmation opens. */
    static void linkClosesFirst() throws Exception {
        boolean[] closedFirst={false},ran={false};
        JDialog[] d=new JDialog[1];
        SwingUtilities.invokeAndWait(()->{
            try{PatchbayStyle.install();}catch(Exception e){throw new RuntimeException(e);}
            d[0]=PatchbayWindow.updateDialog(null,"0.37.0-dev.21",2_400_000,()->{ran[0]=true;closedFirst[0]=!d[0].isDisplayable();});
            JLabel link=find(d[0].getContentPane(),"Release notes");
            for(java.awt.event.MouseListener l:link.getMouseListeners())
                l.mouseClicked(new java.awt.event.MouseEvent(link,java.awt.event.MouseEvent.MOUSE_CLICKED,0,0,1,1,1,false));
        });
        SwingUtilities.invokeAndWait(()->{});
        check(ran[0]&&closedFirst[0],"Release notes: the Update dialog closes first, then the link confirmation opens on its own");
    }
    static JLabel find(Component c,String text){
        if(c instanceof JLabel l&&text.equals(l.getText()))return l;
        if(c instanceof Container k)for(Component x:k.getComponents()){JLabel f=find(x,text);if(f!=null)return f;}
        return null;
    }

    // ---- renders ----

    static void render(Path out) throws Exception {
        Files.createDirectories(out);
        SwingUtilities.invokeAndWait(()->{
            try{
                PatchbayStyle.install();
                save(PatchbayWindow.updateDialog(null,"0.37.0-dev.19",2_400_000,()->{}),out.resolve("update-confirm.png"));
                save(PatchbayWindow.installDialog(null,"0.37.0-dev.19",false),out.resolve("update-install.png"));
                save(PatchbayWindow.installDialog(null,"0.37.0-dev.19",true),out.resolve("update-install-bitwig-running.png"));
                save(PatchbayWindow.laterMessage(null,"0.37.0-dev.19",false),out.resolve("update-later.png"));
                save(PatchbayWindow.laterMessage(null,"0.37.0-dev.19",true),out.resolve("update-later-bitwig-running.png"));
            }catch(Exception e){throw new RuntimeException(e);}
        });
        System.out.println("rendered "+out);
    }
    static void save(JDialog d,Path file) throws Exception {
        d.pack();d.setSize(d.getWidth(),d.getPreferredSize().height);d.validate();
        Container c=d.getContentPane();
        c.setSize(d.getSize());c.doLayout();
        layout(c);
        double s=2;
        BufferedImage img=new BufferedImage((int)(c.getWidth()*s),(int)(c.getHeight()*s),BufferedImage.TYPE_INT_RGB);
        Graphics2D g=img.createGraphics();g.scale(s,s);c.paint(g);g.dispose();
        ImageIO.write(img,"png",file.toFile());
        d.dispose();
    }
    static void layout(Component c){if(c instanceof Container k){k.doLayout();for(Component x:k.getComponents())layout(x);}}
}
