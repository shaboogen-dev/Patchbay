package patchbay.loader;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Devices: Bitwig device files (.bwdevice, .bwmodule, .bwmodulator) from the same GitHub sources as mods, from
 * links, and from the user's own Device Folders, which Framework: Nitro Devices registers.
 *
 * <p>A source's devices are its releases' assets, as for mods: a loose device file, or a ZIP holding device files
 * (a ZIP with a mod.json is a mod). The release's tag is the version; when a tag isn't a version (a release kept
 * as "downloads" and its files replaced), a changed file is told by GitHub's checksum of the asset. What a file is
 * comes from its own header, read without downloading it (the first {@value #HEAD} bytes; inside a ZIP, the start
 * of the entry), then from the release's optional {@value #MANIFEST}, then from its file name.
 *
 * <p>An installed device goes in the save folder for its kind (Settings › Device folders: {@link FolderListConfig#place}),
 * in a subfolder per source: {@code <owner>~<repo>}, {@code links} or {@code files}. Each file's place, source, version
 * and checksum are in the settings folder's {@code devices/installed.json}. Nitro Devices scans the save folders and then
 * the additional folders, and registers the first copy of a device (by UUID, then by kind and name); the list says
 * which copies that leaves out.
 *
 * <p>The folders can be the user's own, so: only a file in the record that still has its recorded checksum is ever
 * replaced, moved or deleted, any other stays and the user is told; only a subfolder Patchbay made is removed, once
 * empty; nothing is written or deleted through a subfolder that is a link. A chosen folder that isn't there is never
 * made: the install is refused, so a device never ends up in a folder that stops being scanned when the chosen one is back.
 */
final class Devices {
    static final List<String> EXTENSIONS=List.of(".bwdevice",".bwmodule",".bwmodulator");
    /** How much of a file's start is read for its header. */
    static final int HEAD=4096;
    static final long MAX_FILE=50_000_000L,MAX_ZIP=200_000_000L;
    /** The optional manifest a release can carry, keyed by file name. */
    static final String MANIFEST="patchbay-devices.json";
    static final String LINK="link",FILE="file";
    /** A ZIP with more device files than this is read up to this many. */
    private static final int MAX_ENTRIES=200;
    /** At most this many files of the user's own folders are read for the Installed list. */
    static final int MAX_SCAN=3000;

    // ---- a device file's header ------------------------------------------------------------------

    /** What a device file says about itself. {@code uuid}: 32 hex digits, or null when the header has none
     *  readable (an encrypted file); {@code bitwig}: the Bitwig version it was saved with ("" when not said). */
    record Meta(String kind,String name,String description,String category,String uuid,String creator,int revision,String bitwig){}

    /** "Device", "Module" or "Modulator" by the file's extension; null for any other file. */
    static String kindOf(String file){
        String f=file.toLowerCase(Locale.ROOT);
        if(f.endsWith(".bwdevice"))return "Device";
        if(f.endsWith(".bwmodule"))return "Module";
        if(f.endsWith(".bwmodulator"))return "Modulator";
        return null;
    }
    static String baseName(String file){
        String n=file.substring(file.lastIndexOf('/')+1);
        int dot=n.lastIndexOf('.');
        return dot>0?n.substring(0,dot):n;
    }

    /**
     * Reads a device file's header from its first bytes: {@code BtWg}, 36 characters of hex, then (usually) a
     * {@code meta} block of key, type and value entries (8 text, 5 yes/no, 3 whole number, 0x15 UUID, 1 byte,
     * 0x19 list of text). Null when the bytes aren't a device file, or {@code file} has no device extension. A
     * file whose block can't be read (an encrypted file) is named after its file.
     */
    static Meta read(byte[] b,String file){
        String kind=kindOf(file);
        if(kind==null||b==null||b.length<40||b[0]!='B'||b[1]!='t'||b[2]!='W'||b[3]!='g')return null;
        for(int i=4;i<40;i++){int c=b[i];if(!((c>='0'&&c<='9')||(c>='a'&&c<='f')||(c>='A'&&c<='F')))return null;}
        Map<String,Object> m=new HashMap<>();
        int i=indexOf(b,"meta".getBytes(StandardCharsets.US_ASCII),40);
        if(i>=0)for(i+=4;i+8<=b.length;){
            if(u32(b,i)!=1)break;
            long kl=u32(b,i+4);
            if(kl==0||kl>100||i+8+kl+1>b.length)break;
            String key=new String(b,i+8,(int)kl,StandardCharsets.US_ASCII);
            int j=i+8+(int)kl,t=b[j]&0xff;j++;
            Object v;
            if(t==8){
                if(j+4>b.length)break;long n=u32(b,j);
                if(n>b.length-j-4)break;
                v=new String(b,j+4,(int)n,StandardCharsets.UTF_8);j+=4+(int)n;
            }else if(t==5||t==1){if(j+1>b.length)break;v=t==5?(Object)(b[j]!=0):(Object)(b[j]&0xff);j+=1;}
            else if(t==3){if(j+4>b.length)break;v=u32(b,j);j+=4;}
            else if(t==0x15){if(j+16>b.length)break;v=HexFormat.of().formatHex(b,j,j+16);j+=16;}
            else if(t==0x19){
                if(j+4>b.length)break;long n=u32(b,j);j+=4;
                List<String> list=new ArrayList<>();boolean whole=true;
                for(long k=0;k<n;k++){
                    if(j+4>b.length){whole=false;break;}long len=u32(b,j);
                    if(len>b.length-j-4){whole=false;break;}
                    list.add(new String(b,j+4,(int)len,StandardCharsets.UTF_8));j+=4+(int)len;
                }
                if(!whole)break;
                v=list;
            }else break;
            m.put(key,v);i=j;
        }
        String uuid=null;
        if(m.get("device_uuid") instanceof String u&&u.matches("[0-9a-fA-F]{32}"))uuid=u.toLowerCase(Locale.ROOT);
        else if(m.get("device_id") instanceof String id){
            String x=id.substring(id.indexOf(':')+1).replace("-","");
            if(x.matches("[0-9a-fA-F]{32}"))uuid=x.toLowerCase(Locale.ROOT);
        }
        String name=text(m,"device_name");
        if(name.isEmpty())name=text(m,"preset_name");
        if(name.isEmpty())name=baseName(file);
        String creator=text(m,"creator");
        if(creator.isEmpty())creator=text(m,"device_creator");
        int revision=m.get("revision_no") instanceof Long r?(int)(long)r:0;
        return new Meta(kind,name,text(m,"device_description"),text(m,"device_category"),uuid,creator,revision,text(m,"application_version_name"));
    }
    /** Reads the start of a file on this computer; null when it isn't a device file. */
    static Meta read(Path file){
        try(InputStream in=Files.newInputStream(file)){return read(in.readNBytes(HEAD),file.getFileName().toString());}
        catch(IOException unreadable){return null;}
    }
    private static String text(Map<String,Object> m,String key){return m.get(key) instanceof String s?s.strip():"";}
    private static long u32(byte[] b,int i){return ((b[i]&0xffL)<<24)|((b[i+1]&0xffL)<<16)|((b[i+2]&0xffL)<<8)|(b[i+3]&0xffL);}
    private static int indexOf(byte[] b,byte[] what,int from){
        outer:for(int i=Math.max(0,from);i<=b.length-what.length;i++){
            for(int k=0;k<what.length;k++)if(b[i+k]!=what[k])continue outer;
            return i;
        }
        return -1;
    }
    /** The key a device is known by: its UUID, else its kind and name (as Nitro Devices tells two apart). */
    static String key(Meta m,String file){return m.uuid()!=null?m.uuid():m.kind().toLowerCase(Locale.ROOT)+"/"+baseName(file).toLowerCase(Locale.ROOT);}

    // ---- the optional manifest ------------------------------------------------------------------

    /** What a release's {@value #MANIFEST} says about one file. {@code requires}: mod ID and lowest version. */
    record Extra(Map<String,String> requires,String bitwigMin,String bitwigMax,String description,String preview){
        static final Extra NONE=new Extra(Map.of(),"","","","");
    }
    static Map<String,Extra> manifest(String json){
        Map<String,Extra> out=new HashMap<>();
        try{
            for(var e:SimpleJson.object(SimpleJson.parse(json)).entrySet()){
                if(!(e.getValue() instanceof Map<?,?> raw))continue;
                Map<String,Object> m=SimpleJson.object(raw);
                Map<String,String> req=new LinkedHashMap<>();
                if(m.get("requires") instanceof List<?> l)for(Object o:l)
                    if(o instanceof Map<?,?> r&&r.get("id") instanceof String id)req.put(id,r.get("min_version") instanceof String v?v:"");
                String min="",max="";
                if(m.get("bitwig") instanceof Map<?,?> bw){min=bw.get("min") instanceof String x?x:"";max=bw.get("max") instanceof String y?y:"";}
                out.put(e.getKey().toLowerCase(Locale.ROOT),new Extra(Map.copyOf(req),min,max,text(m,"description"),text(m,"preview")));
            }
        }catch(RuntimeException unreadable){/* none */}
        return out;
    }

    // ---- what the sources offer -----------------------------------------------------------------

    /** One device file in a source's release. {@code path}: its place inside the ZIP {@code asset}, or "" for a
     *  loose file; {@code digest}: GitHub's SHA-256 of the asset (null when not given). */
    record Offering(String repo,long asset,String assetName,String path,String file,String tag,String release,String releaseUrl,
                    boolean prerelease,String notes,String url,long size,String digest,Meta meta,Extra extra){
        String key(){return Devices.key(meta,file);}
        String version(){return version(tag);}
        static String version(String tag){return tag.length()>1&&(tag.charAt(0)=='v'||tag.charAt(0)=='V')&&Character.isDigit(tag.charAt(1))?tag.substring(1):tag;}
        String description(){return !meta.description().isEmpty()?meta.description():extra.description();}
    }
    record Catalog(List<Offering> offerings,Map<String,Integer> counts){
        static final Catalog EMPTY=new Catalog(List.of(),Map.of());
    }

    final Path root,records,cache;
    private final Sources sources;
    private final Path mods,settings;
    private final PortablePaths portable;
    private final Map<Path,Record> installed=new java.util.concurrent.ConcurrentSkipListMap<>();
    /** The subfolders Patchbay made: they go when empty. */
    private final Set<Path> made=new TreeSet<>();

    Devices(BmlPaths paths,Sources sources){
        this.sources=sources;
        mods=paths.mods;settings=paths.configDir.toAbsolutePath().normalize();
        portable=new PortablePaths(paths.configDir,paths.root.resolve("components"),paths.root);
        root=paths.configDir.resolve("devices");records=root.resolve("installed.json");
        cache=sources.dir.resolve("devices");
    }

    /** Whether a version is one (semantic versioning), not a name such as "downloads" or a date. */
    static boolean isVersion(String v){return Prerequisites.atLeast(v,v);}

    /**
     * The devices the sources that are on offer: from the releases {@link Sources#refresh} read (its cache), each
     * file's header read once from GitHub (only for the sources in {@code online}) and kept. Each device is offered
     * at the highest version its releases have; when versions can't be compared, the newest release's copy.
     */
    Catalog refresh(List<Sources.Source> list,Set<String> online){
        List<Offering> out=new ArrayList<>();Map<String,Integer> counts=new LinkedHashMap<>();
        Set<Long> keep=new HashSet<>();
        for(Sources.Source s:list){
            if(!s.on())continue;
            boolean live=online.stream().anyMatch(r->r.equalsIgnoreCase(s.repo()));
            Object all;
            try{
                Path file=sources.cache.resolve(s.repo().replace('/','~')+".json");
                if(!Files.isRegularFile(file))continue;
                Object body=SimpleJson.object(SimpleJson.parse(Files.readString(file,StandardCharsets.UTF_8))).get("body");
                if(!(body instanceof String b))continue;
                all=SimpleJson.parse(b);
            }catch(IOException|RuntimeException unreadable){continue;}
            Map<String,Offering> best=new LinkedHashMap<>();
            for(Map<String,Object> r:Sources.releases(all,s.prereleases())){
                List<Map<String,Object>> assets=new ArrayList<>();
                for(Object a:r.get("assets") instanceof List<?> l?l:List.of())if(a instanceof Map<?,?> m&&m.get("id") instanceof Number)assets.add(SimpleJson.object(m));
                Map<String,Extra> extras=Map.of();
                for(Map<String,Object> a:assets)if(MANIFEST.equalsIgnoreCase(str(a,"name"))){
                    keep.add(id(a));
                    String json=readManifest(a,live);
                    if(json!=null)extras=manifest(json);
                }
                for(Map<String,Object> a:assets){
                    String name=str(a,"name"),lower=name.toLowerCase(Locale.ROOT);
                    if(kindOf(name)==null&&!lower.endsWith(".zip"))continue;
                    keep.add(id(a));
                    List<Map<String,Object>> found=look(a,live);
                    if(found==null)continue;
                    for(Map<String,Object> f:found){
                        String path=str(f,"path"),file=path.isEmpty()?name:path.substring(path.lastIndexOf('/')+1);
                        Meta meta=meta(f,file);
                        if(meta==null)continue;
                        Offering o=new Offering(s.repo(),id(a),name,path,file,str(r,"tag_name"),str(r,"name"),str(r,"html_url"),
                            Boolean.TRUE.equals(r.get("prerelease")),str(r,"body"),str(a,"browser_download_url"),
                            a.get("size") instanceof Number n?n.longValue():0,sha(a),meta,extras.getOrDefault(file.toLowerCase(Locale.ROOT),Extra.NONE));
                        Offering had=best.get(o.key());
                        if(had==null||(isVersion(o.version())&&isVersion(had.version())&&Sources.newer(o.version(),had.version())))best.put(o.key(),o);
                    }
                }
            }
            out.addAll(best.values());
            counts.put(s.repo(),best.size());
        }
        prune(keep);
        return new Catalog(List.copyOf(out),Collections.unmodifiableMap(counts));
    }
    private static long id(Map<String,Object> a){return ((Number)a.get("id")).longValue();}
    private static String sha(Map<String,Object> a){
        String d=str(a,"digest");
        return d.toLowerCase(Locale.ROOT).startsWith("sha256:")?d.substring(7).toLowerCase(Locale.ROOT):null;
    }
    private static Meta meta(Map<String,Object> f,String file){
        if(!(f.get("head") instanceof String h))return null;
        try{return read(Base64.getDecoder().decode(h),file);}catch(IllegalArgumentException bad){return null;}
    }

    /** What one asset holds, read once and kept by its asset ID: a list of {path, head} (path "" for a loose
     *  file); an empty list when it holds no devices (or is a mod). Null when it hasn't been read and can't be now. */
    private List<Map<String,Object>> look(Map<String,Object> a,boolean live){
        long id=id(a);
        Path kept=cache.resolve(id+".json");
        try{
            if(Files.isRegularFile(kept)&&SimpleJson.object(SimpleJson.parse(Files.readString(kept,StandardCharsets.UTF_8))).get("files") instanceof List<?> l){
                List<Map<String,Object>> out=new ArrayList<>();
                for(Object o:l)if(o instanceof Map<?,?> m)out.add(SimpleJson.object(m));
                return out;
            }
        }catch(IOException|RuntimeException unreadable){/* read again */}
        if(!live)return null;
        String name=str(a,"name"),url=str(a,"browser_download_url");
        long size=a.get("size") instanceof Number n?n.longValue():0;
        if(url.isEmpty()||size<=0)return null;
        List<Map<String,Object>> files=new ArrayList<>();
        try{
            if(kindOf(name)!=null){
                if(size>MAX_FILE)return null;
                files.add(Map.of("path","","head",Base64.getEncoder().encodeToString(GitHub.head(url,size,HEAD))));
            }else{
                if(size>MAX_ZIP)return null;
                Map<String,byte[]> heads;
                try{heads=remoteHeads(url,size);}
                catch(GitHub.NoRanges whole){heads=localHeads(a,url,size);}
                if(heads!=null)for(var e:heads.entrySet())files.add(Map.of("path",e.getKey(),"head",Base64.getEncoder().encodeToString(e.getValue())));
            }
            Files.createDirectories(cache);
            write(kept,Map.of("files",files));
        }catch(IOException|RuntimeException unread){return null;}
        return files;
    }
    /** The heads of a ZIP's device files read on GitHub; null (no devices) for a mod's ZIP. */
    private static Map<String,byte[]> remoteHeads(String url,long size) throws IOException {
        GitHub.RemoteZip z=GitHub.RemoteZip.open(url,size);
        if(z.huge())return null;
        List<GitHub.RemoteZip.Item> wanted=new ArrayList<>();
        for(GitHub.RemoteZip.Item i:z.items()){
            if(i.folder())continue;
            if(isModManifest(i.name()))return null;
            if(kindOf(i.name())!=null&&safe(i.name())&&wanted.size()<MAX_ENTRIES)wanted.add(i);
        }
        return wanted.isEmpty()?Map.of():z.heads(wanted,HEAD);
    }
    /** As above, from the whole ZIP downloaded (a server that can't send parts). */
    private Map<String,byte[]> localHeads(Map<String,Object> a,String url,long size) throws IOException {
        Path zip=cache.resolve(id(a)+".zip");
        if(!Files.isRegularFile(zip))GitHub.download(url,zip,MAX_ZIP,sha(a));
        try{return heads(zip);}finally{Files.deleteIfExists(zip);}
    }
    static Map<String,byte[]> heads(Path zip) throws IOException {
        Map<String,byte[]> out=new LinkedHashMap<>();
        try(ZipFile z=new ZipFile(zip.toFile())){
            for(ZipEntry e:Collections.list(z.entries())){
                if(e.isDirectory())continue;
                if(isModManifest(e.getName()))return null;
                if(kindOf(e.getName())==null||!safe(e.getName())||out.size()>=MAX_ENTRIES)continue;
                try(InputStream in=z.getInputStream(e)){out.put(e.getName(),in.readNBytes(HEAD));}
            }
        }
        return out;
    }
    /** A mod's ZIP has its mod.json in its one top folder (or, by hand, at the top). */
    private static boolean isModManifest(String name){
        String[] parts=name.split("/");
        return parts[parts.length-1].equals("mod.json")&&parts.length<=2;
    }
    private static boolean safe(String name){
        if(name.isEmpty()||name.startsWith("/")||name.indexOf('\\')>=0||name.indexOf(':')>=0)return false;
        for(String p:name.split("/"))if(p.isEmpty()||p.equals(".")||p.equals("..")||p.startsWith("."))return false;
        return true;
    }
    private String readManifest(Map<String,Object> a,boolean live){
        Path kept=cache.resolve(id(a)+".manifest.json");
        try{if(Files.isRegularFile(kept))return Files.readString(kept,StandardCharsets.UTF_8);}catch(IOException unreadable){}
        if(!live)return null;
        long size=a.get("size") instanceof Number n?n.longValue():0;
        if(size<=0||size>1_000_000)return null;
        try{
            Files.createDirectories(cache);
            GitHub.download(str(a,"browser_download_url"),kept,1_000_000,sha(a));
            return Files.readString(kept,StandardCharsets.UTF_8);
        }catch(IOException|RuntimeException unread){return null;}
    }
    private void prune(Set<Long> keep){
        if(!Files.isDirectory(cache))return;
        Pattern p=Pattern.compile("(\\d+)\\..*");
        try(Stream<Path> s=Files.list(cache)){
            for(Path f:s.toList()){
                var m=p.matcher(f.getFileName().toString());
                if(m.matches()&&!keep.contains(Long.parseLong(m.group(1))))Files.deleteIfExists(f);
            }
        }catch(IOException|RuntimeException ignored){}
    }

    // ---- what is installed ------------------------------------------------------------------------

    /** A device file Patchbay installed: its full path ({@code <folder>/<source's subfolder>/<file>}), where it came from
     *  ({@code repo}, or {@value #LINK} with its {@code url}), the version (the release's tag), the file's SHA-256,
     *  the asset it came from and GitHub's checksum of that asset, and its key. */
    record Record(Path file,String repo,String url,String version,String sha256,long asset,String assetDigest,String key){
        /** Installed from a link or a file: no updates. */
        boolean link(){return LINK.equals(repo)||FILE.equals(repo);}
        boolean fromFile(){return FILE.equals(repo);}
        String from(){return fromFile()?"Installed from a file":"Installed from a link";}
        /** The folder its source's subfolder is in. */
        Path base(){return file.getParent().getParent();}
        /** The kind as Device Folders names it: "device", "module" or "modulator". */
        String kind(){return kindOf(file.getFileName().toString()).toLowerCase(Locale.ROOT);}
        Record at(Path place){return new Record(place,repo,url,version,sha256,asset,assetDigest,key);}
    }
    void load(){
        installed.clear();made.clear();
        try{
            if(Files.isRegularFile(records))
                for(var e:SimpleJson.object(SimpleJson.parse(Files.readString(records,StandardCharsets.UTF_8))).entrySet()){
                    if(e.getKey().equals("folders")&&e.getValue() instanceof List<?> l){
                        for(Object o:l)if(o instanceof String s&&saved(s) instanceof Path p)made.add(p);
                    }else if(e.getValue() instanceof Map<?,?> raw&&saved(e.getKey()) instanceof Path file&&file.getNameCount()>1&&kindOf(file.getFileName().toString())!=null){
                        Map<String,Object> m=SimpleJson.object(raw);
                        Record r=new Record(file,str(m,"repo"),str(m,"url"),str(m,"version"),str(m,"sha256"),
                            m.get("asset") instanceof Number n?n.longValue():0,str(m,"asset_digest"),str(m,"key"));
                        // Only a file in its source's own subfolder is one Patchbay put there.
                        if(file.getParent().getFileName().toString().equals(subfolder(r.repo())))installed.put(file,r);
                    }
                }
        }catch(IOException|RuntimeException unreadable){/* none */}
    }
    /** A place in the record as a full path: absolute or {@code ${settings}/...} ({@link PortablePaths}), or relative to
     *  {@code devices/}; null when it can't be read as one, or leads out. */
    private Path saved(String place){
        try{
            Path p=place.startsWith("${")||Path.of(place).isAbsolute()?portable.resolve(place):root.toAbsolutePath().normalize().resolve(place).normalize();
            return p==null||p.getNameCount()<1?null:p;
        }catch(InvalidPathException bad){return null;}
    }
    Map<Path,Record> records(){return Map.copyOf(installed);}
    Record record(Path file){return installed.get(file.toAbsolutePath().normalize());}
    private void saveRecords() throws IOException {
        Map<String,Object> out=new LinkedHashMap<>();
        for(Record r:installed.values()){
            Map<String,Object> m=new LinkedHashMap<>();
            m.put("repo",r.repo());if(!r.url().isEmpty())m.put("url",r.url());
            m.put("version",r.version());m.put("sha256",r.sha256());m.put("asset",r.asset());m.put("asset_digest",r.assetDigest());m.put("key",r.key());
            out.put(portable.portable(r.file()),m);
        }
        if(!made.isEmpty())out.put("folders",made.stream().map(portable::portable).toList());
        write(records,out);
    }
    /** A source's subfolder in a save folder. */
    static String subfolder(String repo){return LINK.equals(repo)?"links":FILE.equals(repo)?"files":repo.replace('/','~');}
    private FolderListConfig config() throws IOException {
        FolderListConfig c=DeviceFoldersTool.config(mods);
        if(c==null)throw new IOException("Framework: Nitro Devices isn't installed");
        return c;
    }
    /** Where a device of this kind from {@code repo} goes now. Refused while the folder chosen for the kind isn't there. */
    Path folderFor(String repo,String kind) throws IOException {
        String k=kind.toLowerCase(Locale.ROOT);
        FolderListConfig.Place p=config().place(k);
        if(!p.there())throw new IOException("the "+kind+"s folder ("+p.shown()+") isn't there. Reconnect it, or choose another in Settings › Device folders");
        return p.folder().resolve(subfolder(repo));
    }

    /** How a recorded file is now. {@code SAME}: as installed. {@code CHANGED}: not as installed, or behind a link: never
     *  touched. {@code GONE}: deleted. {@code AWAY}: the folder it is in isn't there (a drive not connected). */
    enum State{SAME,CHANGED,GONE,AWAY}
    State state(Record r){
        if(!Files.isDirectory(r.base()))return r.file().startsWith(settings)?State.GONE:State.AWAY;
        if(!Files.exists(r.file(),LinkOption.NOFOLLOW_LINKS))return State.GONE;
        try{return plain(r.file())&&GitHub.sha256(r.file()).equalsIgnoreCase(r.sha256())?State.SAME:State.CHANGED;}
        catch(IOException unreadable){return State.CHANGED;}
    }
    /** Whether {@code file} is a file itself, in a subfolder that is really in its folder (neither is a link or junction). */
    private static boolean plain(Path file) throws IOException {
        return Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&inPlace(file.getParent());
    }
    private static boolean inPlace(Path sub) throws IOException {
        Path real=sub.toRealPath();
        return sub.getParent().toRealPath().equals(real.getParent())&&real.getFileName().toString().equalsIgnoreCase(sub.getFileName().toString());
    }
    private static boolean same(Path a,Path b){
        try{return Files.isSameFile(a,b);}catch(IOException notThere){return a.equals(b);}
    }

    /** One device file in Device Folders, in the order Nitro Devices reads them. {@code record}: Patchbay's record
     *  of it (null for the user's own); {@code skipped}: why Nitro Devices leaves it out (null when it is used). */
    record Found(Path file,Path folder,Meta meta,Record record,String skipped){
        String key(){return Devices.key(meta,file.getFileName().toString());}
    }
    /**
     * The device files in the folders listed in Device Folders ({@code folders}, in their order, read to full paths):
     * each file's header, and which copies Nitro Devices leaves out (the first of a UUID, then of a kind and name,
     * wins). Subfolders are read, except those starting with a dot and auto-backups, as Bitwig does.
     */
    List<Found> scan(List<Path> folders){
        List<Found> out=new ArrayList<>();
        Set<Path> seen=new HashSet<>();
        Map<String,Path> byKey=new HashMap<>(),byName=new HashMap<>();
        for(Path folder:folders){
            if(!Files.isDirectory(folder))continue;
            List<Path> files=new ArrayList<>();
            try{
                Files.walkFileTree(folder,EnumSet.of(FileVisitOption.FOLLOW_LINKS),8,new SimpleFileVisitor<>(){
                    @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes attrs){
                        String n=dir.equals(folder)||dir.getFileName()==null?"":dir.getFileName().toString();
                        return n.startsWith(".")||n.equals("auto-backups")?FileVisitResult.SKIP_SUBTREE:FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs){
                        if(kindOf(file.getFileName().toString())!=null)files.add(file);
                        return seen.size()+files.size()>=MAX_SCAN?FileVisitResult.TERMINATE:FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFileFailed(Path file,IOException exc){return FileVisitResult.CONTINUE;}
                });
            }catch(IOException unreadable){continue;}
            files.sort(Comparator.comparing(Path::toString));
            for(Path f:files){
                Path abs=f.toAbsolutePath().normalize();
                if(!seen.add(abs))continue;
                Meta m=read(f);
                if(m==null)continue;
                String name=m.kind()+"/"+baseName(f.getFileName().toString()).toLowerCase(Locale.ROOT);
                String skipped=null;
                Path first=m.uuid()==null?null:byKey.get(m.uuid());
                if(first!=null)skipped="the same device as "+first;
                else if(byName.containsKey(name))skipped="another "+m.kind().toLowerCase(Locale.ROOT)+" is named "+baseName(f.getFileName().toString())+" ("+byName.get(name)+")";
                if(skipped==null){if(m.uuid()!=null)byKey.put(m.uuid(),abs);byName.put(name,abs);}
                out.add(new Found(abs,folder,m,record(abs),skipped));
            }
            if(seen.size()>=MAX_SCAN)break;
        }
        return out;
    }

    // ---- the rows of Devices › Available --------------------------------------------------------

    enum Kind{INSTALL,UPDATE,INSTALLED,REPLACE,YOURS,NEEDS,UNAVAILABLE}
    record Row(Offering offering,Kind kind,String status){
        boolean installable(){return kind==Kind.INSTALL||kind==Kind.UPDATE||kind==Kind.REPLACE;}
    }
    /** Whether {@code o} is a later copy than the one {@code r} records: a later version, or, when versions can't
     *  be compared, another file (GitHub's checksum of the asset, else the asset). */
    static boolean newer(Offering o,Record r){
        if(isVersion(o.version())&&isVersion(r.version()))return Sources.newer(o.version(),r.version());
        if(o.digest()!=null&&!r.assetDigest().isEmpty())return !o.digest().equalsIgnoreCase(r.assetDigest());
        return o.asset()!=r.asset();
    }
    /**
     * Each offering against what is installed ({@code found}: Device Folders as read), the mods installed, and the
     * Bitwig installed ({@code bitwig}; null when not known). {@code nitro}: Nitro Devices is installed.
     */
    static List<Row> rows(Catalog c,List<Found> found,PackageInventory.Snapshot mods,String bitwig,boolean nitro){
        List<Row> out=new ArrayList<>();
        for(Offering o:c.offerings()){
            Found same=null;
            for(Found f:found)if(f.key().equals(o.key())&&(same==null||(f.record()!=null&&f.record().repo().equalsIgnoreCase(o.repo()))))same=f;
            String problem=problem(o,mods,bitwig,nitro);
            if(same!=null&&same.record()!=null&&same.record().repo().equalsIgnoreCase(o.repo())){
                Record r=same.record();
                if(newer(o,r))out.add(problem==null?new Row(o,Kind.UPDATE,"Update "+shown(r.version())+" → "+shown(o.version())):new Row(o,Kind.NEEDS,problem));
                else out.add(new Row(o,Kind.INSTALLED,"Installed"));
                continue;
            }
            if(same!=null&&same.record()==null){out.add(new Row(o,Kind.YOURS,"Non-Patchbay Install"));continue;}
            if(problem!=null){out.add(new Row(o,problem.startsWith("Not available")?Kind.UNAVAILABLE:Kind.NEEDS,problem));continue;}
            if(same!=null)out.add(new Row(o,Kind.REPLACE,same.record().link()?same.record().from()+" · different copy":"Installed from "+same.record().repo()+" · different copy"));
            else out.add(new Row(o,Kind.INSTALL,"Not installed"));
        }
        return out;
    }
    static String shown(String version){return version.isEmpty()?"?":version;}
    private static String problem(Offering o,PackageInventory.Snapshot mods,String bitwig,boolean nitro){
        if(!nitro)return "Needs Framework: Nitro Devices";
        for(var req:o.extra().requires().entrySet()){
            PackageInventory.Entry have=mods.find(req.getKey());
            if(have==null||!Prerequisites.atLeast(have.version,req.getValue()))
                return "Needs "+(have!=null?have.name:req.getKey())+(req.getValue().isEmpty()?"":" "+req.getValue());
        }
        if(bitwig!=null){
            String b=release(bitwig);
            if(!o.extra().bitwigMin().isEmpty()&&!Prerequisites.atLeast(b,release(o.extra().bitwigMin())))return "Not available on Bitwig "+bitwig;
            if(!o.extra().bitwigMax().isEmpty()&&!Prerequisites.atLeast(release(o.extra().bitwigMax()),b))return "Not available on Bitwig "+bitwig;
            // Bitwig doesn't open a file saved by a later version of it.
            String made=release(o.meta().bitwig());
            if(!o.meta().bitwig().isEmpty()&&isVersion(made)&&minor(made)>minor(b))return "Needs Bitwig "+o.meta().bitwig().replaceAll("^(\\d+\\.\\d+).*","$1")+" or later";
        }
        return null;
    }
    /** "6.1" or "6.1.10 Beta 2" as a version Prerequisites compares ("6.1.0", "6.1.10"). */
    static String release(String v){
        var m=Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?").matcher(v==null?"":v);
        return m.find()?m.group(1)+"."+m.group(2)+"."+(m.group(3)==null?"0":m.group(3)):"";
    }
    private static long minor(String release){
        String[] p=release.split("\\.");
        try{return Long.parseLong(p[0])*1000+Long.parseLong(p[1]);}catch(RuntimeException bad){return 0;}
    }

    // ---- installing ----------------------------------------------------------------------------

    /** Downloads (once per asset in {@code fetched}) and installs one offering into the folder for its kind, replacing
     *  the copy installed before (also one from a link or another source: {@code replacing}). */
    Installed install(Offering o,Map<Long,Path> fetched,Found replacing,java.util.function.LongConsumer progress) throws IOException {
        Path folder=folderFor(o.repo(),o.meta().kind()); // first: refused before anything is downloaded
        Path asset=fetched.get(o.asset());
        if(asset==null){
            Files.createDirectories(cache);
            asset=cache.resolve(o.asset()+(o.path().isEmpty()?".file":".zip"));
            if(!Files.isRegularFile(asset)){
                if(o.size()>(o.path().isEmpty()?MAX_FILE:MAX_ZIP))throw new IOException("it is too large");
                if(o.url().isEmpty())throw new IOException("GitHub gives no address for it");
                GitHub.download(o.url(),asset,o.path().isEmpty()?MAX_FILE:MAX_ZIP,o.digest(),progress);
            }
            fetched.put(o.asset(),asset);
        }
        byte[] bytes;
        if(o.path().isEmpty())bytes=Files.readAllBytes(asset);
        else try(ZipFile z=new ZipFile(asset.toFile())){
            ZipEntry e=z.getEntry(o.path());
            if(e==null)throw new IOException(o.path()+" isn't in "+o.assetName());
            if(e.getSize()>MAX_FILE)throw new IOException("it is too large");
            try(InputStream in=z.getInputStream(e)){bytes=in.readNBytes((int)MAX_FILE+1);}
            if(bytes.length>MAX_FILE)throw new IOException("it is too large");
        }
        if(read(Arrays.copyOf(bytes,Math.min(HEAD,bytes.length)),o.file())==null)throw new IOException(o.file()+" isn't a Bitwig device file");
        if(installed.get(folder.resolve(o.file()).normalize()) instanceof Record there&&there.asset()==o.asset()&&!there.key().equals(o.key()))
            throw new IOException(o.assetName()+" has another device file named "+o.file()+", which is installed");
        // The copies it replaces: any from this source (also in another folder), or the one from a link or another source.
        Plan p=plan(o.repo(),o.file(),bytes,r->r.key().equals(o.key())&&(r.repo().equalsIgnoreCase(o.repo())||(replacing!=null&&r.equals(replacing.record()))));
        put(p,new Record(p.target(),o.repo(),"",o.version(),sha(bytes),o.asset(),o.digest()==null?"":o.digest(),o.key()));
        return new Installed(p.target(),p.notes());
    }
    /** What an install did: the file, and what the user should know (a copy that stays elsewhere). */
    record Installed(Path file,List<String> notes){}

    /** One file to install, checked: nothing is written until every file of a ZIP has one. {@code replaced}: the records
     *  that go, with their files. */
    private record Plan(Path target,byte[] bytes,Meta meta,String key,List<Record> replaced,List<String> notes){}
    private Plan plan(String origin,String file,byte[] bytes,java.util.function.Predicate<Record> replaces) throws IOException {
        Meta m=read(Arrays.copyOf(bytes,Math.min(HEAD,bytes.length)),file);
        Path folder=folderFor(origin,m.kind()),target=folder.resolve(file).normalize();
        if(!folder.equals(target.getParent()))throw new IOException("its name isn't a safe file name");
        if(Files.exists(folder,LinkOption.NOFOLLOW_LINKS)&&!(Files.isDirectory(folder)&&inPlace(folder)))throw new IOException(folder+" is a link to another place, or isn't a folder");
        List<Record> replaced=new ArrayList<>();List<String> notes=new ArrayList<>();
        for(Record r:installed.values()){
            boolean here=r.file().equals(target);
            if(!here&&!replaces.test(r))continue;
            State s=state(r);
            // An install that was interrupted after writing the file: it is already this one.
            if(s==State.CHANGED&&here&&holds(target,bytes))s=State.SAME;
            if(s==State.CHANGED)throw new IOException(r.file()+" was changed after "+AppText.NAME+" installed it, so it stays as it is. Move it elsewhere to install this one");
            if(s==State.AWAY)notes.add("An earlier copy stays in "+r.file().getParent()+", which isn't there now");
            else replaced.add(r);
        }
        if(!installed.containsKey(target)&&Files.exists(target,LinkOption.NOFOLLOW_LINKS)&&!holds(target,bytes))
            throw new IOException(target+" is already there and "+AppText.NAME+" didn't install it, so it stays as it is. Move it elsewhere to install this one");
        return new Plan(target,bytes,m,key(m,file),replaced,notes);
    }
    private static boolean holds(Path file,byte[] bytes) throws IOException {
        return plain(file)&&Files.size(file)==bytes.length&&Arrays.equals(Files.readAllBytes(file),bytes);
    }
    /** Writes the file and its record, then deletes the copies it replaces: stopped at any point, one copy is there. */
    private void put(Plan p,Record r) throws IOException {
        place(p.target(),p.bytes());
        installed.put(p.target(),r);
        saveRecords();
        for(Record old:p.replaced()){
            if(old.file().equals(p.target()))continue;
            try{if(state(old)==State.SAME&&!same(old.file(),p.target()))Files.delete(old.file());}
            catch(IOException kept){p.notes().add("The earlier copy "+old.file()+" couldn't be deleted");continue;}
            installed.remove(old.file());
            tidy(old.file().getParent());
            saveRecords();
        }
    }
    /** Writes a file into a source's subfolder, making only that (and the framework's own folders in the settings
     *  folder, never a chosen folder that isn't there), and reads it back. */
    private void place(Path target,byte[] bytes) throws IOException {
        Path folder=target.getParent(),base=folder.getParent();
        if(base.startsWith(settings))Files.createDirectories(base);
        if(!Files.exists(folder,LinkOption.NOFOLLOW_LINKS)){Files.createDirectory(folder);made.add(folder);saveRecords();}
        if(!inPlace(folder))throw new IOException(folder+" is a link to another place");
        Path tmp=folder.resolve(".patchbay-"+UUID.randomUUID()+".tmp");
        try{
            Files.write(tmp,bytes,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            if(!GitHub.sha256(tmp).equals(sha(bytes)))throw new IOException("the copy in "+folder+" doesn't match");
            try{Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException plain){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    private static String sha(byte[] bytes){
        try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(java.security.NoSuchAlgorithmException never){throw new IllegalStateException(never);}
    }
    /** Deletes a device Patchbay installed, and its record; refused when the file was changed since, or its folder isn't
     *  there. Its subfolder goes when Patchbay made it and nothing is left in it. */
    void remove(Record r) throws IOException {
        State s=state(r);
        if(s==State.CHANGED)throw new IOException(r.file()+" was changed after "+AppText.NAME+" installed it, so it stays. Delete it yourself if you don't want it");
        if(s==State.AWAY)throw new IOException(r.base()+" isn't there now. Reconnect it first");
        if(s==State.SAME)Files.delete(r.file());
        installed.remove(r.file());
        tidy(r.file().getParent());
        saveRecords();
    }
    private void tidy(Path folder){
        Path f=folder.toAbsolutePath().normalize(),own=root.toAbsolutePath().normalize();
        if(!made.contains(f)&&!own.equals(f.getParent()))return;
        try{
            if(Files.isDirectory(f,LinkOption.NOFOLLOW_LINKS)){
                if(!inPlace(f))return;
                try(Stream<Path> s=Files.list(f)){if(s.findAny().isPresent())return;}
                // One the user listed stays, empty: a listed folder that isn't there blocks Load.
                if(!own.equals(f.getParent())){FolderListConfig c=config();for(String entry:c.read())if(c.names(entry,f))return;}
                Files.delete(f);
            }else if(Files.exists(f,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(f.getParent()))return;
            made.remove(f);
        }catch(IOException kept){/* an empty folder stays */}
    }

    // ---- another save folder ----------------------------------------------------------------------

    /** What choosing another folder left to say: {@code movable}, the installed devices of the kind that are in other
     *  folders; {@code away}, those in a folder that isn't there now; {@code kept}, a folder used before is still checked,
     *  as it holds devices; {@code loads}, everything movable still loads where it is. */
    record FolderChange(Path folder,List<Record> movable,List<Record> away,boolean kept,boolean loads){}
    /**
     * Makes {@code folder} the folder for {@code kind} (null: the framework's own again). Nothing stops loading: a folder
     * that would no longer be scanned and holds devices (installed, made with mods or the user's own) joins the additional
     * folders. Moving the installed ones is the user's choice ({@link #move}).
     */
    FolderChange choose(String kind,Path folder) throws IOException {
        FolderListConfig c=config();
        Path own=c.ownFolder(kind),to=folder==null?own:folder.toAbsolutePath().normalize();
        if(!to.equals(own)&&!Files.isDirectory(to))throw new IOException(to+" isn't there");
        List<Path> was=c.scanned();
        c.target(kind,to.equals(own)?null:to);
        // The same folder by another path (a link, a mapped drive): the records follow it, nothing moves.
        for(Record r:List.copyOf(installed.values()))
            if(r.kind().equals(kind)&&!r.base().equals(to)&&state(r)==State.SAME&&same(r.base(),to)){
                Record now=r.at(to.resolve(subfolder(r.repo())).resolve(r.file().getFileName()));
                installed.remove(r.file());installed.put(now.file(),now);
                if(made.remove(r.file().getParent()))made.add(now.file().getParent());
                saveRecords();
            }
        List<Path> now=c.scanned();
        boolean kept=false;
        for(Path f:was)if(alone(f,now)){c.keep(f);kept=true;}
        prune();
        List<Record> movable=movable(kind,to);
        return new FolderChange(to,movable,installed.values().stream().filter(r->r.kind().equals(kind)&&!r.base().equals(to)&&state(r)==State.AWAY).toList(),kept,loads(movable));
    }
    /** Whether all of these are in folders that are scanned. */
    boolean loads(List<Record> devices) throws IOException {
        List<Path> now=config().scanned();
        return devices.stream().allMatch(r->under(r.file(),now));
    }
    /** Whether {@code folder} holds a device file that none of {@code others} covers: looked for as the framework scans,
     *  and taken to be so when the disk takes too long. */
    private static boolean alone(Path folder,List<Path> others){
        if(!Files.isDirectory(folder)||under(folder,others))return false;
        long deadline=System.nanoTime()+10_000_000_000L;
        boolean[] found={false};
        try{
            Files.walkFileTree(folder,EnumSet.of(FileVisitOption.FOLLOW_LINKS),32,new SimpleFileVisitor<>(){
                @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes attrs){
                    String n=dir.equals(folder)||dir.getFileName()==null?"":dir.getFileName().toString();
                    if(System.nanoTime()>deadline){found[0]=true;return FileVisitResult.TERMINATE;}
                    return n.startsWith(".")||n.equals("auto-backups")||!dir.equals(folder)&&under(dir,others)?FileVisitResult.SKIP_SUBTREE:FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs){
                    if(kindOf(file.getFileName().toString())!=null&&attrs.isRegularFile())found[0]=true;
                    return found[0]?FileVisitResult.TERMINATE:FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path file,IOException exc){return FileVisitResult.CONTINUE;}
            });
        }catch(IOException unreadable){return true;}
        return found[0];
    }
    private static boolean under(Path file,List<Path> folders){
        Path real;try{real=file.toRealPath();}catch(IOException gone){real=file;}
        for(Path f:folders){
            if(file.startsWith(f))return true;
            try{if(real.startsWith(f.toRealPath()))return true;}catch(IOException gone){}
        }
        return false;
    }
    /** The installed devices of a kind that aren't in {@code folder}, as installed: the ones {@link #move} can take there. */
    List<Record> movable(String kind,Path folder){
        return installed.values().stream().filter(r->r.kind().equals(kind)&&!r.base().equals(folder)&&state(r)==State.SAME).toList();
    }
    /** What {@link #move} did: how many went, and what stayed and why. */
    record Moved(int moved,List<String> stayed){}
    /** Moves installed devices to the folder set for their kind. Each is copied, read back and recorded before the
     *  original is deleted, so stopping part-way leaves every device in one place or both. */
    Moved move(List<Record> devices) throws IOException {
        int moved=0;List<String> stayed=new ArrayList<>();
        for(Record r:devices){
            try{
                if(!r.equals(installed.get(r.file()))||state(r)!=State.SAME)throw new IOException("it was changed");
                Path target=folderFor(r.repo(),r.kind()).resolve(r.file().getFileName());
                if(target.equals(r.file()))continue;
                byte[] bytes=Files.readAllBytes(r.file());
                if(!sha(bytes).equalsIgnoreCase(r.sha256()))throw new IOException("it was changed");
                if(!Files.exists(target,LinkOption.NOFOLLOW_LINKS))place(target,bytes);
                else if(!holds(target,bytes))throw new IOException("another file is already at "+target);
                installed.put(target,r.at(target));
                saveRecords();
                if(!same(r.file(),target))Files.delete(r.file());
                installed.remove(r.file());
                tidy(r.file().getParent());
                saveRecords();
                moved++;
            }catch(IOException ex){stayed.add(r.file()+" stays: "+(ex instanceof AccessDeniedException?"no access to "+ex.getMessage():ex.getMessage()));}
        }
        prune();
        return new Moved(moved,stayed);
    }
    /** Takes out of the additional folders what Patchbay put there and no longer needs: a folder used before with no device
     *  left that only it brings (moved, removed, or covered by a save folder again), and a subfolder of {@code devices/}
     *  that is gone. An entry the user added stays. */
    void prune() throws IOException {
        FolderListConfig c=config();
        Path own=root.toAbsolutePath().normalize();
        List<String> kept=c.kept();
        for(String entry:c.read()){
            String full=c.absolute(entry);
            if(full==null)continue;
            Path p;try{p=Path.of(full).toAbsolutePath().normalize();}catch(InvalidPathException bad){continue;}
            boolean there=Files.isDirectory(p);
            if(!there&&p.startsWith(own)||kept.contains(entry)&&(there?!alone(p,c.folders(entry)):p.startsWith(settings)))DeviceFoldersTool.remove(c,entry);
        }
    }

    /** What Install from Link… or File… did: the devices installed (their names), and what the user should know. */
    record LinkResult(List<String> installed,List<String> notes){}
    /**
     * Install from Link…: a device file's address, a GitHub file page (read as its raw file), or a ZIP of device
     * files. Downloaded whole (at most {@value #MAX_ZIP} bytes), then refused unless every device file in it is a
     * real one that can be put in place; a ZIP with a mod.json is a mod (Mods › Install from Link…). Each goes in its
     * kind's folder, in {@code links}; a device
     * installed from a link before (same UUID, or same file) is replaced. Links have no updates.
     */
    LinkResult installLink(String pasted) throws IOException {
        String url=GitHub.fileLink(pasted);
        URI u;
        try{u=URI.create(url);}catch(IllegalArgumentException bad){throw new IOException("that isn't a web address");}
        // GitHub.download takes HTTPS only (plain HTTP from this computer, for the offline tests).
        if(u.getScheme()==null||u.getHost()==null)throw new IOException("that isn't a web address");
        Files.createDirectories(root);
        Path tmp=root.resolve(".link.download");
        try{
            GitHub.download(url,tmp,MAX_ZIP,null);
            String last=u.getPath()==null?"":u.getPath().substring(u.getPath().lastIndexOf('/')+1);
            return installFrom(tmp,URLDecoder.decode(last,StandardCharsets.UTF_8),LINK,url);
        }finally{Files.deleteIfExists(tmp);}
    }
    /** Install from File…: a device file or a ZIP of device files on this computer, checked as a link's is; it goes
     *  in its kind's folder, in {@code files}, has no updates, and one installed from a file before is replaced. */
    LinkResult installFile(Path file) throws IOException {
        if(Files.size(file)>MAX_ZIP)throw new IOException("it is too large");
        return installFrom(file,file.getFileName().toString(),FILE,file.toAbsolutePath().toString());
    }
    private LinkResult installFrom(Path tmp,String last,String origin,String url) throws IOException {
        {
            byte[] head;
            try(InputStream in=Files.newInputStream(tmp)){head=in.readNBytes(HEAD);}
            Map<String,byte[]> files=new LinkedHashMap<>();
            if(head.length>=4&&head[0]=='B'&&head[1]=='t'&&head[2]=='W'&&head[3]=='g'){
                if(kindOf(last)==null)throw new IOException("the address doesn't end in a device file's name (.bwdevice, .bwmodule or .bwmodulator)");
                if(read(head,last)==null)throw new IOException(last+" isn't a Bitwig device file");
                if(Files.size(tmp)>MAX_FILE)throw new IOException("it is too large");
                files.put(safeName(last),Files.readAllBytes(tmp));
            }else if(head.length>=4&&head[0]=='P'&&head[1]=='K'){
                try(ZipFile z=new ZipFile(tmp.toFile())){
                    List<ZipEntry> devices=new ArrayList<>();
                    for(ZipEntry e:Collections.list(z.entries())){
                        if(e.isDirectory())continue;
                        if(isModManifest(e.getName()))throw new IOException("it is a mod: install it on Mods");
                        if(kindOf(e.getName())!=null){
                            if(!safe(e.getName()))throw new IOException("it has an unsafe path ("+e.getName()+")");
                            devices.add(e);
                        }
                    }
                    if(devices.isEmpty())throw new IOException("the ZIP has no device files");
                    Set<String> seen=new HashSet<>();
                    for(ZipEntry e:devices){
                        String name=e.getName().substring(e.getName().lastIndexOf('/')+1);
                        if(e.getSize()>MAX_FILE)throw new IOException(name+" is too large");
                        byte[] b;try(InputStream in=z.getInputStream(e)){b=in.readNBytes((int)MAX_FILE+1);}
                        if(b.length>MAX_FILE)throw new IOException(name+" is too large");
                        if(read(Arrays.copyOf(b,Math.min(HEAD,b.length)),name)==null)throw new IOException(name+" isn't a Bitwig device file");
                        files.put(safeName(name),b);
                        if(!seen.add(name.toLowerCase(Locale.ROOT)))throw new IOException("it has two device files named "+name);
                    }
                }catch(java.util.zip.ZipException bad){throw new IOException("the ZIP can't be read");}
            }else throw new IOException("it isn't a device file or a ZIP of device files");
            List<Plan> plans=new ArrayList<>();
            for(var e:files.entrySet()){
                String key=key(read(Arrays.copyOf(e.getValue(),Math.min(HEAD,e.getValue().length)),e.getKey()),e.getKey());
                plans.add(plan(origin,e.getKey(),e.getValue(),r->r.link()&&r.key().equals(key)));
            }
            List<String> names=new ArrayList<>(),notes=new ArrayList<>();
            for(Plan p:plans){
                put(p,new Record(p.target(),origin,url,"",sha(p.bytes()),0,"",p.key()));
                names.add(p.meta().name());notes.addAll(p.notes());
            }
            return new LinkResult(names,notes);
        }
    }
    private static String safeName(String name) throws IOException {
        if(name.isEmpty()||name.startsWith(".")||name.contains("/")||name.contains("\\")||name.contains(":"))throw new IOException("\""+name+"\" isn't a safe file name");
        return name;
    }

    private static void write(Path file,byte[] bytes) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=file.resolveSibling(file.getFileName()+".tmp");
        Files.write(tmp,bytes);
        Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    private static void write(Path file,Object json) throws IOException {
        write(file,(SimpleJson.write(json)+"\n").getBytes(StandardCharsets.UTF_8));
    }
    private static String str(Map<String,Object> m,String key){return m.get(key) instanceof String s?s:"";}
}
