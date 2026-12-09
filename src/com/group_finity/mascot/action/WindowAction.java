package com.group_finity.mascot.action;

import java.util.ResourceBundle;

import com.group_finity.mascot.environment.WindowActionTarget;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/** Prepare an XML window action's destination, or commit the operation on arrival. */
public final class WindowAction extends InstantAction
{
    public WindowAction(ResourceBundle schema, VariableMap variables)
    {
        super(schema, variables);
    }

    @Override protected void apply() throws VariableException
    {
        var operation = WindowActionTarget.Operation.parse(eval(getSchema().getString("WindowOperation"), String.class, ""));
        if (operation == null) return;
        String phase = eval(getSchema().getString("WindowPhase"), String.class, "");
        if ("Prepare".equalsIgnoreCase(phase))
            getMascot().prepareWindowAction(operation, eval(getSchema().getString("WindowMonitor"), String.class, "other"));
        else if ("Apply".equalsIgnoreCase(phase))
            getMascot().applyWindowAction(operation);
    }
}
