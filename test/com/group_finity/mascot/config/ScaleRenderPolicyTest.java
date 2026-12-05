package com.group_finity.mascot.config;

import java.io.StringReader;
import java.util.Properties;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;

/** Plain main-program regression test; no display or native renderer required. */
public class ScaleRenderPolicyTest
{
    private static int checks;
    private static void check( final String name, final boolean ok )
    {
        checks++;
        if( !ok ) throw new AssertionError( name );
    }

    private static Entry root( final String attributes ) throws Exception
    {
        return new Entry( DocumentBuilderFactory.newInstance( ).newDocumentBuilder( )
            .parse( new InputSource( new StringReader( "<Mascot " + attributes + "/>" ) ) ).getDocumentElement( ) );
    }

    public static void main( final String[] args ) throws Exception
    {
        final ScaleRenderPolicy pack = new ScaleRenderPolicy( );
        final Properties properties = new Properties( );
        check( "default asynchronous", !pack.isExact( ) );
        pack.read( root( "ScaleRenderExact=\"true\"" ) );
        check( "XML opts in", pack.isExact( ) );
        pack.read( root( "" ) );
        check( "later file without attribute preserves earlier declaration", pack.isExact( ) );
        pack.read( root( "ScaleRenderExact=\"typo\"" ) );
        check( "invalid XML preserves earlier declaration", pack.isExact( ) );
        check( "arbitrary image set opts in", ScaleRenderPolicy.resolve( properties, "CustomPack", pack.isExact( ) ) );
        check( "unconfigured pack stays asynchronous", !ScaleRenderPolicy.resolve( properties, "OtherPack", false ) );
        properties.setProperty( "ScaleRenderExact", "false" );
        check( "global override disables XML", !ScaleRenderPolicy.resolve( properties, "CustomPack", true ) );
        properties.setProperty( "ScaleRenderExact.imageset.CustomPack", "true" );
        check( "per-set override wins over global", ScaleRenderPolicy.resolve( properties, "CustomPack", false ) );
        check( "per-set override does not leak to another set", !ScaleRenderPolicy.resolve( properties, "OtherPack", true ) );
        properties.setProperty( "ScaleRenderExact", "true" );
        properties.setProperty( "ScaleRenderExact.imageset.CustomPack", "false" );
        check( "per-set override disables global", !ScaleRenderPolicy.resolve( properties, "CustomPack", true ) );
        check( "global override enables other pack", ScaleRenderPolicy.resolve( properties, "OtherPack", false ) );
        properties.setProperty( "ScaleRenderExact.imageset.CustomPack", "invalid" );
        check( "invalid override falls through", ScaleRenderPolicy.resolve( properties, "CustomPack", false ) );
        properties.clear( );
        pack.read( root( "ScaleRenderExact=\"false\"" ) );
        check( "later explicit false wins", !pack.isExact( ) );
        pack.read( root( "ScaleRenderExact=\"1\"" ) );
        check( "XML boolean 1", pack.isExact( ) );
        pack.read( root( "ScaleRenderExact=\"0\"" ) );
        check( "XML boolean 0", !pack.isExact( ) );
        check( "old Campfire name has no special behavior", !ScaleRenderPolicy.resolve( properties, "CampfireON", false ) );
        System.out.println( "ScaleRenderPolicyTest: " + checks + " checks passed" );
    }
}
