package com.group_finity.mascot.editor;

import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.config.Entry;
import com.group_finity.mascot.config.PackConfigurationFiles.Kind;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class MascotEditorTest {
    public static void main(String[] args) throws Exception {
        Path img = Path.of("img").toAbsolutePath();
        PackDocument koaibo = new PackDocument(img, img.resolve("koaibo"), Kind.ACTIONS);
        check(koaibo.entries().stream().anyMatch(node -> koaibo.get(node, "Name").equals("Stand")),
                "the existing koaibo pack opens");
        PackDocument dice = new PackDocument(img, img.resolve("dice-d6"), Kind.BEHAVIORS);
        check(dice.entries().stream().anyMatch(node -> dice.get(node, "Name").equals("Rolling")),
                "the existing dice pack opens");

        Path temp = Files.createTempDirectory("mascot-editor-test");
        Path conf = Files.createDirectory(temp.resolve("conf"));
        Path assets = Files.createDirectory(temp.resolve("img"));
        Path inherited = Files.createDirectory(assets.resolve("Inherited"));
        String shared = "<Mascot><ActionList><!-- retain --><Action Name=\"Stand\" Custom=\"42\"/></ActionList></Mascot>";
        Files.writeString(conf.resolve("actions.xml"), shared);
        PackDocument document = new PackDocument(assets, inherited, Kind.ACTIONS);
        document.set(document.entries().get(0), "Name", "Idle");
        document.save();
        check(Files.readString(conf.resolve("actions.xml")).equals(shared),
                "editing an inherited action preserves the global file");
        Path override = inherited.resolve("conf/actions.xml");
        check(Files.readString(override).contains("<!-- retain -->") && Files.readString(override).contains("Custom=\"42\""),
                "editing preserves comments and custom attributes");
        Files.writeString(override, shared);
        try {
            document.save();
            throw new AssertionError("overwrote an external edit");
        } catch (IOException expected) {
            check(Files.readString(override).equals(shared), "preserved the external edit");
        }
        try {
            document.replace("<Mascot><ActionList>".getBytes(StandardCharsets.UTF_8));
            throw new AssertionError("accepted malformed XML");
        } catch (org.xml.sax.SAXException expected) {
            check(document.get(document.entries().get(0), "Name").equals("Idle"), "kept the last valid XML");
        }

        String name = ".editor-starter-" + java.util.UUID.randomUUID();
        Path pack = img.resolve(name);
        try {
            MascotEditor.createPack(img, name, new BufferedImage(16, 20, BufferedImage.TYPE_INT_ARGB));
            Configuration configuration = new Configuration();
            for (Kind kind : Kind.values()) {
                PackDocument created = new PackDocument(img, pack, kind);
                if (kind == Kind.ACTIONS) {
                    var stand = created.entries().get(0);
                    var animation = created.children(stand, "Animation").get(0);
                    var pose = created.children(animation, "Pose").get(0);
                    created.set(pose, "Duration", "9");
                    created.save();
                    created = new PackDocument(img, pack, kind);
                    check(created.sourceText().contains("Duration=\"9\""), "frame duration round trips");
                }
                configuration.load(new Entry(created.xml.getDocumentElement()), name);
            }
            for (String behavior : List.of("Stand", "Fall", "Dragged", "Thrown")) {
                check(configuration.buildAction(behavior, Map.of()) != null, "starter action builds: " + behavior);
                check(configuration.buildBehavior(behavior) != null, "starter behavior builds: " + behavior);
            }
        } finally {
            Files.deleteIfExists(pack.resolve("conf/actions.xml"));
            Files.deleteIfExists(pack.resolve("conf/behaviors.xml"));
            Files.deleteIfExists(pack.resolve("conf"));
            Files.deleteIfExists(pack.resolve("shime1.png"));
            Files.deleteIfExists(pack);
            Files.deleteIfExists(override);
            Files.deleteIfExists(override.getParent());
            Files.deleteIfExists(inherited);
            Files.deleteIfExists(assets);
            Files.deleteIfExists(conf.resolve("actions.xml"));
            Files.deleteIfExists(conf);
            Files.deleteIfExists(temp);
        }
        System.out.println("MascotEditorTest passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition)
            throw new AssertionError(message);
    }
}
