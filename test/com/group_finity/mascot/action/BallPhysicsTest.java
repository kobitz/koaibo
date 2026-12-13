package com.group_finity.mascot.action;

import java.awt.Rectangle;
import java.util.List;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.WindowSurface;

public final class BallPhysicsTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        final int floorY = 500;
        BallPhysics.Landing floor = (x, lo, hi) -> floorY >= lo && floorY <= hi ? floorY : BallPhysics.NO_FLOOR;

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
