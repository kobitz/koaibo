# Koaibo with Hermes Agent

Install the [latest Windows release](https://github.com/kobitz/koaibo/releases/latest) and launch **Koaibo**. For a portable build, extract the entire ZIP to a writable folder and launch `koaibo.exe`. Use **Settings → About → Check for updates** for future releases. The new integrations are off by default.

On Ubuntu, follow [the Linux guide](LINUX.md) for installation. Use ./setup-voice.sh --wake instead of Setup.bat for optional wake detection. The Linux interpreter is voice-env/bin/python3. Local eSpeak NG works offline without a speech API key.

## Connect Hermes

1. Configure your model and tool policies in [Hermes Agent](https://hermesagent.com/docs/user-guide/features/api-server). Use a gateway with the Runs API and pending controls. In the active Hermes profile's `.env`, set `API_SERVER_ENABLED=true` and set `API_SERVER_KEY` to a private random value. Keep the listener on loopback. On Windows the desktop installation typically stores this file under `%LOCALAPPDATA%\hermes`. Preserve the other entries.
2. Restart the existing Hermes gateway or start it with `hermes gateway`. Avoid starting a second copy. Koaibo never edits Hermes files.
3. In Koaibo, open **Settings → Chat & AI → Hermes & Voice**. Enable direct requests, enter the gateway URL (default `http://127.0.0.1:8642`) and matching key, and click **Test connection**. Keep **Enable AI** checked under **Provider & Models**. Save settings.
4. Right-click a mascot and enable **Assistant Mode**. Send a message through chat. Reply in the bubble or use voice to continue the same character's conversation.

Direct user text goes to Hermes, which may use its own cloud provider, skills and tools. Koaibo does not attach screenshots, ambient transcripts or local memory to these requests. Automatic reactions continue through the existing AI provider. Koaibo's local command handler is bypassed for Hermes requests. **Hermes controls its own tool permissions**. Configure its approval policy before enabling voice. When prompted, choose **Deny** or **Allow once**. Clarification prompts accept typed answers.

Send `/stop` to stop a character's request, or use **Cancel runs** in Settings. If contact with the gateway is lost, check Hermes before resubmitting. Use **Reset sessions** to cancel current runs and start new conversations. Copies of the same character share one session while Koaibo is running. Restarting the app creates new session IDs. Stored history in Hermes is unaffected.

## Hands-free requests

1. With Koaibo closed, run `Setup.bat` from the application folder. From a source checkout, copy `installer/Setup.bat` beside the JAR helpers before running it. Setup needs internet access and a Python 3 installation. It creates a local Python 3.11 environment using the Python launcher or uv, installs faster-whisper and offers the optional wake model. The [openWakeWord pretrained models](https://github.com/dscripka/openWakeWord#license) are CC BY-NC-SA 4.0 and downloaded separately.
2. Enable Whisper in **Settings → Voice**. In **Chat & AI → Hermes & Voice**, enable openWakeWord. Leave the model path blank for **Hey Jarvis** or enter an absolute path to a compatible trained ONNX model. Use a character's installed folder name to select it. A blank target picks the first active assistant by instance ID.
3. Save, then reopen the tab and click **Test saved wake word**. Say the phrase within 15 seconds. The test consumes the detection without sending a request. A higher threshold reduces false activations.
4. Say “Hey Jarvis”, then ask a question. The mascot listens for up to the configured timeout for speech to begin, then captures one command ending after a pause or 12 seconds. The microphone stream is processed locally. In wake mode, background microphone transcripts and name scanning are disabled. Speaker playback temporarily suppresses microphone processing. System-audio awareness is controlled separately.
5. Uncheck Whisper and save to mute the microphone. Disable openWakeWord to restore ordinary name-based activation. If the helper fails, check the Python setup and model path. A configured `WhisperPython` absolute path takes precedence over `voice-env\Scripts\python.exe`.

## Cloud speech

Select **Fish Audio** or **ElevenLabs** and enter the provider's API key, model and reference voice ID or voice ID. Use **Preview** to test the draft before saving. **Stop** interrupts playback. Spoken requests get spoken replies by default. Enable **Also speak typed replies** to include direct chat responses.

- [Fish Audio](https://docs.fish.audio/api-reference/endpoint/openapi-v1/text-to-speech) uses WAV output and defaults to `s3-pro`.
- [ElevenLabs](https://elevenlabs.io/docs/api-reference/text-to-speech/convert) uses 24 kHz PCM and defaults to `eleven_flash_v2_5`.
- For different voices by character, enter one mapping per line such as `FishVoice.koaibo=YOUR_REFERENCE_ID` or `ElevenVoice.koaibo=YOUR_VOICE_ID`.

Preview and speech requests may incur provider charges. Only the final response text or preview phrase is sent for synthesis. The visible reply remains available after a speech error. Speech is never used for approval prompts or background reactions.

New Linux integration credentials use Secret Service. On Windows, API keys entered into Settings are saved in plaintext in `%USERPROFILE%\.koaibo\integrations.properties`, outside the application. Protect this file. Environment variables `HERMES_API_KEY`, `FISH_API_KEY` and `ELEVENLABS_API_KEY` override saved values. Use trusted gateways and HTTPS outside loopback.

## Import JSON Shimeji packs

Use **Mascot Library → Discover & Import → Import ZIP or folder**. Select a ZIP, an extracted bundle or its containing folder. The importer recognizes version 1 manifests with `legacy_default_v1`, a numbered WebP or PNG sprite sequence, and animation data including fall, drag and fling. Existing XML packs follow the classic loader.

Koaibo writes editable PNG sprites and XML actions and behaviors under `img/<character>`. The manifest (including creator and license) and animation graph are retained under `conf`. The first sprite becomes the preview. Frame timing and velocity come from XML. The runtime reads events, weighted transitions, borders, levels and timers from the copied animation JSON. The highest declared level is active. Original files are unchanged. To reimport, first move the installed character folder and its state outside `img` while Koaibo is closed.

The adapter uses Koaibo's 40 ms ticks, centered sprite anchors, desktop work-area edges and simulated jump and throw physics. A short click also retains Koaibo's usual panel. Use **Run Behavior → Jump** or **Idle** to trigger the pack events. Other schemas, mobile app progression and direct JSON editing in the Mascot Editor are outside this format.

## Building and checks

Use JDK 17 and Ant. Run `powershell -NoProfile -ExecutionPolicy Bypass -File .\run-tests.ps1`, then `python -m unittest discover -s test -p test_wakeword.py` in the voice environment. A private fixture check can run `com.group_finity.mascot.shop.LegacyPackTest` with assertions enabled and the two sample ZIP paths from an empty working directory. Do not commit private archives. Build.bat option 4 packages the app and voice helpers. Supply a Java 17 runtime under `tools/runtime` or `jre` to bundle it. The WebP reader uses TwelveMonkeys ImageIO 3.12.0 under the BSD license in TWELVEMONKEYS.txt.
