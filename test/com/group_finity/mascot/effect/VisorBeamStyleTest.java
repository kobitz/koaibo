package com.group_finity.mascot.effect;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;
public final class VisorBeamStyleTest {
    static BufferedImage render(double angle,int tick,Color color,double scale) {
        BufferedImage img=new BufferedImage(800,800,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=img.createGraphics();
        BeamEffect.paint(g,new BeamEffect.Frame(400,400,400+300*Math.cos(angle),400+300*Math.sin(angle),scale,tick,color));
        g.dispose();return img;
    }
    static int count(BufferedImage im,double angle){
        int n=0; double x=400+150*Math.cos(angle),y=400+150*Math.sin(angle);
        for(int d=-90;d<=90;d++){
            int px=(int)Math.round(x-d*Math.sin(angle)),py=(int)Math.round(y+d*Math.cos(angle));
            if((im.getRGB(px,py)>>>24)>180)n++;
        }return n;
    }
    public static void main(String[] args)throws Exception {
        Color red=new Color(255,64,64),green=new Color(77,225,122);
        for(Color c:new Color[]{red,green}) for(double angle:new double[]{0,Math.PI/6,Math.PI/3,Math.PI/2,Math.PI,-Math.PI/4,Math.PI*3/4}){
            BufferedImage shot=render(angle,30,c,1);
            int width=count(shot,angle);double expected=62*Math.abs(Math.sin(angle))+VisorBeamStyle.MIN_THICKNESS;
            assert Math.abs(width-expected)<=4 : "wrong projected width: "+width+" at "+angle;
            Color pixel=new Color(shot.getRGB((int)Math.round(400+150*Math.cos(angle)),(int)Math.round(400+150*Math.sin(angle))),true);
            assert pixel.getAlpha()>200;
            assert c==red?pixel.getRed()>pixel.getGreen():pixel.getGreen()>pixel.getRed();
            // Rotate the local aperture back into screen coordinates: both caps are horizontal.
            PathIterator it=VisorBeamStyle.aperture(300,angle,62).getPathIterator(AffineTransform.getRotateInstance(angle));
            double[] coords=new double[6];it.currentSegment(coords);double startY=coords[1];it.next();it.currentSegment(coords);
            assert Math.abs(coords[1]-startY)<1e-8;
            it.next();it.currentSegment(coords);double endY=coords[1];it.next();it.currentSegment(coords);
            assert Math.abs(coords[1]-endY)<1e-8;
        }
        // The round impact is constant-sized and completely masks the cap.
        // Compare the composite against an impact-only raster in the cap region.
        for(double scale:new double[]{.5,1,1.5,2}) for(double angle:new double[]{0,Math.PI/6,Math.PI/2,Math.PI,-Math.PI/2,-Math.PI/4}) {
            for(int tick:new int[]{26,30,42}) {
                BufferedImage actual=render(angle,tick,red,scale);
                BufferedImage isolated=new BufferedImage(800,800,BufferedImage.TYPE_INT_ARGB);
                double tx=400+300*Math.cos(angle),ty=400+300*Math.sin(angle);
                Graphics2D g=isolated.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.translate(tx,ty);g.rotate(angle);g.scale(scale,scale);
                VisorBeamStyle.impact(g,0,tick-BeamEffect.CHARGE_TICKS,red);g.dispose();
                // The complete horizontal cap lies inside the opaque sphere.
                for(double d:new double[]{-31,-15,0,15,31}) {
                    int x=(int)Math.round(tx+d*scale),y=(int)Math.round(ty);
                    assert (isolated.getRGB(x,y)>>>24)==255 : "impact cap not opaque";
                    assert actual.getRGB(x,y)==isolated.getRGB(x,y) : "beam tip visible under impact";
                }
                // Check cardinal radius at every firing angle, away from AA edge.
                for(double phi:new double[]{0,Math.PI/2,Math.PI,3*Math.PI/2}) {
                    int x=(int)Math.round(tx+34*scale*Math.cos(phi)),y=(int)Math.round(ty+34*scale*Math.sin(phi));
                    assert (isolated.getRGB(x,y)>>>24)>=250 : "impact too small";
                }
            }
        }
        assert count(render(0,30,red,1),0)>=5;
        assert (render(0,44,red,1).getRGB(700,400)>>>24)>0 : "missing impact fade";
        assert (render(0,44,red,1).getRGB(550,400)>>>24)==0 : "beam outlasted fire";
        for(int tick:new int[]{20,47}){
            BufferedImage im=render(.5,tick,red,1);
            for(int y=0;y<800;y++)for(int x=0;x<800;x++)assert im.getRGB(x,y)==0;
        }
        BeamProfile.RenderPose pose=new BeamProfile.RenderPose(-68,264,.5,.5);
        Point2D.Double left=pose.origin(false,-14,-38),right=pose.origin(true,-14,-38);
        assert left.x==-75 && right.x==-61 && left.y==245 && right.y==245;
        assert count(render(Math.PI/2,30,red,.5),Math.PI/2)>=29;
        assert VisorBeamStyle.expression(26).equals("visor_beam_fire");
        assert VisorBeamStyle.expression(46).equals("NEUTRAL");
        assert new BeamEffect.Frame(0,0,1,1,1,30).visorColor()==null;
        if(args.length>0){File dir=new File(args[0]);dir.mkdirs();int i=0;for(double a:new double[]{0,-Math.PI/6,-Math.PI/3,-Math.PI/2})ImageIO.write(render(a,30,red,1),"png",new File(dir,"angle"+(i++)+".png"));}
        System.out.println("VisorBeamStyleTest passed");
    }
}
