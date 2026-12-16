package com.group_finity.mascot.action;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.group_finity.mascot.environment.SpriteOutline;

/** Sweeps a held item's opaque bounds and transfers its motion through contacts. */
public final class ItemDragCollision {
    private ItemDragCollision() { }

    /** The arena limits passive items. The held item follows the cursor unless a contact runs out of room. */
    public record Item(Rectangle bounds, Rectangle arena, boolean hasFloor, SpriteOutline outline) {
        public Item(Rectangle bounds, Rectangle arena, boolean hasFloor) {
            this(bounds, arena, hasFloor, null);
        }
    }

    private record Contact(int index, int near, int far, int crossStart, int crossEnd, int room) { }

    static double releaseVelocity(double velocity, int blockedDirection) {
        return velocity * blockedDirection > 0 ? 0 : velocity;
    }

    static double pushVelocity(double velocity, int distance, int clearance) {
        double push = Math.min(10, Math.abs(distance) * 0.5);
        if (clearance == 0) return releaseVelocity(velocity, Integer.signum(distance));
        if (distance > 0) return Math.min(clearance, Math.max(velocity, push));
        if (distance < 0) return Math.max(-clearance, Math.min(velocity, -push));
        return velocity;
    }

    /** Room remaining along a pushed body's motion, after the whole chain has moved. */
    static Point clearance(List<Item> items, List<Point> motion, int index) {
        Point move = motion.get(index);
        Item item = items.get(index);
        Rectangle bounds = new Rectangle(item.bounds());
        bounds.translate(move.x, move.y);
        int x = move.x == 0 ? 0 : room(item, bounds.x, bounds.x + bounds.width, true,
            Integer.signum(move.x), Integer.MAX_VALUE);
        int y = move.y == 0 ? 0 : room(item, bounds.y, bounds.y + bounds.height, false,
            Integer.signum(move.y), Integer.MAX_VALUE);
        for (int i = 0; i < items.size(); i++) {
            if (i == index) continue;
            Item other = items.get(i);
            Point shift = motion.get(i);
            double ax = other.bounds().getCenterX() + shift.x - bounds.getCenterX();
            double ay = other.bounds().getCenterY() + shift.y - bounds.getCenterY();
            if ((move.x > 0 && ax >= 0 || move.x < 0 && ax <= 0)
                && !shallowSeat(bounds, other.bounds(), shift.x, shift.y))
                x = Math.min(x, Math.max(0, gap(item, move, other, shift, true, Integer.signum(move.x))));
            if (move.y > 0 && ay >= 0 || move.y < 0 && ay <= 0)
                y = Math.min(y, Math.max(0, gap(item, move, other, shift, false, Integer.signum(move.y))));
        }
        return new Point(x, y);
    }

    static int overlapArea(Rectangle first, Rectangle second) {
        Rectangle overlap = first.intersection(second);
        return overlap.isEmpty() ? 0 : overlap.width * overlap.height;
    }

    static double gestureTurn(int beforeX, int beforeY, int dx, int dy) {
        double before = Math.hypot(beforeX, beforeY), now = Math.hypot(dx, dy);
        if (before < 7 || now < 7) return 0;
        double sideways = ((double) beforeX * dy - (double) beforeY * dx) / before;
        if (Math.abs(sideways) < now * 0.18) return 0;
        return Math.max(-12, Math.min(12, sideways));
    }

    static double contactTorque(Rectangle held, Rectangle other, int dx, int dy) {
        return contactTorque(held, null, other, null, dx, dy);
    }

    static double contactTorque(Rectangle held, SpriteOutline own, Rectangle other, SpriteOutline outline, int dx, int dy) {
        double torque = 0;
        if (Math.abs(dx) >= 7 && held.y < other.y + other.height && other.y < held.y + held.height) {
            int separation = dx > 0 ? SpriteOutline.gap(held, own, other, outline, true)
                : SpriteOutline.gap(other, outline, held, own, true);
            if (Math.abs(separation) <= 2)
                torque += Math.copySign(Math.min(14, Math.abs(dx)), dx)
                    * (other.getCenterY() - held.getCenterY()) / held.height;
        }
        if (Math.abs(dy) >= 7 && held.x < other.x + other.width && other.x < held.x + held.width) {
            int separation = dy > 0 ? other.y - held.y - held.height : held.y - other.y - other.height;
            if (Math.abs(separation) <= 2)
                torque -= Math.copySign(Math.min(14, Math.abs(dy)), dy)
                    * (other.getCenterX() - held.getCenterX()) / held.width;
        }
        return torque;
    }

    /** Entry zero is held. Returns each item's displacement, in input order. */
    public static List<Point> push(List<Item> items, int dx, int dy) {
        var motion = new ArrayList<Point>(items.size());
        for (int i = 0; i < items.size(); i++) motion.add(new Point());
        sweep(items, motion, dx, true);
        sweep(items, motion, dy, false);
        return motion;
    }

