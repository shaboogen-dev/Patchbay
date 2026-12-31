package patchbay.loader;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Patchbay's command line ({@code patchbay-cli.cmd} / {@code patchbay-cli.sh} in the install folder), for
 * tools such as front ends that drive Patchbay. It mirrors the window and runs the window's own code
 * ({@link ModsState}, {@link BmlService}, {@link MapPackImporter}, {@link DeviceFoldersTool}), so
 * the two can't disagree. It acts on the install it is in.
 *
 * <p>Plain text by default; with {@code --json}, stdout holds one JSON object only, as UTF-8, with
 * {@code "format": 1}. Fields may be added within a format; none are removed or renamed without a new
 * format number. An error is one line on stderr and, with {@code --json}, {@code {"format": 1,
 * "error": {"code", "message"}}} on stdout. Exit codes: 0 done; 1 refused; 2 usage; 3 Bitwig not
 * found or not supported by the installed maps; 4 Bitwig is running; 5 busy (the window or another
 * command is preparing).
 */
public final class PatchbayCli {
    static final int FORMAT=1;
    static final int OK=0,REFUSED=1,USAGE=2,BITWIG=3,RUNNING=4,BUSY=5;

    static final String HELP="""
        Usage: patchbay-cli <command> [options]

          version                      Patchbay's version and the command line's format number
          status                       The chosen Bitwig, its map, a running session, the window
          mods list                    Every installed mod
          mods tick <id>...            Tick mods (and the mods they need), as the tick boxes do
          mods untick <id>...          Untick mods
          mods disable <id>...         Disable Mod: hidden from the list, never loaded
          mods enable <id>...          Enable Mod (it comes back ticked when it can load)
          devices folders list         The Device Folders list
          devices folders add <folder>...
          devices folders remove <folder>...
          maps list                    Installed map packs, and the one the chosen Bitwig uses
          maps import <zip>            Import Map
          prepare --check              Prepare the ticked mods without starting Bitwig: would Load work?
          launch [--debug]             Load: prepare, start Bitwig, return once it runs

        Options for every command:
          --json                       One JSON object on stdout (UTF-8), nothing else
          --bitwig <path>              Use this Bitwig (executable, or a macOS .app) instead of the chosen one;
                                       the saved choice doesn't change
          --help                       This text

        Exit codes: 0 done, 1 refused, 2 usage, 3 Bitwig not found or not supported,
        4 Bitwig is running, 5 busy (preparing in the window or another command).
        """;

    /** A command that couldn't be done: its exit code, a stable code word and a message for people.
     *  {@code extra}: further fields for the JSON object beside {@code error}. */
    static final class Failure extends Exception {
        final int exit;final String code;final Map<String,Object> extra;
        Failure(int exit,String code,String message){this(exit,code,message,Map.of());}
        Failure(int exit,String code,String message,Map<String,Object> extra){super(message);this.exit=exit;this.code=code;this.extra=extra;}
    }
    /** What a command says: the JSON fields, and the lines of the plain-text version. */
    private record Output(Map<String,Object> json,List<String> text){}

    private final PrintStream out,err;
    private boolean json;
    private Path bitwig;
    private BmlService service;

    private PatchbayCli(PrintStream out,PrintStream err){this.out=out;this.err=err;}

    public static void main(String[] args){
        // Every line any code prints goes to stderr: stdout is the command's own output only.
        // JSON is UTF-8 everywhere; text is in the console's encoding, so a Windows console shows it right.
        Charset text=textCharset();
        PrintStream out=new PrintStream(new FileOutputStream(FileDescriptor.out),true,Arrays.asList(args).contains("--json")?StandardCharsets.UTF_8:text);
        PrintStream err=new PrintStream(new FileOutputStream(FileDescriptor.err),true,text);
        System.setOut(err);System.setErr(err);
        System.setProperty("java.awt.headless","true");
        // An update that stopped halfway is finished or undone first (the window says so too, when it next opens).
        try{PatchbayUpdate u=new PatchbayUpdate(BmlPaths.fromRuntime().root);u.holdInstall();PatchbayUpdate.Outcome o=u.recover();if(o!=null)err.println("Patchbay: "+o.message());}
        catch(java.io.IOException|RuntimeException ex){err.println("Patchbay: an update was interrupted and couldn't be sorted out: "+ex.getMessage());}
        int exit=new PatchbayCli(out,err).run(args);
        out.flush();err.flush();
        System.exit(exit);
    }

