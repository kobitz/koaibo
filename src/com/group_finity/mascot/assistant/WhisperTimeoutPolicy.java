package com.group_finity.mascot.assistant;

/**
 * Decides when a Whisper server that keeps timing out should be restarted.
 * A server that is only slow answers sometimes, so a success resets the count;
 * a hung one never answers, so consecutive timeouts mean it must be replaced.
 */
final class WhisperTimeoutPolicy
{
    private final int restartAfter;
    private int consecutive;

    WhisperTimeoutPolicy( final int restartAfter )
    {
        if( restartAfter < 1 ) throw new IllegalArgumentException( "restartAfter < 1" );
        this.restartAfter = restartAfter;
    }

    /** Records a timeout. Returns true when the server should now be restarted. */
    synchronized boolean onTimeout()
    {
        if( ++consecutive < restartAfter ) return false;
        consecutive = 0;
        return true;
    }

    /** Records an answer (any reply at all), however slow. */
    synchronized void onAnswer() { consecutive = 0; }

    synchronized int consecutiveTimeouts() { return consecutive; }
}
