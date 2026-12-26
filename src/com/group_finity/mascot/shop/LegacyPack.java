package com.group_finity.mascot.shop;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import javax.imageio.ImageIO;

/** Validated legacy_default_v1 movement graph. Frames live in editable Koaibo XML after import. */
public final class LegacyPack {
    private final Map<String,Map<?,?>> animations = new LinkedHashMap<>();
    public final List<Map<?,?>> events;
    public final int level;
    public final String initial;

    public static Map<?,?> map(Object value) {
        if (value instanceof Map<?,?> m) return m;
        throw new IllegalArgumentException("Expected a JSON object");
    }

    public static List<Map<?,?>> rows(Object value) {
        if (value == null) return List.of();
        if (!(value instanceof List<?> l)) throw new IllegalArgumentException("Expected a JSON list");
        return l.stream().map(LegacyPack::map).toList();
    }

    public static int number(Object value, int min, int max) {
        if (value instanceof Number n && n.intValue() == n.doubleValue() && n.intValue()>=min && n.intValue()<=max)
            return n.intValue();
        throw new IllegalArgumentException("Invalid integer in Shimeji data");
    }

    public static String name(String key) {
        return switch (key) {
            case "fall" -> "Fall";
            case "fling" -> "Thrown";
            case "drag" -> "Dragged";
            default -> key;
        };
    }

    public Map<?,?> animation(String key) { return animations.get(key); }

