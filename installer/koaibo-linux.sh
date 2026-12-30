#!/bin/sh
set -eu

cd "$(dirname "$0")"

if [ -z "${DISPLAY:-}" ] && [ -z "${WAYLAND_DISPLAY:-}" ]; then
    echo "Koaibo needs a Wayland or X11 desktop session." >&2
    exit 1
fi

if [ "$#" -eq 2 ] && [ "$1" = "--shortcut" ]; then
    exec /usr/bin/python3 -I ./shortcuts.py "$2"
fi

java=java
if [ -n "${JAVA_HOME:-}" ]; then
    java="$JAVA_HOME/bin/java"
elif [ -x /usr/lib/jvm/java-21-openjdk-amd64/bin/java ]; then
    java=/usr/lib/jvm/java-21-openjdk-amd64/bin/java
fi
if ! command -v "$java" >/dev/null 2>&1; then
    printf '%s\n' 'Install OpenJDK 21 (openjdk-21-jre on Ubuntu).' >&2
    exit 1
fi

jar=koaibo.jar
if [ "$#" -gt 0 ] && [ "$1" = "--editor" ]; then
    jar=mascot-editor.jar
    shift
fi
# GNOME does not let a native Wayland client place its own windows or menus, so it runs
# through XWayland unless KOAIBO_WAYLAND=1 asks otherwise.
if [ "${KOAIBO_WAYLAND:-auto}" = auto ] && [ -n "${DISPLAY:-}" ]; then
    case "${XDG_CURRENT_DESKTOP:-}" in *GNOME*) KOAIBO_WAYLAND=0 ;; esac
fi
if [ "${KOAIBO_WAYLAND:-auto}" = 1 ] || [ "${XDG_SESSION_TYPE:-}" = wayland ] || \
    { [ "${XDG_SESSION_TYPE:-}" != x11 ] && [ -n "${WAYLAND_DISPLAY:-}" ]; }; then
    if [ -n "${WAYLAND_DISPLAY:-}" ] && [ "${KOAIBO_WAYLAND:-auto}" != 0 ] && \
        { [ "${KOAIBO_WAYLAND:-auto}" = 1 ] || [ -z "${DISPLAY:-}" ] || [ "${XDG_SESSION_TYPE:-}" = wayland ]; }; then
        java="$PWD/jbr/bin/java"
        export KOAIBO_WAYLAND=1
        unset DISPLAY
        export GDK_BACKEND=wayland
        exec "$java" -Djava.awt.headless=false -Dawt.toolkit.name=WLToolkit -Dkoaibo.wl=true \
            -Dawt.robot.screenshotMethod=dbusScreencast -jar "$jar" "$@"
    fi
    # Limit Robot to the screen sharing portal on Wayland.
    set -- -Dawt.robot.screenshotMethod=dbusScreencast -jar "$jar" "$@"
else
    set -- -Dawt.robot.screenshotMethod=x11 -jar "$jar" "$@"
fi
# The legacy X11 renderer reads the AWT visual ID to select an ARGB configuration.
case "${KOAIBO_RENDERER:-auto}" in
    opengl) set -- -Dsun.java2d.opengl=true "$@" ;;
    xrender) set -- -Dsun.java2d.xrender=true -Dsun.java2d.opengl=false "$@" ;;
    software) set -- -Dsun.java2d.xrender=false -Dsun.java2d.opengl=false "$@" ;;
    auto) ;;
    *) echo "KOAIBO_RENDERER must be auto, xrender, opengl or software" >&2; exit 1 ;;
esac
exec "$java" --add-exports=java.desktop/sun.awt=ALL-UNNAMED "$@"
