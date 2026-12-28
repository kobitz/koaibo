#!/usr/bin/env bash
set -euo pipefail
work=$(mktemp -d)
tar -xzf "$1" -C "$work"
export HOME="$work/home" XDG_RUNTIME_DIR="$work/runtime" XDG_DATA_HOME="$work/home/.local/share"
export XDG_CONFIG_HOME="$HOME/.config" KOAIBO_PROBE=isolated
mkdir -m 700 "$HOME" "$XDG_RUNTIME_DIR"
unset GNOME_KEYRING_CONTROL
printf '%s' 'disposable-fixture' | gnome-keyring-daemon --unlock --components=secrets
curl -fsSL --retry 3 https://huggingface.co/ggml-org/models/resolve/main/tinyllamas/stories260K.gguf -o "$work/model.gguf"
echo "270cba1bd5109f42d03350f60406024560464db173c0e387d91f0426d3bd256d  $work/model.gguf" | sha256sum -c -
javac -cp "$work/koaibo/koaibo.jar" test/com/group_finity/mascot/assistant/AssistantLifecycleTest.java -d "$work" installer/linux/AssistantProbe.java installer/linux/ChatKeyProbe.java
cd "$work/koaibo"
timeout 20s java -Djava.awt.headless=true -Duser.home="$HOME" -cp "$work:$PWD/koaibo.jar" com.group_finity.mascot.assistant.AssistantLifecycleTest
for session in x11 wayland; do
    export XDG_SESSION_TYPE=$session
    timeout 50s java -Duser.home="$HOME" -cp "$work:$PWD/koaibo.jar" com.group_finity.mascot.assistant.AssistantProbe "$work/model.gguf"
    timeout 30s java -Duser.home="$HOME" -cp "$work:$PWD/koaibo.jar" com.group_finity.mascot.ChatKeyProbe
done
