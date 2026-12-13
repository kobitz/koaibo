package com.group_finity.mascot;

import java.awt.Point;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import com.group_finity.mascot.behavior.UserBehavior;
import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import com.group_finity.mascot.config.SavedMascotData;

public final class CapsuleTest {
    public static void main(String[] args) throws Exception {
        var target = new Rectangle(45, 45, 12, 12);
        double hit = Capsule.contact(target, 50, 0, 0, 100, 10);
        assert Math.abs(hit - .35) < .000001 : "fast falls make contact before crossing the mascot";
        assert !Double.isFinite(Capsule.contact(target, 32, 0, 0, 100, 10)) : "nearby throw misses";
        assert !Double.isFinite(Capsule.contact(target, 38, 38, 0, 0, 9)) : "the circle misses the corner of the expanded box";
        assert Capsule.contact(target, 38, 38, 3, 3, 9) < 1 : "diagonal contact with a rounded corner";

        var ceilingMascot = new Rectangle(45, 0, 12, 20);
        assert Math.abs(Capsule.directHit(ceilingMascot, 50, 65, 0, -100, 10, .55) - .35) < .000001
            : "a rising ball reaches a mascot hanging from the ceiling before bouncing";
        var wallMascot = new Rectangle(70, 45, 15, 15);
        assert Math.abs(Capsule.directHit(wallMascot, 0, 50, 120, 0, 10, .6) - .5) < .000001
            : "a horizontal throw reaches a wall climber before bouncing";
        assert !Double.isFinite(Capsule.directHit(wallMascot, 0, 50, 120, 0, 10, .49))
            : "a surface in front of the mascot stops the direct throw";
        var first = new SavedMascotData.Entry("first", "Frieren",
            Map.of("status", "saved-condition", "damage", "23", "battleMoves", "First\nSecond"));
        var other = new SavedMascotData.Entry("other", "Hornet", Map.of("scale", "0.75"));
        var ball = new SavedMascotData.Entry("ballA", "orb-capsule",
            Map.of("capsuleContents", SavedMascotData.pack(List.of(first))));
        var another = new SavedMascotData.Entry("ballB", "orb-capsule",
            Map.of("capsuleContents", SavedMascotData.pack(List.of(other))));
        Properties properties = new Properties();
        SavedMascotData.enableByDefault(properties, "orb-capsule");
        SavedMascotData.checkpoint(properties, List.of("orb-capsule"), List.of(ball, another));
        assert SavedMascotData.unpack(SavedMascotData.read(properties, "ballA").get("capsuleContents")).equals(List.of(first));
        assert SavedMascotData.unpack(SavedMascotData.read(properties, "ballB").get("capsuleContents")).equals(List.of(other));
        assert SavedMascotData.unpack("broken envelope").isEmpty();
        SavedMascotData.setEnabled(properties, "orb-capsule", false);
        SavedMascotData.enableByDefault(properties, "orb-capsule");
        assert !SavedMascotData.enabled(properties, "orb-capsule") : "an explicit opt-out survives reloading pack XML";
        restartWithCapturedInstances();
        arrivalBehaviorAndStartup();
        releaseThroughEvolutionChain();
        storageReadouts();
        System.out.println("CapsuleTest OK");
    }

    private static void arrivalBehaviorAndStartup() throws Exception {
        var monitor = new Rectangle(-1920, -240, 1920, 1080);
        var tip = Capsule.visiblePoint(monitor, new Point(-1900, -255));
        assert tip.equals(new Point(-1872, -192)) : "beam tip and startup point stay inside a vertically offset monitor";
        for (String set : List.of("koaibo", "orb-capsule")) {
            var config = new Configuration();
            var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            for (String file : List.of("actions.xml", "behaviors.xml"))
                config.load(new Entry(parser.parse(Path.of("img", set, "conf", file).toFile()).getDocumentElement()), set);
            assert config.isItemMascot() == set.equals("orb-capsule") : "item policy survives the later behaviors document";
            var arrival = (UserBehavior) config.buildArrivalBehavior(null);
            assert arrival.getName().equals(config.getSchema().getString("Fall"))
                : "explicit arrivals select the pack's Fall without consulting the random startup chooser";
        }
        var inventory = Set.of("Charmander");
        assert Main.shouldSpawnDefault("orb-capsule", true, true, Set.of("koaibo"), inventory)
            : "a selected capsule still starts with saving enabled and no restored balls";
        assert !Main.shouldSpawnDefault("orb-capsule", true, true, Set.of("orb-capsule"), inventory)
            : "a restored ball prevents an extra default ball";
        assert !Main.shouldSpawnDefault("Charmander", false, false, Set.of(), inventory)
            : "the capsule fix still suppresses replacements for captured sets";
        assert !Main.shouldSpawnDefault("koaibo", true, false, Set.of(), inventory)
            : "ordinary saved sets keep their zero-copies behavior";
    }

