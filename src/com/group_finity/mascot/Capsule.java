package com.group_finity.mascot;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.SavedMascotData;
import com.group_finity.mascot.config.SavedMascotData.Entry;
import com.group_finity.mascot.effect.BeamEffect;
import com.group_finity.mascot.effect.BeamOverlay;

import java.awt.Color;
import java.awt.EventQueue;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** One ball's stored mascot instances and its current capture or release animation. */
public final class Capsule {
    private static final int TRANSFER_TICKS = 14;
    private static final int MAX_CONTENTS_LENGTH = 45_000;
    private static final Color CAPTURE_COLOR = new Color(0xF68B82);
    private static final Color RELEASE_COLOR = new Color(0x89D8FF);

    private final Mascot ball;
    private final List<Entry> contents;
    private final AtomicReference<String> requests = new AtomicReference<>();
    private volatile Transfer transfer;

    private static final class Transfer {
        final Mascot target;
        final Entry release;
        final Point landing;
        final BeamOverlay beam = new BeamOverlay();
        int age;

        Transfer(Mascot target, Entry release, Point landing) {
            this.target = target;
            this.release = release;
            this.landing = landing;
        }
    }

    static boolean supported(Configuration config) {
        if (config == null) return false;
        var action = config.getActionBuilderFor(config.getSchema().getString("Thrown"));
        return action != null && Boolean.parseBoolean(action.getParams().get("CaptureOnThrow"));
    }

    Capsule(Mascot ball, String saved) {
        this.ball = ball;
        contents = new ArrayList<>(SavedMascotData.unpack(saved));
    }

    synchronized List<Entry> contents() { return List.copyOf(contents); }

    synchronized String save() { return SavedMascotData.pack(contents); }

    private synchronized boolean store(Entry entry) {
        if (contents.stream().anyMatch(other -> other.id().equals(entry.id()))) return false;
        contents.add(entry);
        if (save().length() <= MAX_CONTENTS_LENGTH) return true;
        contents.remove(contents.size() - 1);
        return false;
    }

    String unavailable(Entry entry) {
        Main main = Main.getInstance();
        if (ball.isDisposed() || ball.getManager() == null) return "This capsule is no longer on the desktop.";
        if (main.capsuleReleaseSource(entry) == null) return "Activate this set or an ancestor in the Library to release it.";
        if (ball.getManager().persistenceSnapshot().stream().anyMatch(m -> m.savedInstanceId().equals(entry.id())))
            return "This mascot is already on the desktop.";
        return null;
    }

    void requestRelease(String id) {
        requests.compareAndSet(null, id);
    }

    private boolean catchable(Mascot mascot) {
        return mascot != ball && !mascot.isDisposed() && !mascot.isFainted() && !mascot.isDragging()
            && !mascot.isItemMascot() && mascot.getOwnerId() < 0 && !mascot.isSubstituteDoll();
    }

    /** Take the earliest swept-circle contact ahead of the first terrain impact. */
    public double catchAlong(double x, double y, double dx, double dy, int radius, double impact) {
        if (transfer != null || ball.getManager() == null || isFull()) return Double.POSITIVE_INFINITY;
        double earliest = Double.POSITIVE_INFINITY;
        Mascot candidate = null;
        for (Mascot mascot : ball.getManager().getMascotList()) {
            if (!catchable(mascot)) continue;
            Rectangle bounds = mascot.getInteractionBounds();
            if (bounds == null) continue;
            double hit = directHit(bounds, x, y, dx, dy, radius, impact);
            if (hit < earliest) {
                earliest = hit;
                candidate = mascot;
            }
        }
        if (candidate != null) transfer = new Transfer(candidate, null, null);
        return earliest;
    }

    private synchronized boolean isFull() {
        return contents.size() >= 32;
    }

    static double directHit(Rectangle bounds, double x, double y, double dx, double dy, int radius, double impact) {
        double hit = contact(bounds, x, y, dx, dy, radius);
        // A mascot flush with the wall can be touched on the same step as that wall.
        return hit <= Math.min(1, impact) ? hit : Double.POSITIVE_INFINITY;
    }

    static double contact(Rectangle bounds, double x, double y, double dx, double dy, int radius) {
        double left = bounds.getMinX(), right = bounds.getMaxX(), top = bounds.getMinY(), bottom = bounds.getMaxY();
        double hit = Math.min(boxHit(x, y, dx, dy, left - radius, right + radius, top, bottom),
            boxHit(x, y, dx, dy, left, right, top - radius, bottom + radius));
        hit = Math.min(hit, cornerHit(x - left, y - top, dx, dy, radius));
        hit = Math.min(hit, cornerHit(x - right, y - top, dx, dy, radius));
        hit = Math.min(hit, cornerHit(x - left, y - bottom, dx, dy, radius));
        return Math.min(hit, cornerHit(x - right, y - bottom, dx, dy, radius));
    }