    private static void sweep(List<Item> items, List<Point> motion, int requested, boolean horizontal) {
        if (requested == 0) return;
        int direction = Integer.signum(requested);
        int distance = Math.abs(requested);
        // Clearing existing penetration can move a receiver farther than the cursor moved.
        int budget = distance;
        for (Item item : items) budget += horizontal ? item.bounds().width : item.bounds().height;
        var contacts = new ArrayList<Contact>(items.size());
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            Rectangle b = item.bounds();
            int start = horizontal ? b.x : b.y;
            int end = start + (horizontal ? b.width : b.height);
            int cross = horizontal ? b.y : b.x + motion.get(i).x;
            int crossEnd = cross + (horizontal ? b.height : b.width);
            int near = direction > 0 ? start : -end;
            int far = direction > 0 ? end : -start;
            contacts.add(new Contact(i, near, far, cross, crossEnd,
                room(item, start, end, horizontal, direction, i == 0 ? distance : budget)));
        }
        contacts.sort(Comparator.comparingInt(c -> c.near() + c.far()));
        int held = 0;
        while (contacts.get(held).index() != 0) held++;

        // First find how far the chain can move, then pass the actual displacement forward.
        int[] room = new int[contacts.size()];
        for (int i = contacts.size() - 1; i >= held; i--) {
            Contact current = contacts.get(i);
            room[i] = current.room();
            for (int j = i + 1; j < contacts.size() && room[i] > 0; j++) {
                Contact next = contacts.get(j);
                if (!overlapsAcrossAxis(current, next)) continue;
                int gap = sweptGap(items, motion, current, next, horizontal, direction);
                if (gap < room[i]) room[i] = Math.min(room[i], Math.max(0, gap + room[j]));
            }
        }
        int[] travel = new int[contacts.size()];
        travel[held] = room[held];
        for (int i = held; i < contacts.size(); i++) {
            if (travel[i] == 0) continue;
            Contact current = contacts.get(i);
            Point move = motion.get(current.index());
            if (horizontal) move.x = direction * travel[i];
            else move.y = direction * travel[i];
            for (int j = i + 1; j < contacts.size(); j++) {
                Contact next = contacts.get(j);
                if (!overlapsAcrossAxis(current, next)) continue;
                int gap = sweptGap(items, motion, current, next, horizontal, direction);
                travel[j] = Math.max(travel[j], travel[i] - gap);
            }
        }
    }

    private static boolean overlapsAcrossAxis(Contact first, Contact second) {
        return first.crossStart() < second.crossEnd() && second.crossStart() < first.crossEnd();
    }

    private static int sweptGap(List<Item> items, List<Point> motion, Contact first, Contact second,
        boolean horizontal, int direction) {
        Item a = items.get(first.index()), b = items.get(second.index());
        // Rounded sprite edges can share a row at a supporting face. That contact supports
        // vertical weight and should not be resolved as deep horizontal penetration.
        if (horizontal && shallowSeat(a.bounds(), b.bounds(), 0, 0)) return Integer.MAX_VALUE;
        if (a.outline() == null || b.outline() == null) return second.near() - first.far();
        if (horizontal) {
            return direction > 0 ? SpriteOutline.gap(a.bounds(), a.outline(), b.bounds(), b.outline(), true)
                : SpriteOutline.gap(b.bounds(), b.outline(), a.bounds(), a.outline(), true);
        }
        int ax = motion.get(first.index()).x, bx = motion.get(second.index()).x;
        return direction > 0 ? SpriteOutline.gap(a.bounds(), a.outline(), ax, 0, b.bounds(), b.outline(), bx, 0, false)
            : SpriteOutline.gap(b.bounds(), b.outline(), bx, 0, a.bounds(), a.outline(), ax, 0, false);
    }

    private static boolean shallowSeat(Rectangle a, Rectangle b, int dx, int dy) {
        int cross = Math.min(a.y + a.height, b.y + dy + b.height) - Math.max(a.y, b.y + dy);
        if (cross < 1 || cross > 3) return false;
        int sharedWidth = Math.min(a.x + a.width, b.x + dx + b.width) - Math.max(a.x, b.x + dx);
        return sharedWidth > cross && Math.abs(a.getCenterY() - b.getCenterY() - dy) >= Math.min(a.height, b.height) * 0.5;
    }

    private static int gap(Item a, Point shiftA, Item b, Point shiftB, boolean horizontal, int direction) {
        if (direction < 0) return gap(b, shiftB, a, shiftA, horizontal, 1);
        return SpriteOutline.gap(a.bounds(), a.outline(), shiftA.x, shiftA.y,
            b.bounds(), b.outline(), shiftB.x, shiftB.y, horizontal);
    }

    private static int room(Item item, int start, int end, boolean horizontal, int direction, int limit) {
        Rectangle arena = item.arena();
        if (arena == null || !horizontal && direction > 0 && !item.hasFloor()) return limit;
        int wall = horizontal ? arena.x : arena.y;
        int farWall = wall + (horizontal ? arena.width : arena.height);
        return Math.max(0, Math.min(limit, direction > 0 ? farWall - end : start - wall));
    }
}
