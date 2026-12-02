package com.group_finity.mascot.image;

import java.awt.Point;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;

/** Exercises scale request coalescing and the two-entry cache without a display. */
public final class ScalableNativeImageTest
{
    private static int checks;

    private static void check( boolean condition, String description )
    {
        checks++;
        if( !condition ) throw new AssertionError( description );
    }

    private static MascotImage awaitWidth( ScalableNativeImage scaler, double scale, int width )
        throws InterruptedException
    {
        long deadline = System.nanoTime( ) + 5_000_000_000L;
        do
        {
            MascotImage result = scaler.get( scale );
            if( result != null && result.getSize( ).width == width ) return result;
            Thread.sleep( 10 );
        }
        while( System.nanoTime( ) < deadline );
        throw new AssertionError( "scale " + scale + " never completed" );
    }

    public static void main( String[] args ) throws Exception
    {
        check( ScalableNativeImage.quantizeScale( 1.009 ) == 1.0,
            "scale stays in the first 2% bucket" );
        check( ScalableNativeImage.quantizeScale( 1.011 ) == 1.02,
            "scale advances to the next 2% bucket" );

        // Main creates a JFrame during initialization, so real MascotImages
        // need a display even though scaling itself runs on a daemon thread.
        if( GraphicsEnvironment.isHeadless( ) )
        {
            System.out.println( "ScalableNativeImageTest: " + checks + "/" + checks
                + " passed (native render tests require a display)" );
            return;
        }

        BufferedImage bitmap = new BufferedImage( 32, 24, BufferedImage.TYPE_INT_ARGB_PRE );
        bitmap.setRGB( 5, 5, 0xff00ddff );
        MascotImage source = new MascotImage( bitmap, new Point( 10, 17 ) );
        ScalableNativeImage scaler = new ScalableNativeImage( source );

        MascotImage small = awaitWidth( scaler, 0.8, 26 );
        check( scaler.hasScale( 0.8 ), "built scale reported ready" );
        check( small.getCenter( ).equals( new Point( 8, 14 ) ), "small anchor" );
        MascotImage large = awaitWidth( scaler, 1.5, 48 );
        check( large.getCenter( ).equals( new Point( 15, 26 ) ), "large anchor" );
        check( scaler.get( 0.8 ) == small, "recent scale reused without new native build" );
        check( scaler.get( 1.5 ) == large, "latest scale reused" );

        ScalableNativeImage rapid = new ScalableNativeImage( source );
        for( int i = 0; i < 250; i++ ) rapid.get( 0.5 + ( i % 25 ) * 0.1 );
        MascotImage finalSize = awaitWidth( rapid, 2.2, 70 );
        check( finalSize.getSize( ).height == 53, "latest requested scale built" );
        check( source.getSize( ).width == 32, "source image kept intact" );

        System.out.println( "ScalableNativeImageTest: " + checks + "/" + checks + " passed" );
    }
}
