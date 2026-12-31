#!/usr/bin/env python3
"""Lambdas and method references on a renamed interface method. An invokedynamic to LambdaMetafactory names the
interface's method in its call site; the remapper translates that name like an override, so the generated class has
the method the target build calls. Covers metafactory and altMetafactory (a marker interface, bridges for a generic
parent, Serializable), a method declared on a parent interface (source inheritance edge), a mod interface extending
the renamed one, and a method reference. Stand-in classes only; the target classes are compiled alone, and every call
runs with -Xverify:all. Run from a release folder (loader/tests/), or set PATCHBAY_LOADER_ROOT."""
from pathlib import Path
import os,subprocess,tempfile,zipfile
ROOT=Path(os.environ.get('PATCHBAY_LOADER_ROOT',Path(__file__).resolve().parents[1]))
def run(*args):
    p=subprocess.run([str(a) for a in args],capture_output=True,text=True)
    if p.returncode:raise AssertionError('FAILED: '+' '.join(map(str,args))+'\n'+p.stdout+'\n'+p.stderr)
    return p.stdout
with tempfile.TemporaryDirectory(prefix='bml-lambda-remap-') as tmp:
    d=Path(tmp)
    def write(folder,name,code):
        f=d/folder/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(code);return f
    # The source build: OldFi.oldName(String) over a generic parent, so javac adds a bridge (Object)Object.
    old=[write('old','OldBase.java','public interface OldBase<T> { T oldName(T t); }'),
         write('old','OldFi.java','public interface OldFi extends OldBase<String> { String oldName(String t); }'),
         write('old','OldPlain.java','public interface OldPlain { int plainOld(int x); }'),
         write('old','OldChild.java','public interface OldChild extends OldPlain {}')]
    mod=write('old','Mod.java','''import java.io.Serializable;
public final class Mod {
    public interface Marker {}
    public interface Mine extends OldPlain {}
    static int triple(int x) { return x * 3; }
    public static Object[] all() {
        OldFi bridged = s -> s + "!";
        OldPlain lambda = x -> x + 1;
        OldPlain reference = Mod::triple;
        OldPlain marked = (OldPlain & Marker) x -> x + 2;
        OldChild inherited = x -> x + 4;
        Mine own = x -> x + 5;
        return new Object[] { bridged, lambda, reference, marked, inherited, own };
    }
    public static Object serial() { return (OldPlain & Serializable) x -> x + 6; }
}''')
    run('javac','--release','21','-d',d/'oldclasses',*old,mod)
    with zipfile.ZipFile(d/'helper.jar','w') as z:
        for c in sorted((d/'oldclasses').glob('Mod*.class')):z.write(c,c.name)
    (d/'map.tsv').write_text('\n'.join([
        'C\tOldBase\tNewBase','C\tOldFi\tNewFi','C\tOldPlain\tNewPlain','C\tOldChild\tNewChild',
        'M\tOldBase\toldName\t(Ljava/lang/Object;)Ljava/lang/Object;\tNewBase\tnewName\t(Ljava/lang/Object;)Ljava/lang/Object;',
        'M\tOldFi\toldName\t(Ljava/lang/String;)Ljava/lang/String;\tNewFi\tnewName\t(Ljava/lang/String;)Ljava/lang/String;',
        'M\tOldPlain\tplainOld\t(I)I\tNewPlain\tplainNew\t(I)I',
        'H\tOldFi\tOldBase','H\tOldChild\tOldPlain'])+'\n')
    (d/'none.tsv').write_text('')
    out=run('java','-jar',ROOT/'tools/patchbay-helper-remapper.jar',d/'helper.jar',d/'remapped.jar',d/'map.tsv',d/'none.tsv',d/'report.txt','lambda-smoke')
    assert 'lambda_interface_methods_translated=7' in out,out
    assert 'Serializable lambda on a translated method' in out,out
    # The target build alone: nothing of the source build on the class path.
    new=[write('new','NewBase.java','public interface NewBase<T> { T newName(T t); }'),
         write('new','NewFi.java','public interface NewFi extends NewBase<String> { String newName(String t); }'),
         write('new','NewPlain.java','public interface NewPlain { int plainNew(int x); }'),
         write('new','NewChild.java','public interface NewChild extends NewPlain {}')]
    run('javac','--release','21','-d',d/'newclasses',*new)
    driver=write('drv','Driver.java','''public final class Driver {
    public static void main(String[] a) throws Exception {
        Object[] all = (Object[]) Class.forName("Mod").getMethod("all").invoke(null);
        if (!((NewFi) all[0]).newName("a").equals("a!")) throw new AssertionError("lambda");
        @SuppressWarnings("unchecked") NewBase<Object> raw = (NewBase<Object>) all[0];
        if (!raw.newName("b").equals("b!")) throw new AssertionError("bridge");
        int[] want = {6, 15, 7, 9, 10};
        for (int i = 1; i < all.length; i++)
            if (((NewPlain) all[i]).plainNew(5) != want[i - 1]) throw new AssertionError("site " + i);
        if (((NewPlain) Class.forName("Mod").getMethod("serial").invoke(null)).plainNew(5) != 11) throw new AssertionError("serial");
        System.out.println("PASS");
    }
}''')
    cp=str(d/'newclasses')+os.pathsep+str(d/'remapped.jar')
    run('javac','--release','21','-cp',str(d/'newclasses'),'-d',d/'drv',driver)
    got=run('java','-Xverify:all','-cp',cp+os.pathsep+str(d/'drv'),'Driver')
    assert 'PASS' in got,got
    # The source build still runs the untranslated helper (the build it was written for).
    oldcp=str(d/'oldclasses')
    olddriver=write('drvold','DriverOld.java','''public final class DriverOld {
    public static void main(String[] a) throws Exception {
        Object[] all = (Object[]) Class.forName("Mod").getMethod("all").invoke(null);
        if (((OldPlain) all[1]).plainOld(5) != 6 || !((OldFi) all[0]).oldName("a").equals("a!")) throw new AssertionError("source build");
        System.out.println("PASS");
    }
}''')
    run('javac','--release','21','-cp',oldcp,'-d',d/'drvold',olddriver)
    assert 'PASS' in run('java','-Xverify:all','-cp',oldcp+os.pathsep+str(d/'drvold'),'DriverOld')
print('PASS: lambda and method reference interface methods translated (metafactory, altMetafactory markers, bridges, Serializable warning, inherited), target-only JVM verified')
