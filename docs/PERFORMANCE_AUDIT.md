# Background performance audit, December 12, 2026

Baseline was Stable main at 0f26b45 on Windows with JDK 17. The Desktop installation had GPU weather enabled at 15 FPS. Its files and the shipped settings were left unchanged.

## Results

An isolated JVM ran the native rain renderer on two monitors. A 30 Hz driver called GpuWeather.update for 300 ticks. After 60 warm-up ticks, the probe counted native draw calls across both monitors, measured calling-thread allocation with ThreadMXBean and recorded JVM process CPU time. The table shows the last comparison with the regression runner stopped. CPU time accumulates across threads. Draws are submissions, not measured display refreshes.

| FPS | Build | Draws in 240 ticks | Allocated bytes/tick | Process CPU seconds |
| --- | --- | ---: | ---: | ---: |
| 15 | Baseline | 240 | 69,598 | 4.812 |
| 15 | Updated | 240 | 25,740 | 5.812 |
| 30 | Baseline | 424 | 70,267 | 8.671 |
| 30 | Updated | 442 | 27,808 | 9.031 |

Java allocation fell about 63% at 15 FPS and 60% at 30 FPS. CPU results varied in direction across runs. DWM 3D engine utilization samples overlapped and included other desktop activity. No consistent CPU or compositor savings were established for visible rain. Coverage changed between some runs. One Direct3D or DirectComposition startup failed and a retry succeeded. This probe excludes the rest of the application, including Swing timer scheduling.

A separate warmed lookup benchmark retained the returned list in a volatile field for 500,000 calls per round. BattleField.keys fell from 216 to 0 allocated bytes per call with no field, and from 272 to 24 with rain. These figures do not estimate whole-process memory use.

## Changes and checks

- The last expired field now stops the 30 Hz overlay timer. Both field activation paths enqueue a restart. GPU-only weather skips Swing display discovery and layout. Static GPU washes redraw on first display, field changes and resize.
- Weather checks focus and the adjacent window every tick. If both stay unchanged, it rechecks full placement at roughly 100 ms intervals. A directly adjacent normal foreground window avoids desktop enumeration. Check focus switching, secondary monitors, taskbar visibility, covering and uncovering windows, and expiry followed by reactivation in a normal desktop session.
- Mascots reuse stats and ability lookups within a tick. Field keys preserve weather-first ordering without a stream pipeline.
- A queued speech request checks assistant activity before starting Whisper. After the last assistant leaves, cleanup waits off the UI thread for ongoing transcription and rechecks activity. An isolated stand-in child process survived the first of two assistants switching off and exited at zero. Actual Whisper model memory and microphone behavior still need live verification.
- The canonical headless run passed 71 of 71 suites, including overlay timing and assistant lifecycle. The timing test uses simulated deadlines.

## Recommendation

Keep 15 FPS for now. At 30 FPS the renderer did not consistently submit 480 draws across two visible monitors in 240 ticks. For a follow-up, capture native GPU timings and DWM presentation traces with fixed foreground coverage and resolution. Compare 15, 20 and 30 FPS in alternating order against a weather-off control. Separate the full-buffer clear and sand wash from composition. Rain, snow and sand already supply dirty rectangles by default, while the animated sun still requests a full presentation. A useful next experiment is limiting sun damage to the union of the old and new glow bounds, checking for stale pixels at different display scales.

## Native rendering follow-up

The renderer now reuses the per-surface brush, sun gradient and two damage lists. For the sun, it clips the clear and wash to the union of the previous and current glow bounds and submits that same rectangle to DXGI. On a 1919 by 1032 surface, the calculated average area over 300 pulses sampled at 5 FPS was 21% of the screen. First draws, settings changes, resizes and disabled partial presentation retain full updates.

Particle rectangles now use the existing stroke margins and round outward to shared eight-pixel rows. This reduces the number of distinct horizontal boundaries Windows handles. Disabling dirty rectangles entirely was faster for the calling process but increased compositor activity in an exploratory comparison.

### Native measurements

Run `python native/benchmark.py rain --fps 15` on Windows with 64-bit Python. The test briefly displays weather on all monitors. Use `--dll` to compare a separate build, or `--full` for full presentations. There is no Java window stacking, occlusion handling or mascot activity in this test. Each fresh process warms up for two seconds and then draws a fixed sequence. Median frame time includes calls for both monitors. Native CPU seconds include the Python driver and graphics drivers, excluding DWM.

