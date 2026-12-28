package com.group_finity.mascot.action;

import java.util.ArrayList;
import java.util.logging.Logger;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */
public abstract class ComplexAction extends ActionBase {

	private static final Logger log = Logger.getLogger(ComplexAction.class.getName());

	private final Action[] actions;

	private int currentAction;
	protected boolean requiresMovableWindow;

	private boolean skipSyntheticTarget() {
		if (!requiresMovableWindow || !getEnvironment().hasSyntheticTarget()) return false;
		// Skip the entire pickup, including the approach jump and any looping steps.
		currentAction = actions.length;
		return true;
	}

	public ComplexAction( java.util.ResourceBundle schema, final VariableMap params, final Action... actions) {
		super( schema, new ArrayList<Animation>(), params);
		if (actions.length == 0) {
			throw new IllegalArgumentException("actions.length==0");
		}

		this.actions = actions;
	}

	@Override
	public void init(final Mascot mascot) throws VariableException {
		super.init(mascot);
		if (skipSyntheticTarget()) return;

		if (super.hasNext()) {
			setCurrentAction(0);
			seek();
		}
	}

	protected void seek() throws VariableException {
		if (skipSyntheticTarget()) return;
		if (super.hasNext()) {
			while (getCurrentAction() < getActions().length) {
				if (getAction().hasNext()) {
					break;
				}
				setCurrentAction(getCurrentAction() + 1);
			}
		}
	}

	@Override
	public boolean hasNext() throws VariableException {
		final boolean inrange = this.getCurrentAction() < this.getActions().length;

		return super.hasNext() && inrange && getAction().hasNext();
	}

	@Override
	protected void tick() throws LostGroundException, VariableException {
		if (getAction().hasNext()) {
			getAction().next();
		}
	}
        
        @Override
        public Boolean isDraggable( ) throws VariableException
        {
            boolean draggable = true;
            if( currentAction < actions.length && actions[ currentAction ] != null && actions[ currentAction ] instanceof ActionBase )
            {
                return ( (ActionBase)actions[ currentAction ] ).isDraggable( );
            }
            return draggable;
        }

	protected void setCurrentAction(final int currentAction) throws VariableException {
		this.currentAction = currentAction;
		if (super.hasNext()) {
			if (this.getCurrentAction() < getActions().length) {
				getAction().init(getMascot());
			}
		}
	}

	protected int getCurrentAction() {
		return this.currentAction;
	}

	protected Action[] getActions() {
		return this.actions;
	}

	protected Action getAction() {
		return this.getActions()[this.getCurrentAction()];
	}

    public Fall findFallAction() {
        for (Action action : actions) {
            if (action instanceof Fall fall) return fall;
            if (action instanceof ComplexAction complex) {
                Fall fall = complex.findFallAction();
                if (fall != null) return fall;
            }
        }
        return null;
    }

	public Action getCurrentChildAction() {
		int idx = this.getCurrentAction();
		Action[] actions = this.getActions();
		if( idx >= 0 && idx < actions.length ) return actions[idx];
		return null;
	}

}
