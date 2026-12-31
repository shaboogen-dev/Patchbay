# What differs between Linux and macOS for Patchbay's sh scripts; they read it with
#   . "<Patchbay>/loader/platform.sh"
# PATCHBAY_OS      uname -s: Linux or Darwin (macOS)
# PATCHBAY_NATIVE  the prefix that runs a program natively: "arch -arm64" on Apple silicon (also from a
#             Terminal that runs under Rosetta), else empty
# patchbay_bitwig_exe [PATH]  Bitwig's executable: PATH (on macOS the app bundle may be given), else the
#                        default, /opt/bitwig-studio/bitwig-studio or the one in /Applications/Bitwig Studio.app
# patchbay_bitwig_bin EXE     the folder holding bitwig.jar: <Bitwig>/bin, or Contents/Java in the app bundle
# patchbay_real_path FILE     FILE's absolute path with links resolved (readlink -f, which older macOS lacks)
# patchbay_unquarantine ROOT  macOS: removes the download quarantine from Patchbay's own folder, ROOT (after
#                        that, ROOT/Patchbay.command can be double-clicked in Finder)
# patchbay_mac_java CONTENTS  macOS: Bitwig's own Java in its app bundle's Contents folder (native arch first)
# patchbay_runtime_java HOME  HOME/bin/java when HOME is a Java runtime whose release file lists java.desktop
# patchbay_java_ok JAVA       true when JAVA runs and is Java 21 or later
# patchbay_bitwig_java [EXE]  the Java runtime inside the Bitwig whose executable is EXE (else the default Bitwig)
# patchbay_configured_bitwig ROOT  the Bitwig executable chosen in the window's settings (per user, or ROOT/config
#                        in a test install marked portable)
# patchbay_find_java ROOT [BITWIG_BIN]  the Java for the window and the preparer, in this order: $PATCHBAY_JAVA (or $BML_JAVA); the
#                        runtime of the Bitwig at BITWIG_BIN (preparation); the configured Bitwig's; the
#                        default-location Bitwig's; $JAVA_HOME, PATH and (macOS) java_home, if Java 21+.
#                        Prints nothing and fails when there is none.
# patchbay_no_desktop ROOT    when patchbay_find_java finds none: true when the configured or default Bitwig has its own
#                        Java but without java.desktop (Bitwig 6.2 and later), so the message can say so
# PATCHBAY_NO_DESKTOP_MESSAGE  that message
# patchbay_bitwig_pids        every Bitwig JVM of this user: on Linux the JVMs whose command line names
#                        Bitwig's main class, on macOS the "BitwigStudio --launch" children (the JVM runs inside them)
# patchbay_bitwig_pid         the newest of them
# patchbay_launched_pid "BEFORE"  the Bitwig JVM this launch started: on Linux the one whose environment has this
#                        session's PATCHBAY_SESSION_ID; else the newest not among the PIDs in BEFORE
# patchbay_install_bitwig ROOT  the PID of the install at ROOT's own Bitwig (its agent launcher wrote it) if it runs
# patchbay_bitwig_running     a PID if any Bitwig process of this user runs
# patchbay_alive PID          true while PID runs
PATCHBAY_OS=$(uname -s 2>/dev/null || echo unknown)
PATCHBAY_NATIVE=""
if [ "$PATCHBAY_OS" = Darwin ] && [ "$(sysctl -n hw.optional.arm64 2>/dev/null)" = 1 ]; then PATCHBAY_NATIVE="arch -arm64"; fi

patchbay_bitwig_exe() {
  _pb_e=${1:-}
  if [ -z "$_pb_e" ]; then
    if [ "$PATCHBAY_OS" = Darwin ]; then _pb_e="/Applications/Bitwig Studio.app/Contents/MacOS/BitwigStudio"; else _pb_e=/opt/bitwig-studio/bitwig-studio; fi
  fi
  case "$_pb_e" in *.app|*.app/) if [ -d "$_pb_e" ]; then _pb_e="${_pb_e%/}/Contents/MacOS/BitwigStudio"; fi ;; esac
  printf '%s\n' "$_pb_e"
}

patchbay_bitwig_bin() {
  if [ "$PATCHBAY_OS" = Darwin ]; then printf '%s/Java\n' "$(dirname -- "$(dirname -- "$1")")"; else printf '%s/bin\n' "$(dirname -- "$1")"; fi
}

