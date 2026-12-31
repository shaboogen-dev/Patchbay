package patchbay.loader;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How Patchbay reads and orders Bitwig versions: the installed Bitwig's (as its map names it), a map
 * pack's, a mod's {@code built_against} and the bounds of a version range ({@code @ForVersions},
 * a part's {@code bitwig_versions}). One rule everywhere; {@code bml.api.Bml} and the Python tools
 * (tools/workspace.py) carry the same rule.
 *
 * <p>A version is up to four dotted numbers, optionally followed by a pre-release label: {@code -a<N>}
 * (alpha), {@code -b<N>} (beta) or {@code -rc<N>} (release candidate): {@code 6.2-b1} is 6.2 Beta 1.
 * Numbers compare part by part, a missing part counting as 0 ({@code 6.2} is {@code 6.2.0}); with
 * equal numbers alpha &lt; beta &lt; release candidate &lt; the release. So
 * 6.1.10 &lt; 6.2-b1 &lt; 6.2-b2 &lt; 6.2-rc1 &lt; 6.2 = 6.2.0 &lt; 6.2.1.
 *
 * <p>A range bound without a label includes that version's pre-releases: {@code from 6.2} includes
 * 6.2-b1, {@code before 6.2} excludes it (a pre-release has its release's code). A bound with a label
 * is exact: {@code from 6.2-b3}.
 */
final class BitwigVersions {
    private BitwigVersions(){}

    private static final Pattern VERSION=Pattern.compile("([0-9]{1,4}(?:\\.[0-9]{1,4}){0,3})(?:-(a|b|rc)([0-9]{1,4}))?");
    /** Bitwig's own text: "6.2 Beta 1", "6.2 RC 2", "6.2-beta-1", "6.2 Alpha 3". */
    private static final Pattern TEXT=Pattern.compile("([0-9]{1,4}(?:\\.[0-9]{1,4}){0,3})[ ._-]*(alpha|beta|rc|a|b)[ ._-]*([0-9]{1,4})",Pattern.CASE_INSENSITIVE);

    /** Whether {@code v} is a version this rule reads ("6.1.10", "6.2-b1"). */
    static boolean valid(String v) {return v!=null&&VERSION.matcher(v).matches();}

    /** The plain message for a version that isn't one, naming where it was written. */
    static String invalid(String v,String context) {
        return context+": \""+v+"\" isn't a Bitwig version like 6.1, 6.0.11 or 6.2-b1 (a beta), 6.2-rc1 (a release candidate)";
    }

    /** Bitwig's own version text in the form this rule reads: "6.2 Beta 1" -> "6.2-b1", "6.1.7" as it is;
     *  null when it isn't a version. */
    static String normalise(String text) {
        if(text==null)return null;
        String t=text.strip();
        if(valid(t))return t;
        Matcher m=TEXT.matcher(t);
        if(!m.matches())return null;
        String kind=switch(m.group(2).toLowerCase(Locale.ROOT)){case "alpha","a"->"a";case "beta","b"->"b";default->"rc";};
        return m.group(1)+"-"+kind+Integer.parseInt(m.group(3));
    }

    /** Orders two versions (both as installed versions: a release comes after its pre-releases). */
    static int compare(String a,String b) {
        long[] x=key(a,false,"version"),y=key(b,false,"version");
        return java.util.Arrays.compare(x,y);
    }

    /** Whether installed version {@code v} is at or after bound {@code from}. */
    static boolean atOrAfter(String v,String from) {return java.util.Arrays.compare(key(v,false,"version"),key(from,true,"from"))>=0;}
    /** Whether installed version {@code v} is before bound {@code before}. */
    static boolean beforeBound(String v,String before) {return java.util.Arrays.compare(key(v,false,"version"),key(before,true,"before"))<0;}
    /** Orders two range bounds. */
    static int compareBounds(String a,String b) {return java.util.Arrays.compare(key(a,true,"from"),key(b,true,"before"));}

    /** Four numbers, then the label's rank and number. A release ranks 3 (after a 0, b 1, rc 2); a bound
     *  without a label ranks -1, before every pre-release of its version. */
    private static long[] key(String v,boolean bound,String context) {
        Matcher m=v==null?null:VERSION.matcher(v.strip());
        if(m==null||!m.matches())throw new IllegalArgumentException(invalid(v,context));
        String[] parts=m.group(1).split("\\.");
        long[] out=new long[6];
        for(int i=0;i<parts.length;i++)out[i]=Long.parseLong(parts[i]);
        if(m.group(2)==null){out[4]=bound?-1:3;out[5]=0;}
        else{out[4]=switch(m.group(2)){case "a"->0;case "b"->1;default->2;};out[5]=Long.parseLong(m.group(3));}
        return out;
    }

    /** Offline check of the rule; prints BITWIG_VERSIONS_OK. */
    public static void main(String[] args) {
        String[] order={"6.0","6.0.11","6.1","6.1.10","6.2-a1","6.2-b1","6.2-b2","6.2-b10","6.2-rc1","6.2","6.2.1","6.3-b1"};
        for(int i=0;i+1<order.length;i++)check(compare(order[i],order[i+1])<0,order[i]+" < "+order[i+1]);
        check(compare("6.2","6.2.0")==0,"6.2 = 6.2.0");
        check(atOrAfter("6.2-b1","6.2"),"from 6.2 includes 6.2-b1");
        check(!beforeBound("6.2-b1","6.2"),"before 6.2 excludes 6.2-b1");
        check(beforeBound("6.1.10","6.2"),"before 6.2 includes 6.1.10");
        check(!atOrAfter("6.2-b2","6.2-b3")&&atOrAfter("6.2-b3","6.2-b3"),"a labelled bound is exact");
        check("6.2-b1".equals(normalise("6.2 Beta 1")),"6.2 Beta 1");
        check("6.2-rc2".equals(normalise("6.2 RC 2")),"6.2 RC 2");
        check("6.1.7".equals(normalise("6.1.7")),"6.1.7");
        check(normalise("6.2-beta")==null&&!valid("6.2b1")&&!valid("6.2-beta1"),"refused forms");
        System.out.println("BITWIG_VERSIONS_OK");
    }
    private static void check(boolean ok,String what) {if(!ok)throw new AssertionError(what);}
}