    /**
     * The encoding of plain text and stderr: {@code patchbay.text.encoding} when the entry script sets
     * it (patchbay-cli.sh: UTF-8); else on Windows the console's code page, which patchbay-cli.cmd passes as
     * {@code patchbay.console.codepage} because it holds even when PowerShell captures or pipes the
     * output (Java's own {@code stdout.encoding} is the ANSI code page then); else UTF-8 on macOS and
     * Linux, and Java's {@code stdout.encoding} on Windows.
     */
    static Charset textCharset(){
        Charset named=charset(System.getProperty("patchbay.text.encoding"));
        if(named!=null)return named;
        String cp=System.getProperty("patchbay.console.codepage","").strip();
        if(cp.matches("\\d{1,5}")){
            int n=Integer.parseInt(cp);
            if(n==65001)return StandardCharsets.UTF_8;
            for(String name:List.of("cp"+n,"IBM"+n,"x-IBM"+n,"windows-"+n,"x-windows-"+n,"MS"+n)){
                Charset c=charset(name);
                if(c!=null)return c;
            }
        }
        if(!System.getProperty("os.name","").toLowerCase(Locale.ROOT).startsWith("windows"))return StandardCharsets.UTF_8;
        Charset std=charset(System.getProperty("stdout.encoding"));
        return std!=null?std:Charset.defaultCharset();
    }
    private static Charset charset(String name){
        if(name==null||name.isBlank())return null;
        try{return Charset.forName(name.strip());}catch(RuntimeException unknown){return null;}
    }

    int run(String[] args){
        List<String> words=new ArrayList<>();
        Set<String> flags=new HashSet<>();
        boolean help=false;
        // Known before anything can fail: a usage error is JSON too.
        json=Arrays.asList(args).contains("--json");
        try{
            for(int i=0;i<args.length;i++){
                String a=args[i];
                switch(a){
                    case "--json"->json=true;
                    case "--help","-h","/?"->help=true;
                    case "--bitwig"->{
                        if(i+1>=args.length)throw new Failure(USAGE,"USAGE","--bitwig needs a path.");
                        bitwig=Path.of(args[++i]);
                    }
                    case "--check","--debug"->flags.add(a);
                    default->{
                        if(a.startsWith("--bitwig="))bitwig=Path.of(a.substring("--bitwig=".length()));
                        else if(a.startsWith("--"))throw new Failure(USAGE,"USAGE","Unknown option: "+a+". See --help.");
                        else words.add(a);
                    }
                }
            }
            if(help||words.isEmpty()){
                if(!help)throw new Failure(USAGE,"USAGE","No command given. See --help.");
                if(json)print(new Output(map("help",HELP.strip()),List.of()));else out.print(HELP);
                return OK;
            }
            print(dispatch(words,flags));
            return OK;
        }catch(Failure f){
            return fail(f);
        }catch(InvalidPathException ex){
            return fail(new Failure(USAGE,"USAGE","Not a path: "+ex.getInput()));
        }catch(Exception ex){
            return fail(new Failure(REFUSED,"FAILED",String.valueOf(ex.getMessage()==null?ex:ex.getMessage())));
        }
    }

