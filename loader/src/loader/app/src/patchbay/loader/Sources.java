package patchbay.loader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Get Mods: mods from public GitHub repositories (sources). A source's newest release (or newest
 * pre-release, when the source allows them) is read through GitHub's API; each ZIP attached to it is
 * downloaded once, by its asset ID, checked as Add Mod checks a ZIP, unpacked into a cache and read as
 * an installed mod is ({@link PackageInventory}), so Get Mods says what Installed Mods would. A ZIP that
 * isn't a single mod (an "all mods" ZIP) is left out quietly.
 *
 * <p>Kept in the settings folder's {@code sources/}: {@code sources.json} (the sources), {@code origins.json}
 * (where each mod installed from a source came from: updates come only from there), and the cache.
 * The built-in source can be turned off but not removed. Nothing is ever installed without being asked.
 */
final class Sources {
    static final String BUILT_IN="shaboogen-dev/Mods";
    /** A mod ZIP larger than this isn't downloaded. */
    static final long MAX_ZIP=200_000_000L;
    /** An origin's repo for a mod installed from a link: this, then the link. Such a mod has no updates. */
    static final String LINK="link:";

    record Source(String repo,boolean on,boolean prereleases){
        boolean builtIn(){return repo.equalsIgnoreCase(BUILT_IN);}
    }
    /** Where an installed mod came from: its source, the version installed, the ZIP's SHA-256 (empty for Track updates from…). */
    record Origin(String repo,String version,String sha256){}

    /** One mod ZIP in a source's release, read. */
    /** {@code zip}: where its ZIP is kept once downloaded (Install, Update, Replace; a check never downloads
     *  it); {@code url}, {@code size}, {@code sha256}: where GitHub has it, and its checksum (null: none given).
     *  {@code folder}: what the check read of it: every file Get Mods shows or checks, with empty stand-ins
     *  for its code (jars, native libraries), which only Install uses. */
    record Offering(String repo,long asset,String file,String tag,String release,String releaseUrl,boolean prerelease,
                    String notes,Path zip,Path folder,PackageInventory.Snapshot snapshot,String url,long size,String sha256){
        PackageInventory.Entry entry(){return snapshot.entries().get(0);}
        String id(){return entry().id;}
    }
    /** What the last refresh found for a source: when it was last read from GitHub, and what went wrong, if anything. */
    /** {@code release}: the newest release read; {@code releases}: how many were read. */
    record Status(Instant checked,String error,String release,int mods,int releases){}
    record Catalog(List<Offering> offerings,Map<String,Status> status){
        static final Catalog EMPTY=new Catalog(List.of(),Map.of());
    }

    /** SHIPPED: a framework this Patchbay ships; it comes with Patchbay updates, never from a source.
     *  HAND, ELSEWHERE: the installed copy was added by hand or came from another source; this row is
     *  another build with the same ID, which can replace it (and its updates then come from this source). */
    enum Kind{INSTALL,UPDATE,INSTALLED,ELSEWHERE,HAND,SHIPPED,UNAVAILABLE,NEEDS,BROKEN}
    /** A Get Mods row: the offering, its status, and what installing it does (prerequisites first, the mod last). */
    record Row(Offering offering,Kind kind,String status,List<Offering> plan){
        boolean installable(){return kind==Kind.INSTALL||kind==Kind.UPDATE||((kind==Kind.HAND||kind==Kind.ELSEWHERE)&&!plan.isEmpty());}
        boolean replaces(){return kind==Kind.HAND||kind==Kind.ELSEWHERE;}
    }

    final Path dir,cache,assets,unpacked,empty,sourcesFile,originsFile;
    private final List<Source> list=new ArrayList<>();
    private final Map<String,Origin> origins=new TreeMap<>();

    Sources(BmlPaths paths){
        dir=paths.configDir.resolve("sources");
        cache=dir.resolve("cache");assets=dir.resolve("assets");unpacked=dir.resolve("unpacked");empty=dir.resolve("empty");
        sourcesFile=dir.resolve("sources.json");originsFile=dir.resolve("origins.json");
    }

    // ---- the sources and origins ----------------------------------------------------------------

