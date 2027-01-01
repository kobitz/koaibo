package com.group_finity.mascot;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.group_finity.mascot.action.RollingDie;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.exception.BehaviorInstantiationException;
import com.group_finity.mascot.exception.CantBeAliveException;

/** One menu roll and its temporary copies. Each current resting face contributes once to the total. */
final class DiceRollGroup {
    static final int MAX_DICE = 10;
    private static final Logger LOG = Logger.getLogger(DiceRollGroup.class.getName());

    private final List<Mascot> members;
    private final int[] faces;
    private final DiceScore.Mode mode;
    private final int sides;
    private boolean active = true;
    private boolean reported;

    DiceRollGroup(List<Mascot> members, DiceScore.Mode mode, int sides) {
        this.mode = mode;
        this.sides = sides;
        this.members = List.copyOf(members);
        faces = new int[members.size()];
    }

    Mascot original() { return members.get(0); }

    static boolean canRoll(Mascot mascot) {
        return !mascot.isDisposed() && !mascot.isDragging() && mascot.getManager() != null
            && mascot.getBehavior() instanceof UserBehavior user && user.getAction() instanceof RollingDie;
    }

    static void start(Manager manager, Mascot source, int count, DiceScore.Mode mode) {
        if (count < 1 || count > MAX_DICE || source.getManager() != manager || !canRoll(source)) return;
        source.keepOnlyThisDie();
        if (!(source.getBehavior() instanceof UserBehavior previous) || !(previous.getAction() instanceof RollingDie die)) return;
        var config = Main.getInstance().getConfiguration(source.getImageSet());
        if (config == null) return;
        Point origin = new Point(source.getAnchor());
        Rectangle work = source.getEnvironment().getWorkArea().toRectangle();
        if (work.isEmpty()) return;
        var random = ThreadLocalRandom.current();
        var blockers = source.getEnvironment().getWindowContactAreas().stream()
            .filter(Area::isVisible)
            .map(Area::toRectangle)
            .toList();
        List<Point> positions = launchPositions(origin, work, die.diameter(), count, blockers, random);
        if (positions.size() != count) {
            source.showDiceRollNotice("Not enough room for " + count + " dice");
            return;
        }
        var members = new ArrayList<Mascot>(count);
        members.add(source);
        var behaviors = new ArrayList<UserBehavior>(count);
        boolean screenGravity = source.usesItemZGravity();
        try {
            for (int i = 0; i < count; i++) {
                if (!(config.buildBehavior(previous.getName()) instanceof UserBehavior user)
                    || !(user.getAction() instanceof RollingDie launch)) {
                    throw new BehaviorInstantiationException("Expected the same rolling action for this die");
                }
                Point position = positions.get(i);
                double angle = position.equals(origin) ? random.nextDouble(2 * Math.PI)
                    : Math.atan2(position.y - origin.y, position.x - origin.x) + random.nextDouble(-0.4, 0.4);
                double speed = random.nextDouble(7, 12);
                double vx = Math.cos(angle) * speed;
                double vy = Math.sin(angle) * speed;
                launch.prepareReroll(die, vx, screenGravity ? vy : vy * 0.6 - 7);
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
            if (count > 1) new DiceRollGroup(members, mode, die.sides()).publish(manager);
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
        for (Mascot member : members) member.attachDiceRoll(this);
        for (int i = 1; i < members.size(); i++) manager.add(members.get(i));
    }

    synchronized void record(Mascot member, int face) {
        int index = members.indexOf(member);
        if (!active || reported || index < 0) return;
        faces[index] = face;
        for (int value : faces)
            if (value == 0) return;
        reported = true;
        int bonus = DiceScore.bonus(Main.getInstance().getProperties(), original().getImageSet());
        original().showDiceRollResult(DiceScore.text(faces, mode, bonus, sides));
    }

    void keep(Mascot survivor) {
        synchronized (this) {
            if (!active) return;
            active = false;
            survivor.keepDiceIdentity(original());
            for (Mascot member : members) member.attachDiceRoll(null);
        }
        for (Mascot member : members) {
            if (member != survivor) member.dispose();
        }
    }

    static List<Point> launchPositions(Point origin, Rectangle work, double diameter, int count,
                                       List<Rectangle> blockers, RandomGenerator random) {
        int radius = (int) Math.ceil(diameter / 2);
        int spacing = Math.max(16, (int) Math.ceil(diameter + 8));
        Rectangle usable = new Rectangle(work);
        usable.grow(-radius, -radius);
        if (usable.isEmpty()) return List.of();
        Point center = new Point(clamp(origin.x, usable.x, usable.x + usable.width - 1),
            clamp(origin.y, usable.y, usable.y + usable.height - 1));
        List<LaunchBarrier> exclusion = new ArrayList<>();
        for (Rectangle blocker : blockers) {
            if (blocker.contains(origin)) {
                usable = usable.intersection(new Rectangle(blocker.x + radius, blocker.y + radius,
                    blocker.width - 2 * radius, blocker.height - 2 * radius));
            } else {
                Rectangle padded = new Rectangle(blocker);
                padded.grow(radius, radius);
                exclusion.add(new LaunchBarrier(blocker, padded));
            }
        }

        List<Point> points = new ArrayList<>(count);
        addLaunchPosition(center, center, usable, exclusion, spacing, points);
        // Sample concentric rings with an independent random phase and angle jitter for each candidate.
        for (int ring = 1; ring <= count && points.size() < count; ring++) {
            int samples = ring * 12;
            double phase = random.nextDouble(2 * Math.PI);
            for (int i = 0; i < samples && points.size() < count; i++) {
                double angle = phase + (i + random.nextDouble()) * 2 * Math.PI / samples;
                int x = center.x + (int) Math.round(Math.cos(angle) * spacing * ring);
                int y = center.y + (int) Math.round(Math.sin(angle) * spacing * ring);
                addLaunchPosition(new Point(x, y), center, usable, exclusion, spacing, points);
            }
        }
        return points;
    }

    private record LaunchBarrier(Rectangle bounds, Rectangle clearance) { }

    private static void addLaunchPosition(Point candidate, Point origin, Rectangle usable, List<LaunchBarrier> blockers,
                                          int spacing, List<Point> points) {
        if (!usable.contains(candidate)) return;
        for (LaunchBarrier blocker : blockers) {
            if (blocker.clearance().contains(candidate)) return;
            // A die already close to a wall may move away, but must not jump through it.
            Rectangle barrier = blocker.clearance().contains(origin) ? blocker.bounds() : blocker.clearance();
            if (barrier.intersectsLine(origin.x, origin.y, candidate.x, candidate.y)) return;
        }
        for (Point point : points)
            if (candidate.distanceSq(point) < (double) spacing * spacing - 1) return;
        points.add(candidate);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
