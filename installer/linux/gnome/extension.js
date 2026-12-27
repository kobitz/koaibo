import Gio from 'gi://Gio';
import Meta from 'gi://Meta';
import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';

const xml = `<node><interface name="org.koaibo.Windows">
    <method name="Frames">
        <arg type="i" direction="in"/>
        <arg type="a(iiiii)" direction="out"/>
    </method>
</interface></node>`;

export default class WindowEdges extends Extension {
    enable() {
        this.service = Gio.DBusExportedObject.wrapJSObject(xml, this);
        this.service.export(Gio.DBus.session, '/org/koaibo/Windows');
    }

    disable() {
        this.service.unexport();
        this.service = null;
    }

    Frames(pid) {
        const workspace = global.workspace_manager.get_active_workspace();
        const windows = global.display.sort_windows_by_stacking(workspace.list_windows());
        const frames = [];
        for (const window of windows.reverse()) {
            if (!window.showing_on_its_workspace() || window.minimized || window.get_pid() === pid)
                continue;
            if (![Meta.WindowType.NORMAL, Meta.WindowType.DIALOG, Meta.WindowType.MODAL_DIALOG]
                .includes(window.get_window_type()))
                continue;
            const {x, y, width, height} = window.get_frame_rect();
            frames.push([window.get_stable_sequence(), x, y, width, height]);
        }
        return frames;
    }
}
