package patchbay.loader;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Patchbay's only network code: reads public GitHub repositories through GitHub's REST API, without
 * signing in. HTTPS only; plain HTTP is accepted only from this computer (127.0.0.1, localhost), which
 * the offline tests use as a stand-in for GitHub ({@code -Dpatchbay.github.api=http://127.0.0.1:<port>}).
 * Uses {@link HttpURLConnection} (java.base): Bitwig's own Java, which runs Patchbay, has no java.net.http.
 */
final class GitHub {
    private GitHub(){}

    /** Bytes received from GitHub since Patchbay started (answers, parts of files, downloads). */
    static final java.util.concurrent.atomic.AtomicLong RECEIVED=new java.util.concurrent.atomic.AtomicLong();

    /** The API's address; the tests point it at a local stand-in. */
    static String api(){
        String a=System.getProperty("patchbay.github.api","https://api.github.com");
        return a.endsWith("/")?a.substring(0,a.length()-1):a;
    }

    private static final Pattern REPO=Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})/[A-Za-z0-9._-]{1,100}");
    private static final Pattern URL_FORM=Pattern.compile("(?i)^(?:https?://)?(?:www\\.)?github\\.com/([^/?#]+)/([^/?#]+?)(?:\\.git)?(?:[/?#].*)?$");

    /** "owner/repo" from what someone pasted ("owner/repo", a github.com address); null when it is neither. */
    static String repo(String pasted){
        if(pasted==null)return null;
        String s=pasted.strip();
        Matcher m=URL_FORM.matcher(s);
        if(m.matches())s=m.group(1)+"/"+m.group(2);
        if(s.endsWith(".git"))s=s.substring(0,s.length()-4);
        if(s.endsWith("/"))s=s.substring(0,s.length()-1);
        return REPO.matcher(s).matches()&&!s.endsWith("/.")&&!s.endsWith("/..")?s:null;
    }

    /** An answer: its status (200, 304, …), its body (empty for 304) and its ETag. */
    record Answer(int status,String body,String etag){}

    /** GETs an API path ("/repos/o/r/releases?per_page=30"); {@code etag}, when given, asks only for a change (304). */
    static Answer get(String path,String etag) throws IOException {
        HttpURLConnection c=open(api()+path);
        c.setRequestProperty("Accept","application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
        if(etag!=null&&!etag.isBlank())c.setRequestProperty("If-None-Match",etag);
        try{
            int status=c.getResponseCode();
            if(status==304)return new Answer(304,"",etag);
            if(status!=200)throw new IOException(problem(c,status));
            try(InputStream in=c.getInputStream()){
                byte[] body=limited(in,8_000_000,"GitHub's answer");RECEIVED.addAndGet(body.length);
                return new Answer(200,new String(body,StandardCharsets.UTF_8),c.getHeaderField("ETag"));
            }
        }finally{c.disconnect();}
    }

    /** Downloads {@code url} to {@code target} (written beside it first, then moved), at most {@code max}
     *  bytes. {@code sha256}, when given, must match. Returns the file's SHA-256 (hex). */
    static String download(String url,Path target,long max,String sha256) throws IOException {return download(url,target,max,sha256,x->{});}
    /** As above; {@code progress} hears how many bytes have come so far. */
    static String download(String url,Path target,long max,String sha256,java.util.function.LongConsumer progress) throws IOException {
        HttpURLConnection c=open(url);
        c.setRequestProperty("Accept","application/octet-stream");
        Path part=target.resolveSibling(target.getFileName()+".part");
        try{
            int status=c.getResponseCode();
            if(status!=200)throw new IOException(problem(c,status));
            long length=c.getContentLengthLong();
            if(length>max)throw new IOException("the file is larger than "+(max/1_000_000)+" MB");
            Files.createDirectories(target.getParent());
            MessageDigest d=sha();
            try(InputStream in=c.getInputStream();OutputStream out=Files.newOutputStream(part)){
                byte[] buf=new byte[65536];long total=0;
                for(int n;(n=in.read(buf))!=-1;){
                    total+=n;
                    if(total>max)throw new IOException("the file is larger than "+(max/1_000_000)+" MB");
                    d.update(buf,0,n);out.write(buf,0,n);RECEIVED.addAndGet(n);progress.accept(total);
                }
            }
            String got=HexFormat.of().formatHex(d.digest());
            if(sha256!=null&&!sha256.isBlank()&&!sha256.equalsIgnoreCase(got))
                throw new Mismatch();
            Files.move(part,target,StandardCopyOption.REPLACE_EXISTING);
            return got;
        }finally{
            c.disconnect();
            Files.deleteIfExists(part);
        }
    }

    /** The first {@code n} bytes of a file (fewer when it is smaller): a ranged request, or, when the server
     *  sends whole files only, the start of the whole answer. */
    static byte[] head(String url,long size,int n) throws IOException {
        int want=(int)Math.max(0,Math.min(n,size>0?size:n));
        if(want==0)return new byte[0];
        try{return new Ranged(url).get(0,want-1);}
        catch(NoRanges whole){
            HttpURLConnection c=open(url);
            c.setRequestProperty("Accept","application/octet-stream");
            try{
                int status=c.getResponseCode();
                if(status!=200)throw new IOException(problem(c,status));
                try(InputStream in=c.getInputStream()){byte[] b=in.readNBytes(want);RECEIVED.addAndGet(b.length);return b;}
            }finally{c.disconnect();}
        }
    }

    /** A link someone pasted, as the address of the file itself: a GitHub file page
     *  (github.com/o/r/blob/ref/path) becomes its raw address; anything else is returned as it is. */
    static String fileLink(String pasted){
        String s=pasted==null?"":pasted.strip();
        Matcher m=BLOB.matcher(s);
        if(m.matches())return "https://raw.githubusercontent.com/"+m.group(1)+"/"+m.group(2)+"/"+m.group(3);
        return s;
    }
    private static final Pattern BLOB=Pattern.compile("(?i)^(?:https?://)?(?:www\\.)?github\\.com/([^/?#]+/[^/?#]+)/blob/([^/?#]+)/([^?#]+)(?:[?#].*)?$");

    // ---- reading a ZIP's mod.json without downloading the ZIP ----------------------------------------

    /** What a ZIP on GitHub holds: its one top folder ({@code top}; null when it has none or several) and
     *  that folder's mod.json ({@code manifest}; null when the ZIP isn't a single mod's folder). */
    record Peek(String top,byte[] manifest){}
    /** The server can't answer with parts of the file (or the ZIP is one this reader doesn't handle):
     *  download it in full instead. */
    static final class NoRanges extends IOException {NoRanges(String why){super(why);}}

    /** Reads only the ZIP's mod.json (see {@link RemoteZip}). A ZIP with more than one top folder, a file
     *  outside its folder, or no mod.json isn't a mod (as {@link ModInstaller#check} would say). */
    static Peek peek(String url,long size) throws IOException {
        RemoteZip z=RemoteZip.open(url,size);
        if(z.huge())return new Peek(null,null);
        String top=z.top();
        if(top==null)return new Peek(null,null);
        RemoteZip.Item manifest=z.find(top+"/mod.json");
        if(manifest==null)return new Peek(top,null);
        return new Peek(top,z.read(List.of(manifest),4_000_000).get(manifest.name()));
    }

    /**
     * A ZIP on a server that answers ranged requests, read without downloading it: its end record and
     * central directory first (a few KB from the end of the file), then only the files asked for, whole
     * spans of neighbouring files in one request. Throws {@link NoRanges} when the server sends whole files
     * only, or anything looks unusual (ZIP64, an unknown compression): download the file instead.
     */
    static final class RemoteZip {
        /** One file or folder in the central directory. */
        record Item(String name,int method,long compressed,long size,long offset){boolean folder(){return name.endsWith("/");}}
        private final Ranged r;private final long cdOffset;private final List<Item> items;private final boolean huge;
        private RemoteZip(Ranged r,long cdOffset,List<Item> items,boolean huge){this.r=r;this.cdOffset=cdOffset;this.items=items;this.huge=huge;}
        List<Item> items(){return items;}
        /** Not a mod, seen without reading all of its directory: tens of thousands of files, or (a large
         *  directory) two top folders among its first entries. */
        boolean huge(){return huge;}

        static RemoteZip open(String url,long size) throws IOException {
            if(size<22)throw new NoRanges("too small for a ZIP");
            Ranged r=new Ranged(url);
            // The end record is the last 22 bytes unless the ZIP has a comment: 4 KB first, 64 KB if needed.
            long tailStart=Math.max(0,size-4096);
            byte[] tail=r.get(tailStart,size-1);
            int end=endRecord(tail);
            if(end<0&&tailStart>0){tailStart=Math.max(0,size-(65535+22));tail=r.get(tailStart,size-1);end=endRecord(tail);}
            if(end<0)throw new NoRanges("no end record");
            int entries=u16(tail,end+10);long cdSize=u32(tail,end+12),cdOffset=u32(tail,end+16);
            if(entries==0xFFFF||cdSize==0xFFFFFFFFL||cdOffset==0xFFFFFFFFL)throw new NoRanges("ZIP64");
            if(cdSize>4_000_000)return new RemoteZip(r,cdOffset,List.of(),true);
            byte[] cd;
            if(cdSize==0)cd=new byte[0];
            else if(cdOffset>=tailStart&&cdOffset+cdSize<=tailStart+end)cd=Arrays.copyOfRange(tail,(int)(cdOffset-tailStart),(int)(cdOffset-tailStart+cdSize));
            else if(cdSize>65536){
                // A large directory (a bundle of many files): its first 16 KB usually show two top folders.
                byte[] head=r.get(cdOffset,cdOffset+16_383);
                Set<String> tops=new HashSet<>();
                for(int p=0;p+46<=head.length&&u32(head,p)==0x02014b50L;){
                    int nl=u16(head,p+28),xl=u16(head,p+30),cl=u16(head,p+32);
                    if(p+46+nl>head.length)break;
                    String name=new String(head,p+46,nl,StandardCharsets.UTF_8);
                    int slash=name.indexOf('/');
                    if(slash<=0||tops.add(name.substring(0,slash))&&tops.size()>1)return new RemoteZip(r,cdOffset,List.of(),true);
                    p+=46+nl+xl+cl;
                }
                cd=r.get(cdOffset,cdOffset+cdSize-1);
            }else cd=r.get(cdOffset,cdOffset+cdSize-1);
            List<Item> items=new ArrayList<>();
            for(int p=0,n=0;n<entries;n++){
                if(p+46>cd.length||u32(cd,p)!=0x02014b50L)throw new NoRanges("the central directory can't be read");
                int m=u16(cd,p+10);long cs=u32(cd,p+20),us=u32(cd,p+24);int nl=u16(cd,p+28),xl=u16(cd,p+30),cl=u16(cd,p+32);long lo=u32(cd,p+42);
                if(p+46+nl>cd.length||lo>=cdOffset)throw new NoRanges("the central directory can't be read");
                items.add(new Item(new String(cd,p+46,nl,StandardCharsets.UTF_8),m,cs,us,lo));
                p+=46+nl+xl+cl;
            }
            return new RemoteZip(r,cdOffset,List.copyOf(items),false);
        }
        private static int endRecord(byte[] tail){
            for(int i=tail.length-22;i>=0;i--)if(u32(tail,i)==0x06054b50L)return i;
            return -1;
        }
        /** The one top folder every entry is in; null when there are several, or a file outside any folder. */
        String top(){
            String top=null;
            for(Item i:items){
                int slash=i.name().indexOf('/');
                if(slash<=0)return null;
                String first=i.name().substring(0,slash);
                if(top==null)top=first;else if(!top.equals(first))return null;
            }
            return top;
        }
        Item find(String name){for(Item i:items)if(i.name().equals(name))return i;return null;}

        /** The files {@code wanted}, unpacked (each at most {@code max} bytes), by name. Neighbouring files
         *  (gaps under 32 KB) come in one request. */
        Map<String,byte[]> read(Collection<Item> wanted,long max) throws IOException {
            List<Item> byOffset=new ArrayList<>(items);byOffset.sort(Comparator.comparingLong(Item::offset));
            Map<Item,Long> endOf=new HashMap<>();
            for(int i=0;i<byOffset.size();i++)endOf.put(byOffset.get(i),i+1<byOffset.size()?byOffset.get(i+1).offset():cdOffset);
            List<Item> want=new ArrayList<>(wanted);want.sort(Comparator.comparingLong(Item::offset));
            Map<String,byte[]> out=new LinkedHashMap<>();
            for(int i=0;i<want.size();){
                long from=want.get(i).offset(),to=endOf.get(want.get(i));
                int j=i+1;
                while(j<want.size()&&want.get(j).offset()-to<32_768){to=endOf.get(want.get(j));j++;}
                if(to<=from)throw new NoRanges("the ZIP's files overlap");
                byte[] span=r.get(from,to-1);
                for(int k=i;k<j;k++){
                    Item it=want.get(k);
                    if(it.compressed()>max||it.size()>max)throw new IOException(it.name()+" is too large");
                    int at=(int)(it.offset()-from);
                    if(at+30>span.length||u32(span,at)!=0x04034b50L)throw new NoRanges("a file's header can't be read");
                    int start=at+30+u16(span,at+26)+u16(span,at+28);
                    if(start+it.compressed()>span.length)throw new NoRanges("a file runs past its place");
                    out.put(it.name(),unpack(Arrays.copyOfRange(span,start,(int)(start+it.compressed())),it,max));
                }
                i=j;
            }
            return out;
        }
        /** The first {@code n} bytes of each file {@code wanted}, by name, without reading the files whole: one
         *  request per file for its local header and a little more than {@code n} bytes of its data, partly unpacked. */
        Map<String,byte[]> heads(Collection<Item> wanted,int n) throws IOException {
            List<Item> byOffset=new ArrayList<>(items);byOffset.sort(Comparator.comparingLong(Item::offset));
            Map<Item,Long> endOf=new HashMap<>();
            for(int i=0;i<byOffset.size();i++)endOf.put(byOffset.get(i),i+1<byOffset.size()?byOffset.get(i+1).offset():cdOffset);
            Map<String,byte[]> out=new LinkedHashMap<>();
            for(Item it:wanted){
                long from=it.offset(),end=endOf.getOrDefault(it,cdOffset);
                // The local header (30 bytes, its name and extra field) and at most twice n of the data.
                long to=Math.min(end,from+30+1024+Math.min(it.compressed(),2L*n+1024));
                if(to<=from)throw new NoRanges("the ZIP's files overlap");
                byte[] span=r.get(from,to-1);
                if(span.length<30||u32(span,0)!=0x04034b50L)throw new NoRanges("a file's header can't be read");
                int start=30+u16(span,26)+u16(span,28);
                if(start>span.length)throw new NoRanges("a file's header can't be read");
                int have=(int)Math.min(it.compressed(),span.length-start);
                byte[] data=Arrays.copyOfRange(span,start,start+have);
                if(it.method()==0){out.put(it.name(),Arrays.copyOf(data,Math.min(n,data.length)));continue;}
                if(it.method()!=8)throw new NoRanges(it.name()+" is compressed in an unusual way");
                Inflater inf=new Inflater(true);
                try{
                    inf.setInput(data);
                    ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[4096];
                    while(o.size()<n&&!inf.finished()){
                        int k=inf.inflate(buf);
                        if(k==0&&(inf.needsInput()||inf.needsDictionary()))break;
                        o.write(buf,0,k);
                    }
                    byte[] b=o.toByteArray();
                    out.put(it.name(),Arrays.copyOf(b,Math.min(n,b.length)));
                }catch(DataFormatException bad){throw new NoRanges(it.name()+" can't be unpacked");}
                finally{inf.end();}
            }
            return out;
        }
        private static byte[] unpack(byte[] data,Item it,long max) throws IOException {
            if(it.method()==0)return data;
            if(it.method()!=8)throw new NoRanges(it.name()+" is compressed in an unusual way");
            Inflater inf=new Inflater(true);
            try{
                inf.setInput(data);
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];
                while(!inf.finished()){
                    int k=inf.inflate(buf);
                    if(k==0&&(inf.needsInput()||inf.needsDictionary()))break;
                    out.write(buf,0,k);
                    if(out.size()>max)throw new IOException(it.name()+" is too large");
                }
                return out.toByteArray();
            }catch(DataFormatException bad){throw new NoRanges(it.name()+" can't be unpacked");}
            finally{inf.end();}
        }
    }
    private static int u16(byte[] b,int i){return (b[i]&0xff)|(b[i+1]&0xff)<<8;}
    private static long u32(byte[] b,int i){return (u16(b,i)|(long)u16(b,i+2)<<16)&0xFFFFFFFFL;}

    /** Ranged GETs of one file; GitHub's redirect to where the file is stored is followed once and kept. */
    private static final class Ranged {
        private String url;
        Ranged(String url){this.url=url;}
        /** Bytes {@code from} to {@code to}, both included. */
        byte[] get(long from,long to) throws IOException {
            for(int hop=0;hop<6;hop++){
                HttpURLConnection c=open(url);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("Accept","application/octet-stream");
                c.setRequestProperty("Range","bytes="+from+"-"+to);
                try{
                    int status=c.getResponseCode();
                    if(status==301||status==302||status==303||status==307||status==308){
                        String location=c.getHeaderField("Location");
                        if(location==null)throw new NoRanges("a redirect without an address");
                        try{url=URI.create(url).resolve(location).toString();}catch(IllegalArgumentException bad){throw new NoRanges("a redirect to "+location);}
                        continue;
                    }
                    if(status!=206)throw new NoRanges("the server sends whole files only ("+status+")");
                    String range=c.getHeaderField("Content-Range");
                    if(range==null||!range.startsWith("bytes "+from+"-"))throw new NoRanges("the server sent another part");
                    int length=(int)(to-from+1);
                    try(InputStream in=c.getInputStream()){
                        byte[] b=in.readNBytes(length+1);
                        RECEIVED.addAndGet(b.length);
                        if(b.length!=length)throw new NoRanges("the server sent another part");
                        return b;
                    }
                }finally{c.disconnect();}
            }
            throw new NoRanges("too many redirects");
        }
    }

    /** A download that doesn't match GitHub's checksum for it. */
    static final class Mismatch extends IOException {
        Mismatch(){super("the download doesn't match GitHub's checksum for it");}
    }

    /** A file's SHA-256 (hex). */
    static String sha256(Path file) throws IOException {
        MessageDigest d=sha();
        try(InputStream in=Files.newInputStream(file)){
            byte[] buf=new byte[65536];
            for(int n;(n=in.read(buf))!=-1;)d.update(buf,0,n);
        }
        return HexFormat.of().formatHex(d.digest());
    }

    private static MessageDigest sha(){
        try{return MessageDigest.getInstance("SHA-256");}catch(Exception ex){throw new IllegalStateException(ex);}
    }

    private static HttpURLConnection open(String url) throws IOException {
        URI u;
        try{u=URI.create(url);}catch(IllegalArgumentException bad){throw new IOException("not an address: "+url);}
        String scheme=u.getScheme()==null?"":u.getScheme().toLowerCase(Locale.ROOT),host=u.getHost()==null?"":u.getHost();
        boolean local=host.equals("127.0.0.1")||host.equalsIgnoreCase("localhost");
        if(!scheme.equals("https")&&!(scheme.equals("http")&&local))throw new IOException("only HTTPS addresses are used ("+url+")");
        HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();
        c.setConnectTimeout(10_000);c.setReadTimeout(30_000);
        c.setInstanceFollowRedirects(true);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent",AppText.NAME+"/"+BmlService.VERSION);
        return c;
    }

    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    /** One line saying why GitHub refused. */
    private static String problem(HttpURLConnection c,int status){
        if((status==403||status==429)&&"0".equals(c.getHeaderField("X-RateLimit-Remaining"))){
            String reset=c.getHeaderField("X-RateLimit-Reset");
            String when="";
            try{if(reset!=null)when=" (until "+TIME.format(Instant.ofEpochSecond(Long.parseLong(reset.strip())))+")";}catch(NumberFormatException ignored){}
            return "GitHub's limit of 60 checks an hour is used up"+when;
        }
        if(status==404)return "GitHub has no such public repository or file";
        return "GitHub answered "+status;
    }

    private static byte[] limited(InputStream in,int max,String what) throws IOException {
        byte[] b=in.readNBytes(max+1);
        if(b.length>max)throw new IOException(what+" is too large");
        return b;
    }
}
