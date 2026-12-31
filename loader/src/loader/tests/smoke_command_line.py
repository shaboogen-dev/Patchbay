#!/usr/bin/env python3
"""Patchbay's command line (patchbay-cli.cmd / patchbay-cli.sh): every command, its exit codes and its --json output,
on a synthetic install whose path has spaces and brackets, with a stand-in Bitwig (a bitwig.jar of one class),
a synthetic map pack and synthetic mods. Never starts Bitwig: launch is checked only where it refuses before
anything starts. Never modifies an installed Bitwig or the per-user settings folder (the install has
config/portable). Run from a release folder (loader/tests/), with JDK 21+ and Python 3."""
import gzip,hashlib,json,os,platform,shutil,subprocess,sys,tempfile,time,zipfile
from pathlib import Path
from smoke_java_preparer import ENV,command,dump

REL=Path(__file__).resolve().parents[2]
WINDOWS=os.name=='nt'
PLATFORM='windows' if WINDOWS else 'macos' if sys.platform=='darwin' else 'linux'
JAVA=shutil.which('java')
FORMAT=1

def console_encoding():
    """The Windows console's code page as a Python codec (UTF-8 without a console, or off Windows)."""
    if not WINDOWS:return 'utf-8'
    import ctypes
    cp=ctypes.windll.kernel32.GetConsoleOutputCP()
    return 'utf-8' if cp in (0,65001) else f'cp{cp}'

class CodePage:
    """Sets the console's input and output code page (chcp shows the input one) for the commands run inside."""
    def __init__(self,cp):self.cp=cp
    def __enter__(self):
        import ctypes
        self.k=ctypes.windll.kernel32
        self.old=(self.k.GetConsoleCP(),self.k.GetConsoleOutputCP())
        self.ok=bool(self.k.SetConsoleCP(self.cp) and self.k.SetConsoleOutputCP(self.cp))
        return self
    def __exit__(self,*x):
        if self.old[0]:self.k.SetConsoleCP(self.old[0])
        if self.old[1]:self.k.SetConsoleOutputCP(self.old[1])

def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()

class Install:
    def __init__(self,base):
        self.root=base/'Patch bay (smoke) test'
        self.root.mkdir(parents=True)
        shutil.copytree(REL/'loader',self.root/'loader',ignore=shutil.ignore_patterns('mod-runtime','build','tests','__pycache__'))
        for f in ('patchbay-cli.cmd','patchbay-cli.sh','patchbay-launch.cmd','patchbay-launch.sh','patchbay.sh'):shutil.copy2(REL/f,self.root/f)
        (self.root/'config').mkdir();(self.root/'config/portable').write_text('')
        (self.root/'mods').mkdir()
        self.settings=self.root/'config/patchbay.properties'
        self.state=self.root/'state'
    def script(self):
        """patchbay-cli.cmd on Windows, patchbay-cli.sh elsewhere; CLI_SMOKE_SH=1 runs patchbay-cli.sh on Windows too (Git Bash's sh)."""
        if WINDOWS and os.environ.get('CLI_SMOKE_SH')!='1':return [str(self.root/'patchbay-cli.cmd')]
        return [shutil.which('sh') or 'sh',str(self.root/'patchbay-cli.sh')]
    def run(self,*args,env=None):
        """Runs the command line with --json: (exit code, the JSON object on stdout, stderr)."""
        script=self.script()
        p=subprocess.run([*script,*[str(a) for a in args],'--json'],stdout=subprocess.PIPE,stderr=subprocess.PIPE,
                         env={**ENV,'PATCHBAY_JAVA':JAVA,**(env or {})})
        text=p.stdout.decode('utf-8')  # UTF-8 on every platform, or this fails
        try:obj=json.loads(text)
        except ValueError:raise AssertionError(f'stdout is not one JSON object for {args}:\n{text}\nstderr: {p.stderr.decode(self.encoding(),"replace")}')
        assert obj.get('format')==FORMAT,obj
        err=p.stderr.decode(self.encoding())  # stderr is text for people: the console's encoding
        if p.returncode:
            assert 'error' in obj and set(obj['error'])=={'code','message'},obj
            assert err.strip() and len(err.strip().splitlines())==1,f'an error is one line on stderr: {err!r}'
        else:assert 'error' not in obj,obj
        return p.returncode,obj,err
    def text(self,*args):
        """Runs a plain-text command: (exit code, stdout, stderr), decoded as the script writes text:
        patchbay-cli.cmd in the console's code page (as PowerShell reads it, also when captured), patchbay-cli.sh in UTF-8."""
        p=subprocess.run([*self.script(),*[str(a) for a in args]],stdout=subprocess.PIPE,stderr=subprocess.PIPE,env={**ENV,'PATCHBAY_JAVA':JAVA})
        return p.returncode,p.stdout.decode(self.encoding()),p.stderr.decode(self.encoding())
    def encoding(self):
        """How the script writes text and stderr: patchbay-cli.cmd in the console's code page, patchbay-cli.sh in UTF-8."""
        return console_encoding() if self.script()[0].lower().endswith('.cmd') else 'utf-8'
    def props(self):
        out={}
        if self.settings.is_file():
            for line in self.settings.read_text(encoding='utf-8').splitlines():
                if line and not line.startswith('#') and '=' in line:
                    k,v=line.split('=',1);out[k]=v.replace('\\:',':').replace('\\\\','\\')
        return out
    def set_props(self,**kv):
        p=self.props();p.update({k.replace('_','.'):v for k,v in kv.items() if v is not None})
        for k,v in kv.items():
            if v is None:p.pop(k.replace('_','.'),None)
        self.settings.write_text(''.join(f"{k}={v.replace(chr(92),chr(92)*2).replace(':',chr(92)+':')}\n" for k,v in sorted(p.items())),encoding='utf-8')

