const fs = require("fs");
const assert = require("assert");
const vm = require("vm");
const desktop = {id: "A"};
const w = {normalWindow: true, pid: 73, internalId: "abc", resourceClass: "Pad",
    caption: "secret", desktops: [desktop], moveable: true, resizeable: true, minimizable: true, maximizable: true,
    frameGeometry: {x: 10, y: 15, width: 300, height: 120},
    setMaximize(a,b) { this.maximizeMode = a && b ? 3 : 0; }};
const workspace = {cursorPos: {x: -250, y: 72},
    screens: [{geometry: {x: -800, y: 0, width: 800, height: 600}}],
    clientArea: () => ({x: -800, y: 30, width: 800, height: 570}), stackingOrder: [w], currentDesktop: desktop, currentActivity: "home"};
let reply, rows;
vm.runInNewContext(fs.readFileSync(__dirname + "/kwin.js", "utf8").replace("__PID__", "10"), {
    workspace, KWin: {MaximizeArea: 1}, print: console.log,
    callDBus(bus, path, iface, method, data, next) {
        assert(!data.includes("secret"));
        rows = JSON.parse(data)[1];
        assert.deepStrictEqual(JSON.parse(data)[2], [[-250,72],[-800,0,800,600,-800,30,800,570]]);
        reply = next;
    }
});
function action(op, pid=73) {
    reply(JSON.stringify([["ALL", [], []], [[-1, pid, op, 200, 20, 450, 300]]]));
}
action("MOVE", 99);
assert.equal(w.frameGeometry.x, 10);
reply(JSON.stringify([["ALL", [], []], [[-1, 73, "MOVE", -620, 80, 0, 0]]]));
assert.equal(w.frameGeometry.x, -620);
action("PLACE");
assert.equal(rows[0][3], 450);
action("MINIMIZE");
assert.equal(rows[0][6], 1);
action("UNDO");
action("FOCUS");
assert.equal(rows[0][6], 4);
action("MAXIMIZE");
assert.equal(rows[0][6], 6);
action("RESTORE");
workspace.currentDesktop = {id:"B"};
action("MINIMIZE");
assert(!w.minimized && rows.length === 0);
console.log("PASS KWin owner, geometry, workspace, privacy and action checks");