    void load(){
        list.clear();origins.clear();
        try{
            if(Files.isRegularFile(sourcesFile)&&SimpleJson.object(SimpleJson.parse(Files.readString(sourcesFile,StandardCharsets.UTF_8))).get("sources") instanceof List<?> l)
                for(Object o:l)if(o instanceof Map<?,?> m&&m.get("repo") instanceof String r&&GitHub.repo(r)!=null
                        &&list.stream().noneMatch(s->s.repo().equalsIgnoreCase(r)))
                    list.add(new Source(GitHub.repo(r),!Boolean.FALSE.equals(m.get("on")),Boolean.TRUE.equals(m.get("prereleases"))));
        }catch(IOException|RuntimeException unreadable){/* the built-in source alone */}
        if(list.stream().noneMatch(Source::builtIn))list.add(0,new Source(BUILT_IN,true,false));
        try{
            if(Files.isRegularFile(originsFile))
                for(var e:SimpleJson.object(SimpleJson.parse(Files.readString(originsFile,StandardCharsets.UTF_8))).entrySet())
                    if(e.getValue() instanceof Map<?,?> m&&m.get("repo") instanceof String r)
                        origins.put(e.getKey(),new Origin(r,m.get("version") instanceof String v?v:"",m.get("sha256") instanceof String h?h:""));
        }catch(IOException|RuntimeException unreadable){/* none */}
    }
    List<Source> sources(){return List.copyOf(list);}
    Source source(String repo){return list.stream().filter(s->s.repo().equalsIgnoreCase(repo)).findFirst().orElse(null);}
    Map<String,Origin> origins(){return Map.copyOf(origins);}
    Origin origin(String id){return origins.get(id);}

