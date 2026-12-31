package patchbay.loader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.StandardOpenOption;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Patchbay's update in place. A release lists its own files in {@code PATCHBAY-FILES.txt} ("sha256  path"
 * lines): the launchers, {@code loader/}, the docs, the mod kit and the frameworks in {@code mods/}. An
 * update is unpacked into {@code update/ready/} first; when Patchbay closes (or on Install now, which then
 * reopens it) a helper, run from a copy of the running jar, waits for Patchbay (and Bitwig) to close, then
 * swaps only those files. Everything else stays as it
 * is: other mods, {@code maps/}, sessions, logs, the settings and what Bitwig writes while it runs.
 *
 * <p>The swap: the new list goes to {@code update/swap-files.txt} and the marker {@code update/swap.properties}
 * is written; the files being replaced or removed are copied to {@code update/backup.part/} (its list written
 * last, which marks it complete); each new file is copied beside its place and moved over it, the control jar
 * last; files the new version no longer has are deleted. The backup then becomes {@code update/previous/}
 * (kept for "Restore previous version"), and the marker is removed. A marker found when Patchbay starts means
 * a swap stopped halfway: it is finished from the update it came from when that is still whole, otherwise
 * the backup is put back.
 *
 * <p>Every Patchbay process (window and command line) holds a shared lock on {@code update/install.lock} while
 * it runs; the helper swaps only while it holds that lock exclusively. So a window opened while a helper waits
 * for Bitwig opens the version still in place, and the helper swaps once that window has closed too; a
 * window opened during a swap waits the few seconds it takes.
 */
final class PatchbayUpdate {
    /** The list of Patchbay's own files, at a release's root and an install's. */
    static final String FILES="PATCHBAY-FILES.txt";
    /** The control jar: replaced last, so a stopped swap still starts the old or the new window. */
    static final String CONTROL_JAR="loader/app/patchbay.jar";
    /** The control jar's name before 1.0: an install going back to such a version gets it last too. */
    static final String OLD_CONTROL_JAR="loader/app/bml-control.jar";
    static final String READY="ready",PREVIOUS="previous";
    /** Folders an install's own files sit in, when an install from before the list has none (see {@link #derive}). */
    private static final List<String> CODE_FOLDERS=List.of("loader/","docs/","modkit/","map-tools/");
    /** The launchers and files at an install's root, by their names now and before 1.0. */
    private static final Set<String> ROOT_FILES=Set.of("patchbay.cmd","patchbay.sh","Patchbay.command","patchbay-cli.cmd","patchbay-cli.sh",
        "patchbay-launch.cmd","patchbay-launch.sh","BML.command","bml-ui.cmd","bml-ui.sh","launch-bitwig.cmd","launch-bitwig.sh",
        "README.md","INSTALL.md","LICENSE","THIRD_PARTY_NOTICES.md","ACKNOWLEDGEMENTS.md","BUILD-INFO.json","RELEASE-MANIFEST.json");
    /** Never Patchbay's files, whatever a list says: what people keep, and what Bitwig writes while it runs. */
    private static final List<String> NEVER=List.of("maps/","config/","state/","sessions/","components/","nitro/","update/","logs/",
        "loader/helper-cache/","loader/mod-runtime/","loader/jvmti/reports/","loader/jvmti/active-session.txt");
    /** An unpacked release is a few MB; anything near this isn't one. */
    static final long MAX_UNPACKED=1_000_000_000L;

    final Path root,dir,ready,previous,marker,swapFiles,backupPart,result,log,lockFile,helperPid;
    /** This process's hold on the install (see {@link #holdInstall}); kept until it exits. */
    private static FileChannel heldChannel;
    private static FileLock held;
    /** Tests only: the swap stops dead after this many files, as if the computer had switched off. */
    static int stopAfterForTests=-1;

    PatchbayUpdate(Path root){
        this.root=root.toAbsolutePath().normalize();
        dir=this.root.resolve("update");
        ready=dir.resolve(READY);previous=dir.resolve(PREVIOUS);
        marker=dir.resolve("swap.properties");swapFiles=dir.resolve("swap-files.txt");
        backupPart=dir.resolve("backup.part");result=dir.resolve("result.properties");log=dir.resolve("update.log");
        lockFile=dir.resolve("install.lock");helperPid=dir.resolve("helper.pid");
    }

