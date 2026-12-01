package com.group_finity.mascot.image;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/** Deterministic threshold, persistent moods and cooldown checks. */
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
        check("HAPPY".equals(engine.tick(1900,sensors)),"reaction persists");
        check(samples.get()==1,"sensor sample only on selection check");
        check("HAPPY".equals(engine.tick(3000,sensors)),"baseline has no forced expiry");
        check("HAPPY".equals(engine.tick(8999,sensors)),"cooldown prevents switching");
        check("HAPPY".equals(engine.tick(9000,sensors)),"reaction eligible after cooldown");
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
                "metric holds until the next sensor check");
            check(triggeredRule.expression().equals(triggered.tick(3000,()->hot)),
                "sensor mood persists when condition stays high");
            check(triggeredRule.expression().equals(triggered.tick(8000,()->hot)),
                "sensor mood outlasts old duration limit");
            check(triggered.tick(9000,()->low)==null && triggered.activeSensor()==null,
                "expression and metric release when condition clears");
            check(triggered.tick(16999,()->hot)==null,"cooldown after sensor recovery");
            check(triggeredRule.expression().equals(triggered.tick(17000,()->hot)),
                "reaction can return after cooldown");
        }
        var baseline=new FaceReactionEngine(new FaceReactionEngine.Config(
            1000,8000,1800,1800,List.of(rule(config,"ANGRY"))),alwaysReact);
        check("ANGRY".equals(baseline.tick(1000,()->low))
            && baseline.activeSensor()==null,"random Angry does not steal the selected metric");
        Random changeAfterCooldown=new Random() {
            int calls;
            @Override public double nextDouble() {return ++calls==5 ? .99 : 0;}
        };
        var changing=new FaceReactionEngine(new FaceReactionEngine.Config(
            1000,8000,1800,1800,List.of(
                new FaceReactionEngine.Rule("ANGRY",120,"CPU_TEMP",75,120),
                new FaceReactionEngine.Rule("HAPPY",120,"",0,0))),changeAfterCooldown);
        check("ANGRY".equals(changing.tick(1000,()->hot)),"hot mood begins");
        check("ANGRY".equals(changing.tick(8999,()->hot)),"hot mood holds before cooldown");
        check("HAPPY".equals(changing.tick(9000,()->hot)),
            "different reaction can replace persistent hot mood after cooldown");
        check(changing.activeSensor()==null,"new baseline mood restores chosen tracking");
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
