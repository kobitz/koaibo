package com.group_finity.mascot;

import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.exception.CantBeAliveException;

/** Target-side motion for a scan attack, using its current sprite. */
final class GrappleReaction implements Behavior
{
    private record Phase(int ticks, int velocity) {}

    private final List<Phase> phases;
    private final int sourceX;
    private final Behavior previous;
    private Mascot target;
    private int phaseIndex;
    private int phaseTicks;

    GrappleReaction(Mascot actor, Mascot target, String motion)
    {
        this.sourceX = actor.getAnchor().x;
        this.previous = target.getBehavior();
        var parsed = new ArrayList<Phase>();
        for (String pair : motion.split(",")) {
            String[] fields = pair.trim().split(":");
            if (fields.length != 2) throw new IllegalArgumentException("Expected ticks:velocity in ScanPull");
            int ticks = Integer.parseInt(fields[0].trim());
            int velocity = Integer.parseInt(fields[1].trim());
            if (ticks < 1 || ticks > 600 || velocity < -100 || velocity > 100)
                throw new IllegalArgumentException("ScanPull phase is out of range");
            parsed.add(new Phase(ticks, velocity));
        }
        if (parsed.isEmpty()) throw new IllegalArgumentException("ScanPull needs at least one phase");
        phases = List.copyOf(parsed);
    }

    @Override public void init(Mascot mascot)
    {
        target = mascot;
        target.getAffordances().clear();
        target.getHotspots().clear();
        target.setSound(null);
    }

    @Override public void next() throws CantBeAliveException
    {
        Phase phase = phases.get(phaseIndex);
        if (phase.velocity() != 0) {
            int x = target.getAnchor().x;
            int direction = Integer.compare(sourceX, x);
            int step = (int) Math.round(phase.velocity() * target.statScale());
            if (step > 0) step = Math.min(step, Math.abs(sourceX - x));
            var area = target.getEnvironment().getWorkArea();
            int nextX = Math.max(area.getLeft(), Math.min(area.getRight(), x + step * direction));
            target.setAnchorXY(nextX, target.getAnchor().y);
        }
        if (++phaseTicks == phase.ticks()) {
            phaseTicks = 0;
            if (++phaseIndex == phases.size()) {
                target.resolveBattleReaction();
                resume();
            }
        }
    }

    private void resume() throws CantBeAliveException
    {
        if (!target.isDisposed() && !target.isFainted() && target.getBehavior() == this)
            target.setBehavior(previous);
    }

    @Override public void mousePressed(MouseEvent event) throws CantBeAliveException
    {
        if (!javax.swing.SwingUtilities.isLeftMouseButton(event)) return;
        resume();
        if (target.getBehavior() != this) target.getBehavior().mousePressed(event);
    }

    @Override public void mouseReleased(MouseEvent event) {}
}
