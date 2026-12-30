"""Run the extension's actual D-Bus export against a simulated Shell workspace."""
import os
import sys
from pathlib import Path
import subprocess
import tempfile
from windows import gnome_reader, shell_desktop, Actions

source = Path(__file__).with_name("gnome").joinpath("extension.js").read_text()
source = source.replace("import Clutter from 'gi://Clutter';",
                        "const Clutter = {Clone: class { set_position(){} set_size(){} destroy(){} }};")
source = source.replace("import Meta from 'gi://Meta';",
                        "const Meta = {WindowType: {NORMAL: 0, DIALOG: 1, MODAL_DIALOG: 2}};")
source = source.replace("import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';",
                        "class Extension {}")
source = source.replace("import * as Main from 'resource:///org/gnome/shell/ui/main.js';",
                        "const Main = {sessionMode: {isLocked: false}};")
source = source.replace("""import * as Dialog from 'resource:///org/gnome/shell/ui/dialog.js';
import * as ModalDialog from 'resource:///org/gnome/shell/ui/modalDialog.js';""", """
let prompt = null;
const Dialog = {MessageDialogContent: class {}};
const ModalDialog = {ModalDialog: class {
    constructor() { this.contentLayout = {add_child() {}}; }
    setButtons(buttons) { this.buttons = buttons; }
    connect(signal, cb) { this.onclose = cb; }
    open() { prompt = this; return true; }
    close() { this.onclose(); }
}};
""")
source += """
let moved = -45, movedByUser = false;
function fixture(id, minimized = false) {
    return {
        get_pid: () => -1,
        get_title: () => "Test " + id,
        allows_move: () => true,
        can_minimize: () => true,
        minimize() { this.minimized = true; },
        unminimize() { this.minimized = false; },
        can_maximize: () => true,
        maximize() { this.maximized = true; },
        unmaximize() { this.maximized = false; },
        is_maximized() { return this.maximized; },
        activate() { this.focused = true; },
        has_focus() { return this.focused; },
        allows_resize: () => true,
        move_resize_frame: (_, x) => { moved = x; },
        move_frame: (userOp, x) => { moved = x; movedByUser = userOp; },
        get_work_area_current_monitor: () => ({x: 0, y: 0, width: 1000, height: 800}),
        get_frame_rect: () => ({x: moved, y: 10, width: 300, height: 200}),
        get_stable_sequence: () => id,
        get_window_type: () => Meta.WindowType.NORMAL,
        showing_on_its_workspace: () => true,
        minimized,
    };
}
const overlay = {
    meta_window: {get_pid: () => 42, get_title: () => 'Koaibo Overlay', showing_on_its_workspace: () => true},
    get_first_child: () => ({width: 64, height: 64, x: 0, y: 0}),
    get_parent: () => global.window_group,
    visible: true, opacity: 255, x: 0, y: 0,
    connect: () => 1, disconnect() {},
};
const clients = [fixture(1), fixture(2, true), fixture(3)];
const global = {
    get_current_time: () => 1,
    get_window_actors: () => [overlay],
    window_group: {add_child() {}},
    workspace_manager: {get_active_workspace: () => ({
        index: () => 4, list_windows: () => clients,
        get_work_area_for_monitor: i => ({x: i ? 0 : -1000, y: 20, width: 1000, height: 780}),
    })},
    display: {get_n_monitors: () => 2,
        get_monitor_geometry: i => ({x: i ? 0 : -1000, y: 0, width: 1000, height: 800}), sort_windows_by_stacking: windows => [...windows]},
};
Meta.WindowClientType = {WAYLAND: 1};
const extension = new WindowEdges();
const native = fixture(71);
native.get_title = () => 'Koaibo Wayland Surface';
native.get_pid = () => 555;
native.get_client_type = () => 1;
let pinned = true, lowered = false;
native.is_above = () => pinned;
native.make_above = () => pinned = true;
native.unmake_above = () => pinned = false;
native.lower = () => lowered = true;
clients.push(native);
if (extension.Surface(556, 10, 20) || !extension.Surface(555, 10, 20) || moved !== 10 || !movedByUser)
    throw new Error('Wayland surface placement');
if (!extension.SurfaceBelow(555, 12, 18) || pinned || !lowered || moved !== 12)
    throw new Error('lower layer');
if (!extension.Surface(555, 15, 25) || !pinned) throw new Error('restore layer');
native.get_title = () => 'Koaibo Wayland Surface 9';
if (extension.PlaceSurface(555, 8, 11, 1, true) || extension.PlaceSurface(556, 9, 11, 1, true)
    || !extension.PlaceSurface(555, 9, 17, 1, true) || moved !== 17)
    throw new Error('pooled surface routing');
clients.pop();
moved = -45;
extension.enable();
let closes = 0;
clients[2].can_close = () => true;
clients[2].delete = () => closes++;
for (const choice of ['cancel', 'locked', 'approve']) {
    if (!extension.Action(4, 3, -1, 'CLOSE', 0, 0, 0, 0) || closes)
        throw new Error('unexpected close');
    Main.sessionMode.isLocked = choice === 'locked';
    prompt.buttons[choice === 'cancel' ? 0 : 1].action();
    Main.sessionMode.isLocked = false;
}
if (closes !== 1) throw new Error('close confirmation');
Clutter.ModifierType = {CONTROL_MASK: 4, BUTTON1_MASK: 256};
global.get_pointer = () => [-420, 90, 260];
extension.gestures.add("ctrl+mouse1");
if (extension.Gestures().join() !== "ctrl+mouse1") throw new Error("gesture");
Main.sessionMode.isLocked = true;
if (extension.Layout().length || extension.Gestures().length) throw new Error("lock screen");
Main.sessionMode.isLocked = false;
extension.syncOverlays(42);
if (overlay.opacity !== 0) throw new Error("Overlay not attached");
extension.removeOverlay(overlay);
if (overlay.opacity !== 255) throw new Error("Overlay not restored");
Gio.bus_own_name_on_connection(Gio.DBus.session, 'org.gnome.Shell',
    Gio.BusNameOwnerFlags.NONE, () => print('ready'), () => print('failed'));
new GLib.MainLoop(null, false).run();
"""
# Give just this fixture process the scanner role. Other senders must go through the production check.
source = source.replace("extension.enable();", """
const identify = extension.identify.bind(extension);
extension.identify = pid => pid === %d ? {pid, parent: %d, helper: 'windows.py'} : identify(pid);
extension.enable();
""" % (os.getpid(), os.getppid()))
with tempfile.TemporaryDirectory() as directory:
    script = Path(directory) / "probe.js"
    script.write_text(source)
    with subprocess.Popen(["gjs", "-m", str(script)], stdout=subprocess.PIPE, text=True) as process:
        try:
            assert process.stdout.readline().strip() == "ready"
            denied = subprocess.run([sys.executable, "-c", """
from gi.repository import Gio, GLib
bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)
try:
    bus.call_sync("org.gnome.Shell", "/org/koaibo/Windows", "org.koaibo.Windows",
                  "Layout", None, None, 0, 2000, None)
except GLib.Error as error:
    assert "AccessDenied" in str(error), error
else:
    raise AssertionError("unrelated bus client could read the pointer")
"""])
            assert denied.returncode == 0
            read, move = gnome_reader()
            frames = read()
            assert frames == [(3, -45, 10, 300, 200), (1, -45, 10, 300, 200)], frames
            assert read("NONE") == []
            assert read("LISTED", ["Test 1"], []) == [frames[1]]
            assert read("ALL", [], ["Test 3"]) == [frames[1]]
            move(3, 125, 20)
            assert read()[0][1] == 125
            snapshot, act = shell_desktop()
            read_all = lambda: snapshot("ALL", [], [])[1]
            read_all()
            assert snapshot.layout == [[-420, 90, 1], [-1000, 0, 1000, 800, -1000, 20, 1000, 780],
                                       [0, 0, 1000, 800, 0, 20, 1000, 780]], snapshot.layout
            assert act(4, read_all()[0], "MOVE", -650, 80, 0, 0)
            assert read_all()[0][1] == -650
            dispatch = Actions()
            def action(op, workspace=4):
                dispatch.dispatch("g", 4, read_all(), f"g{workspace},-3,-1,{op},220,100,320,200", act)
            action("MINIMIZE", 3)
            assert len(read()) == 2
            action("MINIMIZE")
            assert len(read()) == 1
            action("UNDO")
            assert len(read()) == 2 and read_all()[1][6] == 1
            action("MAXIMIZE")
            assert read_all()[0][6] == 2
            action("RESTORE")
            action("FOCUS")
            assert read_all()[0][6] == 4
            action("PLACE")
            assert read_all()[0][1] == 220
            print("PASS GNOME gestures, workspace guard, minimize, selective restore, focus and placement")
            print("PASS GNOME D-Bus geometry, stacking and minimized window filtering")
        finally:
            process.terminate()
