package com.group_finity.mascot.assistant;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LinuxMonitorCaptureTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static File script(Path dir, String name, String body) throws Exception {
        File file = dir.resolve(name).toFile();
        Files.writeString(file.toPath(), "#!/bin/sh\n" + body + "\n");
        check(file.setExecutable(true), "executable");
        return file;
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("monitor-capture");

        check(WhisperProcess.venvPython(dir.toFile(), false) == null, "no venv");
        for (String name : new String[] { "bin/python3", "Scripts/python.exe" }) {
            Path python = dir.resolve("voice-env").resolve(name);
            Files.createDirectories(python.getParent());
            Files.writeString(python, "");
        }
        check(WhisperProcess.venvPython(dir.toFile(), false).getPath().endsWith("python3"), "linux venv");
        check(WhisperProcess.venvPython(dir.toFile(), true).getName().equals("python.exe"), "windows venv");

        AudioTranscriptBuffer buffer = new AudioTranscriptBuffer();
        check(!buffer.startMonitor(null), "missing process");
        if (File.separatorChar != '/') return; // the fake recorder below needs a POSIX shell

        check(LinuxMonitorCapture.open(script(dir, "fails", "exit 1")) == null, "early exit");
        // 3200 bytes of 0x2020 samples, then stay open like a live recorder.
        Process process = LinuxMonitorCapture.open(script(dir, "parec",
            "printf '%3200s' ''\nexec sleep 30"));
        check(process != null && buffer.startMonitor(process), "started");
        for (int i = 0; i < 100 && AudioTranscriptBuffer.currentSysRms == 0; i++) Thread.sleep(20);
        check(AudioTranscriptBuffer.currentSysRms > 0, "level follows audio");
        check(AudioTranscriptBuffer.staticSysSnapshot().length == 3200, "buffered");
        buffer.stop();
        check(process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS), "recorder stopped");
        check(!buffer.isRunning(), "stopped");
    }
}
