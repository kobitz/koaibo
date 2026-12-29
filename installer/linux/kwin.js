// Loaded for this scanner session only. Titles are filtered inside KWin.
const endpoint = "__BUS__";
const parentPid = __PID__;
let serial = 0;
const ids = new Map();
let filters = ["ALL", [], []];

function allowed(w) {
    if (!w.normalWindow || w.pid <= 0 || w.pid === parentPid || w.deleted ||
        (w.desktops.length && !w.desktops.includes(workspace.currentDesktop)) ||
        (w.activities && w.activities.length && !w.activities.includes(workspace.currentActivity)))
        return false;
    const [mode, include, ignore] = filters;
    const caption = String(w.caption || "");
    return !/^Koaibo Wayland Surface(?: -?[0-9]+)?$/.test(caption) && mode !== "NONE" &&
        !ignore.some(s => caption.includes(s)) &&
        (mode !== "LISTED" || include.some(s => caption.includes(s)));
}

function apply(w, action) {
    const [id, pid, op, x, y, width, height] = action;
    if (!w || !allowed(w) || w.pid !== pid || ids.get(String(w.internalId)) !== id) return;
    switch (op) {
    case "FOCUS": w.minimized = false; workspace.activeWindow = w; break;
    case "MINIMIZE": if (w.minimizable) w.minimized = true; break;
    case "UNDO": w.minimized = false; break;
    case "MAXIMIZE": if (w.maximizable) w.setMaximize(true, true); break;
    case "RESTORE": w.minimized = false; w.setMaximize(false, false); break;
    case "CLOSE": if (w.closeable) w.closeWindow(); break;
    case "PLACE":
    case "MOVE": {
        if (!w.moveable || w.fullScreen) return;
        if (op === "PLACE") {
            if (!w.resizeable || width < 1 || height < 1) return;
            w.setMaximize(false, false);
        }
        const r = w.frameGeometry;
        r.x = x; r.y = y;
        if (op === "PLACE") { r.width = width; r.height = height; }
        w.frameGeometry = r;
        break;
    }
    }
}

function layout() {
    const p = workspace.cursorPos;
    if (!p) return [];
    const result = [[Math.round(p.x), Math.round(p.y)]];
    for (const screen of workspace.screens || []) {
        const b = screen.geometry;
        if (!b) continue;
        let r = b;
        try { r = workspace.clientArea(KWin.MaximizeArea, screen, workspace.currentDesktop) || b; }
        catch (_) { /* older Plasma */ }
        result.push([b.x, b.y, b.width, b.height, r.x, r.y, r.width, r.height].map(Math.round));
    }
    return result;
}

function scan() {
    const desktop = String(workspace.currentDesktop.id) + "/" + String(workspace.currentActivity);
    const targets = new Map();
    const seen = new Set();
    const rows = [];
    for (const w of Array.from(workspace.stackingOrder).reverse()) {
        if (!allowed(w)) continue;
        const key = String(w.internalId);
        seen.add(key);
        if (!ids.has(key)) ids.set(key, --serial);
        const id = ids.get(key);
        targets.set(id, w);
        const r = w.frameGeometry;
        rows.push([id, Math.round(r.x), Math.round(r.y), Math.round(r.width), Math.round(r.height),
            w.pid, (w.minimized ? 1 : 0) | (w.maximizeMode === 3 ? 2 : 0) |
            (workspace.activeWindow === w ? 4 : 0) | (w.fullScreen ? 8 : 0),
            String(w.resourceClass || w.desktopFileName || "Window")]);
    }
    for (const key of ids.keys()) if (!seen.has(key)) ids.delete(key);
    callDBus(endpoint, "/Koaibo", "org.koaibo.Plasma", "Exchange",
        JSON.stringify([desktop, rows, layout()]), function(reply) {
            if (!reply) return;
            const [next, actions] = JSON.parse(reply);
            filters = next;
            if (desktop === String(workspace.currentDesktop.id) + "/" + String(workspace.currentActivity)) {
                for (const action of actions) {
                    try { apply(targets.get(action[0]), action); } catch (e) { print(String(e)); }
                }
            }
            scan();
        });
}
scan();
