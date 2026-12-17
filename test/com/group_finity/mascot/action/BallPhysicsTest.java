package com.group_finity.mascot.action;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.CollisionRegistry;
import com.group_finity.mascot.environment.WindowSurface;

public final class BallPhysicsTest {
    private static void checkStackLaunch() {
        Rectangle desktop = new Rectangle(0, 0, 400, 240);
        var base = new ItemDragCollision.Item(new Rectangle(120, 180, 32, 32), null, false);
        var rider = new ItemDragCollision.Item(new Rectangle(120, 148, 32, 32), desktop, true);
        var column = List.of(base, rider);
        var down = ItemDragCollision.push(column, 0, 18);
        check(down.get(0).y == 18 && down.get(1).y == 0, "a descending support leaves the upper die behind");
        var up = ItemDragCollision.push(column, 0, -18);
        check(up.get(0).y == -18 && up.get(1).y == -18, "an ascending support pushes the upper die");
        var sideways = ItemDragCollision.push(column, 24, 0);
        check(sideways.get(0).x == 24 && sideways.get(1).x == 0, "a sharp lateral drag can slide out below the upper die");
        var roundedRider = new ItemDragCollision.Item(new Rectangle(120, 149, 32, 32), desktop, true);
        var rounded = ItemDragCollision.push(List.of(base, roundedRider), 24, 0);
        check(rounded.get(0).x == 24 && rounded.get(1).x == 0, "a shared raster row does not turn support into a side hit");

        for (int size : List.of(2, 3, 5)) {
            double[] incoming = new double[size];
            incoming[0] = -24;
            double[] outgoing = RollingDie.liftSpeeds(incoming);
            check(outgoing[0] < 0, "the bottom die keeps rising after the throw");
            for (int i = 1; i < size; i++) {
                check(outgoing[i] < outgoing[i - 1], "the dice separate upward in order");
            }
            check(Math.abs(java.util.Arrays.stream(outgoing).sum() + 24) < 1e-9,
                "the impulse shares the throw's vertical momentum");
            check(java.util.Arrays.stream(outgoing).map(speed -> speed * speed).sum() < 24 * 24,
                "the contact dissipates energy");
        }
    }

