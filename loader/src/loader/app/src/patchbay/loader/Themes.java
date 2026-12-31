package patchbay.loader;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Themes, font sets and icon sets for Framework: Themes, from the same GitHub sources as mods and devices, from
 * links and from files on this computer. What each is follows the framework's own rules: a theme is a {@code .bte}
 * file, or a folder with one {@code .bte} file (or a {@code mod.json} naming its files); a folder with no
 * {@code .bte} is a font set with a {@code fonts.properties} and an icon set with an {@code overlays/} folder.
 * Loose font files (in a release, a ZIP or chosen on this computer) become a font set: Patchbay sorts them into
 * Bitwig's font families by their weight names, the user changes that, and Patchbay writes the
 * {@code fonts.properties}.
 *
 * <p>A source's releases are read as for devices: the tag is the version, and when it isn't one, GitHub's
 * checksum of a changed asset tells an update. A ZIP's list of files (and any {@code mod.json} in it) is read
 * without downloading it. Every theme, font set and icon set is checked before it is installed: the
 * {@code .bte} must hold only colours, comments and the Gradient flag; fonts must be TrueType or OpenType files
 * that can be read; an icon set must hold icons or images. Anything else is refused.
 *
 * <p>Installed ones go in the components folder (Framework: Themes' first theme folder unless the user removed
 * it), each as {@code <name>.bte} or {@code <name>/}, and each one's source, version and checksum in the settings
 * folder's {@code themes/installed.json}. Patchbay never chooses one: that stays in Bitwig's Settings.
 */
final class Themes {
    enum Part{
        THEME("Theme"),FONTS("Font set"),ICONS("Icon set");
        final String label;
        Part(String label){this.label=label;}
    }
    static final String FRAMEWORK="bte-theme-loader";
    static final String MANIFEST="patchbay-themes.json";
    static final String LINK="link",FILE="file";
    static final List<String> FONT_EXTENSIONS=List.of(".ttf",".otf",".ttc");
    /** Bitwig's font families, as fonts.properties names them. */
    static final List<String> FAMILIES=List.of("Light","Regular","Medium","Semibold","Italic","Numbers","Code");
    static final long MAX_FILE=50_000_000L,MAX_ZIP=200_000_000L,MAX_ITEM=200_000_000L;
    static final int MAX_FILES=5000;
    private static final Pattern LICENCE=Pattern.compile("(?i)^(licen[cs]e|copying|ofl|notice)([._-].*)?$|.*\\b(licen[cs]e|ofl)\\b.*\\.(txt|md)$");

    // ---- what a package holds ------------------------------------------------------------------

    /**
     * One theme, font set or icon set in a package. {@code path}: its folder in the ZIP (ending in "/", "" for a
     * ZIP whose top is the item), its {@code .bte} in the ZIP, or "" for a loose asset; {@code folder}: whether it
     * is a folder; {@code fonts}: for loose font files, the files (in the ZIP, or the release's asset names),
     * empty otherwise; {@code licences}: licence files that go with loose fonts; {@code author} and
     * {@code description}: from its mod.json, or "".
     */
    record Item(String name,String path,boolean folder,Set<Part> parts,List<String> fonts,List<String> licences,String author,String description){
        Item(String name,String path,boolean folder,Set<Part> parts,List<String> fonts,List<String> licences){this(name,path,folder,parts,fonts,licences,"","");}
        Item with(String author,String description){return new Item(name,path,folder,parts,fonts,licences,author,description);}
        boolean loose(){return !fonts.isEmpty();}
        String key(){return name.toLowerCase(Locale.ROOT);}
        Part main(){return parts.contains(Part.THEME)?Part.THEME:parts.contains(Part.FONTS)?Part.FONTS:Part.ICONS;}
        Map<String,Object> json(){
            Map<String,Object> m=new LinkedHashMap<>();
            m.put("name",name);m.put("path",path);m.put("folder",folder);
            m.put("parts",parts.stream().map(Enum::name).toList());m.put("fonts",fonts);m.put("licences",licences);
            if(!author.isEmpty())m.put("author",author);
            if(!description.isEmpty())m.put("description",description);
            return m;
        }
        static Item of(Map<String,Object> m){
            Set<Part> parts=EnumSet.noneOf(Part.class);
            for(Object p:list(m.get("parts")))try{parts.add(Part.valueOf(String.valueOf(p)));}catch(IllegalArgumentException ignored){}
            if(parts.isEmpty())return null;
            return new Item(str(m,"name"),str(m,"path"),Boolean.TRUE.equals(m.get("folder")),Collections.unmodifiableSet(parts),
                list(m.get("fonts")).stream().map(String::valueOf).toList(),list(m.get("licences")).stream().map(String::valueOf).toList(),
                str(m,"author"),str(m,"description"));
        }
    }
    /** What a ZIP's list of files holds; {@code mod}: it is a mod (refused here). */
    record Contents(List<Item> items,boolean mod,List<String> refused){}

    static boolean isBte(String file){return file.toLowerCase(Locale.ROOT).endsWith(".bte")&&file.length()>4;}
    static boolean isFont(String file){String f=file.toLowerCase(Locale.ROOT);return FONT_EXTENSIONS.stream().anyMatch(f::endsWith);}
    static boolean isLicence(String file){return LICENCE.matcher(last(file)).matches();}
    static String last(String path){String p=path.endsWith("/")?path.substring(0,path.length()-1):path;return p.substring(p.lastIndexOf('/')+1);}
    static String base(String file){String n=last(file);int dot=n.lastIndexOf('.');return dot>0?n.substring(0,dot):n;}