    // ---- who is using the install -----------------------------------------------------------------------------

    /**
     * Marks this process as running from the install until it exits (a shared lock): a helper won't swap files
     * under it. Waits while a helper is swapping (it holds the lock exclusively for the few seconds that takes).
     * False when the lock can't be had (a file system without locks); Patchbay still runs.
     */
    synchronized boolean holdInstall(){
        if(held!=null)return true;
        try{
            Files.createDirectories(dir);
            FileChannel ch=FileChannel.open(lockFile,StandardOpenOption.CREATE,StandardOpenOption.READ,StandardOpenOption.WRITE);
            held=ch.lock(0,Long.MAX_VALUE,true);heldChannel=ch;
            return true;
        }catch(IOException|RuntimeException ex){return false;}
    }
    /** Tests only: lets go of {@link #holdInstall}. */
    static synchronized void releaseForTests(){
        try{if(held!=null)held.release();if(heldChannel!=null)heldChannel.close();}catch(IOException ignored){}
        held=null;heldChannel=null;
    }
    /** Set when the file system can't lock: the helper then goes by Patchbay's process alone, as before locks. */
    private boolean noLocks;
    /** The install to itself (no Patchbay running from it), or null while any Patchbay holds it. */
    private FileLock tryExclusive(){
        FileChannel ch=null;
        try{
            Files.createDirectories(dir);
            ch=FileChannel.open(lockFile,StandardOpenOption.CREATE,StandardOpenOption.READ,StandardOpenOption.WRITE);
            FileLock l=ch.tryLock(0,Long.MAX_VALUE,false);
            if(l==null)ch.close();
            return l;
        }catch(java.nio.channels.OverlappingFileLockException held){
            try{ch.close();}catch(IOException ignored){}
            return null;
        }catch(IOException|RuntimeException cantLock){
            try{if(ch!=null)ch.close();}catch(IOException ignored){}
            if(!noLocks)log("the install can't be locked here ("+cantLock+"): going ahead");
            noLocks=true;
            return null;
        }
    }
    /** A helper started earlier that is still waiting (for Bitwig, or for a window to close) to swap. */
    boolean helperWaiting(){
        try{
            if(!Files.isRegularFile(helperPid))return false;
            long pid=Long.parseLong(Files.readString(helperPid).strip());
            return pid!=ProcessHandle.current().pid()&&LiveProcess.find(pid).isPresent();
        }catch(IOException|RuntimeException ex){return false;}
    }

    // ---- lists ------------------------------------------------------------------------------------------------

    /** path -> SHA-256 from a folder's list; null when it has none. */
    static Map<String,String> manifest(Path folder) throws IOException {
        return readList(folder.resolve(FILES));
    }
    static Map<String,String> readList(Path f) throws IOException {
        if(!Files.isRegularFile(f))return null;
        Map<String,String> m=new TreeMap<>();
        for(String line:Files.readAllLines(f,StandardCharsets.UTF_8)){
            if(line.isBlank()||line.startsWith("#"))continue;
            if(line.length()<67||!line.substring(64,66).equals("  ")||!line.substring(0,64).matches("[0-9a-fA-F]{64}"))
                throw new IOException(f.getFileName()+": a line isn't \"<sha256>  <path>\": "+line);
            String p=line.substring(66).strip();
            if(!owned(p))throw new IOException(f.getFileName()+" lists a file Patchbay doesn't own: "+p);
            m.put(p,line.substring(0,64).toLowerCase(Locale.ROOT));
        }
        return m;
    }
    static void writeList(Path f,Map<String,String> m) throws IOException {
        StringBuilder s=new StringBuilder();
        for(Map.Entry<String,String> e:new TreeMap<>(m).entrySet())s.append(e.getValue()).append("  ").append(e.getKey()).append('\n');
        Files.createDirectories(f.getParent());
        Path tmp=f.resolveSibling(f.getFileName()+".tmp");
        Files.writeString(tmp,s,StandardCharsets.UTF_8);
        move(tmp,f);
    }
    /** A path a list may name: relative, inside the install, not the list itself, not people's or Bitwig's files. */
    static boolean owned(String p){
        if(p.isEmpty()||p.startsWith("/")||p.contains("\\")||p.contains(":")||p.equals(FILES))return false;
        for(String part:p.split("/"))if(part.isEmpty()||part.equals(".")||part.equals(".."))return false;
        for(String n:NEVER)if(p.startsWith(n)||p.equals(n))return false;
        return true;
    }
    private static String modId(String p){
        if(!p.startsWith("mods/"))return null;
        int s=p.indexOf('/',5);
        return s<0?null:p.substring(5,s);
    }

