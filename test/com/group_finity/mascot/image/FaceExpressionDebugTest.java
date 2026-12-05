package com.group_finity.mascot.image;

import java.util.List;
import java.util.Random;

/** Debug provenance must follow expression priority, not eye-color tracking. */
public final class FaceExpressionDebugTest {
    private static void check(boolean condition,String label) {
        if(!condition) throw new AssertionError(label);
    }
    private static FaceReactionEngine engine(FaceReactionEngine.Rule rule) {
        return new FaceReactionEngine(new FaceReactionEngine.Config(1000,8000,1000,1000,List.of(rule)),
            new Random(){@Override public double nextDouble(){return 0;}});
    }
    private static String display(FaceReactionEngine e,String reaction,FaceControl.Overrides overrides) {
        return FaceControl.debugExpression(FaceControl.expression(FaceControl.DEFAULTS,reaction,overrides),
            FaceControl.expressionTrigger(reaction,e.activeTrigger(),overrides));
    }
    public static void main(String[] args) {
        var low=new FaceReactionEngine.Sensors(40,10,10,10);
        var hot=new FaceReactionEngine.Sensors(80,65,55,85);
        var none=FaceControl.Overrides.EMPTY;
        var random=engine(new FaceReactionEngine.Rule("HAPPY",120,"",0,0));
        check(display(random,null,none).equals("Original (default)"),"default");
        String mood=random.tick(1000,()->low);
        check(display(random,mood,none).equals("Happy (random)"),"random");
        var calm=engine(new FaceReactionEngine.Rule("HAPPY",120,"CALM",0,120));
        check(display(calm,calm.tick(1000,()->low),none).equals("Happy (calm)"),"calm boost");
        check(calm.activeSensor()==null,"calm does not take over eye tracking");
        var notCalm=engine(new FaceReactionEngine.Rule("HAPPY",120,"CALM",0,120));
        check(display(notCalm,notCalm.tick(1000,()->hot),none).equals("Happy (random)"),"inactive calm boost");
        var angry=engine(new FaceReactionEngine.Rule("ANGRY",120,"CPU_TEMP",75,120,
            FaceControl.colorChoice("GPU_LOAD",null),FaceReactionEngine.CalmLimits.DEFAULT));
        mood=angry.tick(1000,()->hot);
        check(display(angry,mood,none).equals("Angry (CPU temp)"),"sensor provenance independent of color");
        check(angry.activeColor().source().equals("GPU_LOAD"),"color policy unchanged");
        check(display(angry,mood,none.with(null,FaceControl.colorChoice("RAM_LOAD",null)))
            .equals("Angry (CPU temp)"),"color-only action does not mask expression trigger");
        check(display(angry,mood,none.with("HAPPY",null)).equals("Happy (action)"),"action takes priority");
        check(display(angry,mood,none).equals("Angry (CPU temp)"),"reaction restored after action");
        check(display(angry,angry.tick(2000,()->low),none).equals("Original (default)"),"sensor release");
        check(angry.activeTrigger()==null,"cleared sensor provenance");
        random.reset();
        check(random.activeTrigger()==null,"reset clears trigger");
        var gpu=engine(new FaceReactionEngine.Rule("SQUINT",0,"GPU_USAGE",50,120));
        check(display(gpu,gpu.tick(1000,()->hot),none).equals("Squint (GPU load)"),"GPU");
        var ram=engine(new FaceReactionEngine.Rule("SLEEPY",0,"RAM_USAGE",80,120));
        check(display(ram,ram.tick(1000,()->hot),none).equals("Sleepy (RAM load)"),"RAM");
        var cpu=engine(new FaceReactionEngine.Rule("SURPRISED",0,"CPU_USAGE",60,120));
        check(display(cpu,cpu.tick(1000,()->hot),none).equals("Surprised (CPU load)"),"CPU load");
        check(FaceControl.debugExpression("heart_eyes","ACTION").equals("Heart Eyes (action)"),"custom expression");
        check(FaceControl.debugExpression(null,null).equals("N/A"),"unsupported pack");
        System.out.println("FaceExpressionDebugTest: passed");
    }
}
