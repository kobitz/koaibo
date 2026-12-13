package com.group_finity.mascot.environment;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Set;

/** Per-mascot monitor selection from the same shared fullscreen snapshot. */
public final class MonitorWorkAreaSelectionTest {
    private static void check(boolean pass,String description) {
        if(!pass) throw new AssertionError(description);
    }

    public static void main(String[] args) {
        Rectangle left=new Rectangle(0,0,1920,1080);
        Rectangle right=new Rectangle(1920,0,1920,1080);
        Rectangle leftWork=new Rectangle(0,0,1920,1040);
        Rectangle rightWork=new Rectangle(1920,0,1920,1040);
        MonitorWorkAreaSelection.Monitor[] snapshot={
            new MonitorWorkAreaSelection.Monitor(left,leftWork),
            new MonitorWorkAreaSelection.Monitor(right,rightWork)
        };
        Point leftMascot=new Point(300,1030),rightMascot=new Point(2300,1030);
        check(MonitorWorkAreaSelection.select(snapshot,Set.of(),leftMascot)==leftWork,
            "normal left monitor respects taskbar");
        check(MonitorWorkAreaSelection.select(snapshot,Set.of(left),leftMascot)==left,
            "fullscreen left monitor reaches screen bottom");
        check(MonitorWorkAreaSelection.select(snapshot,Set.of(left),rightMascot)==rightWork,
            "other monitor still respects taskbar");
        check(MonitorWorkAreaSelection.select(snapshot,Set.of(left,right),rightMascot)==right,
            "independent fullscreen on right monitor");
        check(MonitorWorkAreaSelection.select(snapshot,Set.of(),leftMascot)==leftWork,
            "leaving fullscreen restores taskbar boundary");
        check(MonitorWorkAreaSelection.select(snapshot,Set.of(),new Point(-50,200))==leftWork,
            "outside monitor chooses nearest monitor");
        Area screen = new Area();
        screen.set(new Rectangle(-1920, -100, 1920, 1080));
        Point leftWall = new Point(-1920, 200), rightWall = new Point(0, 200);
        Rectangle flippedLeftPose = new Rectangle(-2072, 72, 152, 144);
        Rectangle flippedRightPose = new Rectangle(0, 72, 152, 144);
        check(screen.horizontalExit(flippedLeftPose, leftWall) == 0, "a turned pose is still attached to the left edge");
        check(screen.horizontalExit(flippedRightPose, rightWall) == 0, "a turned pose is still attached to the right edge");
        check(screen.horizontalExit(flippedLeftPose, new Point(-1921, 200)) == -1, "crossing the left edge is an exit");
        check(screen.horizontalExit(flippedRightPose, new Point(1, 200)) == 1, "crossing the right edge is an exit");
        check(screen.horizontalExit(flippedLeftPose, new Point(-1920, -105)) == -1, "an anchor above the wall is not attached");
        check(!MascotEnvironment.crossesOuterEdge(0, 0, 0, 1, 4), "holding on to a wall does not wrap");
        check(!MascotEnvironment.crossesOuterEdge(-2, 0, -3, 1, 4), "jumping away from the right wall does not wrap");
        check(!MascotEnvironment.crossesOuterEdge(-1918, -1920, 3, -1, 4), "jumping away from the left wall does not wrap");
        check(MascotEnvironment.crossesOuterEdge(-1918, -1920, -3, -1, 4), "outward approach still wraps");
        check(MascotEnvironment.crossesOuterEdge(1, 0, 0, 1, 4), "an anchor over the edge still wraps");
        System.out.println("MonitorWorkAreaSelectionTest: shared fullscreen transitions passed");
    }
}
