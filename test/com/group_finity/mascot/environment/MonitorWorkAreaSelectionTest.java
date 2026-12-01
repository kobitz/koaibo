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
        System.out.println("MonitorWorkAreaSelectionTest: shared fullscreen transitions passed");
    }
}
