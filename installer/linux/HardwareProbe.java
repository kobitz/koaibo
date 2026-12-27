package com.group_finity.mascot.environment;

import java.nio.file.*;

public class HardwareProbe {
    public static void main(String[] args) throws Exception {
        var root = Path.of(args[0]);
        var chip = Files.createDirectories(root.resolve("hwmon/hwmon0"));
        var sensors = new LinuxSensors(root);
        Files.writeString(chip.resolve("name"), "coretemp");
        Files.writeString(chip.resolve("fan1_label"), "CPU fan");
        Files.writeString(chip.resolve("fan1_input"), "1450");
        Files.writeString(chip.resolve("fan2_input"), "0");
        Files.writeString(chip.resolve("temp1_input"), "51500");
        Files.writeString(chip.resolve("power1_average"), "24000000");
        Files.writeString(chip.resolve("temp2_input"), "N/A");
        var readings = sensors.hardware();
        if (!readings.contains("CPU fan   1450 RPM") || !readings.contains("fan2   0 RPM")
                || !readings.contains("24.0 W") || sensors.cpuTemperature() != 51.5 || readings.contains("temp2"))
            throw new AssertionError(readings);
        Files.delete(chip.resolve("fan1_input"));
        if (sensors.hardware().contains("1450")) throw new AssertionError("Stale fan reading");
        var gpu = CpuTempMonitor.formatGpu("nvidia:0,48,21,4096,8192,24,35".split(","));
        if (!gpu.contains("24.0% fan") || !gpu.contains("35.0 W")) throw new AssertionError(gpu);
        System.out.println("PASS CPU, fan, power and unavailable sensor handling");
    }
}
