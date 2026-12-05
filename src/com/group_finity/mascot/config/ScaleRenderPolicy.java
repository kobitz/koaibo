package com.group_finity.mascot.config;

import java.util.Properties;
import java.util.logging.Logger;

/** Pack-level exact scaling default and explicit user overrides. No image-set names are special. */
public final class ScaleRenderPolicy
{
    private static final String KEY = "ScaleRenderExact";
    private static final Logger log = Logger.getLogger( ScaleRenderPolicy.class.getName( ) );
    private boolean exact;

    void read( final Entry root )
    {
        // New engine attributes are language-neutral. Missing values preserve earlier files.
        final String raw = root.getAttribute( KEY );
        if( raw == null ) return;
        final Boolean value = parse( raw );
        if( value != null ) exact = value;
        else log.warning( "Invalid " + KEY + " XML attribute; expected true or false" );
    }

    boolean isExact( ) { return exact; }

    /** Per-image-set override > global override > pack XML > asynchronous default. */
    public static boolean resolve( final Properties properties, final String imageSet, final boolean packDefault )
    {
        final Boolean perSet = parse( properties.getProperty( KEY + ".imageset." + imageSet ) );
        if( perSet != null ) return perSet;
        final Boolean global = parse( properties.getProperty( KEY ) );
        return global != null ? global : packDefault;
    }

    private static Boolean parse( final String raw )
    {
        if( raw == null ) return null;
        final String value = raw.trim( );
        if( "true".equalsIgnoreCase( value ) || "1".equals( value ) ) return Boolean.TRUE;
        if( "false".equalsIgnoreCase( value ) || "0".equals( value ) ) return Boolean.FALSE;
        return null;
    }
}
