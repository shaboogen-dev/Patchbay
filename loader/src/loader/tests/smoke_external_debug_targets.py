#!/usr/bin/env python3
"""Verify Debug-only extra native trace profiles (loader/diagnostics/trace-targets.tsv) without any installed Bitwig or mod.
The profile is synthetic; the temporary root has config/portable."""
from pathlib import Path
import os, subprocess, tempfile, textwrap
ROOT=Path(__file__).resolve().parents[2]
PROFILE='id\towner\tmethod\tdescriptor\n'+''.join(f'probe-{i}\tcom/example/Owner{i}\tcall{i}\t(I)V\n' for i in range(14))
JAVA=ROOT/'loader/app/patchbay.jar'
SOURCE=textwrap.dedent('''
package patchbay.loader;
import java.nio.file.*;import java.util.*;import java.lang.reflect.*;
public final class ExternalTracesSmoke {
 public static void main(String[] args) throws Exception {
  String root=args[0]; boolean trace=Boolean.parseBoolean(args[1]);
  Map<String,String> env=trace?Map.of("PATCHBAY_TRACE_ENABLED","1"):Map.of();
  JavaPreparer prep=new JavaPreparer(Path.of(root).resolve("loader"),Path.of(root),Path.of(root,"mods"),env);
  Field f=JavaPreparer.class.getDeclaredField("traceRows"); f.setAccessible(true);
  @SuppressWarnings("unchecked") List<String> rows=(List<String>)f.get(prep);
  Method m=JavaPreparer.class.getDeclaredMethod("addExternalDebugTraceTargets",Set.class);m.setAccessible(true);
  m.invoke(prep,new HashSet<String>());
  if(trace&&rows.size()!=14)throw new AssertionError("expected 14 trace targets; got "+rows.size());
  if(!trace&&!rows.isEmpty())throw new AssertionError("trace must not run outside Debug Mode");
  for(String row:rows)if(!row.startsWith("diagnostic.external."))throw new AssertionError(row);
  System.out.println("PASS debug="+trace+" rows="+rows.size());
 }
}
''')
assert JAVA.is_file()
with tempfile.TemporaryDirectory(prefix='bml-trace-ext-test-') as td:
 t=Path(td);(t/'loader/diagnostics').mkdir(parents=True);(t/'config').mkdir();(t/'config/portable').write_text('');(t/'config/patchbay.properties').write_text('mods.signatures=warn\n')
 (t/'loader/diagnostics/trace-targets.tsv').write_text(PROFILE)
 src=t/'ExternalTracesSmoke.java';src.write_text(SOURCE)
 subprocess.run(['javac','--release','21','-cp',str(JAVA),'-d',str(t),str(src)],check=True)
 for mode in ['true','false']:
  p=subprocess.run(['java','-cp',str(t)+os.pathsep+str(JAVA),'patchbay.loader.ExternalTracesSmoke',str(t),mode],check=True,capture_output=True,text=True)
  print(p.stdout.strip())
 p=t/'loader/diagnostics/trace-targets.tsv';p.write_text('bad\ttoo\tfew\n')
 x=subprocess.run(['java','-cp',str(t)+os.pathsep+str(JAVA),'patchbay.loader.ExternalTracesSmoke',str(t),'true'],capture_output=True,text=True)
 assert x.returncode != 0 and 'Invalid trace profile TSV' in x.stderr,x.stderr
 print('PASS malformed profile rejected')
print('PASS external debug targets smoke')
