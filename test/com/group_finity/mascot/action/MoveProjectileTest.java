package com.group_finity.mascot.action;

import java.awt.image.BufferedImage;
import java.util.List;

/** The tail composite: smaller segments trail behind the head, away from the direction of travel. */
public final class MoveProjectileTest
{
    public static void main( String[] args )
    {
        var head = new BufferedImage( 20, 20, BufferedImage.TYPE_INT_ARGB );
        var seg = new BufferedImage( 20, 20, BufferedImage.TYPE_INT_ARGB );
        for( int x = 0; x < 20; x++ ) for( int y = 0; y < 20; y++ ) { head.setRGB( x, y, 0xFFFF0000 ); seg.setRGB( x, y, 0xFF00FF00 ); }
        var right = MoveProjectile.compose( head, List.of( seg ), 0, 4, 1, 0 );
        assert right.image().getWidth() > 20 && right.image().getHeight() >= 20 : "tail widens the image";
        assert right.origin().x > 10 : "moving right: the tail extends to the left of the head";
        var up = MoveProjectile.compose( head, List.of( seg ), 0, 4, 0, -1 );
        assert up.image().getHeight() > 20 && up.origin().y < up.image().getHeight() - 10 : "moving up: the tail extends below the head";
        var none = MoveProjectile.compose( head, List.of( seg ), 0, 0, 1, 0 );
        assert none.image().getWidth() <= 22 : "no segments leaves the head alone";
    }
}
