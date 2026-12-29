package com.group_finity.mascot.invent;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;

public final class InventTest
{
    public static void main( String[] args ) throws Exception
    {
        final Path dir = Files.createTempDirectory( "toolbag" );
        final Toolbag bag = new Toolbag( dir );
        check( bag.props().keySet().containsAll( Set.of( "magnifying_glass", "headphones", "sign" ) ), "defaults" );
        for( final Prop p : bag.props().values() )
            check( p.source().lines().filter( l -> l.matches( "(line|rect|oval|polygon|text) .*" ) ).count()
                == 3, "every built-in shape parses: " + p.name() );

        final Set<String> poses = Set.of( "Stand", "Sit" );
        final Recipe r = Recipe.parse( """
            name: Wave Flag!
            step: walk -9000
            step: pose sit 99 sign bob "hello there friend"
            step: pose SelfDestruct 3
            step: run rm -rf
            """, poses, bag.props().keySet() );
        check( r.name().equals( "Wave_Flag" ), "name " + r.name() );
        check( r.steps().size() == 2, "unknown steps dropped" );
        check( r.steps().get( 0 ).walk() == -400, "walk clamped" );
        check( r.steps().get( 1 ).action().equals( "Sit" ) && r.steps().get( 1 ).seconds() == 8, "pose clamped" );
        check( r.steps().get( 1 ).words().length() == 12, "words clamped" );
        check( Recipe.parse( r.toText(), poses, bag.props().keySet() ).equals( r ), "round trip" );
        check( Recipe.parse( "name: x\nstep: pose Nope 3", poses, Set.of() ) == null, "empty rejected" );

        final Recipe made = Inventor.read( """
            prop: flag
            use: cheering
            grip: 6 58
            line 6 6 6 58 #555555 3
            polygon 6 6 42 16 6 28 #ff5577 #333333 2
            end
            name: cheer
            step: pose Stand 2 flag sweep
            """, poses, bag );
        check( made != null && "flag".equals( made.steps().get( 0 ).prop() ), "new prop usable" );
        check( Files.exists( dir.resolve( "flag.prop" ) ), "new prop saved" );
        final String saved = Files.readString( dir.resolve( "flag.prop" ) );
        check( !bag.add( Prop.parse( "prop: flag\nrect 0 0 9 9 #000000" ) ), "no overwrite" );
        check( saved.equals( Files.readString( dir.resolve( "flag.prop" ) ) ), "unchanged" );
        check( Prop.parse( "prop: ../evil\nrect 0 0 9 9 #000000" ) == null, "path name rejected" );
        check( Prop.parse( "prop: big\nrect 0 0 999999 999999 #000000" ).width() <= Prop.MAX_SIZE, "size capped" );

        for( final Prop p : bag.props().values() )
        {
            check( p.render( 1, false, "hi" ).getWidth() == p.width(), "render " + p.name() );
            final var left = PropOverlay.place( p, new Point( 500, 500 ), 1, false, "still", 0 );
            final var right = PropOverlay.place( p, new Point( 500, 500 ), 1, true, "still", 0 );
            check( left.x + right.x + right.width == 1000, "mirrors " + p.name() );
        }

        check( Inventor.isRequest( "can you invent a new dance?" ), "request" );
        check( !Inventor.isRequest( "who invented the telephone?" ), "question is not a request" );

        final var factory = DocumentBuilderFactory.newInstance();
        final Configuration config = new Configuration();
        for( final String file : new String[]{ "actions.xml", "behaviors.xml" } )
            config.load( new Entry( factory.newDocumentBuilder()
                .parse( Paths.get( "img", "koaibo", "conf", file ).toFile() ).getDocumentElement() ), "koaibo" );
        final Set<String> real = Inventor.poses( config );
        check( real.contains( "Sit" ) && real.contains( "Stand" ) && real.contains( "SitAndLookUp" ), "poses " + real );
        check( !real.contains( "Walk" ), "moves are not poses" );
        Path library = Files.createTempDirectory("library-routines");
        Files.write(library.resolve("000-invalid.txt"), new byte[]{(byte)0xff});
        Files.writeString(library.resolve("001-oversize.txt"), "x".repeat(70000));
        Files.createDirectory(library.resolve("002-directory.txt"));
        for (int n=0; n<80; n++)
            Files.writeString(library.resolve("routine" + n + ".txt"), r.toText());
        var routines = Inventor.kept(library, config);
        check(routines.size() == 80 && routines.containsKey("routine79"), "all library pages, including after bad files");
        Files.write(dir.resolve("000-invalid.prop"), new byte[]{(byte)0xff});
        Files.writeString(dir.resolve("custom.prop"), bag.props().get("sign").source().replace("prop: sign", "prop: custom"));
        check(bag.props().containsKey("custom"), "bad prop does not hide later props");
        System.out.println( "poses: " + real );
        System.out.println( "InventTest passed" );
    }

    private static void check( boolean ok, String what ) { if( !ok ) throw new AssertionError( what ); }
}
