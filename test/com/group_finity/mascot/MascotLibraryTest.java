package com.group_finity.mascot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The new library must not expose helper sets or non-mascot folders. */
public final class MascotLibraryTest
{
    public static void main( final String[] args ) throws Exception
    {
        final Path root = Files.createTempDirectory( "koaibo-library-test-" );
        try
        {
            Files.createDirectory( root.resolve( "Koaibo" ) );
            Files.createDirectory( root.resolve( "Holo" ) );
            Files.createDirectory( root.resolve( "unused" ) );
            Files.createDirectory( root.resolve( ".cache" ) );
            Files.createDirectories( root.resolve( "Sidekick/conf" ) );
            Files.writeString( root.resolve( "Sidekick/conf/hidden.txt" ), "" );
            Files.writeString( root.resolve( "stray.png" ), "not a directory" );

            final List<String> visible = MascotLibraryWindow.discoverInstalled( root );
            if( !visible.equals( List.of( "Holo", "Koaibo" ) ) )
                throw new AssertionError( "unexpected installed list: " + visible );
            if( !MascotLibraryWindow.discoverInstalled( root.resolve( "missing" ) ).isEmpty() )
                throw new AssertionError( "missing image root should yield an empty library" );
        }
        finally
        {
            try( final java.util.stream.Stream<Path> paths = Files.walk( root ) )
            {
                for( final Path path : paths.sorted( java.util.Comparator.reverseOrder() ).toList() )
                    Files.deleteIfExists( path );
            }
        }
        System.out.println( "MascotLibraryTest: 2/2 passed" );
    }
}
