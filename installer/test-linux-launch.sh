#!/usr/bin/env bash
# Run under Xvfb. Wayland session mode exercises the fallback, not a Wayland compositor.
set -euo pipefail

archive="$(realpath "$1")"
workspace="$(mktemp -d)"
wm_pid=
compositor_pid=
app_pid=
editor_pid=

cleanup() {
    local status=$?
    trap - EXIT
    if (( status != 0 )); then
        xwininfo -root -tree || true
    fi
    for pid in "$editor_pid" "$app_pid" "$compositor_pid" "$wm_pid"; do
        if [[ -n "$pid" ]]; then
            kill "$pid" 2>/dev/null || true
            wait "$pid" 2>/dev/null || true
        fi
    done
    if (( status != 0 )); then
        for log in "$workspace"/*.log; do
            [[ -f "$log" ]] || continue
            printf '\n--- %s ---\n' "$(basename "$log")"
            tail -80 "$log"
        done
    fi
    rm -rf -- "$workspace"
    exit "$status"
}
trap cleanup EXIT

openbox --sm-disable >"$workspace/window-manager.log" 2>&1 &
wm_pid=$!
xcompmgr -n >"$workspace/compositor.log" 2>&1 &
compositor_pid=$!

wait_for_window() {
    local pid="$1" pattern="$2"
    for (( attempt=0; attempt<60; attempt++ )); do
        if ! kill -0 "$pid" 2>/dev/null; then
            echo "Process $pid exited before showing $pattern" >&2
            return 1
        fi
        if xdotool search --all --onlyvisible --pid "$pid" --name "$pattern" >/dev/null 2>&1; then
            return 0
        fi
        sleep 0.5
    done
    echo "Timed out waiting for $pattern (PID $pid)" >&2
    return 1
}

# An unshaped window reports one full rectangle, so a sprite outline has several.
has_sprite_clicks() {
    /usr/bin/python3 -I - "$1" <<'PY'
import sys
from Xlib import display
from Xlib.ext import shape
window = display.Display().create_resource_object('window', int(sys.argv[1], 16))
sys.exit(0 if len(window.shape_get_rectangles(shape.SK.Input).rectangles) > 1 else 1)
PY
}

wait_for_mascot() {
    local pid="$1" log="$2" window info candidate=
    for (( attempt=0; attempt<40; attempt++ )); do
        if ! kill -0 "$pid" 2>/dev/null; then
            echo 'Koaibo exited before drawing a mascot' >&2
            return 1
        fi
        if grep -Eq 'java\.lang\.(IllegalAccessException|UnsatisfiedLinkError)' "$log"; then
            echo 'The native X11 renderer failed during startup' >&2
            return 1
        fi
        while read -r window; do
            if info="$(xwininfo -id "$window" -shape 2>/dev/null)" &&
               grep -q 'Map State: IsViewable' <<<"$info" &&
               grep -q 'Width: 128$' <<<"$info"; then
                candidate="$info"
                # Composited windows shape only the clickable region; others cut the window.
                if grep -qE 'Window shape extents: +[1-9][0-9]*x[1-9]' <<<"$info" || has_sprite_clicks "$window"; then
                    return 0
                fi
            fi
        done < <(xwininfo -root -tree | awk '/"win[0-9]+": \("com-group_finity-mascot-Main" / { print $1 }')
        sleep 0.5
    done
    if [[ -n "$candidate" ]]; then
        printf '%s\n' "$candidate" >&2
    fi
    echo 'Timed out waiting for a visible mascot window with a sprite mask' >&2
    return 1
}

mkdir "$workspace/probe"
tar -xzf "$archive" -C "$workspace/probe"
probe_jar="$workspace/probe/koaibo/koaibo.jar"
javac -cp "$probe_jar" -d "$workspace/probe" installer/linux/EffectProbe.java installer/linux/HardwareProbe.java installer/linux/OverlayProbe.java installer/linux/LifecycleProbe.java
(
    cd "$workspace/probe/koaibo"
    XDG_SESSION_TYPE=x11 timeout 60s java --add-exports=java.desktop/sun.awt=ALL-UNNAMED \
        -cp "$workspace/probe:$probe_jar:conf:." com.group_finity.mascot.LifecycleProbe
)
XDG_SESSION_TYPE=x11 timeout 20s java -cp "$workspace/probe:$probe_jar" com.group_finity.mascot.effect.OverlayProbe
java -cp "$workspace/probe:$probe_jar" com.group_finity.mascot.environment.HardwareProbe "$workspace/sensors"
for session in x11 wayland; do
    for pipeline in xrender opengl; do
        XDG_SESSION_TYPE=$session LIBGL_ALWAYS_SOFTWARE=1 timeout 25s java "-Dsun.java2d.$pipeline=True" \
            -cp "$workspace/probe:$probe_jar" com.group_finity.mascot.effect.EffectProbe
    done
done
javac -cp "$probe_jar" -d "$workspace/probe" installer/linux/WindowProbe.java installer/linux/CaptureProbe.java
XDG_SESSION_TYPE=x11 timeout 25s java -cp "$workspace/probe:$probe_jar" com.group_finity.mascot.CaptureProbe
XDG_SESSION_TYPE=x11 timeout 45s java -cp "$workspace/probe:$probe_jar" com.group_finity.mascot.generic.WindowProbe
bash installer/linux/test-audio.sh "$workspace/probe"

for session in x11 wayland; do
    runtime="$workspace/$session"
    mkdir -p "$runtime/home"
    tar -xzf "$archive" -C "$runtime"
    (
        cd "$runtime/koaibo"
        printf '\nAlwaysShowShimejiChooser=false\nAlwaysShowInformationScreen=false\nInformationDismissed=koaibo\nAiEnabled=false\nWhisperVoiceEnabled=false\nScaling=1.0\n' >>conf/settings.properties
        export XDG_SESSION_TYPE="$session"
        if [[ "$session" == wayland ]]; then
            export WAYLAND_DISPLAY=wayland-test
            # This Xvfb test has no Wayland compositor; exercise the explicit fallback.
            export KOAIBO_WAYLAND=0
        else
            unset WAYLAND_DISPLAY KOAIBO_WAYLAND
        fi
        export JAVA_TOOL_OPTIONS="-Duser.home=$runtime/home"
        exec ./koaibo
    ) >"$workspace/koaibo-$session.log" 2>&1 &
    app_pid=$!
    wait_for_window "$app_pid" '^(koaibo|Koaibo|Shimeji-ee)$'
    wait_for_mascot "$app_pid" "$workspace/koaibo-$session.log"
    kill "$app_pid"
    wait "$app_pid" 2>/dev/null || true
    app_pid=
    echo "PASS Application and mascot window in $session session mode under Xvfb"
done

(
    cd "$workspace/x11/koaibo"
    export JAVA_TOOL_OPTIONS="-Duser.home=$workspace/x11/home"
    exec ./koaibo --editor
) >"$workspace/editor.log" 2>&1 &
editor_pid=$!
wait_for_window "$editor_pid" 'Mascot Editor'
echo 'PASS Mascot Editor window under Xvfb'
