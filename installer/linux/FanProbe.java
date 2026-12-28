package com.group_finity.mascot.environment;

public class FanProbe implements FanController.FanPort {
    String state = "4", commands = "";
    public String read() { return "status: enabled\nlevel: " + state + "\n"; }
    public void write(String cmd) {
        commands += cmd + ";";
        if (cmd.startsWith("level ")) state = cmd.substring(6);
    }
    public static void main(String[] args) throws Exception {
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
