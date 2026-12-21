package com.group_finity.mascot;

import java.awt.Color;
import java.awt.Rectangle;

import com.group_finity.mascot.effect.BeamEffect;

public final class ForcedInteractionsTest
{
    public static void main(String[] args)
    {
        Rectangle actor = new Rectangle(0, 0, 30, 30);
        assert ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(30, 20, 10, 10), 0) == 0;
        assert ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(33, 34, 10, 10), 5) == 25;
        assert Double.isInfinite(ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(33, 34, 10, 10), 4));
        assert Double.isInfinite(ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(30, 20, 10, 10), -1));
        assert ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(29, 20, 10, 10), -1) == 0;
        assert Double.isInfinite(ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(29, 20, 10, 10), -2));
        assert Double.isInfinite(ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(25, 29, 10, 10), -2));
        assert ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(27, 27, 10, 10), -2.5) == 0;
        assert ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(10, 10, 2, 4), -2) == 0;
        assert Double.isInfinite(ForcedInteractions.distanceWithinRangeSquared(actor, new Rectangle(10, 10, 2, 4), -3));
        assert ForcedInteractions.Effect.parse(" dismiss ") == ForcedInteractions.Effect.Dismiss;
        assert ForcedInteractions.Effect.parse("unknown") == null;
        assert ForcedInteractions.clampDamage(5) == 5;
        assert ForcedInteractions.clampDamage(0) == 1;
        assert ForcedInteractions.clampDamage(-7) == 1;
        assert ForcedInteractions.clampDamage(Integer.MAX_VALUE) == 100_000;

        var slash = ForcedInteractions.HitBox.parse("8,-100,112,92");
        assert slash.bounds(200, 300, 1, true).equals(new Rectangle(208, 200, 112, 92));
        assert slash.bounds(200, 300, 1, false).equals(new Rectangle(80, 200, 112, 92));
        assert slash.bounds(200, 300, .5, true).equals(new Rectangle(204, 250, 56, 46));
        assert !slash.bounds(200, 300, 1, true).intersects(new Rectangle(90, 220, 30, 70));
        assert ForcedInteractions.HitBox.parse("8,-100,0,92").bounds(200, 300, 1, true).isEmpty();
        assert ForcedInteractions.HitBox.parse("broken").bounds(200, 300, 1, true).isEmpty();
        assert ForcedInteractions.HitBox.parse("") == null;

        // AvoidForcedZones: stop short of a zone ahead, ignore zones behind, above, or already around the mover.
        var body = new Rectangle(100, 200, 40, 60);
        var fireZone = java.util.List.of(new Rectangle(300, 220, 50, 50));
        assert ForcedInteractions.clampToZones(120, 500, body, fireZone, 8) == 120 + (300 - 8 - 140);
        assert ForcedInteractions.clampToZones(120, 250, body, fireZone, 8) == 250;
        assert ForcedInteractions.clampToZones(120, 20, body, fireZone, 8) == 20;
        assert ForcedInteractions.clampToZones(120, 500, new Rectangle(100, 100, 40, 60), fireZone, 8) == 500;
        assert ForcedInteractions.clampToZones(120, 500, body, java.util.List.of(), 8) == 500;
        var left = java.util.List.of(new Rectangle(0, 200, 60, 60));
        assert ForcedInteractions.clampToZones(120, -50, body, left, 10) == 120 - (100 - 70);
        assert ForcedInteractions.clampToZones(320, 500, new Rectangle(300, 200, 40, 60), fireZone, 8) == 500;
        assert ForcedInteractions.clampToZones(285, 500, new Rectangle(265, 200, 40, 60), fireZone, 8) == 500;
        assert ForcedInteractions.clampToZones(120, 120, body, fireZone, 8) == 120;

        int fire = BeamEffect.CHARGE_TICKS + 8;
        var frame = new BeamEffect.Frame(10, 100, 250, 100, 1, fire, Color.CYAN);
        assert ForcedInteractions.beamHits(frame, new Rectangle(100, 101, 10, 10));
        assert !ForcedInteractions.beamHits(frame, new Rectangle(100, 110, 10, 10));
        assert ForcedInteractions.beamHits(frame, new Rectangle(270, 115, 10, 10));
        assert !ForcedInteractions.beamHits(frame, new Rectangle(290, 115, 10, 10));
        assert !ForcedInteractions.beamHits(frame, new Rectangle(-30, 95, 10, 10));

        var diagonal = new BeamEffect.Frame(10, 10, 220, 220, 1, fire);
        assert ForcedInteractions.beamHits(diagonal, new Rectangle(105, 105, 10, 10));
        assert !ForcedInteractions.beamHits(diagonal, new Rectangle(190, 30, 10, 10));
        Rectangle end = new Rectangle(211, 211, 15, 15);
        assert !ForcedInteractions.beamHits(new BeamEffect.Frame(10, 10, 220, 220, 1,
            BeamEffect.CHARGE_TICKS - 1), end);
        assert !ForcedInteractions.beamHits(new BeamEffect.Frame(10, 10, 220, 220, 1,
            BeamEffect.END_TICKS), end);
        assert !ForcedInteractions.beamHits(new BeamEffect.Frame(220, 220, 220, 220, 1, fire), end);

        // Impact-only beams ignore the shaft and keep the sphere at the target.
        assert ForcedInteractions.beamHits(frame, new Rectangle(100, 101, 10, 10), false);
        assert !ForcedInteractions.beamHits(frame, new Rectangle(100, 101, 10, 10), true);
        assert ForcedInteractions.beamHits(frame, new Rectangle(270, 115, 10, 10), true);
        assert !ForcedInteractions.beamHits(frame, new Rectangle(290, 115, 10, 10), true);
        assert ForcedInteractions.beamHits(frame, new Rectangle(245, 95, 10, 10), true);
        assert !ForcedInteractions.beamHits(new BeamEffect.Frame(10, 100, 250, 100, 1,
            BeamEffect.CHARGE_TICKS - 1, Color.CYAN), new Rectangle(245, 95, 10, 10), true);
        assert !ForcedInteractions.beamHits(new BeamEffect.Frame(10, 100, 250, 100, 1,
            BeamEffect.END_TICKS, Color.CYAN), new Rectangle(245, 95, 10, 10), true);

        // Nobody hits themselves or their caster, and a spawned move is never a target.
        assert !ForcedInteractions.mayHit(5, -1, 5, -1);
        assert ForcedInteractions.mayHit(5, -1, 6, -1);
        assert !ForcedInteractions.mayHit(9, 5, 5, -1);
        assert ForcedInteractions.mayHit(9, 5, 6, -1);
        assert !ForcedInteractions.mayHit(5, -1, 9, 6);
        assert !ForcedInteractions.mayHit(9, 5, 10, 5);
    }
}
