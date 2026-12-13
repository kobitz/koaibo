package com.group_finity.mascot;

import java.awt.Point;

public class MoveMotionTest
{
    public static void main(String[] args)
    {
        assert MoveMotion.inRange(new Point(0, 0), new Point(30, 40), 50) && !MoveMotion.inRange(new Point(0, 0), new Point(30, 40), 49);
        assert MoveMotion.inRange(new Point(0, 0), new Point(900, 0), 0);
        assert MoveMotion.stepToward(10, 100, 6, 0, 500) == 16 && MoveMotion.stepToward(10, 12, 6, 0, 500) == 12;
        assert MoveMotion.stepToward(10, -100, 6, 8, 500) == 8;
        Point end = MoveMotion.leapEnd(new Point(0, 100), new Point(0, 50), new Point(100, 50), 24, false);
        assert end.x == 76 && end.y == 100 : end;
        assert MoveMotion.leapEnd(new Point(0, 100), new Point(0, 50), new Point(10, 50), 24, false).equals(new Point(0, 100));
        assert MoveMotion.leapEnd(new Point(0, 100), new Point(0, 50), new Point(100, 150), 0, true).y == 100;
        Point mid = MoveMotion.leapPoint(new Point(0, 100), new Point(100, 100), 0.5, 40);
        assert mid.x == 50 && mid.y == 60 : mid;
        assert MoveMotion.leapPoint(new Point(0, 100), new Point(100, 100), 1, 40).equals(new Point(100, 100));
        assert MoveMotion.stopX(new Point(0, 0), new Point(500, 0), 100) == 415;
        assert MoveMotion.stopX(new Point(900, 0), new Point(500, 0), 100) == 585;
        assert MoveMotion.stopX(new Point(0, 0), new Point(500, 300), 100) == 500;
        var work = new java.awt.Rectangle(-1000, -100, 1000, 800);
        Point left = new Point(-1000, 200), right = new Point(0, 200);
        assert MoveMotion.rangeLanding(left, new Point(-950, 150), new Point(-400, 150), 300, work)
            .equals(new Point(-660, 200)) : "jump inward from the left wall";
        assert MoveMotion.rangeLanding(right, new Point(-50, 150), new Point(-600, 150), 300, work)
            .equals(new Point(-340, 200)) : "jump inward from the right wall";
        Point edge = MoveMotion.rangeLanding(left, left, new Point(-50, -250), 300, work);
        assert edge != null && edge.y == work.y : "a reach jump stays below the top of the monitor";
        assert MoveMotion.rangeLanding(right, right, new Point(500, 200), 300, work) == null
            : "a target beyond the monitor stays out of range";
        System.out.println("MoveMotionTest fail=0");
    }
}
