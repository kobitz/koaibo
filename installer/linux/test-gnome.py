"""Run the extension's actual D-Bus export against a simulated Shell workspace."""
from pathlib import Path
import subprocess
import tempfile
from windows import gnome_reader

source = Path(__file__).with_name("gnome").joinpath("extension.js").read_text()
source = source.replace("import Clutter from 'gi://Clutter';",
                        "const Clutter = {Clone: class { set_position(){} set_size(){} destroy(){} }};")
source = source.replace("import Meta from 'gi://Meta';",
                        "const Meta = {WindowType: {NORMAL: 0, DIALOG: 1, MODAL_DIALOG: 2}};")
source = source.replace("import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';",
                        "class Extension {}")
source += """
import GLib from 'gi://GLib';
let moved = -45;
function fixture(id, minimized = false) {
    return {
        get_pid: () => -1,
        get_title: () => "Test " + id,
        allows_move: () => true,
        move_frame: (_, x) => { moved = x; },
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
const global = {
    get_window_actors: () => [overlay],
    window_group: {add_child() {}},
    workspace_manager: {get_active_workspace: () => ({
        list_windows: () => [fixture(1), fixture(2, true), fixture(3)],
    })},
    display: {sort_windows_by_stacking: windows => windows},
};
const extension = new WindowEdges();
extension.enable();
extension.syncOverlays(42);
if (overlay.opacity !== 0) throw new Error("Overlay not attached");
extension.removeOverlay(overlay);
if (overlay.opacity !== 255) throw new Error("Overlay not restored");
Gio.bus_own_name_on_connection(Gio.DBus.session, 'org.gnome.Shell',
    Gio.BusNameOwnerFlags.NONE, () => print('ready'), () => print('failed'));
new GLib.MainLoop(null, false).run();
"""
with tempfile.TemporaryDirectory() as directory:
    script = Path(directory) / "probe.js"
    script.write_text(source)
    with subprocess.Popen(["gjs", "-m", str(script)], stdout=subprocess.PIPE, text=True) as process:
        try:
            assert process.stdout.readline().strip() == "ready"
            read, move = gnome_reader()
            frames = read()
            assert frames == [(3, -45, 10, 300, 200), (1, -45, 10, 300, 200)], frames
            assert read("NONE") == []
            assert read("LISTED", ["Test 1"], []) == [frames[1]]
            assert read("ALL", [], ["Test 3"]) == [frames[1]]
            move(3, 125, 20)
            assert read()[0][1] == 125
            print("PASS GNOME D-Bus geometry, stacking and minimized window filtering")
        finally:
            process.terminate()
