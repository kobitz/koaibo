package com.group_finity.mascot;

/** A short scripted movement that replaces the caster's behavior step while it runs. */
interface MoveScript
{
    /** Moves the caster one tick; false when finished, so normal behavior resumes. */
    boolean step(Mascot caster);
}
