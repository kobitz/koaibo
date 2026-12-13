package com.group_finity.mascot;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Checks the shared move XML and sprite references without initializing the desktop. */
public final class MovesPackTest
{
    public static void main(String[] args) throws Exception
    {
        Path pack = Path.of("img", "moves");
        assert Files.exists(pack.resolve("conf/hidden.txt"));
        var thumbnail = javax.imageio.ImageIO.read(pack.resolve("shime1.png").toFile());
        assert thumbnail != null && thumbnail.getWidth() == 64 && thumbnail.getHeight() == 64;
        for (int y = 0; y < thumbnail.getHeight(); y++)
            for (int x = 0; x < thumbnail.getWidth(); x++)
                assert (thumbnail.getRGB(x, y) >>> 24) == 0 : "Moves thumbnail must stay invisible";
        var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        Document actions = parser.parse(pack.resolve("conf/actions.xml").toFile());
        Document behaviors = parser.parse(pack.resolve("conf/behaviors.xml").toFile());
        for (String move : new String[] {"Fall", "Dragged", "Thrown"})
        {
            assert named(behaviors, "Behavior", move) != null : move;
            Element action = named(actions, "Action", move);
            assert action != null : move;
            assert Class.forName(action.getAttribute("Class"), false, MovesPackTest.class.getClassLoader()) != null;
            var poses = action.getElementsByTagName("Pose");
            assert poses.getLength() > 0 : move;
            for (int i = 0; i < poses.getLength(); i++)
            {
                String sprite = ((Element) poses.item(i)).getAttribute("Image");
                assert sprite.startsWith("/") && (Files.isRegularFile(pack.resolve(sprite.substring(1)))
                    || com.group_finity.mascot.image.SpriteTint.virtual(sprite.substring(1, sprite.length() - 4)) != null) : sprite;
            }
        }
        var catalog = MoveCatalog.shippedDocuments();
        assert catalog.size() == 2;
        assert named(catalog.get(0), "Action", "Ember").getAttribute("Class").endsWith(".MoveProjectile");
        assert named(catalog.get(1), "Behavior", "Ember") != null;
        var generatedPoses = catalog.get(0).getElementsByTagName("Pose");
        com.group_finity.mascot.image.SpriteTint.setColors(com.group_finity.mascot.MoveCatalog.parseColors(com.group_finity.mascot.BattleData.read("type-colors.txt")));
        for (int i = 0; i < generatedPoses.getLength(); i++)
        {
            String sprite = ((Element) generatedPoses.item(i)).getAttribute("Image");
            assert Files.isRegularFile(pack.resolve(sprite.substring(1)))
                || com.group_finity.mascot.image.SpriteTint.virtual(sprite.substring(1, sprite.length() - 4)) != null : sprite;
        }

        Path koaibo = Path.of("img", "koaibo", "conf");
        Document casterActions = parser.parse(koaibo.resolve("actions.xml").toFile());
        assert casterActions.getDocumentElement().getAttribute("HP").equals("100");
        assert !casterActions.getDocumentElement().hasAttribute("BaseHP");
        Document casterBehaviors = parser.parse(koaibo.resolve("behaviors.xml").toFile());
        assert named(casterBehaviors, "Behavior", "CastMove") != null;
        assert named(casterBehaviors, "Behavior", "CastEmber") != null;
        Element cast = named(casterActions, "Action", "CastMove");
        assert cast != null && cast.getAttribute("BornMascot").equals("moves");
        assert cast.getAttribute("BornOwned").equals("true");
        assert cast.getAttribute("BornBehavior").contains("SelectedMove");
        assert casterActions.getElementsByTagName("PersonalMoves").getLength() == 1;
        assert named(casterActions, "Move", "Visor Beam").getAttribute("Behavior").equals("VisorBeamAttack");
        assert named(casterBehaviors, "Behavior", "VisorBeamAttack") != null;
        Element visor = named(casterActions, "Action", "VisorBeamAttack");
        assert visor.getAttribute("BeamMoveHitEffect").equals("Damage");
        assert !visor.hasAttribute("BeamHitEffect");
        var mouseKill = named(casterActions, "Action", "VisorBeamMouseKill");
        var mouseKillBeam = (Element) mouseKill.getElementsByTagName("ActionReference").item(0);
        assert mouseKillBeam.getAttribute("BeamHitEffect").equals("Damage");
        assert mouseKillBeam.getAttribute("BeamHitZone").equals("Impact");
        assert visor.getAttribute("BeamHitPower").equals("90");
        assert visor.getAttribute("BeamHitCategory").equals("Special");
        var restricted = new com.group_finity.mascot.config.Configuration();
        var profile = parser.parse(new java.io.ByteArrayInputStream(
            ("<Mascot Ability='Earth Eater'><Abilities><Ability Name='Static'/></Abilities>"
             + "<Moveset><Move Name='Ember'/></Moveset><PersonalMoves><Move Name='Zap' Behavior='ZapAction'/></PersonalMoves></Mascot>").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        restricted.load(new com.group_finity.mascot.config.Entry(profile.getDocumentElement()), "fixture");
        assert restricted.getBattleAbilities().equals(java.util.List.of("Earth Eater", "Static"));
        assert restricted.getPersonalMoveBehavior("Zap").equals("ZapAction");
        assert !restricted.canLearnMove("Zap");
        // A pack's later file (behaviors.xml) must not wipe the cast origins an earlier one (actions.xml) declared.
        var origins = new com.group_finity.mascot.config.Configuration();
        origins.load(new com.group_finity.mascot.config.Entry(parser.parse(new java.io.ByteArrayInputStream(
            "<Mascot><MoveOrigin X='1' Y='2'/></Mascot>".getBytes(java.nio.charset.StandardCharsets.UTF_8))).getDocumentElement()), "fixture");
        origins.load(new com.group_finity.mascot.config.Entry(parser.parse(new java.io.ByteArrayInputStream(
            "<Mascot/>".getBytes(java.nio.charset.StandardCharsets.UTF_8))).getDocumentElement()), "fixture");
        assert origins.moveOriginCount() == 1 : "cast origin survives a later load";
        assert restricted.canLearnMove("Ember") && !restricted.canLearnMove("Other");
        assert new com.group_finity.mascot.config.Configuration().canLearnMove("Other");

        // The roster supplies types and abilities to a pack that declares none, and the pack's XML wins.
        var listed = new com.group_finity.mascot.config.Configuration();
        listed.load(new com.group_finity.mascot.config.Entry(parser.parse(new java.io.ByteArrayInputStream(
            "<Mascot/>".getBytes(java.nio.charset.StandardCharsets.UTF_8))).getDocumentElement()), "Mossfly (Orange)");
        var mossfly = listed.getBattleStats();
        assert mossfly.type().equals("Bug") && mossfly.secondaryType().equals("Grass") && mossfly.ability().equals("Levitate");
        assert listed.getBattleAbilities().equals(java.util.List.of("Levitate"));
        var declared = new com.group_finity.mascot.config.Configuration();
        declared.load(new com.group_finity.mascot.config.Entry(parser.parse(new java.io.ByteArrayInputStream(
            "<Mascot Type='Water' SecondaryType='Ice'/>".getBytes(java.nio.charset.StandardCharsets.UTF_8))).getDocumentElement()), "Paimon");
        assert declared.getBattleStats().type().equals("Water") && declared.getBattleStats().secondaryType().equals("Ice");

        // A personal move declared Like a shared move takes its type, power, accuracy, category and effects but keeps its own animation.
        var likeProfile = parser.parse(new java.io.ByteArrayInputStream(("<Mascot><ActionList>"
            + "<Action Name='Slash' Type='Embedded' Class='com.group_finity.mascot.action.Animate' ForceEffect='Damage' ForceTarget='Contact'/>"
            + "<Action Name='Cast' Type='Sequence'><ActionReference Name='Slash'/></Action>"
            + "</ActionList><BehaviorList><Behavior Name='Slash' Frequency='0'/><Behavior Name='Cast' Frequency='0'/></BehaviorList>"
            + "<PersonalMoves><Move Name='Hunt' Behavior='Cast' Like='X-Scissor'/></PersonalMoves><MoveAnimations Contact='Cast' Beam='Slash' Hurt='Cast'/></Mascot>").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var likeConfig = new com.group_finity.mascot.config.Configuration();
        likeConfig.load(new com.group_finity.mascot.config.Entry(likeProfile.getDocumentElement()), "fixture");
        assert likeConfig.getPersonalLike("Hunt").equals("X-Scissor");
        assert "Cast".equals(likeConfig.getMoveAnimation("contact")) && "Slash".equals(likeConfig.getMoveAnimation("Beam")) && likeConfig.getMoveAnimation("orb") == null && "Cast".equals(likeConfig.getMoveAnimation("hurt"));
        likeConfig.applyPersonalLikes(loadPack("moves"));
        var slash = likeConfig.getActionBuilderFor("Slash").getParams();
        assert slash.get("ForcePower").equals("80") && slash.get("ForceType").equals("Bug") && slash.get("ForceCategory").equals("Physical");

        // Move details resolve from the real packs.
        var shared = loadPack("moves");
        var ember = MoveInfo.from("Ember", shared.getMoveParams("Ember"));
        assert ember.type().equals("Fire") && ember.category().equals("Special") && ember.power() == 40;
        assert ember.effects().equals(java.util.List.of("10% chance to burn the target"));
        var swords = MoveInfo.from("Swords Dance", shared.getMoveParams("Swords Dance"));
        assert swords.category().equals("Status") && swords.power() == 0 && swords.type().equals("Normal");
        assert swords.effects().equals(java.util.List.of("Sharply raise the user's Attack by 2"));
        var caster = loadPack("koaibo");
        var beam = MoveInfo.from("Visor Beam", caster.getMoveParams(caster.getPersonalMoveBehavior("Visor Beam")));
        assert beam.type().equals("Electric") && beam.category().equals("Special") && beam.power() == 90;
        assert caster.getMoveParams("NoSuchMove").isEmpty();
        System.out.println("MovesPackTest OK");
    }

    private static com.group_finity.mascot.config.Configuration loadPack(String set) throws Exception
    {
        var config = new com.group_finity.mascot.config.Configuration();
        var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        for (String file : new String[] { "actions.xml", "behaviors.xml" })
            config.load(new com.group_finity.mascot.config.Entry(
                parser.parse(Path.of("img", set, "conf", file).toFile()).getDocumentElement()), set);
        if (set.equals("moves"))
            for (Document generated : MoveCatalog.shippedDocuments())
                config.load(new com.group_finity.mascot.config.Entry(generated.getDocumentElement()), set);
        return config;
    }

    private static Element named(Document document, String tag, String name)
    {
        var nodes = document.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++)
        {
            Element element = (Element) nodes.item(i);
            if (element.getAttribute("Name").equals(name)) return element;
        }
        return null;
    }
}
