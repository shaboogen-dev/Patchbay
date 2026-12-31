package patchbay.loader;

import java.io.IOException;
import java.util.Map;

/**
 * The Bitwig versions part of a mod is for ({@code @ForVersions} in the mod kit): a hook's
 * {@code "bitwig_versions": {"from": "6.1", "before": "6.2"}}, an entry of the manifest's
 * {@code version_specific}, or a {@code uses.tsv} row's last column ({@code from=6.1;before=6.2}).
 * {@code from} is the first version included and {@code before} the first one not included; either
 * may be empty (open). Versions follow {@link BitwigVersions}: number by number, a missing part counting as 0
 * (so "6.1" is 6.1.0), and a bound without a pre-release label includes that version's pre-releases
 * ("from 6.2" includes 6.2-b1). On a version outside the range the loader leaves that part out instead of
 * making the mod unavailable.
 */
record VersionRange(String from,String before) {
    static final VersionRange ALL=new VersionRange("","");

    /** A manifest's {@code bitwig_versions} object; null (absent) is every version. */
    static VersionRange parse(Object raw,String context) throws IOException {
        if(raw==null)return ALL;
        if(!(raw instanceof Map<?,?> m))throw new IOException(context+": bitwig_versions must be an object {\"from\": \"6.1\", \"before\": \"6.2\"}");
        for(Object k:m.keySet())if(!"from".equals(k)&&!"before".equals(k))
            throw new IOException(context+": bitwig_versions takes \"from\" and \"before\" only, not \""+k+"\"");
        return of(m.get("from"),m.get("before"),context);
    }

    /** A uses.tsv column: "from=6.1", "before=6.1" or "from=6.0.11;before=6.1". */
    static VersionRange column(String text,String context) throws IOException {
        Object from=null,before=null;
        for(String part:text.split(";",-1)){
            int eq=part.indexOf('=');
            String key=eq<0?part:part.substring(0,eq),value=eq<0?"":part.substring(eq+1);
            if(key.equals("from")&&from==null)from=value;
            else if(key.equals("before")&&before==null)before=value;
            else throw new IOException(context+": unreadable version range \""+text+"\"");
        }
        return of(from,before,context);
    }

    private static VersionRange of(Object from,Object before,String context) throws IOException {
        String f=from==null?"":String.valueOf(from).trim(),b=before==null?"":String.valueOf(before).trim();
        if(f.isEmpty()&&b.isEmpty())throw new IOException(context+": bitwig_versions needs \"from\", \"before\" or both");
        for(String v:new String[]{f,b})if(!v.isEmpty()&&!BitwigVersions.valid(v))
            throw new IOException(BitwigVersions.invalid(v,context));
        if(!f.isEmpty()&&!b.isEmpty()&&BitwigVersions.compareBounds(f,b)>=0)
            throw new IOException(context+": bitwig_versions from "+f+" before "+b+" includes no version");
        return new VersionRange(f,b);
    }

    boolean all(){return from.isEmpty()&&before.isEmpty();}

    /** Whether {@code version} (the installed Bitwig's, as its map names it) is in the range. */
    boolean includes(String version) {
        return (from.isEmpty()||BitwigVersions.atOrAfter(version,from))&&(before.isEmpty()||BitwigVersions.beforeBound(version,before));
    }

    /** "from 6.1", "before 6.1", "from 6.0.11, before 6.1". */
    @Override public String toString() {
        return all()?"every version":from.isEmpty()?"before "+before:before.isEmpty()?"from "+from:"from "+from+", before "+before;
    }
}
