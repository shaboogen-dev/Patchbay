#!/usr/bin/env python3
"""A Bitwig that was forced to quit can stay in Windows' process list, with no threads and no handles, while something
still holds on to it. It must not stop Load; a running one must, also when it hangs or has only just started.

Windows only. Never starts Bitwig: a copy of PING.EXE named BitwigStudioApp.exe stands in for it. The dead entry is
that program's process made without a thread and ended while this test holds its handle: Windows lists it exactly as
in the report (tasklist shows it, Win32_Process says 0 threads and 0 handles). Run from a release folder
(loader/tests/) with JDK 21+ and Python 3; writes only in a temporary folder."""
import ctypes as C,os,shutil,subprocess,sys,tempfile,time
from ctypes import wintypes as W
from pathlib import Path

REL=Path(__file__).resolve().parents[2]
if os.name!='nt':
    print('SKIP: Windows only');sys.exit(0)
JAR=REL/'loader/app/patchbay.jar'
k=C.WinDLL('kernel32',use_last_error=True);nt=C.WinDLL('ntdll')
k.GetCurrentProcess.restype=W.HANDLE;k.CreateFileW.restype=W.HANDLE
k.CreateFileW.argtypes=[W.LPCWSTR,W.DWORD,W.DWORD,C.c_void_p,W.DWORD,W.DWORD,W.HANDLE]
k.TerminateProcess.argtypes=[W.HANDLE,W.UINT];k.CloseHandle.argtypes=[W.HANDLE];k.GetProcessId.argtypes=[W.HANDLE]

def without_thread(exe):
    """A process of exe with no thread; its handle."""
    f=W.HANDLE(k.CreateFileW(str(exe),0x80000000|0x20000000,5,None,3,0,None))
    section,process=W.HANDLE(),W.HANDLE()
    st=nt.NtCreateSection(C.byref(section),0xF001F,None,None,2,0x1000000,f);assert st==0,hex(st&0xffffffff)
    st=nt.NtCreateProcessEx(C.byref(process),0x1FFFFF,None,W.HANDLE(k.GetCurrentProcess()),4,section,None,None,0)
    assert st==0,hex(st&0xffffffff)
    k.CloseHandle(section);k.CloseHandle(f)
    return process

def listed(pid):
    """What tasklist and Win32_Process say: (listed, threads, handles)."""
    t=subprocess.run(['tasklist','/FI',f'PID eq {pid}','/NH'],capture_output=True,text=True).stdout
    w=subprocess.run(['powershell','-NoProfile','-NonInteractive','-Command',
        f"$w=Get-CimInstance Win32_Process -Filter 'ProcessId={pid}'; if($w){{\"$($w.ThreadCount) $($w.HandleCount)\"}}"],
        capture_output=True,text=True).stdout.split()
    return 'BitwigStudioApp.exe' in t,*(map(int,w) if w else (None,None))

def main():
    tmp=Path(tempfile.mkdtemp(prefix='pb-dead-bitwig-'));processes=[];dead=None
    try:
        classes=tmp/'classes';classes.mkdir()
        subprocess.run(['javac','-cp',str(JAR),'-d',str(classes),str(Path(__file__).with_name('DeadBitwigDriver.java'))],check=True)
        exe=tmp/'BitwigStudioApp.exe';shutil.copy2(Path(os.environ['SystemRoot'])/'System32/PING.EXE',exe)
        root=tmp/'install';jvmti=root/'loader/jvmti'
        shutil.copytree(REL/'loader/jvmti',jvmti)
        (root/'config').mkdir();(root/'config/portable').write_text('')
        session=root/'state/current-session.properties'
        def driver(what,pid):
            r=subprocess.run(['java','-cp',f'{JAR};{classes}','patchbay.loader.DeadBitwigDriver',what,str(root),str(pid)],capture_output=True,text=True)
            assert r.returncode==0,r.stdout+r.stderr
            return r.stdout.strip()
        active=jvmti/'active-session.txt'
        def check(what,pid,running):
            """By Patchbay's own record of the session, by the launch script's (active-session.txt), and by the script itself."""
            want=str(running).lower()
            active.unlink(missing_ok=True)
            got=driver('check',pid)
            assert got==f'session={want} install={want} listed={want} exit={want}',(what,'session record',got)
            session.unlink()
            active.write_text(f'session_id=smoke\nmode=modded\npid={pid}\n')
            got=driver('check',pid)
            assert got==f'session=false install={want} listed={want} exit={want}',(what,'script record',got)
            # No Bitwig to start: 5 refused, 6 went on to look for Bitwig.
            code=subprocess.run(['cmd','/d','/c',str(jvmti/'patchbay-agent.cmd'),str(tmp/'no such Bitwig.exe')],
                                stdin=subprocess.DEVNULL,capture_output=True,text=True).returncode
            assert code==(5 if running else 6),(what,code)
            print(f'PASS: {what}: {"refused" if running else "Load goes on"} (the window, patchbay-cli and patchbay-agent.cmd: exit {code})',flush=True)

        for what,flags in (('running',0),('only just started, or hung (its thread never gets to run)',4)):  # 4: CREATE_SUSPENDED
            p=subprocess.Popen([str(exe),'-n','120','127.0.0.1'],stdout=subprocess.DEVNULL,creationflags=flags);processes.append(p)
            time.sleep(.5);driver('record',p.pid);check(what,p.pid,True)

        dead=without_thread(exe);pid=k.GetProcessId(dead)
        driver('record',pid)
        k.TerminateProcess(dead,1);time.sleep(.5)
        assert listed(pid)==(True,0,0),listed(pid)
        print(f'PASS: the dead entry is as reported: tasklist lists PID {pid}, 0 threads, 0 handles')
        check('forced to quit, still listed',pid,False)
    finally:
        for p in processes:p.kill();p.wait(30)
        if dead:k.CloseHandle(dead)
        time.sleep(.3);shutil.rmtree(tmp,ignore_errors=True)

main()
print('DEAD_BITWIG_SMOKE_OK')
