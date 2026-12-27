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
    echo 'Hey Jarvis pretrained wake models are for noncommercial use under CC BY-NC-SA 4.0.'
    # The ONNX backend does not use the TFLite wheel, which is unavailable for Python 3.12.
    "$python" -m pip install 'numpy<2' 'onnxruntime>=1.10,<2' 'tqdm>=4,<5' 'scipy>=1.3,<2' 'scikit-learn>=1,<2' 'requests>=2,<3'
    "$python" -m pip install --no-deps 'openwakeword==0.6.0'
    "$python" -c 'from openwakeword.utils import download_models; download_models(["hey_jarvis"]); from openwakeword.model import Model; Model(wakeword_models=["hey_jarvis"], inference_framework="onnx")'
fi
echo 'Voice setup complete. Enable Whisper voice recognition in Koaibo settings.'
