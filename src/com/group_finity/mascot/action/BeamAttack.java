package com.group_finity.mascot.action;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.effect.BeamEffect;
import com.group_finity.mascot.effect.BeamOverlay;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

/** Embedded action: play the caster animation while an independent beam aims at a locked point.
 * BeamOriginX/Y are offsets from the unscaled, LEFT-facing image anchor to the staff tip.
 * BeamTarget: Cursor, Mascot (nearest other visible mascot, else Edge), or Edge (current monitor).
 */
public final class BeamAttack extends Animate {
    private BeamOverlay overlay;
    private Point target;
    private boolean right;
    private double originX,originY;
    private boolean visorStyle;
    private boolean visorEdgeTarget;
    private int visorTick=-1, visorColorStep;

    /** A cast owns its expression and its captured palette step only while active. */
    @Override public String getFaceExpressionOverride() {
        return visorStyle && visorTick>=0
            ? com.group_finity.mascot.effect.VisorBeamStyle.expression(visorTick)
            : super.getFaceExpressionOverride();
    }
    public int getVisorColorStepOverride() {
        return visorStyle && visorTick>=0 ? visorColorStep : -1;
    }
    public BeamAttack(ResourceBundle schema,List<Animation> animations,VariableMap variables){super(schema,animations,variables);}
    @Override public void init(Mascot mascot)throws VariableException{
        clearEffect();visorTick=-1;super.init(mascot);
        visorStyle="Visor".equalsIgnoreCase(eval("BeamStyle",String.class,"Zoltraak"));
        // Latch the exact palette used by the last rendered face, including auto reactions.
        visorColorStep=mascot.getLastRenderedFaceColorStep();
        originX=eval("BeamOriginX",Number.class,-80).doubleValue();
        originY=eval("BeamOriginY",Number.class,-75).doubleValue();
        String mode=eval("BeamTarget",String.class,"Cursor").toLowerCase(Locale.ROOT);
        Point anchor=mascot.getAnchor();right=mascot.isLookRight();
        target=null;
        if("cursor".equals(mode))target=new Point(getEnvironment().getCursor().getX(),getEnvironment().getCursor().getY());
        else if("mascot".equals(mode)&&mascot.getManager()!=null){
            double best=Double.POSITIVE_INFINITY;
            for(Mascot candidate:mascot.getManager().getMascotList()){
                if(candidate==mascot||candidate.isDisposed()||candidate.getImage()==null)continue;
                Rectangle b=candidate.getBounds();Point p=new Point((int)b.getCenterX(),(int)b.getCenterY());
                double d=p.distanceSq(anchor);if(d<best){best=d;target=p;}
            }
        }
        if(target!=null&&target.x!=anchor.x)right=target.x>anchor.x;
        visorEdgeTarget=visorStyle && target==null;
        if(target==null){
            Rectangle screen=getEnvironment().getWorkArea().toRectangle();
            for(Area a:getEnvironment().getComplexScreen().getAreas()){
                Rectangle r=a.toRectangle();if(r.contains(anchor.x,anchor.y-1)){screen=r;break;}
            }
            target=new Point(right?screen.x+screen.width-1:screen.x,
                    Math.max(screen.y,Math.min(screen.y+screen.height-1,(int)Math.round(anchor.y+originY*mascot.statScale()))));
        }
        // Visor casts change facing on their first animated tick, not at init.
        if(!visorStyle)mascot.setLookRight(right);
        overlay=new BeamOverlay();
    }
    @Override public boolean hasNext()throws VariableException{
        boolean result=super.hasNext();if(!result){visorTick=-1;clearEffect();}return result;
    }
    @Override protected void tick()throws LostGroundException,VariableException{
        try{
            Mascot m=getMascot();m.setLookRight(right);super.tick();
            int time=getTime();Animation a=getAnimation();
            // Normalize any authored pose durations onto the effect timeline.
            int fxTick=Math.min(BeamEffect.TOTAL_TICKS-1,(int)((long)time*BeamEffect.TOTAL_TICKS/Math.max(1,a.getDuration())));
            if(visorStyle)visorTick=fxTick;
            if(fxTick<(visorStyle?BeamEffect.CHARGE_TICKS:4)||fxTick>=BeamEffect.TOTAL_TICKS-1){if(fxTick>=BeamEffect.TOTAL_TICKS-1)clearEffect();return;}
            if(overlay==null||overlay.isClosed())return;
            Point anchor=m.getAnchor();double s=m.statScale();
            if(!Double.isFinite(s)||s<=0)return;
            double x=anchor.x+(right?-originX:originX)*s,y=anchor.y+originY*s;
            // A standing visor cast holds the same sprite throughout charge and fire.
            // Use the last drawn bounds: this matches the actual rounded/cached render scale.
            double targetY=target.y;
            if(visorStyle){
                Rectangle drawn=m.getLastRenderedBeamBounds();
                if(drawn.width>0 && drawn.height>0){
                    java.awt.geom.Point2D.Double muzzle=com.group_finity.mascot.effect.VisorBeamStyle.origin(drawn,right,originX,originY);
                    x=muzzle.x;y=muzzle.y;s=drawn.width/128.0;
                }
                if(visorEdgeTarget)targetY=y;
            }
            overlay.offer(visorStyle
                ? new BeamEffect.Frame(x,y,target.x,targetY,s,fxTick,
                    com.group_finity.mascot.image.DynamicFace.heatColor(visorColorStep))
                : new BeamEffect.Frame(x,y,target.x,target.y,s,fxTick));
        }catch(LostGroundException|VariableException|RuntimeException e){visorTick=-1;clearEffect();throw e;}
    }
    private void clearEffect(){if(overlay!=null){overlay.close();overlay=null;}}
}