    /**
     * Sorts a ZIP's files into themes, font sets and icon sets by the framework's rules. A folder with a theme's
     * {@code mod.json} is one item (the outermost such folder). Otherwise the innermost folders decide: a folder with
     * one {@code .bte}, a {@code fonts.properties} or an {@code overlays/} folder is one item, unless a folder inside
     * it is one (then it is a folder of themes, as a theme folder is). What is inside an item is its own. A
     * {@code .bte} outside any item is a theme of its own; loose font files are a font set, one per folder.
     * {@code read} gives a small file's bytes (a mod.json); {@code top} names an item that is the whole ZIP. A ZIP with
     * a mod's mod.json is a mod.
     */
    static Contents items(List<String> names,java.util.function.Function<String,byte[]> read,String top){
        List<String> files=new ArrayList<>();
        for(String n:names)if(!n.endsWith("/")&&safe(n))files.add(n);
        Comparator<String> depth=Comparator.comparingInt((String d)->d.isEmpty()?0:d.split("/").length).thenComparing(d->d);
        Set<String> dirs=new TreeSet<>(depth);
        dirs.add("");
        for(String f:files)for(int i=f.indexOf('/');i>=0;i=f.indexOf('/',i+1))dirs.add(f.substring(0,i+1));
        dirs.removeIf(d->d.contains("overlays/")||d.startsWith("__MACOSX"));
        List<String> taken=new ArrayList<>();List<Item> out=new ArrayList<>();List<String> refused=new ArrayList<>();
        // Manifests first, outermost first: what a mod.json's folder holds is its own.
        for(String d:dirs){
            if(taken.stream().anyMatch(d::startsWith)||!files.contains(d+"mod.json"))continue;
            Map<String,Object> m=manifest(read.apply(d+"mod.json"));
            boolean themeLike=files.stream().anyMatch(f->f.startsWith(d)&&(isBte(f)||f.equals(d+"fonts.properties")||f.startsWith(d+"overlays/")));
            if(m==null||!(m.get("component") instanceof Map<?,?>)){
                if(m!=null&&m.get("mod") instanceof Map<?,?>&&d.split("/").length<=1)return new Contents(List.of(),true,List.of());
                if(themeLike){refused.add(d+": its mod.json isn't a theme's");taken.add(d);}
                continue;
            }
            Map<String,Object> c=SimpleJson.object(m.get("component"));
            taken.add(d);
            if(!FRAMEWORK.equals(c.get("parent"))){refused.add(d+": its mod.json is for "+c.get("parent")+", not Framework: Themes");continue;}
            Map<String,Object> res=m.get("resources") instanceof Map<?,?> r?SimpleJson.object(r):Map.of();
            Set<Part> parts=EnumSet.noneOf(Part.class);
            String bte=resourcePath(res.get("theme")),ov=resourcePath(res.get("overlays"));
            if(bte!=null&&files.contains(d+bte))parts.add(Part.THEME);
            if(ov!=null&&files.stream().anyMatch(f->f.startsWith(d+ov.replaceAll("/*$","/"))))parts.add(Part.ICONS);
            if(files.contains(d+"fonts.properties"))parts.add(Part.FONTS);
            if(parts.isEmpty()){refused.add(d+": its mod.json names no theme file or overlays folder in it");continue;}
            String name=c.get("name") instanceof String n&&!n.isBlank()?n.strip():d.isEmpty()?top:last(d);
            out.add(new Item(name,d,true,Collections.unmodifiableSet(parts),List.of(),List.of(),text(c,"author"),text(c,"description")));
        }
        // Then the innermost folders first.
        List<String> inner=new ArrayList<>(dirs);Collections.reverse(inner);
        List<String> items=new ArrayList<>();
        for(String d:inner){
            if(taken.stream().anyMatch(d::startsWith))continue;
            if(items.stream().anyMatch(x->x.startsWith(d)))continue; // a folder of themes
            List<String> here=files.stream().filter(f->f.startsWith(d)&&f.indexOf('/',d.length())<0).toList();
            List<String> btes=here.stream().filter(Themes::isBte).toList();
            boolean props=here.contains(d+"fonts.properties");
            boolean overlays=files.stream().anyMatch(f->f.startsWith(d+"overlays/"));
            if(btes.size()>1){
                if(props||overlays){refused.add(d+": it holds more than one .bte file");items.add(d);}
                continue; // each .bte is a theme of its own, below
            }
            if(btes.size()==1||props||overlays){
                Set<Part> parts=EnumSet.noneOf(Part.class);
                if(btes.size()==1)parts.add(Part.THEME);
                if(props)parts.add(Part.FONTS);
                if(overlays)parts.add(Part.ICONS);
                items.add(d);
                out.add(new Item(d.isEmpty()?top:last(d),d,true,Collections.unmodifiableSet(parts),List.of(),List.of()));
            }
        }
        taken.addAll(items);
        Map<String,List<String>> fontDirs=new TreeMap<>();
        for(String f:files){
            if(taken.stream().anyMatch(f::startsWith)||f.startsWith("__MACOSX/"))continue;
            if(isBte(f))out.add(new Item(base(f),f,false,Set.of(Part.THEME),List.of(),List.of()));
            else if(isFont(f))fontDirs.computeIfAbsent(f.substring(0,f.lastIndexOf('/')+1),k->new ArrayList<>()).add(f);
        }
        // A family with a static/ (or ttf/, otf/) folder: its loose fonts above it are the variable ones, which Bitwig
        // draws at one weight only, so the static ones are the set.
        Set<String> fontFolders=Set.copyOf(fontDirs.keySet());
        fontDirs.keySet().removeIf(d->fontFolders.stream().anyMatch(x->!x.equals(d)&&x.startsWith(d)&&x.substring(d.length()).matches("(?i)(static|ttf|otf)/")));
        for(var e:fontDirs.entrySet()){
            String d=e.getKey();
            // A family's fonts are often in folders by style (static/, ttf/): the set is named after the folder above
            // them, and its licence is often there too.
            String name=d.isEmpty()?top:last(d);
            String up=null;
            if(name.matches("(?i)static|ttf|otf|fonts?|variable|webfonts?")){
                up=d.substring(0,d.length()-name.length()-1);
                name=up.isEmpty()?top:last(up);
            }
            String above=up;
            String family=familyName(e.getValue());
            if(family!=null)name=family;
            List<String> licences=files.stream().filter(f->isLicence(f)&&((f.startsWith(d)&&f.indexOf('/',d.length())<0)
                ||(above!=null&&f.startsWith(above)&&f.indexOf('/',above.length())<0))).toList();
            out.add(new Item(name,d,false,Set.of(Part.FONTS),List.copyOf(e.getValue()),licences));
        }
        return new Contents(out,false,refused);
    }
    private static String resourcePath(Object r){
        if(!(r instanceof Map<?,?> m)||!(m.get("path") instanceof String p)||p.isBlank())return null;
        String s=p.replace('\\','/');
        while(s.startsWith("./"))s=s.substring(2);
        return safe(s.replaceAll("/+$",""))?s:null;
    }
    private static Map<String,Object> manifest(byte[] json){
        if(json==null)return null;
        try{return SimpleJson.object(SimpleJson.parse(new String(json,StandardCharsets.UTF_8)));}catch(RuntimeException bad){return null;}
    }
    static boolean safe(String name){
        if(name.isEmpty()||name.startsWith("/")||name.indexOf('\\')>=0||name.indexOf(':')>=0)return false;
        for(String p:name.split("/"))if(p.isEmpty()||p.equals(".")||p.equals("..")||(p.startsWith(".")&&!p.equals(".gitkeep")))return false;
        return true;
    }

    // ---- the optional manifest ------------------------------------------------------------------

