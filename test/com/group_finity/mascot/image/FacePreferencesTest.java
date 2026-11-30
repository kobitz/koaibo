package com.group_finity.mascot.image;

import java.util.Properties;

/** Persistent mascot face settings, including stable pinned identities. */
public final class FacePreferencesTest {
    private static void check(boolean success,String message) {
        if(!success) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Properties props=new Properties();
        var initial=FacePreferences.read(props,"koaibo",null);
        check(initial.expression().equals("ORIGINAL") && initial.colorSource().equals("CPU_TEMP"),
            "unchanged default behavior");
        FacePreferences.write(props,"koaibo",null,"HAPPY","GPU_LOAD");
        var restored=FacePreferences.read(props,"koaibo",null);
        check(restored.expression().equals("HAPPY") && restored.colorSource().equals("GPU_LOAD"),
            "normal restart restores both choices");

        FacePreferences.write(props,"koaibo","PinnedMascot.7","angry","RAM_LOAD");
        FacePreferences.write(props,"koaibo","PinnedMascot.8","heart_eyes","CPU_LOAD");
        check(FacePreferences.read(props,"koaibo","PinnedMascot.7").expression().equals("ANGRY"),
            "first pinned mascot retains its own expression");
        check(FacePreferences.read(props,"koaibo","PinnedMascot.7").colorSource().equals("RAM_LOAD"),
            "first pinned mascot retains its own sensor");
        check(FacePreferences.read(props,"koaibo","PinnedMascot.8").expression().equals("heart_eyes"),
            "second pinned mascot retains custom expression");
        check(FacePreferences.read(props,"koaibo","PinnedMascot.8").colorSource().equals("CPU_LOAD"),
            "second pinned mascot retains its own sensor");
        check(FacePreferences.read(props,"other",null).expression().equals("ORIGINAL"),
            "other image sets unaffected");

        FacePreferences.removePinned(props,"PinnedMascot.7");
        check(!props.containsKey("FaceExpression.PinnedMascot.7")
            && !props.containsKey("FaceColorSource.PinnedMascot.7"),
            "unpin removes slot data");
        props.setProperty("FaceExpression.imageset.koaibo","bad.unsafe");
        props.setProperty("FaceColorSource.imageset.koaibo","BAD_SOURCE");
        var malformed=FacePreferences.read(props,"koaibo",null);
        check(malformed.expression().equals("ORIGINAL")
            && malformed.colorSource().equals("CPU_TEMP"),"invalid settings fall back safely");
        System.out.println("FacePreferencesTest: persistence and pinned independence passed");
    }
}