    private static void checkAngledContact() {
        var sprite = new BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 20; y++) {
            for (int x = y / 2; x < y / 2 + 8; x++) sprite.setRGB(x, y, 0xffffffff);
        }
        Rectangle opaque = CollisionRegistry.cachedOpaqueBounds(sprite);
        var outline = CollisionRegistry.cachedOutline(sprite, opaque);
        var desktop = new Rectangle(0, 0, 400, 200);
        var items = List.of(new ItemDragCollision.Item(new Rectangle(30, 100, 17, 20), null, false, outline),
            new ItemDragCollision.Item(new Rectangle(47, 100, 17, 20), desktop, true, outline),
            new ItemDragCollision.Item(new Rectangle(64, 100, 17, 20), desktop, true, outline));
        var touch = ItemDragCollision.push(items, 9, 0);
        check(touch.get(0).x == 9 && touch.get(1).x == 0, "angled sprites meet at the painted edges");
        var push = ItemDragCollision.push(items, 20, 0);
        check(push.get(0).x == 20 && push.get(1).x == 11 && push.get(2).x == 2,
            "outline contacts transfer motion through an angled chain");
        check(ItemDragCollision.clearance(items, push, 1).x == 0, "a touching angled die has no additional launch room");
    }

    private static void checkPushChain() {
        Rectangle floor = new Rectangle(0, 0, 300, 200);
        var held = new ItemDragCollision.Item(new Rectangle(10, 100, 40, 40), null, false);
        var middle = new ItemDragCollision.Item(new Rectangle(70, 100, 40, 40), floor, true);
        var front = new ItemDragCollision.Item(new Rectangle(106, 100, 40, 40), floor, true);
        var chain = java.util.List.of(held, middle, front);
        var motion = ItemDragCollision.push(chain, 43, 0);
        check(motion.get(0).x == 43 && motion.get(1).x == 23 && motion.get(2).x == 27,
            "a three-item push clears an existing overlap between the middle and front");
        int clearance = ItemDragCollision.clearance(chain, motion, 1).x;
        check(clearance == 0 && ItemDragCollision.pushVelocity(14, 23, clearance) == 0,
            "the middle item cannot be launched into the front item");
        check(ItemDragCollision.clearance(chain, motion, 2).x > 0, "the front item has room to roll away");

        var packed = ItemDragCollision.push(chain, 500, 0);
        check(held.bounds().x + held.bounds().width + packed.get(0).x == middle.bounds().x + packed.get(1).x
            && middle.bounds().x + middle.bounds().width + packed.get(1).x == front.bounds().x + packed.get(2).x
            && front.bounds().x + front.bounds().width + packed.get(2).x == 300,
            "a hard push packs all three against the wall without crossing or clipping");
    }

    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        final int floorY = 500;
        BallPhysics.Landing floor = (x, lo, hi) -> floorY >= lo && floorY <= hi ? floorY : BallPhysics.NO_FLOOR;

        var screenBall = new BallPhysics(15);
        screenBall.x = 100;
        screenBall.y = 130;
        screenBall.vx = 5;
        screenBall.setScreenGravity(true);
        check(!screenBall.grounded, "screen ball starts airborne");
        for (int i = 0; i < 600; i++) screenBall.step((x, low, high) -> BallPhysics.NO_FLOOR, 0, 1000, 0);
        check(screenBall.grounded && screenBall.y == 130 && screenBall.x > 100,
            "screen ball comes to rest on the plane without dropping toward the bottom edge");

        // Dropped ball bounces lower each time and finally rests on the floor.
        BallPhysics b = new BallPhysics(16);
        b.x = 400; b.y = 100;
        double firstApex = 0; boolean bounced = false;
        for (int i = 0; i < 400; i++) {
            double before = b.vy;
            b.step(floor, 0, 1000, 0);
            if (before > 0 && b.vy < 0 && !bounced) { bounced = true; firstApex = b.vy; }
            check(b.y <= floorY, "never below floor");
        }
        check(bounced && firstApex < 0, "bounces");
        check(b.grounded && b.vy == 0 && b.y == floorY, "comes to rest");

        // Rolling: speed decays, spin follows travel, and it stops.
        b = new BallPhysics(10);
        b.x = 100; b.y = floorY; b.vx = 12;
        double x0 = b.x;
        for (int i = 0; i < 2000; i++) b.step(floor, 0, 100000, 0);
        check(b.x > x0 + 50 && b.vx == 0, "rolls then stops");
        check(Math.abs(b.angle - (b.x - x0) / 10) < 0.01 * Math.abs(b.angle) + 1e-6 || b.angle > 1, "spins with travel");

        var capsuleBounds = new Rectangle(50, 70, 64, 64);
        var dieBounds = new Rectangle(160, 80, 40, 40);
        var heldItem = new ItemDragCollision.Item(capsuleBounds, null, false);
        var desktop = new Rectangle(0, 0, 400, 300);
        var drag = ItemDragCollision.push(java.util.List.of(heldItem,
            new ItemDragCollision.Item(dieBounds, desktop, true)), 160, 0);
        check(drag.get(0).x == 160 && drag.get(1).x == 114, "a held capsule pushes the other item through the rest of its travel");
        var nearWall = ItemDragCollision.push(java.util.List.of(heldItem,
            new ItemDragCollision.Item(dieBounds, new Rectangle(0, 0, 230, 300), true)), 160, 0);
        check(nearWall.get(0).x == 76 && nearWall.get(1).x == 30, "contact stops at the wall");
        double circular = ItemDragCollision.gestureTurn(12, 0, 0, 12);
        check(ItemDragCollision.gestureTurn(12, 0, 12, 0) == 0
            && ItemDragCollision.gestureTurn(2, 0, 0, 2) == 0
            && circular > 0 && ItemDragCollision.gestureTurn(12, 0, 0, -12) == -circular,
            "only a quick curved drag spins the item");
        check(ItemDragCollision.contactTorque(new Rectangle(0, 0, 40, 40),
            new Rectangle(40, 15, 40, 40), 20, 0) > 0, "a quick off-center hit adds spin");
        var capsule = new BallPhysics(32);
        capsule.rollDistance(circular);
        check(capsule.angle == circular / 32, "capsule rotation follows the drag gesture");
        check(ItemDragCollision.pushVelocity(0, -18, 20) < 0, "a pushed item carries momentum away from the drag");
        checkPushChain();
        checkAngledContact();
        checkStackLaunch();
        check(ItemDragCollision.releaseVelocity(9, 1) == 0
            && ItemDragCollision.releaseVelocity(-9, 1) == -9
            && ItemDragCollision.releaseVelocity(9, 0) == 9, "release clips only velocity into a blocking item");

        // Walls and ceiling reflect.
        b = new BallPhysics(10);
        b.x = 30; b.y = floorY; b.vx = -30;
        b.step(floor, 0, 1000, 0);
        check(b.x == 10 && b.vx > 0, "left wall bounce");
        b = new BallPhysics(10);
        b.x = 500; b.y = 100; b.vy = -80;
        b.step(floor, 0, 1000, 50);
        check(b.vy > 0 && b.y - 20 >= 50, "ceiling bounce");

        // A fast fall cannot tunnel through the floor.
        b = new BallPhysics(10);
        b.x = 300; b.y = 300; b.vy = 150;
        b.step(floor, 0, 1000, 0);
        check(b.y <= floorY, "no tunnelling");
        // Window box: side hit bounces back, underside hit bounces down, top is not blocked.
        var window = new WindowSurface();
        var bounds = new Rectangle(200, 300, 200, 100);
        window.update(bounds, List.of(), 0);
        List<Area> win = List.of(window);
        b = new BallPhysics(10);
        b.x = 170; b.y = 380; b.vx = 25; b.vy = -2;
        b.step(floor, 0, 1000, 0, win);
        check(b.vx < 0 && b.x + 10 <= 200, "window left side bounce");
        b = new BallPhysics(10);
        b.x = 300; b.y = 430; b.vy = -30;
        b.step(floor, 0, 1000, 0, win);
        check(b.vy > 0 && b.y - 20 >= 400, "window underside bounce");
        b = new BallPhysics(10);
        b.x = 430; b.y = 380; b.vx = -25; b.vy = -2;
        b.step(floor, 0, 1000, 0, win);
        check(b.vx > 0 && b.x - 10 >= 400, "window right side bounce");
        window.update(bounds, List.of(new Rectangle(185, 345, 80, 55)), 1);
        b = new BallPhysics(10);
        b.x = 170; b.y = 380; b.vx = 25; b.vy = -2;
        b.step(floor, 0, 1000, 0, win);
        check(b.vx > 0 && !Double.isFinite(b.firstImpact), "covered window side is not a wall");
        window.update(bounds, List.of(new Rectangle(265, 390, 70, 40)), 1);
        b = new BallPhysics(10);
        b.x = 300; b.y = 430; b.vy = -30;
        b.step(floor, 0, 1000, 0, win);
        check(b.vy < 0 && !Double.isFinite(b.firstImpact), "covered underside does not bounce");
        window.update(bounds, List.of(), 0);
        b = new BallPhysics(10);
        b.x = 120; b.y = 380; b.vx = 350; b.vy = -2;
        b.step(floor, 0, 1000, 0, win);
        check(b.vx < 0 && b.firstImpact > 0 && b.firstImpact < 1, "fast toss sweeps the exposed wall");

        b = new BallPhysics(10);
        b.x = 300; b.y = -100;
        b.step(floor, 0, 1000, 0);
        check(b.y < 0 && b.vy > 0 && !Double.isFinite(b.firstImpact), "new ball falls in from above the screen");
        b = new BallPhysics(10);
        b.x = 300; b.y = 500;
        b.idleRollSpeed = 2;
        b.idleRollDelay = 4;
        for (int i = 0; i < 4; i++) b.step(floor, 0, 1000, 0);
        check(b.x == 300, "the ball waits after it settles");
        b.step(floor, 0, 1000, 0);
        check(b.x > 300 && !b.captureThisStep, "an idle roll moves the ball without arming capture");
        b = new BallPhysics(10);
        b.x = 300; b.y = 65; b.vy = -70;
        b.armCapture(true);
        b.step(floor, 0, 1000, 0);
        check(b.captureThisStep && b.flightDY < 0 && Double.isFinite(b.firstImpact),
            "the upward part of a direct throw can capture up to the ceiling contact");
        b.step(floor, 0, 1000, 0);
        check(!b.captureThisStep, "ceiling bounce disarms capture before the next step");
        b = new BallPhysics(10);
        b.x = 300; b.y = 100;
        b.armCapture(true);
        b.step(floor, 0, 1000, 0);
        check(!b.captureThisStep, "letting go without throwing does not arm capture");
        System.out.println("BallPhysicsTest fail=0");
    }
}
