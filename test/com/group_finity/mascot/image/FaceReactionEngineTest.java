package com.group_finity.mascot.image;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/** Deterministic threshold, frequency, duration and cooldown checks. */
public final class FaceReactionEngineTest {
    private static void check(boolean condition,String label) {
        if(!condition) throw new AssertionError(label);
    }
    private static FaceReactionEngine.Rule rule(FaceReactionEngine.Config config,String name) {
        return config.rules().stream().filter(r -> r.expression().equals(name))
            .findFirst().orElseThrow();
    }
    public static void main(String[] args) throws Exception {
        var config=FaceReactionEngine.load(Path.of("img/koaibo/conf/face-reactions.xml"));
        check(config.rules().size()==9,"nine expression rules available");
        var low=new FaceReactionEngine.Sensors(60,20,10,35);
        var hot=new FaceReactionEngine.Sensors(76,65,55,85);
        check(rule(config,"ANGRY").weight(hot)>rule(config,"ANGRY").weight(low),
            "temperature raises angry frequency above 75C");
        check(rule(config,"SQUINT").weight(hot)>rule(config,"SQUINT").weight(low),
            "GPU use raises squint above 50%");
        check(rule(config,"SLEEPY").weight(hot)>rule(config,"SLEEPY").weight(low),
            "RAM use raises sleepy above 80%");
        check(rule(config,"SURPRISED").weight(hot)>rule(config,"SURPRISED").weight(low),
            "CPU use raises surprised above 60%");
        check(rule(config,"HAPPY").weight(low)>rule(config,"HAPPY").weight(hot),
            "calm system raises happy frequency");
        check(rule(config,"ANGRY").weight(new FaceReactionEngine.Sensors(-1,0,0,0))
            ==rule(config,"ANGRY").frequency(),"missing sensor does not trigger warning");
        check(rule(config,"SQUINT").weight(new FaceReactionEngine.Sensors(0,0,50,0))
            ==rule(config,"SQUINT").frequency(),"threshold is strictly over 50%");

        Random alwaysReact=new Random() {
            @Override public double nextDouble() {return 0;}
        };
        var single=new FaceReactionEngine.Config(1000,8000,1800,1800,
            List.of(new FaceReactionEngine.Rule("HAPPY",120,"",0,0)));
        var engine=new FaceReactionEngine(single,alwaysReact);
        AtomicInteger samples=new AtomicInteger();
        var sensors=(java.util.function.Supplier<FaceReactionEngine.Sensors>) () -> {
            samples.incrementAndGet();return low;
        };
        check("HAPPY".equals(engine.tick(1000,sensors)),"reaction starts");
        check("HAPPY".equals(engine.tick(1900,sensors)),"reaction persists during duration");
        check(samples.get()==1,"sensor sample only on selection check");
        check(engine.tick(3000,sensors)==null,"reaction ends");
        check(engine.tick(10999,sensors)==null,"cooldown prevents immediate retrigger");
        check("HAPPY".equals(engine.tick(11000,sensors)),"reaction eligible after cooldown");
        check(engine.activeSensor()==null,"ordinary Happy leaves eye tracking unchanged");
        for(var triggeredRule:List.of(
            rule(config,"ANGRY"),rule(config,"SQUINT"),
            rule(config,"SLEEPY"),rule(config,"SURPRISED"))) {
            var triggered=new FaceReactionEngine(new FaceReactionEngine.Config(
                1000,8000,1800,1800,List.of(triggeredRule)),alwaysReact);
            check(triggeredRule.expression().equals(triggered.tick(1000,()->hot)),
                "condition-triggered reaction selected: "+triggeredRule.expression());
            check(triggeredRule.sensor().equals(triggered.activeSensor()),
                "mood temporarily selects matching metric: "+triggeredRule.expression());
            check(triggeredRule.expression().equals(triggered.tick(1900,()->low))
                && triggeredRule.sensor().equals(triggered.activeSensor()),
                "metric remains selected for entire reaction");
            check(triggered.tick(3000,()->hot)==null && triggered.activeSensor()==null,
                "expression and temporary metric expire together");
        }
        var baseline=new FaceReactionEngine(new FaceReactionEngine.Config(
            1000,8000,1800,1800,List.of(rule(config,"ANGRY"))),alwaysReact);
        check("ANGRY".equals(baseline.tick(1000,()->low))
            && baseline.activeSensor()==null,"random Angry does not steal the selected metric");
        AtomicInteger sharedReads=new AtomicInteger();
        var shared=(java.util.function.Supplier<FaceReactionEngine.Sensors>) () -> {
            sharedReads.incrementAndGet();return low;
        };
        FaceReactionEngine.sharedSensors(100_000,shared);
        FaceReactionEngine.sharedSensors(100_100,shared);
        check(sharedReads.get()==1,"many mascots share a sensor sample");
        FaceReactionEngine.sharedSensors(101_001,shared);
        check(sharedReads.get()==2,"sensor snapshot refreshes after one second");
        System.out.println("FaceReactionEngineTest: weights and timing passed");
    }
}
