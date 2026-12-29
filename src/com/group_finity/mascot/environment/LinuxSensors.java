package com.group_finity.mascot.environment;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Read-only Linux sensor access from the monitor thread. Missing readings use -1. */
final class LinuxSensors {
    private final Path classes;

    LinuxSensors(Path classes) {
        this.classes = classes;
    }

    double batteryPercent() {
        int sum = 0;
        int count = 0;
        for (Path supply : entries(classes.resolve("power_supply"), "*")) {
            if (!read(supply.resolve("type")).equals("Battery")
                    || read(supply.resolve("scope")).equals("Device")
                    || read(supply.resolve("present")).equals("0")) continue;
            int percent = number(supply.resolve("capacity"));
            if (percent >= 0 && percent <= 100) {
                sum += percent;
                count++;
            }
        }
        return count == 0 ? -1 : (double) sum / count;
    }

    double cpuTemperature() {
        double hottest = -1;
        for (Path chip : entries(classes.resolve("hwmon"), "hwmon*")) {
            String driver = read(chip.resolve("name"));
            if (!driver.equals("coretemp") && !driver.equals("k10temp")
                    && !driver.equals("zenpower")) continue;
            double die = -1;
            double fallback = -1;
            for (Path input : entries(chip, "temp*_input")) {
                String label = read(input.resolveSibling(input.getFileName().toString().replace("_input", "_label")));
                double degrees = temperature(input);
                if (label.equals("Tdie") || label.startsWith("Package id ")) {
                    die = Math.max(die, degrees);
                } else {
                    fallback = Math.max(fallback, degrees);
                }
            }
            hottest = Math.max(hottest, die >= 0 ? die : fallback);
        }
        if (hottest >= 0) return hottest;
        for (Path zone : entries(classes.resolve("thermal"), "thermal_zone*")) {
            String type = read(zone.resolve("type"));
            if (type.equals("x86_pkg_temp") || type.equals("cpu-thermal") || type.equals("cpu_thermal")) {
                hottest = Math.max(hottest, temperature(zone.resolve("temp")));
            }
        }
        return hottest;
    }

    /** Keep fan RPM, fan duty, temperature and power units distinct. */
    String hardware() {
        var rows = new ArrayList<String>();
        for (Path chip : entries(classes.resolve("hwmon"), "hwmon*")) {
            String driver = read(chip.resolve("name"));
            if (driver.isBlank()) continue;
            for (Path input : entries(chip, "*_input")) {
                String key = input.getFileName().toString().replace("_input", "");
                String value;
                int raw = number(input);
                if (key.matches("fan[0-9]+") && raw >= 0 && raw <= 100000)
                    value = raw + " RPM";
                else if (key.matches("temp[0-9]+") && raw > 0 && raw <= 150000)
                    value = raw / 1000.0 + " °C";
                else if (key.matches("power[0-9]+") && raw >= 0)
                    value = String.format(java.util.Locale.ROOT, "%.1f W", raw / 1e6);
                else continue;
                String label = read(chip.resolve(key + "_label"));
                rows.add(driver + "  " + (label.isBlank() ? key : label) + "   " + value);
            }
            for (Path input : entries(chip, "power*_average")) {
                int raw = number(input);
                if (raw >= 0) rows.add(driver + "  " + input.getFileName() + "   "
                        + String.format(java.util.Locale.ROOT, "%.1f W", raw / 1e6));
            }
        }
        java.util.Collections.sort(rows);
        return String.join("\n", rows);
    }

    private static double temperature(Path input) {
        int milliDegrees = number(input);
        return milliDegrees > 0 && milliDegrees <= 150000 ? milliDegrees / 1000.0 : -1;
    }

    private static int number(Path path) {
        try {
            return Integer.parseInt(read(path));
        } catch (NumberFormatException unavailable) {
            return -1;
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path).trim();
        } catch (IOException | SecurityException unavailable) {
            return "";
        }
    }

    private static List<Path> entries(Path directory, String glob) {
        List<Path> paths = new ArrayList<>();
        try (var entries = Files.newDirectoryStream(directory, glob)) {
            for (Path entry : entries) paths.add(entry);
        } catch (IOException | DirectoryIteratorException | SecurityException unavailable) {
            // A driver may disappear during enumeration. Retry on the next poll.
        }
        return paths;
    }
}
