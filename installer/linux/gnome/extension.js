import * as Dialog from 'resource:///org/gnome/shell/ui/dialog.js';
import * as ModalDialog from 'resource:///org/gnome/shell/ui/modalDialog.js';
import Clutter from 'gi://Clutter';
import Gio from 'gi://Gio';
import GLib from 'gi://GLib';
import * as Main from 'resource:///org/gnome/shell/ui/main.js';
import Meta from 'gi://Meta';
import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';

const xml = `<node><interface name="org.koaibo.Windows">
    <method name="Layout"><arg type="aai" direction="out"/></method>
    <method name="PlaceSurface">
        <arg type="i" direction="in"/><arg type="i" direction="in"/>
        <arg type="i" direction="in"/><arg type="i" direction="in"/>
        <arg type="b" direction="in"/><arg type="b" direction="out"/>
    </method>
    <method name="SurfaceBelow">
        <arg type="i" direction="in"/><arg type="i" direction="in"/><arg type="i" direction="in"/>
        <arg type="b" direction="out"/>
    </method>
    <method name="Surface">
        <arg type="i" direction="in"/><arg type="i" direction="in"/><arg type="i" direction="in"/>
        <arg type="b" direction="out"/>
    </method>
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
    <method name="Desktop">
        <arg type="i" direction="in"/><arg type="s" direction="in"/>
        <arg type="as" direction="in"/><arg type="as" direction="in"/>
        <arg type="i" direction="out"/><arg type="a(iiiiiiis)" direction="out"/>
    </method>
    <method name="Action">
        <arg type="i" direction="in"/><arg type="i" direction="in"/>
        <arg type="i" direction="in"/><arg type="s" direction="in"/>
        <arg type="i" direction="in"/><arg type="i" direction="in"/>
        <arg type="i" direction="in"/><arg type="i" direction="in"/>
        <arg type="b" direction="out"/>
    </method>
    <method name="Gestures"><arg type="as" direction="out"/></method>
</interface></node>`;

export default class WindowEdges extends Extension {
    enable() {
        this.overlays = new Map();
        this.gestures = new Set();
        // Explicit desktop-side allowlist. Never accept input subscriptions from bus clients.
        if (this.path) {
            const file = Gio.File.new_for_path(this.path + '/gestures.txt');
            if (file.query_exists(null)) {
                const [, data] = file.load_contents(null);
                for (const line of new TextDecoder().decode(data).split('\n')) {
                    const combo = line.trim().toLowerCase();
                    if (/^(?:(?:ctrl|shift|alt|meta)\+)*(?:mouse[123]|ctrl|shift|alt|meta)$/.test(combo))
                        this.gestures.add(combo);
                }
            }
        }
        // Resolve unique connection names through the bus. Never trust a PID in method arguments.
        this.clients = new Map();
        const handlers = {};
        for (const method of Gio.DBusNodeInfo.new_for_xml(xml).interfaces[0].methods) {
            const name = method.name;
            const signature = '(' + method.out_args.map(a => a.signature).join('') + ')';
            handlers[name + 'Async'] = (args, invocation) => {
                this.dispatch(name, signature, args, invocation);
            };
        }
        this.service = Gio.DBusExportedObject.wrapJSObject(xml, handlers);
        this.service.export(Gio.DBus.session, '/org/koaibo/Windows');
    }