def fake_bitwig(base,name,classes):
    """A stand-in Bitwig: its executable (an empty file) and bitwig.jar where Patchbay looks for it."""
    folder=base/name
    if PLATFORM=='macos':
        exe=folder/'Bitwig Studio.app/Contents/MacOS/BitwigStudio';jars=folder/'Bitwig Studio.app/Contents/Java'
    else:
        exe=folder/('Bitwig Studio.exe' if WINDOWS else 'bitwig-studio');jars=folder/'bin'
    exe.parent.mkdir(parents=True,exist_ok=True);exe.write_bytes(b'');jars.mkdir(parents=True,exist_ok=True)
    command(['jar','cf',jars/'bitwig.jar','-C',classes,'.'])
    return exe,jars/'bitwig.jar'

def map_pack(folder,map_id,version,jar,target='6.1.7'):
    """A v2 map pack for jar's Bitwig (built as <platform>-<target>), loading mods made for it and for 6.1.4."""
    folder.mkdir(parents=True);(folder/'remap').mkdir()
    tkey=f'{PLATFORM}-{target}';okey=f'{PLATFORM}-6.1.4'
    dump(folder/'builds.json',{'format_version':2,'builds':[
        {'build_key':tkey,'bitwig_version':target,'platform':PLATFORM,'architecture':'x64','bitwig_jar_sha256':sha(jar)},
        {'build_key':okey,'bitwig_version':'6.1.4','platform':PLATFORM,'architecture':'x64','bitwig_jar_sha256':hashlib.sha256(okey.encode()).hexdigest()}]})
    remap=folder/f'remap/{okey}__{tkey}.tsv.gz'
    with gzip.open(remap,'wt',encoding='utf-8',newline='\n') as z:z.write('')
    dump(folder/'map.json',{'format':'bml-map-pack-v2','id':map_id,'version':version,'target_build_key':tkey,'target_jar_sha256':sha(jar),
        'file_sha256':{'builds.json':sha(folder/'builds.json'),f'remap/{remap.name}':sha(remap)}})

def mod(mods,mid,name,built='6.1.7',**extra):
    d=mods/mid;d.mkdir()
    dump(d/'mod.json',{'manifest_version':2,'mod':{'id':mid,'name':name,'version':'1.0.0','author':'Smoke','description':'Fixture'},
        'built_against':{'bitwig_version':built,'platform':PLATFORM,'architecture':'x64'},'targets':{},'hooks':[],
        'trace_targets':[{'id':'trace','class':'com.example.Foo','method':'tick','descriptor':'()V'}],**extra})
    return d

class Background:
    """The helper holding a lock or a session until we close its stdin."""
    def __init__(self,helper,*args):
        self.p=subprocess.Popen([JAVA,'-cp',helper,'patchbay.loader.CliSmokeHelper',*[str(a) for a in args]],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True)
        line=self.p.stdout.readline().strip()
        assert line in ('HELD','READY'),line
    def __enter__(self):return self
    def __exit__(self,*x):self.p.stdin.close();self.p.wait(30)