    /** What a release's {@value #MANIFEST} says about one theme, font set or icon set (by its name or its file's). */
    record Extra(String name,String description,String preview,Map<String,String> requires,Map<String,String> fonts,String author){
        static final Extra NONE=new Extra("","","",Map.of(),Map.of(),"");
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
                Map<String,String> fonts=new LinkedHashMap<>();
                if(m.get("fonts") instanceof Map<?,?> f)for(var x:f.entrySet())
                    if(x.getValue() instanceof String file)for(String fam:FAMILIES)if(fam.equalsIgnoreCase(String.valueOf(x.getKey())))fonts.put(fam,file);
                out.put(e.getKey().toLowerCase(Locale.ROOT),new Extra(str(m,"name"),str(m,"description"),str(m,"preview"),Map.copyOf(req),Map.copyOf(fonts),str(m,"author")));
            }
        }catch(RuntimeException unreadable){/* none */}
        return out;
    }

    // ---- what the sources offer -----------------------------------------------------------------

    record Asset(long id,String name,String url,long size,String digest){}
    /** One item a source's release offers, from one asset (a ZIP, a .bte) or, for loose font files, several. */
    record Offering(String repo,List<Asset> assets,Item item,String tag,String release,String releaseUrl,boolean prerelease,String notes,Extra extra){
        String name(){return item.name();}
        String key(){return item.key();}
        String version(){return Devices.Offering.version(tag);}
        /** Who made it and what it is: the release's manifest first, then its mod.json. */
        String author(){return !extra.author().isBlank()?extra.author().strip():item.author();}
        String description(){return !extra.description().isBlank()?extra.description().strip():item.description();}
        Asset asset(){return assets.get(0);}
        /** GitHub's checksums of its assets, together (null when GitHub gives none). */
        String digest(){
            StringBuilder b=new StringBuilder();
            for(Asset a:assets){if(a.digest()==null)return null;b.append(b.length()==0?"":",").append(a.digest());}
            return b.toString();
        }
        String ids(){StringBuilder b=new StringBuilder();for(Asset a:assets)b.append(b.length()==0?"":",").append(a.id());return b.toString();}
    }
    record Catalog(List<Offering> offerings,Map<String,Integer> counts){
        static final Catalog EMPTY=new Catalog(List.of(),Map.of());
    }

    final Path root,records,cache;
    private final Sources sources;
    private final PortablePaths paths;
    private final Path settingsFile;
    private final Map<String,Record> installed=new TreeMap<>();

    Themes(BmlPaths bml,Sources sources){
        this.sources=sources;
        root=bml.configDir.resolve("themes");records=root.resolve("installed.json");
        cache=sources.dir.resolve("themes");
        paths=PortablePaths.forMods(bml.mods);
        settingsFile=bml.modData(FRAMEWORK).resolve("settings.properties");
    }
    /** Where Patchbay installs them: the components folder. */
    Path components(){return paths.components();}

    /** Framework: Themes' theme folders, in its order: its saved list, else the components folder (its default). */
    List<Path> folders(){
        List<Path> out=new ArrayList<>();
        String saved=null;
        try{
            if(Files.isRegularFile(settingsFile)){
                Properties p=new Properties();
                p.load(new StringReader(Files.readString(settingsFile,StandardCharsets.UTF_8)));
                saved=p.getProperty("theme_folders");
            }
        }catch(IOException|RuntimeException unreadable){/* the default */}
        if(saved==null){out.add(components());return out;}
        for(String line:saved.split("\n")){
            Path p=paths.resolve(line);
            if(p!=null&&!out.contains(p))out.add(p);
        }
        return out;
    }

    /** The items the sources offer, as {@link Devices#refresh} reads devices: each asset's files read once and kept. */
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
            String repoName=s.repo().substring(s.repo().indexOf('/')+1);
            for(Map<String,Object> r:Sources.releases(all,s.prereleases())){
                List<Map<String,Object>> assets=new ArrayList<>();
                for(Object a:r.get("assets") instanceof List<?> l?l:List.of())if(a instanceof Map<?,?> m&&m.get("id") instanceof Number)assets.add(SimpleJson.object(m));
                Map<String,Extra> extras=Map.of();
                for(Map<String,Object> a:assets)if(MANIFEST.equalsIgnoreCase(str(a,"name"))){
                    keep.add(id(a));
                    String json=readManifest(a,live);
                    if(json!=null)extras=manifest(json);
                }
                List<Offering> here=new ArrayList<>();
                List<Asset> looseFonts=new ArrayList<>(),looseLicences=new ArrayList<>();
                for(Map<String,Object> a:assets){
                    String name=str(a,"name");
                    Asset as=asset(a);
                    if(isFont(name)){if(as.size()<=MAX_FILE)looseFonts.add(as);continue;}
                    if(isLicence(name)&&as.size()<=1_000_000){looseLicences.add(as);continue;}
                    if(isBte(name)){
                        if(as.size()>MAX_FILE)continue;
                        here.add(offering(s,r,List.of(as),new Item(base(name),"",false,Set.of(Part.THEME),List.of(),List.of()),extras,name));
                        continue;
                    }
                    if(!name.toLowerCase(Locale.ROOT).endsWith(".zip"))continue;
                    keep.add(id(a));
                    List<Item> items=look(a,live);
                    if(items==null)continue;
                    for(Item it:items)here.add(offering(s,r,List.of(as),it,extras,it.path().isEmpty()?name:last(it.path())));
                }
                if(!looseFonts.isEmpty()){
                    List<Asset> all2=new ArrayList<>(looseFonts);all2.addAll(looseLicences);
                    List<String> fontNames=looseFonts.stream().map(Asset::name).toList();
                    String family=familyName(fontNames);
                    Item it=new Item(family!=null?family:repoName,"",false,Set.of(Part.FONTS),fontNames,looseLicences.stream().map(Asset::name).toList());
                    here.add(offering(s,r,all2,it,extras,"fonts"));
                }
                for(Offering o:here){
                    Offering had=best.get(o.key());
                    if(had==null||(isVersion(o.version())&&isVersion(had.version())&&Sources.newer(o.version(),had.version())))best.put(o.key(),o);
                }
            }
            out.addAll(best.values());
            counts.put(s.repo(),best.size());
        }
        prune(keep);
        return new Catalog(List.copyOf(out),Collections.unmodifiableMap(counts));
    }
    private static Offering offering(Sources.Source s,Map<String,Object> r,List<Asset> assets,Item it,Map<String,Extra> extras,String file){
        Extra x=extras.getOrDefault(it.key(),extras.getOrDefault(file.toLowerCase(Locale.ROOT),Extra.NONE));
        if(!x.name().isBlank()&&it.loose())it=new Item(x.name().strip(),it.path(),it.folder(),it.parts(),it.fonts(),it.licences());
        return new Offering(s.repo(),assets,it,str(r,"tag_name"),str(r,"name"),str(r,"html_url"),Boolean.TRUE.equals(r.get("prerelease")),str(r,"body"),x);
    }
    private static Asset asset(Map<String,Object> a){
        return new Asset(id(a),str(a,"name"),str(a,"browser_download_url"),a.get("size") instanceof Number n?n.longValue():0,sha(a));
    }
    static boolean isVersion(String v){return Devices.isVersion(v);}
    private static long id(Map<String,Object> a){return ((Number)a.get("id")).longValue();}
    private static String sha(Map<String,Object> a){
        String d=str(a,"digest");
        return d.toLowerCase(Locale.ROOT).startsWith("sha256:")?d.substring(7).toLowerCase(Locale.ROOT):null;
    }

    /** What one ZIP asset holds, read once and kept by its asset ID; null when it hasn't been read and can't be now. */
    private List<Item> look(Map<String,Object> a,boolean live){
        long id=id(a);
        Path kept=cache.resolve(id+".json");
        try{
            if(Files.isRegularFile(kept)&&SimpleJson.object(SimpleJson.parse(Files.readString(kept,StandardCharsets.UTF_8))).get("items") instanceof List<?> l){
                List<Item> out=new ArrayList<>();
                for(Object o:l)if(o instanceof Map<?,?> m){Item it=Item.of(SimpleJson.object(m));if(it!=null)out.add(it);}
                return out;
            }
        }catch(IOException|RuntimeException unreadable){/* read again */}
        if(!live)return null;
        String name=str(a,"name"),url=str(a,"browser_download_url");
        long size=a.get("size") instanceof Number n?n.longValue():0;
        if(url.isEmpty()||size<=0||size>MAX_ZIP)return null;
        Contents f;
        try{
            try{
                GitHub.RemoteZip z=GitHub.RemoteZip.open(url,size);
                if(z.huge())f=new Contents(List.of(),false,List.of());
                else{
                    List<String> names=z.items().stream().map(GitHub.RemoteZip.Item::name).toList();
                    f=items(names,n->{
                        GitHub.RemoteZip.Item it=z.find(n);
                        if(it==null||it.size()>1_000_000)return null;
                        try{return z.read(List.of(it),1_000_000).get(n);}catch(IOException e){return null;}
                    },base(name));
                }
            }catch(GitHub.NoRanges whole){
                Files.createDirectories(cache);
                Path zip=cache.resolve(id+".zip");
                if(!Files.isRegularFile(zip))GitHub.download(url,zip,MAX_ZIP,sha(a));
                try{f=items(zip,base(name));}finally{Files.deleteIfExists(zip);}
            }
            Files.createDirectories(cache);
            write(kept,Map.of("items",f.mod()?List.of():f.items().stream().map(Item::json).toList()));
        }catch(IOException|RuntimeException unread){return null;}
        return f.mod()?List.of():f.items();
    }
    /** What a ZIP on this computer holds. */
    static Contents items(Path zip,String top) throws IOException {
        try(ZipFile z=new ZipFile(zip.toFile())){
            List<String> names=Collections.list(z.entries()).stream().map(ZipEntry::getName).toList();
            return items(names,n->{
                ZipEntry e=z.getEntry(n);
                if(e==null||e.getSize()>1_000_000)return null;
                try(InputStream in=z.getInputStream(e)){return in.readNBytes(1_000_001);}catch(IOException x){return null;}
            },top);
        }catch(java.util.zip.ZipException bad){throw new IOException("the ZIP can't be read");}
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

    /** One Patchbay installed: its place in the components folder ({@code <name>.bte} or {@code <name>}), where it
     *  came from ({@code repo}, or {@value #LINK} / {@value #FILE} with its {@code url} or file name), the version
     *  (the release's tag), the assets it came from and GitHub's checksum of them, and its key. */
    record Record(String path,String repo,String url,String version,String assets,String assetDigest,String key,String author,String description){
        boolean link(){return LINK.equals(repo);}
        boolean file(){return FILE.equals(repo);}
        boolean fromSource(){return !link()&&!file();}
    }
    void load(){
        installed.clear();
        try{
            if(Files.isRegularFile(records))
                for(var e:SimpleJson.object(SimpleJson.parse(Files.readString(records,StandardCharsets.UTF_8))).entrySet())
                    if(e.getValue() instanceof Map<?,?> raw){
                        Map<String,Object> m=SimpleJson.object(raw);
                        installed.put(e.getKey(),new Record(e.getKey(),str(m,"repo"),str(m,"url"),str(m,"version"),str(m,"assets"),str(m,"asset_digest"),str(m,"key"),str(m,"author"),str(m,"description")));
                    }
        }catch(IOException|RuntimeException unreadable){/* none */}
    }
    Map<String,Record> records(){return Map.copyOf(installed);}
    private void saveRecords() throws IOException {
        Map<String,Object> out=new TreeMap<>();
        for(Record r:installed.values()){
            Map<String,Object> m=new LinkedHashMap<>();
            m.put("repo",r.repo());if(!r.url().isEmpty())m.put("url",r.url());
            m.put("version",r.version());m.put("assets",r.assets());m.put("asset_digest",r.assetDigest());m.put("key",r.key());
            if(!r.author().isEmpty())m.put("author",r.author());
            if(!r.description().isEmpty())m.put("description",r.description());
            out.put(r.path(),m);
        }
        write(records,out);
    }
    private Record record(Path p){
        Path c=components().toAbsolutePath().normalize(),f=p.toAbsolutePath().normalize();
        if(!c.equals(f.getParent()))return null;
        return installed.get(f.getFileName().toString());
    }

    /** One theme, font set or icon set in Framework: Themes' folders. {@code record}: Patchbay's record of it (null
     *  for the user's own); {@code skipped}: why the framework leaves it out (null when it is listed). */
    record Found(String name,Path path,Path folder,Set<Part> parts,Record record,String skipped,String author,String description,String version){
        Found(String name,Path path,Path folder,Set<Part> parts,Record record,String skipped){this(name,path,folder,parts,record,skipped,"","","");}
        String key(){return name.toLowerCase(Locale.ROOT);}
        /** Who made it, what it is and its version: its own files (mod.json, the fonts) first, then Patchbay's record. */
        String shownAuthor(){return !author.isEmpty()?author:record==null?"":record.author();}
        String shownDescription(){return !description.isEmpty()?description:record==null?"":record.description();}
    }
    /**
     * The themes, font sets and icon sets in the theme folders, as Framework: Themes lists them: in folder order,
     * by name within a folder; a name already taken further up is left out (shown as not used).
     */
    List<Found> scan(List<Path> folders){
        List<Found> out=new ArrayList<>();
        Map<String,Path> names=new HashMap<>();
        for(Path folder:folders){
            if(!Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS))continue;
            List<Found> here=new ArrayList<>();
            try(DirectoryStream<Path> entries=Files.newDirectoryStream(folder)){
                for(Path e:entries){
                    String file=e.getFileName().toString();
                    if(file.startsWith(".")||file.equals("__MACOSX")||Files.isSymbolicLink(e))continue;
                    if(Files.isRegularFile(e,LinkOption.NOFOLLOW_LINKS)&&isBte(file))here.add(new Found(base(file),e,folder,Set.of(Part.THEME),record(e),null,"","",""));
                    else if(Files.isDirectory(e,LinkOption.NOFOLLOW_LINKS)){Found f=folderItem(e,folder);if(f!=null)here.add(f);}
                }
            }catch(IOException|RuntimeException unreadable){continue;}
            here.sort(Comparator.comparing(Found::name,String.CASE_INSENSITIVE_ORDER));
            for(Found f:here){
                if(f.name().isBlank()||"original".equalsIgnoreCase(f.name()))continue;
                Path first=names.putIfAbsent(f.key(),f.path());
                out.add(first==null?f:new Found(f.name(),f.path(),f.folder(),f.parts(),f.record(),"another of that name comes first ("+first+")",f.author(),f.description(),f.version()));
            }
        }
        return out;
    }
    private Found folderItem(Path dir,Path folder){
        Path manifest=dir.resolve("mod.json");
        Set<Part> parts=EnumSet.noneOf(Part.class);
        String name=dir.getFileName().toString(),author="",description="",version="";
        boolean props=Files.isRegularFile(dir.resolve("fonts.properties"),LinkOption.NOFOLLOW_LINKS);
        if(Files.isRegularFile(manifest,LinkOption.NOFOLLOW_LINKS)){
            try{
                Map<String,Object> m=manifest(Files.readAllBytes(manifest));
                if(m==null||!(m.get("component") instanceof Map<?,?> raw))return null;
                Map<String,Object> c=SimpleJson.object(raw);
                if(!FRAMEWORK.equals(c.get("parent")))return null;
                Map<String,Object> res=m.get("resources") instanceof Map<?,?> r?SimpleJson.object(r):Map.of();
                String bte=resourcePath(res.get("theme")),ov=resourcePath(res.get("overlays"));
                if(bte!=null&&Files.isRegularFile(dir.resolve(bte),LinkOption.NOFOLLOW_LINKS))parts.add(Part.THEME);
                if(ov!=null&&Files.isDirectory(dir.resolve(ov),LinkOption.NOFOLLOW_LINKS))parts.add(Part.ICONS);
                if(c.get("name") instanceof String n&&!n.isBlank())name=n.strip();
                author=text(c,"author");description=text(c,"description");version=text(c,"version");
            }catch(IOException|RuntimeException unreadable){return null;}
        }else{
            int btes=0;
            try(DirectoryStream<Path> s=Files.newDirectoryStream(dir)){
                for(Path e:s)if(!Files.isSymbolicLink(e)&&Files.isRegularFile(e,LinkOption.NOFOLLOW_LINKS)&&isBte(e.getFileName().toString()))btes++;
            }catch(IOException unreadable){return null;}
            if(btes>1)return null;
            if(btes==1)parts.add(Part.THEME);
            Path ov=dir.resolve("overlays");
            if(!Files.isSymbolicLink(ov)&&Files.isDirectory(ov,LinkOption.NOFOLLOW_LINKS))parts.add(Part.ICONS);
        }
        if(props)parts.add(Part.FONTS);
        if(parts.isEmpty())return null;
        if(author.isEmpty()&&props)author=fontsAuthor(dir);
        return new Found(name,dir,folder,Collections.unmodifiableSet(parts),record(dir),null,author,description,version);
    }
    private static String text(Map<String,Object> m,String key){return m.get(key) instanceof String v?v.strip():"";}
    /** A font set's designer (or else maker), from the name table of its Regular font (else any of its fonts). */
    static String fontsAuthor(Path dir){
        List<Path> fonts=new ArrayList<>();
        try{
            Properties p=new Properties();
            p.load(new StringReader(Files.readString(dir.resolve("fonts.properties"),StandardCharsets.UTF_8)));
            for(String fam:FAMILIES){String v=p.getProperty(fam);if(v!=null&&!v.isBlank())fonts.add(dir.resolve(v.strip()).normalize());}
        }catch(IOException|RuntimeException unreadable){/* none named */}
        for(Path f:fonts){
            if(!f.startsWith(dir)||!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS))continue;
            try{if(Files.size(f)>MAX_FILE)continue;String a=fontAuthor(ByteBuffer.wrap(Files.readAllBytes(f)));if(!a.isEmpty())return a;}
            catch(IOException|RuntimeException unreadable){/* next */}
        }
        return "";
    }
    /** A font's designer (name ID 9), or else its maker (8), from its name table; "" when it has neither. */
    static String fontAuthor(ByteBuffer b){
        int base=0;
        if(b.getInt(0)==0x74746366)base=b.getInt(12);
        int tables=b.getShort(base+4)&0xFFFF,name=-1;
        for(int i=0;i<tables;i++){int record=base+12+16*i;if(b.getInt(record)==0x6E616D65)name=b.getInt(record+8);}
        if(name<0)return "";
        int count=b.getShort(name+2)&0xFFFF,strings=name+(b.getShort(name+4)&0xFFFF);
        String[] best=new String[2];int[] rank=new int[]{-1,-1};
        for(int i=0;i<count;i++){
            int r=name+6+12*i;
            int platform=b.getShort(r)&0xFFFF,lang=b.getShort(r+4)&0xFFFF,id=b.getShort(r+6)&0xFFFF,len=b.getShort(r+8)&0xFFFF,off=b.getShort(r+10)&0xFFFF;
            int slot=id==9?0:id==8?1:-1;
            if(slot<0||len==0)continue;
            int score=platform==3?(lang==0x409?3:2):platform==1&&lang==0?1:-1;
            if(score<=rank[slot])continue;
            byte[] raw=new byte[len];b.get(strings+off,raw);
            String v=new String(raw,platform==3?StandardCharsets.UTF_16BE:StandardCharsets.ISO_8859_1).strip();
            if(v.isEmpty())continue;
            best[slot]=v;rank[slot]=score;
        }
        return best[0]!=null?best[0]:best[1]!=null?best[1]:"";
    }

    // ---- the rows of Available --------------------------------------------------------------------

    enum Kind{INSTALL,UPDATE,INSTALLED,REPLACE,YOURS,NEEDS}
    record Row(Offering offering,Kind kind,String status){
        boolean installable(){return kind==Kind.INSTALL||kind==Kind.UPDATE||kind==Kind.REPLACE;}
    }
    static boolean newer(Offering o,Record r){
        if(isVersion(o.version())&&isVersion(r.version()))return Sources.newer(o.version(),r.version());
        String d=o.digest();
        if(d!=null&&!r.assetDigest().isEmpty())return !d.equalsIgnoreCase(r.assetDigest());
        return !o.ids().equals(r.assets());
    }
    /** Each offering against the theme folders as read, and the mods installed ({@code themes}: the framework is). */
    static List<Row> rows(Catalog c,List<Found> found,PackageInventory.Snapshot mods,boolean themes){
        List<Row> out=new ArrayList<>();
        for(Offering o:c.offerings()){
            Found same=null;
            for(Found f:found)if(f.key().equals(o.key())&&f.skipped()==null){same=f;break;}
            String problem=problem(o,mods,themes);
            if(same!=null&&same.record()!=null&&same.record().repo().equalsIgnoreCase(o.repo())){
                Record r=same.record();
                if(newer(o,r))out.add(problem==null?new Row(o,Kind.UPDATE,"Update "+Devices.shown(r.version())+" → "+Devices.shown(o.version())):new Row(o,Kind.NEEDS,problem));
                else out.add(new Row(o,Kind.INSTALLED,"Installed"));
                continue;
            }
            if(same!=null&&same.record()==null){out.add(new Row(o,Kind.YOURS,"Non-Patchbay Install"));continue;}
            if(problem!=null){out.add(new Row(o,Kind.NEEDS,problem));continue;}
            if(same!=null)out.add(new Row(o,Kind.REPLACE,same.record().link()?"Installed from a link · different copy":same.record().file()?"Installed from a file · different copy":"Installed from "+same.record().repo()+" · different copy"));
            else out.add(new Row(o,Kind.INSTALL,"Not installed"));
        }
        return out;
    }
    private static String problem(Offering o,PackageInventory.Snapshot mods,boolean themes){
        if(!themes)return "Needs Framework: Themes";
        for(var req:o.extra().requires().entrySet()){
            PackageInventory.Entry have=mods.find(req.getKey());
            if(have==null||!Prerequisites.atLeast(have.version,req.getValue()))
                return "Needs "+(have!=null?have.name:req.getKey())+(req.getValue().isEmpty()?"":" "+req.getValue());
        }
        return null;
    }

    // ---- checking --------------------------------------------------------------------------------

    private static final Pattern BTE_COLOUR=Pattern.compile("^\\s*([^/:][^:]*?)\\s*:\\s*(#[0-9A-Fa-f]+)\\s*(?://.*)?$");
    private static final Pattern BTE_GRADIENT=Pattern.compile("^\\s*Gradient\\s*:\\s*(true|false)\\s*(?://.*)?$",Pattern.CASE_INSENSITIVE);
    /**
     * Checks a .bte file as Framework: Themes reads it: UTF-8 text whose lines are blank, comments ({@code //}),
     * {@code Gradient: true|false} or {@code <colour name>: #rgb | #rgba | #rrggbb | #rrggbbaa}, with at least one
     * colour. Anything else is refused, with its line. Returns how many colours it sets.
     */
    static int checkBte(byte[] bytes,String what) throws IOException {
        String text;
        try{text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
        catch(CharacterCodingException bad){throw new IOException(what+" isn't UTF-8 text");}
        if(text.startsWith("\uFEFF"))text=text.substring(1);
        int colours=0,n=0;
        Set<String> names=new HashSet<>();
        for(String line:text.split("\r?\n|\r",-1)){
            n++;
            String t=line.strip();
            if(t.isEmpty()||t.startsWith("//"))continue;
            if(BTE_GRADIENT.matcher(line).matches())continue;
            Matcher m=BTE_COLOUR.matcher(line);
            if(!m.matches())throw new IOException(what+", line "+n+": \""+clip(t)+"\" isn't a colour, a comment or the Gradient flag");
            int digits=m.group(2).length()-1;
            if(digits!=3&&digits!=4&&digits!=6&&digits!=8)throw new IOException(what+", line "+n+": "+m.group(2)+" isn't a colour (#rgb, #rgba, #rrggbb or #rrggbbaa)");
            if(!names.add(m.group(1).strip()))continue;
            colours++;
        }
        if(colours==0)throw new IOException(what+" sets no colours");
        return colours;
    }
    private static String clip(String s){return s.length()>60?s.substring(0,57)+"…":s;}

    /** What a font file has: its name for people, and which of A–Z, a–z, 0–9 it lacks. */
    record FontInfo(String file,List<String> missing){}
    /** Reads a TrueType or OpenType font (of a collection, the first) as the framework does: its Unicode character map. */
    static FontInfo checkFont(byte[] bytes,String file) throws IOException {
        if(!isFont(file))throw new IOException(file+" isn't a .ttf, .otf or .ttc font");
        java.util.function.IntPredicate has;
        try{has=characters(ByteBuffer.wrap(bytes));}
        catch(IOException|RuntimeException bad){throw new IOException(file+" can't be read as a TrueType or OpenType font"+(bad.getMessage()==null?"":" ("+bad.getMessage()+")"));}
        List<String> missing=new ArrayList<>();
        if(!all(has,'A','Z'))missing.add("A–Z");
        if(!all(has,'a','z'))missing.add("a–z");
        if(!all(has,'0','9'))missing.add("0–9");
        return new FontInfo(file,missing);
    }
    private static boolean all(java.util.function.IntPredicate has,char from,char to){for(char c=from;c<=to;c++)if(!has.test(c))return false;return true;}
    /** The characters a font has glyphs for, from its cmap (format 4 or 12), as Framework: Themes reads it. */
    private static java.util.function.IntPredicate characters(ByteBuffer b) throws IOException {
        int base=0;
        if(b.getInt(0)==0x74746366)base=b.getInt(12);
        int tables=b.getShort(base+4)&0xFFFF;
        int cmap=-1;
        for(int i=0;i<tables;i++){int record=base+12+16*i;if(b.getInt(record)==0x636D6170)cmap=b.getInt(record+8);}
        if(cmap<0)throw new IOException("no cmap table");
        int subtables=b.getShort(cmap+2)&0xFFFF;
        int best=-1,bestRank=0;
        for(int i=0;i<subtables;i++){
            int record=cmap+4+8*i;
            int platform=b.getShort(record)&0xFFFF,encoding=b.getShort(record+2)&0xFFFF;
            int at=cmap+b.getInt(record+4);
            int format=b.getShort(at)&0xFFFF;
            int rank=0;
            if(format==12&&(platform==0||(platform==3&&encoding==10)))rank=3;
            else if(format==4&&(platform==0||(platform==3&&(encoding==1||encoding==0))))rank=2;
            if(rank>bestRank){bestRank=rank;best=at;}
        }
        if(best<0)throw new IOException("no Unicode character map");
        BitSet has=new BitSet();
        if((b.getShort(best)&0xFFFF)==12){
            long groups=b.getInt(best+12)&0xFFFFFFFFL;
            for(long g=0;g<groups&&g<1_000_000;g++){
                int at=best+16+(int)(12*g);
                int start=b.getInt(at),end=b.getInt(at+4),glyph=b.getInt(at+8);
                if(start<0||end<start||end>0x10FFFF)continue;
                has.set(glyph==0?start+1:start,end+1);
            }
        }else{
            int segments=(b.getShort(best+6)&0xFFFF)/2;
            int ends=best+14,starts=ends+2*segments+2,deltas=starts+2*segments,offsets=deltas+2*segments;
            for(int s=0;s<segments;s++){
                int end=b.getShort(ends+2*s)&0xFFFF,start=b.getShort(starts+2*s)&0xFFFF;
                int delta=b.getShort(deltas+2*s),offset=b.getShort(offsets+2*s)&0xFFFF;
                for(int c=start;c<=end&&c!=0xFFFF;c++){
                    int glyph;
                    if(offset==0)glyph=(c+delta)&0xFFFF;
                    else{
                        int at=offsets+2*s+offset+2*(c-start);
                        glyph=at+1<b.limit()?b.getShort(at)&0xFFFF:0;
                        if(glyph!=0)glyph=(glyph+delta)&0xFFFF;
                    }
                    if(glyph!=0)has.set(c);
                }
            }
        }
        if(has.isEmpty())throw new IOException("the character map is empty");
        return has::get;
    }

    /**
     * Checks a theme, font set or icon set laid out in {@code dir} (a folder) or a {@code .bte} file, as Framework:
     * Themes would read it, and returns what it is and the warnings to show (fonts missing letters or digits, sizes
     * out of range). Throws when it isn't one, or a part of it can't be used.
     */
    record Checked(Set<Part> parts,List<String> warnings){}
    static Checked check(Path item) throws IOException {
        List<String> warnings=new ArrayList<>();
        if(Files.isRegularFile(item)){
            checkBte(Files.readAllBytes(item),item.getFileName().toString());
            return new Checked(Set.of(Part.THEME),warnings);
        }
        if(!Files.isDirectory(item))throw new IOException(item+" isn't there");
        Set<Part> parts=EnumSet.noneOf(Part.class);
        Path manifest=item.resolve("mod.json");
        String bteRel=null,ovRel="overlays";
        if(Files.isRegularFile(manifest)){
            Map<String,Object> m=manifest(Files.readAllBytes(manifest));
            if(m==null)throw new IOException("its mod.json can't be read");
            if(!(m.get("component") instanceof Map<?,?> raw)||!FRAMEWORK.equals(SimpleJson.object(raw).get("parent")))throw new IOException("its mod.json isn't a theme's (component.parent must be "+FRAMEWORK+")");
            Map<String,Object> res=m.get("resources") instanceof Map<?,?> r?SimpleJson.object(r):Map.of();
            bteRel=resourcePath(res.get("theme"));ovRel=resourcePath(res.get("overlays"));
        }else{
            List<Path> btes=new ArrayList<>();
            try(DirectoryStream<Path> s=Files.newDirectoryStream(item)){for(Path e:s)if(Files.isRegularFile(e)&&isBte(e.getFileName().toString()))btes.add(e);}
            if(btes.size()>1)throw new IOException("it holds more than one .bte file");
            if(btes.size()==1)bteRel=btes.get(0).getFileName().toString();
        }
        if(bteRel!=null){
            Path bte=item.resolve(bteRel).normalize();
            if(!bte.startsWith(item)||!Files.isRegularFile(bte))throw new IOException("its theme file "+bteRel+" isn't in it");
            checkBte(Files.readAllBytes(bte),bteRel);
            parts.add(Part.THEME);
        }
        if(ovRel!=null){
            Path ov=item.resolve(ovRel).normalize();
            if(ov.startsWith(item)&&Files.isDirectory(ov)){
                long images;
                try(Stream<Path> s=Files.walk(ov)){images=s.filter(Files::isRegularFile).filter(p->{String r=ov.relativize(p).toString().replace('\\','/');return r.startsWith("icons/")||r.startsWith("images/");}).count();}
                if(images==0)throw new IOException("its "+ovRel+" folder has no icons/ or images/ files");
                parts.add(Part.ICONS);
            }
        }
        Path props=item.resolve("fonts.properties");
        if(Files.isRegularFile(props)){
            checkFonts(item,props,warnings);
            parts.add(Part.FONTS);
        }
        if(parts.isEmpty())throw new IOException("it isn't a theme, a font set or an icon set");
        return new Checked(Collections.unmodifiableSet(parts),warnings);
    }
    private static void checkFonts(Path dir,Path props,List<String> warnings) throws IOException {
        Properties p=new Properties();
        try{p.load(new StringReader(Files.readString(props,StandardCharsets.UTF_8)));}
        catch(IOException|IllegalArgumentException bad){throw new IOException("its fonts.properties can't be read");}
        for(String key:p.stringPropertyNames()){
            boolean size=key.endsWith(".size");
            String family=size?key.substring(0,key.length()-5):key;
            if(!FAMILIES.contains(family))throw new IOException("its fonts.properties names "+key+", which isn't one of "+String.join(", ",FAMILIES));
            String v=p.getProperty(key).strip();
            if(size){
                double d;
                try{d=Double.parseDouble(v);}catch(NumberFormatException bad){throw new IOException("its fonts.properties sets "+key+" to "+v+", which isn't a number");}
                if(d<0.5||d>2)warnings.add(key+" "+v+" is outside 0.5 to 2, so Framework: Themes limits it");
                continue;
            }
            if(v.isEmpty())continue;
            Path font=dir.resolve(v).normalize();
            if(!font.startsWith(dir)||!Files.isRegularFile(font))throw new IOException("its font for "+key+" ("+v+") isn't in it");
            if(Files.size(font)>MAX_FILE)throw new IOException(v+" is too large");
            FontInfo info=checkFont(Files.readAllBytes(font),font.getFileName().toString());
            if(!info.missing().isEmpty())warnings.add(key+" ("+font.getFileName()+") has no "+String.join(", ",info.missing())+": Bitwig draws those with its own font");
        }
    }

    // ---- loose font files: Bitwig's families -----------------------------------------------------

    /**
     * Sorts font files into Bitwig's families by the weight in their names: Light, Regular (also Book or no weight),
     * Medium, Semibold (else Bold), Italic (the plainest italic). A monospaced family's regular (Mono, Code) goes to
     * Numbers and Code. A family left out keeps Bitwig's own font.
     */
    static Map<String,String> guessRoles(List<String> files){
        Map<String,String> out=new LinkedHashMap<>();
        List<String> mono=new ArrayList<>(),text=new ArrayList<>();
        for(String f:files)(base(f).toLowerCase(Locale.ROOT).matches(".*(mono|code|console).*")?mono:text).add(f);
        if(text.isEmpty()){text=mono;mono=List.of();}
        pick(out,"Light",text,w->w.contains("light")&&!w.matches(".*(extra|ultra)light.*")&&!w.contains("italic"));
        pick(out,"Regular",text,w->!w.contains("italic")&&(w.contains("regular")||w.contains("book")||w.equals("roman")||weight(w).isEmpty()));
        pick(out,"Medium",text,w->w.contains("medium")&&!w.contains("italic"));
        pick(out,"Semibold",text,w->(w.contains("semibold")||w.contains("demibold"))&&!w.contains("italic"));
        if(!out.containsKey("Semibold"))pick(out,"Semibold",text,w->w.contains("bold")&&!w.matches(".*(extra|ultra)bold.*")&&!w.contains("italic"));
        pick(out,"Italic",text,w->w.contains("italic")&&(w.equals("italic")||w.contains("regular")||weight(w.replace("italic","")).isEmpty()));
        if(!out.containsKey("Italic"))pick(out,"Italic",text,w->w.contains("italic")&&!w.contains("bold"));
        if(!mono.isEmpty()){
            Map<String,String> m=new LinkedHashMap<>();
            pick(m,"Regular",mono,w->!w.contains("italic")&&(w.contains("regular")||weight(w).isEmpty()));
            if(!m.containsKey("Regular"))pick(m,"Regular",mono,w->!w.contains("italic"));
            if(m.containsKey("Regular")){out.put("Numbers",m.get("Regular"));out.put("Code",m.get("Regular"));}
        }
        return out;
    }
    private static final Pattern WEIGHTS=Pattern.compile("thin|hairline|extralight|ultralight|light|regular|book|normal|medium|semibold|demibold|extrabold|ultrabold|bold|black|heavy|italic|oblique");
    private static String weight(String w){Matcher m=WEIGHTS.matcher(w);StringBuilder b=new StringBuilder();while(m.find())b.append(m.group());return b.toString();}
    /** The shortest-named file whose style (the part after the family's name, lower case, no separators) fits. */
    private static void pick(Map<String,String> out,String family,List<String> files,java.util.function.Predicate<String> fits){
        String best=null;
        for(String f:files){
            String w=style(f);
            if(fits.test(w)&&(best==null||base(f).length()<base(best).length()))best=f;
        }
        if(best!=null)out.put(family,best);
    }
    /** The style part of a font file's name: after the last '-' or '_' when there is one, else the whole name. */
    private static String style(String f){
        String b=base(f);
        int cut=Math.max(b.lastIndexOf('-'),b.lastIndexOf('_'));
        String s=cut>0?b.substring(cut+1):b;
        s=s.toLowerCase(Locale.ROOT).replaceAll("[^a-z]","").replace("oblique","italic");
        // Adobe's short italics: It, LightIt, SemiboldIt.
        if(s.endsWith("it")&&!s.endsWith("italic")){String w=s.substring(0,s.length()-2);if(w.isEmpty()||WEIGHTS.matcher(w).matches())s=w+"italic";}
        if(cut<0){Matcher m=WEIGHTS.matcher(s);StringBuilder w=new StringBuilder();while(m.find())w.append(m.group());return w.toString();}
        return s;
    }
    /** The family loose font files share: the part of their names before the style ("SourceSans3" of
     *  SourceSans3-Regular.ttf and SourceSans3-It.ttf); null when they don't share one. */
    static String familyName(List<String> files){
        String family=null;
        for(String f:files){
            String b=base(f);
            int cut=Math.max(b.lastIndexOf('-'),b.lastIndexOf('_'));
            if(cut<=0)return null;
            String here=b.substring(0,cut).strip();
            if(family==null)family=here;else if(!family.equalsIgnoreCase(here))return null;
        }
        return family==null||family.length()<2?null:family;
    }
    /** The fonts.properties for these families (family → file name inside the set's fonts/ folder). */
    static String fontsProperties(Map<String,String> roles){
        StringBuilder b=new StringBuilder("# Written by Patchbay from the font files; a family left out keeps Bitwig's font.\n");
        for(String fam:FAMILIES)if(roles.get(fam)!=null)b.append(fam).append(" = fonts/").append(last(roles.get(fam))).append('\n');
        return b.toString();
    }

    // ---- installing ------------------------------------------------------------------------------

    /** A package's contents to install from: a ZIP, a .bte file, or loose files (fonts and licences) by name. */
    interface Content{
        /** The file at this path of the ZIP (or this loose file's name); null when absent. */
        byte[] read(String path) throws IOException;
        /** Every file under this folder of the ZIP ("" for all), by path. */
        List<String> under(String folder) throws IOException;
    }
    /** The family each loose font goes to, chosen before installing; null to use {@link #guessRoles}. */
    record Plan(String name,Map<String,String> roles){}

    /**
     * Lays an item out in a folder beside the components folder, checks it as Framework: Themes would read it, and
     * moves it into the components folder in place of the copy installed before ({@code replacing}). Returns the
     * warnings.
     */
    List<String> install(Item it,Content src,Plan plan,String repo,String url,String version,String assets,String assetDigest,Found replacing) throws IOException {
        String name=safeName(plan!=null&&plan.name()!=null&&!plan.name().isBlank()?plan.name().strip():it.name());
        Path comps=components();
        Files.createDirectories(comps);
        Path stage=comps.resolve(".patchbay-install");
        deleteTree(stage);
        Files.createDirectories(stage);
        try{
            boolean file=!it.folder()&&!it.loose();
            Path staged=stage.resolve(file?name+".bte":name);
            if(file){
                byte[] b=src.read(it.path().isEmpty()?null:it.path());
                if(b==null)throw new IOException(it.name()+" isn't in the package");
                Files.write(staged,b);
            }else if(it.folder()){
                long total=0;int count=0;
                for(String p:src.under(it.path())){
                    String rel=p.substring(it.path().length());
                    if(rel.isEmpty()||!safe(rel))continue;
                    if(++count>MAX_FILES)throw new IOException("it has more than "+MAX_FILES+" files");
                    byte[] b=src.read(p);
                    if(b==null)continue;
                    total+=b.length;
                    if(total>MAX_ITEM)throw new IOException("it is too large");
                    Path t=staged.resolve(rel).normalize();
                    if(!t.startsWith(staged))throw new IOException("it has an unsafe path ("+p+")");
                    Files.createDirectories(t.getParent());Files.write(t,b);
                }
            }else{
                Map<String,String> roles=plan!=null&&plan.roles()!=null?plan.roles():guessRoles(it.fonts());
                if(roles.values().stream().allMatch(Objects::isNull))throw new IOException("no font is given a family");
                Path fonts=staged.resolve("fonts");Files.createDirectories(fonts);
                Set<String> used=new HashSet<>(roles.values());
                for(String f:it.fonts()){
                    if(!used.contains(f))continue;
                    byte[] b=src.read(f);
                    if(b==null)throw new IOException(last(f)+" isn't in the package");
                    if(b.length>MAX_FILE)throw new IOException(last(f)+" is too large");
                    Files.write(fonts.resolve(safeName(last(f))),b);
                }
                for(String l:it.licences()){byte[] b=src.read(l);if(b!=null&&b.length<=1_000_000)Files.write(staged.resolve(safeName(last(l))),b);}
                Files.writeString(staged.resolve("fonts.properties"),fontsProperties(roles),StandardCharsets.UTF_8);
            }
            Checked c=check(staged);
            Path target=comps.resolve(staged.getFileName().toString());
            String targetName=target.getFileName().toString();
            // What it replaces: Patchbay's copy of the same name (from anywhere), or the copy chosen to replace.
            List<Record> old=new ArrayList<>();
            for(Record r:installed.values())
                if(r.key().equals(name.toLowerCase(Locale.ROOT))||r.path().equalsIgnoreCase(targetName)||(replacing!=null&&r.equals(replacing.record())))old.add(r);
            if(Files.exists(target,LinkOption.NOFOLLOW_LINKS)&&old.stream().noneMatch(r->r.path().equalsIgnoreCase(targetName)))
                throw new IOException(targetName+" is already in "+comps+" and isn't one Patchbay installed: rename or remove it first");
            for(Record r:old)removeFiles(r);
            Files.move(staged,target,StandardCopyOption.ATOMIC_MOVE);
            installed.put(targetName,new Record(targetName,repo,url==null?"":url,version==null?"":version,assets==null?"":assets,assetDigest==null?"":assetDigest,name.toLowerCase(Locale.ROOT),it.author(),it.description()));
            saveRecords();
            return c.warnings();
        }finally{deleteTree(stage);}
    }
    /** Deletes one Patchbay installed, and its record. */
    void remove(Record r) throws IOException {
        removeFiles(r);
        saveRecords();
    }
    private void removeFiles(Record r) throws IOException {
        Path c=components().toAbsolutePath().normalize(),t=c.resolve(r.path()).normalize();
        if(!c.equals(t.getParent()))throw new IOException("not one Patchbay installed");
        deleteTree(t);
        installed.remove(r.path());
    }
    static void deleteTree(Path p) throws IOException {
        if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS))return;
        if(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)&&!Files.isSymbolicLink(p))
            try(Stream<Path> s=Files.list(p)){for(Path c:s.toList())deleteTree(c);}
        Files.delete(p);
    }
    static String safeName(String name) throws IOException {
        String n=name.strip();
        if(n.isEmpty()||n.startsWith(".")||n.matches(".*[\\\\/:*?\"<>|\\x00-\\x1f].*")||n.endsWith(".")||n.length()>120
            ||n.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?"))throw new IOException("\""+name+"\" isn't a safe file name");
        return n;
    }

    /** A source's offering, ready to install: its assets downloaded (once each, in {@code fetched}). Close it after. */
    Package fetch(Offering o,Map<Long,Path> fetched) throws IOException {
        Map<String,Path> byName=new HashMap<>();
        for(Asset a:o.assets()){
            Path f=fetched.get(a.id());
            if(f==null){
                Files.createDirectories(cache);
                f=cache.resolve(a.id()+".download");
                if(!Files.isRegularFile(f)){
                    if(a.size()>MAX_ZIP)throw new IOException("it is too large");
                    if(a.url().isEmpty())throw new IOException("GitHub gives no address for it");
                    GitHub.download(a.url(),f,MAX_ZIP,a.digest());
                }
                fetched.put(a.id(),f);
            }
            byName.put(a.name(),f);
        }
        Asset first=o.asset();
        boolean zip=first.name().toLowerCase(Locale.ROOT).endsWith(".zip");
        if(zip){
            ZipFile z;
            try{z=new ZipFile(byName.get(first.name()).toFile());}catch(java.util.zip.ZipException bad){throw new IOException("the ZIP can't be read");}
            return new Package(List.of(o.item()),zipSource(z),List.of(),z);
        }
        Content loose=new Content(){
            public byte[] read(String path) throws IOException {Path f=path==null?byName.get(first.name()):byName.get(path);return f==null?null:Files.readAllBytes(f);}
            public List<String> under(String folder){return List.copyOf(byName.keySet());}
        };
        return new Package(List.of(o.item()),loose,List.of(),()->{});
    }
    /** Installs a fetched offering (its item from {@code p}). Returns the warnings. */
    List<String> install(Offering o,Package p,Plan plan,Found replacing) throws IOException {
        return install(o.item().with(o.author(),o.description()),p.source(),plan,o.repo(),"",o.version(),o.ids(),o.digest()==null?"":o.digest(),replacing);
    }
    /** The families a loose font set had when it was installed (its fonts.properties), for an update of it: by file
     *  name, among {@code files}; a family whose file is gone, or one never set, is guessed again. */
    Plan keepRoles(Record r,Item it){
        Map<String,String> roles=guessRoles(it.fonts());
        Path props=components().resolve(r.path()).resolve("fonts.properties");
        if(Files.isRegularFile(props))try{
            Properties p=new Properties();p.load(new StringReader(Files.readString(props,StandardCharsets.UTF_8)));
            for(String fam:FAMILIES){
                String v=p.getProperty(fam);
                if(v==null){roles.remove(fam);continue;}
                for(String f:it.fonts())if(last(f).equalsIgnoreCase(last(v.strip())))roles.put(fam,f);
            }
        }catch(IOException|RuntimeException unreadable){/* guessed */}
        String name=r.path().endsWith(".bte")?r.path().substring(0,r.path().length()-4):r.path();
        return new Plan(name,roles);
    }
    /** A font's label for the family chooser: its file name, and the letters or digits it lacks. */
    static String describe(Content c,String file){
        try{
            byte[] b=c.read(file);
            if(b==null)return last(file);
            FontInfo i=checkFont(b,last(file));
            return last(file)+(i.missing().isEmpty()?"":"  (no "+String.join(", ",i.missing())+")");
        }catch(IOException e){return last(file)+"  (can't be read)";}
    }
    static Content zipSource(ZipFile z){
        return new Content(){
            public byte[] read(String path) throws IOException {
                ZipEntry e=path==null?null:z.getEntry(path);
                if(e==null||e.isDirectory())return null;
                if(e.getSize()>MAX_FILE)throw new IOException(last(path)+" is too large");
                try(InputStream in=z.getInputStream(e)){byte[] b=in.readNBytes((int)MAX_FILE+1);if(b.length>MAX_FILE)throw new IOException(last(path)+" is too large");return b;}
            }
            public List<String> under(String folder){
                List<String> out=new ArrayList<>();
                for(ZipEntry e:Collections.list(z.entries()))if(!e.isDirectory()&&e.getName().startsWith(folder))out.add(e.getName());
                return out;
            }
        };
    }

    // ---- links and files ---------------------------------------------------------------------------

    /** A package to install from a link or from files: what it holds, read from where it is on this computer. */
    record Package(List<Item> items,Content source,List<String> refused,AutoCloseable close){}
    /**
     * What files chosen on this computer (or downloaded from a link) hold: a ZIP, a .bte file, or font files (with
     * any licence files beside them). Refused when nothing in them is a theme, a font set or an icon set; a mod's ZIP
     * is refused as a mod.
     */
    static Package open(List<Path> files,String fallback) throws IOException {
        if(files.isEmpty())throw new IOException("nothing was chosen");
        if(files.size()==1){
            Path f=files.get(0);
            String n=f.getFileName().toString();
            byte[] head;
            try(InputStream in=Files.newInputStream(f)){head=in.readNBytes(4);}
            if(head.length>=2&&head[0]=='P'&&head[1]=='K'){
                ZipFile z;
                try{z=new ZipFile(f.toFile());}catch(java.util.zip.ZipException bad){throw new IOException("the ZIP can't be read");}
                Contents found=items(f,fallback==null?base(n):fallback);
                if(found.mod()){z.close();throw new IOException("it is a mod: use Install from File… on Mods");}
                if(found.items().isEmpty()){z.close();throw new IOException("it holds no theme, font set or icon set"+(found.refused().isEmpty()?"":" ("+String.join("; ",found.refused())+")"));}
                return new Package(found.items(),zipSource(z),found.refused(),z);
            }
            if(isBte(n)){
                if(Files.size(f)>MAX_FILE)throw new IOException("it is too large");
                Item it=new Item(base(n),"",false,Set.of(Part.THEME),List.of(),List.of());
                return new Package(List.of(it),new Content(){
                    public byte[] read(String path) throws IOException {return Files.readAllBytes(f);}
                    public List<String> under(String folder){return List.of();}
                },List.of(),()->{});
            }
        }
        Map<String,Path> fonts=new LinkedHashMap<>(),licences=new LinkedHashMap<>();
        for(Path f:files){
            String n=f.getFileName().toString();
            if(isFont(n)){if(Files.size(f)>MAX_FILE)throw new IOException(n+" is too large");fonts.put(n,f);}
            else if(isLicence(n)&&Files.size(f)<=1_000_000)licences.put(n,f);
            else throw new IOException(n+" isn't a theme (.bte), a ZIP or a font file (.ttf, .otf, .ttc)");
        }
        if(fonts.isEmpty())throw new IOException("there are no font files among them");
        // A licence beside the fonts goes with them too.
        Path dir=files.get(0).getParent();
        if(dir!=null&&licences.isEmpty())try(DirectoryStream<Path> s=Files.newDirectoryStream(dir)){
            for(Path p:s)if(Files.isRegularFile(p)&&isLicence(p.getFileName().toString())&&Files.size(p)<=1_000_000)licences.put(p.getFileName().toString(),p);
        }catch(IOException ignored){}
        String family=familyName(List.copyOf(fonts.keySet()));
        String name=fallback!=null?fallback:family!=null?family:dir!=null&&dir.getFileName()!=null?dir.getFileName().toString():"Fonts";
        Item it=new Item(name,"",false,Set.of(Part.FONTS),List.copyOf(fonts.keySet()),List.copyOf(licences.keySet()));
        Map<String,Path> all=new HashMap<>(fonts);all.putAll(licences);
        return new Package(List.of(it),new Content(){
            public byte[] read(String path) throws IOException {Path p=all.get(path);return p==null?null:Files.readAllBytes(p);}
            public List<String> under(String folder){return List.copyOf(all.keySet());}
        },List.of(),()->{});
    }
    /** Install from Link…: downloads the address (a GitHub file page is read as its raw file) and opens it as {@link #open} does. */
    Package openLink(String pasted,Path tmpDir) throws IOException {
        String url=GitHub.fileLink(pasted);
        URI u;
        try{u=URI.create(url);}catch(IllegalArgumentException bad){throw new IOException("that isn't a web address");}
        if(u.getScheme()==null||u.getHost()==null)throw new IOException("that isn't a web address");
        String lastPart=u.getPath()==null?"":URLDecoder.decode(u.getPath().substring(u.getPath().lastIndexOf('/')+1),StandardCharsets.UTF_8);
        if(lastPart.isBlank()||!safe(lastPart))lastPart="download";
        Files.createDirectories(tmpDir);
        Path tmp=tmpDir.resolve(lastPart);
        GitHub.download(url,tmp,MAX_ZIP,null);
        return open(List.of(tmp),null);
    }

    private static void write(Path file,Object json) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=file.resolveSibling(file.getFileName()+".tmp");
        Files.write(tmp,(SimpleJson.write(json)+"\n").getBytes(StandardCharsets.UTF_8));
        Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    private static String str(Map<String,Object> m,String key){return m.get(key) instanceof String s?s:"";}
    private static List<?> list(Object o){return o instanceof List<?> l?l:List.of();}
}