    identify(pid) {
        const proc = (n, key) => new TextDecoder().decode(GLib.file_get_contents('/proc/' + n + '/' + key)[1]);
        const exe = n => GLib.file_read_link('/proc/' + n + '/exe');
        const args = proc(pid, 'cmdline').split('\0');
        const parent = Number(proc(pid, 'status').match(/^PPid:\s+(\d+)/m)?.[1]);
        if (!parent || !/^\/usr\/bin\/python3(\.\d+)?$/.test(exe(pid)) ||
            args[0] !== '/usr/bin/python3' || args[1] !== '-I' || !args[2]?.startsWith('/') ||
            !exe(parent).endsWith('/bin/java')) return null;
        const java = proc(parent, 'cmdline').split('\0');
        const index = java.indexOf('-jar');
        if (index < 0 || java[index + 1] !== 'koaibo.jar') return null;
        const helper = GLib.path_get_basename(args[2]);
        if (!['windows.py', 'surface.py', 'shortcuts.py'].includes(helper)) return null;
        const stat = path => Gio.File.new_for_path(path).query_info('id::file', Gio.FileQueryInfoFlags.NONE,
            null).get_attribute_string('id::file');
        const expected = stat('/proc/' + parent + '/cwd/' + helper);
        if (!expected || stat(args[2]) !== expected) return null;
        return {pid, parent, helper};
    }

    dispatch(name, signature, args, invocation) {
        const sender = invocation.get_sender();
        const reject = () => invocation.return_dbus_error('org.freedesktop.DBus.Error.AccessDenied',
            'Koaibo helper required');
        const run = client => {
            if (!this.service || !client || Main.sessionMode.isLocked || Main.sessionMode.isGreeter)
                return reject();
            const surface = name === 'PlaceSurface' || name === 'Surface' || name === 'SurfaceBelow';
            const helper = surface ? 'surface.py' : name === 'Gestures' ? 'shortcuts.py' : 'windows.py';
            if (client.helper !== helper || (surface && args[0] !== client.pid) ||
                ((name === 'Desktop' || name === 'Frames') && args[0] !== client.parent))
                return reject();
            try {
                const value = this[name](...args);
                const output = name === 'Desktop' ? value : name === 'Move' ? [] : [value];
                invocation.return_value(new GLib.Variant(signature, output));
            } catch (e) {
                invocation.return_dbus_error('org.koaibo.Unavailable', 'Desktop operation unavailable');
            }
        };
        if (this.clients.has(sender)) return run(this.clients.get(sender));
        Gio.DBus.session.call('org.freedesktop.DBus', '/org/freedesktop/DBus', 'org.freedesktop.DBus',
            'GetConnectionUnixProcessID', new GLib.Variant('(s)', [sender]), null, Gio.DBusCallFlags.NONE,
            1000, null, (bus, result) => {
                let client;
                try {
                    client = this.identify(bus.call_finish(result).deepUnpack()[0]);
                } catch (_) { return reject(); }
                if (!client || !this.service) return reject();
                if (this.clients.size >= 128) this.clients.clear();
                this.clients.set(sender, client);
                run(client);
            });
    }

