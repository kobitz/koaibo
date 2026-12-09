package com.group_finity.mascot.action;

import java.util.ResourceBundle;

import com.group_finity.mascot.Main;
import com.group_finity.mascot.script.VariableMap;

/** Return an instance with a remembered origin through the standard transform path. */
public final class TransformBack extends ActionBase
{
    private boolean applied;

    public TransformBack(ResourceBundle schema, VariableMap variables)
    {
        super(schema, java.util.List.of(), variables);
    }

    @Override public boolean hasNext() throws com.group_finity.mascot.exception.VariableException
    {
        return !applied && super.hasNext();
    }

    @Override protected void tick()
    {
        applied = true;
        var mascot = getMascot();
        String origin = mascot.getTransformOrigin();
        if (origin != null && Main.getInstance().getConfiguration(origin) != null)
            Transform.applyForm(mascot, origin, "");
    }
}
