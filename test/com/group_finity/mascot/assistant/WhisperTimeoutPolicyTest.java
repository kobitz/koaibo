package com.group_finity.mascot.assistant;

/** Plain-main test (run with java -ea): when a repeatedly timing-out Whisper server is replaced. */
public final class WhisperTimeoutPolicyTest
{
    public static void main( final String[] args )
    {
        final WhisperTimeoutPolicy p = new WhisperTimeoutPolicy( 2 );
        assert !p.onTimeout() : "one timeout must not restart";
        assert p.consecutiveTimeouts() == 1;
        assert p.onTimeout() : "second timeout in a row restarts";
        assert p.consecutiveTimeouts() == 0 : "count resets after a restart";

        assert !p.onTimeout();
        p.onAnswer();                      // slow but alive: any reply resets the count
        assert p.consecutiveTimeouts() == 0;
        assert !p.onTimeout() : "timeouts separated by an answer never add up";
        assert p.onTimeout();

        final WhisperTimeoutPolicy one = new WhisperTimeoutPolicy( 1 );
        assert one.onTimeout();
        boolean rejected = false;
        try { new WhisperTimeoutPolicy( 0 ); } catch( IllegalArgumentException e ) { rejected = true; }
        assert rejected;
        System.out.println( "WhisperTimeoutPolicyTest passed" );
    }
}
