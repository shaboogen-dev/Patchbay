package patchbay.loader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Whether a bitwig.jar was patched by Bitwig Theme Editor, for the "has been modified" message
 * ({@link UnsupportedBitwig}). Bitwig Theme Editor adds a field {@code String colorName} to Bitwig's
 * colour class, the class whose code loads the string "transparent" (how the editor itself finds it,
 * and how it tells a jar it has already patched). Bitwig's own jars declare no such field. Read only
 * when no map is made for the installed jar; the answer is kept while the jar's size and time stay the same.
 */
final class BteJar {
    private BteJar(){}
    private static final byte[] FIELD="colorName".getBytes(StandardCharsets.US_ASCII);
    private static final Map<String,Boolean> CACHE=new ConcurrentHashMap<>();

    static boolean patched(Path jar) {
        if(jar==null)return false;
        try{
            String key=jar.toAbsolutePath()+"|"+Files.size(jar)+"|"+Files.getLastModifiedTime(jar).toMillis();
            Boolean known=CACHE.get(key);
            if(known!=null)return known;
            boolean found=scan(jar);
            CACHE.put(key,found);
            return found;
        }catch(IOException|RuntimeException ex){
            return false; // unreadable: the message stays the general one
        }
    }

    private static boolean scan(Path jar) throws IOException {
        try(ZipFile z=new ZipFile(jar.toFile())){
            Enumeration<? extends ZipEntry> entries=z.entries();
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();
                if(e.isDirectory()||!e.getName().endsWith(".class")||e.getSize()>8_000_000)continue;
                byte[] b;
                try(InputStream in=z.getInputStream(e)){b=in.readAllBytes();}
                if(indexOf(b,FIELD)>=0&&colourClassWithField(b))return true;
            }
        }
        return false;
    }

    /** Whether the class declares a field colorName of type String and has the string constant "transparent". */
    static boolean colourClassWithField(byte[] d) {
        try{
            if(d.length<10||u4(d,0)!=0xCAFEBABEL)return false;
            int n=u2(d,8),o=10;
            String[] utf=new String[n];
            int[] strings=new int[n];int stringCount=0;
            for(int i=1;i<n;i++){
                int tag=d[o]&0xff;
                switch(tag){
                    case 1->{int len=u2(d,o+1);utf[i]=new String(d,o+3,len,StandardCharsets.UTF_8);o+=3+len;}
                    case 8->{strings[stringCount++]=u2(d,o+1);o+=3;}
                    case 7,16,19,20->o+=3;
                    case 15->o+=4;
                    case 3,4,9,10,11,12,17,18->o+=5;
                    case 5,6->{o+=9;i++;}
                    default->{return false;}
                }
            }
            boolean transparent=false;
            for(int i=0;i<stringCount;i++)if("transparent".equals(utf[strings[i]]))transparent=true;
            if(!transparent)return false;
            o+=6;                       // access, this, super
            o+=2+2*u2(d,o);             // interfaces
            int fields=u2(d,o);o+=2;
            for(int f=0;f<fields;f++){
                String name=utf[u2(d,o+2)],desc=utf[u2(d,o+4)];
                if("colorName".equals(name)&&"Ljava/lang/String;".equals(desc))return true;
                int attrs=u2(d,o+6);o+=8;
                for(int a=0;a<attrs;a++)o+=6+(int)u4(d,o+2);
            }
            return false;
        }catch(RuntimeException ex){
            return false;
        }
    }

    private static int indexOf(byte[] hay,byte[] needle){
        outer:for(int i=0;i+needle.length<=hay.length;i++){
            for(int j=0;j<needle.length;j++)if(hay[i+j]!=needle[j])continue outer;
            return i;
        }
        return -1;
    }
    private static int u2(byte[] d,int o){return ((d[o]&0xff)<<8)|(d[o+1]&0xff);}
    private static long u4(byte[] d,int o){return ((long)u2(d,o)<<16)|u2(d,o+2);}
}
