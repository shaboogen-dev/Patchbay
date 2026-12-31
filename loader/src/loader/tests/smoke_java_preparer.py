#!/usr/bin/env python3
"""Synthetic JavaPreparer tests; never modifies real Bitwig, installed mods or the per-user settings folder.
Requires JDK 21+ and Python 3. No third-party dependencies. Run from a release folder (loader/tests/).

Also the shared fixture for the other preparer smoke tests (install, bitwig, builds, remap): a temporary install
holds a copy of the release's loader and config/portable, so its settings stay in its own folders.
"""
import gzip,hashlib,json,os,shutil,subprocess,tempfile,zipfile
from pathlib import Path

SRC=Path(__file__).resolve().parents[2]
ENV={k:v for k,v in os.environ.items() if not k.startswith('BML_')}
def command(args,env=None,ok=True):
    p=subprocess.run([str(a) for a in args],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,env={**ENV,'PATCHBAY_PREPARE_FRESH':'1',**(env or {})})
    if ok and p.returncode:raise AssertionError(f"Command failed ({p.returncode}): {args}\n{p.stdout}")
    return p

def dump(path,data):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(data,indent=2),encoding='utf-8')

def install(base):
    """A temporary install in base/bml with config/portable and a copy of the release's loader: (root, loader, mods)."""
    root=base/'bml';loader=root/'loader';mods=root/'mods'
    shutil.copytree(SRC/'loader',loader,ignore=shutil.ignore_patterns('mod-runtime','build','tests'))
    (root/'config').mkdir(parents=True);(root/'config/portable').write_text('')
    if not (root/'config/portable').is_file():raise SystemExit('No config/portable: refusing to run')
    mods.mkdir(exist_ok=True)
    return root,loader,mods

def bitwig(base):
    """A stand-in Bitwig folder base/bitwig: returns its bin/ (for bitwig.jar); the JDK running the tests is its bundled jre."""
    folder=base/'bitwig';bin=folder/'bin';bin.mkdir(parents=True)
    jdk=Path(shutil.which('java')).resolve().parent.parent
    shutil.copytree(jdk,folder/'jre',ignore=shutil.ignore_patterns('jmods','include','legal','demo','man','src.zip'))
    return bin

def builds(loader,jar,key='windows-6.1.3',others=()):
    """The build table (loader/compatibility/builds.json): jar is build key; others are further build keys, with no jar."""
    rows=[]
    for k in (key,*others):
        platform,version=k.split('-',1)
        sha=hashlib.sha256(Path(jar).read_bytes()).hexdigest() if k==key else hashlib.sha256(k.encode()).hexdigest()
        rows.append({'build_key':k,'bitwig_version':version,'platform':platform,'architecture':'x64','bitwig_jar_sha256':sha})
    dump(loader/'compatibility/builds.json',{'format_version':2,'builds':rows})

def remap(loader,rows,source='windows-6.1.3',target='windows-6.1.4'):
    """The remap from source to target: rows are C/M/F/H tuples, as a map pack's remap/<source>__<target>.tsv.gz."""
    path=loader/'compatibility/remap'/f'{source}__{target}.tsv.gz';path.parent.mkdir(parents=True,exist_ok=True)
    with gzip.open(path,'wt',encoding='utf-8',newline='\n') as z:z.write(''.join('\t'.join(r)+'\n' for r in rows))
    return path