    /**
     * The files of an install from before the list: everything in its code folders and its launchers, the
     * files the new version lists, and the folders of the frameworks it ships. Files that are neither are
     * left alone; a file only the old version had in its code folders is removed (it is in the backup).
     */
    Map<String,String> derive(Map<String,String> incoming) throws IOException {
        Set<String> frameworks=new HashSet<>();
        for(String p:incoming.keySet()){String id=modId(p);if(id!=null)frameworks.add(id);}
        Map<String,String> m=new TreeMap<>();
        try(Stream<Path> all=Files.walk(root)){
            for(Path f:all.filter(Files::isRegularFile).toList()){
                String p=root.relativize(f).toString().replace('\\','/');
                if(!owned(p))continue;
                String id=modId(p);
                boolean mine=incoming.containsKey(p)||ROOT_FILES.contains(p)||(id!=null&&frameworks.contains(id));
                for(String c:CODE_FOLDERS)if(p.startsWith(c))mine=true;
                if(mine)m.put(p,sha(f));
            }
        }
        return m;
    }

    /** What a swap changes: the files before, the files after. In an update (not a restore), frameworks someone has updated past the release's are left out of both. */
    record Plan(Map<String,String> before,Map<String,String> after,List<String> kept,boolean derived){}
    Plan plan(Path source) throws IOException {
        boolean restoring=source.normalize().equals(previous.normalize());
        Map<String,String> after=manifest(source);
        if(after==null)throw new IOException("the update has no list of Patchbay's files ("+FILES+")");
        Map<String,String> before=manifest(root);
        boolean derived=before==null;
        if(derived)before=derive(after);
        List<String> kept=new ArrayList<>();
        for(String id:new java.util.TreeSet<>(after.keySet().stream().map(PatchbayUpdate::modId).filter(x->x!=null).toList())){
            String have=modVersion(root.resolve("mods").resolve(id)),offered=modVersion(source.resolve("mods").resolve(id));
            if(!restoring&&have!=null&&offered!=null&&Sources.newer(have,offered))kept.add(id);
        }
        Map<String,String> b=new TreeMap<>(before),a=new TreeMap<>(after);
        // A file the new version ships, already there but not on the old list, is replaced too: back it up.
        for(String p:after.keySet())if(!b.containsKey(p)&&Files.isRegularFile(root.resolve(p)))b.put(p,sha(root.resolve(p)));
        b.keySet().removeIf(p->kept.contains(modId(p)));a.keySet().removeIf(p->kept.contains(modId(p)));
        return new Plan(b,a,List.copyOf(kept),derived);
    }
    private static String modVersion(Path dir){
        try{
            Path j=dir.resolve("mod.json");
            if(!Files.isRegularFile(j))return null;
            Map<String,Object> m=SimpleJson.object(SimpleJson.parse(Files.readString(j,StandardCharsets.UTF_8)));
            // Manifest v3 keeps the version under "mod"; older manifests at the top.
            if(m.get("mod") instanceof Map<?,?> mod&&mod.get("version") instanceof String s)return s;
            return m.get("version") instanceof String s?s:null;
        }catch(Exception ex){return null;}
    }

    // ---- versions ---------------------------------------------------------------------------------------------