    private static void storageReadouts() {
        var saved = new SavedMascotData.Entry("snapshot", "Example", Map.of(
            "capturedMaxHp", "120", "damage", "37", "status", "BURN|0|50000|0,0,0,0,0,0",
            "battleItem", "Focus Sash", "capturedHeldItem", ""));
        assert CapsuleStorageWindow.healthText(saved, null).equals("83 / 120") : "stored HP works with an inactive pack";
        assert CapsuleStorageWindow.statusText(saved).equals("Burn, Confused");
        assert CapsuleStorageWindow.itemText(saved).equals("—") : "an already consumed item is not in hand";
        var legacy = new SavedMascotData.Entry("legacy", "Example", Map.of("battleItem", "Focus Sash"));
        assert CapsuleStorageWindow.itemText(legacy).equals("Focus Sash") : "older captures retain their recorded item";
        assert CapsuleStorageWindow.healthText(legacy, null).equals("—");
        var restored = new MascotHealth(1, null);
        restored.setMaximumKeepingAlive(120);
        restored.restoreDamage("37");
        assert restored.snapshot().remaining() == 83 : "damage uses the trained HP maximum after loading the build";
    }

    private static void releaseThroughEvolutionChain() {
        var umbreon = new SavedMascotData.Entry("stored", "Umbreon", Map.of("damage", "8"));
        var roots = Set.of("Eevee_Egg");
        var evolutions = Map.of("Eevee_Egg", List.of("Eevee_Male"), "Eevee_Male", List.of("Umbreon"));
        assert "Eevee_Egg".equals(SavedMascotData.activeSource(umbreon, roots, evolutions))
            : "permanent evolution can release from an active ancestor even without a saved origin";
        assert SavedMascotData.activeSource(umbreon, Set.of("Unrelated"), evolutions) == null;
        assert SavedMascotData.activeSource(umbreon, roots, Map.of()) == null
            : "no transformation link means the form must be enabled directly";
    }

    private static void restartWithCapturedInstances() throws Exception {
        String set = "Charmander";
        String capsuleSet = "orb-capsule";
        var charmander = new SavedMascotData.Entry("captured", set, Map.of("damage", "31", "scale", "1.25"));
        var ball = new SavedMascotData.Entry("ball", capsuleSet, Map.of(SavedMascotData.CAPSULE_CONTENTS,
            SavedMascotData.pack(List.of(charmander))));
        var openBall = new SavedMascotData.Entry("ball", capsuleSet, Map.of(SavedMascotData.CAPSULE_CONTENTS, ""));
        var companion = new SavedMascotData.Entry("companion", set, Map.of("scale", "0.75"));
        var loaded = List.of(set, capsuleSet);
        var beforeExit = new Properties();
        SavedMascotData.write(beforeExit, charmander);
        String oldPin = SavedMascotData.pinKey(charmander.id());
        beforeExit.setProperty(oldPin, set + "|Sit|1|2|true");
        SavedMascotData.checkpoint(beforeExit, loaded, List.of(ball, charmander));

        var bytes = new java.io.ByteArrayOutputStream();
        beforeExit.store(bytes, null);
        var restarted = new Properties();
        restarted.load(new java.io.ByteArrayInputStream(bytes.toByteArray()));
        var captured = SavedMascotData.captured(restarted);
        assert captured.covers(set) && captured.ids().equals(java.util.Set.of(charmander.id()));
        assert SavedMascotData.unpinned(restarted, set, java.util.Set.of()).isEmpty();
        assert SavedMascotData.read(restarted, charmander.id()) == null && !restarted.containsKey(oldPin)
            : "a captured instance no longer has a separately saved record or pin";
        assert SavedMascotData.respawnRecords(restarted).values().contains(ball);
        assert SavedMascotData.unpack(SavedMascotData.read(restarted, ball.id()).get(SavedMascotData.CAPSULE_CONTENTS))
            .equals(List.of(charmander)) : "the complete instance is inside the restored ball with save data off";

        SavedMascotData.checkpoint(restarted, loaded, List.of(companion));
        assert SavedMascotData.captured(restarted).covers(set) : "an inactive filled ball retains its inventory";
        assert SavedMascotData.unpinned(restarted, set, java.util.Set.of()).equals(List.of(companion))
            : "a second copy on the desktop still returns";

        var releasedSettings = new java.util.HashMap<>(charmander.settings());
        releasedSettings.put(SavedMascotData.RELEASED_FROM_CAPSULE, "true");
        var released = new SavedMascotData.Entry(charmander.id(), set, releasedSettings);
        SavedMascotData.checkpoint(restarted, loaded, List.of(openBall, released));
        assert SavedMascotData.captured(restarted).ids().isEmpty() : "release clears the old storage record";
        assert SavedMascotData.unpinned(restarted, set, java.util.Set.of()).equals(List.of(released))
            : "release restores the same saved instance to the desktop";
    }
}
