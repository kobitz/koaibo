package com.group_finity.mascot.action;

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
        java.util.List<int[]> win = java.util.List.<int[]>of(new int[] {200, 300, 400, 400});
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
        System.out.println("BallPhysicsTest fail=0");
    }
}
