package com.group_finity.mascot.action;

import java.awt.Point;
import java.util.List;
import java.util.ResourceBundle;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.environment.Wall;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/** Slides down an attached wall until reaching the floor or the end of the wall. */
public final class WallSlide extends BorderedAction
{
    private double speed, remainder;
    private double normalSpeed, fastSpeed, acceleration;

    public WallSlide(ResourceBundle schema, List<Animation> animations, VariableMap context)
    {
        super(schema, animations, context);
    }

    @Override
    public void init(Mascot mascot) throws VariableException
    {
        super.init(mascot);
        double scale = mascot.statScale();
        speed = 0;
        remainder = 0;
        normalSpeed = eval("SlideSpeed", Number.class, 2.5).doubleValue() * scale;
        fastSpeed = eval("SlideFastSpeed", Number.class, 8).doubleValue() * scale;
        acceleration = eval("SlideAcceleration", Number.class, 0.6).doubleValue() * scale;
    }

    @Override
    public boolean hasNext() throws VariableException
    {
        Point anchor = getMascot().getAnchor();
        return getBorder() instanceof Wall wall && wall.isOn(anchor) && anchor.y < wall.getBottom()
            && !getEnvironment().getFloor().isOn(anchor) && super.hasNext();
    }

    @Override
    protected void tick() throws LostGroundException, VariableException
    {
        super.tick();
        Mascot mascot = getMascot();
        Point anchor = mascot.getAnchor();
        if (!(getBorder() instanceof Wall wall) || !wall.isOn(anchor)) throw new LostGroundException();

        double target = mascot.getAimDirection() > 0 ? fastSpeed : normalSpeed;
        speed = speed < target ? Math.min(target, speed + acceleration) : Math.max(target, speed - acceleration);
        double travel = speed + remainder;
        int pixels = (int) travel;
        remainder = travel - pixels;
        int bottom = Math.min(wall.getBottom(), anchor.y + pixels);
        int floor = getEnvironment().landingY(anchor.x, anchor.y + 1, bottom);
        mascot.setAnchorXY(anchor.x, Math.min(bottom, floor));
        getAnimation().next(mascot, getTime());
    }
}
