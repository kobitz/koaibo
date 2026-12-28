#!/usr/bin/env bash
set -euo pipefail
work=$(mktemp -d)
export HOME="$work/home" XDG_DATA_HOME="$work/data" XDG_CONFIG_HOME="$work/config"
export JAVA_TOOL_OPTIONS="-Duser.home=$HOME"
mkdir -p "$HOME"
deb=(dist/koaibo-*-amd64.deb)
dpkg --compare-versions "$(dpkg-deb -f "$deb" Version)" gt "2.1.6~preview.10"
app=(dist/koaibo-*-x86_64.AppImage)
version=$(cat installer/linux/preview-version)
dpkg-deb -I "$deb"
dpkg-deb -x "$deb" "$work/extracted"
apt-get -s install "./$deb" >"$work/apt-plan" || { cat "$work/apt-plan"; exit 1; }
manager="$work/extracted/usr/share/koaibo-preview/manage.py"
root="$XDG_DATA_HOME/koaibo-preview"
test "$(/usr/bin/python3 -I "$manager" --version)" = "$version"
test "$(XDG_DATA_HOME="$work/appdata" "$app" --appimage-extract-and-run --version)" = "$version"
cmp "$root/profile/koaibo.jar" "$work/appdata/koaibo-preview/profile/koaibo.jar"
echo 'PASS Ubuntu package dependency resolution and AppImage installation'
openbox --sm-disable >"$work/wm.log" 2>&1 &
wm=$!
xcompmgr -n >"$work/comp.log" 2>&1 &
comp=$!
trap 'kill "$wm" "$comp" 2>/dev/null || true' EXIT
sleep 1
/usr/bin/python3 -I "$manager" --configure &
dialog=$!
window=$(timeout 20s xdotool search --sync --onlyvisible --name 'Koaibo Linux Preview' | head -1)
xdotool windowactivate --sync "$window" key Escape
wait "$dialog"
test -f "$root/configured"
test ! -f "$root/automatic"
echo 'PASS first-run dialog and opt-in default'
printf '\nAlwaysShowShimejiChooser=false\nAlwaysShowInformationScreen=false\nInformationDismissed=koaibo\n' >> "$root/profile/conf/settings.properties"
for mode in app editor; do
    args=()
    title='^(koaibo|Koaibo|Shimeji-ee)$'
    if [[ "$mode" == editor ]]; then
        args+=(--editor)
        title='Mascot Editor'
    fi
    XDG_SESSION_TYPE=wayland /usr/bin/python3 -I "$manager" "${args[@]}" >"$work/$mode.log" 2>&1 &
    pid=$!
    timeout 30s xdotool search --sync --onlyvisible --pid "$pid" --name "$title" || { cat "$work/$mode.log"; exit 1; }
    if flock -n "$root/session.lock" true; then echo "Missing session lock"; exit 1; fi
    kill "$pid"
    wait "$pid" || true
    echo "PASS managed $mode launch and active session lock"
done
/usr/bin/python3 installer/linux/test-update.py "$manager"
