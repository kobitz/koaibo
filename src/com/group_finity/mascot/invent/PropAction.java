package com.group_finity.mascot.invent;

import com.group_finity.mascot.action.Action;
import com.group_finity.mascot.action.ComplexAction;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/** Plays a pack action while asking the mascot to show a prop. */
final class PropAction extends ComplexAction
{
    private final HeldProp held;

    PropAction( java.util.ResourceBundle schema, Action child, HeldProp held )
    {
        super( schema, new VariableMap(), child );
        this.held = held;
    }

    @Override
    protected void tick() throws LostGroundException, VariableException
    {
        super.tick();
        getMascot().holdProp( held );
    }
}
