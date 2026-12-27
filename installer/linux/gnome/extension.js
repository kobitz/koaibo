import Clutter from 'gi://Clutter';
import Gio from 'gi://Gio';
import Meta from 'gi://Meta';
import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';

const xml = `<node><interface name="org.koaibo.Windows">
    <method name="Frames">
        <arg type="i" direction="in"/>
        <arg type="s" direction="in"/>
        <arg type="as" direction="in"/>
        <arg type="as" direction="in"/>
        <arg type="a(iiiii)" direction="out"/>
    </method>
    <method name="Move">
        <arg type="i" direction="in"/>
        <arg type="i" direction="in"/>
        <arg type="i" direction="in"/>
    </method>
</interface></node>`;

export default class WindowEdges extends Extension {
    enable() {
        this.overlays = new Map();
        this.service = Gio.DBusExportedObject.wrapJSObject(xml, this);
        this.service.export(Gio.DBus.session, '/org/koaibo/Windows');
    }

    disable() {
        for (const actor of [...this.overlays.keys()])
            this.removeOverlay(actor);
        this.service.unexport();
        this.service = null;
    }

    removeOverlay(actor) {
        const overlay = this.overlays.get(actor);
        if (!overlay) return;
        this.overlays.delete(actor);
        for (const signal of overlay.signals)
            actor.disconnect(signal);
        overlay.clone.destroy();
        actor.opacity = overlay.opacity;
    }

    // Present the XWayland buffer in a non-reactive compositor actor. Keep it
    // in the window group so Shell overview, lock and system UI stay above it.
    syncOverlays(pid) {
        const seen = new Set();
        for (const actor of global.get_window_actors()) {
            const window = actor.meta_window;
            if (!window || window.get_pid() !== pid || window.get_title() !== 'Koaibo Overlay'
                || !window.showing_on_its_workspace() || !actor.visible)
                continue;
            seen.add(actor);
            if (this.overlays.has(actor)) continue;
            const surface = actor.get_first_child();
            if (!surface || actor.get_parent() !== global.window_group) continue;
            const clone = new Clutter.Clone({source: surface, reactive: false});
            const layout = () => {
                clone.set_position(actor.x + surface.x, actor.y + surface.y);
                clone.set_size(surface.width, surface.height);
            };
            global.window_group.add_child(clone);
            layout();
            const signals = [
                actor.connect('notify::allocation', layout),
                actor.connect('notify::visible', () => { clone.visible = actor.visible; }),
                actor.connect('destroy', () => this.removeOverlay(actor)),
            ];
            this.overlays.set(actor, {clone, signals, opacity: actor.opacity, pid});
            actor.opacity = 0;
        }
        for (const [actor, overlay] of this.overlays) {
            if (overlay.pid === pid && !seen.has(actor))
                this.removeOverlay(actor);
        }
    }

    Move(id, x, y) {
        const workspace = global.workspace_manager.get_active_workspace();
        const window = workspace.list_windows().find(w => w.get_stable_sequence() === id);
        if (!window || !window.showing_on_its_workspace() || window.minimized ||
            window.get_window_type() !== Meta.WindowType.NORMAL || !window.allows_move())
            return;
        const area = window.get_work_area_current_monitor();
        const width = window.get_frame_rect().width;
        window.move_frame(false,
            Math.max(area.x - width + 48, Math.min(area.x + area.width - 48, x)),
            Math.max(area.y, Math.min(area.y + area.height - 32, y)));
    }

    Frames(pid, mode, allowed, ignored) {
        this.syncOverlays(pid);
        const workspace = global.workspace_manager.get_active_workspace();
        const windows = global.display.sort_windows_by_stacking(workspace.list_windows());
        const frames = [];
        for (const window of windows.reverse()) {
            if (!window.showing_on_its_workspace() || window.minimized || window.get_pid() === pid)
                continue;
            if (![Meta.WindowType.NORMAL, Meta.WindowType.DIALOG, Meta.WindowType.MODAL_DIALOG]
                .includes(window.get_window_type()))
                continue;
            const title = window.get_title() ?? '';
            if (mode === 'NONE' || ignored.some(fragment => title.includes(fragment)) ||
                (mode === 'LISTED' && !allowed.some(fragment => title.includes(fragment))))
                continue;
            const {x, y, width, height} = window.get_frame_rect();
            frames.push([window.get_stable_sequence(), x, y, width, height]);
        }
        return frames;
    }
}
