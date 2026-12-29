#!/bin/bash
set -euo pipefail
cd koaibo
export XDG_RUNTIME_DIR="$(mktemp -d)" XDG_SESSION_TYPE="$1"
opts=(--add-exports=java.desktop/sun.awt=ALL-UNNAMED -Dawt.robot.screenshotMethod=x11)
java=java
if [ "$1" = wayland ]; then
    unset DISPLAY WAYLAND_DISPLAY
    echo 'xwayland disable' > "$XDG_RUNTIME_DIR/config"
    WLR_HEADLESS_OUTPUTS=2 WLR_BACKENDS=headless WLR_RENDERER=pixman sway -c "$XDG_RUNTIME_DIR/config" >wm.log 2>&1 &
    for i in {1..60}; do test -z "$(find "$XDG_RUNTIME_DIR" -name 'wayland-[0-9]*' -type s)" || break; sleep .2; done
    export SWAYSOCK=$(find "$XDG_RUNTIME_DIR" -name 'sway-ipc*sock' -print -quit)
    export WAYLAND_DISPLAY=$(basename "$(find "$XDG_RUNTIME_DIR" -type s -name 'wayland-[0-9]*' -print -quit)")
    swaymsg output HEADLESS-1 scale 1 pos 0 0
    swaymsg output HEADLESS-2 scale 1.5 pos 1280 0
    export GDK_BACKEND=wayland KOAIBO_WAYLAND=1 XDG_CURRENT_DESKTOP=KDE
    java=jbr/bin/java
    opts=(-Dawt.robot.screenshotMethod=dbusScreencast -Dawt.toolkit.name=WLToolkit -Dkoaibo.wl=true)
else
    openbox --sm-disable >wm.log 2>&1 &
    xcompmgr -n >>wm.log 2>&1 &
    sleep 1
fi
trap 'grep "^AUDIT " probe.log || true; grep -E "FIRST |SLOWPATH|SEVERE|Exception|Error:|TickWatch" probe.log | tail -40 || true; tail -10 probe.log; grep -c "Wayland mascot ready" probe.log || true' EXIT
timeout 300s "$java" -Xmx1024m -Djava.awt.headless=false "${opts[@]}" -cp '.:koaibo.jar:conf' com.group_finity.mascot.EngineAudit >probe.log 2>&1
if grep -Eq "java.lang.(IllegalAccessException|UnsatisfiedLinkError)|SEVERE:" probe.log; then exit 1; fi
