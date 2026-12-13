package com.group_finity.mascot;

import com.group_finity.mascot.image.SpriteTint;
import java.awt.image.BufferedImage;
import java.util.Map;

/** Grey orb and ring bases are tinted at load time. */
public final class SpriteTintTest
{
    public static void main( String[] args )
    {
        SpriteTint.setColors( Map.of( "Fire", "#F08030" ) );
        var orb = SpriteTint.virtual( "orb_fire_1" );
        assert orb != null && orb.getWidth() > 0 : "type orb is tinted from the grey base";
        assert SpriteTint.virtual( "orb_unknown_1" ) == null : "unknown type has no tint";
        assert SpriteTint.virtual( "orb_xff0000_2" ) != null : "explicit colour";
        assert SpriteTint.virtual( "ring_fire_5" ) != null : "rings tint too";
        var grey = new BufferedImage( 3, 1, BufferedImage.TYPE_INT_ARGB );
        grey.setRGB( 0, 0, 0xFF404040 ); grey.setRGB( 1, 0, 0xFF808080 ); grey.setRGB( 2, 0, 0xFFFFFFFF );
        var out = SpriteTint.tint( grey, 0xFF0000 );
        assert ( out.getRGB( 1, 0 ) >> 16 & 255 ) > 200 && ( out.getRGB( 1, 0 ) & 255 ) < 20 : "the typical pixel becomes the colour";
        assert out.getRGB( 0, 0 ) >> 16 < 200 : "darker pixels shade down";
        assert ( out.getRGB( 2, 0 ) & 255 ) > 200 : "highlights go towards white";
    }
}
