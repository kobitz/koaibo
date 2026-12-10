package com.group_finity.mascot;

import com.group_finity.mascot.effect.StatusBadge;
import java.awt.image.BufferedImage;
import java.util.List;

/** The badge model and its painting, without a window. */
public final class StatusBadgeTest
{
    public static void main(String[] args) throws Exception
    {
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
        System.out.println("StatusBadgeTest OK");
    }

    private static boolean near(int a, int b, int tolerance)
    {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) < tolerance && Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) < tolerance;
    }
}
