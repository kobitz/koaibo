#!/bin/bash
set -euo pipefail
archive=$(realpath "$1")
probe=$(realpath installer/linux/OverlayProbe.java)
surface_probe=$(realpath installer/linux/test-surface.py)
work=$(mktemp -d)
export HOME="$work/home" XDG_RUNTIME_DIR="$work/run" XDG_SESSION_TYPE=wayland XDG_CURRENT_DESKTOP=KDE
mkdir -m700 "$HOME" "$XDG_RUNTIME_DIR"
unset DISPLAY WAYLAND_DISPLAY
echo 'xwayland disable' > "$work/config"
WLR_HEADLESS_OUTPUTS=2 WLR_BACKENDS=headless WLR_RENDERER=pixman sway -c "$work/config" >"$work/sway.log" 2>&1 &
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
swaymsg output HEADLESS-1 scale 1 pos 0 0
swaymsg output HEADLESS-2 scale 1.5 pos 1280 0
swaymsg -r -t get_outputs | python3 -c 'import json,sys; assert sorted(o["scale"] for o in json.load(sys.stdin)) == [1, 1.5]'

printf '\nAlwaysShowShimejiChooser=false\nAlwaysShowInformationScreen=false\nInformationDismissed=koaibo\nAiEnabled=false\nWhisperVoiceEnabled=false\nScaling=1.0\n' >>conf/settings.properties
KOAIBO_TEST_MIXED=1 timeout 15s /usr/bin/python3 "$surface_probe"
javac -cp koaibo.jar -d "$work" "$probe"
timeout 20s jbr/bin/java -Djava.awt.headless=false -Dawt.toolkit.name=WLToolkit -Dkoaibo.wl=true \
    -cp "$work:koaibo.jar" com.group_finity.mascot.effect.OverlayProbe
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
        swaymsg output HEADLESS-2 scale 2
        sleep 1
        swaymsg -r -t get_outputs | python3 -c 'import json,sys; assert sorted(o["scale"] for o in json.load(sys.stdin)) == [1, 2]'
        KOAIBO_TEST_MIXED=1 timeout 15s /usr/bin/python3 "$surface_probe"
        kill -0 "$App" "$Editor"
        echo "PASS mixed scale startup and live scale change"
        for signal in TERM STOP; do
            renderer=$(pgrep -P "$App" -f 'surface.py$' | head -1)
            count=$(grep -c 'Wayland mascot ready' "$work/app.log")
            kill -"$signal" "$renderer"
            for j in {1..60}; do
                if ! kill -0 "$renderer" 2>/dev/null &&
                    (( $(grep -c 'Wayland mascot ready' "$work/app.log") > count )); then
                    echo "PASS native renderer recovery after $signal"
                    break
                fi
                sleep .25
            done
            if kill -0 "$renderer" 2>/dev/null ||
                (( $(grep -c 'Wayland mascot ready' "$work/app.log") <= count )); then
                kill -CONT "$renderer" 2>/dev/null || true
                exit 1
            fi
        done
        exit 0
    fi
    sleep .5
done
exit 1
