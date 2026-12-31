package patchbay.loader;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * A mod's parts (loader 0.37.0-dev.1): code built against different Bitwig builds, each loaded on the
 * Bitwig versions in its range. The manifest's top level is the <b>main part</b>, as every mod has always
 * been: its {@code built_against}, {@code helper}, {@code targets}, {@code hooks}, {@code opens},
 * {@code version_specific}, {@code registrations} and {@code uses.tsv}, with an optional top-level
 * {@code bitwig_versions} range (absent: every version). Each entry of {@code parts} is another one, with
 * its own {@code id}, {@code bitwig_versions} (required), {@code built_against} (required) and the same
 * code keys; its {@code uses} names its uses.tsv. Every part whose range includes the installed version
 * loads, each translated from its own build; parts may overlap. {@code common} names a jar with no Bitwig
 * names, shared by every part. {@code provides} (top level or in a part) names, per interface in the
 * mod's code, the class that implements it ({@code bml.api.Bml.part}).
 *
 * <p>The preparer, the window and the offline checks all read parts here, so they agree.
 */
final class ModParts {
    private ModParts(){}

    /** One part. {@code id} is "" for the main part; {@code manifest} is the manifest as that part's code
     *  sees it (the mod's metadata plus the part's own code keys); {@code uses} its uses.tsv, which may not exist. */
    record Part(String id,VersionRange range,String version,String platform,String arch,Map<String,Object> manifest,Path uses) {
        boolean main(){return id.isEmpty();}
        /** "the main part" or "its 6.2 part" (for "bitwig-6.2"), as reasons word it. */
        String label(){return main()?"it":"its "+(id.startsWith("bitwig-")?id.substring(7):id)+" part";}
        String key(String modId){return main()?modId:modId+"#"+id;}
    }

    private static final Pattern ID=Pattern.compile("[a-z0-9][a-z0-9.-]{0,39}");
    private static final Set<String> PART_KEYS=Set.of("id","bitwig_versions","built_against","helper","uses","targets","hooks",
        "opens","version_specific","registrations","provides","fields");
    /** Top-level keys that belong to the mod, not its main part's code. */
    private static final Set<String> MOD_ONLY=Set.of("parts","common","bitwig_versions","loader");
    private static final Pattern CLASS=Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*");

    /** The main part, then the others in manifest order. */
    static List<Part> all(Path modDir,Map<String,Object> root,String modId) throws IOException {
        List<Part> out=new ArrayList<>();
        Map<String,Object> main=new LinkedHashMap<>(root);
        for(String k:MOD_ONLY)main.remove(k);
        Map<String,Object> built=object(root.get("built_against"),modId+" built_against");
        out.add(new Part("",VersionRange.parse(root.get("bitwig_versions"),modId),
            text(built,"bitwig_version",modId+" built_against"),text(built,"platform",modId+" built_against"),
            text(built,"architecture",modId+" built_against"),main,modDir.resolve("uses.tsv")));
        provides(main,modId);
        Object raw=root.get("parts");
        if(raw==null)return out;
        if(!(raw instanceof List<?> list))throw new IOException(modId+": parts must be an array");
        Set<String> ids=new HashSet<>();
        for(Object o:list){
            Map<String,Object> p=object(o,modId+" part");
            String id=p.get("id") instanceof String s?s:"";
            String context=modId+" part "+id;
            if(!ID.matcher(id).matches())throw new IOException(modId+": a part's id must be lowercase letters, digits, '.' or '-' (\""+id+"\")");
            if(!ids.add(id))throw new IOException(modId+": two parts named "+id);
            for(String k:p.keySet())if(!PART_KEYS.contains(k))
                throw new IOException(context+": a part takes "+String.join(", ",new TreeSet<>(PART_KEYS))+"; not \""+k+"\"");
            if(p.get("bitwig_versions")==null)throw new IOException(context+": a part needs bitwig_versions (the Bitwig versions it is for)");
            VersionRange range=VersionRange.parse(p.get("bitwig_versions"),context);
            Map<String,Object> b=object(p.get("built_against"),context+" built_against");
            String version=text(b,"bitwig_version",context+" built_against");
            if(BitwigVersions.valid(version)&&!range.includes(version))
                throw new IOException(context+": built against Bitwig "+version+", which isn't in its range ("+range+")");
            Map<String,Object> view=new LinkedHashMap<>();
            for(String k:List.of("manifest_version","package_type","mod"))if(root.containsKey(k))view.put(k,root.get(k));
            for(var e:p.entrySet())if(!Set.of("id","bitwig_versions","uses").contains(e.getKey()))view.put(e.getKey(),e.getValue());
            view.putIfAbsent("targets",Map.of());
            view.putIfAbsent("hooks",List.of());
            provides(view,context);
            Path uses=null;
            if(p.get("uses")!=null){
                if(!(p.get("uses") instanceof String u)||u.isBlank())throw new IOException(context+": uses must name the part's uses.tsv");
                uses=inside(modDir,u,context+" uses");
            }
            out.add(new Part(id,range,version,text(b,"platform",context+" built_against"),text(b,"architecture",context+" built_against"),
                view,uses==null?modDir.resolve("parts/"+id+"/uses.tsv"):uses));
        }
        return out;
    }

    /** The mod's common jar (code with no Bitwig names, shared by its parts), or null when it has none. */
    static Path common(Path modDir,Map<String,Object> root,String modId) throws IOException {
        Object raw=root.get("common");
        if(raw==null)return null;
        Map<String,Object> c=object(raw,modId+" common");
        if(!c.keySet().equals(Set.of("jar"))||!(c.get("jar") instanceof String jar)||!jar.toLowerCase(Locale.ROOT).endsWith(".jar"))
            throw new IOException(modId+": common must be {\"jar\": \"common.jar\"}");
        return inside(modDir,jar,modId+" common");
    }

    /** A part's {@code provides}: interface -> implementing class, both in the mod's code. */
    static Map<String,String> provides(Map<String,Object> view,String context) throws IOException {
        Object raw=view.get("provides");
        if(raw==null)return Map.of();
        Map<String,Object> m=object(raw,context+" provides");
        Map<String,String> out=new TreeMap<>();
        for(var e:m.entrySet()){
            if(!CLASS.matcher(e.getKey()).matches()||!(e.getValue() instanceof String c)||!CLASS.matcher(c).matches())
                throw new IOException(context+": provides maps an interface to the class that implements it, both fully named (\""+e.getKey()+"\")");
            out.put(e.getKey(),c);
        }
        return out;
    }

    private static Path inside(Path dir,String rel,String context) throws IOException {
        Path p=dir.resolve(rel).normalize();
        if(Path.of(rel).isAbsolute()||!p.startsWith(dir.normalize()))throw new IOException(context+": "+rel+" is outside the mod's folder");
        return p;
    }
    @SuppressWarnings("unchecked")
    private static Map<String,Object> object(Object o,String context) throws IOException {
        if(!(o instanceof Map<?,?> m))throw new IOException(context+" must be an object");
        return (Map<String,Object>)m;
    }
    private static String text(Map<String,Object> m,String key,String context) throws IOException {
        if(!(m.get(key) instanceof String s)||s.isBlank())throw new IOException(context+": "+key+" is missing");
        return s;
    }
}
