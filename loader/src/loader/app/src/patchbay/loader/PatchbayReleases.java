package patchbay.loader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Patchbay's own releases on GitHub: the newest Patchbay release (the sidebar's "Update available" line)
 * and the map packs on the permanent {@code maps} release (the Maps page's Import). Read with the source
 * check, one API call (an unchanged answer is a 304), cached so the window works offline. Patchbay never
 * installs an update or a map on its own: Update and Get Map are clicks.
 *
 * <p>A test install (marked as one) whose {@code config/test-releases.properties} names a folder reads that
 * folder's {@code releases.json} instead of GitHub: the stand-in release a test updates to. Only
 * {@code patchbay_build.py} writes that file, and only into test installs.
 */
final class PatchbayReleases {
    /** Patchbay's repository; the tests point it elsewhere. */
    static String repo(){return System.getProperty("patchbay.repo","shaboogen-dev/Patchbay");}
    /** The tag of the permanent release that carries every map pack. */
    static final String MAPS_TAG="maps";
    /** A map pack ZIP is about 70 MB; anything far larger isn't one. */
    static final long MAX_MAP=400_000_000L;

    /** A map pack on the maps release: {@code key} is its build key ("windows-6.1.10"). */
    record MapAsset(String key,String platform,String bitwig,String version,String name,String url,long size,String sha256){}
    /** The newest release's download for a platform. */
    record AppAsset(String platform,String version,String name,String url,long size,String sha256){}
    /** The newest Patchbay release ({@code null} when none can be read), its downloads, every map pack, when it was read. */
    record Info(String latest,String latestUrl,List<AppAsset> app,List<MapAsset> maps,long checked){
        static final Info NONE=new Info(null,null,List.of(),List.of(),0);
        /** The newest release's download for a platform ("windows"), or null. */
        AppAsset app(String platform){for(AppAsset a:app)if(a.platform().equals(platform))return a;return null;}
        /** The pack for a build key, or null. */
        MapAsset map(String key){for(MapAsset m:maps)if(m.key().equals(key))return m;return null;}
    }

    private static final Pattern MAP_NAME=Pattern.compile("patchbay-map-(windows|macos|linux)-(\\d+(?:\\.\\d+)*(?:-[A-Za-z0-9.]+)?)-(\\d+\\.\\d+\\.\\d+(?:-[A-Za-z0-9.]+)?)\\.zip");
    private static final Pattern APP_NAME=Pattern.compile("(?:BML|Patchbay)-(\\d+\\.\\d+\\.\\d+(?:-[A-Za-z0-9.]+)?)-(windows|macos|linux)\\.zip");
    /** A release download is a few MB; anything far larger isn't one. */
    static final long MAX_APP=600_000_000L;
    private static final Pattern VERSION=Pattern.compile("v?(\\d+\\.\\d+\\.\\d+(?:-[A-Za-z0-9.]+)?)");

    final Path dir,cacheFile,maps,testReleases;

    PatchbayReleases(BmlPaths paths){
        dir=paths.configDir.resolve("sources");
        cacheFile=dir.resolve("patchbay-releases.json");
        maps=dir.resolve("maps");
        testReleases=testFolder(paths.root);
    }
    /** The stand-in release folder of a test install, or null. */
    static Path testFolder(Path root){
        try{
            Path f=root.resolve("config").resolve("test-releases.properties");
            if(!Files.exists(root.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER))||!Files.isRegularFile(f))return null;
            java.util.Properties p=new java.util.Properties();
            try(var r=Files.newBufferedReader(f,StandardCharsets.UTF_8)){p.load(r);}
            String folder=p.getProperty("folder","").strip();
            return folder.isEmpty()?null:Path.of(folder);
        }catch(IOException|RuntimeException ex){return null;}
    }

    /** What the last check found (the cache), without going online. */
    Info cached(){
        try{
            if(!Files.isRegularFile(cacheFile))return Info.NONE;
            Map<String,Object> c=SimpleJson.object(SimpleJson.parse(Files.readString(cacheFile,StandardCharsets.UTF_8)));
            return parse(String.valueOf(c.get("body")),c.get("checked") instanceof Number n?n.longValue():0);
        }catch(Exception ex){return Info.NONE;}
    }

    /** Reads the releases from GitHub (a 304 keeps the cache) and returns what they hold. */
    Info check() throws IOException {
        String etag=null,body=null;
        try{
            if(Files.isRegularFile(cacheFile)){
                Map<String,Object> c=SimpleJson.object(SimpleJson.parse(Files.readString(cacheFile,StandardCharsets.UTF_8)));
                etag=c.get("etag") instanceof String s?s:null;body=c.get("body") instanceof String s?s:null;
            }
        }catch(Exception ignored){etag=null;body=null;}
        if(testReleases!=null){body=Files.readString(testReleases.resolve("releases.json"),StandardCharsets.UTF_8);etag="";}
        else{
            GitHub.Answer a=GitHub.get("/repos/"+repo()+"/releases?per_page=30",body==null?null:etag);
            if(a.status()==200){body=a.body();etag=a.etag();}
        }
        long now=System.currentTimeMillis();
        Map<String,Object> c=new LinkedHashMap<>();
        c.put("etag",etag==null?"":etag);c.put("checked",now);c.put("body",body==null?"[]":body);
        Files.createDirectories(dir);
        Path tmp=cacheFile.resolveSibling(cacheFile.getFileName()+".tmp");
        Files.writeString(tmp,SimpleJson.write(c),StandardCharsets.UTF_8);
        Files.move(tmp,cacheFile,StandardCopyOption.REPLACE_EXISTING);
        return parse(body==null?"[]":body,now);
    }

    static Info parse(String body,long checked){
        Object all=SimpleJson.parse(body);
        if(!(all instanceof List<?> releases))return new Info(null,null,List.of(),List.of(),checked);
        String latest=null,latestUrl=null;List<MapAsset> found=new ArrayList<>();List<AppAsset> app=List.of();
        for(Object r:releases){
            Map<String,Object> rel=SimpleJson.object(r);
            if(Boolean.TRUE.equals(rel.get("draft")))continue;
            String tag=str(rel,"tag_name");
            if(MAPS_TAG.equals(tag)){
                if(rel.get("assets") instanceof List<?> assets)for(Object o:assets){
                    Map<String,Object> as=SimpleJson.object(o);
                    Matcher m=MAP_NAME.matcher(str(as,"name"));
                    if(!m.matches())continue;
                    String digest=str(as,"digest");
                    found.add(new MapAsset(m.group(1)+"-"+m.group(2),m.group(1),m.group(2),m.group(3),str(as,"name"),str(as,"browser_download_url"),
                        as.get("size") instanceof Number n?n.longValue():0,digest.toLowerCase(Locale.ROOT).startsWith("sha256:")?digest.substring(7):null));
                }
                continue;
            }
            if(Boolean.TRUE.equals(rel.get("prerelease")))continue;
            Matcher v=VERSION.matcher(tag);
            if(!v.matches())continue;
            if(latest==null||Sources.newer(v.group(1),latest)){latest=v.group(1);latestUrl=str(rel,"html_url");app=appAssets(rel,latest);}
        }
        return new Info(latest,latestUrl,app,List.copyOf(found),checked);
    }

    private static List<AppAsset> appAssets(Map<String,Object> rel,String version){
        List<AppAsset> out=new ArrayList<>();
        if(rel.get("assets") instanceof List<?> assets)for(Object o:assets){
            Map<String,Object> as=SimpleJson.object(o);
            Matcher m=APP_NAME.matcher(str(as,"name"));
            if(!m.matches()||!m.group(1).equals(version))continue;
            String digest=str(as,"digest");
            out.add(new AppAsset(m.group(2),version,str(as,"name"),str(as,"browser_download_url"),
                as.get("size") instanceof Number n?n.longValue():0,digest.toLowerCase(Locale.ROOT).startsWith("sha256:")?digest.substring(7):null));
        }
        return List.copyOf(out);
    }

    /**
     * Downloads a Patchbay release (checked against GitHub's checksum, which it must have) into the
     * install's update folder and returns the file. A test install's stand-in comes from its folder.
     */
    Path download(AppAsset a,Path into,LongConsumer progress) throws IOException {
        if(a.url().isEmpty())throw new IOException("GitHub gives no address for it");
        if(a.sha256()==null)throw new IOException("GitHub gives no checksum for it");
        if(a.size()>MAX_APP)throw new IOException("larger than "+(MAX_APP/1_000_000)+" MB");
        Path zip=into.resolve(a.name());
        if(a.url().startsWith("file:"))copyChecked(Path.of(java.net.URI.create(a.url())),zip,a.sha256(),progress);
        else GitHub.download(a.url(),zip,MAX_APP,a.sha256(),progress);
        return zip;
    }
    private static void copyChecked(Path from,Path zip,String sha256,LongConsumer progress) throws IOException {
        Files.createDirectories(zip.getParent());
        Path part=zip.resolveSibling(zip.getFileName()+".part");
        try{
            Files.copy(from,part,StandardCopyOption.REPLACE_EXISTING);
            progress.accept(Files.size(part));
            if(!PatchbayUpdate.sha(part).equalsIgnoreCase(sha256))throw new GitHub.Mismatch();
            Files.move(part,zip,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(part);}
    }

    /** The newer Patchbay release than the one running, or null. */
    static String update(Info info,String running){
        return info.latest()!=null&&Sources.newer(info.latest(),running)?info.latest():null;
    }

    /** Downloads a map pack (checked against GitHub's checksum) into the cache and returns the file. */
    Path download(MapAsset m,LongConsumer progress) throws IOException {
        if(m.url().isEmpty())throw new IOException("GitHub gives no address for it");
        if(m.size()>MAX_MAP)throw new IOException("larger than "+(MAX_MAP/1_000_000)+" MB");
        Path zip=maps.resolve(m.name());
        GitHub.download(m.url(),zip,MAX_MAP,m.sha256(),progress);
        return zip;
    }

    private static String str(Map<String,Object> m,String key){return m.get(key) instanceof String s?s:"";}
}
