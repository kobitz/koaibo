import com.group_finity.mascot.dice.DieRenderer;
import com.group_finity.mascot.dice.Polyhedron;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;

/** Renders sprite-only dice packs for Kilkakon's stock Shimeji-ee. */
public final class GenerateDicePack {
    private static final int[] SIDES = {4, 6, 8, 10, 12, 20};
    private static final int TUMBLE_FRAMES = 14;
    private static final int BOUNCE_FRAMES = 8;
    private static final int SETTLE_FRAMES = 5;
    private static final int RESULT_TICKS = 40;
    private static final String EMBEDDED = "com.group_finity.mascot.action.";
    private static final String ON_FLOOR = "mascot.environment.floor.isOn(mascot.anchor)";
    private static final String XML_HEADER = """
        <?xml version="1.0" encoding="UTF-8"?>
        <Mascot xmlns="http://www.group-finity.com/Mascot">
        """;

    private final int size;
    private final int canvas;
    private final int anchorY;

    private GenerateDicePack(int sides) {
        size = sides == 10 ? 96 : 64;
        canvas = size + 32;
        anchorY = canvas - 4;
    }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args[0]).resolve("img");
        for (int sides : SIDES) {
            Path pack = output.resolve("Dice d" + sides);
            new GenerateDicePack(sides).createPack(pack, Polyhedron.of(sides));
        }
    }

    private void createPack(Path pack, Polyhedron solid) throws IOException {
        Files.createDirectories(pack.resolve("conf"));
        Color color = DieRenderer.defaultColor(solid.sides);
        Rotation start = Rotation.axis(1, 0, 0, 0.4);
        Rotation bounceEnd = Rotation.axis(0.68, 0.44, 0.59, 0.92).times(start);
        Rotation[] rests = restingRotations(solid, bounceEnd);
        sprite(pack, "shime1", solid, rests[solid.sides], color, 0, true, 1, 0);

        var actions = new StringBuilder(XML_HEADER).append("  <ActionList>\n");
        var fall = new StringBuilder();
        for (int i = 0; i < TUMBLE_FRAMES; i++) {
            double angle = 2 * Math.PI * i / TUMBLE_FRAMES;
            Rotation rotation = Rotation.axis(0.75, 0.49, 0.44, angle).times(start);
            String name = frameName("tumble", i + 1);
            sprite(pack, name, solid, rotation, color, 0, false, 0, 0);
            pose(fall, name, 1);
        }
        animation(actions, "Falling", "Embedded", " Class=\"" + EMBEDDED + "Fall\"", fall);
        var bounce = new StringBuilder();
        for (int i = 0; i < BOUNCE_FRAMES; i++) {
            double t = i / (double) (BOUNCE_FRAMES - 1);
            Rotation rotation = Rotation.axis(0.68, 0.44, 0.59, (t * 2 * Math.PI) + 0.92 * t).times(start);
            int height = (int) Math.round(15 * Math.sin(Math.PI * t));
            String name = frameName("bounce", i + 1);
            sprite(pack, name, solid, rotation, color, height, true, 0, 0);
            pose(bounce, name, 1);
        }
        animation(actions, "Bounce", "Animate", condition(ON_FLOOR), bounce);
        var drag = new StringBuilder();
        pose(drag, "shime1", 1);
        animation(actions, "Pinched", "Embedded", " Class=\"" + EMBEDDED + "Dragged\" OffsetY=\"" + (28 * size / 64) + "\"", drag);
        actions.append("    <Action Name=\"Dragged\" Type=\"Sequence\" Loop=\"true\">\n")
            .append("      <ActionReference Name=\"Pinched\"/>\n    </Action>\n");

        for (String which : new String[] {"Fall", "Thrown", "RollDice", "ChaseMouse"}) {
            actions.append("    <Action Name=\"").append(which).append("\" Type=\"Sequence\" Loop=\"false\">\n");
            actions.append("      <ActionReference Name=\"Falling\"");
            if (which.equals("Thrown")) {
                actions.append(" InitialVX=\"${mascot.environment.cursor.dx}\" InitialVY=\"${mascot.environment.cursor.dy}\"");
            }
            actions.append("/>\n      <ActionReference Name=\"Bounce\"/>\n");
            actions.append("      <Action Type=\"Embedded\" Class=\"" + EMBEDDED + "Offset\" X=\"${mascot.lookRight ? -2 : 2}\"")
                .append(condition("!" + ON_FLOOR + " && mascot.environment.wall.isOn(mascot.anchor)"))
                .append("/>\n    </Action>\n");
        }

        for (int value = 1; value <= solid.sides; value++) {
            String result = frameName("result", value);
            String numbered = frameName("badge", value);
            var settle = new StringBuilder();
            Rotation rest = rests[value];
            for (int i = 1; i < SETTLE_FRAMES; i++) {
                double t = i / (double) SETTLE_FRAMES;
                double eased = 1 - Math.pow(1 - t, 2);
                String name = frameName(result + "_settle", i);
                sprite(pack, name, solid, bounceEnd.interpolate(rest, eased), color, 0, true, eased, 0);
                pose(settle, name, i < 3 ? 1 : 2);
            }
            sprite(pack, result, solid, rest, color, 0, true, 1, 0);
            sprite(pack, numbered, solid, rest, color, 0, true, 1, value);
            pose(settle, numbered, RESULT_TICKS);
            animation(actions, "Reveal" + value, "Animate", condition(ON_FLOOR), settle);

            var hold = new StringBuilder();
            pose(hold, result, 1);
            animation(actions, "Hold" + value, "Stay", condition(ON_FLOOR), hold);
            actions.append("    <Action Name=\"Result").append(value).append("\" Type=\"Sequence\" Loop=\"false\">\n")
                .append("      <ActionReference Name=\"Reveal").append(value).append("\"/>\n")
                .append("      <ActionReference Name=\"Hold").append(value).append("\"/>\n")
                .append("    </Action>\n");
        }
        actions.append("  </ActionList>\n</Mascot>\n");
        Files.writeString(pack.resolve("conf/actions.xml"), actions);
        Files.writeString(pack.resolve("conf/behaviors.xml"), behaviors(solid.sides));
    }

    private static String behaviors(int sides) {
        var xml = new StringBuilder(XML_HEADER).append("""
              <BehaviorList>
                <Behavior Name="Dragged" Frequency="0" Hidden="true"/>
            """);
        for (String name : new String[] {"Fall", "Thrown", "RollDice", "ChaseMouse"}) {
            xml.append("    <Behavior Name=\"").append(name).append("\" Frequency=\"0\"");
            if (!name.equals("RollDice")) xml.append(" Hidden=\"true\"");
            xml.append(">\n      <NextBehaviorList Add=\"false\">\n");
            for (int value = 1; value <= sides; value++) {
                next(xml, "Result" + value, ON_FLOOR);
            }
            next(xml, "Fall", "!" + ON_FLOOR);
            xml.append("      </NextBehaviorList>\n    </Behavior>\n");
        }
        for (int value = 1; value <= sides; value++) {
            xml.append("    <Behavior Name=\"Result").append(value).append("\" Frequency=\"0\" Hidden=\"true\">\n")
                .append("      <NextBehaviorList Add=\"false\">\n");
            next(xml, "Fall", null);
            xml.append("      </NextBehaviorList>\n    </Behavior>\n");
        }
        return xml.append("  </BehaviorList>\n</Mascot>\n").toString();
    }

    private static void next(StringBuilder xml, String name, String when) {
        xml.append("        <BehaviorReference Name=\"").append(name).append("\" Frequency=\"1\"");
        if (when != null) xml.append(condition(when));
        xml.append("/>\n");
    }

    private static String condition(String expression) {
        return " Condition=\"#{" + expression.replace("&", "&amp;") + "}\"";
    }

    private static void animation(StringBuilder xml, String name, String type, String attributes, StringBuilder poses) {
        xml.append("    <Action Name=\"").append(name).append("\" Type=\"").append(type).append("\"")
            .append(attributes).append(">\n      <Animation>\n").append(poses)
            .append("      </Animation>\n    </Action>\n");
    }

    private void pose(StringBuilder xml, String name, int duration) {
        xml.append("        <Pose Image=\"/").append(name).append(".png\" ImageRight=\"/").append(name)
            .append(".png\" ImageAnchor=\"").append(canvas / 2).append(",").append(anchorY)
            .append("\" Velocity=\"0,0\" Duration=\"").append(duration).append("\"/>\n");
    }

    private static String frameName(String stem, int index) {
        return String.format(Locale.ROOT, "%s_%02d", stem, index);
    }

    private void sprite(Path pack, String name, Polyhedron solid, Rotation rotation, Color color,
                               int height, boolean groundAligned, double upright, int badge) throws IOException {
        var die = DieRenderer.render(solid, rotation.matrix(), size, color, upright);
        int bottom = groundAligned ? alphaBottom(die) : size - 1;
        int top = anchorY - 1 - bottom - height;
        var sprite = new BufferedImage(canvas, canvas, BufferedImage.TYPE_INT_ARGB);
        var g = sprite.createGraphics();
        g.drawImage(die, (canvas - size) / 2, top, null);
        if (badge != 0) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            String label = Integer.toString(badge);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
            int width = Math.max(24, g.getFontMetrics().stringWidth(label) + 12);
            int x = (canvas - width) / 2;
            int y = Math.max(1, top + alphaTop(die) - 24);
            g.setColor(new Color(26, 23, 30));
            g.fillRoundRect(x, y, width, 21, 16, 16);
            g.setColor(color.brighter());
            g.drawRoundRect(x, y, width, 21, 16, 16);
            g.setColor(Color.WHITE);
            g.drawString(label, (canvas - g.getFontMetrics().stringWidth(label)) / 2, y + 16);
        }
        g.dispose();
        ImageIO.write(sprite, "png", pack.resolve(name + ".png").toFile());
    }

    private static int alphaTop(BufferedImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            if (rowVisible(image, y)) return y;
        }
        throw new IllegalStateException("Empty sprite");
    }

    private static int alphaBottom(BufferedImage image) {
        for (int y = image.getHeight() - 1; y >= 0; y--) {
            if (rowVisible(image, y)) return y;
        }
        throw new IllegalStateException("Empty sprite");
    }

    private static boolean rowVisible(BufferedImage image, int y) {
        for (int x = 0; x < image.getWidth(); x++) {
            if ((image.getRGB(x, y) >>> 24) != 0) return true;
        }
        return false;
    }

    /** Try each support face and yaw, favoring readable results and short rotations from the bounce. */
    private static Rotation[] restingRotations(Polyhedron solid, Rotation bounceEnd) {
        var results = new Rotation[solid.sides + 1];
        var quality = new double[results.length];
        for (double[] normal : solid.normals) {
            double tilt = Math.acos(Math.max(-1, Math.min(1, normal[1])));
            Rotation flat = Math.hypot(normal[0], normal[2]) < 1e-9
                ? Rotation.axis(1, 0, 0, tilt)
                : Rotation.axis(-normal[2], 0, normal[0], tilt);
            for (int step = 0; step < 72; step++) {
                Rotation rotation = Rotation.axis(0, 1, 0, step * Math.PI / 36).times(flat);
                double[] matrix = rotation.matrix();
                int face = DieRenderer.largestVisibleFace(solid, matrix);
                int value = solid.numbers[face];
                double[] n = solid.normals[face];
                double facing = matrix[6] * n[0] + matrix[7] * n[1] + matrix[8] * n[2];
                double score = 2 * facing + Math.abs(bounceEnd.dot(rotation));
                if (score > quality[value]) {
                    results[value] = rotation;
                    quality[value] = score;
                }
            }
        }
        for (int value = 1; value <= solid.sides; value++) {
            if (results[value] == null) throw new IllegalStateException("No resting pose for d" + solid.sides + " result " + value);
        }
        return results;
    }

    private record Rotation(double w, double x, double y, double z) {
        static Rotation axis(double x, double y, double z, double angle) {
            double scale = Math.sin(angle / 2) / Math.sqrt(x * x + y * y + z * z);
            return new Rotation(Math.cos(angle / 2), x * scale, y * scale, z * scale);
        }

        Rotation times(Rotation b) {
            return new Rotation(w * b.w - x * b.x - y * b.y - z * b.z,
                w * b.x + x * b.w + y * b.z - z * b.y,
                w * b.y - x * b.z + y * b.w + z * b.x,
                w * b.z + x * b.y - y * b.x + z * b.w);
        }

        double dot(Rotation b) {
            return w * b.w + x * b.x + y * b.y + z * b.z;
        }

        Rotation interpolate(Rotation b, double t) {
            double sign = dot(b) < 0 ? -1 : 1;
            double aWeight = 1 - t;
            double bWeight = t * sign;
            var mixed = new Rotation(aWeight * w + bWeight * b.w, aWeight * x + bWeight * b.x,
                aWeight * y + bWeight * b.y, aWeight * z + bWeight * b.z);
            double length = Math.sqrt(mixed.dot(mixed));
            return new Rotation(mixed.w / length, mixed.x / length, mixed.y / length, mixed.z / length);
        }

        double[] matrix() {
            return new double[] {
                1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y),
                2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x),
                2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)
            };
        }
    }
}
