package patchbay.loader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import patchbay.loader.PreparedHelperLinkageVerifier.ClassInfo;
import patchbay.loader.PreparedHelperLinkageVerifier.Member;
import patchbay.loader.PreparedHelperLinkageVerifier.NameDesc;

/**
 * Before Load: a ticked mod's code calling a class, method or field of another ticked mod (a framework)
 * that the installed version of that mod doesn't have, for example one a newer framework removed. Read from
 * the mods' own helper jars, so it needs no preparation; framework names aren't remapped, so a call that
 * doesn't resolve here doesn't resolve in Bitwig either, and would fail when the mod reaches it.
 *
 * <p>Only references to classes another ticked mod defines (or to a package only another mod defines) are
 * judged. Calls to Bitwig, to Java and to Patchbay's own API are left to the preparer. A class whose
 * superclass or interface is outside the mods and Java can't be judged, so a member not found on it counts
 * as present. The preparer's linkage report stays as the backstop.
 */
final class FrameworkCalls {
    private FrameworkCalls() {}

    /** One call that doesn't resolve: {@code kind} is "method", "field" or "class". */
    record Missing(String callerId, String providerId, String owner, String kind, String name, String desc) {
        /** "PianoRoll.notification(String)", "Notes.MAX", or "bml.foo.Bar" for a missing class. */
        String label() {
            String cls=owner.substring(owner.lastIndexOf('/')+1).replace('$','.');
            return switch(kind) {
                case "class" -> owner.replace('/','.').replace('$','.');
                case "field" -> cls+"."+name;
                default -> cls+"."+(name.equals("<init>")?"new "+cls:name)+"("+params(desc)+")";
            };
        }
    }

    /** Packages that are Patchbay's own API, never a mod's. */
    private static final List<String> NOT_MODS=List.of("bml/api/","patchbay/");

    private record Jar(long size,long modified,Map<String,ClassInfo> classes) {}
    private static final Map<Path,Jar> CACHE=new HashMap<>();

    /**
     * The calls of {@code loaded} (the ticked mods that can load) that don't resolve against the other mods in
     * it. {@code bitwigVersion} picks a mod's version-specific parts (null: all parts).
     */
    static List<Missing> find(List<PackageInventory.Entry> loaded,String bitwigVersion) {
        Map<String,Map<String,ClassInfo>> byMod=new LinkedHashMap<>();
        for(PackageInventory.Entry e:loaded) {
            if(e.id==null)continue;
            Map<String,ClassInfo> classes=new HashMap<>();
            for(Path jar:jars(e,bitwigVersion))classes.putAll(read(jar));
            byMod.put(e.id,classes);
        }
        Map<String,String> ownerOf=new HashMap<>();      // class -> mod
        Map<String,Set<String>> packageMods=new HashMap<>(); // package -> mods defining classes in it
        Map<String,ClassInfo> all=new HashMap<>();
        for(var m:byMod.entrySet())for(var c:m.getValue().entrySet()) {
            ownerOf.putIfAbsent(c.getKey(),m.getKey());
            all.putIfAbsent(c.getKey(),c.getValue());
            packageMods.computeIfAbsent(pkg(c.getKey()),k->new TreeSet<>()).add(m.getKey());
        }
        List<Missing> out=new ArrayList<>();
        for(var m:byMod.entrySet()) {
            String caller=m.getKey();
            Map<String,ClassInfo> own=m.getValue();
            Set<Missing> seen=new LinkedHashSet<>();
            for(ClassInfo c:own.values())for(Member r:c.bytecodeRefs()) {
                String o=r.owner();
                if(o.startsWith("[")||own.containsKey(o)||PreparedHelperLinkageVerifier.jdk(o)||notMods(o))continue;
                String provider=ownerOf.get(o);
                if(provider==null) {
                    // The class is gone: judged only inside a package that exactly one other mod defines.
                    Set<String> mods=packageMods.getOrDefault(pkg(o),Set.of());
                    if(mods.size()==1&&!mods.contains(caller))
                        seen.add(new Missing(caller,mods.iterator().next(),o,"class","",""));
                    continue;
                }
                if(provider.equals(caller))continue;
                if(!resolves(r,all))seen.add(new Missing(caller,provider,o,r.kind(),r.name(),r.desc()));
            }
            out.addAll(seen);
        }
        return out;
    }