    /** The Patchbay version a folder holds (its RELEASE-MANIFEST.json), or null. */
    static String version(Path folder){
        try{
            Path j=folder.resolve("RELEASE-MANIFEST.json");
            if(!Files.isRegularFile(j))return null;
            Object v=SimpleJson.object(SimpleJson.parse(Files.readString(j,StandardCharsets.UTF_8))).get("loader_version");
            return v instanceof String s&&!s.isBlank()?s:null;
        }catch(Exception ex){return null;}
    }
    /** The version unpacked in update/ready/, when it is whole; null otherwise. */
    String readyVersion(){return Files.isDirectory(ready)&&whole(ready)?version(ready):null;}
    /** The version kept in update/previous/, when it is whole; null otherwise. */
    String previousVersion(){return Files.isDirectory(previous)&&whole(previous)?version(previous):null;}

    // ---- unpacking --------------------------------------------------------------------------------------------

    /**
     * Unpacks a downloaded release ZIP (one top folder) into update/ready/: into a temporary folder first,
     * checked against its own list, then renamed. Returns the version it holds.
     */
    String stage(Path zip) throws IOException {
        Files.createDirectories(dir);
        Path part=dir.resolve("ready.part");
        deleteTree(part);
        try{
            unzip(zip,part);
            if(manifest(part)==null)throw new IOException("the download has no list of Patchbay's files ("+FILES+"); this release can't be installed in place");
            if(!whole(part))throw new IOException("the download is damaged: its files don't match its list");
            String v=version(part);
            if(v==null)throw new IOException("the download doesn't say which version it is");
            deleteTree(ready);
            move(part,ready);
            return v;
        }finally{deleteTree(part);}
    }
    private static void unzip(Path zip,Path dest) throws IOException {
        String top=null;long total=0;
        Files.createDirectories(dest);
        try(ZipInputStream in=new ZipInputStream(Files.newInputStream(zip))){
            for(ZipEntry e;(e=in.getNextEntry())!=null;){
                String n=e.getName().replace('\\','/');
                int s=n.indexOf('/');
                if(s<=0)throw new IOException("the download isn't one release folder");
                String t=n.substring(0,s),rest=n.substring(s+1);
                if(top==null)top=t;else if(!top.equals(t))throw new IOException("the download isn't one release folder");
                if(rest.isEmpty())continue;
                for(String part:rest.split("/"))if(part.equals("..")||part.contains(":"))throw new IOException("the download names a file outside its folder");
                Path out=dest.resolve(rest).normalize();
                if(!out.startsWith(dest))throw new IOException("the download names a file outside its folder");
                if(e.isDirectory()){Files.createDirectories(out);continue;}
                Files.createDirectories(out.getParent());
                byte[] buf=new byte[65536];
                try(var o=Files.newOutputStream(out)){
                    for(int r;(r=in.read(buf))!=-1;){total+=r;if(total>MAX_UNPACKED)throw new IOException("the download unpacks to more than 1 GB");o.write(buf,0,r);}
                }
                if(!BmlPaths.WINDOWS&&(rest.endsWith(".sh")||rest.endsWith(".command")))
                    try{Files.setPosixFilePermissions(out,PosixFilePermissions.fromString("rwxr-xr-x"));}catch(UnsupportedOperationException ignored){}
            }
        }
        if(top==null)throw new IOException("the download is empty");
    }
    /** Every file of the folder's list is there, as listed. */
    static boolean whole(Path folder){
        try{
            Map<String,String> m=manifest(folder);
            if(m==null)return false;
            for(Map.Entry<String,String> e:m.entrySet()){
                Path f=folder.resolve(e.getKey());
                if(!Files.isRegularFile(f)||!sha(f).equals(e.getValue()))return false;
            }
            return true;
        }catch(IOException ex){return false;}
    }

    // ---- the swap ---------------------------------------------------------------------------------------------

    /** How a swap or a recovery ended, for the window to say. */
    record Outcome(String kind,String version,String from,String message){}

