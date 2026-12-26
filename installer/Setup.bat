@echo off
setlocal
cd /d "%~dp0"
title koaibo - Optional voice setup
echo Install local Whisper speech recognition in an isolated environment.
echo Python 3.11 will be downloaded via uv if required.
pause
if exist "voice-env\Scripts\python.exe" goto packages
py -3.11 -m venv voice-env 2>nul
if not errorlevel 1 goto packages
py -3 -m venv voice-bootstrap
if errorlevel 1 python -m venv voice-bootstrap
if errorlevel 1 goto failed
voice-bootstrap\Scripts\python.exe -m pip install uv
if errorlevel 1 goto failed
voice-bootstrap\Scripts\uv.exe venv --seed --python 3.11 voice-env
if errorlevel 1 goto failed
:packages
set "PY=voice-env\Scripts\python.exe"
"%PY%" -m pip install faster-whisper==1.2.1 noisereduce "numpy<2"
if errorlevel 1 goto failed
"%PY%" -c "from faster_whisper import WhisperModel; WhisperModel('tiny', device='cpu', compute_type='int8')"
if errorlevel 1 goto failed
echo Optional openWakeWord models use CC BY-NC-SA 4.0.
echo https://github.com/dscripka/openWakeWord#license
choice /c YN /m "Install openWakeWord and download Hey Jarvis for noncommercial use"
if errorlevel 2 goto success
"%PY%" -m pip install openwakeword==0.6.0
if errorlevel 1 goto failed
"%PY%" -c "import openwakeword.utils; openwakeword.utils.download_models(['hey_jarvis']); from openwakeword.model import Model; Model(wakeword_models=['hey_jarvis'], inference_framework='onnx')"
if errorlevel 1 goto failed
:success
echo Setup complete. Restart koaibo and open Settings, Chat and AI, Hermes and Voice.
pause
exit /b 0
:failed
echo Voice setup failed. Check your Python installation and the error above.
pause
exit /b 1