patchbay_real_path() {
  _pb_p=$(readlink -f -- "$1" 2>/dev/null) && [ -n "$_pb_p" ] && { printf '%s\n' "$_pb_p"; return 0; }
  _pb_p=$1
  _pb_n=0
  while [ -L "$_pb_p" ] && [ "$_pb_n" -lt 40 ]; do
    _pb_t=$(readlink -- "$_pb_p")
    case "$_pb_t" in /*) _pb_p=$_pb_t ;; *) _pb_p=$(dirname -- "$_pb_p")/$_pb_t ;; esac
    _pb_n=$((_pb_n + 1))
  done
  _pb_d=$(CDPATH= cd -- "$(dirname -- "$_pb_p")" 2>/dev/null && pwd -P) || return 1
  printf '%s/%s\n' "$_pb_d" "$(basename -- "$_pb_p")"
}

# macOS marks what a browser or Archive Utility saves as downloaded (com.apple.quarantine) and then
# refuses to load Patchbay's agent into Bitwig (and to open Patchbay.command from Finder). Only Patchbay's own
# folder is changed, once per launch chain.
patchbay_unquarantine() {
  if [ "$PATCHBAY_OS" != Darwin ] || [ "${PATCHBAY_UNQUARANTINED:-}" = "$1" ]; then return 0; fi
  if xattr -lr "$1" 2>/dev/null | grep -q 'com\.apple\.quarantine'; then
    xattr -dr com.apple.quarantine "$1" 2>/dev/null
    echo "macOS: removed the download quarantine from Patchbay's own folder ($1); nothing outside it is changed."
    if xattr -lr "$1" 2>/dev/null | grep -q 'com\.apple\.quarantine'; then
      echo "WARNING: some files in $1 are still quarantined; macOS may refuse to load Patchbay's agent."
    elif [ -f "$1/Patchbay.command" ]; then
      echo "macOS: from now on, double-click Patchbay.command in that folder to start Patchbay; no Terminal line is needed."
    fi
  fi
  PATCHBAY_UNQUARANTINED=$1
  export PATCHBAY_UNQUARANTINED
  return 0
}

patchbay_mac_java() {
  if [ "$PATCHBAY_NATIVE" != "" ]; then _pb_a="arm64 x64"; else _pb_a="x64 arm64"; fi
  for _pb_b in $_pb_a; do
    if patchbay_runtime_java "$1/PlugIns/JavaVM-$_pb_b.bundle/Contents/Home"; then return 0; fi
  done
  return 1
}

patchbay_runtime_java() {
  [ -x "$1/bin/java" ] && grep -q 'java\.desktop' "$1/release" 2>/dev/null && printf '%s\n' "$1/bin/java"
}

patchbay_java_ok() {
  [ -n "$1" ] && [ -x "$1" ] || return 1
  _pb_v=$("$1" -version 2>&1 | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p' | head -n 1)
  [ -n "$_pb_v" ] && [ "$_pb_v" -ge 21 ] 2>/dev/null
}

patchbay_bitwig_java() {
  _pb_x=$(patchbay_bitwig_exe "${1:-}")
  if [ "$PATCHBAY_OS" = Darwin ]; then
    patchbay_mac_java "$(dirname -- "$(dirname -- "$_pb_x")")"
    return
  fi
  if [ -e "$_pb_x" ]; then _pb_x=$(patchbay_real_path "$_pb_x") || return 1; fi
  patchbay_runtime_java "$(dirname -- "$_pb_x")/lib/jre"
}

patchbay_configured_bitwig() {
  # The per-user settings in Patchbay's folder (patchbay.properties; bml.properties and the BML folder before 1.0,
  # which Patchbay renames when it starts), else this install's own; a test install (config/portable) uses its own.
  if [ "$PATCHBAY_OS" = Darwin ]; then
    _pb_u="$HOME/Library/Application Support/Patchbay"; _pb_o="$HOME/Library/Application Support/BML"
  else
    case "${XDG_CONFIG_HOME:-}" in /*) _pb_c="$XDG_CONFIG_HOME" ;; *) _pb_c="$HOME/.config" ;; esac
    _pb_u="$_pb_c/patchbay"; _pb_o="$_pb_c/bml"
  fi
  _pb_s="$_pb_u/patchbay.properties"
  [ -f "$_pb_s" ] || _pb_s="$_pb_u/bml.properties"
  [ -f "$_pb_s" ] || _pb_s="$_pb_o/bml.properties"
  if [ -f "$1/config/portable" ] || [ ! -f "$_pb_s" ]; then
    _pb_s="$1/config/patchbay.properties"
    [ -f "$_pb_s" ] || _pb_s="$1/config/bml.properties"
  fi
  sed -n 's/^bitwig\.executable=//p' "$_pb_s" 2>/dev/null | head -n 1 | tr -d '\r' | sed 's/\\\(.\)/\1/g'
}

patchbay_find_java() {
  _pb_e=${PATCHBAY_JAVA:-${BML_JAVA:-}}  # BML_JAVA: its name before 1.0
  if [ -n "$_pb_e" ] && [ -x "$_pb_e" ]; then printf '%s\n' "$_pb_e"; return 0; fi
  if [ -n "${2:-}" ]; then
    if [ "$PATCHBAY_OS" = Darwin ]; then _pb_j=$(patchbay_mac_java "$2/.." || true); else _pb_j=$(patchbay_runtime_java "$2/../lib/jre" || true); fi
    if [ -n "$_pb_j" ]; then printf '%s\n' "$_pb_j"; return 0; fi
  fi
  _pb_c=$(patchbay_configured_bitwig "$1")
  if [ -n "$_pb_c" ]; then
    _pb_j=$(patchbay_bitwig_java "$_pb_c" || true)
    if [ -n "$_pb_j" ]; then printf '%s\n' "$_pb_j"; return 0; fi
  fi
  _pb_j=$(patchbay_bitwig_java "" || true)
  if [ -n "$_pb_j" ]; then printf '%s\n' "$_pb_j"; return 0; fi
  if [ -n "${JAVA_HOME:-}" ] && patchbay_java_ok "$JAVA_HOME/bin/java"; then printf '%s\n' "$JAVA_HOME/bin/java"; return 0; fi
  _pb_j=$(command -v java 2>/dev/null || true)
  if patchbay_java_ok "$_pb_j"; then printf '%s\n' "$_pb_j"; return 0; fi
  if [ "$PATCHBAY_OS" = Darwin ] && _pb_h=$(/usr/libexec/java_home 2>/dev/null) && patchbay_java_ok "$_pb_h/bin/java"; then
    printf '%s\n' "$_pb_h/bin/java"; return 0
  fi
  return 1
}

PATCHBAY_NO_DESKTOP_MESSAGE="Bitwig Studio's own Java (Bitwig 6.2 and later) leaves out what Patchbay's window needs, so Patchbay can't run on it. Install Java 21 or later (free, for example Eclipse Temurin from adoptium.net), or set PATCHBAY_JAVA to one, then try again."

patchbay_no_desktop() {
  for _pb_x in "$(patchbay_configured_bitwig "$1")" ""; do
    _pb_x=$(patchbay_bitwig_exe "$_pb_x")
    if [ "$PATCHBAY_OS" = Darwin ]; then
      _pb_c=$(dirname -- "$(dirname -- "$_pb_x")")
      for _pb_h in "$_pb_c/PlugIns/JavaVM-arm64.bundle/Contents/Home" "$_pb_c/PlugIns/JavaVM-x64.bundle/Contents/Home"; do
        if [ -x "$_pb_h/bin/java" ] && ! grep -q 'java\.desktop' "$_pb_h/release" 2>/dev/null; then return 0; fi
      done
    else
      if [ -e "$_pb_x" ]; then _pb_x=$(patchbay_real_path "$_pb_x") || continue; fi
      _pb_h="$(dirname -- "$_pb_x")/lib/jre"
      if [ -x "$_pb_h/bin/java" ] && ! grep -q 'java\.desktop' "$_pb_h/release" 2>/dev/null; then return 0; fi
    fi
  done
  return 1
}

patchbay_bitwig_pids() {
  if [ "$PATCHBAY_OS" = Darwin ]; then
    for _pb_q in $(pgrep -u "$(id -u)" -x BitwigStudio 2>/dev/null); do
      case " $(ps -o args= -p "$_pb_q" 2>/dev/null) " in *" --launch "*) echo "$_pb_q" ;; esac
    done
    return 0
  fi
  if command -v pgrep >/dev/null 2>&1; then
    pgrep -u "$(id -u)" -f 'com\.bitwig\.flt\.app\.BitwigStudioMain'
    return 0
  fi
  for _pb_d in /proc/[0-9]*; do
    [ -O "$_pb_d" ] || continue
    if tr '\0' ' ' <"$_pb_d/cmdline" 2>/dev/null | grep -q 'com\.bitwig\.flt\.app\.BitwigStudioMain'; then echo "${_pb_d#/proc/}"; fi
  done
}

patchbay_bitwig_pid() {
  patchbay_bitwig_pids | tail -n 1
}

patchbay_launched_pid() {
  _pb_before=" $(echo ${1:-}) "
  _pb_new=""
  for _pb_q in $(patchbay_bitwig_pids); do
    case "$_pb_before" in *" $_pb_q "*) continue ;; esac
    if [ "$PATCHBAY_OS" != Darwin ] && [ -n "${PATCHBAY_SESSION_ID:-}" ] && [ -r "/proc/$_pb_q/environ" ]; then
      if tr '\0' '\n' <"/proc/$_pb_q/environ" 2>/dev/null | grep -qx "PATCHBAY_SESSION_ID=$PATCHBAY_SESSION_ID"; then echo "$_pb_q"; return 0; fi
    fi
    _pb_new=$_pb_q
  done
  if [ -n "$_pb_new" ]; then echo "$_pb_new"; fi
  return 0
}

patchbay_install_bitwig() {
  _pb_a="$1/loader/jvmti/active-session.txt"
  [ -f "$_pb_a" ] || return 0
  _pb_p=$(sed -n 's/^pid=//p' "$_pb_a" 2>/dev/null | tr -d '\r' | tail -n 1)
  [ -n "$_pb_p" ] || return 0
  for _pb_q in $(patchbay_bitwig_pids); do
    if [ "$_pb_q" = "$_pb_p" ]; then echo "$_pb_p"; return 0; fi
  done
  return 0
}

patchbay_bitwig_running() {
  if [ "$PATCHBAY_OS" = Darwin ]; then
    pgrep -u "$(id -u)" -x BitwigStudio 2>/dev/null | head -n 1
    return 0
  fi
  patchbay_bitwig_pid
}

patchbay_alive() {
  if [ "$PATCHBAY_OS" = Darwin ]; then kill -0 "$1" 2>/dev/null; else [ -d "/proc/$1" ]; fi
}
