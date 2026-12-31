package patchbay.loader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * A list of folders kept in a mod's own JSON resource, for a tool to edit. The mod says where in its
 * manifest: {@code "bml_tools": {"<tool id>": {"resource": "<resource ID>", "key": "<top-level key>"}}}.
 * Everything else in the file is left as it is. The resource should be marked "preserve", so the
 * list is in the mod's data folder ({@link ModData}), survives updates of the mod and a
 * change to it needs no new preparation. With {@code "paths": "portable"} in the declaration (a mod that reads its
 * list through bml.api.Paths), a folder inside one of Patchbay's folders is saved relative to it ({@link PortablePaths}),
 * and every entry is written that way at each save; without it, folders are saved absolute, as older mods read them.
 */
final class FolderListConfig {
    enum FolderState {OK,MISSING,UNREADABLE}
    /** How long a check waits for a disk. A sleeping or dead drive counts as missing until it answers. */
    static final long CHECK_TIMEOUT_MILLIS=2000;
    /** Checks still waiting for a disk: a later check of that folder waits on the same one. */
    private static final Map<String,CompletableFuture<FolderState>> RUNNING=new ConcurrentHashMap<>();

    final String modId,modName;
    final Path directory;
    /** Patchbay's folders, which a saved entry may be relative to (a plain relative entry: the components folder). */
    final PortablePaths paths;
    /** Whether the mod reads {@code ${...}} entries, so Patchbay writes them ({@code "paths": "portable"}). */
    final boolean portable;
    private final Path file;
    /** What the mod's folder holds to start a preserved file from; null for a file that is in the mod's folder. */
    private final Path shipped;
    private final String key;

    private FolderListConfig(String modId,String modName,Path directory,PortablePaths paths,boolean portable,Path file,Path shipped,String key){
        this.modId=modId;this.modName=modName;this.directory=directory;this.paths=paths;this.portable=portable;this.file=file;this.shipped=shipped;this.key=key;
    }

    /** A listed folder as a path to check: an absolute entry as it is; {@code ${settings}/...}, {@code ${components}/...}
     *  and {@code ${install}/...} inside that folder; a plain relative one (as a build writes for folders it ships inside
     *  the install, such as nitro/oscilloscope) inside the components folder. One that leads out of its folder, or names
     *  no folder Patchbay knows, is null, and counts as missing. */
    String absolute(String folder){
        if(PortablePaths.base(folder)==null)return folder;
        Path resolved=paths.resolve(folder);
        return resolved==null?null:resolved.toString();
    }

    /** How a folder is saved in the list: relative to one of Patchbay's folders when the mod reads that, otherwise absolute. */
    String saved(Path folder){
        Path absolute=folder.toAbsolutePath().normalize();
        return portable?paths.portable(absolute):absolute.toString();
    }

    /** Whether a listed entry names this folder: written as it, or read to the same absolute path. */
    boolean names(String entry,Path folder){
        Path absolute=folder.toAbsolutePath().normalize();
        if(entry.equals(absolute.toString())||entry.equals(saved(absolute)))return true;
        String full=absolute(entry);
        try{return full!=null&&Path.of(full).toAbsolutePath().normalize().equals(absolute);}catch(InvalidPathException ex){return false;}
    }

    /** The state of each listed folder, keyed as listed, relative entries read from the components folder. Call off the event thread. */
    Map<String,FolderState> checkListed(Collection<String> folders){
        Map<String,String> paths=new LinkedHashMap<>();
        for(String folder:folders)paths.put(folder,absolute(folder));
        Map<String,FolderState> states=check(new LinkedHashSet<>(paths.values().stream().filter(Objects::nonNull).toList()));
        Map<String,FolderState> out=new LinkedHashMap<>();
        for(var e:paths.entrySet())out.put(e.getKey(),e.getValue()==null?FolderState.MISSING:states.getOrDefault(e.getValue(),FolderState.MISSING));
        return out;
    }

