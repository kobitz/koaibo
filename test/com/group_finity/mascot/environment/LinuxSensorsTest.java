package com.group_finity.mascot.environment;

import java.nio.file.Files;
import java.nio.file.Path;

public final class LinuxSensorsTest {
    private static void put(Path root, String file, String value) throws Exception {
        Path path = root.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, value + "\n");
    }

    private static void check(double expected, double actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("linux-sensors");
        LinuxSensors sensors = new LinuxSensors(root);
        check(-1, sensors.batteryPercent());
        check(-1, sensors.cpuTemperature());
        put(root, "power_supply/mouse/type", "Battery");
        put(root, "power_supply/mouse/scope", "Device");
        put(root, "power_supply/mouse/capacity", "99");
        check(-1, sensors.batteryPercent());
        put(root, "power_supply/BAT0/type", "Battery");
        put(root, "power_supply/BAT0/capacity", "0");
        check(0, sensors.batteryPercent());
        put(root, "power_supply/BAT1/type", "Battery");
        put(root, "power_supply/BAT1/capacity", "75");
        check(37.5, sensors.batteryPercent());
        put(root, "power_supply/BAT0/present", "0");
        check(75, sensors.batteryPercent());
        put(root, "power_supply/BAT1/capacity", "101");
        check(-1, sensors.batteryPercent());
        put(root, "hwmon/hwmon0/name", "amdgpu");
        put(root, "hwmon/hwmon0/temp1_input", "78000");
        check(-1, sensors.cpuTemperature());
        put(root, "thermal/thermal_zone1/type", "x86_pkg_temp");
        put(root, "thermal/thermal_zone1/temp", "41000");
        check(41, sensors.cpuTemperature());
        put(root, "hwmon/hwmon1/name", "coretemp");
        put(root, "hwmon/hwmon1/temp1_input", "52500");
        put(root, "hwmon/hwmon1/temp1_label", "Package id 0");
        check(52.5, sensors.cpuTemperature());
        put(root, "hwmon/hwmon1/name", "k10temp");
        put(root, "hwmon/hwmon1/temp1_label", "Tctl");
        put(root, "hwmon/hwmon1/temp2_label", "Tdie");
        put(root, "hwmon/hwmon1/temp2_input", "48000");
        check(48, sensors.cpuTemperature());
        Files.delete(root.resolve("hwmon/hwmon1/temp2_input"));
        check(52.5, sensors.cpuTemperature());
        put(root, "hwmon/hwmon1/temp1_input", "invalid");
        check(41, sensors.cpuTemperature());
    }
}