    /**
     * Swaps in update/{@code sourceName}/ (ready: the update; previous: back to the version before). On a
     * failure partway the backup is put back at once, so the install is as it was.
     */
    Outcome swap(String sourceName) throws IOException {
        Path source=dir.resolve(sourceName);
        if(!whole(source))throw new IOException("update/"+sourceName+" isn't whole");
        Plan plan=plan(source);
        String to=version(source),from=String.valueOf(version(root));
        writeList(swapFiles,plan.after());
        Path oldList=dir.resolve("before-files.txt");
        if(Files.isRegularFile(root.resolve(FILES)))Files.copy(root.resolve(FILES),oldList,StandardCopyOption.REPLACE_EXISTING);
        else Files.deleteIfExists(oldList);
        Properties p=new Properties();p.setProperty("source",sourceName);p.setProperty("to",String.valueOf(to));p.setProperty("from",from);
        writeProps(marker,p);
        log("swap "+from+" -> "+to+" from update/"+sourceName+(plan.derived()?" (no list in the install: derived)":"")+(plan.kept().isEmpty()?"":" keeping newer "+plan.kept()));
        deleteTree(backupPart);
        backup(plan.before());
        try{
            apply(source,plan.before(),plan.after());
        }catch(IOException|RuntimeException ex){
            log("swap failed: "+ex+"; putting the backup back");
            restore(plan.before(),plan.after());
            clear();
            throw new IOException(ex.getMessage()==null?ex.toString():ex.getMessage(),ex);
        }
        return finish(sourceName,to,from);
    }

    private void backup(Map<String,String> before) throws IOException {
        Files.createDirectories(backupPart);
        for(String p:before.keySet()){
            Path f=root.resolve(p);
            if(!Files.isRegularFile(f))continue;
            Path b=backupPart.resolve(p);
            Files.createDirectories(b.getParent());
            Files.copy(f,b,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.COPY_ATTRIBUTES);
        }
        for(String rootFile:List.of("RELEASE-MANIFEST.json"))if(!before.containsKey(rootFile)&&Files.isRegularFile(root.resolve(rootFile)))
            Files.copy(root.resolve(rootFile),backupPart.resolve(rootFile),StandardCopyOption.REPLACE_EXISTING);
        Map<String,String> present=new TreeMap<>();
        for(String p:before.keySet())if(Files.isRegularFile(backupPart.resolve(p)))present.put(p,sha(backupPart.resolve(p)));
        writeList(backupPart.resolve(FILES),present); // last: the backup is complete
    }

    private void apply(Path source,Map<String,String> before,Map<String,String> after) throws IOException {
        List<String> order=new ArrayList<>(after.keySet());
        order.sort(Comparator.comparing(PatchbayUpdate::controlJar));
        int done=0;
        for(String p:order){
            if(done++==stopAfterForTests)throw new Error("stopped for a test");
            put(source.resolve(p),root.resolve(p),after.get(p));
        }
        for(String p:before.keySet())if(!after.containsKey(p))remove(root.resolve(p));
        Path list=source.resolve(FILES);
        Path tmp=root.resolve(FILES+".patchbay-new");
        Files.copy(list,tmp,StandardCopyOption.REPLACE_EXISTING);
        move(tmp,root.resolve(FILES));
    }
    private static boolean controlJar(String p){return p.equals(CONTROL_JAR)||p.equals(OLD_CONTROL_JAR);}
    /** Puts the backup back: the files from before, and none the new version added. */
    private void restore(Map<String,String> before,Map<String,String> after) throws IOException {
        Map<String,String> saved=manifest(backupPart);
        if(saved==null)return; // the backup never completed: no file was changed
        List<String> order=new ArrayList<>(saved.keySet());
        order.sort(Comparator.comparing(PatchbayUpdate::controlJar));
        for(String p:order)put(backupPart.resolve(p),root.resolve(p),saved.get(p));
        for(String p:after.keySet())if(!saved.containsKey(p))remove(root.resolve(p));
        Path rm=backupPart.resolve("RELEASE-MANIFEST.json");
        if(!saved.containsKey("RELEASE-MANIFEST.json")&&Files.isRegularFile(rm))Files.copy(rm,root.resolve("RELEASE-MANIFEST.json"),StandardCopyOption.REPLACE_EXISTING);
        // The install's list goes back to the old one, or away when it had none.
        Path oldList=dir.resolve("before-files.txt");
        if(Files.isRegularFile(oldList))move(oldList,root.resolve(FILES));
        else Files.deleteIfExists(root.resolve(FILES));
    }

