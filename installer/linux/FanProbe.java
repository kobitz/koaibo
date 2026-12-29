package com.group_finity.mascot.environment;

public class FanProbe implements FanController.FanPort {
    String state = "4", commands = "";
    public String read() { return "status: enabled\nlevel: " + state + "\n"; }
    public void write(String cmd) {
        commands += cmd + ";";
        if (cmd.startsWith("level ")) state = cmd.substring(6);
    }
    public static void main(String[] args) throws Exception {
        var root = java.nio.file.Files.createTempDirectory("cool-test");
        var profile = root.resolve("platform_profile");
        var choices = root.resolve("platform_profile_choices");
        java.nio.file.Files.writeString(profile, "balanced");
        java.nio.file.Files.writeString(choices, "balanced cool quiet");
        var cooling = FanController.getInstance();
        cooling.profileRequest(true, root);
        if (!java.nio.file.Files.readString(profile).equals("cool")) throw new AssertionError();
        cooling.profileRequest(false, root);
        if (!java.nio.file.Files.readString(profile).equals("balanced")) throw new AssertionError();
        cooling.profileRequest(true, root);
        java.nio.file.Files.writeString(profile, "quiet");
        cooling.profileRequest(false, root);
        if (!java.nio.file.Files.readString(profile).equals("quiet")) throw new AssertionError();
        java.nio.file.Files.delete(profile);
        java.nio.file.Files.delete(choices);
        java.nio.file.Files.delete(root);
        var port = new FanProbe();
        var controller = FanController.getInstance();
        controller.coolingRequest(true, port);
        if (!port.commands.isEmpty()) throw new AssertionError("manual takeover");
        port.state = "auto";
        controller.coolingRequest(true, port);
        controller.coolingRequest(true, port);
        controller.coolingRequest(false, port);
        if (!port.commands.equals("watchdog 15;level 7;level 7;level auto;"))
            throw new AssertionError(port.commands);
    }
}
