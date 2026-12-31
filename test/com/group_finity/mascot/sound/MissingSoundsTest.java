package com.group_finity.mascot.sound;

import java.util.List;

public class MissingSoundsTest {
    public static void main(String[] args) {
        check(MissingSounds.takeUnreported("Fine").isEmpty(), "nothing missing");
        MissingSounds.record("Pack", "a.wav");
        MissingSounds.record("Pack", "a.wav");
        MissingSounds.record("Pack", "b.wav");
        check(MissingSounds.takeUnreported("Fine").isEmpty(), "other set unaffected");
        check(MissingSounds.takeUnreported("Pack").equals(List.of("a.wav", "b.wav")), "each file listed once");
        check(MissingSounds.takeUnreported("Pack").isEmpty(), "warned only once");
        MissingSounds.record("Pack", "a.wav");
        check(MissingSounds.takeUnreported("Pack").isEmpty(), "reload does not warn again");
        String text = MissingSounds.message("Header", "Why", "Pack", List.of("1", "2", "3", "4", "5", "6", "7"));
        check(text.equals("Header: Pack\n\n1\n2\n3\n4\n5\n(+2)\n\nWhy"), "long list is shortened");
        System.out.println("MissingSoundsTest passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
