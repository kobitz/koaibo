package com.group_finity.mascot.action;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.animation.Animation;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.exception.VariableException;
import com.group_finity.mascot.script.VariableMap;
import com.group_finity.mascot.shop.LegacyPack;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

import static com.group_finity.mascot.shop.LegacyPack.*;

/** Per-instance transition state. The graph is shared, poses and velocities come from the editor XML. */
public final class LegacyMotion extends ActionBase {
    private LegacyPack graph;
    private String key, type;
    private volatile String next;
    private Map<?,?> spec;
    private List<Map<?,?>> borders, finish, timers;
    private int[] deadlines;
    private int limit;
    private double vx, vy;
    private boolean airborne;

    public LegacyMotion(ResourceBundle schema, List<Animation> animations, VariableMap context) {
        super(schema,animations,context);
    }

    public String nextName() { return next; }

    private static int ticks(Object range) {
        if (range instanceof Number n) return number(n,0,10000000);
        if (range instanceof Map<?,?> m) {
            int min = number(m.get("minTicks"),0,10000000);
            return ThreadLocalRandom.current().nextInt(min,number(m.get("maxTicks"),min,10000000)+1);
        }
        return Integer.MAX_VALUE;
    }

    @Override public void init(Mascot mascot) throws VariableException {
        super.init(mascot);
        graph = mascot.getConfiguration().legacyPack();
        key = eval("LegacyKey",String.class,"fall");
        spec = graph.animation(key);
        type = String.valueOf(spec.get("type"));
        face(spec.get("direction"));
        borders = rows(spec.get("borderTransitions"));
        var auto = spec.get("auto") instanceof Map<?,?> a ? a : Map.of();
        finish = rows(auto.get("onFinish"));
        timers = rows(auto.get("onTimer"));
        limit = ticks(auto.get("maxDurationTicks"));
        deadlines = new int[timers.size()];
        for (int i=0;i<deadlines.length;i++) deadlines[i]=Math.min(limit,ticks(timers.get(i)));
        if ("drag".equals(key)) mascot.setDragging(true);
        if ("fling".equals(key)) {
            var cursor = getEnvironment().getCursor();
            vx = cursor.getDx();
            vy = cursor.getDy();
            airborne = true;
        }
        if ("AIR".equals(type) && !"fall".equals(key)) {
            var first = getAnimation().getPoseAt(0);
            vx = first.getDx()*mascot.getCurrentScale();
            vy = first.getDy()*mascot.getCurrentScale();
            airborne = true;
        }
    }

    private void face(Object value) {
        if ("RIGHT".equals(value) || "LEFT".equals(value)) getMascot().setLookRight("RIGHT".equals(value));
        if ("RANDOM".equals(value)) getMascot().setLookRight(ThreadLocalRandom.current().nextBoolean());
        if ("EVENT_VELOCITY".equals(value)) getMascot().setLookRight(getEnvironment().getCursor().getDx()>0);
    }

    private boolean select(Map<?,?> choice) {
        if (choice == null) return false;
        face(choice.get("setFacing"));
        next = name((String)choice.get("to"));
        return true;
    }

    private boolean matches(Map<?,?> r,String border) {
        return graph.enabled(r) && (r.get("when")==null || r.get("when").equals(border))
            && (r.get("facing")==null || r.get("facing").equals(getMascot().isLookRight() ? "RIGHT" : "LEFT"))
            && (!(r.get("allowedTypes") instanceof List<?> types) || types.contains(type))
            && (r.get("from")==null || "*".equals(r.get("from")) || key.equals(r.get("from")));
    }

    private boolean trigger(List<Map<?,?>> rules,String event,String border) {
        for (var r : rules) {
            if (!Objects.equals(event,r.get("event")) || !matches(r,border)) continue;
            if (select(graph.choose(r.containsKey("choices") ? rows(r.get("choices")) : List.of(r)))) return true;
        }
        return false;
    }

    public static boolean event(Mascot mascot,String event) {
        return mascot.getBehavior() instanceof UserBehavior user && user.getAction() instanceof LegacyMotion motion
            && motion.trigger(motion.graph.events,event,motion.edge());
    }

    private String edge() {
        return switch (type) {
            case "GROUND" -> "BOTTOM";
            case "CEILING" -> "TOP";
            case "WALL" -> getMascot().isLookRight() ? "RIGHT" : "LEFT";
            default -> "";
        };
    }

    public String release() {
        var cursor = getEnvironment().getCursor();
        if (Math.hypot(cursor.getDx(),cursor.getDy())>=4 && trigger(graph.events,"FLING_START","")) return next;
        return trigger(graph.events,"DRAG_END","") ? next : "Fall";
    }

    @Override public boolean hasNext() { return next == null; }

    @Override protected void tick() throws VariableException {
        var m = getMascot();
        var anim = getAnimation();
        int time = getTime();
        boolean loop = "LOOP".equals(spec.get("loop"));
        var pose = anim.getPoseAt(loop ? time : Math.min(time,anim.getDuration()-1));
        pose.applyImage(m);
        if ("drag".equals(key)) {
            var cursor = getEnvironment().getCursor();
            m.setAnchorXY(cursor.getX(),cursor.getY());
            return;
        }
        var area = getEnvironment().getWorkArea();
        var size = pose.getImage().getImage(false).getSize();
        double scale = m.getCurrentScale();
        int halfX = Math.min(area.getWidth()/2,(int)(size.width*scale/2));
        int halfY = Math.min(area.getHeight()/2,(int)(size.height*scale/2));
        int left = area.getLeft()+halfX, right = area.getRight()-halfX;
        int top = area.getTop()+halfY, bottom = area.getBottom()-halfY;
        int dx = (int)Math.round((airborne ? vx : pose.getDx()*scale));
        int dy = (int)Math.round((airborne ? vy : pose.getDy()*scale));
        if (airborne) vy += Math.max(0.25,scale*0.7);
        int x = m.getAnchor().x+dx, y = m.getAnchor().y+dy;
        if ("GROUND".equals(type)) y=bottom;
        if ("CEILING".equals(type)) y=top;
        if ("WALL".equals(type)) x=m.isLookRight() ? right : left;
        m.setAnchorXY(Math.max(left,Math.min(right,x)),Math.max(top,Math.min(bottom,y)));
        String contact = dy>0 && y>=bottom ? "BOTTOM" : dy<0 && y<=top ? "TOP" :
                         dx<0 && x<=left ? "LEFT" : dx>0 && x>=right ? "RIGHT" : null;
        if (contact != null) {
            if ("fling".equals(key) && trigger(graph.events,"FLING_END",contact)) return;
            if (trigger(borders,null,contact)) return;
            if (airborne) { next = "Fall"; return; }
        }
        int elapsed = time+1;
        for (int i=0;i<deadlines.length;i++) {
            if (elapsed<deadlines[i]) continue;
            deadlines[i]=Integer.MAX_VALUE;
            var rule=timers.get(i);
            if (graph.enabled(rule) && (!(rule.get("chance") instanceof Number n) || Math.random()<n.doubleValue())
                && select(graph.choose(rows(rule.get("choices"))))) return;
        }
        if (elapsed>=limit || (!loop && elapsed>=anim.getDuration() && timers.isEmpty())) {
            if (!select(graph.choose(finish))) next="Fall";
        }
    }
}
