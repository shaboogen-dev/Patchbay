package patchbay.loader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The Bitwig Studio version a bitwig.jar is, read from the jar itself: Bitwig's crash report writes
 * a "build info.txt" whose text is a string constant in the jar ("Version name: 6.1.7\n"). The same
 * constant is in every platform's jar, so this needs no executable, Info.plist or package database,
 * and it still reads a jar that a theme patcher changed. Used only to word messages (an unsupported
 * or modified Bitwig); nothing is chosen by it.
 */
final class BitwigVersion {
    private BitwigVersion(){}

    private static final byte[] MARK="Version name: ".getBytes(StandardCharsets.US_ASCII);
    private static final Pattern VERSION=Pattern.compile("[0-9]+(?:\\.[0-9]+){1,3}(?:[-. ]?[A-Za-z][A-Za-z0-9.]*)?");
    /** Classes bigger than this are passed over: the constant sits in a small class. */
    private static final long MAX_CLASS=4L<<20;
    private static final Map<String,Optional<String>> CACHE=new java.util.concurrent.ConcurrentHashMap<>();

    /** The jar's Bitwig version, e.g. "6.1.7", or null when it can't be read. Cached while the jar's
     *  size and modification time stay the same. */
    static String of(Path jar) {
        try{
            String key=jar.toAbsolutePath()+"|"+Files.size(jar)+"|"+Files.getLastModifiedTime(jar).toMillis();
            return CACHE.computeIfAbsent(key,k->Optional.ofNullable(read(jar))).orElse(null);
        }catch(IOException ex){
            return null;
        }
    }

    private static String read(Path jar) {
        try(ZipFile zip=new ZipFile(jar.toFile())){
            // Bitwig's obfuscated classes are in the unnamed package: look there first.
            List<ZipEntry> unnamed=new ArrayList<>(),named=new ArrayList<>();
            for(Enumeration<? extends ZipEntry> en=zip.entries();en.hasMoreElements();){
                ZipEntry e=en.nextElement();
                if(e.isDirectory()||!e.getName().endsWith(".class")||e.getSize()>MAX_CLASS)continue;
                (e.getName().indexOf('/')<0?unnamed:named).add(e);
            }
            for(List<ZipEntry> group:List.of(unnamed,named))
                for(ZipEntry e:group){
                    byte[] bytes;
                    try(InputStream in=zip.getInputStream(e)){bytes=in.readNBytes((int)MAX_CLASS+1);}
                    String v=find(bytes);
                    if(v!=null)return v;
                }
        }catch(IOException|RuntimeException ignored){}
        return null;
    }

    /** The version after the mark in a class file's bytes, or null. */
    static String find(byte[] bytes) {
        outer:
        for(int i=0;i+MARK.length<bytes.length;i++){
            for(int j=0;j<MARK.length;j++)if(bytes[i+j]!=MARK[j])continue outer;
            int start=i+MARK.length,end=start;
            while(end<bytes.length&&end-start<40&&bytes[end]>=0x20&&bytes[end]<0x7f)end++;
            String v=new String(bytes,start,end-start,StandardCharsets.US_ASCII).trim();
            // Bitwig writes a pre-release as "6.2 Beta 1": named as maps name it, "6.2-b1" (BitwigVersions).
            String named=BitwigVersions.normalise(v);
            if(named!=null)return named;
            if(VERSION.matcher(v).matches())return v;
        }
        return null;
    }

    /** Offline check: prints each jar's version. */
    public static void main(String[] args) {
        for(String a:args){
            long t=System.nanoTime();
            String v=read(Path.of(a));
            System.out.println("BITWIG_VERSION "+(v==null?"-":v)+" ms="+(System.nanoTime()-t)/1_000_000+" jar="+a);
        }
    }
}