    private Output dispatch(List<String> w,Set<String> flags) throws Exception {
        String cmd=String.join(" ",w.subList(0,Math.min(w.size(),w.get(0).equals("devices")?3:2)));
        List<String> rest=w.subList(Math.min(w.size(),w.get(0).equals("devices")?3:w.get(0).equals("mods")||w.get(0).equals("maps")?2:1),w.size());
        Set<String> allowed=switch(w.get(0)){case "prepare"->Set.of("--check");case "launch"->Set.of("--debug");default->Set.of();};
        for(String f:flags)if(!allowed.contains(f))throw new Failure(USAGE,"USAGE",f+" isn't an option of "+w.get(0)+". See --help.");
        switch(w.get(0)){
            case "version"->{noArgs(rest,"version");return version();}
            case "status"->{noArgs(rest,"status");return status();}
            case "prepare"->{
                noArgs(rest,"prepare");
                if(!flags.contains("--check"))throw new Failure(USAGE,"USAGE","prepare takes --check: prepare --check.");
                return prepareCheck();
            }
            case "launch"->{noArgs(rest,"launch");return launch(flags.contains("--debug"));}
            default->{}
        }
        switch(cmd){
            case "mods list"->{noArgs(rest,"mods list");return modsList();}
            case "mods tick"->{return tick(ids(rest,cmd),true);}
            case "mods untick"->{return tick(ids(rest,cmd),false);}
            case "mods disable"->{return disable(ids(rest,cmd),true);}
            case "mods enable"->{return disable(ids(rest,cmd),false);}
            case "maps list"->{noArgs(rest,"maps list");return mapsList();}
            case "maps import"->{
                if(rest.size()!=1)throw new Failure(USAGE,"USAGE","maps import takes one map ZIP.");
                return mapsImport(Path.of(rest.get(0)));
            }
            case "devices folders list"->{noArgs(rest,"devices folders list");return foldersList();}
            case "devices folders add"->{return foldersAdd(ids(rest,cmd));}
            case "devices folders remove"->{return foldersRemove(ids(rest,cmd));}
            default->throw new Failure(USAGE,"USAGE","Unknown command: "+String.join(" ",w)+". See --help.");
        }
    }
    private static void noArgs(List<String> rest,String cmd) throws Failure {
        if(!rest.isEmpty())throw new Failure(USAGE,"USAGE",cmd+" takes no arguments: "+String.join(" ",rest)+".");
    }
    private static List<String> ids(List<String> rest,String cmd) throws Failure {
        if(rest.isEmpty())throw new Failure(USAGE,"USAGE",cmd+" needs at least one "+(cmd.startsWith("devices")?"folder":"mod ID")+".");
        return new ArrayList<>(new LinkedHashSet<>(rest));
    }

    // =====================================================================================
    // The install, as the window reads it
    // =====================================================================================
    private BmlService service() throws IOException {
        if(service==null){
            service=new BmlService(BmlPaths.fromRuntime());
            if(bitwig!=null)service.config().overrideBitwigExecutable(bitwig);
        }
        return service;
    }
    /** The mods, maps, ticks and issues as the window has them after it reads the install. */
    private ModsState state() throws IOException {
        BmlService s=service();
        ModsState st=new ModsState(s);
        back=st.apply(ModsState.read(s));
        st.toolProblems=ModsState.toolProblems(s.paths().mods);
        st.recompute();
        return st;
    }
    /** Disabled prerequisites a ticked mod needs, enabled again by the last read (saved by a command that saves). */
    private List<String> back=List.of();
    /** Saves what the window saves after reading and after a change: the disabled list when it changed, and the ticks. */
    private void save(ModsState st,boolean disabledChanged) throws IOException {
        if(disabledChanged||!back.isEmpty())st.saveDisabled();
        st.saveTicks();
    }

    // =====================================================================================
    // version, status
    // =====================================================================================
    private Output version(){
        String platform=UnsupportedBitwig.platform();
        return new Output(map("version",BmlService.VERSION,"platform",platform),
            List.of(AppText.NAME+" "+BmlService.VERSION+" ("+platform+", command line format "+FORMAT+")"));
    }

