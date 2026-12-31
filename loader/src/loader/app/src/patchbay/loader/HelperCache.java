package patchbay.loader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Stream;

/**
 * Translated helper jars, kept between preparations in {@code loader/helper-cache/}.
 *
 * <p>Translating a mod's helper from the Bitwig build it was written against to the installed one
 * (patchbay-helper-remapper.jar) is most of a preparation's time off that build. Its output depends only
 * on what the key lists: the helper jar's bytes and file name, the mod ID, the source and target builds,
 * the installed bitwig.jar, the map pack's ID and version, the remap table's bytes, the per-mod overrides
 * table's bytes, the remapper tool's bytes and the Java running it, and the loader version. An entry is
 * used only when its saved key is exactly the key now (all lines, not only the hash) and every file in it
 * still has the hash recorded when it was written; anything else is a miss and the entry is deleted.
 * A hit gives the tool's exact output: the jar, its report file and the lines it printed.
 *
 * <p>Entries live and die with the install (a new Patchbay release unpacks to a new folder with an empty
 * cache) and are pruned after each preparation: entries of another loader version, of mods no longer in
 * {@code mods/}, all but the {@value #KEEP_PER_MOD} most recently used per mod, and the least recently
 * used beyond {@value #MAX_BYTES} bytes in all. Nothing here is an input of a preparation's own cache key.
 */
final class HelperCache {
    static final String FOLDER="helper-cache";
    static final int KEEP_PER_MOD=3;
    static final long MAX_BYTES=256L<<20;
    private static final String KEY="key.txt",JAR="helper.jar",OUTPUT="output.txt",REPORT="report.txt",SUMS="sha256.txt",USED="used";
    private static final String FORMAT="format=bml-helper-cache-1";

    record Hit(byte[] jar,List<String> output,byte[] report) {}

    private final Path dir;
    private final boolean read;
    /** Several mods' helpers are translated at once, so these are safe to use from several threads. */
    private final Set<String> used=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicInteger hits=new java.util.concurrent.atomic.AtomicInteger(),misses=new java.util.concurrent.atomic.AtomicInteger();

    /** {@code read}: false for a preparation asked to be fresh; it still writes what it translates. */
    HelperCache(Path dir,boolean read) {this.dir=dir;this.read=read;}
    int hits() {return hits.get();}
    int misses() {return misses.get();}

    static List<String> key(String loaderVersion,String modId,Path helperJar,String sourceBuild,String targetBuild,
                            String targetJarSha,String mapId,String mapVersion,Path remap,Path overrides,Path tool) throws Exception {
        return List.of(FORMAT,
            "loader_version="+loaderVersion,
            "mod="+modId,
            "helper_jar="+helperJar.getFileName()+" "+sha256(helperJar),
            "source_build="+sourceBuild,
            "target_build="+targetBuild,
            "target_bitwig_jar="+targetJarSha,
            "map="+mapId+"@"+mapVersion,
            "remap="+remap.getFileName()+" "+sha256(remap),
            "overrides="+sha256(overrides),
            "tool="+sha256(tool),
            "java="+System.getProperty("java.vendor")+"|"+System.getProperty("java.version"));
    }

    private Path entry(List<String> key) throws Exception {
        return dir.resolve(hex(digest(String.join("\n",key).getBytes(StandardCharsets.UTF_8))));
    }

    /** The saved output for this key, or null. */
    Hit get(List<String> key) throws Exception {
        Path e=entry(key);
        used.add(e.getFileName().toString());
        if(!read||!Files.isDirectory(e)){misses.incrementAndGet();return null;}
        try {
            if(!Files.readAllLines(e.resolve(KEY),StandardCharsets.UTF_8).equals(key))throw new IOException("key differs");
            Map<String,String> sums=new HashMap<>();
            for(String line:Files.readAllLines(e.resolve(SUMS),StandardCharsets.UTF_8)){int i=line.indexOf('=');if(i>0)sums.put(line.substring(0,i),line.substring(i+1));}
            byte[] jar=Files.readAllBytes(e.resolve(JAR)),output=Files.readAllBytes(e.resolve(OUTPUT)),report=Files.readAllBytes(e.resolve(REPORT));
            if(!hex(digest(jar)).equals(sums.get(JAR))||!hex(digest(output)).equals(sums.get(OUTPUT))||!hex(digest(report)).equals(sums.get(REPORT)))
                throw new IOException("a file changed");
            touch(e);
            hits.incrementAndGet();
            return new Hit(jar,lines(output),report);
        } catch(IOException|RuntimeException broken) {
            delete(e);
            misses.incrementAndGet();
            return null;
        }
    }

