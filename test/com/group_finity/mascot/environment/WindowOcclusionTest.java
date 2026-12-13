package com.group_finity.mascot.environment;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Arrays;
import java.util.List;

public final class WindowOcclusionTest
{
    public static void main(String[] args)
    {
        Rectangle foreground = new Rectangle(60, 95, 80, 40);
        Rectangle background = new Rectangle(100, 40, 180, 180);
        WindowSurface front = new WindowSurface(), back = new WindowSurface();
        var covers = List.of(foreground, background);
        front.update(foreground, covers, 0);
        back.update(background, covers, 1);
        List<Area> areas = List.of(front, back);

        assert WindowSurface.findContact(areas, new Point(100, 75), true) == back : "upper exposed wall";
        assert WindowSurface.findContact(areas, new Point(100, 120), true) == null : "covered middle wall";
        assert WindowSurface.findContact(areas, new Point(100, 165), true) == back : "lower exposed wall";
        assert WindowSurface.findContact(areas, new Point(60, 120), true) == front : "foreground wall";
        assert back.getLeftBorder().isOn(new Point(100, 135)) : "wall resumes immediately past cover";
        assert !back.getLeftBorder().isOn(new Point(100, 134));
        assert back.getLeftBorder().lostContact(100, 75, new Point(100, 165)).equals(new Point(100, 95));
        assert back.getLeftBorder().lostContact(100, 165, new Point(100, 75)).equals(new Point(100, 134));
        assert back.getLeftBorder().lostContact(100, 165, new Point(100, 180)) == null;
        assert back.getLeftBorder().lostContact(100, 75, new Point(99, 160)) == null;

        // Video sits in front of its browser. The browser's own rectangle cannot hide it.
        Rectangle browser = new Rectangle(0, 0, 400, 300);
        Rectangle videoWall = new Rectangle(100, 100, 8, 150);
        WindowSurface playerSide = new WindowSurface();
        playerSide.update(videoWall, Arrays.asList(foreground, null, browser), 1);
        assert !playerSide.getLeftBorder().isOn(new Point(100, 120));
        assert playerSide.getLeftBorder().isOn(new Point(100, 180));
        assert playerSide.getRightBorder().isOn(new Point(108, 180)) : "wall is reachable from inside the video";

        Rectangle videoLedge = new Rectangle(100, 247, 210, 8);
        Rectangle bottomCover = new Rectangle(180, 235, 50, 45);
        WindowSurface playerBottom = new WindowSurface();
        playerBottom.update(videoLedge, List.of(bottomCover, browser), 1);
        assert !playerBottom.getTopBorder().isOn(new Point(200, 247));
        assert playerBottom.getTopBorder().isOn(new Point(240, 247)) : "mascots can walk inside on the bottom strip";
        assert !playerBottom.getBottomBorder().isOn(new Point(200, 255));
        assert playerBottom.getBottomBorder().isOn(new Point(240, 255));
        assert playerBottom.getTopBorder().lostContact(150, 247, new Point(260, 247)).equals(new Point(180, 247));
        assert playerBottom.getTopBorder().lostContact(260, 247, new Point(150, 247)).equals(new Point(229, 247));

        WindowSurface mirrored = new WindowSurface();
        Rectangle mirrorCover = new Rectangle(260, 95, 70, 40);
        mirrored.update(background, List.of(mirrorCover), 1);
        assert WindowSurface.findContact(List.of(mirrored), new Point(280, 165), false) == mirrored;
        assert WindowSurface.findContact(List.of(mirrored), new Point(280, 120), false) == null;

        // The same Border object survives motion and receives the geometry delta.
        Wall left = back.getLeftBorder();
        back.update(new Rectangle(104, 42, 180, 180), covers, 1);
        assert back.getLeftBorder() == left;
        assert left.move(new Point(100, 165)).equals(new Point(104, 167));
        assert left.isOn(new Point(104, 167));
    }
}
