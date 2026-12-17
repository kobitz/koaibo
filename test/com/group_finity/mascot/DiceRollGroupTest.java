package com.group_finity.mascot;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.Random;

public final class DiceRollGroupTest {
    public static void main(String[] args) {
        var work = new Rectangle(0, 0, 800, 600);
        var origin = new Point(400, 300);
        var spread = DiceRollGroup.launchPositions(origin, work, 64, 10, List.of(), new Random(1));
        assert spread.size() == 10;
        assert spread.stream().anyMatch(p -> p.y < origin.y) && spread.stream().anyMatch(p -> p.y > origin.y);
        assert spread.stream().anyMatch(p -> p.x < origin.x) && spread.stream().anyMatch(p -> p.x > origin.x);
        assert !spread.equals(DiceRollGroup.launchPositions(origin, work, 64, 10, List.of(), new Random(2)));
        for (int i = 0; i < spread.size(); i++)
            for (int j = 0; j < i; j++) assert spread.get(i).distance(spread.get(j)) >= 64;

        var nearFloor = new Point(400, 594);
        var wall = new Rectangle(423, 0, 10, 600);
        var constrained = DiceRollGroup.launchPositions(nearFloor, work, 64, 10, List.of(wall), new Random(3));
        assert constrained.size() == 10;
        for (Point point : constrained) {
            assert point.x >= 32 && point.x + 32 <= wall.x;
            assert point.y >= 32 && point.y + 32 <= work.height;
        }
        System.out.println("DiceRollGroupTest OK");
    }
}