    private Outcome finish(String sourceName,String to,String from) throws IOException {
        Path source=dir.resolve(sourceName);
        deleteTree(source);
        deleteTree(previous);
        move(backupPart,previous);
        boolean back=PREVIOUS.equals(sourceName);
        Outcome o=new Outcome(back?"restored":"updated",to,from,
            back?AppText.NAME+" "+to+" is back in place of "+from+".":AppText.NAME+" "+to+" is installed.");
        writeResult(o);
        clear();
        log(o.kind()+" "+from+" -> "+to);
        return o;
    }
    private void clear() throws IOException {
        Files.deleteIfExists(marker);Files.deleteIfExists(swapFiles);Files.deleteIfExists(dir.resolve("before-files.txt"));
        deleteTree(backupPart);
    }

    /**
     * When Patchbay starts: a marker left by a swap that stopped. Finishes it from its source when that is
     * still whole, else puts the backup back. Returns what happened, or null when there was nothing to do.
     */
    Outcome recover() throws IOException {
        if(!Files.isRegularFile(marker))return null;
        Properties p=readProps(marker);
        String sourceName=p.getProperty("source",READY),to=p.getProperty("to","?"),from=p.getProperty("from","?");
        Map<String,String> after=readList(swapFiles);
        Map<String,String> before=manifest(backupPart);
        Path source=dir.resolve(sourceName);
        log("found a swap that stopped ("+from+" -> "+to+")");
        if(after!=null&&whole(source)){
            if(before==null){deleteTree(backupPart);Plan plan=plan(source);before=plan.before();after=plan.after();backup(before);}
            apply(source,before,after);
            Outcome done=finish(sourceName,to,from);
            Outcome o=new Outcome("finished",to,from,"An update to "+AppText.NAME+" "+to+" was interrupted. It has been finished.");
            writeResult(o);
            log("finished from update/"+sourceName+" ("+done.kind()+")");
            return o;
        }
        Outcome o;
        if(before!=null){
            restore(before,after==null?Map.of():after);
            o=new Outcome("rolled-back",from,to,"An update to "+AppText.NAME+" "+to+" was interrupted and couldn't be finished. "+AppText.NAME+" "+from+" was put back.");
        }else{
            o=new Outcome("not-started",from,to,"An update to "+AppText.NAME+" "+to+" was interrupted before it changed anything. "+AppText.NAME+" "+from+" is unchanged.");
        }
        clear();
        writeResult(o);
        log(o.kind());
        return o;
    }

    /** What the last swap or recovery said, once: read and removed. */
    Outcome takeResult(){
        try{
            if(!Files.isRegularFile(result))return null;
            Properties p=readProps(result);
            Files.deleteIfExists(result);
            return new Outcome(p.getProperty("kind",""),p.getProperty("version",""),p.getProperty("from",""),p.getProperty("message",""));
        }catch(IOException ex){return null;}
    }
    private void writeResult(Outcome o) throws IOException {
        Properties p=new Properties();
        p.setProperty("kind",o.kind());p.setProperty("version",String.valueOf(o.version()));p.setProperty("from",String.valueOf(o.from()));p.setProperty("message",o.message());
        writeProps(result,p);
    }
    /** Records a swap that failed, for the window to say when it opens again. */
    void failed(String why){
        try{
            Properties p=readProps(marker);
            writeResult(new Outcome("failed",p.getProperty("from","?"),p.getProperty("to","?"),why));
        }catch(IOException ignored){
            try{writeResult(new Outcome("failed","","",why));}catch(IOException alsoIgnored){}
        }
    }

    // ---- the helper -------------------------------------------------------------------------------------------

    /** Removes helper jars left by earlier swaps (they can't remove themselves while they run). */
    void cleanHelpers(){
        if(helperWaiting())return; // it runs from one of them
        try(Stream<Path> s=Files.isDirectory(dir)?Files.list(dir):Stream.empty()){
            for(Path f:s.toList())if(f.getFileName().toString().matches("helper-\\d+\\.jar"))try{Files.deleteIfExists(f);}catch(IOException ignored){}
        }catch(IOException ignored){}
    }

