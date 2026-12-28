package com.group_finity.mascot;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The shared move list in {@code img/moves/conf/moves.txt}. One line per move:
 * <pre>Name | Type | Physical/Special/Status | Power | Accuracy | Style [| key=value, key=value]</pre>
 * Each line is turned into an action and a hidden behavior of the "moves" image set when it loads, so a new
 * move needs no XML. Styles: {@code orb} (a sphere that flies at the target, so it works in any direction),
 * {@code contact} (a faster, shorter orb) and {@code beam} (the existing beam attack) and {@code self} (a Status move that applies its effects to the caster). Options: {@code color}
 * ({@code #RRGGBB}, overrides the type colour from {@code type-colors.txt}) and {@code speed} (orb ticks to
 * hold, default 4). Moves with an unknown style or bad numbers are skipped with a warning.
 */
public final class MoveCatalog
{
    private static final Logger log = Logger.getLogger(MoveCatalog.class.getName());
    private static final String NS = "http://www.group-finity.com/Mascot";
    public static final String DEFAULT_COLOR = "#A8A878";

    public record Spec(String name, String type, String category, int power, int accuracy, String style, Map<String, String> options) { }

    private MoveCatalog() { }

    public static List<Spec> parse(String text)
    {
        List<Spec> specs = new ArrayList<>();
        int number = 0;
        for (String raw : text.split("\\R"))
        {
            number++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|", -1);
            for (int i = 0; i < f.length; i++) f[i] = f[i].strip();
            try
            {
                if (f.length < 6 || f[0].isEmpty() || f[1].isEmpty()) throw new IllegalArgumentException("expected Name | Type | Category | Power | Accuracy | Style");
                String category = switch (f[2].toLowerCase(Locale.ROOT))
                {
                    case "physical" -> "Physical";
                    case "special" -> "Special";
                    case "status" -> "Status";
                    default -> throw new IllegalArgumentException("category must be Physical, Special or Status");
                };
                String style = f[5].toLowerCase(Locale.ROOT);
                if (!List.of("orb", "contact", "beam", "self", "area", "substitute").contains(style)) throw new IllegalArgumentException("unknown style " + f[5]);
                int power = Integer.parseInt(f[3]);
                int accuracy = Integer.parseInt(f[4]);
                if (power < 0 || accuracy < 1 || accuracy > 100) throw new IllegalArgumentException("power must be 0 or more and accuracy 1-100");
                if (category.equals("Status") != (power == 0)) throw new IllegalArgumentException("a Status move has power 0 and every other move has power above 0");
                if ((style.equals("self") || style.equals("substitute")) && !category.equals("Status")) throw new IllegalArgumentException("only Status moves can use the self style");
                if (f[0].matches(".*[\"<>&].*")) throw new IllegalArgumentException("name may not contain quotes, < > or &");
                Map<String, String> options = new LinkedHashMap<>();
                if (f.length > 6 && !f[6].isEmpty())
                    for (String pair : f[6].split(","))
                    {
                        int eq = pair.indexOf('=');
                        if (eq > 0) options.put(pair.substring(0, eq).strip().toLowerCase(Locale.ROOT), pair.substring(eq + 1).strip());
                    }
                if (style.equals("area"))
                {
                    int radius = Integer.parseInt(options.getOrDefault("radius", "120"));
                    if (radius < 1 || radius > 512) throw new IllegalArgumentException("area radius must be 1–512");
                }
                for (String key : List.of("kbx", "kby", "kbdamage")) {
                    if (!options.containsKey(key)) continue;
                    String optionValue = options.get(key);
                    if (key.equals("kbdamage")) {
                        int gain = Integer.parseInt(optionValue);
                        if (gain < 0 || gain > Knockback.MAX) throw new IllegalArgumentException("kbdamage must be 0-999");
                    } else {
                        double velocity = Double.parseDouble(optionValue);
                        if (!Double.isFinite(velocity) || Math.abs(velocity) > 256)
                            throw new IllegalArgumentException(key + " must be -256 to 256");
                    }
                }
                String look = options.get("beam");
                if (look != null && !List.of("visor", "lightning", "wavy").contains(look.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("beam must be visor, lightning or wavy");
                String from = options.get("from");
                if (from != null && !List.of("caster", "sky").contains(from.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("from must be caster or sky");
                if (look != null && !style.equals("beam")) throw new IllegalArgumentException("beam option needs the beam style");
                if (from != null && !List.of("beam", "orb", "area").contains(style))
                    throw new IllegalArgumentException("from option needs the beam, orb or area style");
                String center = options.get("center");
                if (center != null && !(style.equals("area") && center.equalsIgnoreCase("self") && from == null))
                    throw new IllegalArgumentException("center must be self on an area move without a from option");
                if ("sky".equalsIgnoreCase(from) && options.getOrDefault("reverse", "").matches("(?i)yes|true"))
                    throw new IllegalArgumentException("a move cannot start from the sky and reverse");
                if (options.containsKey("range"))
                {
                    int range = Integer.parseInt(options.get("range"));
                    if (range < 0 || range > 4000) throw new IllegalArgumentException("range must be 0 (unlimited) to 4000");
                }
                String impact = options.get("impact");
                if (impact != null && (!List.of("slash", "twister").contains(impact)
                        || !List.of("contact", "orb", "area").contains(style)))
                    throw new IllegalArgumentException("impact must be slash or twister on a contact, orb or area move");
                if (options.containsKey("priority")) Integer.parseInt(options.get("priority"));
                for (String key : List.of("tail", "stream", "reverse", "tailsprite"))
                    if (options.containsKey(key) && !(style.equals("orb") || (style.equals("area") && key.equals("tail"))))
                        throw new IllegalArgumentException(key + " needs the orb style" + (key.equals("tail") ? " (or area)" : ""));
                if (options.containsKey("tailsprite") && !options.containsKey("tail")) options.put("tail", "yes");
                if (options.containsKey("tail") && tailCount(options.get("tail")) < 1) throw new IllegalArgumentException("tail must be a number from 1 to 12, or yes");
                if (options.containsKey("stream") && streamTicks(options.get("stream")) < 1) throw new IllegalArgumentException("stream must be a number of seconds from 0.2 to 10, or yes");
                if (options.containsKey("reverse") && !options.get("reverse").matches("(?i)yes|true|no|false")) throw new IllegalArgumentException("reverse must be yes or no");
                for (String key : List.of("width", "span"))
                    if (options.containsKey(key))
                    {
                        if (!style.equals("beam")) throw new IllegalArgumentException(key + " needs the beam style");
                        double size = Double.parseDouble(options.get(key));
                        if (size < 1 || size > 256) throw new IllegalArgumentException(key + " must be 1-256");
                    }
                if (!MoveEffect.valid(options.get("effect"))) throw new IllegalArgumentException("unreadable effect " + options.get("effect"));
                if (category.equals("Status") && MoveEffect.parse(options.get("effect")).stream().anyMatch(e -> e.isDamageRule() && !e.isFieldRule()))
                    throw new IllegalArgumentException("hit count and recoil require a damaging move");
                specs.add(new Spec(f[0], f[1], category, power, accuracy, style, options));
            }
            catch (IllegalArgumentException bad)
            {
                log.log(Level.WARNING, "moves.txt line {0} skipped: {1}", new Object[] { number, bad.getMessage() });
            }
        }
        return specs;
    }

    /** {@code Type | #RRGGBB} lines of {@code type-colors.txt}, keyed by lower case type name. */
    public static Map<String, String> parseColors(String text)
    {
        Map<String, String> colors = new LinkedHashMap<>();
        for (String raw : text.split("\\R"))
        {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|");
            if (f.length >= 2 && f[1].strip().matches("#[0-9A-Fa-f]{6}")) colors.put(f[0].strip().toLowerCase(Locale.ROOT), f[1].strip().toUpperCase(Locale.ROOT));
        }
        return colors;
    }

    public static String colorOf(Spec spec, Map<String, String> colors)
    {
        String own = spec.options().get("color");
        if (own != null && own.matches("#[0-9A-Fa-f]{6}")) return own.toUpperCase(Locale.ROOT);
        return colors.getOrDefault(spec.type().toLowerCase(Locale.ROOT), DEFAULT_COLOR);
    }

    /** Sprite name stem of a type's orb, for example {@code orb_fire}; unknown types use the normal orb. */
    public static String orbStem(Spec spec, Map<String, String> colors)
    {
        String own = spec.options().get("color");
        if (own != null && own.matches("#[0-9A-Fa-f]{6}")) return "orb_x" + own.substring(1).toLowerCase(Locale.ROOT);
        String key = spec.type().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return colors.containsKey(spec.type().toLowerCase(Locale.ROOT)) && !key.isEmpty() ? "orb_" + key : "orb_base";
    }

    /** Segments in a tail: {@code yes} means 5, otherwise a number from 1 to 12; 0 when unreadable. */
    public static int tailCount(String value)
    {
        if (value == null) return 0;
        if (value.equalsIgnoreCase("yes") || value.equalsIgnoreCase("true")) return 5;
        try { int n = Integer.parseInt(value.strip()); return n >= 1 && n <= 12 ? n : 0; }
        catch (NumberFormatException bad) { return 0; }
    }

    /** Length of a stream in ticks (25 per second): {@code yes} means one second, otherwise 0.2 to 10 seconds; 0 when unreadable. */
    public static int streamTicks(String value)
    {
        if (value == null) return 0;
        if (value.equalsIgnoreCase("yes") || value.equalsIgnoreCase("true")) return 25;
        try { double seconds = Double.parseDouble(value.strip()); return seconds >= .2 && seconds <= 10 ? (int) Math.round(seconds * 25) : 0; }
        catch (NumberFormatException bad) { return 0; }
    }

    /** Ticks between the orbs of a stream. */
    public static final int STREAM_GAP = 3;

    /**
     * Sprite stems for a name under img/moves: {@code name.png} alone, else {@code name1, name2, ...}, else {@code name_0, name_1, ...}
     * (the generated orbs), each numbering continuing while the next file exists. Empty when nothing matches.
     */
    public static List<String> spritesFor(String stem)
    {
        if (stem == null || !stem.matches("[A-Za-z0-9_\\-]+")) return List.of();
        var dir = java.nio.file.Path.of("img", "moves");
        if (java.nio.file.Files.isRegularFile(dir.resolve(stem + ".png"))) return List.of(stem);
        for (String[] shape : new String[][] { { "", "1" }, { "_", "0" } })
        {
            List<String> found = new ArrayList<>();
            for (int i = Integer.parseInt(shape[1]); i < 20 && java.nio.file.Files.isRegularFile(dir.resolve(stem + shape[0] + i + ".png")); i++)
                found.add(stem + shape[0] + i);
            if (!found.isEmpty()) return found;
        }
        return List.of();
    }

    /** The orb sprites of a move: its sprite= option, else files named after its type (fire1.png, rock.png), else the generated type orb. */
    public static List<String> orbSprites(Spec spec, Map<String, String> colors)
    {
        String own = spec.options().get("sprite");
        if (own != null)
        {
            var found = spritesFor(own);
            if (!found.isEmpty()) return found;
        }
        String key = spec.type().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (own == null && !spec.options().containsKey("color") && colors.containsKey(spec.type().toLowerCase(Locale.ROOT)))
        {
            var typed = spritesFor(key);
            if (!typed.isEmpty()) return typed;
        }
        var generated = spritesFor(orbStem(spec, colors));
        return generated.isEmpty() ? List.of(orbStem(spec, colors) + "_0", orbStem(spec, colors) + "_1", orbStem(spec, colors) + "_2") : generated;
    }

    /** Distance in pixels at scale 1, including positive priority. Zero means unlimited. */
    public static int rangeOf(Spec spec)
    {
        int fallback = switch (spec.style()) {
            case "contact" -> 300;
            case "orb", "area" -> 500;
            case "beam" -> 1000;
            default -> 0;
        };
        int base = optionNumber(spec, "range", fallback);
        int priority = optionNumber(spec, "priority", 0);
        return (int) Math.min(Integer.MAX_VALUE, base * (1L + Math.max(0, priority)));
    }

    private static int optionNumber(Spec spec, String key, int fallback)
    {
        try { return Integer.parseInt(spec.options().getOrDefault(key, Integer.toString(fallback))); }
        catch (NumberFormatException keepDefault) { return fallback; }
    }

    /** Name of the hidden burst behavior an area move plays on arrival. */
    public static String burstName(String move) { return move + BURST_SUFFIX; }
    public static final String BURST_SUFFIX = "#burst";
    public static final int RING_RADIUS = 120;

    public static String actionsXml(List<Spec> specs, Map<String, String> colors)
    {
        StringBuilder xml = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?>\n<Mascot xmlns=\"" + NS + "\">\n<ActionList>\n");
        for (String impact : List.of("slash", "twister")) {
            if (specs.stream().anyMatch(s -> impact.equals(s.options().get("impact")) && !s.style().equals("area"))) {
                xml.append("<Action Name=\"").append(impactName(impact))
                    .append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.SelfDestruct\">\n<Animation>");
                appendImpact(xml, impact);
                xml.append("</Animation></Action>\n");
            }
        }
        for (Spec s : specs)
        {
            String effects = s.options().getOrDefault("effect", "");
            if (s.style().equals("contact") && !s.category().equals("Status")) effects = effects.isEmpty() ? "contact" : effects + "/contact";
            String effectAttr = effects.isEmpty() ? "" : " ForceEffects=\"" + effects + "\"";
            if (s.style().equals("self"))
            {
                xml.append("<Action Name=\"").append(s.name()).append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.SelfDestruct\" ForceSelf=\"true\" ForceType=\"")
                    .append(s.type()).append("\" ForceCategory=\"Status\"").append(effectAttr)
                    .append(">\n<Animation><Pose Image=\"/beam_host.png\" ImageAnchor=\"32,32\" Velocity=\"0,0\" Duration=\"1\"/></Animation></Action>\n");
                continue;
            }
            if (s.style().equals("substitute"))
            {
                boolean supplied = java.nio.file.Files.isRegularFile(java.nio.file.Path.of("img", "moves", "substitute_doll.png"));
                String image = supplied ? "/substitute_doll.png" : "/orb_base_0.png";
                String anchor = supplied ? "125,249" : "32,63";
                xml.append("<Action Name=\"").append(s.name()).append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.Animate\"")
                    .append(" ForceSubstitute=\"true\" SubstituteScale=\"").append(supplied ? ".24" : "1").append("\" ForceType=\"").append(s.type()).append("\" ForceCategory=\"Status\">\n")
                    .append("<Animation><Pose Image=\"").append(image).append("\" ImageAnchor=\"").append(anchor)
                    .append("\" Velocity=\"0,0\" Duration=\"2147483647\"/></Animation></Action>\n");
                continue;
            }
            boolean area = s.style().equals("area");
            String prefix = s.style().equals("beam") ? "BeamHit" : "Force";
            String launch = "";
            for (String key : List.of("KnockbackX", "KnockbackY", "KBDamage")) {
                String option = key.replace("Knockback", "kb").toLowerCase(Locale.ROOT);
                if (s.options().containsKey(option))
                    launch += " " + prefix + key + "=\"" + s.options().get(option) + "\"";
            }
            String reach = " MoveRange=\"" + rangeOf(s) + "\" MoveStyle=\"" + s.style() + "\"";
            String common = reach + launch + " ForceTarget=\"" + (area ? "Area" : "Contact") + "\" ForceRange=\""
                + (area ? s.options().getOrDefault("radius", "120") : "0") + "\" ForcePower=\"" + s.power() + "\" ForceType=\"" + s.type()
                + "\" ForceCategory=\"" + s.category() + "\" ForceAccuracy=\"" + s.accuracy() + "\"";
            if (s.style().equals("beam"))
            {
                String look = s.options().getOrDefault("beam", "visor").toLowerCase(Locale.ROOT);
                boolean lightning = look.equals("lightning"), wavy = look.equals("wavy");
                String width = s.options().getOrDefault("width", lightning ? "4" : wavy ? "6" : "5");
                String span = s.options().getOrDefault("span", lightning || wavy ? "0" : "62");
                boolean sky = "sky".equalsIgnoreCase(s.options().get("from"));
                xml.append("<Action Name=\"").append(s.name()).append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.BeamAttack\"")
                    .append(reach).append(launch)
                    .append(effects.isEmpty() ? "" : " BeamHitEffects=\"" + effects + "\"").append(" BeamMoveHitEffect=\"Damage\" BeamHitType=\"").append(s.type()).append("\" BeamHitPower=\"").append(s.power())
                    .append("\" BeamHitAccuracy=\"").append(s.accuracy()).append("\" BeamHitCategory=\"").append(s.category())
                    .append("\" BeamStyle=\"").append(lightning ? "Lightning" : wavy ? "Wavy" : "Visor").append("\" BeamTarget=\"Cursor\" BeamOriginX=\"0\" BeamOriginY=\"0\" BeamAperture=\"")
                    .append(span).append("\" BeamThickness=\"").append(width).append("\"")
                    .append(sky ? " BeamOrigin=\"Sky\" BeamHitZone=\"Impact\"" : "")
                    .append(" BeamImpactRadius=\"37\" BeamColor=\"").append(colorOf(s, colors)).append("\" BeamChargeTicks=\"26\" BeamFireTicks=\"17\" BeamFadeTicks=\"5\">\n")
                    .append("<Animation><Pose Image=\"/beam_host.png\" ImageAnchor=\"32,32\" Velocity=\"0,0\" Duration=\"48\"/></Animation></Action>\n");
                continue;
            }
            boolean contact = s.style().equals("contact");
            int hold = 4;
            try { hold = Math.max(1, Math.min(20, Integer.parseInt(s.options().getOrDefault("speed", contact ? "2" : "4")))); }
            catch (NumberFormatException keepDefault) { hold = contact ? 2 : 4; }
            int[] cycle = { 0, 1, 2, 1, 0, 2, 1, 0, 2, 1 };
            boolean returns = s.style().equals("orb") && Boolean.parseBoolean(s.options().get("return"));
            int[] frames = new int[cycle.length * (contact ? 8 : returns ? 2 : 1)];
            for (int i = 0; i < frames.length; i++) frames[i] = cycle[i % cycle.length];
            List<String> sprites = orbSprites(s, colors);
            int tail = s.options().containsKey("tail") ? tailCount(s.options().get("tail")) : 0;
            List<String> tailSprites = s.options().containsKey("tailsprite") ? spritesFor(s.options().get("tailsprite")) : sprites;
            if (tailSprites.isEmpty()) tailSprites = sprites;
            int stream = s.options().containsKey("stream") ? streamTicks(s.options().get("stream")) : 0;
            boolean reverse = !area && !contact && s.options().getOrDefault("reverse", "no").matches("(?i)yes|true");
            String power = " ForcePower=\"" + s.power() + "\" ForceType=\"" + s.type() + "\" ForceCategory=\"" + s.category()
                + "\" ForceAccuracy=\"" + s.accuracy() + "\"";
            // MoveRender: the projectile draws its own frames (a tail is composited behind the head), listed here by file stem.
            String render = tail > 0
                ? " MoveRender=\"true\" MoveSprites=\"" + String.join(",", sprites) + "\" MoveTailSprites=\"" + String.join(",", tailSprites)
                    + "\" MoveTail=\"" + tail + "\" MoveHold=\"" + hold + "\"" : "";
            xml.append("<Action Name=\"").append(s.name()).append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.MoveProjectile\"");
            String impact = s.options().get("impact");
            if (impact != null && !area) xml.append(" MoveImpact=\"").append(impactName(impact)).append("\"");
            if (returns) xml.append(" MoveReturn=\"true\"");
            if ("sky".equalsIgnoreCase(s.options().get("from"))) xml.append(" MoveFromSky=\"true\"");
            if ("self".equalsIgnoreCase(s.options().get("center"))) xml.append(" MoveCenterSelf=\"true\"");
            if (area)
                xml.append(" MoveBurst=\"").append(burstName(s.name())).append("\"").append(common).append(effectAttr).append(render);
            else
                xml.append(" ForceEffect=\"Damage\"").append(common).append(effectAttr).append(" ForceTick=\"").append(contact || reverse ? 0 : 6)
                    .append("\" ForceConsume=\"").append(!reverse).append("\"").append(contact ? " ForceFollow=\"true\"" : "")
                    .append(reverse ? " MoveReverse=\"true\"" : "").append(stream > 0 ? " MoveStream=\"" + stream + "\"" : "").append(render);
            xml.append(">\n<Animation>");
            appendPoses(xml, sprites, frames, hold);
            xml.append("</Animation></Action>\n");
            if (stream > 0)
            {
                // The rest of a stream is for show: no force attributes, so only the first orb deals the damage.
                xml.append("<Action Name=\"").append(streamName(s.name())).append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.MoveProjectile\"")
                    .append(" MoveRender=\"true\" MoveRandomSprite=\"true\" MoveSprites=\"").append(String.join(",", sprites))
                    .append("\" MoveTailSprites=\"").append(String.join(",", tailSprites)).append("\" MoveTail=\"").append(tail)
                    .append("\" MoveHold=\"").append(hold).append("\">\n<Animation>");
                appendPoses(xml, sprites, frames, hold);
                xml.append("</Animation></Action>\n");
            }
            if (area)
            {
                String ring = ringStem(s, colors);
                xml.append("<Action Name=\"").append(burstName(s.name())).append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.SelfDestruct\"")
                    .append(" ForceEffect=\"Damage\" ForceTarget=\"Area\" ForceRange=\"").append(RING_RADIUS).append("\" ForceTick=\"1\" ForceConsume=\"false\"")
                    .append(power).append(launch).append(effectAttr).append(">\n<Animation>");
                if (impact != null) appendImpact(xml, impact);
                else for (int frame = 0; frame < 6; frame++)
                    xml.append("<Pose Image=\"/").append(ring).append('_').append(frame).append(".png\" ImageAnchor=\"128,128\" Velocity=\"0,0\" Duration=\"3\"/>");
                xml.append("</Animation></Action>\n");
            }
        }
        return xml.append("</ActionList>\n</Mascot>\n").toString();
    }

    private static String impactName(String impact) { return "#impact-" + impact; }

    private static void appendImpact(StringBuilder xml, String impact)
    {
        var sprites = spritesFor("impact_" + impact);
        if (sprites.isEmpty()) sprites = List.of("beam_host");
        int[] frames = java.util.stream.IntStream.range(0, sprites.size()).toArray();
        appendPoses(xml, sprites, frames, impact.equals("twister") ? 2 : 1);
    }

    private static void appendPoses(StringBuilder xml, List<String> sprites, int[] frames, int hold)
    {
        var sizes = sprites.stream().map(MoveCatalog::spriteSize).toList();
        for (int frame : frames)
        {
            int index = frame % sprites.size();
            String stem = sprites.get(index);
            int[] size = sizes.get(index);
            if (size == null) size = new int[] { 64, 64 };
            xml.append("<Pose Image=\"/").append(stem).append(".png\" ImageAnchor=\"").append(size[0] / 2).append(',').append(size[1] / 2)
                .append("\" Velocity=\"0,0\" Duration=\"").append(hold).append("\"/>");
        }
    }

    /** Name of the hidden action that draws the extra orbs of a stream. */
    public static String streamName(String move) { return move + STREAM_SUFFIX; }
    public static final String STREAM_SUFFIX = "#stream";

    /** Width and height of {@code img/moves/<stem>.png}, or null when it is missing or unreadable. */
    static int[] spriteSize(String stem)
    {
        if (!stem.matches("[A-Za-z0-9_\\-]+")) return null;
        try
        {
            var image = com.group_finity.mascot.image.SpriteTint.read(java.nio.file.Path.of("img", "moves", stem + ".png"));
            return image == null ? null : new int[] { image.getWidth(), image.getHeight() };
        }
        catch (java.io.IOException | RuntimeException missing) { return null; }
    }

    public static String ringStem(Spec spec, Map<String, String> colors)
    {
        return "ring_" + orbStem(spec, colors).substring("orb_".length());
    }

    public static String behaviorsXml(List<Spec> specs)
    {
        StringBuilder xml = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?>\n<Mascot xmlns=\"" + NS + "\">\n<BehaviorList>\n");
        for (String impact : List.of("slash", "twister"))
            if (specs.stream().anyMatch(s -> impact.equals(s.options().get("impact")) && !s.style().equals("area")))
                xml.append("<Behavior Name=\"").append(impactName(impact)).append("\" Frequency=\"0\" Hidden=\"true\"/>\n");
        for (Spec s : specs)
        {
            xml.append("<Behavior Name=\"").append(s.name()).append("\" Frequency=\"0\" Hidden=\"true\"/>\n");
            if (s.style().equals("area"))
                xml.append("<Behavior Name=\"").append(burstName(s.name())).append("\" Frequency=\"0\" Hidden=\"true\"/>\n");
            if (s.style().equals("orb") && s.options().containsKey("stream") && streamTicks(s.options().get("stream")) > 0)
                xml.append("<Behavior Name=\"").append(streamName(s.name())).append("\" Frequency=\"0\" Hidden=\"true\"/>\n");
        }
        return xml.append("</BehaviorList>\n</Mascot>\n").toString();
    }

    /** Parsed XML documents for the shipped catalog: actions first, then behaviors. Empty when moves.txt has no valid line. */
    public static List<org.w3c.dom.Document> shippedDocuments() throws Exception
    {
        List<Spec> specs = parse(BattleData.read("moves.txt"));
        if (specs.isEmpty()) return List.of();
        Map<String, String> colors = parseColors(BattleData.read("type-colors.txt"));
        com.group_finity.mascot.image.SpriteTint.setColors(colors);
        var builder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        return List.of(
            builder.parse(new ByteArrayInputStream(actionsXml(specs, colors).getBytes(StandardCharsets.UTF_8))),
            builder.parse(new ByteArrayInputStream(behaviorsXml(specs).getBytes(StandardCharsets.UTF_8))));
    }
}