    /** The installed mod declaring this tool, or null if none does. A manifest that can't be read doesn't declare it. */
    static FolderListConfig find(Path modsRoot,String toolId) throws IOException {
        if(!Files.isDirectory(modsRoot))return null;
        List<Path> dirs;
        try(Stream<Path> s=Files.list(modsRoot)){dirs=s.filter(Files::isDirectory).sorted().toList();}
        for(Path dir:dirs){
            Path manifest=dir.resolve("mod.json");
            if(!Files.isRegularFile(manifest))continue;
            try{
                Map<String,Object> root=SimpleJson.object(SimpleJson.parse(Files.readString(manifest,StandardCharsets.UTF_8)));
                if(!(root.get("bml_tools") instanceof Map<?,?> tools)||!(tools.get(toolId) instanceof Map<?,?> tool))continue;
                Map<String,Object> resource=SimpleJson.object(SimpleJson.object(root.get("resources")).get(String.valueOf(tool.get("resource"))));
                Path file=PackageInventory.resolveInside(dir,String.valueOf(resource.get("path")),false,false);
                Map<String,Object> mod=SimpleJson.object(root.get("mod"));
                String id=String.valueOf(mod.get("id"));
                Path shipped=null;
                if("preserve".equals(resource.get("persistence"))){
                    shipped=file;
                    file=ModData.resource(new BmlPaths(modsRoot.toAbsolutePath().normalize().getParent()),id,String.valueOf(resource.get("path")));
                }else if("created".equals(resource.get("persistence"))){
                    // the mod's own file in its data folder, which this tool writes first; nothing shipped
                    ModData.checkCreatedName(id,String.valueOf(tool.get("resource")),String.valueOf(resource.get("path")));
                    file=ModData.resource(new BmlPaths(modsRoot.toAbsolutePath().normalize().getParent()),id,String.valueOf(resource.get("path")));
                }
                boolean portable="portable".equals(tool.get("paths"));
                return new FolderListConfig(id,String.valueOf(mod.get("name")),dir.toAbsolutePath().normalize(),PortablePaths.forMods(modsRoot),portable,file,shipped,String.valueOf(tool.get("key")));
            }catch(RuntimeException|IOException unreadable){}
        }
        return null;
    }

    /** The folders listed. A file that isn't there yet lists none; one that can't be understood throws, and is left alone. */
    List<String> read() throws IOException {
        Object list=readRoot().get(key);
        if(list==null)return List.of();
        if(!(list instanceof List<?> items))throw new IOException(key+" in "+file.getFileName()+" isn't a list");
        List<String> folders=new ArrayList<>();
        for(Object item:items){
            if(!(item instanceof String folder))throw new IOException(key+" in "+file.getFileName()+" lists something that isn't a folder");
            folders.add(folder);
        }
        return folders;
    }

    /** The kinds that have a save folder, in {@code "save_to"}: where Patchbay installs devices, modules and modulators
     *  ({@link Devices}) and mods save the ones they make. Each is scanned in its own right, apart from the list (the framework reads it). */
    static final List<String> KINDS=List.of("device","module","modulator");

    /** The chosen save folders: kind to the entry as saved (absolute, or {@code ${settings}/...} for a portable mod). */
    Map<String,String> targets() throws IOException {
        Map<String,String> out=new LinkedHashMap<>();
        if(!(readRoot().get("save_to") instanceof Map<?,?> m))return out;
        for(String kind:KINDS)if(m.get(kind) instanceof String entry&&!entry.isBlank())out.put(kind,entry);
        return out;
    }

    /** The framework's own folder for a kind, used when none is chosen: {@code generated/<kind>s} beside its config. */
    Path ownFolder(String kind){
        if(!KINDS.contains(kind))throw new IllegalArgumentException(kind);
        return file.toAbsolutePath().normalize().getParent().resolve("generated").resolve(kind+"s");
    }

