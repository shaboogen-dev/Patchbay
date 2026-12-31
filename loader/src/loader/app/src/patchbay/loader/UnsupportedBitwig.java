package patchbay.loader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * What to tell someone whose Bitwig Studio no installed map is made for. Worded from the version
 * read from their bitwig.jar ({@link BitwigVersion}) and the installed maps: an unsupported version,
 * a supported version whose jar isn't the official one (modified), or a jar whose version can't be
 * read. The jar's SHA-256 is kept for the log ({@link Exception#detail}), never in the sentence.
 */
final class UnsupportedBitwig {
    private UnsupportedBitwig(){}

    /** {@code head} is a short headline without a full stop; {@code detail} says what to do. */
    record Text(String head,String detail) {
        String sentence(){return head+". "+detail;}
    }

    /** The preparer's refusal: its message is {@link Text#sentence}, {@code detail} goes to the log. */
    static final class Exception extends IOException {
        final String detail;
        Exception(Text text,String detail){super(text.sentence());this.detail=detail;}
    }

    /** {@code version} may be null (unreadable); {@code platform} is "windows", "macos" or "linux". */
    /** Whether a map for this version and platform is installed, so a jar it doesn't match has been changed. */
    static boolean modified(String version,List<MapPacks.Pack> packs) {
        for(MapPacks.Pack p:packs)if(p.problem()==null&&p.bitwig().equals(version)&&p.targetKey().startsWith(platform()+"-"))return true;
        return false;
    }

    static Text text(String version,String platform,List<MapPacks.Pack> packs) {
        return text(version,platform,packs,null);
    }

    /** As {@link #text(String,String,List)}; {@code jar} (may be null) is the installed bitwig.jar, read
     *  only for a modified jar, to say when Bitwig Theme Editor patched it ({@link BteJar}). */
    static Text text(String version,String platform,List<MapPacks.Pack> packs,Path jar) {
        String supported=MapPacks.supported(packs);
        String installed=supported.isEmpty()?"No map is installed.":"Installed maps support Bitwig Studio "+supported+".";
        if(supported.isEmpty())
            return new Text("No map is installed",
                version==null?"Mods load once the map made for your Bitwig Studio is installed: import it on the Maps page."
                :"Mods load once the map made for Bitwig Studio "+version+" is installed: import it on the Maps page (or Import Map… with a downloaded "
                +mapFile(platform,version)+" ZIP).");
        if(version==null)
            return new Text("No map for the installed Bitwig Studio",
                "Mods can't load until you import the map made for your Bitwig version. "+installed);
        boolean samePlatform=false,newer=true;
        for(MapPacks.Pack p:packs){
            if(p.problem()!=null)continue;
            if(p.bitwig().equals(version)&&p.targetKey().startsWith(platform+"-"))samePlatform=true;
            try{if(MapPacks.compareVersions(version,p.bitwig())<=0)newer=false;}catch(RuntimeException ignored){}
        }
        if(samePlatform&&BteJar.patched(jar))
            return new Text("Your Bitwig Studio "+version+" has been modified by Bitwig Theme Editor",
                "Its bitwig.jar was patched by Bitwig Theme Editor, and mods load only on the official one. To undo it, reinstall Bitwig Studio "
                +version+", or put back the original jar that Bitwig Theme Editor saved beside it: replace bitwig.jar with bitwig.jar.bak. "
                +"For themes, use Framework: Themes instead: it reads the same .bte files.");
        if(samePlatform)
            return new Text("Your Bitwig Studio "+version+" has been modified",
                "Its bitwig.jar isn't the official one, for example after a theme patcher changed it. Reinstall Bitwig Studio "
                +version+" to load mods; for themes, use Framework: Themes instead.");
        return new Text("Bitwig Studio "+version+" isn't supported"+(newer?" yet":""),
            "Mods load on it once a map made for it is installed: the Maps page lists the maps on GitHub. "+installed);
    }

    /** The start of the release asset name of the map for a build, e.g. "patchbay-map-windows-6.1.7"
     *  (the pack's own version follows in the full name). */
    static String mapFile(String platform,String version) {
        return "patchbay-map-"+platform+"-"+version;
    }

    /** This computer's platform as map build keys name it. */
    static String platform() {
        String os=System.getProperty("os.name","").toLowerCase(Locale.ROOT);
        return os.startsWith("windows")?"windows":os.startsWith("mac")?"macos":"linux";
    }

    /** The refusal for a preparer whose installed maps under {@code root}/maps have none for {@code jar}. */
    static Exception refusal(Path root,Path jar,String sha) {
        String version=jar==null?null:BitwigVersion.of(jar);
        Text t=text(version,platform(),MapPacks.packs(root.resolve("maps")),jar);
        return new Exception(t,"bitwig.jar SHA-256 "+sha+(version==null?"; its version couldn't be read":"; read as Bitwig Studio "+version)
            +"; jar "+jar);
    }
}