def by_id(obj):return {m['id']:m for m in obj['mods']}
def codes(issues):return {i['code'] for i in issues}

def run():
    with tempfile.TemporaryDirectory(prefix='patchbay-cli-') as d:
        base=Path(d)
        inst=Install(base)
        # the helper, against the release's own jar
        hsrc=base/'helper-src';hcls=base/'helper-classes';hsrc.mkdir()
        shutil.copy2(Path(__file__).with_name('CliSmokeHelper.java'),hsrc/'CliSmokeHelper.java')
        cp=str(inst.root/'loader/app/patchbay.jar')
        command(['javac','-cp',cp,'-d',hcls,hsrc/'CliSmokeHelper.java'])
        helper=os.pathsep.join([cp,str(hcls)])
        # a stand-in Bitwig, its map, and a second Bitwig no map is made for
        src=base/'src/com/example';src.mkdir(parents=True);classes=base/'classes'
        (src/'Foo.java').write_text('package com.example; public class Foo { public void tick() {} }')
        command(['javac','-d',classes,src/'Foo.java'])
        exe,jar=fake_bitwig(base,'Bitwig Studio (stand-in)',classes)
        (src/'Bar.java').write_text('package com.example; public class Bar {}')
        command(['javac','-d',classes,src/'Bar.java'])
        other_exe,_=fake_bitwig(base,'Other Bitwig',classes)
        map_pack(inst.root/'maps/smoke-map','smoke-map','1.0.0',jar)
        inst.set_props(bitwig_executable=str(exe))
        mods=inst.root/'mods'
        alpha=mod(mods,'alpha','Smoke: Alpha')
        mod(mods,'beta','Smoke: Beta ✓ Ünïcode',requires=[{'id':'alpha'}])
        mod(mods,'gamma','Smoke: Gamma',built='6.0')
        nitro=mod(mods,'nitro','Smoke: Nitro Folders',bml_tools={'device-folders':{'resource':'config','key':'folders'}},
            resources={'config':{'kind':'file','path':'resources/config.json','persistence':'preserve'}})
        dump(nitro/'resources/config.json',{'schema_version':1,'keep':{'a':[1,2.5,True,None]},'folders':[]})

        # ---- version, usage ----
        rc,o,_=inst.run('version')
        assert rc==0 and o['version'].startswith('0.') and o['platform']==PLATFORM,o
        rc,_,out=inst.text('version');assert rc==0
        rc,txt,_=inst.text('version');assert rc==0 and 'Patchbay '+o['version'] in txt and 'format 1' in txt,txt
        for args in (('bogus',),('mods',),('mods','list','extra'),('status','--frobnicate'),('prepare',),('launch','--check'),('mods','tick')):
            rc,o,_=inst.run(*args)
            assert rc==2 and o['error']['code']=='USAGE',(args,rc,o)
        rc,txt,_=inst.text('--help');assert rc==0 and 'devices folders add' in txt,txt
        print('PASS: version (format 1), --help, usage errors exit 2 with USAGE')

        # ---- status ----
        before=inst.settings.read_bytes()
        rc,o,_=inst.run('status')
        assert rc==0,o
        assert o['bitwig']=={'path':str(exe),'found':True,'version':'6.1.7','supported':True},o['bitwig']
        assert o['map']=={'id':'smoke-map','version':'1.0.0'} and o['session'] is None,o
        assert o['window']=={'open':False} and o['preparing'] is False and 'signing' not in o,o
        rc,o,_=inst.run('status','--bitwig',other_exe)
        assert rc==0 and o['bitwig']['path']==str(other_exe) and o['bitwig']['found'] and not o['bitwig']['supported'] and o['map'] is None,o
        rc,o,_=inst.run('status','--bitwig',base/'nowhere/Bitwig Studio.exe')
        assert rc==0 and o['bitwig']['found'] is False and o['bitwig']['supported'] is False,o
        assert inst.settings.read_bytes()==before,'--bitwig changed the saved choice'
        with Background(helper,'hold',inst.state,'window.lock'):
            rc,o,_=inst.run('status');assert rc==0 and o['window']=={'open':True},o
        with Background(helper,'session',inst.root):
            rc,o,_=inst.run('status')
            assert rc==0 and o['session'] and o['session']['id']=='smoke-session' and o['session']['mods']==['alpha'],o
        rc,o,_=inst.run('status');assert o['window']=={'open':False} and o['session'] is None,o
        print('PASS: status: Bitwig, version, map, session, window.open; --bitwig leaves the saved choice')

        # ---- mods list ----
        rc,o,_=inst.run('mods','list')
        assert rc==0,o
        m=by_id(o)
        assert set(m)=={'alpha','beta','gamma','nitro'},m.keys()
        assert m['beta']['name']=='Smoke: Beta ✓ Ünïcode','UTF-8 output'
        assert m['alpha']['ticked'] and m['beta']['ticked'] and m['nitro']['ticked'] and not m['gamma']['ticked'],m
        assert m['gamma']['available'] is False and 'Not available on Bitwig 6.1.7' in m['gamma']['unavailable_reason'],m['gamma']
        assert m['alpha']['available'] and m['alpha']['unavailable_reason'] is None,m['alpha']
        assert m['beta']['requires']==[{'id':'alpha','min_version':None}],m['beta']
        assert m['alpha']['area']=='Smoke' and not m['alpha']['disabled'] and not m['alpha']['favourite'],m['alpha']
        assert all('signature' not in x and not any(i['code'].startswith('SIGNATURE') for i in x['issues']) for x in m.values()),'nothing about signing'
        assert o['load_blocked'] is False and o['issues']==[],o
        print('PASS: mods list: ids, names in UTF-8, ticks, available and its reason, requires, issues[]')

        # ---- plain text in the console's encoding; --json stays UTF-8 ----
        if WINDOWS and inst.script()[0].lower().endswith('.cmd'):
            with CodePage(850) as c:
                if not c.ok:print('SKIP: code page 850 (no console to set it on)')
                else:
                    assert console_encoding()=='cp850'
                    rc,txt,_=inst.text('mods','list')
                    assert rc==0 and ' · ' in txt and 'Smoke: Beta ? Ünïcode' in txt and '┬' not in txt,txt
                    rc,o,_=inst.run('mods','list')
                    assert by_id(o)['beta']['name']=='Smoke: Beta ✓ Ünïcode','--json stays UTF-8 under code page 850'
                    print('PASS: code page 850: text in code page 850 ("·", "Ünïcode"), --json UTF-8')
            with CodePage(65001) as c:
                if c.ok:
                    rc,txt,_=inst.text('mods','list')
                    assert rc==0 and ' · ' in txt and 'Smoke: Beta ✓ Ünïcode' in txt,txt
                    print('PASS: code page 65001: text in UTF-8')
        else:
            rc,txt,_=inst.text('mods','list')
            assert rc==0 and ' · ' in txt and 'Smoke: Beta ✓ Ünïcode' in txt,txt
            print('PASS: patchbay-cli.sh writes text in UTF-8')

        # ---- mods tick / untick ----
        ticks=inst.state/'enabled-mods.properties'
        rc,o,_=inst.run('mods','untick','alpha')
        assert rc==0 and [c['id'] for c in o['changed']]==['alpha'] and o['needed']==[{'id':'alpha','needed_by':['beta']}],o
        rc,o,_=inst.run('mods','list');m=by_id(o)
        assert not m['alpha']['ticked'] and any(i['code']=='PREREQUISITE_OFF' for i in m['beta']['issues']),m['beta']
        rc,o,_=inst.run('mods','untick','beta','nitro')
        assert rc==0 and {c['id'] for c in o['changed']}=={'beta','nitro'},o
        rc,o,_=inst.run('mods','tick','beta')
        assert rc==0 and {c['id']:c['ticked'] for c in o['changed']}=={'alpha':True,'beta':True},o
        saved=ticks.read_bytes()
        rc,o,_=inst.run('mods','tick','gamma');assert rc==1 and o['error']['code']=='MOD_NOT_AVAILABLE',o
        rc,o,_=inst.run('mods','tick','nitro','nosuch');assert rc==1 and o['error']['code']=='MOD_NOT_FOUND',o
        assert ticks.read_bytes()==saved,'a refused tick changed nothing'
        rc,o,_=inst.run('mods','tick','alpha');assert rc==0 and o['changed']==[],o
        print('PASS: mods tick ticks what a mod needs; untick reports who needs it; refusals (MOD_NOT_AVAILABLE, MOD_NOT_FOUND) change nothing')

        # ---- mods disable / enable ----
        rc,o,_=inst.run('mods','disable','alpha');assert rc==1 and o['error']['code']=='MOD_NEEDED',o
        rc,o,_=inst.run('mods','disable','beta')
        assert rc==0 and o['changed']==[{'id':'beta','name':'Smoke: Beta ✓ Ünïcode','ticked':False,'disabled':True}],o
        assert inst.props().get('mods.disabled')=='beta',inst.props()
        rc,o,_=inst.run('mods','tick','beta');assert rc==1 and o['error']['code']=='MOD_DISABLED',o
        rc,o,_=inst.run('mods','list');m=by_id(o);assert m['beta']['disabled'] and not m['beta']['ticked'],m['beta']
        rc,o,_=inst.run('mods','disable','beta');assert rc==0 and o['changed']==[],o
        rc,o,_=inst.run('mods','enable','beta')
        assert rc==0 and o['changed']==[{'id':'beta','name':'Smoke: Beta ✓ Ünïcode','ticked':True,'disabled':False}],o
        assert 'mods.disabled' not in inst.props()
        print('PASS: mods disable / enable as Disable Mod / Enable Mod: MOD_NEEDED, MOD_DISABLED, enabled mods come back ticked')

        # ---- devices folders ----
        folder=base/'My Devices (1)';folder.mkdir()
        rc,o,_=inst.run('devices','folders','list');assert rc==0 and o=={'format':1,'mod':'nitro','folders':[]},o
        rc,o,_=inst.run('devices','folders','add',folder)
        assert rc==0 and o['folders']==[{'path':str(folder.resolve()),'saved':str(folder.resolve()),'state':'ok'}],o
        rc,o,_=inst.run('devices','folders','add',folder);assert rc==0 and len(o['folders'])==1,o
        rc,o,_=inst.run('devices','folders','add',base/'gone');assert rc==1 and o['error']['code']=='FOLDER_NOT_FOUND',o
        data=json.loads((inst.root/'config/mods/nitro/config.json').read_text(encoding='utf-8'))
        assert data['keep']=={'a':[1,2.5,True,None]} and data['schema_version']==1,'other keys kept'
        rc,o,_=inst.run('mods','tick','nitro');assert rc==0
        folder.rmdir()
        rc,o,_=inst.run('devices','folders','list');assert o['folders'][0]['state']=='missing',o
        rc,o,_=inst.run('mods','list');assert 'DEVICE_FOLDER_MISSING' in codes(by_id(o)['nitro']['issues']),by_id(o)['nitro']
        rc,o,_=inst.run('devices','folders','remove',folder);assert rc==0 and o['folders']==[],o
        rc,o,_=inst.run('devices','folders','remove',folder);assert rc==1 and o['error']['code']=='FOLDER_NOT_LISTED',o
        print('PASS: devices folders list / add / remove: other keys kept, a gone folder is missing and blocks, refusals')

        # ---- maps ----
        rc,o,_=inst.run('maps','list')
        assert rc==0 and [(x['id'],x['version'],x['in_use'],x['bitwig']) for x in o['maps']]==[('smoke-map','1.0.0',True,'6.1.7')],o
        newer=base/'newer';map_pack(newer/'smoke-map','smoke-map','1.0.1',jar)
        z=base/'smoke-map 1.0.1.zip'
        with zipfile.ZipFile(z,'w') as zf:
            for f in sorted((newer/'smoke-map').rglob('*')):
                if f.is_file():zf.write(f,f.relative_to(newer).as_posix())
        rc,o,_=inst.run('maps','import',z);assert rc==0 and (o['id'],o['version'],o['replaced'],o['unchanged'])==('smoke-map','1.0.1',True,False),o
        rc,o,_=inst.run('maps','import',z);assert rc==0 and o['unchanged'] is True,o
        bad=base/'not a map.zip'
        with zipfile.ZipFile(bad,'w') as zf:zf.writestr('readme.txt','no')
        rc,o,_=inst.run('maps','import',bad);assert rc==1 and o['error']['code']=='MAP_INVALID',o
        rc,o,_=inst.run('maps','list');assert [x['version'] for x in o['maps']]==['1.0.1'],o
        print('PASS: maps list / maps import (replaced, unchanged, MAP_INVALID)')

        # ---- prepare --check, launch: refusals ----
        rc,o,_=inst.run('mods','untick','nitro');assert rc==0
        # Beta needs alpha: with alpha unticked, PREREQUISITE_OFF blocks Load.
        rc,o,_=inst.run('mods','tick','beta');assert rc==0
        rc,o,_=inst.run('mods','untick','alpha');assert rc==0
        rc,o,_=inst.run('prepare','--check')
        assert rc==1 and o['error']['code']=='PREREQUISITE_OFF' and o['ok'] is False and 'PREREQUISITE_OFF' in codes(o['errors']),o
        rc,o,_=inst.run('launch');assert rc==1 and o['error']['code']=='PREREQUISITE_OFF',o
        rc,o,_=inst.run('prepare','--check','--bitwig',base/'nowhere/Bitwig Studio.exe');assert rc==3 and o['error']['code']=='BITWIG_NOT_FOUND',o
        rc,o,_=inst.run('prepare','--check','--bitwig',other_exe);assert rc==3 and o['error']['code']=='BITWIG_UNSUPPORTED',o
        print('PASS: prepare --check and launch refuse with exit 1 and the issue code (PREREQUISITE_OFF); exit 3 for Bitwig')

        # ---- prepare --check: preparing ----
        rc,o,_=inst.run('mods','untick','beta');assert rc==0
        rc,o,_=inst.run('mods','tick','alpha');assert rc==0
        rc,o,_=inst.run('prepare','--check')
        assert rc==0 and o['ok'] is True and o['mods']==['alpha'] and o['errors']==[],o
        rc,o,_=inst.run('mods','tick','beta','nitro');assert rc==0
        rc,o,_=inst.run('prepare','--check')
        assert rc==0 and o['ok'] and o['mods']==['alpha','beta','nitro'],o
        rc,txt,_=inst.text('prepare','--check');assert rc==0 and 'Load would work' in txt,txt
        print('PASS: prepare --check prepares the ticked mods with the preparer (ok, mods, unsigned mods load)')

        with Background(helper,'hold',inst.state,'prepare.lock'):
            rc,o,_=inst.run('prepare','--check');assert rc==5 and o['error']['code']=='BUSY',o
            rc,o,_=inst.run('launch');assert rc==5 and o['error']['code']=='BUSY',o
            rc,o,_=inst.run('status');assert o['preparing'] is True,o
        with Background(helper,'session',inst.root):
            rc,o,_=inst.run('prepare','--check');assert rc==4 and o['error']['code']=='BITWIG_RUNNING',o
            if WINDOWS or PLATFORM=='linux':
                rc,o,_=inst.run('launch');assert rc==4 and o['error']['code']=='BITWIG_RUNNING',o
        print('PASS: busy (exit 5) while another Patchbay prepares; Bitwig running (exit 4)')

        if WINDOWS:
            # Another Bitwig (a stand-in BitwigStudioApp.exe, not this install's) doesn't stop prepare --check, which
            # launches nothing; launch refuses up front (Bitwig runs one copy at a time); named by this install's
            # agent launcher (active-session.txt), it stops prepare --check too.
            other_dir=Path(tempfile.mkdtemp(prefix='pb-other-bitwig-'))
            fake=other_dir/'BitwigStudioApp.exe'
            shutil.copy2(Path(os.environ.get('SystemRoot','C:/Windows'))/'System32'/'PING.EXE',fake)
            other=subprocess.Popen([str(fake),'-n','60','127.0.0.1'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
            try:
                time.sleep(1)
                rc,o,_=inst.run('prepare','--check');assert rc==0 and o['ok'],o
                rc,o,_=inst.run('launch');assert rc==4 and o['error']['code']=='BITWIG_RUNNING' and 'Another Bitwig Studio is running' in o['error']['message'],o
                active=inst.root/'loader'/'jvmti'/'active-session.txt'
                active.write_text('session_id=smoke\nmode=modded\npid=%d\n'%other.pid,encoding='utf-8')
                rc,o,_=inst.run('prepare','--check');assert rc==4 and o['error']['code']=='BITWIG_RUNNING',o
                active.unlink()
            finally:
                other.kill();other.wait(30);shutil.rmtree(other_dir,ignore_errors=True)
            print('PASS: another Bitwig: prepare --check works, launch refuses plainly (exit 4); this install\'s (named by its agent launcher) stops prepare --check (exit 4)')

        if not WINDOWS:return
        # patchbay-cli.sh is checked for syntax here; it runs for real on macOS and Linux.
        sh=shutil.which('sh')
        if sh:
            for f in ('patchbay-cli.sh','patchbay-launch.sh','patchbay.sh'):
                p=subprocess.run([sh,'-n',str(inst.root/f)],capture_output=True,text=True)
                assert p.returncode==0,(f,p.stderr)
            print('PASS: patchbay-cli.sh, patchbay-launch.sh and patchbay.sh parse (sh -n)')

if __name__=='__main__':
    run()
    print('CLI_SMOKE_OK')