    /**
     * Starts the helper that swaps update/{@code sourceName}/ in once this process ({@code waitFor}) has
     * exited, then opens Patchbay again when {@code reopen}. It runs from a copy of the running control jar,
     * never from a file it replaces.
     */
    void startSwap(String sourceName,long waitFor,boolean reopen) throws IOException {
        Path helper=dir.resolve("helper-"+System.currentTimeMillis()+".jar");
        Path running=root.resolve(CONTROL_JAR);
        if(!Files.isRegularFile(running))running=root.resolve(OLD_CONTROL_JAR);
        Files.copy(running,helper,StandardCopyOption.REPLACE_EXISTING);
        String java=ProcessHandle.current().info().command().orElse("java");
        new ProcessBuilder(java,"-Djava.awt.headless=true","-cp",helper.toString(),PatchbayUpdate.class.getName(),
                "swap",root.toString(),String.valueOf(waitFor),sourceName,reopen?"reopen":"stay")
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
    }

    /** The helper: {@code swap <install> <pid to wait for> <ready|previous> [reopen|stay]}. */
    public static void main(String[] args) throws Exception {
        if(args.length<4||args.length>5||!"swap".equals(args[0])){System.err.println("usage: swap <install> <pid> <ready|previous> [reopen|stay]");System.exit(2);}
        PatchbayUpdate u=new PatchbayUpdate(Path.of(args[1]));
        boolean reopen=args.length<5||"reopen".equals(args[4]);
        try{Files.createDirectories(u.dir);Files.writeString(u.helperPid,String.valueOf(ProcessHandle.current().pid()));}catch(IOException ignored){}
        try{run(u,args,reopen);}
        finally{try{Files.deleteIfExists(u.helperPid);}catch(IOException ignored){}}
    }
    private static void run(PatchbayUpdate u,String[] args,boolean reopen){
        long pid=Long.parseLong(args[2]);
        boolean exited=ProcessHandle.of(pid).map(h->{try{h.onExit().get(60,java.util.concurrent.TimeUnit.SECONDS);return true;}catch(Exception ex){return !h.isAlive();}}).orElse(true);
        if(!exited){u.log("Patchbay didn't close; nothing was changed");u.failedBeforeStart("Patchbay didn't close, so the update wasn't installed.");System.exit(1);}
        PlatformOps platform=PlatformOps.detect();
        helper(u,args[3],reopen&&!"false".equals(System.getProperty("patchbay.update.relaunch")),
            ()->{try{return !platform.listBitwigPids().isEmpty();}catch(Exception unknown){return true;}},Duration.ofSeconds(2),u::relaunch);
    }
    /** The helper once Patchbay has exited: swap when free, then open Patchbay again only when asked to (Install Now). */
    static Outcome helper(PatchbayUpdate u,String sourceName,boolean reopen,BooleanSupplier bitwigRunning,Duration poll,Runnable reopener){
        Outcome o=u.swapWhenFree(bitwigRunning,poll,sourceName);
        if(reopen)reopener.run();
        else u.log("not reopening "+AppText.NAME+(o==null?"":" ("+o.kind()+")"));
        return o;
    }
    private void failedBeforeStart(String why){
        try{writeResult(new Outcome("failed","","",why));}catch(IOException ignored){}
    }

    /**
     * Waits while Bitwig runs or a Patchbay runs from the install, then swaps holding the install to itself;
     * a failure is recorded for the window (the install is as it was).
     */
    Outcome swapWhenFree(BooleanSupplier bitwigRunning,Duration poll,String sourceName){
        boolean saidBitwig=false,saidWindow=false;
        FileLock lock=null;
        while(true){
            if(bitwigRunning.getAsBoolean()){
                if(!saidBitwig){log("Bitwig is running: the update waits for it to close");saidBitwig=true;}
            }else if((lock=tryExclusive())!=null||noLocks)break;
            else if(!saidWindow){log(AppText.NAME+" is open: the update waits for it to close");saidWindow=true;}
            try{Thread.sleep(poll.toMillis());}catch(InterruptedException ex){Thread.currentThread().interrupt();return null;}
        }
        try{
            if(!whole(dir.resolve(sourceName))&&!Files.isRegularFile(marker)){log("update/"+sourceName+" is gone: nothing to install");return null;}
            return swap(sourceName);
        }
        catch(IOException|RuntimeException ex){
            String why="The update couldn't be installed: "+(ex.getMessage()==null?ex.toString():ex.getMessage())+". "+AppText.NAME+" is as it was.";
            log(why);
            try{writeResult(new Outcome("failed","","",why));}catch(IOException ignored){}
            return new Outcome("failed","","",why);
        }finally{
            if(lock!=null)try{lock.release();lock.channel().close();}catch(IOException ignored){}
        }
    }

