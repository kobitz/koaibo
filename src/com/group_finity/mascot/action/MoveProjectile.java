package com.group_finity.mascot.action;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.ResourceBundle;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/** An owned move effect that animates from its spawn point to a fixed screen position. */
public final class MoveProjectile extends SelfDestruct {
    private Point start, target;
    private int travelTicks;
    private boolean area, follow;
    private String burst = "";
    private double burstScale = 1;
    private boolean burstSpawned;

    public MoveProjectile(ResourceBundle schema, List<Animation> animations, VariableMap variables) {
        super(schema, animations, variables);
    }

    @Override public void init(Mascot mascot) throws VariableException {
        super.init(mascot);
        area = "Area".equalsIgnoreCase(eval("ForceTarget", String.class, ""));
        follow = Boolean.TRUE.equals(eval("ForceFollow", Boolean.class, false));
        burst = eval("MoveBurst", String.class, "");
        burstScale = eval("ForceRange", Number.class, 120).doubleValue() / 120.0;
        burstSpawned = false;
        target = mascot.getUserData("MoveTarget") instanceof Point point ? new Point(point) : null;
        if (target != null) {
            start = new Point(mascot.getAnchor());
            int available = Math.max(1, getAnimation().getDuration() - 8);
            travelTicks = Math.min(available, Math.max(6, (int) Math.ceil(start.distance(target) / 18)));
        }
    }

    @Override protected int forceTick() {
        return area && target != null ? Math.max(0, travelTicks - 1) : super.forceTick();
    }

    @Override protected void tick() throws LostGroundException, VariableException {
        super.tick();
        if (getMascot().isDisposed()) return;
        if (follow) {
            if (getTime() > 3 && !getMascot().moveOwnerScripting()) { getMascot().dispose(); return; }
            Rectangle owner = getMascot().moveOwnerBounds();
            if (owner != null) getMascot().setAnchorXY((int) owner.getCenterX(), (int) owner.getCenterY());
            return;
        }
        if (target == null) return;
        double progress = Math.min(1, (getTime() + 1.0) / travelTicks);
        getMascot().setAnchorXY(
            (int) Math.round(start.x + (target.x - start.x) * progress),
            (int) Math.round(start.y + (target.y - start.y) * progress));
        if (!burst.isEmpty() && !burstSpawned && progress >= 1) {
            burstSpawned = true;
            getMascot().spawnMoveBurst(burst, target, burstScale);
            getMascot().dispose();
        }
    }
}
