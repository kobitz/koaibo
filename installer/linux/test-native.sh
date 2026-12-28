#!/bin/bash
set -euo pipefail
archive=$(realpath "$1")
work=$(mktemp -d)
export HOME="$work/home" XDG_RUNTIME_DIR="$work/run" XDG_SESSION_TYPE=wayland XDG_CURRENT_DESKTOP=KDE
mkdir -m700 "$HOME" "$XDG_RUNTIME_DIR"
unset DISPLAY WAYLAND_DISPLAY
echo 'xwayland disable' > "$work/config"
WLR_BACKENDS=headless WLR_RENDERER=pixman sway -c "$work/config" >"$work/sway.log" 2>&1 &
wm=$!
function finish() {
    status=$?
    if ((status)); then
        tail -60 "$work"/*.log || true
        swaymsg -t get_tree || true
    fi
    for pid in "$wm" "$App" "$Editor"; do
        if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; fi
    done
}
App= Editor=
trap finish EXIT
tar xzf "$archive" -C "$work"
cd "$work/koaibo"
export SWAYSOCK=$(find "$XDG_RUNTIME_DIR" -name 'sway-ipc*sock' -print -quit)
export WAYLAND_DISPLAY=$(basename "$(find "$XDG_RUNTIME_DIR" -type s -name 'wayland-[0-9]*' -print -quit)")
test -S "$SWAYSOCK"
printf '\nAlwaysShowShimejiChooser=false\nAlwaysShowInformationScreen=false\nInformationDismissed=koaibo\nAiEnabled=false\nWhisperVoiceEnabled=false\nScaling=1.0\n' >>conf/settings.properties
./koaibo >"$work/app.log" 2>&1 &
App=$!
./koaibo --editor >"$work/editor.log" 2>&1 &
Editor=$!
for i in {1..80}; do
    kill -0 "$App" "$Editor"
    tree=$(swaymsg -r -t get_tree)
    if grep -q 'Wayland mascot ready' "$work/app.log" && grep -q 'Mascot Editor' <<<"$tree" &&
        grep -Eqi '"name": *"(koaibo|Shimeji-ee)"' <<<"$tree"; then
        echo "PASS native Wayland app, mascot and editor without XWayland"
        exit 0
    fi
    sleep .5
done
exit 1
