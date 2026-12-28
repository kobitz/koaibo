package com.group_finity.mascot.generic;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.environment.Environment;
import com.group_finity.mascot.environment.WindowSurface;

/** Desktop geometry and mascot collision surfaces with shared Linux window geometry. */
class GenericEnvironment extends Environment {
    private final Area missingWindow = new Area();
    private final Area work = new Area();
    private boolean workReady;
    private Area active = missingWindow;
    private String workspace = "";
    private Long carried;
    private Point requested;
    private long carryOwner, lastProgress;
    private java.awt.Rectangle confirmed;
    private final Map<Long, WindowSurface> windows = new HashMap<>();
    private final Map<Integer, WindowSurface> surfaces = new HashMap<>();
    private final List<Area> contacts = new ArrayList<>();
    private final List<Area> contactView = Collections.unmodifiableList(contacts);

    GenericEnvironment() {
        missingWindow.setVisible(false);
    }

    @Override
    public void tickForMascot(Point anchor, boolean lookRight) {
        super.tick();
        contacts.clear();
        var snapshot = LinuxWindows.current;
        var desktopBounds = LinuxWindows.workArea(anchor, snapshot);
        workReady = desktopBounds != null;
        if (workReady) work.set(desktopBounds);
        for (WindowSurface area : windows.values()) area.setVisible(false);
        if (!workspace.equals(snapshot.workspace())) {
            workspace = snapshot.workspace();
            windows.clear();
            unlockActiveIE();
            active = missingWindow;
        }
        int index = 0;
        for (var frame : snapshot.frames()) {
            WindowSurface area = windows.computeIfAbsent(frame.id(), unused -> new WindowSurface());
            var bounds = frame.bounds();
            if (carried != null && frame.id() == carried) {
                if (frame.owner() != carryOwner || (frame.flags() & 11) != 0) {
                    unlockActiveIE();
                    active = missingWindow;
                } else if (!bounds.equals(confirmed)) {
                    confirmed = bounds;
                    lastProgress = System.nanoTime();
                }
            }
            if (carried != null && frame.id() == carried && requested != null
                    && System.nanoTime() - lastProgress < 250_000_000L) {
                // The compositor may acknowledge a move several animation ticks later.
                bounds = new java.awt.Rectangle(requested.x, requested.y, bounds.width, bounds.height);
            }
            area.update(bounds, snapshot.covers(), index++);
            contacts.add(area);
        }
        windows.values().removeIf(area -> !area.isVisible());
        for (WindowSurface area : surfaces.values()) area.setVisible(false);
        for (var entry : CollisionRegistry.all().entrySet()) {
            int id = entry.getKey();
            if (!CollisionRegistry.canCollide(ownerId, id)) continue;
            WindowSurface area = surfaces.computeIfAbsent(id, unused -> new WindowSurface());
            area.updateMascot(entry.getValue());
            contacts.add(area);
        }
        surfaces.values().removeIf(area -> !area.isVisible());
        if (carried != null && !windows.containsKey(carried)) {
            unlockActiveIE();
            active = missingWindow;
            return;
        }
        active = getActiveIE(anchor, lookRight);
    }

    @Override public List<Area> getContactAreas() { return contactView; }
    @Override public List<Area> getAllIE() { return contactView; }
    @Override public Area getWorkArea() { return workReady ? work : getScreen(); }
    @Override public String getForegroundWindowTitle() {
        var focused = LinuxWindows.CONTROL.focusedWindow();
        return focused == null ? "" : focused.title;
    }
    @Override public boolean isObscuredByWindow(java.awt.Component window, java.awt.Rectangle opaque) {
        if (!Boolean.getBoolean("koaibo.wl") || opaque == null || opaque.isEmpty()) return false;
        for (var cover : LinuxWindows.current.covers()) if (cover.contains(opaque)) return true;
        return false;
    }

    @Override public Area getActiveIE() { return active; }

    @Override
    public Area getActiveIE(Point anchor, boolean lookRight) {
        if (carried != null) return active;
        Area contact = WindowSurface.findContact(contacts, anchor, lookRight);
        return contact == null ? missingWindow : contact;
    }

    @Override public String getActiveIETitle() {
        Long id = activeId();
        var frame = id == null ? null : LinuxWindows.current.find(id);
        return frame == null ? null : frame.app();
    }
    @Override public void minimizeActiveIE() {
        Long id = activeId();
        if (id != null && active.isVisible()) LinuxWindows.minimize(id);
    }
    @Override public void lockActiveIE() {
        if (carried != null) return;
        Long id = activeId();
        var frame = id == null ? null : LinuxWindows.current.find(id);
        if (frame == null || (frame.flags() & 11) != 0) return;
        carried = id;
        carryOwner = frame.owner();
        confirmed = frame.bounds();
        lastProgress = System.nanoTime();
    }

    private Long activeId() {
        for (var entry : windows.entrySet()) {
            if (entry.getValue() == active) return entry.getKey();
        }
        return null;
    }

    @Override public void unlockActiveIE() {
        carried = null;
        requested = null;
        confirmed = null;
    }

    @Override public void moveActiveIE(Point point) {
        Long id = carried == null ? activeId() : carried;
        if (id == null || !active.isVisible()) return;
        var frame = LinuxWindows.current.find(id);
        if (frame == null || (carried != null && frame.owner() != carryOwner)) return;
        Point target = new Point(point);
        if (LinuxWindows.move(id, target) && carried != null) {
            if (requested == null || confirmed.getLocation().equals(requested)) lastProgress = System.nanoTime();
            requested = target;
        }
    }
    @Override public void restoreIE() { LinuxWindows.restore(); }
    @Override public void refreshCache() { LinuxWindows.refreshRules(); }
    @Override public void dispose() { }
}
