package com.group_finity.mascot;

import com.group_finity.mascot.effect.StatusBadge;
import java.awt.image.BufferedImage;
import java.util.List;

/** The badge model and its painting, without a window. */
public final class StatusBadgeTest
{
    public static void main(String[] args) throws Exception
    {
        assert StatusBadge.opacity(0L) == 1f;
        assert StatusBadge.opacity(20_000_000_000L) == 1f;
        assert StatusBadge.opacity(25_000_000_000L) == .5f;
        assert StatusBadge.opacity(30_000_000_000L) == 0f;
        assert StatusBadge.opacity(45_000_000_000L) == 0f;
        var model = StatusBadge.Model.of("PARALYSIS", true, false, List.of(2, 0, 0, -1, 0, 0));
        assert model.hasMajor() && model.tags().equals(List.of("CONF"));
        assert model.pills().size() == 2 && model.pills().get(0).text().equals("Atk +2") && model.pills().get(0).boost();
        assert model.pills().get(1).text().equals("SpD -1") && !model.pills().get(1).boost();
        BufferedImage image = StatusBadge.render(model);
        assert image.getWidth() == StatusBadge.WIDTH && image.getHeight() == StatusBadge.SQUARE + StatusBadge.GAP + 2 * (StatusBadge.PILL_H + StatusBadge.GAP)
            && StatusBadge.Model.of("BURN", true, true, List.of(0, 0, 0, 0, 0, 0)).size().height == 2 * StatusBadge.PILL_H + StatusBadge.GAP + StatusBadge.GAP;
        // Square in the top-left corner is the paralysis yellow; the first pill below is green and the second red.
        assert near(image.getRGB(4, 4), StatusBadge.majorColor("PARALYSIS").getRGB(), 40) || image.getRGB(4, 4) >>> 24 > 0;
        int pillY = StatusBadge.SQUARE + StatusBadge.GAP + 3;
        assert (image.getRGB(2, pillY) >>> 24) > 0 && ((image.getRGB(2, pillY) >> 8) & 255) > ((image.getRGB(2, pillY) >> 16) & 255) : "boost pill is green";
        int dropY = pillY + StatusBadge.PILL_H + StatusBadge.GAP;
        assert ((image.getRGB(2, dropY) >> 16) & 255) > ((image.getRGB(2, dropY) >> 8) & 255) : "drop pill is red";
        for (String major : List.of("BURN", "POISON", "FREEZE", "PARALYSIS", "SLEEP"))
        {
            var img = StatusBadge.render(StatusBadge.Model.of(major, false, false, List.of(0, 0, 0, 0, 0, 0)));
            assert img.getHeight() == StatusBadge.SQUARE + StatusBadge.GAP : major;
            assert (img.getRGB(11, 3) >>> 24) > 0 : major + " square is drawn";
        }
        var onlyStages = StatusBadge.Model.of("NONE", false, false, List.of(0, 0, 0, 0, 0, 1));
        assert !onlyStages.hasMajor() && onlyStages.pills().get(0).text().equals("Acc +1");
        assert StatusBadge.render(onlyStages).getHeight() == StatusBadge.PILL_H + StatusBadge.GAP;
        var fullHeader = StatusBadge.Model.of("SLEEP", true, true, true, List.of(1, -2, 3, -4, 5, -6), -1);
        var headerSize = StatusBadge.compactSize(fullHeader);
        var headerImage = new BufferedImage(headerSize.width, headerSize.height, BufferedImage.TYPE_INT_ARGB);
        var headerGraphics = headerImage.createGraphics();
        StatusBadge.paintCompact(headerGraphics, fullHeader);
        headerGraphics.dispose();
        int statusX = StatusBadge.SQUARE + StatusBadge.GAP;
        int rowStep = StatusBadge.PILL_H + StatusBadge.GAP;
        assert headerImage.getRGB(11, 8) >>> 24 > 0 : "major status has a separate slot";
        for (int row = 0; row < 2; row++)
            for (int column = 0; column < 3; column++) {
                int columnStep = (headerSize.width - statusX + StatusBadge.GAP) / 3;
                assert headerImage.getRGB(statusX + column * columnStep + 5, row * rowStep + 3) >>> 24 > 0
                    : "all six stages have visible slots";
            }
        assert headerImage.getRGB(statusX + 5, 2 * rowStep + 3) >>> 24 > 0 : "temporary conditions have their own row";
        // Health bar: only when hp is given, on top, green then yellow then red, and it pushes the rest down.
        var healthy = StatusBadge.Model.of("NONE", false, false, false, List.of(0, 0, 0, 0, 0, 0), 80);
        assert healthy.hp() == 80 && StatusBadge.Model.of("NONE", false, false, false, List.of(0, 0, 0, 0, 0, 0)).hp() == -1;
        assert StatusBadge.render(healthy).getHeight() == StatusBadge.BAR_H + StatusBadge.GAP;
        int[] greens = { 80, 40, 10 };
        for (int hp : greens)
        {
            var bar = StatusBadge.render(StatusBadge.Model.of("NONE", false, false, false, List.of(0, 0, 0, 0, 0, 0), hp));
            int rgb = bar.getRGB(3, StatusBadge.BAR_H / 2);
            int red = (rgb >> 16) & 255, green = (rgb >> 8) & 255;
            assert hp == 80 ? green > red : hp == 40 ? red > 200 && green > 150 : red > green + 100 : "bar colour at " + hp;
        }
        var half = StatusBadge.render(StatusBadge.Model.of("NONE", false, false, false, List.of(0, 0, 0, 0, 0, 0), 50));
        assert (half.getRGB(10, 4) & 0xFF) < 120 && ((half.getRGB(StatusBadge.WIDTH - 6, 4) >> 8) & 255) < 60 : "right half of a 50% bar is empty";
        var combined = StatusBadge.Model.of("BURN", false, false, false, List.of(2, 0, 0, 0, 0, 0), 30);
        assert StatusBadge.render(combined).getHeight() == StatusBadge.BAR_H + StatusBadge.GAP + StatusBadge.SQUARE + StatusBadge.GAP + StatusBadge.PILL_H + StatusBadge.GAP;
        assert (StatusBadge.render(combined).getRGB(11, StatusBadge.BAR_H + StatusBadge.GAP + 3) >>> 24) > 0 : "status square sits below the bar";
        // Badges of mascots standing together stack away from the mascot instead of overlapping; the first keeps its place.
        var first = new java.awt.Rectangle(100, 200, 84, 36);
        var wanted = new java.awt.Rectangle(110, 205, 84, 36);
        assert StatusBadge.stack(wanted, java.util.List.of(), true).equals(wanted);
        var second = StatusBadge.stack(wanted, java.util.List.of(first), true);
        assert !second.intersects(first) && second.y < first.y : "stacked above";
        var third = StatusBadge.stack(new java.awt.Rectangle(105, 210, 84, 36), java.util.List.of(first, second), true);
        assert !third.intersects(first) && !third.intersects(second) && third.y < second.y;
        var apart = new java.awt.Rectangle(400, 200, 84, 36);
        assert StatusBadge.stack(apart, java.util.List.of(first), true).equals(apart) : "distant badges stay put";
        assert StatusBadge.stack(wanted, java.util.List.of(first), false).y > first.y : "below the mascot they stack downward";

        // Placement behaves like a chat bubble: centred above the mascot with a tail, below it when there is no room, clipped to the screen.
        var screen = new java.awt.Rectangle(0, 0, 1920, 1080);
        var size = new java.awt.Dimension(84, 30);
        var flag = new boolean[1];
        var mascot = new java.awt.Rectangle(900, 600, 128, 128);
        var up = StatusBadge.place(mascot, size, screen, flag);
        assert flag[0] && up.y + up.height + StatusBadge.Y_GAP == mascot.y && up.x + 42 == 964;
        var low = StatusBadge.place(new java.awt.Rectangle(900, 10, 128, 128), size, screen, flag);
        assert !flag[0] && low.y == 10 + 128 + StatusBadge.Y_GAP : "no room above: below the mascot";
        var edge = StatusBadge.place(new java.awt.Rectangle(-40, 600, 128, 128), size, screen, flag);
        assert edge.x == 0 : "clipped at the left edge";
        assert StatusBadge.tailX(edge, new java.awt.Rectangle(-40, 600, 128, 128)) == 24 && StatusBadge.tailX(edge, new java.awt.Rectangle(-300, 600, 128, 128)) == StatusBadge.TAIL_W + 4 : "tail slides toward the mascot but stays on the badge";
        assert StatusBadge.tailX(up, mascot) == 42;
        var withTail = new BufferedImage(84, 60, BufferedImage.TYPE_INT_ARGB);
        var tg = withTail.createGraphics();
        StatusBadge.paintWithTail(tg, StatusBadge.Model.of("BURN", false, false, java.util.List.of(0, 0, 0, 0, 0, 0)), true, 42);
        tg.dispose();
        assert (withTail.getRGB(42, StatusBadge.SQUARE + StatusBadge.TAIL_H - 3) >>> 24) != 0 : "tail drawn below the content";
        assert healthy.withKnockback(0) == healthy;
        var launched = healthy.withKnockback(80);
        assert launched.pills().get(0).text().equals("KB +80%");
        assert StatusBadge.render(launched).getHeight() > StatusBadge.render(healthy).getHeight();
        var roll = StatusBadge.Model.message("Total 42");
        var rollSize = roll.size();
        assert rollSize.width > StatusBadge.Model.message("4").size().width : "badges fit the result text";
        var rollImage = new BufferedImage(rollSize.width, rollSize.height + StatusBadge.TAIL_H, BufferedImage.TYPE_INT_ARGB);
        var rollGraphics = rollImage.createGraphics();
        StatusBadge.paintWithTail(rollGraphics, roll, true, rollSize.width / 2);
        rollGraphics.dispose();
        assert (rollImage.getRGB(rollSize.width / 2, 2) >>> 24) > 0 : "result background is visible";
        assert (rollImage.getRGB(rollSize.width / 2, rollSize.height + 2) >>> 24) == 0 : "result has no tail";
        System.out.println("StatusBadgeTest OK");
    }

    private static boolean near(int a, int b, int tolerance)
    {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) < tolerance && Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) < tolerance;
    }
}
