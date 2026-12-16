package com.group_finity.mascot.image;

import java.awt.Point;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import hqx.*;

/**
 * Original Author: Yuki Yamada of Group Finity (http://www.group-finity.com/Shimeji/)
 * Currently developed by Shimeji-ee Group.
 */

public class ImagePairLoader
{
    public enum Filter { NEAREST_NEIGHBOUR, HQX, BICUBIC };
    
    /**
     */
    public static void load( final Path path, final Path rightPath, final Point center, final double scaling, final Filter filter, final double opacity ) throws IOException
    {
        // Key is path only — anchor is tracked separately per-pose on the Mascot.
        final String key = path.toString( ) + ( rightPath == null ? "" : rightPath.toString( ) );
        if( ImagePairs.contains( key ) )
            return;

        final BufferedImage leftSource = readSprite( path );
        final BufferedImage leftImage = scale( premultiply( leftSource, opacity ), scaling, filter );
        final int leftLightRgb = opacity > 0 ? averageLightRgb( leftSource ) : -1;
        final MascotImage left = new MascotImage( leftImage, new Point( 0, 0 ), leftLightRgb );
        left.setSource( path, false );

        // Center is no longer stored in MascotImage; rendering uses Mascot.renderAnchorX/Y instead.
        // Retain the on-disk source so ScalableNativeImage can re-rasterize from full resolution
        // when a mascot is dynamically (currentScale) resized. With no dedicated right-facing art the
        // right image is the left mirrored, made lazily (see ImagePair) and flagged to flip when re-rasterized.
        final ImagePair ip;
        if( rightPath == null )
        {
            ip = ImagePair.mirrored( left );
        }
        else
        {
            final BufferedImage rightSource = readSprite( rightPath );
            final BufferedImage rightImage = scale( premultiply( rightSource, opacity ), scaling, filter );
            final int rightLightRgb = opacity > 0 ? averageLightRgb( rightSource ) : -1;
            final MascotImage right = new MascotImage( rightImage, new Point( 0, 0 ), rightLightRgb );
            right.setSource( rightPath, false );
            ip = new ImagePair( left, right );
        }
        ImagePairs.load( key, ip );
    }

	/**
	 */
    private static BufferedImage readSprite( final Path path ) throws IOException
    {
        final BufferedImage image = SpriteTint.read( path );
        if( image == null ) throw new IOException( "Missing image " + path );
        return image;
    }

    public static int averageLightRgb( final BufferedImage image )
    {
        int width = image.getWidth( );
        int[] row = new int[ width ];
        long red = 0, green = 0, blue = 0, total = 0;
        for( int y = 0; y < image.getHeight( ); y++ )
        {
            image.getRGB( 0, y, width, 1, row, 0, width );
            for( int pixel : row )
            {
                int alpha = pixel >>> 24;
                if( alpha == 0 ) continue;
                int r = ( pixel >> 16 ) & 255, g = ( pixel >> 8 ) & 255, b = pixel & 255;
                // Let vivid areas dominate while grey or white sprites still give neutral light.
                int chroma = Math.max( r, Math.max( g, b ) ) - Math.min( r, Math.min( g, b ) );
                int weight = alpha * ( 8 + chroma );
                red += r * weight;
                green += g * weight;
                blue += b * weight;
                total += weight;
            }
        }
        if( total == 0 ) return -1;
        return ( (int) ( ( red + total / 2 ) / total ) << 16 )
            | ( (int) ( ( green + total / 2 ) / total ) << 8 )
            | (int) ( ( blue + total / 2 ) / total );
    }

    static BufferedImage flip(final BufferedImage src)
    {
        final int type = src.getType( );
        if( ( type == BufferedImage.TYPE_INT_ARGB || type == BufferedImage.TYPE_INT_ARGB_PRE )
            && src.getRaster( ).getDataBuffer( ) instanceof java.awt.image.DataBufferInt
            && src.getRaster( ).getSampleModel( ) instanceof java.awt.image.SinglePixelPackedSampleModel )
        {
            // Same-format int bitmaps: reverse each row of the pixel array directly, far cheaper than setRGB per pixel.
            final int w = src.getWidth( ), h = src.getHeight( );
            final BufferedImage out = new BufferedImage( w, h, type );
            final int[] from = ( (java.awt.image.DataBufferInt) src.getRaster( ).getDataBuffer( ) ).getData( );
            final int[] to = ( (java.awt.image.DataBufferInt) out.getRaster( ).getDataBuffer( ) ).getData( );
            final int stride = ( (java.awt.image.SinglePixelPackedSampleModel) src.getRaster( ).getSampleModel( ) ).getScanlineStride( );
            if( stride == w && from.length == w * h )
            {
                for( int y = 0; y < h; y++ )
                {
                    final int row = y * w;
                    for( int x = 0; x < w; x++ ) to[ row + w - 1 - x ] = from[ row + x ];
                }
                return out;
            }
        }
        final BufferedImage copy = new BufferedImage( src.getWidth( ), src.getHeight( ),
                                                      src.getType( ) == BufferedImage.TYPE_CUSTOM ? BufferedImage.TYPE_INT_ARGB : src.getType( ) );

        for( int y = 0; y < src.getHeight( ); ++y )
        {
            for( int x = 0; x < src.getWidth( ); ++x )
            {
                copy.setRGB( copy.getWidth( ) - x - 1, y, src.getRGB( x, y ) );
            }
        }
        return copy;
    }
    
