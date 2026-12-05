package com.group_finity.mascot.image;

import java.awt.Color;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

public final class FaceControlTest {
    private static int checks;
    private static void check(boolean value,String label) {checks++;if(!value)throw new AssertionError(label);}
    public static void main(String[] args) throws Exception {
        var root=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(
            "<DynamicFace DefaultExpression=\"HAPPY\" DefaultColorSource=\"GPU_USAGE\" AutomaticReactions=\"false\"/>"
                .getBytes(StandardCharsets.UTF_8))).getDocumentElement();
        var defaults=FaceControl.read(root);
        check(defaults.expression().equals("HAPPY"),"XML default expression");
        check(defaults.colorSource().equals("GPU_LOAD"),"XML default sensor alias");
        check(!defaults.automaticReactions(),"XML disables reactions");
        var none=FaceControl.Overrides.EMPTY;
        var red=FaceControl.colorChoice("CPU_TEMP","#FF0000");
        var ram=FaceControl.colorChoice("RAM_USAGE",null);
        check(red.fixed().equals(Color.RED),"fixed wins on same action");
        check(FaceControl.colorChoice("DEFAULT","invalid")==null,"inherit invalid values");
        check(FaceControl.colorChoice("BASE",null).source().equals("BLUE"),"base palette alias");
        check(FaceControl.expression(defaults,null,none).equals("HAPPY"),"default expression");
        check(FaceControl.expression(defaults,"SAD",none).equals("SAD"),"reaction expression");
        check(FaceControl.color(defaults,ram,none).equals(ram),"reaction source");
        var parent=none.with("ANGRY",red);
        var child=parent.with(null,ram);
        check(child.expression().equals("ANGRY") && child.color().equals(ram),"inner source beats outer fixed, inherits expression");
        check(parent.with("SLEEPY",null).color().equals(red),"inner expression inherits outer fixed");
        check(FaceControl.expression(defaults,"SAD",child).equals("ANGRY"),"action expression priority");
        check(FaceControl.color(defaults,ram,none.with("ANGRY",null)).source().equals("GPU_LOAD"),"expression-only restores default tracking");
        check(FaceControl.expression(defaults,"SAD",none.with(null,red)).equals("SAD"),"color-only leaves reaction expression");
        check(FaceControl.color(defaults,ram,child).equals(ram),"action color priority");
        check(FaceControl.color(defaults,null,none).source().equals("GPU_LOAD"),"no override restores default");
        var file=Files.createTempFile("face-control", ".xml");
        try {
            Files.writeString(file,"""
                <FaceReactions CheckMs="1000" CooldownMs="8000" CalmCpuTemp="45">
                    <Reaction Expression="HAPPY" Sensor="CALM" Boost="120" FaceColor="#FF0000"/>
                    <Reaction Expression="ANGRY" Sensor="CPU_TEMP" Above="75" Boost="120" FaceColorSource="GPU_LOAD"/>
                </FaceReactions>
                """);
            var c=FaceReactionEngine.loadCached(file);
            check(c==FaceReactionEngine.loadCached(file),"configuration cache reuse");
            var calm=c.rules().get(0);var hot=c.rules().get(1);
            check(!calm.triggered(new FaceReactionEngine.Sensors(50,0,0,0)),"custom calm limit");
            check(calm.triggered(new FaceReactionEngine.Sensors(45,0,0,0)),"inclusive calm limit");
            check(calm.color().fixed().equals(Color.RED),"fixed reaction color parsed");
            var rng=new Random(){@Override public double nextDouble(){return 0;}};
            var e=new FaceReactionEngine(new FaceReactionEngine.Config(1000,8000,1000,1000,List.of(hot)),rng);
            check("ANGRY".equals(e.tick(1000,()->new FaceReactionEngine.Sensors(80,0,50,0))),"hot reaction begins");
            check(e.activeSensor().equals("CPU_TEMP") && e.activeColor().source().equals("GPU_LOAD"),"trigger and chosen sensor independent");
            check(e.tick(3000,()->new FaceReactionEngine.Sensors(50,0,80,0))==null && e.activeColor()==null,"release by original trigger");
            e.reset();check(e.activeColor()==null && e.activeSensor()==null,"reset clears form state");
        } finally {Files.deleteIfExists(file);}
        System.out.println("FaceControlTest: "+checks+" checks passed");
    }
}