    /** Whether {@code r} is declared on its owner or an ancestor; an ancestor that can't be read counts as declaring it. */
    private static boolean resolves(Member r,Map<String,ClassInfo> all) {
        if(r.kind().equals("method")&&PreparedHelperLinkageVerifier.OBJECT_METHODS.contains(new NameDesc(r.name(),r.desc())))return true;
        NameDesc nd=new NameDesc(r.name(),r.desc());
        Deque<String> q=new ArrayDeque<>(List.of(r.owner()));
        Set<String> seen=new HashSet<>();
        while(!q.isEmpty()) {
            String o=q.removeFirst();
            if(!seen.add(o))continue;
            if(PreparedHelperLinkageVerifier.jdk(o)) {
                if(PreparedHelperLinkageVerifier.Classpath.resolvesJdkDeclaration(o,r))return true;
                try {
                    Class<?> t=Class.forName(o.replace('/','.'),false,ClassLoader.getPlatformClassLoader());
                    if(t.getSuperclass()!=null)q.add(t.getSuperclass().getName().replace('.','/'));
                    for(Class<?> i:t.getInterfaces())q.add(i.getName().replace('.','/'));
                } catch(ClassNotFoundException|LinkageError|SecurityException unknown) { return true; }
                continue;
            }
            ClassInfo c=all.get(o);
            if(c==null)return true; // Bitwig's or another unknown class: can't be judged here
            if(r.kind().equals("method")?c.methods().contains(nd):c.fields().contains(nd))return true;
            if(c.parent()!=null)q.add(c.parent());
            q.addAll(c.interfaces());
        }
        return false;
    }

    /** The mod's helper jars that load on this Bitwig: the main helper, the common jar, and the parts for this version. */
    static List<Path> jars(PackageInventory.Entry e,String bitwigVersion) {
        List<Path> jars=new ArrayList<>();
        try {
            Path common=ModParts.common(e.directory,e.root,e.id);
            if(common!=null)jars.add(common);
        } catch(IOException ignored) { }
        for(ModParts.Part p:e.parts) {
            if(!p.main()&&bitwigVersion!=null&&p.range()!=null&&!p.range().includes(bitwigVersion))continue;
            if(p.manifest().get("helper") instanceof Map<?,?> h&&h.get("jar") instanceof String rel) {
                Path jar=e.directory.resolve(rel).normalize();
                if(jar.startsWith(e.directory)&&Files.isRegularFile(jar))jars.add(jar);
            }
        }
        return jars;
    }

    /** A jar's classes, read once while its size and time stay the same. Unreadable jars and classes are left out. */
    private static synchronized Map<String,ClassInfo> read(Path jar) {
        try {
            BasicFileAttributes a=Files.readAttributes(jar,BasicFileAttributes.class);
            Jar j=CACHE.get(jar);
            if(j!=null&&j.size()==a.size()&&j.modified()==a.lastModifiedTime().toMillis())return j.classes();
            Map<String,ClassInfo> classes=new HashMap<>();
            try(ZipFile z=new ZipFile(jar.toFile())) {
                for(Enumeration<? extends ZipEntry> it=z.entries();it.hasMoreElements();) {
                    ZipEntry en=it.nextElement();
                    if(en.isDirectory()||!en.getName().endsWith(".class")||en.getName().startsWith("META-INF/"))continue;
                    try(InputStream in=z.getInputStream(en)) {
                        ClassInfo c=PreparedHelperLinkageVerifier.parse(in.readAllBytes());
                        classes.put(c.name(),c);
                    } catch(RuntimeException|IOException skipped) { }
                }
            }
            CACHE.put(jar,new Jar(a.size(),a.lastModifiedTime().toMillis(),classes));
            return classes;
        } catch(IOException ex) { return Map.of(); }
    }

    private static boolean notMods(String owner) {
        for(String p:NOT_MODS)if(owner.startsWith(p))return true;
        return false;
    }
    private static String pkg(String cls) {
        int i=cls.lastIndexOf('/');
        return i<0?"":cls.substring(0,i);
    }
    /** "String, int[]" from a method descriptor. */
    static String params(String desc) {
        List<String> out=new ArrayList<>();
        int i=desc.indexOf('(')+1,end=desc.indexOf(')');
        while(i>0&&i<end) {
            int dims=0;
            while(desc.charAt(i)=='['){dims++;i++;}
            String t;
            char c=desc.charAt(i);
            if(c=='L'){int s=desc.indexOf(';',i);String n=desc.substring(i+1,s);t=n.substring(n.lastIndexOf('/')+1).replace('$','.');i=s+1;}
            else {t=switch(c){case 'Z'->"boolean";case 'B'->"byte";case 'C'->"char";case 'S'->"short";case 'I'->"int";case 'J'->"long";case 'F'->"float";case 'D'->"double";default->"?";};i++;}
            out.add(t+"[]".repeat(dims));
        }
        return String.join(", ",out);
    }
}
