@echo off
setlocal EnableExtensions EnableDelayedExpansion
rem Windows' own tools (findstr, tasklist, PowerShell) are found even when PATH doesn't list them.
if not defined SystemRoot set "SystemRoot=%SystemDrive%\Windows"
set "PATH=%SystemRoot%\System32;%SystemRoot%;%SystemRoot%\System32\WindowsPowerShell\v1.0;%PATH%"
if not defined PATHEXT set "PATHEXT=.COM;.EXE;.BAT;.CMD"
set "ROOT=%~dp0"
set "CORE=%ROOT%loader"
set "MODS=%ROOT%mods"
set "BITWIG_EXE=%~1"
if not defined BITWIG_EXE set "BITWIG_EXE=%ProgramFiles%\Bitwig Studio\Bitwig Studio.exe"
if not exist "%BITWIG_EXE%" (
  echo ERROR: Bitwig launcher not found at:
  echo   %BITWIG_EXE%
  echo Pass the full Bitwig Studio.exe path as the first argument if installed elsewhere.
  exit /b 2
)
for %%I in ("%BITWIG_EXE%") do set "BITWIG_ROOT=%%~dpI"
set "BITWIG_BIN=%BITWIG_ROOT%bin"

if "%PATCHBAY_DEBUG_VERBOSE%"=="1" echo [patchbay debug] Starting Manifest v2 target resolution, transform preparation and verification...
call "%CORE%\prepare-mod.cmd" "%BITWIG_BIN%" "%MODS%"
if errorlevel 1 exit /b %ERRORLEVEL%
if "%PATCHBAY_DEBUG_VERBOSE%"=="1" echo [patchbay debug] Preparation returned successfully; reading runtime metadata...

set "MOD_COUNT="
set "MOD_IDS="
set "TRANSFORM_COUNT="
set "TRACE_TARGET_COUNT="
set "REPLACEMENT_CLASS_COUNT="
for /f "usebackq tokens=1,* delims==" %%A in ("%CORE%\mod-runtime\build-info.txt") do (
  if /I "%%A"=="mod_count" set "MOD_COUNT=%%B"
  if /I "%%A"=="mod_ids" set "MOD_IDS=%%B"
  if /I "%%A"=="transform_count" set "TRANSFORM_COUNT=%%B"
  if /I "%%A"=="trace_target_count" set "TRACE_TARGET_COUNT=%%B"
  if /I "%%A"=="replacement_class_count" set "REPLACEMENT_CLASS_COUNT=%%B"
  if /I "%%A"=="java_tool_options" set "PATCHBAY_JAVA_OPTIONS=%%B"
)
if not defined TRANSFORM_COUNT (
  echo ERROR: Could not read transform_count from loader runtime metadata.
  exit /b 3
)
if not defined TRACE_TARGET_COUNT set "TRACE_TARGET_COUNT=0"
if not defined REPLACEMENT_CLASS_COUNT set "REPLACEMENT_CLASS_COUNT=0"
rem Patchbay's system properties (loader, map and mod versions) for Bitwig's JVM: Bitwig copies
rem the JVM's system properties into every crash report, so a report shows Patchbay launched it.
if defined PATCHBAY_JAVA_OPTIONS set "JAVA_TOOL_OPTIONS=%JAVA_TOOL_OPTIONS% %PATCHBAY_JAVA_OPTIONS%"

set "TRACE_ENABLED=%PATCHBAY_TRACE_ENABLED%"
if not defined TRACE_ENABLED set "TRACE_ENABLED=0"
if /I "%TRACE_ENABLED%"=="true" set "TRACE_ENABLED=1"
if not "%TRACE_ENABLED%"=="1" set "TRACE_ENABLED=0"

rem The agent is required for prepared class replacements even with tracing off.
rem It is also required for an explicit Debug Mode trace-only launch.
set "NEED_AGENT=0"
if not "%REPLACEMENT_CLASS_COUNT%"=="0" set "NEED_AGENT=1"
if "%TRACE_ENABLED%"=="1" if not "%TRACE_TARGET_COUNT%"=="0" set "NEED_AGENT=1"
if "%PATCHBAY_DEBUG_VERBOSE%"=="1" echo [patchbay debug] Prepared mods=%MOD_COUNT% transforms=%TRANSFORM_COUNT% replacements=%REPLACEMENT_CLASS_COUNT% trace_targets=%TRACE_TARGET_COUNT%.
if "%PATCHBAY_DEBUG_VERBOSE%"=="1" if "%NEED_AGENT%"=="1" echo [patchbay debug] Startup JVMTI agent is required for this launch.
if "%PATCHBAY_DEBUG_VERBOSE%"=="1" if "%NEED_AGENT%"=="0" echo [patchbay debug] No startup JVMTI agent is required for this launch.
if "%NEED_AGENT%"=="0" goto launch_plain

set "PATCHBAY_TRACE_TARGETS=%CORE%\mod-runtime\targets.tsv"
set "PATCHBAY_CLASS_HOOK_MODE="
set "PATCHBAY_REPLACEMENT_MAP="
if not "%REPLACEMENT_CLASS_COUNT%"=="0" (
  set "PATCHBAY_CLASS_HOOK_MODE=file"
  set "PATCHBAY_REPLACEMENT_MAP=%CORE%\mod-runtime\replacement-map.tsv"
)
set "PATCHBAY_HELPER_JAR="
if exist "%CORE%\mod-runtime\helper.jar" set "PATCHBAY_HELPER_JAR=%CORE%\mod-runtime\helper.jar"
set "BML_MOD_CONFIG=%CORE%\mod-runtime\mod-bindings.properties"
set "PATCHBAY_MOD_LOG_IN_REPORT=1"
set "PATCHBAY_TRACE_ENABLED=%TRACE_ENABLED%"
rem Inside Bitwig, prepared helpers read these by their names from before 1.0.
set "BML_TRACE_ENABLED=%TRACE_ENABLED%"
if defined PATCHBAY_SESSION_ROOT set "BML_SESSION_ROOT=%PATCHBAY_SESSION_ROOT%"
if "%PATCHBAY_DEBUG_VERBOSE%"=="1" echo [patchbay debug] Handing prepared runtime to the JVMTI launcher...
call "%CORE%\jvmti\patchbay-agent.cmd" "%BITWIG_EXE%"
if errorlevel 1 exit /b %ERRORLEVEL%
echo.
echo Standalone loader active.
if defined MOD_IDS (echo Mods: %MOD_IDS%) else echo Mods: none
if "%TRACE_ENABLED%"=="1" (
  echo Debug Mode: enabled
) else (
  echo Debug Mode: off
)
exit /b 0

:launch_plain
echo.
if "%PATCHBAY_DEBUG_VERBOSE%"=="1" echo [patchbay debug] Launching Bitwig directly without an injected agent.
if "%TRACE_ENABLED%"=="1" if "%TRACE_TARGET_COUNT%"=="0" echo Debug Mode requested, but no trace targets were prepared. Launching without tracing.
echo No startup JVMTI work is required. Launching Bitwig without Patchbay's agent.
call "%CORE%\jvmti\start-bitwig.cmd"
if errorlevel 1 exit /b %ERRORLEVEL%
echo Bitwig JVM PID: %BITWIG_PID%
echo Standalone loader inert mode: Bitwig started without an injected agent.
exit /b 0
