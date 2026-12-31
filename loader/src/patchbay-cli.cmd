@echo off
setlocal EnableExtensions DisableDelayedExpansion
rem Patchbay's command line, for this install: patchbay.cmd <command> [options]. patchbay.cmd --help lists the commands.
rem Exit codes: 0 done, 1 refused, 2 usage, 3 Bitwig not found or not supported, 4 Bitwig is running, 5 busy.
rem Windows' own tools (findstr, tasklist, PowerShell) are found even when PATH doesn't list them.
if not defined SystemRoot set "SystemRoot=%SystemDrive%\Windows"
set "PATH=%SystemRoot%\System32;%SystemRoot%;%SystemRoot%\System32\WindowsPowerShell\v1.0;%PATH%"
if not defined PATHEXT set "PATHEXT=.COM;.EXE;.BAT;.CMD"
for %%I in ("%~dp0.") do set "ROOT=%%~fI"
set "APP=%ROOT%\loader\app\patchbay.jar"
if not exist "%APP%" goto noapp
rem The command line runs on Bitwig's own Java (java.exe) unless PATCHBAY_JAVA says otherwise; loader\find-java.cmd has the order.
call "%ROOT%\loader\find-java.cmd" console "%ROOT%"
if not defined JAVA goto nojava
rem Plain text is written in the console's code page (chcp), also when PowerShell captures or pipes it.
set "CONSOLECP="
for /f "tokens=2 delims=:" %%C in ('chcp 2^>nul') do set "CONSOLECP=%%C"
if defined CONSOLECP set "CONSOLECP=%CONSOLECP: =%"
if defined CONSOLECP set "CONSOLECP=%CONSOLECP:.=%"
"%JAVA%" -Djava.awt.headless=true -Dpatchbay.root="%ROOT%" -Dpatchbay.console.codepage="%CONSOLECP%" -cp "%APP%" patchbay.loader.PatchbayCli %*
exit /b %ERRORLEVEL%

:noapp
call :jsonerror INSTALL_BROKEN "Patchbay's application is missing from this install: loader\app\patchbay.jar." %*
>&2 echo Patchbay: Patchbay's application is missing from this install: %APP%
exit /b 1

:nojava
if defined JAVA_NO_DESKTOP goto nodesktop
call :jsonerror BITWIG_NOT_FOUND "No Java to run Patchbay was found. Install Bitwig Studio: Patchbay runs on its Java. Or set PATCHBAY_JAVA or JAVA_HOME to a Java 21 or later." %*
>&2 echo Patchbay: No Java to run Patchbay was found. Install Bitwig Studio: Patchbay runs on its Java. Or set PATCHBAY_JAVA or JAVA_HOME to a Java 21 or later.
exit /b 3

:nodesktop
call :jsonerror JAVA_NEEDED "Bitwig Studio's own Java (Bitwig 6.2 and later) leaves out what Patchbay's window needs, so Patchbay can't run on it. Install Java 21 or later (free, for example Eclipse Temurin from adoptium.net), or set PATCHBAY_JAVA to one, then try again." %*
>&2 echo Patchbay: Bitwig Studio's own Java (Bitwig 6.2 and later) leaves out what Patchbay's window needs, so Patchbay can't run on it. Install Java 21 or later (free, for example Eclipse Temurin from adoptium.net), or set PATCHBAY_JAVA to one, then try again.
exit /b 3

rem With --json among the arguments, the error as the command line's JSON object on stdout.
:jsonerror
set "CODE=%~1"
set "MESSAGE=%~2"
shift
shift
:jsonarg
if "%~1"=="" exit /b 0
if "%~1"=="--json" (
  echo {"format": 1, "error": {"code": "%CODE%", "message": "%MESSAGE%"}}
  exit /b 0
)
shift
goto jsonarg
