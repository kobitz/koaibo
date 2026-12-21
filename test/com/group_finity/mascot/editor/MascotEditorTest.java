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
        checkSequenceNavigation();
        checkFrameVelocity();
        checkOnionSkinSettings();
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
        checkEditHistory(document);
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
            checkValidation(img, pack);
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

    private static void checkValidation(Path img, Path pack) throws Exception {
        var actions = new PackDocument(img, pack, Kind.ACTIONS);
        var behaviors = new PackDocument(img, pack, Kind.BEHAVIORS);
        check(PackValidator.validate(actions, behaviors).isEmpty(), "a new pack passes validation");
        actions.replace("""
                <Mascot><ActionList>
                    <Action Name="Stand" Type="Stay" Duration="${mascot.time}">
                      <Animation>
                        <Pose Image="/shime1.png" ImageAnchor="0,16" Velocity="0,0" Duration="1"/>
                        <Pose Image="/missing.png" ImageRight="/alternate.png" ImageAnchor="oops" Velocity="3" Duration="0"/>
                      </Animation>
                    </Action>
                    <Action Name="Sequence" Type="Sequence">
                      <ActionReference Name="MissingAction"/>
                      <ActionReference Name="Sequence"/>
                    </Action>
                    <AnimationTemplate Name="Shared">
                      <Pose Image="/missing.png" ImageAnchor="0,16" Velocity="0,0"/>
                    </AnimationTemplate>
                    <Action Name="UseTemplate" Type="Stay">
                      <Animation Template="Shared" Duration="3">
                        <Pose Image="/ignored.png"/>
                      </Animation>
                    </Action>
                </ActionList></Mascot>
                """.getBytes(StandardCharsets.UTF_8));
        behaviors.replace("""
                <Mascot><BehaviorList>
                    <Behavior Name="Valid" Action="Stand" Frequency="0">
                      <NextBehaviorList>
                        <BehaviorReference Name="Nested" Action="MissingAction" Frequency="1"/>
                      </NextBehaviorList>
                    </Behavior>
                    <Behavior Name="MissingAction" Frequency="bad"/>
                </BehaviorList></Mascot>
                """.getBytes(StandardCharsets.UTF_8));

        var issues = PackValidator.validate(actions, behaviors);
        check(issues.size() == 11, "expected validation issues: " + issues);
        var frame = issues.stream().filter(issue -> issue.field().equals("Duration")).findFirst().orElseThrow();
        check(frame.location().contains("Animation 1 / Frame 2") && actions.is(frame.target(), "Pose"),
                "invalid ticks identify the exact animation and frame");
        check(issues.stream().anyMatch(issue -> issue.message().contains("Circular action")), "cycle is detected");
        check(issues.stream().anyMatch(issue -> issue.kind() == Kind.BEHAVIORS
                        && issue.field().equals("Action") && behaviors.is(issue.target(), "BehaviourReference")),
                "a nested behavior's action resolves at the reference itself");
        var template = issues.stream().filter(issue -> actions.is(issue.entry(), "AnimationTemplate")).findFirst().orElseThrow();
        check(issues.stream().noneMatch(issue -> issue.message().contains("ignored.png")),
                "a resolved template overrides inline poses");
        String unmarked = actions.sourceText();
        var source = actions.sourceLocation(template.target());
        check(source.text().substring(source.offset()).startsWith("<Pose Image=\"/missing.png\"")
                        || source.text().substring(source.offset()).startsWith("<Pose ImageAnchor=\"0,16\""),
                "template issue jumps to a Pose instead of the enclosing action");
        check(source.text().equals(unmarked) && actions.sourceText().equals(unmarked),
                "XML navigation preserves the exact document");
    }

    private static void checkSequenceNavigation() {
        int[] counts = {2, 0, 1, 3};
        java.util.function.IntUnaryOperator frames = tab -> counts[tab];
        var first = new AnimationEditor.FramePosition(0, 0);
        var second = new AnimationEditor.FramePosition(0, 1);
        var single = new AnimationEditor.FramePosition(2, 0);
        var last = new AnimationEditor.FramePosition(3, 2);
        check(first.advance(1, counts.length, frames).equals(second), "next steps within the same animation");
        check(second.advance(1, counts.length, frames).equals(single), "next skips an empty animation tab");
        check(single.advance(-1, counts.length, frames).equals(second), "back enters the previous tab at its last frame");
        check(single.advance(1, counts.length, frames).equals(new AnimationEditor.FramePosition(3, 0)),
                "single-frame animation participates in the loop");
        check(last.advance(1, counts.length, frames).equals(first), "next wraps to the first tab");
        check(first.advance(-1, counts.length, frames).equals(last), "back wraps to the last tab");
        var empty = new AnimationEditor.FramePosition(1, -1);
        check(empty.advance(1, counts.length, frames).equals(single), "an empty selected tab can enter the loop");
        check(empty.advance(-1, counts.length, tab -> 0).equals(empty), "an entirely empty loop stays put");

        int[] offsets = {0, 2, 2, 3, 6};
        check(AnimationEditor.FramePosition.atSequenceIndex(2, offsets).equals(single),
                "the first divider seeks to frame one of the next playable tab");
        check(AnimationEditor.FramePosition.atSequenceIndex(5, offsets).equals(last),
                "the sequence endpoint seeks to the last frame of the last tab");
        int[] reordered = {0, 3, 3, 4, 6};
        check(AnimationEditor.FramePosition.atSequenceIndex(3, reordered).equals(single),
                "the divider follows the new ordering after a move");
        check(AnimationEditor.FramePosition.atSequenceIndex(0, new int[]{0, 0}).tab() == -1,
                "an empty sequence has no seek destination");
    }

    private static void checkEditHistory(PackDocument document) throws Exception {
        var history = new EditHistory(() -> {});
        var action = document.entries().get(0);
        var typing = new Object();
        history.setAttribute(action, "Custom", "4", typing);
        history.setAttribute(action, "Custom", "45", typing);
        history.undo();
        check("42".equals(action.getAttribute("Custom")) && !history.dirty(), "undo restores the original field and clean state");
        history.redo();
        check("45".equals(action.getAttribute("Custom")), "typing in one field is redone together");
        history.saved();
        history.setAttribute(action, "Custom", "46", typing);
        history.undo();
        check(!history.dirty(), "undo can return to the saved revision");
        history.setAttribute(action, "Optional", "", null);
        check(!history.canRedo() && action.hasAttribute("Optional"), "a new edit clears redo and tracks empty attributes");
        history.undo();
        check(!action.hasAttribute("Optional"), "undo restores an absent attribute");

        var animation = document.append(action, "Animation");
        history.added(animation);
        var first = document.append(animation, "Pose");
        history.added(first);
        animation.appendChild(document.xml.createComment("keep in place"));
        var second = document.append(animation, "Pose");
        history.added(second);
        history.moveBefore(second, first);
        history.undo();
        check(first.getNextSibling().getNodeType() == org.w3c.dom.Node.COMMENT_NODE
                && animation.getLastChild() == second, "reorder undo preserves the exact XML position");
        history.redo();
        check(animation.getFirstChild() == second, "redo restores the frame order");
        history.remove(first);
        history.undo();
        check(first.getParentNode() == animation, "undo reinserts a deleted frame");

        var before = document.content();
        document.replace("<Mascot><ActionList><Action Name=\"Other\"/></ActionList></Mascot>"
                .getBytes(StandardCharsets.UTF_8));
        var after = document.content();
        history.record(() -> document.restore(before), () -> document.restore(after));
        history.undo();
        check(document.entries().get(0) == action, "undoing XML replacement restores the original node identities");
        history.redo();
        check("Other".equals(document.get(document.entries().get(0), "Name")), "XML replacement can be redone");
        history.undo();
        history.undo();
        check(animation.getFirstChild() == first, "earlier edits still work after undoing XML replacement");
        action.removeChild(animation);
        action.setAttribute("Custom", "42");
    }

    private static void checkFrameVelocity() {
        var diagonal = AnimationEditor.FrameVelocity.parse(" -3, 4 ");
        var tip = diagonal.tip(100, 100, 300, 300, 10, false);
        check(tip.x == 70 && tip.y == 140, "diagonal arrow preserves both velocity components");
        var mirrored = diagonal.tip(100, 100, 300, 300, 10, true);
        check(mirrored.x == 130 && mirrored.y == 140, "facing right reverses horizontal velocity only");
        var shortTip = AnimationEditor.FrameVelocity.parse("1,0").tip(100, 100, 300, 300, 10, false);
        check(tip.distance(100, 100) == 5 * shortTip.distance(100, 100), "unclipped length is proportional to speed");
        check(AnimationEditor.FrameVelocity.parse("0,0").tip(100, 100, 300, 300, 10, false) == null,
                "stationary frames have no arrow");
        check(AnimationEditor.FrameVelocity.parse("5,") == null
                && AnimationEditor.FrameVelocity.parse("0,1,2") == null, "incomplete or malformed velocity has no arrow");
        var clipped = diagonal.tip(22, 100, 300, 300, 10, false);
        check(clipped.x == 5 && clipped.y > 100, "arrow tip stays on screen without changing direction");
        check(diagonal.offset(2, -1, false).xmlValue().equals("-1,3"), "dragging sets both frame components");
        check(diagonal.offset(2, -1, true).xmlValue().equals("-5,3"), "right-facing drag saves the left-facing XML value");
        check(diagonal.offset(3, -4, false).magnitude() == 0, "dragging to the anchor can clear velocity");
    }

    private static void checkOnionSkinSettings() {
        var defaults = EditorSession.Preview.DEFAULT.onionSkin();
        check(!defaults.enabled() && !defaults.colored(), "onion skin and coloring are opt-in");
        check(defaults.palette() == EditorSession.OnionPalette.RED_GREEN, "red and green is the default palette");
        check(defaults.ghostOpacity() == 25 && defaults.workingOpacity() == 100, "legacy opacity defaults");
        check(EditorSession.OnionPalette.read("ORANGE_BLUE") == EditorSession.OnionPalette.ORANGE_BLUE,
                "the colorblind palette can be restored");
        check(EditorSession.OnionPalette.read("unknown") == defaults.palette(), "unknown palettes use the default");
        var clamped = new EditorSession.OnionSkin(true, true, defaults.palette(), -8, 130);
        check(clamped.ghostOpacity() == 0 && clamped.workingOpacity() == 100, "stored opacity stays in range");
    }

    private static void check(boolean condition, String message) {
        if (!condition)
            throw new AssertionError(message);
    }
}