def main():
 with tempfile.TemporaryDirectory(prefix='bml-java-core-test-') as d:
    test=Path(d); root,loader,mods=install(test)
    bin=bitwig(test)
    src=test/'src'; classes=test/'vendor-classes';(src/'com'/'example').mkdir(parents=True)
    (src/'com'/'example'/'Foo.java').write_text('package com.example; public class Foo { public void tick() { System.out.println("tick"); } }')
    command(['javac','-d',classes,src/'com'/'example'/'Foo.java'])
    command(['jar','cf',bin/'bitwig.jar','-C',classes,'.'])
    builds(loader,bin/'bitwig.jar')
    metadata=lambda ident:{'id':ident,'name':ident,'version':'1.0','author':'Test','description':'Synthetic test only'}
    base=lambda ident:{'manifest_version':2,'mod':metadata(ident),'built_against':{'bitwig_version':'6.1.3','platform':'windows','architecture':'x64'},
        'targets':{'tick':{'kind':'method','owner':'com/example/Foo','name':'tick','descriptor':'()V'}},'hooks':[],'trace_targets':[{'id':'tick','target':'tick'}]}
    mod=mods/'first';mod.mkdir();(mod/'config').mkdir();(mod/'config'/'prefs.txt').write_text('hello')
    m=base('first');m['resources']={'prefs':{'kind':'file','path':'config/prefs.txt','persistence':'preserve'}};dump(mod/'mod.json',m)
    cmd=['java','-cp',loader/'app'/'patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',bin,'--mods-root',mods]
    p=command(cmd)
    rt=loader/'mod-runtime';assert 'PREPARE_OK' in p.stdout and 'transforms=0' in p.stdout,p.stdout
    assert 'persistence=preserve' in (rt/'mod-bindings.properties').read_text()
    assert 'EXACT' in (rt/'target-resolution.tsv').read_text()
    print('PASS 1: trace-only mod, EXACT resolution, preserved resource and inert class replacement')
    # Selected-none should suppress a manifest that is valid but not requested.
    file=test/'enabled.txt';file.write_text('');p=command(cmd,{'PATCHBAY_MOD_SELECTION_ACTIVE':'1','PATCHBAY_ENABLED_MODS_FILE':str(file)})
    assert 'mods=0 transforms=0' in p.stdout
    print('PASS 2: explicit empty selection produces no loaded mods')
    file.write_text('not-installed\n');p=command(cmd,{'PATCHBAY_MOD_SELECTION_ACTIVE':'1','PATCHBAY_ENABLED_MODS_FILE':str(file)},False)
    assert p.returncode and 'Selected mod not installed' in p.stdout
    print('PASS 3: missing requested mod fails closed')
    # Broken unselected installations must remain diagnosable but must not
    # prevent requested valid mods from preparing.
    broken=mods/'broken';broken.mkdir();dump(broken/'mod.json',{'manifest_version':2,'mod':{'id':'broken','name':False}})
    file.write_text('first\n')
    p=command(cmd,{'PATCHBAY_MOD_SELECTION_ACTIVE':'1','PATCHBAY_ENABLED_MODS_FILE':str(file)})
    assert 'mods=1 transforms=0' in p.stdout,p.stdout
    file.write_text('broken\n')
    p=command(cmd,{'PATCHBAY_MOD_SELECTION_ACTIVE':'1','PATCHBAY_ENABLED_MODS_FILE':str(file)},False)
    assert p.returncode and 'Selected mod' in p.stdout and 'broken' in p.stdout,p.stdout
    shutil.rmtree(broken)
    print('PASS 3a: malformed unselected package isolated; selected malformed package blocked')
    m['mod']['documentation']='readme'
    m['resources']['readme']={'kind':'file','path':'missing-readme.md','media_type':'text/markdown'}
    dump(mod/'mod.json',m)
    file.write_text('first\n')
    p=command(cmd,{'PATCHBAY_MOD_SELECTION_ACTIVE':'1','PATCHBAY_ENABLED_MODS_FILE':str(file)})
    assert 'PREPARE_OK' in p.stdout and 'Optional Markdown documentation missing' in p.stdout,p.stdout
    m['mod'].pop('documentation');m['resources'].pop('readme');dump(mod/'mod.json',m)
    print('PASS 3b: absent optional Markdown is diagnostic-only; executable resources still validated')
    m['resources']['prefs']['path']='../outside.txt';dump(mod/'mod.json',m)
    p=command(cmd,ok=False);assert p.returncode and 'escapes package root' in p.stdout
    print('PASS 4: resource traversal rejected')
    m['resources']['prefs']['path']='config/prefs.txt';dump(mod/'mod.json',m)
    # Build two independent helper JARs. Both target the same method.
    helperSrc=test/'helper-sources';helperClasses=test/'helper-classes'
    for modid,word in [('first','first'),('second','second')]:
        folder=mods/modid;folder.mkdir(exist_ok=True)
        (helperSrc/'demo').mkdir(parents=True,exist_ok=True)
        source=helperSrc/'demo'/(modid.title()+'Bridge.java')
        source.write_text('package demo; public class '+modid.title()+'Bridge { public static void entry() { System.out.println("'+word+'"); }}')
        command(['javac','-d',helperClasses,source]);command(['jar','cf',folder/'helper.jar','-C',helperClasses,'demo/'+modid.title()+'Bridge.class'])
        manifest=m if modid=='first' else base(modid)
        manifest['helper']={'jar':'helper.jar','class':'demo.'+modid.title()+'Bridge'}
        manifest['hooks']=[{'id':'entry','transform':'INSERT_AT_ENTRY','target':'tick','bridge':{'method':'entry','descriptor':'()V','args':[]}}]
        dump(folder/'mod.json',manifest)
    p=command(cmd);assert 'mods=2 transforms=2 replacement_classes=1' in p.stdout,p.stdout
    assert 'DEEP_VERIFY_OK' in (rt/'transform-report.txt').read_text()
    assert len((rt/'composition-report.tsv').read_text().splitlines())==3
    print('PASS 6: two-mod shared INSERT_AT_ENTRY hooks compose and deep-verify')
    # Verify actual execution order of injected methods, not just metadata.
    driverSrc=test/'Main.java';driverSrc.write_text('public class Main { public static void main(String[] a) { new com.example.Foo().tick(); }}')
    command(['javac','-cp',bin/'bitwig.jar','-d',test/'driver',driverSrc])
    cp=os.pathsep.join(map(str,[rt/'deep-verify-replacements.jar',rt/'helper.jar',bin/'bitwig.jar',test/'driver']))
    p=command(['java','-cp',cp,'Main'])
    assert p.stdout.splitlines()==['first','second','tick'],p.stdout
    print('PASS 7: actual injected execution order first -> second -> stock method')
    first=json.loads((mods/'first'/'mod.json').read_text());first['hooks'][0]['ordering']={'after':[{'mod':'second','hook':'entry'}]};dump(mods/'first'/'mod.json',first)
    command(cmd)
    cp=os.pathsep.join(map(str,[rt/'deep-verify-replacements.jar',rt/'helper.jar',bin/'bitwig.jar',test/'driver']))
    p=command(['java','-cp',cp,'Main']);assert p.stdout.splitlines()==['second','first','tick'],p.stdout
    print('PASS 8: explicit after ordering reverses execution predictably')
    second=json.loads((mods/'second'/'mod.json').read_text());second['hooks'][0]['ordering']={'after':[{'mod':'first','hook':'entry'}]};dump(mods/'second'/'mod.json',second)
    p=command(cmd,ok=False);assert p.returncode and 'ordering cycle' in p.stdout
    print('PASS 9: active ordering cycle fails closed')
    second['hooks'][0].pop('ordering');dump(mods/'second'/'mod.json',second)
    # Link escape is rejected even when its lexical path is below the mod.
    if os.name!='nt':
        (mod/'config'/'link.txt').symlink_to(test/'outside.txt')
        first['resources']['prefs']['path']='config/link.txt';dump(mod/'mod.json',first)
        p=command(cmd,ok=False);assert p.returncode and 'symlink' in p.stdout,p.stdout
        print('PASS 10: symlink resource rejected')
    print('ALL SYNTHETIC TESTS PASSED. No live Bitwig runtime is available in this test.')

if __name__=='__main__':main()
