#!/usr/bin/env bash
set -euo pipefail
work=$1
javac -cp "$work/koaibo/koaibo.jar" -d "$work" installer/linux/AudioProbe.java
export XDG_RUNTIME_DIR="$work/runtime" HOME="$work/home" PULSE_SERVER="unix:$work/runtime/sock"
mkdir -m 700 "$XDG_RUNTIME_DIR" "$HOME"
pulseaudio -n --daemonize=no --exit-idle-time=-1 --use-pid-file=no \
    --load="module-native-protocol-unix socket=$work/runtime/sock auth-anonymous=1" &
daemon=$!
trap 'kill "$daemon" || true; wait "$daemon" || true' EXIT
for i in {1..50}; do
    if pactl info >/dev/null 2>&1; then break; fi
    sleep .1
done
pactl load-module module-null-sink sink_name=output
pactl load-module module-null-sink sink_name=micfeed
pactl load-module module-remap-source master=micfeed.monitor source_name=testmic
pactl load-module module-null-sink sink_name=initialfeed
pactl load-module module-remap-source master=initialfeed.monitor source_name=initialmic
pactl set-default-sink output
pactl set-default-source testmic
cd "$work/koaibo"
sh -n setup-voice.sh
python3 -m venv --without-pip voice-env
cat >faster_whisper.py <<'PY'
import array, types, wave

class WhisperModel:
    def __init__(self, *args, **kwargs):
        pass

    def transcribe(self, path, **kwargs):
        with wave.open(path, 'rb') as audio:
            assert audio.getframerate() == 16000 and audio.getnchannels() == 1
            data = array.array('h', audio.readframes(audio.getnframes()))
        if max(data, default=0) < 500:
            return [], None
        return [types.SimpleNamespace(text="Koaibo jump please", avg_logprob=0, no_speech_prob=0)], None
PY
# The remapped microphone itself keeps an internal monitor stream open.
baseline=$(pactl list short source-outputs | cut -f1)
for session in x11 wayland; do
    pactl set-default-source initialmic
    XDG_SESSION_TYPE=$session timeout 60s java -Duser.home="$HOME" -cp "$work:$work/koaibo/koaibo.jar" com.group_finity.mascot.assistant.AudioProbe
    sleep .3
    if [[ $(pactl list short source-outputs | cut -f1) != "$baseline" ]]; then
        pactl list short source-outputs
        exit 1
    fi
done
