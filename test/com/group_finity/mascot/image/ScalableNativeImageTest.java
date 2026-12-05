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

        // getExact: the opt-in foreground path (Campfire and ScaleRenderExact image sets).
        BufferedImage frameA = new BufferedImage( 128, 128, BufferedImage.TYPE_INT_ARGB_PRE );
        BufferedImage frameB = new BufferedImage( 128, 128, BufferedImage.TYPE_INT_ARGB_PRE );
        frameB.setRGB( 60, 60, 0xffff8800 );
        MascotImage poseA = new MascotImage( frameA, new Point( 64, 128 ) );
        MascotImage poseB = new MascotImage( frameB, new Point( 64, 128 ) );
        ScalableNativeImage exactA = new ScalableNativeImage( poseA );
        ScalableNativeImage exactB = new ScalableNativeImage( poseB );
        check( exactA.getExact( 1.0 ) == poseA, "scale 1 returns the source untouched" );
        check( exactA.getExact( Double.NaN ) == poseA, "non-finite scale falls back to the source" );
        MascotImage a = exactA.getExact( 1.337 );
        MascotImage b = exactB.getExact( 1.337 );
        check( a.getSize( ).width == 171 && a.getSize( ).height == 171, "rounded to the nearest output pixel" );
        check( b.getSize( ).equals( a.getSize( ) ) && b.getCenter( ).equals( a.getCenter( ) ),
            "every pose gets the same size and anchor at the same scale" );
        check( a.getCenter( ).equals( new Point( 86, 171 ) ), "anchor follows the exact scale" );
        check( exactA.getExact( 1.337 ) == a, "same scale reuses the cached image" );
        check( exactA.getExact( 1.3375 ) == a, "scales within the same pixel share one image" );
        MascotImage second = exactA.getExact( 1.5 );
        check( second.getSize( ).width == 192, "second scale built" );
        check( exactA.getExact( 1.337 ) == a, "two entries are kept" );
        exactA.getExact( 1.8 );
        check( exactA.getExact( 1.5 ) == second, "the newest earlier scale survives a third scale" );
        check( exactA.getExact( 1.337 ) != a, "the earliest-built scale is evicted after a third scale" );
        check( poseA.getSize( ).width == 128, "source image kept intact" );

        System.out.println( "ScalableNativeImageTest: " + checks + "/" + checks + " passed" );
    }
}
