#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ ! -x voice-env/bin/python ]; then
    /usr/bin/python3 -m venv voice-env
fi
python="$PWD/voice-env/bin/python"
"$python" -m pip install 'faster-whisper==1.2.1' noisereduce 'numpy<3'
"$python" -c 'from faster_whisper import WhisperModel; WhisperModel("tiny", device="cpu", compute_type="int8")'
if [ "${1:-}" = "--wake" ]; then
    "$python" -m pip install 'openwakeword==0.6.0' 'numpy<2'
    "$python" -c 'from openwakeword.utils import download_models; download_models(model_names=["hey_jarvis"])'
fi
echo 'Voice setup complete. Enable Whisper voice recognition in Koaibo settings.'
