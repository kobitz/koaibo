#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/jbr/bin" "$work/bin" "$work/home"
cp "$ROOT/installer/koaibo-linux.sh" "$work/koaibo"
cat >"$work/java-stub" <<'JAVA'
#!/bin/sh
printf 'java=%s\n' "$0"
printf 'args=%s\n' "$*"
printf 'DISPLAY=%s\n' "${DISPLAY:-}"
printf 'KOAIBO_WAYLAND=%s\n' "${KOAIBO_WAYLAND:-}"
JAVA
chmod +x "$work/java-stub"
cp "$work/java-stub" "$work/jbr/bin/java"
cp "$work/java-stub" "$work/bin/java"

run_case() {
    local name=$1
    shift
    env -i PATH="$work/bin:/usr/bin:/bin" HOME="$work/home" JAVA_HOME="$work" "$@" "$work/koaibo" >"$work/$name.out"
}
contains() {
    grep -Fq -- "$2" "$work/$1.out" || { cat "$work/$1.out"; echo "Missing '$2' in $1 case" >&2; exit 1; }
}
not_contains() {
    if grep -Fq -- "$2" "$work/$1.out"; then cat "$work/$1.out"; echo "Unexpected '$2' in $1 case" >&2; exit 1; fi
}

run_case wayland-with-display XDG_SESSION_TYPE=wayland DISPLAY=:99 WAYLAND_DISPLAY=wayland-1
contains wayland-with-display "java=$work/jbr/bin/java"
contains wayland-with-display 'args=-Djava.awt.headless=false -Dawt.toolkit.name=WLToolkit -Dkoaibo.wl=true'
contains wayland-with-display 'DISPLAY='
contains wayland-with-display 'KOAIBO_WAYLAND=1'

run_case gnome-default XDG_SESSION_TYPE=wayland XDG_CURRENT_DESKTOP=ubuntu:GNOME DISPLAY=:99 WAYLAND_DISPLAY=wayland-1
contains gnome-default "java=$work/bin/java"
contains gnome-default 'DISPLAY=:99'
not_contains gnome-default '-Dkoaibo.wl=true'

run_case forced-native-on-x11 XDG_SESSION_TYPE=x11 DISPLAY=:99 WAYLAND_DISPLAY=wayland-1 KOAIBO_WAYLAND=1
contains forced-native-on-x11 "java=$work/jbr/bin/java"
contains forced-native-on-x11 '-Dkoaibo.wl=true'

run_case compatibility-override XDG_SESSION_TYPE=wayland DISPLAY=:99 WAYLAND_DISPLAY=wayland-1 KOAIBO_WAYLAND=0
contains compatibility-override "java=$work/bin/java"
contains compatibility-override 'DISPLAY=:99'
not_contains compatibility-override '-Dkoaibo.wl=true'

run_case x11-session XDG_SESSION_TYPE=x11 DISPLAY=:99 WAYLAND_DISPLAY=wayland-1
contains x11-session "java=$work/bin/java"
contains x11-session 'DISPLAY=:99'
not_contains x11-session '-Dkoaibo.wl=true'

echo 'PASS Wayland auto-detection, forced native mode and compatibility override'
