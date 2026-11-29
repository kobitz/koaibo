package com.group_finity.mascot.environment;

/** Regression checks for affinity math when the JVM is already core-pinned. */
public final class ProcessPriorityUtilTest
{
    private static int checks;

    private static void check( boolean value, String label )
    {
        checks++;
        if( !value ) throw new AssertionError( label );
    }

    public static void main( String[] args )
    {
        check( ProcessPriorityUtil.hostLogicalCoreCount() >= 1, "startup core count captured" );
        final long reserved = ProcessPriorityUtil.reservedMaskFor( 20, 2 );
        final long inference = ProcessPriorityUtil.inferenceMaskFor( 20, 2 );
        check( reserved == ( ( 1L << 18 ) | ( 1L << 19 ) ), "reserved top two host cores" );
        check( inference == ( ( 1L << 18 ) - 1 ), "inference gets remaining eighteen" );
        check( ( reserved & inference ) == 0L, "masks never overlap" );
        check( ( reserved | inference ) == ( ( 1L << 20 ) - 1 ), "all host cores accounted for" );
        check( ProcessPriorityUtil.reservedMaskFor( 2, 2 ) == 0L,
            "cannot reserve every available core" );
        check( ProcessPriorityUtil.inferenceMaskFor( 128, 2 ) == 0L,
            "single-group mask cannot address more than 64 cores" );
        System.out.println( "ProcessPriorityUtilTest: " + checks + "/" + checks + " passed" );
    }
}