| Rain rate | DLL | Draws | CPU seconds | Median frame ms | Elapsed seconds |
| --- | --- | ---: | ---: | ---: | ---: |
| 15 | Original | 240 | 4.547 / 4.328 | 34.215 / 34.267 | 7.970 / 7.971 |
| 15 | Updated | 240 | 1.703 / 1.562 | 12.214 / 12.020 | 7.948 / 7.944 |
| 30 | Original | 480 | 9.062 | 35.544 | 8.934 |
| 30 | Updated | 480 | 3.203 | 11.581 | 7.981 |

The 15 FPS runs bracketed the 30 FPS pair in reverse order. At 15 FPS, mean CPU time fell 63%. At 30 FPS, CPU time fell 65% and the new renderer met the requested submission rate. These are short local tests on two monitors. They do not measure displayed frames, energy use or total system load.

**Compositor tradeoff.** Six one-second samples per run summed the DWM process's 3D engine utilization counters. For rain, the average sum rose from about 19 to 23 at 15 FPS and from 23 to 26 at 30 FPS. This sum includes other desktop activity and is not a whole-GPU percentage. At 30 FPS the original DLL also submitted fewer frames per second. An earlier isolated sun comparison at 5 FPS showed lower DWM readings in both run orders. Keep 15 FPS unless smoother motion justifies the additional compositor work. No user settings changed.

### Validation and provenance

- An instrumented test build copied the actual DXGI update rectangles from the GPU into a retained image. Its frame hashes matched full redraws for all 360 samples across 511 by 287, 303 by 509 and 1919 by 1032 surfaces. The sequence included four animated effects, color and wash changes. Check mixed display scales, taskbar transitions and real-world power draw separately.
- Native smoke tests exercised creation, resizing, switching effects, partial and full presentation, terrain sprites, empty frames and shutdown. The Java regression runner passed 71/71. The packaged DLL hash matched the tested file.
- Windows build used Zig 0.13.0 with the MinGW target because the shell cross-compiler was unavailable. From the repository root, the equivalent command is below. The shipped DLL SHA-256 is F19490675FBEA677A649DCB643AAA894507C4905F1A77444D2B50E3E21C3193F.

    zig c++ -target x86_64-windows-gnu -U_WIN32_WINNT -O2 -shared -s -Wall -o native/bin/koaibo_gpu.dll native/koaibo_gpu.cpp -ld2d1 -ld3d11 -ldxgi -ldcomp -ldxguid -luuid -luser32

## Compositor experiments and background follow-up

Four-pixel particle update rows lowered the summed DWM 3D counter in two 30 FPS rain runs, from 26.7 to 27.5 with eight-pixel rows to 24.4 to 25.8. Both variants submitted 480 draws in roughly eight seconds. The narrower rows used 4.92 to 5.19 CPU seconds, up from 3.22 to 3.66. At 15 FPS the DWM readings overlapped and CPU time increased from 1.59 to 1.94 seconds to 2.64 to 2.67 seconds. Experiments with two- and sixteen-pixel rows also traded CPU time against DWM usage. The shipped DLL keeps eight-pixel rows.

The manager now reuses its immutable membership snapshot for tick, lighting and interactions. It creates affordance buckets only when a mascot advertises one. TickWatch reads sensor values from a monitor already started by a sensor consumer. An isolated Windows run forced a slow tick by briefly holding the mascot-list lock. The warning was logged with sensor values unavailable, and no hardware monitor was started.

## Windows window-scanner follow-up

The scanner now reuses one GDI region per scan and releases it at the end of enumeration. Fullscreen detection rejects windows with insufficient bounds or excluded styles before asking Windows for their minimized state or class. Snapshot publication and scan cadence are the same.

Four alternating runs used 150 warm-up scans and 600 measured scans each, with 25 visible windows. Mean scanner-thread CPU time fell from 539 to 367 ms per 600 scans. Java allocation fell from about 133.5 to 124.2 KB per scan. Final handles, bounds, viability and styles matched across all four runs. These are isolated scanner measurements. A separate Windows check alternated a shaped window and a rectangular one through the reused region, matching their one-off bounds and verifying the fallback when no region was available. The canonical headless run passed 71 of 71 suites.

A separate JDK 17 timing probe compared the existing one-millisecond spin guard with parking until the deadline at the 40 ms tick interval. Across two runs per variant, removing the guard produced no consistent CPU saving and increased the 95th-percentile wake-up delay by roughly one millisecond. The manager retains its existing wait.