    /** The save folder set for a kind: the chosen one, or the framework's own. {@code there}: it can be used now (the
     *  framework's own always can: it is made when needed). {@code shown}: the folder in words, also when it can't be read as one. */
    record Place(Path folder,boolean there,String shown){}
    /** Waits for the disk, within the time limit: call off the event thread. */
    Place place(String kind) throws IOException {
        String entry=targets().get(kind);
        if(entry==null){Path own=ownFolder(kind);return new Place(own,true,own.toString());}
        String full=absolute(entry);
        try{
            if(full!=null){
                Path p=Path.of(full).toAbsolutePath().normalize();
                return new Place(p,check(List.of(p.toString())).get(p.toString())==FolderState.OK,p.toString());
            }
        }catch(InvalidPathException unusable){}
        return new Place(null,false,entry);
    }

    /** The folders the framework scans, in its order: the save folders (the framework's own in place of a chosen one that
     *  isn't there), then the listed ones, without those inside another of them. Call off the event thread. */
    List<Path> scanned() throws IOException {
        List<Path> all=folders(null);
        return all.stream().filter(p->all.stream().noneMatch(o->!o.equals(p)&&p.startsWith(o))).toList();
    }
    /** As above with those inside another, and without the listed entry {@code except}. */
    List<Path> folders(String except) throws IOException {
        List<Path> all=new ArrayList<>();
        for(String kind:KINDS){
            Place p=place(kind);
            Path folder=p.there()?p.folder():ownFolder(kind);
            if(Files.isDirectory(folder)&&!all.contains(folder))all.add(folder);
        }
        for(String entry:read()){
            if(entry.equals(except))continue;
            String full=absolute(entry);
            try{
                if(full==null)continue;
                Path p=Path.of(full).toAbsolutePath().normalize();
                if(!all.contains(p))all.add(p);
            }catch(InvalidPathException unusable){}
        }
        return all;
    }

    /** Makes {@code folder} the save folder for {@code kind}, or goes back to the framework's own with null. The list is
     *  left as it is. */
    void target(String kind,Path folder) throws IOException {
        if(!KINDS.contains(kind))throw new IllegalArgumentException(kind);
        Map<String,Object> root=readRoot();
        Map<String,Object> to=new LinkedHashMap<>();
        if(root.get("save_to") instanceof Map<?,?> m)for(var e:m.entrySet())to.put(String.valueOf(e.getKey()),e.getValue());
        if(folder==null)to.remove(kind);else to.put(kind,saved(folder));
        if(to.isEmpty())root.remove("save_to");else root.put("save_to",to);
        writeRoot(root);
    }

    /** Replaces the list. Written to a new file first, so a failure leaves the old one whole. For a mod that reads
     *  portable entries, every folder is written in that form, so absolute entries saved before are rewritten; an
     *  entry that can't be read is kept as it is. */
    void write(List<String> folders) throws IOException {write(folders,null);}
    private void write(List<String> folders,String keep) throws IOException {
        Map<String,Object> root=readRoot();
        List<Object> entries=new ArrayList<>(),kept=new ArrayList<>();
        for(String folder:folders){
            String entry=form(folder);
            if(!portable||!entries.contains(entry))entries.add(entry);
        }
        if(root.get(KEPT) instanceof List<?> l)for(Object o:l)if(o instanceof String s&&entries.contains(form(s)))kept.add(form(s));
        if(keep!=null&&!kept.contains(form(keep)))kept.add(form(keep));
        root.put(key,entries);   // the save folders ("save_to") are apart from the list: left as they are
        if(kept.isEmpty())root.remove(KEPT);else root.put(KEPT,kept);
        writeRoot(root);
    }
    private String form(String folder){
        Path full=portable?paths.resolve(folder):null;
        return full==null?folder:paths.portable(full);
    }

