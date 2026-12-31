#!/usr/bin/env python3
"""End-to-end synthetic 6.1.3 -> 6.1.4 helper bridge/bytecode translation.
This test intentionally uses stand-in classes, NOT proprietary Bitwig classes. The remap is synthetic too.
Runs JavaPreparer on a temporary install with config/portable; run from a release folder (loader/tests/).
"""
from pathlib import Path
import json,os,subprocess,tempfile,zipfile
from smoke_java_preparer import ENV,install,bitwig,builds,remap
def run(*args,env=None):
    p=subprocess.run([str(a) for a in args],capture_output=True,text=True,env=env)
    if p.returncode:raise AssertionError(f"Command {args} failed {p.returncode}:\n{p.stdout}\n{p.stderr}")
    return p.stdout

def src(root,name,data):
    path=root/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(data);return path
with tempfile.TemporaryDirectory(prefix='bml-autoremap-smoke-') as td:
    tmp=Path(td);project,loader,mods=install(tmp)
    srcold=tmp/'source';oldclasses=tmp/'oldclasses';srcnew=tmp/'target';newclasses=tmp/'newclasses'
    path='com/bitwig/flt/document/core/iface/'
    iface=path.replace('/','.')[:-1]
    src(srcold,path+'EIc.java','package '+iface+'; public class EIc { public String label(){return "OLD";} }')
    src(srcold,path+'SCA.java','package '+iface+'; public interface SCA { EIc NkU(); }')
    src(srcnew,path+'FVE.java','package '+iface+'; public class FVE { public String label(){return "UPDATED";} }')
    src(srcnew,path+'kWY.java','package '+iface+'; public interface kWY { FVE nfq(); }')
    src(srcnew,'btu.java', 'import '+iface+'.*; public class btu { public static int runs; public void QOl(kWY provider) { FVE v=provider.nfq(); System.out.println(v.label()); runs++; } }')
    src(srcold,'Bridge.java','import '+iface+'.*; public class Bridge { public static int calls; public static EIc capture(SCA provider){calls++;return provider.NkU();} }')
    run('javac','-d',oldclasses,*list(srcold.rglob('*.java')))
    run('javac','-d',newclasses,*list(srcnew.rglob('*.java')))
    bin=bitwig(tmp)
    run('jar','cf',bin/'bitwig.jar','-C',newclasses,'.')
    mod=mods/'synthetic-bridge';mod.mkdir()
    run('jar','cf',mod/'helper.jar','-C',oldclasses,'Bridge.class')
    builds(loader,bin/'bitwig.jar','windows-6.1.4',others=['windows-6.1.3'])
    P='com/bitwig/flt/document/core/iface/'
    remap(loader,[
        ('C',P+'EIc',P+'FVE'),('C',P+'SCA',P+'kWY'),('C','btO','btu'),
        ('M',P+'SCA','NkU','()L'+P+'EIc;',P+'kWY','nfq','()L'+P+'FVE;'),
        ('M','btO','ioq','(L'+P+'SCA;)V','btu','QOl','(L'+P+'kWY;)V')])
    manifest={'manifest_version':2,'mod':{'id':'synthetic-bridge','name':'Synthetic bridge','version':'1.0','author':'Test','description':'Synthetic bytecode remapping test'},
        'built_against':{'bitwig_version':'6.1.3','platform':'windows','architecture':'x64'},
        'helper':{'jar':'helper.jar','class':'Bridge'},
        'targets':{'method':{'kind':'method','owner':'btO','name':'ioq','descriptor':'(L'+P+'SCA;)V'},
                   'call':{'kind':'method','owner':P+'SCA','name':'NkU','descriptor':'()L'+P+'EIc;'}},
        'hooks':[{'id':'bridge','transform':'REPLACE_INVOKE','target':'method','match':{'opcode':'INVOKEINTERFACE','target':'call','occurrence':1},'bridge':{'method':'capture','descriptor':'(L'+P+'SCA;)L'+P+'EIc;'}}],
        'trace_targets':[]}
    (mod/'mod.json').write_text(json.dumps(manifest))
    cmd=['java','-cp',loader/'app/patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',bin,'--mods-root',mods]
    result=run(*cmd,env={**ENV,'PATCHBAY_PREPARE_FRESH':'1','PATCHBAY_DEBUG_VERBOSE':'1'})
    rt=loader/'mod-runtime'
    assert 'PREPARE_OK' in result,result
    merged=rt/'helper.jar';assert merged.is_file()
    with zipfile.ZipFile(merged) as z:
        helper=z.read('Bridge.class');assert b'\xca\xfe\xba\xbe' in helper[:4]
    javap=run('javap','-s','-p','-classpath',merged,'Bridge')
    assert '(L'+P+'kWY;)L'+P+'FVE;' in javap,javap
    composition=(rt/'composition-report.tsv').read_text()
    assert 'Bridge.capture(L'+P+'kWY;)L'+P+'FVE;' in composition,composition
    assert 'DEEP_VERIFY_OK btu' in (rt/'transform-report.txt').read_text()
    driver=src(tmp,'Driver.java','import '+iface+'.*; public class Driver { public static void main(String[] a){new btu().QOl(()->new FVE()); System.out.println("calls="+Bridge.calls);}}')
    run('javac','-cp',str(bin/'bitwig.jar')+os.pathsep+str(merged),'-d',tmp/'driver',driver)
    cp=os.pathsep.join(map(str,[rt/'deep-verify-replacements.jar',merged,bin/'bitwig.jar',tmp/'driver']))
    execution=run('java','-Xverify:all','-cp',cp,'Driver')
    assert execution.splitlines()==['UPDATED','calls=1'],execution
    print('PASS: real Java preparation auto-remaps helper class and call/member/type descriptors, patches invocation, deep-verifies, and executes runtime bridge')
