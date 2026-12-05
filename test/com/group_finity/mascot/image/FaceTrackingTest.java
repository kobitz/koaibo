package com.group_finity.mascot.image;

import java.awt.Color;
import java.util.Properties;

/** Independent baseline tracking and pinned-location storage. No native windows. */
public final class FaceTrackingTest {
    private static int checks;
    private static void check(boolean condition,String label) {
        checks++; if(!condition) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        var defaults=new FaceControl.Defaults("ORIGINAL","CPU_TEMP",true);
        var none=FaceControl.Overrides.EMPTY;
        var gpu=FaceControl.colorChoice("GPU_LOAD",null);
        var ram=FaceControl.colorChoice("RAM_LOAD",null);
        var fixed=FaceControl.colorChoice(null,"#8040FF");
        check(FaceControl.color(defaults,"GPU_LOAD",null,none).equals(gpu),"instance A GPU");
        check(FaceControl.color(defaults,null,null,none).source().equals("CPU_TEMP"),"instance B XML baseline");
        check(FaceControl.color(defaults,"GPU_LOAD",ram,none).equals(ram),"reaction temporarily wins");
        check(FaceControl.color(defaults,"GPU_LOAD",ram,none.with("HAPPY",null)).equals(gpu),"expression hides reaction color, uses instance baseline");
        check(FaceControl.color(defaults,"GPU_LOAD",ram,none.with(null,fixed)).fixed().equals(new Color(0x8040FF)),"action fixed color wins");
        check(FaceControl.color(defaults,"GPU_LOAD",gpu,none.with(null,ram)).equals(ram),"action source wins");
        check(FaceControl.color(defaults,"GPU_LOAD",null,none).equals(gpu),"return to baseline after reaction/action");
        check(FaceControl.expression(defaults,"SLEEPY",none).equals("SLEEPY"),"expression unaffected");
        Properties p=new Properties();
        p.setProperty("FaceColorSource.imageset.bot","RAM_LOAD");
        String a="PinnedMascot.1", b="PinnedMascot.2";
        check(!FaceControl.writePinnedSource(p,"bot",null,"GPU_LOAD"),"unpinned not saved");
        check(!FaceControl.writePinnedSource(p,"bot",a,"GPU_LOAD"),"missing slot not saved");
        p.setProperty(a,"bot|Sit|100|200|false"); p.setProperty(b,"bot|Sit|200|200|true");
        check(FaceControl.readPinnedSource(p,"bot",a)==null,"old shared key ignored");
        check(FaceControl.writePinnedSource(p,"bot",a,"GPU_USAGE"),"save A");
        check(FaceControl.writePinnedSource(p,"bot",b,"CPU_TEMP"),"save B");
        check("GPU_LOAD".equals(FaceControl.readPinnedSource(p,"bot",a)),"restore A and normalize alias");
        check("CPU_TEMP".equals(FaceControl.readPinnedSource(p,"bot",b)),"restore B independently");
        check(FaceControl.readPinnedSource(p,"other",a)==null,"different form uses its XML default");
        check(!FaceControl.writePinnedSource(p,"other",a,"RAM_LOAD"),"different form cannot overwrite saved baseline");
        check("GPU_LOAD".equals(FaceControl.readPinnedSource(p,"bot",a)),"original form keeps saved baseline");
        check(!FaceControl.writePinnedSource(p,"bot",a,"bad"),"invalid source rejected");
        check(FaceControl.writePinnedSource(p,"bot",a,null),"reset A");
        check(FaceControl.readPinnedSource(p,"bot",a)==null,"reset follows XML");
        check("CPU_TEMP".equals(FaceControl.readPinnedSource(p,"bot",b)),"reset A does not alter B");
        p.setProperty("FaceColorSource."+a,"invalid");
        check(FaceControl.readPinnedSource(p,"bot",a)==null,"invalid legacy preference ignored");
        p.remove(b);
        check(FaceControl.readPinnedSource(p,"bot",b)==null,"removed slot no longer restored");
        System.out.println("FaceTrackingTest: "+checks+" checks passed");
    }
}
