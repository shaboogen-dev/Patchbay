package patchbay.loader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Patchbay doesn't load a mod that references Bitwig's licensing or activation code: a class its code
 * uses, calls, extends or implements, a string naming one, or one its manifest's targets (and so its hooks)
 * name. No setting turns this off.
 *
 * <p>The classes ship as hashes, not names ({@code licensing-code.tsv}): the SHA-256 of a class's internal
 * name in one Bitwig build, or of a package's internal name in any build. They are followed through the
 * installed map to the installed build's names, and from there to the names of the build each mod part
 * was made for. A package's classes are followed one by one as well, so a build that moves or flattens
 * packages keeps them.
 */
final class LicensingCode {
    private LicensingCode(){}

    /** The Errors entry, and the preparer's and build check's reason. */
    static final String REASON="Touches Bitwig's licensing code; Patchbay doesn't load mods that do";

    private record Rows(Set<String> packages,Map<String,Set<String>> classes){}
    private static final Rows ROWS=load();

    private static Rows load(){
        Set<String> packages=new HashSet<>();Map<String,Set<String>> classes=new HashMap<>();
        try(InputStream in=LicensingCode.class.getResourceAsStream("licensing-code.tsv")){
            if(in==null)throw new IllegalStateException("licensing-code.tsv is missing from Patchbay");
            for(String line:new String(in.readAllBytes(),StandardCharsets.UTF_8).split("\n")){
                String[] f=line.strip().split("\t");
                if(f.length!=3||f[0].startsWith("#"))continue;
                if(f[0].equals("P"))packages.add(f[2]);
                else if(f[0].equals("C"))classes.computeIfAbsent(f[1],k->new HashSet<>()).add(f[2]);
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        if(packages.isEmpty()||classes.isEmpty())throw new IllegalStateException("licensing-code.tsv is incomplete");
        return new Rows(Set.copyOf(packages),Map.copyOf(classes));
    }

    /** The licensing classes in one Bitwig build's names. */
    static final class Names {
        private final Set<String> names,hashes;
        private Names(Set<String> names,Set<String> hashes){this.names=names;this.hashes=hashes;}
        /** {@code internal} is a class's internal name ("a/b/C"). */
        boolean matches(String internal){
            if(internal.isEmpty())return false;
            if(names.contains(internal)||hashes.contains(sha(internal)))return true;
            return inPackage(internal);
        }
    }

    /**
     * The licensing classes in build {@code source}'s names (a build key such as windows-6.1.4), when the
     * installed build is {@code target} and {@code remap} is its map's remap folder. A build the map can't
     * follow a row to keeps that row's hash and the package rows.
     */
    static Names forBuild(Path remap,String source,String target) throws IOException {
        Set<String> inTarget=new HashSet<>();
        for(var row:ROWS.classes().entrySet()){
            if(row.getKey().equals(target))continue;
            Path file=remap.resolve(row.getKey()+"__"+target+".tsv.gz");
            if(!Files.isRegularFile(file))continue;
            // A package's classes too, one by one: a build may move them (6.2's beta flattens every package).
            for(String[] c:classRows(file))if(row.getValue().contains(sha(c[0]))||inPackage(c[0]))inTarget.add(c[1]);
        }
        Names installed=new Names(Set.copyOf(inTarget),ROWS.classes().getOrDefault(target,Set.of()));
        if(source.equals(target))return installed;
        Set<String> inSource=new HashSet<>();
        Path file=remap.resolve(source+"__"+target+".tsv.gz");
        if(Files.isRegularFile(file))for(String[] c:classRows(file))if(installed.matches(c[1]))inSource.add(c[0]);
        return new Names(Set.copyOf(inSource),ROWS.classes().getOrDefault(source,Set.of()));
    }

    private static boolean inPackage(String internal){
        int slash=internal.lastIndexOf('/');
        return slash>0&&ROWS.packages().contains(sha(internal.substring(0,slash)));
    }

    /** A remap's class rows: {old name, new name}. */
    private static List<String[]> classRows(Path file) throws IOException {
        List<String[]> out=new ArrayList<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)),StandardCharsets.UTF_8))){
            for(String line;(line=r.readLine())!=null;){
                if(!line.startsWith("C\t"))continue;
                String[] f=line.split("\t");
                if(f.length>=3)out.add(new String[]{f[1],f[2]});
            }
        }
        return out;
    }

    /**
     * Where a mod part references licensing code, in words that don't name the class ("its class
     * bml/x/Y uses one"), or null when it doesn't. {@code jars} are the part's code jars (missing ones are
     * skipped); {@code manifest} is the part's manifest, whose targets its hooks use.
     */
    static String find(List<Path> jars,Map<String,Object> manifest,Names names) throws IOException {
        if(manifest.get("targets") instanceof Map<?,?> targets)
            for(var t:targets.entrySet())if(t.getValue() instanceof Map<?,?> target){
                List<String> classes=new ArrayList<>();
                for(String k:List.of("class","owner"))if(target.get(k) instanceof String s)classes.add(s.replace('.','/'));
                if(target.get("descriptor") instanceof String d)classes.addAll(descriptorClasses(d));
                for(String c:classes)if(names.matches(c))return "its target "+t.getKey()+" names one";
            }
        for(Path jar:jars){
            if(jar==null||!Files.isRegularFile(jar,LinkOption.NOFOLLOW_LINKS))continue;
            try(ZipFile z=new ZipFile(jar.toFile())){
                for(ZipEntry e:Collections.list(z.entries())){
                    if(e.isDirectory()||!e.getName().endsWith(".class"))continue;
                    String how;
                    try(InputStream in=z.getInputStream(e)){how=scan(in.readAllBytes(),names);}
                    if(how!=null)return "its class "+e.getName().substring(0,e.getName().length()-6)+" "+how;
                }
            }
        }
        return null;
    }

    private static final Pattern DESCRIPTOR_CLASS=Pattern.compile("L([A-Za-z0-9_$/]+)[;<]");
    private static List<String> descriptorClasses(String text){
        List<String> out=new ArrayList<>();
        for(Matcher m=DESCRIPTOR_CLASS.matcher(text);m.find();)out.add(m.group(1));
        return out;
    }

    /** "uses one" or "names one in a string", from the class's constant pool; null when it does neither. */
    static String scan(byte[] b,Names names){
        if(b.length<10||(b[0]&0xff)!=0xCA||(b[1]&0xff)!=0xFE)return null;
        int count=u2(b,8),p=10;
        String[] utf=new String[count];
        List<Integer> classes=new ArrayList<>(),strings=new ArrayList<>();
        for(int i=1;i<count;i++){
            int tag=b[p++]&0xff;
            switch(tag){
                case 1 -> {int n=u2(b,p);utf[i]=modifiedUtf8(b,p+2,n);p+=2+n;}
                case 7 -> {classes.add(u2(b,p));p+=2;}
                case 8 -> {strings.add(u2(b,p));p+=2;}
                case 16,19,20 -> p+=2;
                case 15 -> p+=3;
                case 3,4,9,10,11,12,17,18 -> p+=4;
                case 5,6 -> {p+=8;i++;}
                default -> {return null;}  // not a class file this reads: the JVM refuses it too
            }
        }
        for(int i:classes){
            String n=utf[i];if(n==null)continue;
            if(n.startsWith("[")){for(String c:descriptorClasses(n))if(names.matches(c))return "uses one";}
            else if(names.matches(n))return "uses one";
        }
        // Descriptors and signatures: fields, methods, calls and generic types.
        for(String s:utf)if(s!=null&&s.indexOf(';')>0)for(String c:descriptorClasses(s))if(names.matches(c))return "uses one";
        for(int i:strings){
            String s=utf[i];if(s==null)continue;
            String internal=s.strip().replace('.','/');
            if(names.matches(internal))return "names one in a string";
        }
        return null;
    }

    private static int u2(byte[] b,int p){return ((b[p]&0xff)<<8)|(b[p+1]&0xff);}
    private static String modifiedUtf8(byte[] b,int p,int n){
        // Class names are ASCII in practice; anything else only needs to compare unequal.
        return new String(b,p,n,StandardCharsets.UTF_8);
    }

    static String sha(String s){
        try{
            byte[] d=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex=new StringBuilder(64);
            for(byte x:d)hex.append(Character.forDigit((x>>4)&15,16)).append(Character.forDigit(x&15,16));
            return hex.toString();
        }catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
}
