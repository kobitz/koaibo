"""Run the extension's actual D-Bus export against a simulated Shell workspace."""
from pathlib import Path
import subprocess
import tempfile
from windows import gnome_reader

source = Path(__file__).with_name("gnome").joinpath("extension.js").read_text()
source = source.replace("import Meta from 'gi://Meta';",
                        "const Meta = {WindowType: {NORMAL: 0, DIALOG: 1, MODAL_DIALOG: 2}};")
source = source.replace("import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';",
                        "class Extension {}")
source += """
import GLib from 'gi://GLib';
function fixture(id, minimized = false) {
    return {
        get_pid: () => -1,
        get_frame_rect: () => ({x: -45, y: 10, width: 300, height: 200}),
        get_stable_sequence: () => id,
        get_window_type: () => Meta.WindowType.NORMAL,
        showing_on_its_workspace: () => true,
        minimized,
    };
}
const global = {
    workspace_manager: {get_active_workspace: () => ({
        list_windows: () => [fixture(1), fixture(2, true), fixture(3)],
    })},
    display: {sort_windows_by_stacking: windows => windows},
};
const extension = new WindowEdges();
extension.enable();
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
            frames = gnome_reader()()
            assert frames == [(3, -45, 10, 300, 200), (1, -45, 10, 300, 200)], frames
            print("PASS GNOME D-Bus geometry, stacking and minimized window filtering")
        finally:
            process.terminate()