    private Output status() throws Exception {
        BmlService s=service();
        MapPacks.Data maps=MapPacks.read(s);
        Path exe=s.config().bitwigExecutable();
        boolean found=exe!=null&&Files.isRegularFile(exe);
        MapPacks.Pack inUse=maps.inUse();
        String version=inUse!=null?inUse.bitwig():maps.installedVersion();
        if(found&&version==null){
            Path jar=BmlConfig.jarFolder(exe).resolve("bitwig.jar");
            try{version=BitwigVersion.of(jar);}catch(RuntimeException ignored){}
        }
        Map<String,Object> bw=map("path",exe==null?null:exe.toString(),"found",found,"version",found?version:null,"supported",found&&inUse!=null);
        Map<String,Object> map=inUse==null?null:map("id",inUse.id(),"version",inUse.version());
        Optional<SessionInfo> session=s.reconcileCurrentSession().filter(SessionInfo::processAlive);
        Map<String,Object> sj=session.map(x->map("id",x.id,"pid",x.pid,"mods",csv(x.modIds),"debug",x.traceEnabled)).orElse(null);
        boolean window=InstallLocks.held(s.paths().stateDir,InstallLocks.WINDOW);
        boolean preparing=InstallLocks.held(s.paths().stateDir,InstallLocks.PREPARE);
        Map<String,Object> j=map("root",s.paths().root.toString(),"bitwig",bw,"map",map,"session",sj,
            "window",map("open",window),"preparing",preparing);
        List<String> t=new ArrayList<>();
        t.add(AppText.NAME+" "+BmlService.VERSION+" · "+s.paths().root);
        t.add("Bitwig: "+(exe==null?"not chosen":exe+(found?"":" (not found)"))+(found&&version!=null?" · "+version:""));
        t.add("Map: "+(inUse!=null?inUse.id()+" "+inUse.version():found?"none installed for this Bitwig":"-"));
        t.add("Session: "+session.map(x->"running, PID "+x.pid+(x.traceEnabled?", Debug Mode":"")+" ("+x.id+")").orElse("none running"));
        t.add("Window: "+(window?"open":"closed")+(preparing?" · preparing":""));
        return new Output(j,t);
    }