    static Map<?,?> read(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file)>4*1024*1024) throw new IOException("Missing or oversized JSON file");
        return map(MiniJson.parse(Files.readString(file)));
    }

    public LegacyPack(Path file, int level) throws IOException {
        this.level = level;
        var doc = read(file);
        if (!"legacy_default_v1".equals(doc.get("schema_id")) || number(doc.get("version"),1,1)!=1)
            throw new IOException("Unsupported animation schema");
        events = rows(doc.get("events"));
        Set<String> names = new HashSet<>();
        for (var animation : rows(doc.get("animations"))) {
            if (!(animation.get("key") instanceof String key) || !key.matches("[A-Za-z][A-Za-z0-9_]{0,80}")
                || !names.add(name(key)) || names.size()>1000) throw new IOException("Invalid or duplicate animation key");
            animations.put(key,animation);
        }
        initial = doc.get("initial_candidates") instanceof List<?> l && !l.isEmpty()
            ? String.valueOf(l.get(0)) : String.valueOf(doc.get("default_animation"));
        if (!animations.keySet().containsAll(List.of(initial,"fall","drag","fling")))
            throw new IOException("Missing initial, falling, dragging or fling animation");
        validate(doc);
    }

    private void validate(Object value) throws IOException {
        if (value instanceof List<?> l) for (Object entry : l) validate(entry);
        if (value instanceof Map<?,?> row) {
            if (row.get("maxDurationTicks") instanceof Number n) number(n,0,10000000);
            if (row.containsKey("minTicks") || row.containsKey("maxTicks")) {
                int low = number(row.get("minTicks"),0,10000000);
                number(row.get("maxTicks"),low,10000000);
            }
            for (String field : List.of("onTimer","onFinish","borderTransitions","choices"))
                if (row.containsKey(field)) rows(row.get(field));
            if (row.containsKey("to") && !animations.containsKey(row.get("to"))) throw new IOException("Unknown animation target");
            for (Object child : row.values()) validate(child);
        }
    }

    public boolean enabled(Map<?,?> rule) {
        return (!(rule.get("minLevel") instanceof Number min) || min.intValue()<=level)
            && (!(rule.get("maxLevel") instanceof Number max) || max.intValue()>=level)
            && (!(rule.get("level") instanceof Number required) || required.intValue()<=level);
    }

    public Map<?,?> choose(List<Map<?,?>> rows) {
        double total = 0;
        Map<?,?> selected = null;
        for (var r : rows) {
            var target = animations.get(r.get("to"));
            double weight = r.get("weight") instanceof Number n ? n.doubleValue() : 1;
            if (target == null || !enabled(r) || !enabled(target) || !(weight>0)) continue;
            total += weight;
            if (ThreadLocalRandom.current().nextDouble()*total < weight) selected = r;
        }
        return selected;
    }

    private static Path resolve(Path root,String relative) throws IOException {
        Path path = root.resolve(relative).normalize();
        if (!path.startsWith(root) || relative.contains(":") || relative.contains("\\") ||
            relative.startsWith("/") || Arrays.asList(relative.split("/")).contains(".."))
            throw new IOException("Unsafe Shimeji asset path");
        return path;
    }

    static String convert(Path root, Path dest) throws IOException {
        try {
            Path manifest = root.resolve("manifest.json");
            var meta = read(manifest);
            number(meta.get("schemaVersion"),1,1);
            var schema = map(meta.get("animationSchema"));
            if (!"legacy_default_v1".equals(schema.get("schemaId"))) throw new IOException("Unsupported Shimeji schema");
            number(schema.get("version"),1,1);
            String title = meta.get("name") instanceof String label ? MascotPackage.sanitizeName(label) : null;
            if (title == null) title = MascotPackage.sanitizeName((String)meta.get("nameSlug"));
            if (title == null) throw new IOException("Invalid character name");
            Path source = resolve(root,(String)schema.get("path"));
            LegacyPack graph = new LegacyPack(source, number(meta.get("levels"),1,1000));
            var sprites = map(meta.get("sprites"));
            int count = number(sprites.get("spriteCount"),1,MascotPackage.MAX_ENTRIES);
            String pattern = (String)sprites.get("filePattern");
            if (!"SEQUENCE".equals(sprites.get("type")) || !pattern.matches("[A-Za-z0-9_-]*%(0[1-8])?d\\.(webp|png)"))
                throw new IOException("Unsupported sprite sequence");
            Path base = resolve(root,(String)sprites.get("basePath"));
            List<?> size = (List<?>)sprites.get("size");
            int w = number(size.get(0),1,4096), h = number(size.get(1),1,4096);
            if ((long)w*h*count > 64_000_000L) throw new IOException("Too many decoded pixels");
            Path conf = Files.createDirectories(dest.resolve("conf"));
            Files.copy(manifest,conf.resolve("manifest.json"));
            Files.copy(source,conf.resolve("animation.json"));
            for (int i=0;i<count;i++) {
                Path input = base.resolve(String.format(Locale.ROOT,pattern,i));
                try (var stream = ImageIO.createImageInputStream(input.toFile())) {
                    if (stream == null) throw new IOException("Missing sprite " + i);
                    var readers = ImageIO.getImageReaders(stream);
                    if (!readers.hasNext()) throw new IOException("Cannot decode sprite " + i);
                    var reader = readers.next();
                    try {
                        reader.setInput(stream);
                        if (reader.getWidth(0)!=w || reader.getHeight(0)!=h)
                            throw new IOException("Unexpected dimensions for sprite " + i);
                        BufferedImage image = reader.read(0);
                        if (!ImageIO.write(image,"png",dest.resolve("shime"+(i+1)+".png").toFile()))
                            throw new IOException("PNG writer unavailable");
                    } finally { reader.dispose(); }
                }
            }
            graph.writeXml(conf,title,count,w,h);
            return title;
        } catch (RuntimeException e) { throw new IOException("Invalid JSON Shimeji pack: " + e.getMessage(),e); }
    }

    private void writeXml(Path conf,String title,int count,int w,int h) throws IOException {
        String root = "<Mascot xmlns=\"http://www.group-finity.com/Mascot\" LegacyLevel=\""+level+"\">\n";
        StringBuilder actions = new StringBuilder(root).append("<Information><Name>").append(title)
            .append("</Name><PreviewImage>/shime1.png</PreviewImage></Information>\n<ActionList>\n");
        StringBuilder behaviors = new StringBuilder(root).append("<BehaviorList>\n");
        for (var entry : animations.entrySet()) {
            String key = entry.getKey(), id = name(key);
            var frames = rows(entry.getValue().get("frames"));
            if (frames.isEmpty() || frames.size()>10000) throw new IOException("Invalid frame count for "+key);
            actions.append("<Action Name=\"").append(id).append("\" Type=\"Embedded\" Class=\"com.group_finity.mascot.action.LegacyMotion\" LegacyKey=\"")
                .append(key).append("\">\n  <Animation>\n");
            for (var frame : frames) {
                int sprite = number(frame.get("sprite"),0,count-1);
                int dx = number(frame.get("dx"),-4096,4096), dy = number(frame.get("dy"),-4096,4096);
                int ticks = number(frame.get("durationTicks"),1,100000);
                actions.append("    <Pose Image=\"/shime").append(sprite+1).append(".png\" ImageAnchor=\"")
                    .append(w/2).append(',').append(h/2).append("\" Velocity=\"").append(dx).append(',').append(dy)
                    .append("\" Duration=\"").append(ticks).append("\"/>\n");
            }
            actions.append("  </Animation>\n</Action>\n");
            behaviors.append("<Behavior Name=\"").append(id).append("\" Frequency=\"")
                .append(key.equals(initial) ? 1 : 0).append("\"/>\n");
        }
        Files.writeString(conf.resolve("actions.xml"),actions.append("</ActionList>\n</Mascot>\n"));
        Files.writeString(conf.resolve("behaviors.xml"),behaviors.append("</BehaviorList>\n</Mascot>\n"));
    }
}
