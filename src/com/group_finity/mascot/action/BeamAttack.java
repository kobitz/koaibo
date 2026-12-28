package com.group_finity.mascot.action;

import com.group_finity.mascot.BattleMath;
import com.group_finity.mascot.ForcedInteractions;
import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.effect.BeamEffect;
import com.group_finity.mascot.effect.BeamOverlay;
import com.group_finity.mascot.effect.BeamProfile;
import java.awt.Color;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.exception.LostGroundException;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
    private boolean visorStyle, lightning, wavy, fromSky;
    private int skyY;
    private boolean visorEdgeTarget;
    private int visorTick=-1, visorColorStep;
    private BeamProfile profile=BeamProfile.DEFAULT;
    private Color fixedColor, castFaceColor;
    private ForcedInteractions.Effect hitEffect;
    private String hitBehavior;
    private boolean hitImpactOnly;
    private int hitDamage = 1;
    private BattleMath.Move hitMove = ForcedInteractions.FLAT_MOVE;
    private Set<Integer> hitTargets;

    /** A cast owns its expression and its captured palette step only while active. */
    @Override public String getFaceExpressionOverride() {
        if(visorStyle && visorTick>=0) {
            String id=com.group_finity.mascot.image.DynamicFace.normalizeExpressionId(profile.expression(visorTick));
            if(id!=null) return id;
        }
        return super.getFaceExpressionOverride();
    }
    public int getVisorColorStepOverride() {
        return visorStyle && visorTick>=0 ? visorColorStep : -1;
    }
    public Color getVisorFaceColorOverride() {
        return visorStyle && visorTick>=0 ? castFaceColor : null;
    }
    public BeamAttack(ResourceBundle schema,List<Animation> animations,VariableMap variables){super(schema,animations,variables);}
    @Override public void init(Mascot mascot)throws VariableException{
        clearEffect();visorTick=-1;super.init(mascot);
        String styleName=eval("BeamStyle",String.class,"Zoltraak");
        visorStyle="Visor".equalsIgnoreCase(styleName);
        lightning="Lightning".equalsIgnoreCase(styleName);
        wavy="Wavy".equalsIgnoreCase(styleName);
        fromSky="Sky".equalsIgnoreCase(eval("BeamOrigin",String.class,"Caster"));
        String effect = eval("BeamHitEffect", String.class, "");
        if (mascot.isMenuMoveCast()) effect = eval("BeamMoveHitEffect", String.class, effect);
        hitEffect = ForcedInteractions.Effect.parse(effect);
        if (hitEffect == ForcedInteractions.Effect.Carry) hitEffect = null;
        hitBehavior=eval("BeamHitBehavior",String.class,"");
        hitDamage=eval("BeamHitDamage",Number.class,1).intValue();
        hitMove=new BattleMath.Move(eval("BeamHitPower",Number.class,0).intValue(),eval("BeamHitType",String.class,""),
            eval("BeamHitAccuracy",Number.class,100).intValue(),
            "Special".equalsIgnoreCase(eval("BeamHitCategory",String.class,"")),
            com.group_finity.mascot.MoveEffect.parse(eval("BeamHitEffects",String.class,"")),
            "Status".equalsIgnoreCase(eval("BeamHitCategory",String.class,"")));
        hitMove = withKnockback(hitMove, "BeamHit", hitEffect);
        hitImpactOnly="Impact".equalsIgnoreCase(eval("BeamHitZone",String.class,"Beam").trim());
        hitTargets=hitEffect == null ? null : new HashSet<>();
        // Latch the exact palette used by the last rendered face, including auto reactions.
        visorColorStep=mascot.getLastRenderedFaceColorStep();
        castFaceColor=mascot.getLastRenderedFaceColor();
        var authored=getFaceColorOverride();
        if(authored!=null) castFaceColor=mascot.resolveFaceColorForCast(authored);
        profile=new BeamProfile(
            eval("BeamAperture",Number.class,62).doubleValue(),
            eval("BeamThickness",Number.class,5).doubleValue(),
            eval("BeamImpactRadius",Number.class,0).doubleValue(),
            eval("BeamChargeTicks",Number.class,26).intValue(),
            eval("BeamFireTicks",Number.class,17).intValue(),
            eval("BeamFadeTicks",Number.class,5).intValue(),
            eval("BeamExpressionDim",String.class,"visor_beam_dim"),
            eval("BeamExpressionCharge",String.class,"visor_beam_charge"),
            eval("BeamExpressionFire",String.class,"visor_beam_fire"),
            eval("BeamExpressionRecover",String.class,"NEUTRAL"));
        fixedColor=BeamProfile.fixedColor(eval("BeamColor",String.class,"Face"));
        originX=eval("BeamOriginX",Number.class,-80).doubleValue();
        originY=eval("BeamOriginY",Number.class,-75).doubleValue();
        String mode=eval("BeamTarget",String.class,"Cursor").toLowerCase(Locale.ROOT);
        Point anchor=mascot.getAnchor();right=mascot.isLookRight();
        target=mascot.getMenuMoveTarget();
        if (target == null && mascot.isMenuMoveCast() && mascot.getUserData("MoveTarget") instanceof Point aim)
            target = new Point(aim);
        if(target==null && "cursor".equals(mode))target=new Point(getEnvironment().getCursor().getX(),getEnvironment().getCursor().getY());
        else if(target==null && "mascot".equals(mode)&&mascot.getManager()!=null){
            double best=Double.POSITIVE_INFINITY;
            for(Mascot candidate:mascot.getManager().getMascotList()){
                if(candidate==mascot||candidate.isDisposed()||candidate.getImage()==null)continue;
                Rectangle bounds = hitEffect == null ? candidate.getBounds() : candidate.getInteractionBounds();
                if (bounds == null) continue;
                Point p = new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());
                double d=p.distanceSq(anchor);if(d<best){best=d;target=p;}
            }
        }
        if(target!=null&&target.x!=anchor.x)right=target.x>anchor.x;
        visorEdgeTarget=visorStyle && target==null;
        if(fromSky && target!=null){
            Rectangle screen=getEnvironment().getWorkArea().toRectangle();
            for(Area a:getEnvironment().getComplexScreen().getAreas()){
                Rectangle r=a.toRectangle();if(r.contains(target.x,target.y)){screen=r;break;}
            }
            skyY=screen.y;
        }else fromSky=false;
        if(target==null){
            Rectangle screen=getEnvironment().getWorkArea().toRectangle();
            for(Area a:getEnvironment().getComplexScreen().getAreas()){
                Rectangle r=a.toRectangle();if(r.contains(anchor.x,anchor.y-1)){screen=r;break;}
            }
            target=new Point(right?screen.x+screen.width-1:screen.x,
                    Math.max(screen.y,Math.min(screen.y+screen.height-1,(int)Math.round(anchor.y+originY*mascot.statScale()))));
        }
        // Visor casts change facing on their first animated tick, not at init.
        if(!visorStyle&&!fromSky)mascot.setLookRight(right);
        overlay=new BeamOverlay();
        mascot.setBeamOverlay(overlay);
    }
    @Override public boolean hasNext()throws VariableException{
        boolean result=super.hasNext();if(!result){visorTick=-1;clearEffect();}return result;
    }
    @Override protected void tick()throws LostGroundException,VariableException{
        try{
            Mascot m=getMascot();m.setLookRight(right);super.tick();
            int time=getTime();Animation a=getAnimation();
            // Normalize any authored pose durations onto the effect timeline.
            int fxTick=profile.effectTick(time,a.getDuration());
            if(visorStyle)visorTick=fxTick;
            if(fxTick<(visorStyle?BeamEffect.CHARGE_TICKS:4)||fxTick>=BeamEffect.TOTAL_TICKS-1){if(fxTick>=BeamEffect.TOTAL_TICKS-1)clearEffect();return;}
            if(overlay==null||overlay.isClosed())return;
            Point anchor=m.getAnchor();double s=m.statScale();
            if(!Double.isFinite(s)||s<=0)return;
            double x=anchor.x+(right?-originX:originX)*s,y=anchor.y+originY*s;
            // Follow the actual displayed pose and scale, including non-square frames
            // and non-central anchors. No character-specific source dimensions.
            double targetY=target.y;
            if(visorStyle){
                BeamProfile.RenderPose pose=m.getLastRenderedBeamPose();
                java.awt.geom.Point2D.Double muzzle=pose.origin(right,originX,originY);
                x=muzzle.x;y=muzzle.y;s=pose.scaleX();
                if(visorEdgeTarget)targetY=y;
            }
            if(fromSky){x=target.x;y=Math.min(skyY,target.y-1);}
            BeamEffect.Frame frame = lightning || wavy
                ? new BeamEffect.Frame(x,y,target.x,target.y,s,fxTick,fixedColor!=null?fixedColor:new Color(lightning?0xF8D030:0x6890F0),profile,
                    (lightning?"Lightning":"Wavy")+(fromSky?"Sky":""))
                : visorStyle
                ? new BeamEffect.Frame(x,y,target.x,targetY,s,fxTick,
                    fixedColor!=null ? fixedColor : castFaceColor,profile)
                : new BeamEffect.Frame(x,y,target.x,target.y,s,fxTick);
            overlay.offer(frame);
            if (hitEffect != null && fxTick >= BeamEffect.CHARGE_TICKS && fxTick < BeamEffect.END_TICKS
                    && m.getManager() != null)
                m.getManager().getForcedInteractions().queueBeam(m, frame, hitEffect, hitBehavior, hitTargets, hitImpactOnly, hitDamage, hitMove);
        }catch(LostGroundException|VariableException|RuntimeException e){visorTick=-1;clearEffect();throw e;}
    }
    private void clearEffect(){if(overlay!=null){overlay.close();overlay=null;}}
}