    void add(String repo) throws IOException {
        if(source(repo)!=null)throw new IOException(repo+" is already a source");
        list.add(new Source(repo,true,false));saveSources();
    }
    void remove(String repo) throws IOException {
        Source s=source(repo);
        if(s==null)return;
        if(s.builtIn())throw new IOException("the built-in source can be turned off but not removed");
        list.remove(s);saveSources();
    }
    void set(Source changed) throws IOException {
        for(int i=0;i<list.size();i++)if(list.get(i).repo().equalsIgnoreCase(changed.repo()))list.set(i,changed);
        saveSources();
    }
    void setOrigin(String id,Origin o) throws IOException {
        if(o==null)origins.remove(id);else origins.put(id,o);
        saveOrigins();
    }
    private void saveSources() throws IOException {
        List<Object> out=new ArrayList<>();
        for(Source s:list){Map<String,Object> m=new LinkedHashMap<>();m.put("repo",s.repo());m.put("on",s.on());m.put("prereleases",s.prereleases());out.add(m);}
        write(sourcesFile,Map.of("sources",out));
    }
    private void saveOrigins() throws IOException {
        Map<String,Object> out=new TreeMap<>();
        for(var e:origins.entrySet()){Map<String,Object> m=new LinkedHashMap<>();m.put("repo",e.getValue().repo());m.put("version",e.getValue().version());m.put("sha256",e.getValue().sha256());out.put(e.getKey(),m);}
        write(originsFile,out);
    }
    private static void write(Path file,Object json) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=file.resolveSibling(file.getFileName()+".tmp");
        Files.writeString(tmp,SimpleJson.write(json)+"\n",StandardCharsets.UTF_8);
        Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }

    /** Checks that {@code repo} is a public repository GitHub knows; returns its owner as GitHub writes it. */
    static String checkPublic(String repo) throws IOException {
        Map<String,Object> m=SimpleJson.object(SimpleJson.parse(GitHub.get("/repos/"+repo,null).body()));
        if(Boolean.TRUE.equals(m.get("private")))throw new IOException(repo+" is a private repository; only public ones can be sources");
        return m.get("owner") instanceof Map<?,?> o&&o.get("login") instanceof String l?l:repo.substring(0,repo.indexOf('/'));
    }

    // ---- reading the sources ----------------------------------------------------------------------

    /** How far a refresh has got: the source being read ({@code source} of {@code sources}, from 1), and while
     *  mod files are downloaded, how many of how many. */
    record Progress(String repo,int source,int sources,int done,int total,boolean reading){
        /** Not {@code reading}: the second stage, reading the chosen mods' details. */
        boolean details(){return total>0&&!reading;}
    }
    /** At most this many of a source's releases are read, newest first (GitHub's largest page: one request). */
    static final int MAX_RELEASES=100;

    /**
     * Reads every source that is on: from GitHub when {@code online} (an unchanged list of releases costs
     * nothing: ETag), else from the cache. Off the event thread; touches only the cache.
     */
    Catalog refresh(List<Source> sources,boolean online){
        Set<String> all=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if(online)for(Source s:sources)all.add(s.repo());
        return refresh(sources,all,p->{});
    }
    /**
     * As above, reading from GitHub only the sources in {@code online} (Check Now); the rest from the cache.
     * A source's newest {@value #MAX_RELEASES} releases are read (drafts never, pre-releases when the source
     * allows them): one release with many mods, or one release per mod. Each mod is offered at the highest
     * version any of them has. {@code progress} hears where it has got (on this thread).
     */
    Catalog refresh(List<Source> sources,Set<String> online,java.util.function.Consumer<Progress> progress){
        List<Offering> offerings=new ArrayList<>();
        Map<String,Status> status=new LinkedHashMap<>();
        Set<Long> keep=new HashSet<>();
        try{Files.createDirectories(empty);}catch(IOException ignored){}
        List<Source> on=sources.stream().filter(Source::on).toList();
        int index=0;
        for(Source s:on){
            index++;
            progress.accept(new Progress(s.repo(),index,on.size(),0,0,false));
            Path file=cache.resolve(s.repo().replace('/','~')+".json");
            Map<String,Object> cached=Map.of();
            try{if(Files.isRegularFile(file))cached=SimpleJson.object(SimpleJson.parse(Files.readString(file,StandardCharsets.UTF_8)));}
            catch(IOException|RuntimeException unreadable){cached=Map.of();}
            String body=cached.get("body") instanceof String b?b:null,etag=cached.get("etag") instanceof String e?e:null;
            Instant checked=cached.get("checked") instanceof Number n?Instant.ofEpochMilli(n.longValue()):null;
            String error=null;
            boolean live=online.stream().anyMatch(r->r.equalsIgnoreCase(s.repo()));
            if(live){
                try{
                    GitHub.Answer a=GitHub.get("/repos/"+s.repo()+"/releases?per_page="+MAX_RELEASES,body==null?null:etag);
                    if(a.status()==200){body=a.body();etag=a.etag();}
                    checked=Instant.now();
                    Map<String,Object> m=new LinkedHashMap<>();
                    m.put("etag",etag==null?"":etag);m.put("checked",checked.toEpochMilli());m.put("body",body);
                    write(file,m);
                }catch(IOException|RuntimeException ex){error=ex.getMessage();}
            }else if(body==null)error="not checked yet";
            String release="";int releases=0;
            Map<String,Offering> best=new LinkedHashMap<>();
            if(body!=null)try{
                Object all=SimpleJson.parse(body);
                // Every listed file stays cached, pre-releases' too: switching Include pre-releases downloads nothing again.
                for(Map<String,Object> r:releases(all,true))for(Object a:r.get("assets") instanceof List<?> l?l:List.of())
                    if(a instanceof Map<?,?> m&&m.get("id") instanceof Number id)keep.add(id.longValue());
                List<Map<String,Object>> chosen=releases(all,s.prereleases());
                releases=chosen.size();
                if(!chosen.isEmpty())release=str(chosen.get(0),"tag_name");
                // What has to be downloaded first, for the progress.
                List<Map.Entry<Map<String,Object>,Map<String,Object>>> zips=new ArrayList<>();
                for(Map<String,Object> r:chosen)for(Object a:r.get("assets") instanceof List<?> l?l:List.of()){
                    if(!(a instanceof Map<?,?> raw))continue;
                    Map<String,Object> asset=SimpleJson.object(raw);
                    if(str(asset,"name").toLowerCase(Locale.ROOT).endsWith(".zip")&&asset.get("id") instanceof Number)zips.add(Map.entry(r,asset));
                }
                List<String> problems=new ArrayList<>();
                for(var z:zips)keep.add(((Number)z.getValue().get("id")).longValue());
                // 1. What each file is: from the cache, else a few KB of it read from GitHub (six at a time).
                List<Map<String,Object>> unread=new ArrayList<>();
                if(live)for(var z:zips)if(unknown(((Number)z.getValue().get("id")).longValue()))unread.add(z.getValue());
                if(!unread.isEmpty()){
                    progress.accept(new Progress(s.repo(),index,on.size(),0,unread.size(),true));
                    java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(Math.min(6,unread.size()),
                        t->{Thread x=new Thread(t,"Patchbay sources");x.setDaemon(true);return x;});
                    try{
                        java.util.concurrent.CompletionService<Void> done=new java.util.concurrent.ExecutorCompletionService<>(pool);
                        for(Map<String,Object> asset:unread)done.submit(()->{peek(asset);return null;});
                        for(int i=1;i<=unread.size();i++){
                            try{done.take().get();}catch(java.util.concurrent.ExecutionException ignored){}
                            progress.accept(new Progress(s.repo(),index,on.size(),i,unread.size(),true));
                        }
                    }catch(InterruptedException stop){Thread.currentThread().interrupt();}
                    finally{pool.shutdownNow();}
                }
                // 2. The highest version of each mod (the newest release's copy when two are the same).
                //    Mods read by step 1 are still only their mod.json; files it couldn't read are downloaded.
                record Candidate(Map<String,Object> release,Map<String,Object> asset,long id,String mod,String version,Offering offering){}
                Map<String,Candidate> winners=new LinkedHashMap<>();
                for(var z:zips){
                    Map<String,Object> r=z.getKey(),asset=z.getValue();
                    long id=((Number)asset.get("id")).longValue();
                    if(Files.exists(unpacked.resolve(id+".skip")))continue;
                    Candidate c=null;
                    try{
                        String[] probe=probe(id);
                        if(probe!=null&&!Files.isRegularFile(assets.resolve(id+".zip"))&&!Files.isDirectory(unpacked.resolve(String.valueOf(id))))
                            c=new Candidate(r,asset,id,probe[0],probe[1],null);
                        else{
                            Offering o=offering(s,r,asset,id,live);
                            if(o!=null)c=new Candidate(r,asset,id,o.id(),o.entry().version,o);
                        }
                    }catch(IOException|RuntimeException ex){problems.add(str(asset,"name")+": "+ex.getMessage());}
                    if(c==null)continue;
                    Candidate had=winners.get(c.mod());
                    if(had==null||newer(c.version(),had.version()))winners.put(c.mod(),c);
                }
                // 3. For each winner that is only a mod.json so far, the rest of what Get Mods needs is read
                //    out of its ZIP (six at a time); the ZIP itself is downloaded only at Install.
                List<Candidate> toRead=winners.values().stream().filter(c->c.offering()==null).toList();
                Map<String,Offering> read=new HashMap<>();
                if(!toRead.isEmpty()){
                    if(live)progress.accept(new Progress(s.repo(),index,on.size(),0,toRead.size(),false));
                    java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(Math.min(6,toRead.size()),
                        t->{Thread x=new Thread(t,"Patchbay sources");x.setDaemon(true);return x;});
                    try{
                        java.util.concurrent.CompletionService<Offering> done=new java.util.concurrent.ExecutorCompletionService<>(pool);
                        Map<java.util.concurrent.Future<Offering>,Candidate> of=new HashMap<>();
                        for(Candidate c:toRead)of.put(done.submit(()->offering(s,c.release(),c.asset(),c.id(),live)),c);
                        for(int i=1;i<=toRead.size();i++){
                            java.util.concurrent.Future<Offering> f=done.take();
                            try{Offering o=f.get();if(o!=null)read.put(of.get(f).mod(),o);}
                            catch(java.util.concurrent.ExecutionException ex){problems.add(str(of.get(f).asset(),"name")+": "+ex.getCause().getMessage());}
                            if(live)progress.accept(new Progress(s.repo(),index,on.size(),i,toRead.size(),false));
                        }
                    }catch(InterruptedException stop){Thread.currentThread().interrupt();}
                    finally{pool.shutdownNow();}
                }
                for(Candidate c:winners.values()){
                    Offering o=c.offering()!=null?c.offering():read.get(c.mod());
                    if(o!=null)best.put(o.id(),o);
                }
                if(error==null&&!problems.isEmpty())error=problems.size()==1?problems.get(0):problems.get(0)+" (and "+(problems.size()-1)+" more)";
            }catch(RuntimeException unreadable){if(error==null)error="GitHub's answer can't be read";}
            offerings.addAll(best.values());
            status.put(s.repo(),new Status(checked,error,release,best.size(),releases));
        }
        prune(keep);
        return new Catalog(List.copyOf(offerings),Collections.unmodifiableMap(status));
    }
    /** Nothing is known about this file yet: not read, downloaded, refused or found not to be a mod. */
    private boolean unknown(long id){
        return !Files.isRegularFile(assets.resolve(id+".zip"))&&!Files.isDirectory(unpacked.resolve(String.valueOf(id)))
            &&!Files.exists(unpacked.resolve(id+".skip"))&&!Files.exists(unpacked.resolve(id+".probe"))&&!Files.exists(assets.resolve(id+".bad"));
    }
    /** Reads what one file is without downloading it: a mod (its ID and version go in {@code <id>.probe}) or
     *  not (a {@code .skip} marker, so it is never read again). When GitHub can't send parts of it, nothing
     *  is written and the file is downloaded in full later, as before. */
    private void peek(Map<String,Object> asset){
        long id=((Number)asset.get("id")).longValue();
        String url=str(asset,"browser_download_url");
        long size=asset.get("size") instanceof Number n?n.longValue():0;
        if(url.isEmpty()||size<=0)return;
        try{
            GitHub.Peek p=GitHub.peek(url,size);
            String why=null,mod=null,version=null;
            if(p.manifest()==null)why=p.top()==null?"not a single mod's folder":"there's no mod.json in "+p.top()+"/";
            else try{
                Map<String,Object> m=SimpleJson.object(SimpleJson.object(SimpleJson.parse(new String(p.manifest(),StandardCharsets.UTF_8))).get("mod"));
                mod=m.get("id") instanceof String x?x.strip():null;version=m.get("version") instanceof String v?v.strip():"";
                if(mod==null||mod.isEmpty())why="its mod.json has no mod.id";
                else if(!mod.equals(p.top()))why="its folder "+p.top()+" doesn't match its mod ID "+mod;
            }catch(RuntimeException bad){why="its mod.json can't be read";}
            Files.createDirectories(unpacked);
            if(why!=null)Files.writeString(unpacked.resolve(id+".skip"),why+"\n",StandardCharsets.UTF_8);
            else{
                Map<String,Object> m=new LinkedHashMap<>();m.put("id",mod);m.put("version",version);
                write(unpacked.resolve(id+".probe"),m);
            }
        }catch(IOException|RuntimeException unread){/* downloaded in full instead */}
    }
    /** {mod ID, version} from a file read by {@link #peek}; null when it wasn't. */
    private String[] probe(long id){
        Path f=unpacked.resolve(id+".probe");
        if(!Files.isRegularFile(f))return null;
        try{
            Map<String,Object> m=SimpleJson.object(SimpleJson.parse(Files.readString(f,StandardCharsets.UTF_8)));
            return m.get("id") instanceof String i&&m.get("version") instanceof String v?new String[]{i,v}:null;
        }catch(IOException|RuntimeException unreadable){return null;}
    }

    /** The releases read, newest first (GitHub's order): no drafts, no pre-releases unless allowed, at most {@value #MAX_RELEASES}. */
    static List<Map<String,Object>> releases(Object releases,boolean prereleases){
        List<Map<String,Object>> out=new ArrayList<>();
        if(!(releases instanceof List<?> l))return out;
        for(Object o:l)if(o instanceof Map<?,?> raw&&out.size()<MAX_RELEASES){
            Map<String,Object> r=SimpleJson.object(raw);
            if(Boolean.TRUE.equals(r.get("draft")))continue;
            if(Boolean.TRUE.equals(r.get("prerelease"))&&!prereleases)continue;
            out.add(r);
        }
        return out;
    }

    /** One asset: downloaded (once), checked, unpacked (once), read. Null for a ZIP that isn't a single mod. */
    private Offering offering(Source s,Map<String,Object> release,Map<String,Object> asset,long id,boolean online) throws IOException {
        Path zip=assets.resolve(id+".zip"),folder=unpacked.resolve(String.valueOf(id)),skip=unpacked.resolve(id+".skip"),bad=assets.resolve(id+".bad");
        if(Files.exists(skip))return null;
        // A download GitHub's checksum refused isn't tried again: a file uploaded again has a new asset ID.
        if(Files.exists(bad))throw new IOException(Files.readString(bad,StandardCharsets.UTF_8).strip());
        if(!Files.isDirectory(folder)&&!Files.isRegularFile(zip)){
            if(!online)throw new IOException("not read yet");
            // What Get Mods needs, read out of the ZIP on GitHub; the whole ZIP only when the server can't send parts.
            try{
                String notAMod=sketch(asset,folder);
                if(notAMod!=null){Files.createDirectories(unpacked);Files.writeString(skip,notAMod+"\n",StandardCharsets.UTF_8);return null;}
            }catch(GitHub.NoRanges whole){/* downloaded below */}
        }
        if(!Files.isDirectory(folder)&&!Files.isRegularFile(zip)){
            long size=asset.get("size") instanceof Number n?n.longValue():0;
            if(size>MAX_ZIP)throw new IOException("larger than "+(MAX_ZIP/1_000_000)+" MB");
            String digest=str(asset,"digest");
            String sha=digest.toLowerCase(Locale.ROOT).startsWith("sha256:")?digest.substring(7):null;
            String url=str(asset,"browser_download_url");
            if(url.isEmpty())throw new IOException("GitHub gives no address for it");
            try{GitHub.download(url,zip,MAX_ZIP,sha);}
            catch(GitHub.Mismatch m){Files.createDirectories(assets);Files.writeString(bad,m.getMessage()+"\n",StandardCharsets.UTF_8);throw m;}
        }
        if(!Files.isDirectory(folder)){
            ModInstaller.Checked c;
            try{c=ModInstaller.check(zip,empty);}
            catch(IOException notAMod){
                Files.createDirectories(unpacked);Files.writeString(skip,notAMod.getMessage()+"\n",StandardCharsets.UTF_8);
                return null;
            }
            Path tmp=unpacked.resolve(id+".tmp");
            ModInstaller.deleteTree(tmp);
            ModInstaller.unpack(c,tmp);
            Files.move(tmp,folder,StandardCopyOption.ATOMIC_MOVE);
        }
        PackageInventory.Snapshot snap=PackageInventory.inspect(folder);
        if(snap.entries().size()!=1)return null;
        String digest=str(asset,"digest");
        return new Offering(s.repo(),id,str(asset,"name"),str(release,"tag_name"),str(release,"name"),str(release,"html_url"),
            Boolean.TRUE.equals(release.get("prerelease")),str(release,"body"),zip,folder,snap,str(asset,"browser_download_url"),
            asset.get("size") instanceof Number n?n.longValue():0,digest.toLowerCase(Locale.ROOT).startsWith("sha256:")?digest.substring(7):null);
    }

    /** What a check reads out of a mod's ZIP, by extension: its manifest, its uses.tsv files (which decide
     *  "Not available on …"), and its README and images (the README view). Everything else (its code, its
     *  source, its resources) is an empty stand-in until Install downloads the ZIP: Get Mods only checks
     *  that those exist. */
    private static final Set<String> READ=Set.of("json","tsv","md","markdown","png","jpg","jpeg","gif","svg","webp");
    /** Files larger than this aren't read by a check either (a stand-in takes their place). */
    private static final long LARGEST_READ=2_000_000;

    /**
     * Writes {@code folder} from the ZIP on GitHub, read in parts: the mod's folder with every file except its
     * code (and files over 2 MB), which are empty stand-ins of the same name. Returns why it isn't a mod
     * (the same rules as {@link ModInstaller#check}), or null. Throws {@link GitHub.NoRanges} when the
     * server can't send parts.
     */
    private String sketch(Map<String,Object> asset,Path folder) throws IOException {
        String url=str(asset,"browser_download_url");
        long size=asset.get("size") instanceof Number n?n.longValue():0;
        if(url.isEmpty())throw new IOException("GitHub gives no address for it");
        if(size>MAX_ZIP)throw new IOException("larger than "+(MAX_ZIP/1_000_000)+" MB");
        GitHub.RemoteZip z=GitHub.RemoteZip.open(url,size);
        if(z.huge())return "not a single mod's folder";
        String top=null;Set<String> seen=new HashSet<>();
        for(GitHub.RemoteZip.Item i:z.items()){
            String name=i.name();
            if(name.isEmpty()||name.startsWith("/")||name.indexOf('\\')>=0||name.indexOf(':')>=0)return "it has an unsafe path ("+name+")";
            String[] parts=(i.folder()?name.substring(0,name.length()-1):name).split("/");
            for(String part:parts)if(part.isEmpty()||part.equals(".")||part.equals(".."))return "it has an unsafe path ("+name+")";
            if(top==null)top=parts[0];
            else if(!top.equals(parts[0]))return "it has more than one top folder ("+top+", "+parts[0]+")";
            if(parts.length==1&&!i.folder())return "it has a file outside the mod's folder ("+name+")";
            if(!seen.add(name.toLowerCase(Locale.ROOT)))return "it has two entries named "+name;
        }
        if(top==null)return "it is empty";
        if(top.startsWith("."))return "its folder name starts with a dot";
        GitHub.RemoteZip.Item manifest=z.find(top+"/mod.json");
        if(manifest==null)return "there's no mod.json in "+top+"/";
        List<GitHub.RemoteZip.Item> wanted=new ArrayList<>(),standIns=new ArrayList<>();
        for(GitHub.RemoteZip.Item i:z.items()){
            if(i.folder())continue;
            String n=i.name(),ext=n.substring(n.lastIndexOf('/')+1).contains(".")?n.substring(n.lastIndexOf('.')+1).toLowerCase(Locale.ROOT):"";
            boolean read=n.equals(top+"/mod.json")||ext.equals("tsv")||(READ.contains(ext)&&!ext.equals("json"));
            (i==manifest||(read&&i.size()<=LARGEST_READ)?wanted:standIns).add(i);
        }
        Map<String,byte[]> files=z.read(wanted,LARGEST_READ);
        Path tmp=unpacked.resolve(folder.getFileName()+".tmp");
        ModInstaller.deleteTree(tmp);
        Path base=tmp.toAbsolutePath().normalize();
        for(GitHub.RemoteZip.Item i:z.items()){
            Path to=base.resolve(i.name()).normalize();
            if(!to.startsWith(base)||to.equals(base))return "it has an unsafe path ("+i.name()+")";
            if(i.folder()){Files.createDirectories(to);continue;}
            Files.createDirectories(to.getParent());
            Files.write(to,files.getOrDefault(i.name(),new byte[0]));
        }
        // Its mod.json must name its folder, as Install requires.
        try{
            Map<String,Object> mod=SimpleJson.object(SimpleJson.object(SimpleJson.parse(new String(files.get(manifest.name()),StandardCharsets.UTF_8))).get("mod"));
            if(!(mod.get("id") instanceof String id)||!id.strip().equals(top)){ModInstaller.deleteTree(tmp);return "its folder "+top+" doesn't match its mod ID";}
        }catch(RuntimeException bad){ModInstaller.deleteTree(tmp);return "its mod.json can't be read";}
        Files.move(tmp,folder,StandardCopyOption.ATOMIC_MOVE);
        return null;
    }

    /** The offering's ZIP, downloaded now when it isn't yet (Install, Update, Update All, Replace) and checked
     *  against GitHub's checksum. {@code progress} hears the bytes so far. */
    Path fetch(Offering o,java.util.function.LongConsumer progress) throws IOException {
        if(Files.isRegularFile(o.zip()))return o.zip();
        Path bad=assets.resolve(o.asset()+".bad");
        if(Files.exists(bad))throw new IOException(Files.readString(bad,StandardCharsets.UTF_8).strip());
        if(o.url()==null||o.url().isEmpty())throw new IOException("GitHub gives no address for it");
        if(o.size()>MAX_ZIP)throw new IOException("larger than "+(MAX_ZIP/1_000_000)+" MB");
        Files.createDirectories(assets);
        try{GitHub.download(o.url(),o.zip(),MAX_ZIP,o.sha256(),progress);}
        catch(GitHub.Mismatch m){Files.writeString(bad,m.getMessage()+"\n",StandardCharsets.UTF_8);throw m;}
        return o.zip();
    }

    /** Deletes cached ZIPs and folders no source's current release has. */
    private void prune(Set<Long> keep){
        for(Path d:List.of(assets,unpacked)){
            if(!Files.isDirectory(d))continue;
            try(Stream<Path> s=Files.list(d)){
                for(Path p:s.toList()){
                    String n=p.getFileName().toString();
                    Matcher m=Pattern.compile("(\\d+)(?:\\.zip|\\.skip|\\.probe|\\.bad|\\.tmp|\\.zip\\.part)?").matcher(n);
                    if(m.matches()&&!keep.contains(Long.parseLong(m.group(1))))ModInstaller.deleteTree(p);
                }
            }catch(IOException|RuntimeException ignored){}
        }
    }

    // ---- what each offering means here --------------------------------------------------------------

    /** The IDs of the frameworks this Patchbay ships (written into the jar by its build from BML/frameworks). */
    static final Set<String> SHIPPED=shipped();
    private static Set<String> shipped(){
        Set<String> out=new TreeSet<>();
        try(var in=Sources.class.getResourceAsStream("shipped-frameworks.txt")){
            if(in!=null)for(String line:new String(in.readAllBytes(),StandardCharsets.UTF_8).split("\\R"))if(!line.isBlank())out.add(line.strip());
        }catch(IOException ignored){}
        return Collections.unmodifiableSet(out);
    }
    private static final Set<String> PREREQUISITE_ISSUES=Set.of("MISSING_PREREQUISITE","PREREQUISITE_TOO_OLD","PREREQUISITE_BLOCKED");
    private static final Pattern NEEDS_PATCHBAY=Pattern.compile("Needs Patchbay (\\S+) or later");

    /**
     * The Get Mods rows: for each offering, its status against the installed mods ({@code installed}),
     * the origins and the map in use ({@code map}; null when your Bitwig has none).
     */
    static List<Row> rows(Catalog catalog,Map<String,Origin> origins,PackageInventory.Snapshot installed,MapPacks.Pack map){
        for(Offering o:catalog.offerings()){
            o.entry().unavailable=null;
            if(map!=null)PackageInventory.markUnavailable(o.snapshot(),map);
        }
        List<Row> out=new ArrayList<>();
        for(Offering o:catalog.offerings())out.add(row(o,catalog,origins,installed,map));
        return out;
    }
    private static Row row(Offering o,Catalog catalog,Map<String,Origin> origins,PackageInventory.Snapshot installed,MapPacks.Pack map){
        if(SHIPPED.contains(o.id()))return new Row(o,Kind.SHIPPED,"Ships with Patchbay",List.of());
        String problem=ownProblem(o,map);
        if(problem!=null)return new Row(o,problem.startsWith("Needs")?Kind.NEEDS:problem.startsWith("Not available")?Kind.UNAVAILABLE:Kind.BROKEN,problem,List.of());
        PackageInventory.Entry e=o.entry(),have=installed.find(e.id);
        Origin origin=origins.get(e.id);
        // Another source's build (or one added by hand) is never just "Installed": it is a different build.
        Kind other=have==null?null:origin==null?Kind.HAND:!origin.repo().equalsIgnoreCase(o.repo())?Kind.ELSEWHERE:null;
        String otherStatus=other==Kind.HAND?"Installed (Non-Patchbay Install) · different build"
            :other==Kind.ELSEWHERE?(origin.repo().startsWith(LINK)?"Installed from a link":"Installed from "+origin.repo())+" · different build":null;
        if(have!=null&&other==null&&!newer(e.version,have.version))return new Row(o,Kind.INSTALLED,"Installed",List.of());
        List<Offering> plan=new ArrayList<>();
        String missing=plan(o,catalog,origins,installed,map,plan,new HashSet<>());
        // It can replace the installed copy when everything it needs is there; else the status says so too.
        if(other!=null)return new Row(o,other,missing==null?otherStatus:otherStatus+" · "+missing,missing==null?List.copyOf(plan):List.of());
        if(missing!=null)return new Row(o,Kind.NEEDS,missing,List.of());
        return have!=null?new Row(o,Kind.UPDATE,"Update "+have.version+" → "+e.version,List.copyOf(plan))
                         :new Row(o,Kind.INSTALL,"Not installed",List.copyOf(plan));
    }
    /** Why the offering can't be used whatever is installed: a newer Patchbay, your Bitwig, a broken mod. Null when it can. */
    private static String ownProblem(Offering o,MapPacks.Pack map){
        PackageInventory.Entry e=o.entry();
        for(PackageInventory.Issue i:e.issues){
            if(!i.blocking()||PREREQUISITE_ISSUES.contains(i.code()))continue;
            if(i.code().equals("LOADER_TOO_OLD")){
                Matcher m=NEEDS_PATCHBAY.matcher(i.message());
                return m.find()?"Needs Patchbay "+m.group(1):"Needs a newer Patchbay";
            }
            return "Can't be used: "+i.message();
        }
        if(map==null)return "Not available: there's no map for your Bitwig";
        if(e.unavailable!=null)return "Not available on Bitwig "+map.bitwig();
        return null;
    }
    /** Adds what installing {@code o} needs, prerequisites first, then {@code o}; returns what is missing, or null. */
    private static String plan(Offering o,Catalog catalog,Map<String,Origin> origins,PackageInventory.Snapshot installed,MapPacks.Pack map,
                               List<Offering> plan,Set<String> visiting){
        if(plan.contains(o))return null;
        if(!visiting.add(o.id()))return null;
        for(var req:o.entry().requires.entrySet()){
            String id=req.getKey(),min=req.getValue();
            PackageInventory.Entry have=installed.find(id);
            if(have!=null&&Prerequisites.atLeast(have.version,min))continue;
            if(plan.stream().anyMatch(p->p.id().equals(id)&&Prerequisites.atLeast(p.entry().version,min)))continue;
            Origin pinned=have==null?null:origins.get(id);
            Offering pick=null;
            // A framework this Patchbay ships never comes from a source: a newer one comes with Patchbay.
            if((have==null||pinned!=null)&&!SHIPPED.contains(id))
                for(String repo:pinned!=null?List.of(pinned.repo()):List.of(o.repo(),BUILT_IN)){
                    for(Offering c:catalog.offerings())
                        if(c.repo().equalsIgnoreCase(repo)&&id.equals(c.id())&&Prerequisites.atLeast(c.entry().version,min)&&ownProblem(c,map)==null){pick=c;break;}
                    if(pick!=null)break;
                }
            String wanted=(have!=null?have.name:id)+(min.isEmpty()?"":" "+min);
            if(pick==null){
                if((have!=null&&pinned==null)||SHIPPED.contains(id))return "Needs "+wanted+" (comes with a newer Patchbay)";
                return "Needs "+wanted;
            }
            String deeper=plan(pick,catalog,origins,installed,map,plan,visiting);
            if(deeper!=null)return deeper;
        }
        plan.add(o);
        return null;
    }
    /** Whether {@code offered} is a later version than {@code installed}. */
    static boolean newer(String offered,String installed){
        return Prerequisites.atLeast(offered,installed)&&!Prerequisites.atLeast(installed,offered);
    }

    /** The sources (that are on) whose release has mod {@code id}, for Track updates from…. */
    static List<String> offering(Catalog catalog,String id){
        List<String> out=new ArrayList<>();
        for(Offering o:catalog.offerings())if(id.equals(o.id())&&out.stream().noneMatch(r->r.equalsIgnoreCase(o.repo())))out.add(o.repo());
        return out;
    }

    private static String str(Map<String,Object> m,String key){return m.get(key) instanceof String s?s:"";}
}
