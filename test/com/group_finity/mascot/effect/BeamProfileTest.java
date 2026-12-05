package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.image.BufferedImage;

/** Headless checks for non-default pack parameters and legacy compatibility. */
public final class BeamProfileTest {
    public static void main(String[] args) {
        BeamProfile p=new BeamProfile(100,12,1,10,30,10,"idle","charge","blast","rest");
        assert p.impactRadius()==63;
        assert p.effectTick(0,50)==0;
        assert p.effectTick(10,50)==26;
        assert p.effectTick(40,50)==43;
        assert p.effectTick(49,50)==47;
        for(int d=1;d<=100;d++) for(int t=0;t<d;t++)
            assert BeamProfile.DEFAULT.effectTick(t,d)==(int)((long)t*48/d): "legacy timing";
        assert p.expression(1).equals("idle");
        assert p.expression(12).equals("charge");
        assert p.expression(30).equals("blast");
        assert p.expression(46).equals("rest");
        assert BeamProfile.fixedColor("#F08020").equals(new Color(240,128,32));
        assert BeamProfile.fixedColor("Face")==null;
        var pose=new BeamProfile.RenderPose(-500,120,1.5,.75);
        assert pose.origin(false,-20,-40).equals(new java.awt.geom.Point2D.Double(-530,90));
        assert pose.origin(true,-20,-40).equals(new java.awt.geom.Point2D.Double(-470,90));
        BufferedImage im=new BufferedImage(900,700,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=im.createGraphics();
        BeamEffect.Frame f=new BeamEffect.Frame(250,350,650,350,1,30,Color.ORANGE,p);
        BeamEffect.paint(g,f);g.dispose();
        assert (im.getRGB(450,350)>>>24)>200;
        assert (im.getRGB(450,354)>>>24)>180 : "custom thickness";
        assert (im.getRGB(710,350)>>>24)==255 : "opaque cap coverage";
        BeamProfile large=new BeamProfile(250,20,200,26,17,5,"DEFAULT","DEFAULT","DEFAULT","DEFAULT");
        assert new BeamEffect.Frame(0,0,100,0,1,30,Color.RED,large).bounds().contains(300,0);
        System.out.println("BeamProfileTest passed");
    }
}
