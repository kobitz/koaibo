package com.group_finity.mascot.invent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * The shared props: built-ins plus {@code conf/toolbag/*.prop}. A user file with a built-in's name
 * replaces it (that is how to retune where one sits); mascots can only add new names.
 */
public final class Toolbag
{
    private static final Logger log = Logger.getLogger( Toolbag.class.getName() );
    private static final int MAX_SAVED = 60;

    private static final List<String> DEFAULTS = List.of(
        """
        prop: magnifying_glass
        use: looking closely at the screen or a detail
        grip: 40 40
        at: -30 -34
        line 26 26 42 42 #8a5a32 7
        oval 4 4 28 28 #9fe0ff70 #3b3b4a 4
        line 10 15 15 10 #ffffffd0 2
        """,
        """
        prop: headphones
        use: listening to music or audio
        grip: 61 58
        at: 0 -44
        polygon 8 46 13 24 30 9 61 3 92 9 109 24 114 46 107 46 102 28 88 16 61 11 34 16 20 28 15 46 #3b3b4a
        rect 4 44 15 28 #7b5cd6 #3b3b4a 3
        rect 103 44 15 28 #7b5cd6 #3b3b4a 3
        """,
        """
        prop: sign
        use: showing a few words or a doodle
        grip: 45 78
        at: -66 -14
        line 45 36 45 78 #8a5a32 6
        rect 4 4 82 34 #fff4d8 #3b3b4a 3
        text 45 20 14 #3b3b4a
        """ );

    private final Path directory;

    public Toolbag() { this( Paths.get( "conf", "toolbag" ) ); }

    public Toolbag( final Path directory ) { this.directory = directory; }

    public Map<String, Prop> props()
    {
        final Map<String, Prop> props = new LinkedHashMap<>();
        for( final String text : DEFAULTS )
        {
            final Prop p = Prop.parse( text );
            props.put( p.name(), p );
        }
        if( Files.isDirectory( directory ) )
        {
            try( Stream<Path> files = Files.list( directory ) )
            {
                for( final Path file : files.filter( f -> f.toString().endsWith( ".prop" ) ).sorted().toList() )
                {
                    try {
                        if (!Files.isRegularFile(file) || Files.size(file) > 4000) continue;
                        Prop p = Prop.parse(Files.readString(file, StandardCharsets.UTF_8));
                        if (p != null) props.put(p.name(), p);
                    } catch (IOException | IllegalArgumentException invalid) {
                        log.log(Level.FINE, "Skipping unreadable prop " + file.getFileName(), invalid);
                    }
                }
            }
            catch( final IOException e ) { log.log( Level.WARNING, "[Invent] Could not read the toolbag", e ); }
        }
        return props;
    }

    /** Saves a mascot-made prop. Never overwrites, and stops once the bag is full. */
    public boolean add( final Prop prop )
    {
        final Map<String, Prop> existing = props();
        if( prop == null || existing.containsKey( prop.name() ) || existing.size() >= MAX_SAVED ) return false;
        try
        {
            Files.createDirectories( directory );
            Files.writeString( directory.resolve( prop.name() + ".prop" ), "prop: " + prop.name() + "\n"
                + prop.source().replaceAll( "(?im)^prop:.*\\R", "" ), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW );
            return true;
        }
        catch( final FileAlreadyExistsException e ) { return false; }
        catch( final IOException e ) { log.log( Level.WARNING, "[Invent] Could not save prop", e ); return false; }
    }
}