    disable() {
        this.clients.clear();
        this.closePrompt?.close();
        this.closePrompt = null;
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

    Gestures() {
        if (!this.gestures.size || Main.sessionMode.isLocked || Main.sessionMode.isGreeter)
            return [];
        const state = global.get_pointer()[2];
        const masks = Clutter.ModifierType;
        const active = [];
        for (const [key, mask] of [['ctrl', masks.CONTROL_MASK], ['shift', masks.SHIFT_MASK],
            ['alt', masks.MOD1_MASK], ['meta', masks.MOD4_MASK | masks.SUPER_MASK]])
            if (state & mask) active.push(key);
        const result = [];
        for (let n = 1; n <= 3; n++) {
            if (state & masks['BUTTON' + n + '_MASK']) {
                const combo = [...active, 'mouse' + n].join('+');
                if (this.gestures.has(combo)) result.push(combo);
            }
        }
        const modifiers = active.join('+');
        if (this.gestures.has(modifiers)) result.push(modifiers);
        return result;
    }

    Action(desktop, id, pid, op, x, y, width, height) {
        const workspace = global.workspace_manager.get_active_workspace();
        if (Main.sessionMode.isLocked || Main.sessionMode.isGreeter || workspace.index() !== desktop)
            return false;
        const window = workspace.list_windows().find(w => w.get_stable_sequence() === id);
        if (!window || window.get_window_type() !== Meta.WindowType.NORMAL ||
            window.get_pid() !== pid || (!window.minimized && !window.showing_on_its_workspace()))
            return false;
        const flags = Meta.MaximizeFlags?.BOTH;
        const unmaximize = () => flags === undefined ? window.unmaximize() : window.unmaximize(flags);
        switch (op) {
        case 'CLOSE': {
            if (this.closePrompt || window.minimized || !window.can_close())
                return false;
            const modal = new ModalDialog.ModalDialog();
            this.closePrompt = modal;
            const app = (window.get_wm_class?.() || 'application').replace(/[<>&]/g, '');
            modal.contentLayout.add_child(new Dialog.MessageDialogContent({
                title: 'Koaibo window request',
                description: 'Close the selected ' + app + ' window? Unsaved changes may be lost.',
            }));
            modal.setButtons([
                {label: 'Cancel', key: Clutter.KEY_Escape, default: true, action: () => modal.close()},
                {label: 'Request close', action: () => {
                    const pending = this.closePrompt === modal;
                    modal.close();
                    const active = global.workspace_manager.get_active_workspace();
                    if (pending && !Main.sessionMode.isLocked && !Main.sessionMode.isGreeter &&
                        active.index() === desktop && active.list_windows().includes(window) &&
                        window.get_pid() === pid && !window.minimized && window.showing_on_its_workspace() &&
                        window.can_close())
                        window.delete(global.get_current_time());
                }},
            ]);
            modal.connect('closed', () => {
                if (this.closePrompt === modal) this.closePrompt = null;
            });
            if (modal.open()) return true;
            this.closePrompt = null;
            modal.destroy();
            return false;
        }
        case 'MINIMIZE':
            if (window.minimized || !window.can_minimize()) return false;
            window.minimize();
            break;
        case 'UNDO':
            if (!window.minimized) return false;
            window.unminimize();
            break;
        case 'RESTORE':
            if (window.minimized) window.unminimize();
            unmaximize();
            break;
        case 'MAXIMIZE':
            if (!window.can_maximize()) return false;
            if (window.minimized) window.unminimize();
            if (flags === undefined) window.maximize();
            else window.maximize(flags);
            break;
        case 'FOCUS':
            window.activate(global.get_current_time());
            break;
        case 'PLACE': {
            if (!window.allows_resize() || width < 1 || height < 1) return false;
            if (window.minimized) window.unminimize();
            unmaximize();
            let area = window.get_work_area_current_monitor();
            for (let i = 0; i < global.display.get_n_monitors(); i++) {
                const bounds = global.display.get_monitor_geometry(i);
                if (x >= bounds.x && y >= bounds.y && x < bounds.x + bounds.width && y < bounds.y + bounds.height)
                    area = workspace.get_work_area_for_monitor(i);
            }
            window.move_resize_frame(false,
                Math.max(area.x, Math.min(x, area.x + area.width - 48)),
                Math.max(area.y, Math.min(y, area.y + area.height - 32)),
                Math.min(width, area.width), Math.min(height, area.height));
            break;
        }
        case 'MOVE':
            if (!window.allows_move()) return false;
            this.Move(id, x, y);
            break;
        default:
            return false;
        }
        return true;
    }

    Layout() {
        if (Main.sessionMode.isLocked || Main.sessionMode.isGreeter) return [];
        const workspace = global.workspace_manager.get_active_workspace();
        const [x, y, state] = global.get_pointer();
        const buttons = Clutter.ModifierType.BUTTON1_MASK | Clutter.ModifierType.BUTTON3_MASK;
        const rows = [[x, y, state & buttons ? 1 : 0]];
        for (let i = 0; i < global.display.get_n_monitors(); i++) {
            const b = global.display.get_monitor_geometry(i);
            const r = workspace.get_work_area_for_monitor(i);
            rows.push([b.x, b.y, b.width, b.height, r.x, r.y, r.width, r.height]);
        }
        return rows;
    }

    Move(id, x, y) {
        if (Main.sessionMode.isLocked || Main.sessionMode.isGreeter) return;
        const workspace = global.workspace_manager.get_active_workspace();
        const window = workspace.list_windows().find(w => w.get_stable_sequence() === id);
        if (!window || !window.showing_on_its_workspace() || window.minimized ||
            window.get_window_type() !== Meta.WindowType.NORMAL || !window.allows_move())
            return;
        if (window.is_fullscreen?.()) return;
        let area = window.get_work_area_current_monitor();
        const width = window.get_frame_rect().width;
        const center = x + width / 2;
        for (let i = 0; i < global.display.get_n_monitors(); i++) {
            const b = global.display.get_monitor_geometry(i);
            if (center >= b.x && center < b.x + b.width && y >= b.y && y < b.y + b.height) {
                area = workspace.get_work_area_for_monitor(i);
                break;
            }
        }
        window.move_frame(false,
            Math.max(area.x - width + 48, Math.min(area.x + area.width - 48, x)),
            Math.max(area.y, Math.min(area.y + area.height - 32, y)));
    }

    Frames(pid, mode, allowed, ignored) {
        return this.Desktop(pid, mode, allowed, ignored)[1].filter(row => !(row[6] & 1)).map(row => row.slice(0, 5));
    }

    SurfaceBelow(pid, x, y) {
        return this.placeSurface(pid, x, y, false);
    }

    Surface(pid, x, y) {
        return this.placeSurface(pid, x, y, true);
    }

    PlaceSurface(pid, key, x, y, above) {
        return key !== 0 && this.placeSurface(pid, x, y, above, 'Koaibo Wayland Surface ' + key);
    }

    placeSurface(pid, x, y, above, title = 'Koaibo Wayland Surface') {
        if (Main.sessionMode.isLocked || Main.sessionMode.isGreeter || pid <= 1) return false;
        const workspace = global.workspace_manager.get_active_workspace();
        const surface = workspace.list_windows().find(w => w.get_pid() === pid &&
            w.get_title() === title && w.get_client_type() === Meta.WindowClientType.WAYLAND);
        if (!surface || surface.minimized || !surface.allows_move()) return false;
        if (above) {
            if (!surface.is_above()) surface.make_above();
        } else {
            if (surface.is_above()) surface.unmake_above();
            surface.lower();
        }
        const frame = surface.get_frame_rect();
        // A user move may hang off the screen; mascot sprites have transparent padding at walls.
        if (frame.x !== x || frame.y !== y) surface.move_frame(true, x, y);
        return true;
    }

    Desktop(pid, mode, allowed, ignored) {
        this.syncOverlays(pid);
        const workspace = global.workspace_manager.get_active_workspace();
        const windows = global.display.sort_windows_by_stacking(workspace.list_windows());
        const frames = [];
        for (const window of windows.reverse()) {
            if ((!window.showing_on_its_workspace() && !window.minimized) || window.get_pid() === pid)
                continue;
            // Desktop icons and other helpers cover the screen without being visible windows.
            if (window.customJS_ding || window.is_skip_taskbar?.()) continue;
            if (![Meta.WindowType.NORMAL, Meta.WindowType.DIALOG, Meta.WindowType.MODAL_DIALOG]
                .includes(window.get_window_type()))
                continue;
            const title = window.get_title() ?? '';
            if (/^Koaibo Wayland Surface(?: -?[0-9]+)?$/.test(title)) continue;
            if (mode === 'NONE' || ignored.some(fragment => title.includes(fragment)) ||
                (mode === 'LISTED' && !allowed.some(fragment => title.includes(fragment))))
                continue;
            const {x, y, width, height} = window.get_frame_rect();
            const maximized = window.is_maximized?.() ?? (window.maximized_horizontally && window.maximized_vertically);
            const flags = (window.minimized ? 1 : 0) | (maximized ? 2 : 0) | (window.has_focus?.() ? 4 : 0) | (window.is_fullscreen?.() ? 8 : 0);
            frames.push([window.get_stable_sequence(), x, y, width, height, window.get_pid(),
                flags, window.get_wm_class?.() || 'Window']);
        }
        return [workspace.index(), frames];
    }
}
