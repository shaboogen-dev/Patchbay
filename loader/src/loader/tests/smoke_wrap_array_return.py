#!/usr/bin/env python3
"""WRAP_RETURN (WRAP_OBJECT_RETURN) on a method returning an array, as Framework: Themes' colour filters need
(Bitwig computes deactivated device, track and clip colours in methods returning double[]).

  1. The patcher wraps a double[] and a String[][] return, at the final return and at every return; the
     patched class passes -Xverify:all and returns what the hook returns.
  2. Through the preparer, with the hook guard: a working hook changes the colour, a throwing hook gives
     Bitwig's own array back (logged once), both -Xverify:all.
  3. A primitive return (int) is still refused.

Run from a release folder: python loader/tests/smoke_wrap_array_return.py (JDK 21+ on PATH). Temporary folders
and a temporary install with config/portable only. Prints WRAP_ARRAY_RETURN_OK.
"""
from pathlib import Path
import json,os,shutil,subprocess,tempfile
from smoke_java_preparer import ENV,install,bitwig,builds

S=Path(__file__).resolve().parents[2]
TOOL=S/'loader/tools/patchbay-mod-preparer.jar'

def run(*args,ok=True,env=None):
    p=subprocess.run([str(a) for a in args],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,env=env)
    if ok and p.returncode:raise AssertionError(f"Command {args} failed {p.returncode}:\n{p.stdout}")
    return p

def write(path,text):
    path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);return path

T=Path(tempfile.mkdtemp(prefix='bml-wrap-array-'))
try:
    write(T/'src/Tint.java','public class Tint {'
        ' public double[] colour(boolean off) { if (off) return new double[] {0.5, 0.5, 0.5}; return new double[] {0.1, 0.2, 0.3}; }'
        ' public String[][] names() { return new String[][] {{"a"}}; }'
        ' public int count() { return 1; } }')
    write(T/'src/Bridge.java','public class Bridge {'
        ' public static double[] dim(double[] c, Object self) { return new double[] {c[0] * 2, c[1] * 2, c[2] * 2}; }'
        ' public static String[][] more(String[][] n) { return new String[][] {{"a", "b"}}; } }')
    run('javac','--release','21','-d',T/'c',*(T/'src').glob('*.java'))
    tint=T/'c/Tint.class'
    for cmd,out in (('patch-class-wrap-object','final.class'),('patch-class-wrap-object-all','all.class')):
        p=run('java','-jar',TOOL,cmd,tint,T/out,'colour','(Z)[D','Bridge','dim','([DLjava/lang/Object;)[D','this')
        assert 'PATCH_OK' in p.stdout and 'cast=[D' in p.stdout,p.stdout
    p=run('java','-jar',TOOL,'patch-class-wrap-object',T/'final.class',T/'both.class','names','()[[Ljava/lang/String;','Bridge','more','([[Ljava/lang/String;)[[Ljava/lang/String;')
    assert 'cast=[[Ljava/lang/String;' in p.stdout,p.stdout
    p=run('java','-jar',TOOL,'patch-class-wrap-object',tint,T/'int.class','count','()I','Bridge','dim','([DLjava/lang/Object;)[D',ok=False)
    assert p.returncode and 'requires an object or array return descriptor' in p.stdout,p.stdout
    write(T/'m/M.java','public class M { public static void main(String[] a) { Tint t = new Tint();'
        ' System.out.println(java.util.Arrays.toString(t.colour(false)) + " " + java.util.Arrays.toString(t.colour(true)) + " " + t.names()[0].length); } }')
    for patched,want in (('final.class','[0.2, 0.4, 0.6] [0.5, 0.5, 0.5] 1'),('all.class','[0.2, 0.4, 0.6] [1.0, 1.0, 1.0] 1'),
                         ('both.class','[0.2, 0.4, 0.6] [0.5, 0.5, 0.5] 2')):
        r=T/('run-'+patched);shutil.copytree(T/'c',r);shutil.copy(T/patched,r/'Tint.class')
        run('javac','-cp',r,'-d',r,T/'m/M.java')
        out=run('java','-Xverify:all','-cp',r,'M').stdout.strip()
        assert out==want,(patched,out)
    print('PASS 1: double[] and String[][] returns wrapped at the final return and at every return, verified')

    for name,body,want in (('works','return new double[] {c[0] * 2, c[1] * 2, c[2] * 2};','[0.2, 0.4, 0.6]'),
                           ('throws','throw new IllegalStateException("theme broke");','[0.1, 0.2, 0.3]')):
        base=T/name;base.mkdir()
        root,loader,mods=install(base);bin=bitwig(base)
        shutil.copytree(T/'c',base/'jarclasses',ignore=shutil.ignore_patterns('Bridge.class'))
        run('jar','cf',bin/'bitwig.jar','-C',base/'jarclasses','.')
        builds(loader,bin/'bitwig.jar','windows-6.1.4')
        write(base/'h/Hooks.java','public class Hooks { public static double[] dim(double[] c, Tint self) { '+body+' } }')
        run('javac','--release','21','-cp',bin/'bitwig.jar','-d',base/'hc',base/'h/Hooks.java')
        mod=mods/'tint';mod.mkdir()
        run('jar','cf',mod/'helper.jar','-C',base/'hc','.')
        (mod/'mod.json').write_text(json.dumps({'manifest_version':2,
            'mod':{'id':'tint','name':'Tint','version':'1.0','author':'Test','description':'Synthetic array return'},
            'built_against':{'bitwig_version':'6.1.4','platform':'windows','architecture':'x64'},
            'helper':{'jar':'helper.jar','class':'Hooks'},
            'targets':{'colour':{'kind':'method','owner':'Tint','name':'colour','descriptor':'(Z)[D'}},
            'hooks':[{'id':'dim','transform':'WRAP_OBJECT_RETURN','target':'colour','bridge':{'method':'dim','descriptor':'([DLTint;)[D','args':['this']}}],
            'trace_targets':[]}))
        p=run('java','-cp',loader/'app/patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',bin,'--mods-root',mods,
              env={**ENV,'PATCHBAY_PREPARE_FRESH':'1'})
        assert 'PREPARE_OK' in p.stdout,p.stdout
        report=(loader/'mod-runtime/transform-report.txt').read_text()
        assert 'HOOK_GUARD\ttint::dim' in report and 'DEEP_VERIFY_OK' in report,report
        rt=loader/'mod-runtime'
        write(base/'d/D.java','public class D { public static void main(String[] a) { for (int i = 0; i < 3; i++) System.out.println(java.util.Arrays.toString(new Tint().colour(false))); } }')
        run('javac','-cp',bin/'bitwig.jar','-d',base/'dc',base/'d/D.java')
        cp=os.pathsep.join(map(str,[rt/'deep-verify-replacements.jar',rt/'helper.jar',bin/'bitwig.jar',base/'dc']))
        out=run('java','-Xverify:all','-cp',cp,'D',env={**ENV,'BML_MOD_CONFIG':str(rt/'mod-bindings.properties')}).stdout
        lines=[l for l in out.splitlines() if l.startswith('[0')]
        assert lines==[want]*3,out
        if name=='throws':assert out.count('hook dim threw java.lang.IllegalStateException')==1,out
    print('PASS 2: through the preparer, a working array hook changes the value; a throwing one returns Bitwig\'s, logged once')
    print('PASS 3: an int return is refused')
    print('WRAP_ARRAY_RETURN_OK')
finally:
    shutil.rmtree(T,ignore_errors=True)