    private static double boxHit(double x, double y, double dx, double dy, double left, double right,
                                 double top, double bottom) {
        if (dx == 0 && (x < left || x > right) || dy == 0 && (y < top || y > bottom))
            return Double.POSITIVE_INFINITY;
        double enterX = dx == 0 ? 0 : ((dx > 0 ? left : right) - x) / dx;
        double exitX = dx == 0 ? 1 : ((dx > 0 ? right : left) - x) / dx;
        double enterY = dy == 0 ? 0 : ((dy > 0 ? top : bottom) - y) / dy;
        double exitY = dy == 0 ? 1 : ((dy > 0 ? bottom : top) - y) / dy;
        double enter = Math.max(0, Math.max(enterX, enterY));
        return enter <= Math.min(1, Math.min(exitX, exitY)) ? enter : Double.POSITIVE_INFINITY;
    }

    private static double cornerHit(double x, double y, double dx, double dy, int radius) {
        double distance = x * x + y * y - radius * (double) radius;
        if (distance <= 0) return 0;
        double speed = dx * dx + dy * dy;
        double dot = x * dx + y * dy;
        double discriminant = dot * dot - speed * distance;
        if (speed == 0 || dot >= 0 || discriminant < 0) return Double.POSITIVE_INFINITY;
        return (-dot - Math.sqrt(discriminant)) / speed;
    }

    /** Tick-thread ownership of animation and release creation. True while the ball should hold still. */
    public boolean tick() {
        if (ball.isDisposed()) return false;
        Transfer pending = transfer;
        final Transfer current;
        if (pending == null) {
            String id = requests.getAndSet(null);
            if (id == null) return false;
            Entry entry = contents().stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
            if (entry == null || unavailable(entry) != null) return false;
            Point anchor = ball.getAnchor();
            Rectangle work = ball.getEnvironment().getWorkArea().toRectangle();
            int direction = anchor.x < work.getCenterX() ? 1 : -1;
            Point landing = visiblePoint(work, new Point(anchor.x + direction * 72, anchor.y - 28));
            current = new Transfer(null, entry, landing);
            transfer = current;
        } else {
            current = pending;
        }
        if (current.target != null && !catchable(current.target)) {
            interruptTransfer();
            return false;
        }

        Point from = ball.getAnchor();
        int radius = Math.max(1, ball.getBounds().height / 2);
        double centerY = from.y - radius;
        Rectangle target = current.target == null ? null : current.target.getInteractionBounds();
        double endX = current.landing != null ? current.landing.x : target == null
            ? current.target.getAnchor().x : target.getCenterX();
        double endY = current.landing != null ? current.landing.y : target == null
            ? current.target.getAnchor().y : target.getCenterY();
        boolean capture = current.target != null;
        double progress = Math.min(1, ++current.age / 8.0);
        double tip = capture ? 1 - progress * .85 : progress;
        int frame = current.age < 9 ? BeamEffect.CHARGE_TICKS : BeamEffect.END_TICKS + current.age - 9;
        current.beam.offer(new BeamEffect.Frame(from.x, centerY,
            from.x + (endX - from.x) * tip, centerY + (endY - centerY) * tip, .55, frame,
            capture ? CAPTURE_COLOR : RELEASE_COLOR));

        if (transfer != current || ball.isDisposed()) return false;
        Main main = Main.getInstance();
        if (current.age == 8 && !capture && main.transferCapsuleContents(() -> release(current, main))) saveSoon();
        if (current.age >= TRANSFER_TICKS) {
            if (capture && main.transferCapsuleContents(() -> capture(current))) saveSoon();
            interruptTransfer();
        }
        return true;
    }

    static Point visiblePoint(Rectangle screen, Point requested) {
        int marginX = Math.min(48, screen.width / 2);
        int marginY = Math.min(48, screen.height / 2);
        return new Point(Math.max(screen.x + marginX, Math.min(screen.x + screen.width - marginX, requested.x)),
            Math.max(screen.y + marginY, Math.min(screen.y + screen.height - marginY, requested.y)));
    }

    private boolean release(Transfer current, Main main) {
        if (transfer != current || ball.isDisposed() || unavailable(current.release) != null) return false;
        Mascot released = main.releaseFromCapsule(current.release, current.landing);
        if (released == null || released.isDisposed()) return false;
        synchronized (this) { contents.remove(current.release); }
        return true;
    }

    private boolean capture(Transfer current) {
        if (transfer != current || ball.isDisposed() || !catchable(current.target)
                || !store(current.target.capsuleSnapshot())) return false;
        current.target.dispose();
        return true;
    }

    public void interruptTransfer() {
        Transfer current = transfer;
        transfer = null;
        if (current != null) current.beam.close();
    }

    private static void saveSoon() {
        EventQueue.invokeLater(Main.getInstance()::updateConfigFile);
    }
}
