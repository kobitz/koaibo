package com.group_finity.mascot.shop;

import com.group_finity.mascot.config.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;

public final class LegacyPackTest {
    static Configuration load(String title) throws Exception {
        Configuration cfg = new Configuration();
        var builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        for (String xml : List.of("actions.xml","behaviors.xml")) {
            var doc = builder.parse(Path.of("img",title,"conf",xml).toFile());
            cfg.load(new Entry(doc.getDocumentElement()),title);
        }
        cfg.validate();
        return cfg;
    }

    public static void main(String[] args) throws Exception {
        Path img = Path.of("img");
        if (args.length>0) {
            // Optional private fixture run from a disposable working directory.
            for (String arg : args) {
                String title = MascotPackage.installZip(Path.of(arg),img,"sample").get(0);
                var cfg = load(title);
                var graph = cfg.legacyPack();
                if (graph == null) {
                    assert cfg.hasBehavior("Fall");
                    System.out.println("XML pack loaded: "+title);
                    continue;
                }
                assert graph.level==4;
                for (int i=1;i<=70;i++) {
                    var sprite = ImageIO.read(img.resolve(title).resolve("shime"+i+".png").toFile());
                    assert sprite.getWidth()==512 && sprite.getColorModel().hasAlpha();
                }
                var data = LegacyPack.read(img.resolve(title).resolve("conf/animation.json"));
                assert LegacyPack.rows(data.get("animations")).size()==37;
                for (var anim : LegacyPack.rows(data.get("animations"))) {
                    String name = LegacyPack.name(anim.get("key").toString());
                    assert cfg.hasBehavior(name);
                    assert cfg.buildBehavior(name) != null;
                }
                assert graph.events.stream().map(e -> e.get("event")).distinct().count()==7;
                System.out.println("JSON pack loaded: 70 transparent sprites, 37 behaviors, 7 events");
            }
            return;
        }
        Path bundle = Files.createTempDirectory("legacy-input");
        Path pack = Files.createDirectories(bundle.resolve("nested"));
        Files.createDirectories(pack.resolve("sprites"));
        ImageIO.write(new BufferedImage(4,4,BufferedImage.TYPE_INT_ARGB),"png",pack.resolve("sprites/0000.png").toFile());
        String manifest = """
            {"name":"Legacy Test","schemaVersion":1,"levels":4,
             "animationSchema":{"schemaId":"legacy_default_v1","version":1,"path":"animation.json"},
             "sprites":{"type":"SEQUENCE","size":[4,4],"spriteCount":1,"basePath":"sprites","filePattern":"%04d.png"}}
            """;
        Files.writeString(pack.resolve("manifest.json"),manifest);
        String frame = """
            {"key":"%s","type":"AIR","frames":[{"sprite":0,"dx":-3,"dy":2,"durationTicks":9}]}
            """;
        String data = "{\"schema_id\":\"legacy_default_v1\",\"version\":1,\"default_animation\":\"fall\",\"animations\":[" +
            String.join(",",frame.formatted("fall"),frame.formatted("drag"),frame.formatted("fling"))+"]}";
        Files.writeString(pack.resolve("animation.json"),data);
        var names = MascotPackage.installZip(bundle,img,"unused");
        assert names.equals(List.of("Legacy Test"));
        var cfg = load(names.get(0));
        assert cfg.hasBehavior("Fall") && cfg.hasBehavior("Dragged") && cfg.hasBehavior("Thrown");
        assert cfg.legacyPack().choose(List.of(Map.of("to","drag","minLevel",5),Map.of("to","fall"))).get("to").equals("fall");
        assert Files.readString(img.resolve("Legacy Test/conf/actions.xml")).contains("Velocity=\"-3,2\" Duration=\"9\"");
        try { MascotPackage.installZip(bundle,img,"unused"); throw new AssertionError("overwrite"); }
        catch (IOException expected) { assert expected.getMessage().contains("exists"); }
        Files.writeString(pack.resolve("manifest.json"),manifest.replace("animation.json","../animation.json"));
        try { MascotPackage.installZip(bundle,img,"unused"); throw new AssertionError("traversal"); }
        catch (IOException expected) { assert expected.getMessage().contains("Unsafe"); }
        assert Files.exists(pack.resolve("sprites/0000.png"));
    }
}