    // =====================================================================================
    // mods
    // =====================================================================================
    private Output modsList() throws Exception {
        ModsState st=state();
        Set<String> favourites=service().config().favouriteMods();
        List<PackageInventory.Entry> rows=sorted(st.snapshot.entries());
        List<Object> mods=new ArrayList<>();List<String> t=new ArrayList<>();
        for(PackageInventory.Entry e:rows){
            mods.add(modJson(st,e,favourites));
            String note=st.isDisabled(e)?"disabled":st.note(e);
            t.add((st.ticked(e)?"[x] ":"[ ] ")+(e.id==null?"("+e.directory.getFileName()+")":e.id)+"  "+e.version+"  "+e.name+(note==null?"":"  · "+note));
        }
        List<Object> general=new ArrayList<>();
        Set<Path> modFolders=new HashSet<>();for(PackageInventory.Entry e:rows)modFolders.add(e.directory);
        for(PackageInventory.Issue i:st.allIssues)if(!modFolders.contains(i.packagePath()))general.add(issueJson(i));
        long ticked=st.modEntries().stream().filter(st::ticked).count();
        t.add(rows.size()+" installed · "+ticked+" ticked"+(st.blockers.isEmpty()?" · Load would go ahead":" · "+st.blockers.size()+(st.blockers.size()==1?" error blocks":" errors block")+" Load"));
        return new Output(map("mods",mods,"issues",general,"load_blocked",!st.blockers.isEmpty()),t);
    }
    /** The window's order: by area (ignoring case), then name. */
    private static List<PackageInventory.Entry> sorted(List<PackageInventory.Entry> entries){
        List<PackageInventory.Entry> rows=new ArrayList<>(entries);
        rows.sort(Comparator.comparing((PackageInventory.Entry e)->e.area().toLowerCase(Locale.ROOT)).thenComparing(e->e.shortName(),TextOrder::compareHumanText).thenComparing(e->e.directory.toString()));
        return rows;
    }
    private Map<String,Object> modJson(ModsState st,PackageInventory.Entry e,Set<String> favourites){
        List<Object> requires=new ArrayList<>();
        for(var r:e.requires.entrySet())requires.add(map("id",r.getKey(),"min_version",r.getValue().isEmpty()?null:r.getValue()));
        List<Object> issues=new ArrayList<>();
        for(PackageInventory.Issue i:st.allIssues)if(i.packagePath().equals(e.directory))issues.add(issueJson(i));
        // Disabled mods' issues aren't shown, as on Errors; their own package issues are still theirs.
        if(st.isDisabled(e))for(PackageInventory.Issue i:e.issues)issues.add(issueJson(i));
        return map("id",e.id,"name",e.name,"version",e.version,"author",e.author,"area",e.area(),"description",e.description,
            "folder",e.directory.toString(),"ticked",st.ticked(e),"disabled",st.isDisabled(e),"favourite",e.id!=null&&favourites.contains(e.id),
            "available",e.unavailable==null,"unavailable_reason",e.unavailable,"loadable",e.loadable(),
            "requires",requires,"note",st.isDisabled(e)?null:st.note(e),"issues",issues);
    }
    private static Map<String,Object> issueJson(PackageInventory.Issue i){
        return map("code",i.code(),"severity",i.severity().name().toLowerCase(Locale.ROOT),"message",i.message(),"remedy",i.remedy());
    }
    private static Map<String,Object> changedJson(ModsState st,PackageInventory.Entry e){
        return map("id",e.id,"name",e.name,"ticked",st.ticked(e),"disabled",st.isDisabled(e));
    }
    /** The installed mod with each ID, all found or none changed (MOD_NOT_FOUND). */
    private static List<PackageInventory.Entry> find(ModsState st,List<String> ids) throws Failure {
        List<PackageInventory.Entry> out=new ArrayList<>();List<String> missing=new ArrayList<>();
        for(String id:ids){PackageInventory.Entry e=st.snapshot.find(id);if(e==null)missing.add(id);else out.add(e);}
        if(!missing.isEmpty())throw new Failure(REFUSED,"MOD_NOT_FOUND",(missing.size()==1?"No installed mod has the ID ":"No installed mods have the IDs ")+String.join(", ",missing)+". Nothing changed.");
        return out;
    }
    private static Map<String,boolean[]> before(ModsState st){
        Map<String,boolean[]> m=new HashMap<>();
        for(PackageInventory.Entry e:st.snapshot.entries())if(e.id!=null)m.put(e.id,new boolean[]{st.ticked(e),st.isDisabled(e)});
        return m;
    }
    private static List<PackageInventory.Entry> changed(ModsState st,Map<String,boolean[]> before){
        List<PackageInventory.Entry> out=new ArrayList<>();
        for(PackageInventory.Entry e:sorted(st.snapshot.entries())){
            boolean[] b=before.get(e.id);
            if(b!=null&&(b[0]!=st.ticked(e)||b[1]!=st.isDisabled(e)))out.add(e);
        }
        return out;
    }

    /** mods tick / untick: as the tick boxes, one after another. A refusal changes nothing. */
    private Output tick(List<String> ids,boolean on) throws Exception {
        ModsState st=state();
        List<PackageInventory.Entry> entries=find(st,ids);
        Map<String,boolean[]> before=before(st);
        boolean disabledChanged=false;
        List<String> t=new ArrayList<>();
        for(PackageInventory.Entry e:entries){
            ModsState.Tick r=st.tick(e,on);
            if(r.refused()!=null){
                String code=st.isDisabled(e)?"MOD_DISABLED":e.unavailable!=null?"MOD_NOT_AVAILABLE":"MOD_CANT_LOAD";
                throw new Failure(REFUSED,code,r.refused()+" Nothing changed.",map("mod",e.id));
            }
            disabledChanged|=r.enabledAgain();
            if(!r.also().isEmpty())t.add("Also ticked "+String.join(", ",r.also())+": "+e.name+" needs "+(r.also().size()==1?"it":"them")+".");
        }
        save(st,disabledChanged);
        st.recompute();
        List<Object> needed=new ArrayList<>();
        if(!on)for(PackageInventory.Entry e:entries){
            List<String> needing=st.needing(e);
            if(needing.isEmpty())continue;
            List<String> needingIds=st.modEntries().stream().filter(x->st.prerequisiteGaps.getOrDefault(x.id,List.of()).contains(e.id)).map(x->x.id).toList();
            needed.add(map("id",e.id,"needed_by",needingIds));
            t.add(String.join(", ",needing)+(needing.size()==1?" needs ":" need ")+e.name+": Load is blocked until you tick it again or untick "+(needing.size()==1?"that mod.":"them."));
        }
        return changedOutput(st,before,t,needed);
    }
    private Output changedOutput(ModsState st,Map<String,boolean[]> before,List<String> notes,List<Object> needed){
        List<Object> changed=new ArrayList<>();List<String> t=new ArrayList<>();
        for(PackageInventory.Entry e:changed(st,before)){
            changed.add(changedJson(st,e));
            t.add((st.isDisabled(e)?"disabled ":st.ticked(e)?"ticked   ":"unticked ")+e.id+"  "+e.name);
        }
        if(changed.isEmpty())t.add("Nothing changed.");
        if(!back.isEmpty())t.add("Enabled "+String.join(", ",back)+" again: a ticked mod needs "+(back.size()==1?"it.":"them."));
        t.addAll(notes);
        Map<String,Object> j=map("changed",changed,"load_blocked",!st.blockers.isEmpty());
        if(!needed.isEmpty())j.put("needed",needed);
        return new Output(j,t);
    }

