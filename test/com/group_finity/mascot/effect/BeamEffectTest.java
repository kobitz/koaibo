package com.group_finity.mascot.effect;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Headless regression test: negative virtual screen coordinates, both directions,
 * diagonal target, fixed endpoint and transparent recovery. Run with java -ea. */
public final class BeamEffectTest {
    public static void main(String[] args)throws Exception{
        double[][] points={{220,150,25,150},{25,150,220,150},{-800,100,-400,-120},{160,240,20,30},{20,20,20,20}};
        for(double[] p:points){
            BeamEffect.Frame f=new BeamEffect.Frame(p[0],p[1],p[2],p[3],1,BeamEffect.CHARGE_TICKS+4);
            Rectangle b=f.bounds(); assert b.contains(p[0],p[1]);assert b.contains(p[2],p[3]);
            BufferedImage im=new BufferedImage(b.width,b.height,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=im.createGraphics();g.translate(-b.x,-b.y);BeamEffect.paint(g,f);g.dispose();
            if(p[0]!=p[2]||p[1]!=p[3]){
                int mx=(int)Math.round((p[0]+p[2])/2)-b.x,my=(int)Math.round((p[1]+p[3])/2)-b.y;
                assert (im.getRGB(mx,my)>>>24)>190 : "missing beam core";
                int ex=(int)Math.round(p[2])-b.x,ey=(int)Math.round(p[3])-b.y;
                assert (im.getRGB(ex,ey)>>>24)>0 : "missing impact";
            }
            assert (im.getRGB(0,0)>>>24)==0 : "background not transparent";
        }
        for(int tick:new int[]{0,48}) {
            BufferedImage im=new BufferedImage(500,300,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=im.createGraphics();BeamEffect.paint(g,new BeamEffect.Frame(300,160,40,80,1,tick));g.dispose();
            for(int y=0;y<300;y++)for(int x=0;x<500;x++)assert im.getRGB(x,y)==0;
        }
        // Optional preview frames from the exact production renderer.
        if(args.length>0){File dir=new File(args[0]);dir.mkdirs();for(int t=0;t<48;t++){
            BufferedImage im=new BufferedImage(800,380,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=im.createGraphics();BeamEffect.paint(g,new BeamEffect.Frame(608,247,90,92,1,t));g.dispose();
            ImageIO.write(im,"png",new File(dir,String.format("%02d.png",t)));
        }}
        System.out.println("BeamEffectTest passed");
    }
}
