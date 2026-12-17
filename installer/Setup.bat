@echo off
setlocal
title koaibo - Optional voice setup
echo This installs the Python packages and small speech model for local voice recognition.
echo Press any key to begin, or close this window to cancel.
pause >nul
where /q py
if not errorlevel 1 (
    py -3 -m pip install faster-whisper noisereduce numpy
    if not errorlevel 1 (
        py -3 -c "from faster_whisper import WhisperModel; WhisperModel('tiny', device='cpu', compute_type='int8')"
        if not errorlevel 1 goto success
        goto failed
    )
)
python -m pip install faster-whisper noisereduce numpy
if errorlevel 1 goto failed
python -c "from faster_whisper import WhisperModel; WhisperModel('tiny', device='cpu', compute_type='int8')"
if errorlevel 1 goto failed
:success
echo Voice setup is complete. Restart koaibo if it was open.
pause
exit /b 0
:failed
echo Voice setup failed. Check the message above and your internet connection.
echo Install a current 64-bit Python 3 from https://www.python.org/downloads/windows/
echo with the Python launcher or PATH integration, then run this setup again.
pause
exit /b 1
