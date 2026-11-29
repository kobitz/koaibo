package com.group_finity.mascot.assistant;

/** Regression tests for the stable Ollama runner thread option. */
public final class OllamaClientThreadCountTest
{
    private static int assertions = 0;

    private static void eq( final String name, final int expected, final int actual )
    {
        assertions++;
        if( expected != actual )
            throw new AssertionError( name + ": expected " + expected + ", got " + actual );
    }

    public static void main( final String[] args )
    {
        eq( "20 cores at 12.5% cap", 2, OllamaClient.stableThreadCount( 20, 0, 0.125 ) );
        eq( "reserved cores", 2, OllamaClient.stableThreadCount( 20, 2, 0.125 ) );
        eq( "small CPU minimum", 1, OllamaClient.stableThreadCount( 4, 2, 0.125 ) );
        eq( "uncapped uses Ollama default", 0, OllamaClient.stableThreadCount( 20, 0, 1.0 ) );
        eq( "half of twenty", 10, OllamaClient.stableThreadCount( 20, 0, 0.5 ) );
        eq( "reserve all but one", 1, OllamaClient.stableThreadCount( 20, 19, 0.5 ) );
        System.out.println( "OllamaClientThreadCountTest: " + assertions + "/" + assertions + " passed" );
    }
}
