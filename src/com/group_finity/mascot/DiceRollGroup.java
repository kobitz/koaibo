package com.group_finity.mascot;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.group_finity.mascot.action.RollingDie;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;

/** One menu roll and its temporary copies. Each current resting face contributes once to the total. */
final class DiceRollGroup {
    static final int MAX_DICE = 10;
    private static final Logger LOG = Logger.getLogger(DiceRollGroup.class.getName());

    private final List<Mascot> members;
    private final int[] faces;
    private boolean active = true;
    private boolean reported;

    DiceRollGroup(List<Mascot> members) {
        this.members = List.copyOf(members);
        faces = new int[members.size()];
    }

    Mascot original() { return members.get(0); }

    static boolean canRoll(Mascot mascot) {
        return !mascot.isDisposed() && !mascot.isDragging() && mascot.getManager() != null
            && mascot.getBehavior() instanceof UserBehavior user && user.getAction() instanceof RollingDie;
    }

    static void start(Manager manager, Mascot source, int count) {
        if (count < 1 || count > MAX_DICE || source.getManager() != manager || !canRoll(source)) return;
        source.keepOnlyThisDie();
        if (!(source.getBehavior() instanceof UserBehavior previous) || !(previous.getAction() instanceof RollingDie die)) return;
        var config = Main.getInstance().getConfiguration(source.getImageSet());
        if (config == null) return;
        Point origin = new Point(source.getAnchor());
        Rectangle work = source.getEnvironment().getWorkArea().toRectangle();
        if (work.isEmpty()) return;
        List<Point> positions = launchPositions(origin, work, die.diameter(), count);
        var members = new ArrayList<Mascot>(count);
        members.add(source);
        var behaviors = new ArrayList<UserBehavior>(count);
        try {
            var random = ThreadLocalRandom.current();
            for (int i = 0; i < count; i++) {
                if (!(config.buildBehavior(previous.getName()) instanceof UserBehavior user)
                    || !(user.getAction() instanceof RollingDie launch)) {
                    throw new BehaviorInstantiationException("Expected the same rolling action for this die");
                }
                launch.prepareReroll(die, random.nextDouble(-3, 3), random.nextDouble(-12, -7));
                behaviors.add(user);
            }
            for (int i = 1; i < count; i++) {
                Mascot copy = source.copyForDiceRoll();
                members.add(copy);
                copy.setAnchor(positions.get(i));
                copy.setBehavior(behaviors.get(i));
            }
            if (source.getBehavior() != previous || source.isDisposed() || source.isDragging()) {
                disposeCopies(members);
                return;
            }
            source.setAnchor(positions.get(0));
            source.setBehavior(behaviors.get(0));
            if (source.isDisposed() || source.getBehavior() != behaviors.get(0)) {
                disposeCopies(members);
                return;
            }
            source.setPaused(false);
            source.setAnimating(true);
            CollisionRegistry.remove(source.getId());
            if (count > 1) new DiceRollGroup(members).publish(manager);
        } catch (BehaviorInstantiationException | CantBeAliveException | RuntimeException failure) {
            disposeCopies(members);
            if (!behaviors.isEmpty() && source.getBehavior() == behaviors.get(0) && !source.isDisposed()) {
                source.setAnchor(origin);
                try {
                    source.setBehavior(previous);
                } catch (CantBeAliveException restoreFailure) {
                    failure.addSuppressed(restoreFailure);
                }
            }
            LOG.log(Level.WARNING, "Could not start dice roll", failure);
        }
    }

    private static void disposeCopies(List<Mascot> members) {
        for (int i = 1; i < members.size(); i++) members.get(i).dispose();
    }

    private synchronized void publish(Manager manager) {
        for (Mascot member : members) {
            member.attachDiceRoll(this);
            CollisionRegistry.joinNonCollidingGroup(member.getId(), this);
        }
        for (int i = 1; i < members.size(); i++) manager.add(members.get(i));
    }

    synchronized void record(Mascot member, int face) {
        int index = members.indexOf(member);
        if (!active || reported || index < 0) return;
        faces[index] = face;
        int total = 0;
        for (int value : faces) {
            if (value == 0) return;
            total += value;
        }
        reported = true;
        resumeCollisions();
        original().say(Integer.toString(total));
    }

    void keep(Mascot survivor) {
        synchronized (this) {
            if (!active) return;
            active = false;
            resumeCollisions();
            survivor.keepDiceIdentity(original());
            for (Mascot member : members) member.attachDiceRoll(null);
        }
        for (Mascot member : members) {
            if (member != survivor) member.dispose();
        }
    }

    private void resumeCollisions() {
        for (Mascot member : members) CollisionRegistry.leaveNonCollidingGroup(member.getId(), this);
    }

    static List<Point> launchPositions(Point origin, Rectangle work, double diameter, int count) {
        int spacing = Math.max(16, (int) Math.ceil(diameter + 8));
        int marginX = Math.min(work.width / 2, (int) Math.ceil(diameter / 2));
        int marginY = Math.min(work.height / 2, (int) Math.ceil(diameter / 2));
        int left = work.x + marginX, right = work.x + work.width - marginX;
        int top = work.y + marginY, bottom = work.y + work.height - marginY;
        int columns = Math.min(count, (right - left) / spacing + 1);
        int rows = (count + columns - 1) / columns;
        int dx = columns > 1 ? Math.min(spacing, (right - left) / (columns - 1)) : 0;
        int dy = rows > 1 ? Math.min(spacing, (bottom - top) / (rows - 1)) : 0;
        int lastY = clamp(origin.y - (int) Math.round(diameter), top + (rows - 1) * dy, bottom);
        List<Point> points = new ArrayList<>(count);
        for (int row = 0; row < rows; row++) {
            int inRow = Math.min(columns, count - row * columns);
            int span = (inRow - 1) * dx;
            int firstX = clamp(origin.x - span / 2, left, right - span);
            for (int col = 0; col < inRow; col++) {
                points.add(new Point(firstX + col * dx, lastY - row * dy));
            }
        }
        points.sort(Comparator.comparingDouble(origin::distanceSq));
        return points;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