    static BufferedImage premultiply( final BufferedImage source, final double opacity )
    {
        final BufferedImage returnImage = new BufferedImage( source.getWidth( ), source.getHeight( ),
                                                             source.getType( ) == BufferedImage.TYPE_CUSTOM ? BufferedImage.TYPE_INT_ARGB_PRE : source.getType( ) );

        // Direct ARGB bit manipulation instead of allocating a Color object (and a float[])
        // per pixel — for a 128x128 sprite that was ~16k short-lived objects per image load.
        for( int y = 0; y < source.getHeight( ); ++y )
        {
            for( int x = 0; x < source.getWidth( ); ++x )
            {
                int argb = source.getRGB( x, y );
                int a = (int)( ( ( argb >> 24 ) & 0xFF ) * opacity );
                int r = ( ( argb >> 16 ) & 0xFF ) * a / 255;
                int g = ( ( argb >>  8 ) & 0xFF ) * a / 255;
                int b = (   argb         & 0xFF ) * a / 255;
                returnImage.setRGB( x, y, ( a << 24 ) | ( r << 16 ) | ( g << 8 ) | b );
            }
        }

        return returnImage;
    }
    
    private static BufferedImage scale( final BufferedImage source, final double scaling, Filter filter )
    {
        int width = source.getWidth( );
        int height = source.getHeight( );
        BufferedImage workingImage = null;
        
        // apply hqx if applicable
        double effectiveScaling = scaling;
        if( filter == Filter.HQX && scaling > 1 )
        {
            int[] buffer;
            int[ ] rbgValues = source.getRGB( 0, 0, width, height, null, 0, width );

            if( scaling == 4 || scaling == 8 )
            {
                width *= 4;
                height *= 4;
                buffer = new int[ width * height ];
                Hqx_4x.hq4x_32_rb( rbgValues, buffer, width / 4, height / 4 );
                rbgValues = buffer;
                effectiveScaling = scaling > 4 ? 2 : 1;
            }
            else if( scaling == 3 || scaling == 6 )
            {
                width *= 3;
                height *= 3;
                buffer = new int[ width * height ];
                Hqx_3x.hq3x_32_rb( rbgValues, buffer, width / 3, height / 3 );
                rbgValues = buffer;
                effectiveScaling = scaling > 4 ? 2 : 1;
            }
            else if( scaling == 2 )
            {
                width *= 2;
                height *= 2;
                buffer = new int[ width * height ];
                Hqx_2x.hq2x_32_rb( rbgValues, buffer, width / 2, height / 2 );
                rbgValues = buffer;
                effectiveScaling = 1;
            }
            else
                filter = Filter.NEAREST_NEIGHBOUR;
        
            // if hqx is still on then apply the changes
            if( filter == Filter.HQX )
            {
                workingImage = new BufferedImage( (int)Math.round( width * effectiveScaling ), (int)Math.round( height * effectiveScaling ), BufferedImage.TYPE_INT_ARGB_PRE );
                int srcColIndex = 0;
                int srcRowIndex = 0;

                for( int y = 0; y < workingImage.getHeight( ); ++y )
                {
                    for( int x = 0; x < workingImage.getWidth( ); ++x )
                    {
                        workingImage.setRGB( x, y, rbgValues[ srcColIndex / (int)effectiveScaling ] );
                        ++srcColIndex;
                    }

                    // resets the srcColIndex to re-use the same indexes and stretch horizontally
                    ++srcRowIndex;
                    if( srcRowIndex != effectiveScaling )
                        srcColIndex -= workingImage.getWidth( );
                    else
                        srcRowIndex = 0;
                }
            }
        }
        
        width = (int)Math.round( width * effectiveScaling );
        height = (int)Math.round( height * effectiveScaling );

        final BufferedImage copy = new BufferedImage( width, height, BufferedImage.TYPE_INT_ARGB_PRE );

        Graphics2D g2d = copy.createGraphics( );
        Object renderHint = filter == Filter.BICUBIC
                ? RenderingHints.VALUE_INTERPOLATION_BICUBIC
                : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR;

        g2d.setRenderingHint( RenderingHints.KEY_INTERPOLATION, renderHint );
        g2d.drawImage( workingImage != null ? workingImage : source, 0, 0, width, height, null );
        
        g2d.dispose( );

        return copy;
    }
}
