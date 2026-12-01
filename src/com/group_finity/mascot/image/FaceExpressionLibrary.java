package com.group_finity.mascot.image;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/** User-editable monochrome PNG expressions. Files are data, never scripts. */
public final class FaceExpressionLibrary {
    public record Template(String id, String label, BufferedImage image, long version) { }
    private record Cached(Path file, long version, Template template) { }
    private record DirectoryCache(long scannedAt, List<Template> templates) { }
    private static final Map<String,Cached> CACHE = new LinkedHashMap<>();
    private static final Map<Path,DirectoryCache> DIRECTORIES = new LinkedHashMap<>();

    private FaceExpressionLibrary() { }

    /** On-disk names are stable XML identifiers, independent of display labels. */
    public static String idFor(String name) {
        String id=name.toLowerCase(Locale.ROOT).replaceAll("\\.png$", "");
        return id.matches("[a-z][a-z0-9_-]{0,47}") && !id.startsWith("_")
            && !id.equals("original") ? id : null;
    }

    public static List<Template> discover(String imageSet) {
        return discoverAt(Path.of("img",imageSet,"expressions"));
    }

    public static synchronized List<Template> discoverAt(Path directory) {
        return scan(directory,true);
    }

    private static synchronized List<Template> scan(Path directory,boolean fresh) {
        directory=directory.toAbsolutePath().normalize();
        DirectoryCache snapshot=DIRECTORIES.get(directory);
        long now=System.currentTimeMillis();
        if(!fresh && snapshot!=null && now-snapshot.scannedAt<3000)
            return snapshot.templates;
        List<Template> found=new ArrayList<>();
        FaceDefinition definition=FaceDefinition.load(directory.getParent().resolve("conf/face.xml"));
        int expectedWidth=definition==null ? 128 : definition.templateWidth();
        int expectedHeight=definition==null ? 64 : definition.templateHeight();
        if(!Files.isDirectory(directory)) {
            DIRECTORIES.put(directory,new DirectoryCache(now,List.of()));
            return found;
        }
        List<Path> paths=new ArrayList<>();
        try(var stream=Files.list(directory)) {
            stream.filter(Files::isRegularFile).forEach(paths::add);
        } catch(IOException ignored) { return found; }
        Path custom=directory.resolve("custom");
        if(Files.isDirectory(custom)) {
            try(var stream=Files.list(custom)) {
                stream.filter(Files::isRegularFile).forEach(paths::add);
            } catch(IOException ignored) { }
        }
        paths.sort(Comparator.comparing(Path::toString));
        Map<String,Template> unique=new LinkedHashMap<>();
        for(Path path:paths) {
            String id=idFor(path.getFileName().toString());
            if(id==null || unique.containsKey(id)) continue;
            try {
                if(Files.size(path)>1024*1024) continue;
                long version=Files.getLastModifiedTime(path).toMillis();
                String cacheKey=path.toAbsolutePath().normalize().toString();
                Cached cached=CACHE.get(cacheKey);
                Template template;
                if(cached!=null && cached.version==version) template=cached.template;
                else {
                    BufferedImage image=ImageIO.read(path.toFile());
                    if(image==null || image.getWidth()!=expectedWidth
                        || image.getHeight()!=expectedHeight) continue;
                    String label=id.replace('_',' ').replace('-',' ');
                    label=Character.toUpperCase(label.charAt(0))+label.substring(1);
                    template=new Template(id,label,image,version);
                    CACHE.put(cacheKey,new Cached(path,version,template));
                }
                if(template.image().getWidth()==expectedWidth
                    && template.image().getHeight()==expectedHeight)
                    unique.put(id,template);
            } catch(IOException ignored) { }
            if(unique.size()>=64) break;
        }
        found.addAll(unique.values());
        List<Template> stable=List.copyOf(found);
        DIRECTORIES.put(directory,new DirectoryCache(now,stable));
        return stable;
    }

    public static Template find(Path sourcePath, String id) {
        if(sourcePath==null || idFor(id+".png")==null) return null;
        Path parent=sourcePath.getParent();
        if(parent==null) return null;
        for(Template template:scan(parent.resolve("expressions"),false))
            if(template.id.equals(id)) return template;
        return null;
    }
}
