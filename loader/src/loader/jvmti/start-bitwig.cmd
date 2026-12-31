@echo off
rem Starts Bitwig and reports the process this start made, not just any Bitwig that runs.
rem Called (no setlocal) by patchbay-agent.cmd and patchbay-launch.cmd with BITWIG_EXE set; Bitwig inherits
rem the caller's environment (JAVA_TOOL_OPTIONS included). Sets BITWIG_PID to the started Bitwig's JVM
rem (BitwigStudioApp.exe), found as the child of the Bitwig Studio.exe it started. With BITWIG_EXE naming
rem bin\BitwigStudioApp.exe itself, the started process is the JVM.
rem Exit 0 with BITWIG_PID set; 9 not started; 7 no JVM within 30 seconds; 11 Bitwig's launcher ended
rem without starting one: another Bitwig was running, and Bitwig's launcher brought it to the front instead.
set "BITWIG_PID="
set "PATCHBAY_STARTED_FILE=%TEMP%\patchbay-started-%RANDOM%%RANDOM%.txt"
if exist "%PATCHBAY_STARTED_FILE%" del /q "%PATCHBAY_STARTED_FILE%" >nul 2>&1
rem UseShellExecute=false keeps the environment (JAVA_TOOL_OPTIONS); CreateNoWindow keeps Bitwig's launcher
rem off this console without hiding Bitwig. Win32_Process gives each process's parent, so the JVM found is
rem the one this launcher started even when another Bitwig runs.
powershell -NoProfile -NonInteractive -Command "$ErrorActionPreference = 'Stop'; $out = $env:PATCHBAY_STARTED_FILE; $psi = New-Object System.Diagnostics.ProcessStartInfo; $psi.FileName = $env:BITWIG_EXE; $psi.WorkingDirectory = [IO.Path]::GetDirectoryName($env:BITWIG_EXE); $psi.UseShellExecute = $false; $psi.CreateNoWindow = $true; $p = [System.Diagnostics.Process]::Start($psi); if ($null -eq $p) { exit 1 }; if ([IO.Path]::GetFileName($env:BITWIG_EXE) -eq 'BitwigStudioApp.exe') { [IO.File]::WriteAllText($out, 'pid=' + $p.Id); exit 0 }; $deadline = [DateTime]::UtcNow.AddSeconds(30); $gone = 0; while ([DateTime]::UtcNow -lt $deadline) { $c = @(Get-CimInstance Win32_Process -Filter ('ParentProcessId=' + $p.Id) -ErrorAction SilentlyContinue | Where-Object { $_.Name -eq 'BitwigStudioApp.exe' }); if ($c.Count -gt 0) { [IO.File]::WriteAllText($out, 'pid=' + $c[0].ProcessId); exit 0 }; if ($p.HasExited) { $gone++; if ($gone -gt 2) { [IO.File]::WriteAllText($out, 'refused=' + $p.ExitCode); exit 0 } }; Start-Sleep -Milliseconds 250 }; [IO.File]::WriteAllText($out, 'timeout'); exit 0"
if errorlevel 1 (
  if exist "%PATCHBAY_STARTED_FILE%" del /q "%PATCHBAY_STARTED_FILE%" >nul 2>&1
  echo ERROR: Failed to start Bitwig launcher process.
  exit /b 9
)
set "PATCHBAY_STARTED="
if exist "%PATCHBAY_STARTED_FILE%" set /p PATCHBAY_STARTED=<"%PATCHBAY_STARTED_FILE%"
if exist "%PATCHBAY_STARTED_FILE%" del /q "%PATCHBAY_STARTED_FILE%" >nul 2>&1
if not defined PATCHBAY_STARTED goto started_timeout
if "%PATCHBAY_STARTED:~0,4%"=="pid=" set "BITWIG_PID=%PATCHBAY_STARTED:~4%"
if defined BITWIG_PID exit /b 0
if "%PATCHBAY_STARTED:~0,8%"=="refused=" (
  echo LAUNCH_REFUSED: Bitwig Studio didn't start a second copy: another Bitwig Studio is running, and Bitwig's launcher brought that one to the front instead. Close the other Bitwig Studio, then Load again.
  exit /b 11
)
:started_timeout
echo ERROR: BitwigStudioApp.exe did not appear within 30 seconds.
exit /b 7