    /** Saves what the tool made for this key (written whole, then moved into place). A failure to save only costs time. */
    void put(List<String> key,Path jar,List<String> output,Path report) {
        Path tmp=null;
        try {
            Path e=entry(key);
            Files.createDirectories(dir);
            tmp=Files.createTempDirectory(dir,".new-");
            byte[] j=Files.readAllBytes(jar),o=output.stream().map(l->l+"\n").collect(java.util.stream.Collectors.joining()).getBytes(StandardCharsets.UTF_8),r=Files.readAllBytes(report);
            Files.write(tmp.resolve(KEY),key,StandardCharsets.UTF_8);
            Files.write(tmp.resolve(JAR),j);
            Files.write(tmp.resolve(OUTPUT),o);
            Files.write(tmp.resolve(REPORT),r);
            Files.write(tmp.resolve(SUMS),List.of(JAR+"="+hex(digest(j)),OUTPUT+"="+hex(digest(o)),REPORT+"="+hex(digest(r))),StandardCharsets.UTF_8);
            Files.write(tmp.resolve(USED),new byte[0]);
            if(Files.exists(e))delete(e);
            Files.move(tmp,e,StandardCopyOption.ATOMIC_MOVE);
            tmp=null;
        } catch(Exception ex) {
            System.err.println("WARNING: couldn't save a translated helper in "+dir+": "+ex);
        } finally {
            if(tmp!=null)delete(tmp);
        }
    }

    /** Deletes stale entries and keeps the folder within its bounds; never fails a preparation. */
    void prune(String loaderVersion,Set<String> installedMods) {
        if(!Files.isDirectory(dir))return;
        try {
            record Item(Path path,String mod,FileTime usedAt,long bytes,boolean current) {}
            List<Item> items=new ArrayList<>();
            try(Stream<Path> s=Files.list(dir)) {
                for(Path e:s.toList()) {
                    String name=e.getFileName().toString();
                    if(!Files.isDirectory(e)||name.startsWith(".new-")) {
                        // a half-written entry from a preparation that was stopped (left alone while it may still be in use)
                        if(name.startsWith(".new-")&&Files.getLastModifiedTime(e).toMillis()<System.currentTimeMillis()-3_600_000L)delete(e);
                        continue;
                    }
                    Map<String,String> key=new HashMap<>();
                    try{for(String line:Files.readAllLines(e.resolve(KEY),StandardCharsets.UTF_8)){int i=line.indexOf('=');if(i>0)key.put(line.substring(0,i),line.substring(i+1));}}
                    catch(IOException unreadable){delete(e);continue;}
                    if(!loaderVersion.equals(key.get("loader_version"))||!installedMods.contains(key.get("mod"))){delete(e);continue;}
                    FileTime t=Files.isRegularFile(e.resolve(USED))?Files.getLastModifiedTime(e.resolve(USED)):FileTime.fromMillis(0);
                    long bytes=0;
                    try(Stream<Path> f=Files.list(e)){for(Path p:f.toList())bytes+=Files.size(p);}
                    items.add(new Item(e,key.get("mod"),t,bytes,used.contains(name)));
                }
            }
            // Most recently used first; this preparation's entries count as the most recent.
            items.sort(Comparator.comparing(Item::current).thenComparing(Item::usedAt).reversed());
            Map<String,Integer> perMod=new HashMap<>();
            long total=0;
            for(Item i:items) {
                int n=perMod.merge(i.mod(),1,Integer::sum);
                if(!i.current()&&(n>KEEP_PER_MOD||total+i.bytes()>MAX_BYTES)){delete(i.path());continue;}
                total+=i.bytes();
            }
        } catch(Exception ex) {
            System.err.println("WARNING: couldn't tidy "+dir+": "+ex);
        }
    }

    private static void touch(Path e) {
        try{Files.setLastModifiedTime(e.resolve(USED),FileTime.fromMillis(System.currentTimeMillis()));}
        catch(IOException ex){try{Files.write(e.resolve(USED),new byte[0]);}catch(IOException ignored){}}
    }
    private static List<String> lines(byte[] b) {
        // Each line was written with "\n" after it, so the last piece is always empty.
        String[] parts=new String(b,StandardCharsets.UTF_8).split("\n",-1);
        return List.of(Arrays.copyOf(parts,parts.length-1));
    }
    static void delete(Path p) {
        try(Stream<Path> s=Files.walk(p)) {
            for(Path x:s.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(x);
        } catch(IOException ignored) {}
    }
    private static byte[] digest(byte[] b) throws IOException {
        try{return MessageDigest.getInstance("SHA-256").digest(b);}catch(java.security.NoSuchAlgorithmException ex){throw new IOException(ex);}
    }
    private static String sha256(Path p) throws IOException {return hex(digest(Files.readAllBytes(p)));}
    private static String hex(byte[] b) {return HexFormat.of().formatHex(b);}
}