    /**
     * Opens the window again with the install's own launcher: patchbay.cmd/.sh, or bml-ui.cmd/.sh in a version
     * from before 1.0 (there patchbay.cmd/.sh is the command line, and patchbay-cli is missing).
     */
    void relaunch(){
        try{
            Path launcher=windowLauncher(BmlPaths.WINDOWS);
            ProcessBuilder pb=BmlPaths.WINDOWS
                ?new ProcessBuilder("cmd.exe","/c",launcher.toString())
                :new ProcessBuilder("/bin/sh",launcher.toString());
            pb.directory(root.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
        }catch(IOException ex){log("couldn't open "+AppText.NAME+" again: "+ex.getMessage());}
    }

    /** The window's launcher in the install as it is now (see {@link #relaunch}). */
    Path windowLauncher(boolean windows){
        String ext=windows?".cmd":".sh";
        Path launcher=root.resolve("patchbay"+ext);
        return Files.isRegularFile(root.resolve("patchbay-cli"+ext))&&Files.isRegularFile(launcher)?launcher:root.resolve("bml-ui"+ext);
    }

    // ---- files ------------------------------------------------------------------------------------------------

    /** Copies {@code from} beside {@code to} and moves it over, unless {@code to} already holds it. */
    private static void put(Path from,Path to,String sha) throws IOException {
        if(Files.isRegularFile(to)&&sha(to).equals(sha))return;
        Files.createDirectories(to.getParent());
        Path tmp=to.resolveSibling(to.getFileName()+".patchbay-new");
        Files.copy(from,tmp,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.COPY_ATTRIBUTES);
        move(tmp,to);
    }
    /** Deletes one of Patchbay's files (never a folder someone put in its place), then any folder it leaves empty. */
    private void remove(Path f) throws IOException {
        if(!Files.isRegularFile(f,java.nio.file.LinkOption.NOFOLLOW_LINKS))return;
        Files.deleteIfExists(f);
        for(Path d=f.getParent();d!=null&&!d.equals(root)&&d.startsWith(root);d=d.getParent()){
            try(Stream<Path> s=Files.list(d)){if(s.findAny().isPresent())break;}
            catch(IOException gone){break;}
            Files.deleteIfExists(d);
        }
    }
    static void move(Path from,Path to) throws IOException {
        try{Files.move(from,to,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException ex){Files.move(from,to,StandardCopyOption.REPLACE_EXISTING);}
    }
    static void deleteTree(Path dir) throws IOException {
        if(!Files.exists(dir))return;
        try(Stream<Path> all=Files.walk(dir)){
            for(Path p:all.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);
        }
    }
    static String sha(Path f) throws IOException {
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            try(InputStream in=Files.newInputStream(f)){byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;)d.update(b,0,n);}
            return HexFormat.of().formatHex(d.digest());
        }catch(java.security.NoSuchAlgorithmException ex){throw new IOException(ex);}
    }
    private static Properties readProps(Path f) throws IOException {
        Properties p=new Properties();
        try(var r=Files.newBufferedReader(f,StandardCharsets.UTF_8)){p.load(r);}
        return p;
    }
    private static void writeProps(Path f,Properties p) throws IOException {
        Files.createDirectories(f.getParent());
        Path tmp=f.resolveSibling(f.getFileName()+".tmp");
        try(var w=Files.newBufferedWriter(tmp,StandardCharsets.UTF_8)){p.store(w,null);}
        move(tmp,f);
    }
    void log(String line){
        try{
            Files.createDirectories(dir);
            Files.writeString(log,java.time.LocalDateTime.now().withNano(0)+" Patchbay update: "+line+System.lineSeparator(),StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
        }catch(IOException ignored){}
    }
}