    /** mods disable / enable: as Disable Mod and Enable Mod. A refusal changes nothing; a mod already so is left as it is. */
    private Output disable(List<String> ids,boolean off) throws Exception {
        ModsState st=state();
        List<PackageInventory.Entry> entries=find(st,ids);
        Map<String,boolean[]> before=before(st);
        List<String> notes=new ArrayList<>();
        for(PackageInventory.Entry e:entries){
            if(st.isDisabled(e)==off)continue;
            if(off){
                String refused=st.disable(e);
                if(refused!=null)throw new Failure(REFUSED,"MOD_NEEDED",refused+" Nothing changed.",map("mod",e.id));
                // What another mod in this command needs is checked against the ticks as they now are.
                st.recompute();
            }else{
                // As Enable Mod: enabled and ticked (with what it needs) when it can load.
                ModsState.Tick r=st.enable(e);
                if(r.refused()!=null)notes.add(r.refused());
                else if(!r.also().isEmpty())notes.add("Also ticked "+String.join(", ",r.also())+": "+e.name+" needs "+(r.also().size()==1?"it":"them")+".");
            }
        }
        save(st,true);
        st.recompute();
        return changedOutput(st,before,notes,List.of());
    }

    // =====================================================================================
    // devices folders
    // =====================================================================================
    private FolderListConfig folders() throws Exception {
        FolderListConfig config=DeviceFoldersTool.config(service().paths().mods);
        if(config==null)throw new Failure(REFUSED,"DEVICE_FOLDERS_UNAVAILABLE",new DeviceFoldersTool().unavailable(service().paths().mods));
        return config;
    }
    private Output foldersOutput(FolderListConfig config,List<String> notes) throws Exception {
        List<String> listed;
        try{listed=config.read();}catch(IOException ex){throw new Failure(REFUSED,"DEVICE_FOLDERS_UNREADABLE","The folder list can't be read: "+ex.getMessage());}
        Map<String,FolderListConfig.FolderState> states=config.checkListed(new LinkedHashSet<>(listed));
        List<Object> folders=new ArrayList<>();List<String> t=new ArrayList<>(notes);
        for(String f:listed){
            FolderListConfig.FolderState s=states.getOrDefault(f,FolderListConfig.FolderState.OK);
            String full=config.absolute(f);
            folders.add(map("path",full==null?f:full,"saved",f,"state",s.name().toLowerCase(Locale.ROOT)));
            t.add((full==null?f:full)+(full==null||full.equals(f)?"":"  · saved as "+f)
                +(s==FolderListConfig.FolderState.OK?"":s==FolderListConfig.FolderState.MISSING?"  · not found":"  · can't be read"));
        }
        if(listed.isEmpty())t.add("No folders yet.");
        return new Output(map("mod",config.modId,"folders",folders),t);
    }
    private Output foldersList() throws Exception {return foldersOutput(folders(),List.of());}
    private Output foldersAdd(List<String> paths) throws Exception {
        FolderListConfig config=folders();
        List<Path> add=new ArrayList<>();
        for(String p:paths){
            Path f=Path.of(p).toAbsolutePath().normalize();
            if(!Files.isDirectory(f))throw new Failure(REFUSED,"FOLDER_NOT_FOUND","Not a folder: "+f+". Nothing changed.");
            add.add(f);
        }
        List<String> notes=new ArrayList<>();
        for(Path f:add){
            String entry;
            try{entry=DeviceFoldersTool.add(config,f);}catch(NoSuchFileException gone){throw new Failure(REFUSED,"FOLDER_NOT_FOUND","Not a folder: "+f+".");}
            notes.add(entry==null?f+" is already listed.":"Added "+entry+"; used from the next Load.");
        }
        return foldersOutput(config,notes);
    }
    private Output foldersRemove(List<String> paths) throws Exception {
        FolderListConfig config=folders();
        List<String> listed=config.read();
        for(String p:paths){
            boolean there=DeviceFoldersTool.listed(config,listed,p)!=null;
            if(!there)throw new Failure(REFUSED,"FOLDER_NOT_LISTED",p+" isn't in the device folders. Nothing changed.");
        }
        List<String> notes=new ArrayList<>();
        for(String p:paths){String removed=DeviceFoldersTool.remove(config,p);if(removed!=null)notes.add("Removed "+removed+"; used from the next Load.");}
        return foldersOutput(config,notes);
    }

