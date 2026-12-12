package com.group_finity.mascot.effect;

import java.awt.*;
import java.awt.geom.*;

/** Stateless screen-coordinate geometry and artwork for a Zoltraak-style beam. */
public final class BeamEffect {
    private BeamEffect() { }
    public static final int CHARGE_TICKS = 26, END_TICKS = 43, TOTAL_TICKS = 48;

    public record Frame(double x, double y, double tx, double ty, double scale, int tick, Color visorColor, BeamProfile profile, String style) {
        public Frame(double x, double y, double tx, double ty, double scale, int tick, Color visorColor, BeamProfile profile) {
            this(x, y, tx, ty, scale, tick, visorColor, profile, "");
        }
        // Preserve the original Zoltraak API and appearance.
        public Frame(double x, double y, double tx, double ty, double scale, int tick) {
            this(x, y, tx, ty, scale, tick, null, BeamProfile.DEFAULT, "");
        }
        public Frame(double x, double y, double tx, double ty, double scale, int tick, Color visorColor) {
            this(x,y,tx,ty,scale,tick,visorColor,BeamProfile.DEFAULT,"");
        }
        public Frame {
            if(profile==null) profile=BeamProfile.DEFAULT;
            if(style==null) style="";
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(tx) || !Double.isFinite(ty)
                    || !Double.isFinite(scale) || scale <= 0) throw new IllegalArgumentException("Invalid beam geometry");
        }
        public Rectangle bounds() {
            int pad = (int)Math.ceil((visorColor==null ? 100 : profile.padding()) * scale + 8);
            int left = (int)Math.floor(Math.min(x, tx)) - pad;
            int top = (int)Math.floor(Math.min(y, ty)) - pad;
            return new Rectangle(left, top, (int)Math.ceil(Math.max(x, tx)) + pad - left + 1,
                    (int)Math.ceil(Math.max(y, ty)) + pad - top + 1);
        }
    }

    public static double shaftOpacity(boolean visor, int age) {
        if (age < 0 || age >= END_TICKS - CHARGE_TICKS) return 0;
        if (age < 11) return 1;
        return visor ? Math.max(.12, 1 - (age - 11) * .16) : Math.max(.25, 1 - (age - 11) * .24);
    }

    public static double contactOpacity(boolean visor, int age) {
        if (age < 0) return 0;
        int fireTicks = END_TICKS - CHARGE_TICKS;
        if (!visor) return Math.max(0, 1 - age / (double) fireTicks);
        int fadeTicks = TOTAL_TICKS - END_TICKS - 1;
        return Math.max(0, Math.min(1, (fireTicks + fadeTicks - age) / (double) fadeTicks));
    }

    private static Color color(int r, int g, int b, double a) {
        return new Color(r, g, b, (int)Math.round(255 * Math.max(0, Math.min(1, a))));
    }
    private static void line(Graphics2D g, double x, double y, double x2, double y2, double w, Color c) {
        g.setColor(c); g.setStroke(new BasicStroke((float)Math.max(.2,w), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(x,y,x2,y2));
    }
    private static void ring(Graphics2D g, double x,double y,double rx,double ry,double w,Color c) {
        g.setColor(c);g.setStroke(new BasicStroke((float)Math.max(.2,w)));
        g.draw(new Ellipse2D.Double(x-rx,y-ry,2*rx,2*ry));
    }
    private static void disc(Graphics2D g,double x,double y,double r,Color c) {
        if(r<=0) return;
        g.setColor(c);g.fill(new Ellipse2D.Double(x-r,y-r,2*r,2*r));
    }
    private static void halo(Graphics2D g,double x,double y,double r,double a) {
        if(r<=0 || a<=0) return;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x,y),(float)r,
                new float[]{0,.35f,1},new Color[]{color(245,255,255,a),color(91,180,255,a*.62),color(42,120,255,0)}));
        g.fill(new Ellipse2D.Double(x-r,y-r,2*r,2*r));
    }
    private static void sigil(Graphics2D g,double x,double r,double a,double phase) {
        if(r<1 || a<=0) return;
        double rx=r*.65;
        // Soft layered strokes, then a crisp white-blue core.
        for (int i=4;i>=1;i--) ring(g,x,0,rx,r,i*2.4,color(65,158,255,a*.055));
        Color blue=color(200,237,255,a*.95),white=color(249,255,255,a);
        ring(g,x,0,rx,r,1.7,white);ring(g,x,0,rx*.93,r*.93,.8,blue);
        ring(g,x,0,rx*.81,r*.81,1.1,blue);ring(g,x,0,rx*.72,r*.72,.6,blue);
        double[] px=new double[6],py=new double[6];
        for(int i=0;i<6;i++) {double t=i*Math.PI/3-Math.PI/2+phase;px[i]=x+rx*.67*Math.cos(t);py[i]=r*.67*Math.sin(t);}
        for(int i=0;i<6;i++) {
            int j=(i+2)%6;line(g,px[i],py[i],px[j],py[j],1.1,blue);
            ring(g,px[i],py[i],r*.105,r*.14,1.25,white);
            ring(g,px[i],py[i],r*.072,r*.10,.6,blue);
        }
        ring(g,x,0,rx*.17,r*.17,1.5,white);
        for(int i=0;i<66;i++) {double t=i*Math.PI*2/66;double f=i%3==0?.95:.91;
            line(g,x+rx*.865*Math.cos(t),r*.865*Math.sin(t),x+rx*f*Math.cos(t+.013),r*f*Math.sin(t+.013),.7,blue);}
    }
    private static void beam(Graphics2D g,double length,double w,double a) {
        if(length<=0 || w<=0 || a<=0) return;
        // Butt caps make the beam terminate at the requested screen coordinate.
        for(int i=4;i>=1;i--) {
            g.setStroke(new BasicStroke((float)(w+i*5),BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
            g.setColor(color(71,160,255,a*.075));g.draw(new Line2D.Double(0,0,length,0));
        }
        g.setStroke(new BasicStroke((float)(w+3),BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
        g.setColor(color(124,210,255,a*.95));g.draw(new Line2D.Double(0,0,length,0));
        g.setStroke(new BasicStroke((float)w,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
        g.setColor(color(249,255,255,a));g.draw(new Line2D.Double(0,0,length,0));
    }
    private static void impact(Graphics2D g,double x,int age) {
        if(age<0 || age>17) return;
        double p=age/17.0, a=contactOpacity(false,age), r=8+52*p;
        // Expanding surface-facing shockwave; fragments spray back along the incoming ray.
        halo(g,x,0,25+25*p,.88*a);
        ring(g,x,0,r*.30,r,2.4*(1-.6*p),color(175,231,255,a*.9));
        if(age>2) ring(g,x,0,r*.20,r*.68,1.2,color(232,251,255,a*.65));
        for(int i=0;i<18;i++) {
            double t=Math.PI*.54+(Math.PI*.92)*i/17.0;
            double speed= .55+((i*37)%13)/16.0;
            double d=(9+65*p)*speed;
            double xx=x+Math.cos(t)*d, yy=Math.sin(t)*d;
            double tail=5+9*a;
            line(g,xx-Math.cos(t)*tail,yy-Math.sin(t)*tail,xx,yy,1+1.3*a,color(215,247,255,a));
            disc(g,xx,yy,1.4*a,color(255,255,255,a));
        }
        if(age<5) {halo(g,x,0,38,.95*(1-age/5.0));disc(g,x,0,8+age*1.5,color(255,255,255,.95-age*.1));}
    }
    public static void paint(Graphics2D original, Frame f) {
        if(f.tick<4 || f.tick>=TOTAL_TICKS) return;
        Graphics2D g=(Graphics2D)original.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(f.x,f.y);
            double dx=f.tx-f.x,dy=f.ty-f.y;
            g.rotate(Math.atan2(dy,dx));g.scale(f.scale,f.scale);
            double len=Math.hypot(dx,dy)/f.scale;
            if(len<.5) return;
            if(f.visorColor()!=null && f.style().startsWith("Wavy")) {
                WavyBeamStyle.paint(g,len,f.tick(),f.visorColor(),f.profile(),f.style().equals("WavySky"));
                return;
            }
            if(f.visorColor()!=null && f.style().startsWith("Lightning")) {
                LightningBeamStyle.paint(g,len,f.tick(),f.visorColor(),Math.atan2(dy,dx),f.profile(),f.style().equals("LightningSky"));
                return;
            }
            if(f.visorColor()!=null) {
                VisorBeamStyle.paint(g,len,f.tick(),f.visorColor(),Math.atan2(dy,dx),f.profile());
                return;
            }
            double center=Math.min(36,len*.6), radius;
            int t=f.tick;
            if(t<6) radius=7;
            else if(t<9) radius=27;
            else if(t<12) radius=53;
            else radius=70;
            double opacity=t<31?1:Math.max(0,1-(t-31)/12.0);
            sigil(g,center,radius,opacity,t*.009);
            if(t>=18 && t<CHARGE_TICKS) {
                double r=t<21?10:t<24?25:39;
                halo(g,center,0,r*1.65,.95);disc(g,center,0,r,color(117,204,255,.92));
                disc(g,center,0,r*.77,color(249,255,255,1));
            }
            if(t>=CHARGE_TICKS && t<END_TICKS) {
                int age=t-CHARGE_TICKS;
                double width=age<2?30:age<4?19:age<8?11:age<12?7:3;
                double alpha=shaftOpacity(false,age);
                beam(g,len,width,alpha);
                if(age<2) {
                    halo(g,center,0,76,.88);disc(g,center,0,34,color(252,255,255,.96));
                    for(int i=0;i<12;i++) {double a=i*Math.PI/6;line(g,center,0,center+Math.cos(a)*65,Math.sin(a)*50,1.6,color(235,252,255,.8));}
                }
            }
            if(t>=CHARGE_TICKS) impact(g,len,t-CHARGE_TICKS);
        } finally {g.dispose();}
    }
}
