package com.group_finity.mascot;

/** Parsing of the tail, stream and reverse options. */
public final class MoveOptionsTest
{
    public static void main( String[] args )
    {
        assert MoveCatalog.tailCount( "yes" ) == 5 && MoveCatalog.tailCount( "3" ) == 3 && MoveCatalog.tailCount( "99" ) < 1 : "tail count";
        assert MoveCatalog.streamTicks( "yes" ) == 25 && MoveCatalog.streamTicks( "2" ) == 50 && MoveCatalog.streamTicks( "99" ) < 1 : "stream length in ticks";
    }
}