    // =====================================================================================
    // maps
    // =====================================================================================
    private Output mapsList() throws Exception {
        MapPacks.Data d=MapPacks.read(service());
        MapPacks.Pack inUse=d.inUse();
        List<Object> maps=new ArrayList<>();List<String> t=new ArrayList<>();
        for(MapPacks.Pack p:d.packs()){
            maps.add(map("id",p.id(),"version",p.version(),"bitwig",p.problem()==null?p.bitwig():null,"platform",p.problem()==null?p.platform():null,
                "loads",p.problem()==null?p.loads():null,"in_use",p==inUse,"problem",p.problem()));
            t.add((p==inUse?"* ":"  ")+p.id()+"  "+p.version()+(p.problem()!=null?"  · can't be used: "+p.problem():""));
        }
        if(d.packs().isEmpty())t.add("No map packs installed.");
        return new Output(map("maps",maps),t);
    }
    private Output mapsImport(Path zip) throws Exception {
        MapPackImporter.Result r;
        try{r=MapPackImporter.importMap(zip.toAbsolutePath().normalize(),service().paths().root);}
        catch(Exception ex){throw new Failure(REFUSED,"MAP_INVALID","The map couldn't be imported: "+ex.getMessage());}
        return new Output(map("id",r.id(),"version",r.version(),"replaced",r.replaced(),"unchanged",r.unchanged()),
            List.of(r.message()+(r.unchanged()?".":"; used from the next Load.")));
    }