    /** The listed folders Patchbay added itself: save folders used before, which still hold devices. Taking one out of the
     *  list takes it out of here, so one the user adds is the user's. */
    private static final String KEPT="kept_folders";
    List<String> kept() throws IOException {
        List<String> listed=read(),out=new ArrayList<>();
        if(readRoot().get(KEPT) instanceof List<?> l)for(Object o:l)for(String entry:listed)if(o instanceof String s&&form(s).equals(form(entry)))out.add(entry);
        return out;
    }
    /** Lists a folder as one Patchbay added; one listed already stays as it is. */
    void keep(Path folder) throws IOException {
        List<String> next=new ArrayList<>(read());
        for(String entry:next)if(names(entry,folder))return;
        next.add(saved(folder));
        write(next,saved(folder));
    }
    /** The user added a folder that is listed already: it is theirs from now on. */
    void own(String entry) throws IOException {
        Map<String,Object> root=readRoot();
        if(!(root.get(KEPT) instanceof List<?> l))return;
        List<Object> left=new ArrayList<>(l);
        if(!left.removeIf(o->o instanceof String s&&form(s).equals(form(entry))))return;
        if(left.isEmpty())root.remove(KEPT);else root.put(KEPT,left);
        writeRoot(root);
    }

    private void writeRoot(Map<String,Object> root) throws IOException {
        String json=SimpleJson.write(root)+"\n";
        Files.createDirectories(file.getParent());
        Path temp=file.resolveSibling(file.getFileName()+".tmp");
        try{
            Files.writeString(temp,json,StandardCharsets.UTF_8);
            Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        }finally{
            Files.deleteIfExists(temp);
        }
    }

    /** The state of each folder, within the time limit overall whatever the disks do. Call off the event thread. */
    static Map<String,FolderState> check(Collection<String> folders){return check(folders,CHECK_TIMEOUT_MILLIS,FolderListConfig::probe);}
    static Map<String,FolderState> check(Collection<String> folders,long timeoutMillis,Function<String,FolderState> probe){
        Map<String,CompletableFuture<FolderState>> checks=new LinkedHashMap<>();
        for(String folder:folders)checks.put(folder,RUNNING.computeIfAbsent(folder,f->start(f,probe)));
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        Map<String,FolderState> states=new LinkedHashMap<>();
        for(var check:checks.entrySet()){
            FolderState state;
            try{state=check.getValue().get(Math.max(0,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);}
            catch(InterruptedException ex){Thread.currentThread().interrupt();state=FolderState.MISSING;}
            catch(TimeoutException|ExecutionException ex){state=FolderState.MISSING;}
            states.put(check.getKey(),state);
        }
        return states;
    }
    /** A thread of its own, as a call to a dead network path can block for a long time. */
    private static CompletableFuture<FolderState> start(String folder,Function<String,FolderState> probe){
        CompletableFuture<FolderState> result=new CompletableFuture<>();
        Thread worker=new Thread(()->{
            try{result.complete(probe.apply(folder));}
            catch(Throwable t){result.complete(FolderState.MISSING);}
            finally{RUNNING.remove(folder,result);}
        },"Patchbay folder check");
        worker.setDaemon(true);
        worker.start();
        return result;
    }
    private static FolderState probe(String folder){
        Path path;
        try{path=Path.of(folder);}catch(InvalidPathException ex){return FolderState.MISSING;}
        if(!Files.isDirectory(path))return FolderState.MISSING;
        try(DirectoryStream<Path> listing=Files.newDirectoryStream(path)){return FolderState.OK;}
        catch(AccessDeniedException ex){return FolderState.UNREADABLE;}
        catch(IOException|RuntimeException ex){return Files.isDirectory(path)?FolderState.UNREADABLE:FolderState.MISSING;}
    }

    private Map<String,Object> readRoot() throws IOException {
        if(shipped!=null)ModData.seedFile(shipped,file);  // the tool may run before the mod was ever prepared
        if(!Files.exists(file))return new LinkedHashMap<>();
        try{return SimpleJson.object(SimpleJson.parse(Files.readString(file,StandardCharsets.UTF_8)));}
        catch(RuntimeException ex){throw new IOException(file.getFileName()+" can't be read: "+ex.getMessage(),ex);}
    }
}
