package patchbay.loader;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * What the Patchbay window and the command line know about the installed mods, and what they do to
 * them: the ticks, Disable Mod and Enable Mod, the issues and what blocks Load. One copy of the rules,
 * so the window and the command line can't disagree. No Swing: the window shows it, the command line
 * prints it.
 *
 * <p>{@link #read} reads the mods folder and the maps (it hashes bitwig.jar, so the
 * window runs it off the event thread); {@link #apply} takes a read in; {@link #recompute} works out
 * every issue from what was read and what is ticked. A change is saved by its caller, with
 * {@link #saveTicks} and {@link #saveDisabled}.
 */
final class ModsState {
    /** One read of the mods folder and the maps, with the saved ticks. */
    record Read(PackageInventory.Snapshot snapshot,MapPacks.Data maps,Map<String,Boolean> ticks,Set<String> fresh){}

    private final BmlService service;

    // ---- what was read ----
    PackageInventory.Snapshot snapshot=new PackageInventory.Snapshot(List.of(),List.of());
    MapPacks.Data maps=new MapPacks.Data(List.of(),null,null);
    final LinkedHashMap<String,Boolean> requested=new LinkedHashMap<>();
    /** Mods set aside with Disable Mod ({@link DisabledMods}); kept in patchbay.properties. */
    final Set<String> disabled=new TreeSet<>();
    /** What the tools ({@link BmlTools}) found wrong, ticked or not. */
    List<BmlTools.Problem> toolProblems=List.of();
    /** Issues found when the window started (session folders that can't be read). */
    final List<PackageInventory.Issue> startupIssues=new ArrayList<>();
    /** Problems reading the window's look (a skin, or the Bitwig theme it matches): warnings, set by the window. */
    final List<PackageInventory.Issue> lookIssues=new ArrayList<>();

    // ---- worked out by recompute ----
    Map<String,List<String>> prerequisiteGaps=Map.of();
    /** Mods that can't be disabled now: ID -> the ticked mods that need it. */
    Map<String,List<String>> neededBy=Map.of();
    Set<String> modsWithToolErrors=Set.of();
    /** Ticked mods registering a name another ticked mod registers with the same framework: mod ID -> its row note. */
    Map<String,String> keyClashes=Map.of();
    /** Ticked mods calling a framework member the installed framework doesn't have ({@link FrameworkCalls}): ID -> row note. */
    Map<String,String> missingCalls=Map.of();
    /** Every issue, blocking first; and the ones that block Load. */
    List<PackageInventory.Issue> allIssues=List.of(),blockers=List.of();

    ModsState(BmlService service){
        this.service=service;
        reloadDisabled();
    }

    /** The disabled list as saved (another Patchbay, or the command line, may have changed it). */
    void reloadDisabled(){disabled.clear();disabled.addAll(service.config().disabledMods());}

    /** Reads mods and maps. Slow (it hashes bitwig.jar): the window calls it off the event thread. */
    static Read read(BmlService service) throws IOException {
        PackageInventory.Snapshot s=PackageInventory.inspect(service.paths().mods);
        MapPacks.Data m=MapPacks.read(service);
        MapPacks.Pack inUse=m.inUse();
        if(inUse!=null){PackageInventory.markUnavailable(s,inUse);s=PackageInventory.refuseLicensingCode(s,inUse);}
        List<ModInfo> infos=new ArrayList<>();Set<String> cantLoad=new HashSet<>();
        for(PackageInventory.Entry e:s.entries())if(e.id!=null){infos.add(e.modInfo());if(!e.loadable())cantLoad.add(e.id);}
        Set<String> fresh=new TreeSet<>();
        Set<String> saved=service.savedTicks();
        for(ModInfo i:infos)if(!saved.contains(i.id()))fresh.add(i.id());
        return new Read(s,m,service.loadEnabled(infos,cantLoad),fresh);
    }

    /** What every tool finds wrong now. Returns within seconds whatever the disks do. */
    static List<BmlTools.Problem> toolProblems(Path mods){
        List<BmlTools.Problem> problems=new ArrayList<>();
        for(BmlTools.Tool tool:BmlTools.ALL){try{problems.addAll(tool.problems(mods));}catch(RuntimeException ignored){}}
        return problems;
    }

    /** Takes in a read. Returns the names of disabled prerequisites a ticked mod needs, which are
     *  enabled again; the caller saves the disabled list when there are any, and the ticks. */
    List<String> apply(Read r){
        snapshot=r.snapshot();maps=r.maps();
        requested.clear();requested.putAll(r.ticks());
        // A disabled mod is never loaded: its saved tick is cleared, so enabling it again finds it unticked.
        for(String id:disabled)if(requested.containsKey(id))requested.put(id,false);
        // A newly found mod that can load starts ticked, with what it needs, as Enable Mod does.
        List<String> back=new ArrayList<>(),also=new ArrayList<>();
        for(String id:r.fresh()){
            PackageInventory.Entry e=snapshot.find(id);
            if(e!=null&&ticked(e))tickPrerequisites(e,also);
        }
        for(String n:also)if(n.endsWith(" (enabled again)"))back.add(n.substring(0,n.length()-" (enabled again)".length()));
        // A ticked mod's prerequisite can't stay disabled (the list was edited by hand): it is enabled again.
        for(String id:DisabledMods.neededBy(snapshot.entries(),this::ticked).keySet())
            if(disabled.remove(id)){PackageInventory.Entry p=snapshot.find(id);back.add(p==null?id:p.name);}
        return back;
    }

    void saveTicks() throws IOException {service.saveEnabled(requested);}
    void saveDisabled() throws IOException {
        service.config().setDisabledMods(disabled);
        service.config().save();
    }

    /** A disabled mod is never ticked, whatever its saved tick says. */
    boolean ticked(PackageInventory.Entry e){return !isDisabled(e)&&Boolean.TRUE.equals(requested.get(e.id));}
    boolean isDisabled(PackageInventory.Entry e){return e.id!=null&&disabled.contains(e.id);}
    /** Mods and broken packages in mods/, disabled ones left out: what Load, the counts and the errors see. */
    List<PackageInventory.Entry> modEntries(){
        if(disabled.isEmpty())return snapshot.entries();
        return snapshot.entries().stream().filter(e->!isDisabled(e)).toList();
    }
    String names(Collection<String> ids){
        List<String> out=new ArrayList<>();
        for(String id:ids){PackageInventory.Entry p=snapshot.find(id);out.add(p==null?id:p.name);}
        return String.join(", ",out);
    }

    /** A mod's row is red with "!" when it can't load (other than on this version), needs a mod
     *  that is unticked, or has a tool problem, a registration clash or a call its framework doesn't have. */
    boolean flagged(PackageInventory.Entry e){
        if(isDisabled(e))return false;
        boolean on=ticked(e);
        return (!e.loadable()&&e.unavailable==null)||prerequisiteGaps.containsKey(e.id)
            ||(on&&modsWithToolErrors.contains(e.id))||(on&&keyClashes.containsKey(e.id))||(on&&missingCalls.containsKey(e.id));
    }
    /** The status note, only when it adds something to the row. */
    String note(PackageInventory.Entry e){
        if(e.unavailable!=null)return "Not available on "+(e.unavailableOn==null?"this version":e.unavailableOn);
        if(prerequisiteGaps.containsKey(e.id))return "Needs "+names(prerequisiteGaps.get(e.id));
        if(!e.loadable())return "Can't load";
        if(ticked(e)&&modsWithToolErrors.contains(e.id))return "A device folder is missing";
        if(ticked(e)&&keyClashes.containsKey(e.id))return keyClashes.get(e.id);
        if(ticked(e)&&missingCalls.containsKey(e.id))return missingCalls.get(e.id);
        return null;
    }

    /** What a tick box did: {@code refused} says why nothing changed; {@code also} names the
     *  prerequisites ticked with it; {@code enabledAgain} says the disabled list changed. */
    record Tick(String refused,List<String> also,boolean enabledAgain){}
    /** Ticks or unticks {@code e}, as its tick box does; ticking also ticks what it needs. The caller
     *  saves the ticks (and the disabled list when {@code enabledAgain}) and recomputes. */
    Tick tick(PackageInventory.Entry e,boolean on){
        if(isDisabled(e))return new Tick(e.name+" is disabled: choose Enable Mod first.",List.of(),false);
        if(on&&!e.loadable())
            return new Tick(e.unavailable!=null?e.name+" isn't available on this Bitwig version.":e.name+" can't load; see Errors.",List.of(),false);
        requested.put(e.id,on);
        List<String> also=new ArrayList<>();
        boolean again=on&&tickPrerequisites(e,also);
        return new Tick(null,also,again);
    }
    /** Ticks what {@code root} needs, and what that needs. A disabled prerequisite is enabled again
     *  first: the auto-tick wins. The names ticked go in {@code also}, marked when enabled again.
     *  Returns whether the disabled list changed. */
    boolean tickPrerequisites(PackageInventory.Entry root,List<String> also){
        boolean enabledAgain=false;
        ArrayDeque<PackageInventory.Entry> todo=new ArrayDeque<>(List.of(root));
        while(!todo.isEmpty())for(String id:todo.pop().requires.keySet()){
            PackageInventory.Entry p=snapshot.find(id);
            if(p==null)continue;
            boolean wasDisabled=isDisabled(p);
            if(wasDisabled){disabled.remove(id);enabledAgain=true;}
            if(!p.loadable()||ticked(p)){if(wasDisabled)also.add(p.name+" (enabled again)");continue;}
            requested.put(id,true);also.add(p.name+(wasDisabled?" (enabled again)":""));todo.add(p);
        }
        return enabledAgain;
    }
    /** After unticking {@code e}: the names of the ticked mods that need it (Load is blocked until it is ticked again). */
    List<String> needing(PackageInventory.Entry e){
        return modEntries().stream().filter(x->prerequisiteGaps.getOrDefault(x.id,List.of()).contains(e.id)).map(x->x.name).toList();
    }

    /** Why {@code e} can't be disabled now, or null when it can. */
    String whyNotDisable(PackageInventory.Entry e){
        if(e.id==null)return "it has no mod ID";
        List<String> by=neededBy.get(e.id);
        if(by!=null&&!by.isEmpty())return "needed by "+(by.size()<=2?String.join(" and ",by):by.get(0)+" and "+(by.size()-1)+" more ticked mods");
        return null;
    }
    /** Disable Mod: returns why not, or null when done. The caller saves the ticks and the disabled list. */
    String disable(PackageInventory.Entry e){
        if(isDisabled(e))return e.name+" is already disabled.";
        String why=whyNotDisable(e);
        if(why!=null)return e.name+" can't be disabled: "+why+".";
        disabled.add(e.id);requested.put(e.id,false);
        return null;
    }
    /** Enable Mod: the mod is enabled again and ticked, with what it needs, when it can load (users read an
     *  enabled but unticked mod as "won't switch on"). {@code refused} is set when it can't: enabled, unticked. */
    Tick enable(PackageInventory.Entry e){
        if(!isDisabled(e))return new Tick(e.name+" isn't disabled.",List.of(),false);
        disabled.remove(e.id);requested.put(e.id,false);
        if(!e.loadable())
            return new Tick(e.unavailable!=null?e.name+" isn't available on this Bitwig version, so it stays unticked.":e.name+" can't load, so it stays unticked; see Errors.",List.of(),false);
        return tick(e,true);
    }

    /** Works out every issue and what blocks Load from what was read and what is ticked. */
    void recompute(){
        Map<String,Set<String>> needs=new TreeMap<>();
        for(PackageInventory.Entry e:modEntries())if(e.loadable()&&ticked(e))needs.put(e.id,e.requires.keySet());
        prerequisiteGaps=Prerequisites.turnedOff(needs);
        neededBy=DisabledMods.neededBy(snapshot.entries(),this::ticked);
        List<PackageInventory.Issue> selection=new ArrayList<>(),notes=new ArrayList<>();
        for(PackageInventory.Entry e:modEntries()){
            if(e.id==null)continue;
            if(e.unavailable!=null){
                if(ticked(e))selection.add(new PackageInventory.Issue("NOT_AVAILABLE_ON_VERSION",PackageInventory.Severity.BLOCKING,e.directory,
                    e.name+" isn't available on Bitwig "+e.unavailableOn+".","Untick "+e.name+". ("+e.unavailable+".)"));
                else notes.add(new PackageInventory.Issue("NOT_AVAILABLE_ON_VERSION",PackageInventory.Severity.INFO,e.directory,
                    e.name+" isn't available on Bitwig "+e.unavailableOn+". Nothing to fix: it stays unticked and Load works without it.",
                    "Nothing to do. ("+e.unavailable+".)"));
            }
        }
        for(var gap:prerequisiteGaps.entrySet()){
            PackageInventory.Entry e=snapshot.find(gap.getKey());
            for(String id:gap.getValue()){
                PackageInventory.Entry p=snapshot.find(id);String name=p==null?id:p.name;
                selection.add(new PackageInventory.Issue("PREREQUISITE_OFF",PackageInventory.Severity.BLOCKING,e.directory,
                    e.name+" needs "+name+", which is turned off.","Tick "+name+", or untick "+e.name+"."));
            }
        }
        // Names only one mod may register with a framework (RegistrationKeys): both mods are named, Load refuses.
        List<RegistrationKeys.Claim> claims=new ArrayList<>();
        for(PackageInventory.Entry e:modEntries())if(e.loadable()&&ticked(e))for(RegistrationKeys.Claim c:e.claims){
            PackageInventory.Entry consumer=snapshot.find(c.consumer());
            if(consumer!=null&&ticked(consumer))claims.add(c);
        }
        Map<String,String> clashes=new HashMap<>();
        java.util.function.Function<String,String> modName=id->{PackageInventory.Entry x=snapshot.find(id);return x==null?id:x.name;};
        for(RegistrationKeys.Clash c:RegistrationKeys.clashes(claims)){
            selection.add(new PackageInventory.Issue("REGISTRATION_CLASH",PackageInventory.Severity.BLOCKING,snapshot.find(c.modIds().get(0)).directory,
                RegistrationKeys.message(c,modName),RegistrationKeys.remedy(c,modName)));
            for(String id:c.modIds())clashes.putIfAbsent(id,"Clashes with "+c.modIds().stream().filter(o->!o.equals(id)).map(modName).collect(java.util.stream.Collectors.joining(", ")));
        }
        keyClashes=clashes;
        // A ticked mod calling a framework member the installed framework no longer has: it would fail when it gets there.
        List<PackageInventory.Entry> loaded=new ArrayList<>();
        for(PackageInventory.Entry e:modEntries())if(e.id!=null&&e.loadable()&&ticked(e))loaded.add(e);
        Map<String,List<FrameworkCalls.Missing>> calls=new TreeMap<>();
        for(FrameworkCalls.Missing m:FrameworkCalls.find(loaded,maps.installedVersion()))calls.computeIfAbsent(m.callerId()+"\n"+m.providerId(),k->new ArrayList<>()).add(m);
        Map<String,String> missing=new HashMap<>();
        for(List<FrameworkCalls.Missing> group:calls.values()){
            PackageInventory.Entry caller=snapshot.find(group.get(0).callerId()),provider=snapshot.find(group.get(0).providerId());
            String what=group.stream().limit(3).map(FrameworkCalls.Missing::label).collect(java.util.stream.Collectors.joining(", "))
                +(group.size()>3?" and "+(group.size()-3)+" more":"");
            String framework=provider.name+(provider.version.isBlank()?"":" "+provider.version);
            selection.add(new PackageInventory.Issue("FRAMEWORK_MEMBER_MISSING",PackageInventory.Severity.BLOCKING,caller.directory,
                caller.name+" calls "+what+", which "+framework+" doesn't have.",
                "Untick "+caller.name+", or update it to a version made for "+framework+": until then it fails when it reaches "+(group.size()==1?"that call.":"those calls.")));
            missing.putIfAbsent(caller.id,"Calls what "+provider.name+" doesn't have");
        }
        missingCalls=missing;
        Set<String> withTools=new HashSet<>();
        for(BmlTools.Problem p:toolProblems)if(!disabled.contains(p.modId())&&Boolean.TRUE.equals(requested.get(p.modId()))){selection.add(p.issue());withTools.add(p.modId());}
        modsWithToolErrors=withTools;

        List<PackageInventory.Issue> bitwig=bitwigIssues();

        List<PackageInventory.Issue> block=new ArrayList<>(bitwig);block.addAll(selection);
        for(PackageInventory.Entry e:modEntries())if(ticked(e)&&e.unavailable==null)
            for(PackageInventory.Issue i:e.issues)if(i.blocking()&&!block.contains(i))block.add(i);
        blockers=List.copyOf(block);

        List<PackageInventory.Issue> all=new ArrayList<>(bitwig);all.addAll(selection);
        // A disabled mod's issues aren't shown.
        for(PackageInventory.Issue i:DisabledMods.visible(snapshot.issues(),snapshot.entries(),disabled))
            if(!all.contains(i))all.add(i);
        all.addAll(startupIssues);all.addAll(lookIssues);all.addAll(notes);
        all.sort(Comparator.comparingInt(i->i.severity().ordinal()));
        allIssues=List.copyOf(all);
    }

    /** BITWIG_NOT_FOUND when the chosen Bitwig isn't there; BITWIG_UNSUPPORTED when no installed map is made for it. */
    List<PackageInventory.Issue> bitwigIssues(){
        Path exe=service.config().bitwigExecutable();
        List<PackageInventory.Issue> bitwig=new ArrayList<>();
        if(exe==null||!Files.isRegularFile(exe))bitwig.add(new PackageInventory.Issue("BITWIG_NOT_FOUND",PackageInventory.Severity.BLOCKING,
            exe==null?service.paths().root:exe,exe==null?"Bitwig Studio hasn't been chosen.":"Bitwig Studio isn't at "+exe+".",
            "Choose Bitwig Studio in Settings."));
        else if(maps.installedSha()!=null&&maps.inUse()==null){
            UnsupportedBitwig.Text t=UnsupportedBitwig.text(maps.installedVersion(),UnsupportedBitwig.platform(),maps.packs(),maps.installedJar());
            bitwig.add(new PackageInventory.Issue("BITWIG_UNSUPPORTED",PackageInventory.Severity.BLOCKING,exe,t.head()+".",t.detail()));
        }
        return bitwig;
    }

    /** What Load prepares: every mod that can load, ticked or not; disabled mods go in unticked. */
    LinkedHashMap<String,Boolean> loadSelection(){
        LinkedHashMap<String,Boolean> selection=new LinkedHashMap<>();
        for(PackageInventory.Entry e:snapshot.entries())if(e.loadable()&&Files.isRegularFile(e.manifest))selection.put(e.id,ticked(e));
        return selection;
    }
}