    // =====================================================================================
    // prepare --check, launch
    // =====================================================================================
    /** What Load checks before it prepares: Bitwig and its map (exit 3), then every error that blocks Load (exit 1). */
    private ModsState loadChecks() throws Exception {
        ModsState st=state();
        List<PackageInventory.Issue> bitwigIssues=st.bitwigIssues();
        if(!bitwigIssues.isEmpty()){
            PackageInventory.Issue i=bitwigIssues.get(0);
            throw new Failure(BITWIG,i.code(),i.message()+" "+i.remedy(),map("ok",false,"errors",issues(st.blockers)));
        }
        if(!st.blockers.isEmpty()){
            PackageInventory.Issue first=st.blockers.get(0);
            throw new Failure(REFUSED,first.code(),"Load refused: "+first.message()+" "+first.remedy()
                +(st.blockers.size()>1?" ("+st.blockers.size()+" errors; open "+AppText.NAME+"'s Errors page.)":""),map("ok",false,"errors",issues(st.blockers)));
        }
        return st;
    }
    private static List<Object> issues(List<PackageInventory.Issue> list){
        List<Object> out=new ArrayList<>();for(PackageInventory.Issue i:list)out.add(issueJson(i));return out;
    }
    private static List<Object> warnings(ModsState st){
        List<Object> out=new ArrayList<>();
        for(PackageInventory.Issue i:st.allIssues)if(i.severity()==PackageInventory.Severity.WARNING)out.add(issueJson(i));
        return out;
    }
    /** A failure from preparing or starting, with its exit code: busy, Bitwig running, or the preparer's refusal. */
    private static Failure preparing(Exception ex,String otherwise){
        String message=String.valueOf(ex.getMessage());
        if(ex instanceof BmlService.Busy)return new Failure(BUSY,"BUSY",message);
        if(ex instanceof BmlService.BitwigRunning)return new Failure(RUNNING,"BITWIG_RUNNING",message);
        if(ex instanceof BmlService.BitwigRefused)return new Failure(RUNNING,"BITWIG_REFUSED",message);
        return new Failure(REFUSED,otherwise,message,map("ok",false));
    }

    private Output prepareCheck() throws Exception {
        ModsState st=loadChecks();
        BmlService.Prepared p;
        try{p=service().prepareOnly(st.loadSelection(),line->{});}catch(Failure f){throw f;}catch(Exception ex){throw preparing(ex,"PREPARE_FAILED");}
        List<String> t=new ArrayList<>();
        t.add("Load would work: "+p.modIds().size()+(p.modIds().size()==1?" mod":" mods")+" prepared"+(p.modIds().isEmpty()?".":": "+String.join(", ",p.modIds())));
        List<Object> warnings=warnings(st);
        if(!warnings.isEmpty())t.add(warnings.size()+(warnings.size()==1?" warning":" warnings")+"; see mods list.");
        return new Output(map("ok",true,"mods",p.modIds(),"errors",List.of(),"warnings",warnings),t);
    }

    private Output launch(boolean debug) throws Exception {
        BmlService s=service();
        if(!s.platform().launchSupported())throw new Failure(REFUSED,"LAUNCH_UNSUPPORTED","Load isn't supported on "+s.platform().name()+".");
        ModsState st=loadChecks();
        SessionInfo session;
        try{session=s.launch(st.loadSelection(),debug,line->{});}catch(Exception ex){throw preparing(ex,"LAUNCH_FAILED");}
        Map<String,Object> sj=map("id",session.id,"pid",session.pid,"mods",csv(session.modIds),"debug",session.traceEnabled);
        return new Output(map("session",sj),List.of("Bitwig is running"+(session.traceEnabled?" in Debug Mode":"")+": PID "+session.pid+", session "+session.id+"."));
    }

    // =====================================================================================
    // Output
    // =====================================================================================
    private void print(Output o){
        if(json){
            Map<String,Object> j=new LinkedHashMap<>();
            j.put("format",FORMAT);j.putAll(o.json());
            out.print(SimpleJson.write(j));out.print('\n');
        }else for(String line:o.text())out.println(line);
    }
    private int fail(Failure f){
        err.println(AppText.NAME+": "+f.getMessage());
        if(json){
            Map<String,Object> j=new LinkedHashMap<>();
            j.put("format",FORMAT);j.putAll(f.extra);
            j.put("error",map("code",f.code,"message",f.getMessage()));
            out.print(SimpleJson.write(j));out.print('\n');
        }
        return f.exit;
    }
    private static List<String> csv(String s){
        if(s==null||s.isBlank())return List.of();
        List<String> out=new ArrayList<>();for(String p:s.split(","))if(!p.isBlank())out.add(p.strip());return out;
    }
    /** An ordered map of key, value pairs (values may be null). */
    private static Map<String,Object> map(Object... kv){
        Map<String,Object> m=new LinkedHashMap<>();
        for(int i=0;i<kv.length;i+=2)m.put((String)kv[i],kv[i+1]);
        return m;
    }
}
