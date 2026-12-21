package com.group_finity.mascot.editor;

import com.group_finity.mascot.config.PackConfigurationFiles;
import com.group_finity.mascot.config.PackConfigurationFiles.Kind;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

final class PackDocument {
    final Kind kind;
    final Path pack;
    final Path target;
    private Path source;
    private byte[] original;
    Document xml;
    private ResourceBundle schema;

    record Content(Document xml, ResourceBundle schema) {}

    Content content() {
        return new Content(xml, schema);
    }

    void restore(Content content) {
        xml = content.xml();
        schema = content.schema();
    }

    PackDocument(Path img, Path pack, Kind kind) throws Exception {
        this.pack = pack;
        this.kind = kind;
        source = PackConfigurationFiles.resolve(img, pack.getFileName().toString(), kind);
        target = source.startsWith(pack.resolve("conf"))
                || source.startsWith(img.resolveSibling("conf").resolve(pack.getFileName()))
                ? source : pack.resolve("conf").resolve(kind.filename);
        if (!Files.isRegularFile(source))
            throw new IOException("No " + kind.filename
                    + " found for this pack. If it inherits shared XML, choose the original img folder next to conf.");
        if (!Files.isRegularFile(source))
            throw new IOException("No " + kind.filename
                    + " found for this pack. If it inherits shared XML, choose the original img folder next to conf.");
        original = Files.readAllBytes(source);
        replace(original);
    }

    void replace(byte[] bytes) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new DefaultHandler() {
            @Override public void fatalError(org.xml.sax.SAXParseException error) throws SAXException {
                throw error;
            }
        });
        Document parsed = builder.parse(new ByteArrayInputStream(bytes));
        Element root = parsed.getDocumentElement();
        boolean japanese = children(root).stream().anyMatch(node ->
                node.getTagName().equals("\u52D5\u4F5C\u30EA\u30B9\u30C8")
                || node.getTagName().equals("\u884C\u52D5\u30EA\u30B9\u30C8"));
        ResourceBundle aliases = ResourceBundle.getBundle("com.group_finity.mascot.editor.schema",
                japanese ? Locale.JAPAN : Locale.US,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        String list = kind == Kind.ACTIONS ? "ActionList" : "BehaviourList";
        String listName = aliases.containsKey(list) ? aliases.getString(list) : list;
        if (children(root).stream().noneMatch(node -> node.getTagName().equals(listName)))
            throw new IOException("Expected a " + listName + " in " + kind.filename);
        restore(new Content(parsed, aliases));
    }

    String alias(String key) {
        return schema.containsKey(key) ? schema.getString(key) : key;
    }

    boolean is(Element node, String key) {
        return node.getTagName().equals(alias(key))
                || (key.equals("NextBehaviourList") && node.getTagName().equals("NextBehavior"));
    }

    String get(Element node, String key) {
        return node.getAttribute(alias(key));
    }

    void set(Element node, String key, String value) {
        node.setAttribute(alias(key), value);
    }

    Element append(Element parent, String key) {
        String tag = alias(key);
        if (key.equals("NextBehaviourList") && tag.equals("NextBehaviorList")
                && xml.getElementsByTagName(tag).getLength() == 0
                && xml.getElementsByTagName("NextBehavior").getLength() > 0)
            tag = "NextBehavior";
        Element child = xml.createElement(tag);
        parent.appendChild(child);
        return child;
    }

    Element list() {
        return children(xml.getDocumentElement(), kind == Kind.ACTIONS ? "ActionList" : "BehaviourList").get(0);
    }

    List<Element> entries() {
        String key = kind == Kind.ACTIONS ? "Action" : "Behaviour";
        return children(xml.getDocumentElement(), kind == Kind.ACTIONS ? "ActionList" : "BehaviourList")
                .stream().flatMap(list -> entries(list, key).stream()).toList();
    }

    private List<Element> entries(Element parent, String key) {
        List<Element> entries = new ArrayList<>();
        for (Element child : children(parent)) {
            if (is(child, key))
                entries.add(child);
            else if (kind == Kind.BEHAVIORS && is(child, "Condition"))
                entries.addAll(entries(child, key));
        }
        return entries;
    }

    List<Element> children(Element parent, String key) {
        return children(parent).stream().filter(node -> is(node, key)).toList();
    }

    static List<Element> children(Element parent) {
        List<Element> result = new ArrayList<>();
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element)
                result.add(element);
        }
        return result;
    }

    Path spritePath(String name) {
        if (name.isBlank())
            return null;
        Path path = pack.resolve(name.replace('\\', '/').replaceFirst("^/+", "")).normalize();
        return path.startsWith(pack) ? path : null;
    }

    String sourceText() throws Exception {
        return sourceText(xml);
    }

    record SourceLocation(String text, int offset) {}

    SourceLocation sourceLocation(Element target) throws Exception {
        if (target == null)
            return new SourceLocation(sourceText(), 0);
        List<Integer> route = new ArrayList<>();
        for (Node node = target; node != xml; node = node.getParentNode()) {
            int index = 0;
            for (Node sibling = node.getPreviousSibling(); sibling != null; sibling = sibling.getPreviousSibling())
                index++;
            route.add(index);
        }
        Document copy = (Document) xml.cloneNode(true);
        Node node = copy;
        for (int i = route.size() - 1; i >= 0; i--)
            node = node.getChildNodes().item(route.get(i));
        // A marker in the copy identifies this exact tag even when several frames have identical XML.
        String marker = "koaiboLocate" + java.util.UUID.randomUUID().toString().replace("-", "");
        ((Element) node).setAttribute(marker, "1");
        String marked = sourceText(copy);
        String attribute = " " + marker + "=\"1\"";
        int at = marked.indexOf(attribute);
        return new SourceLocation(marked.substring(0, at) + marked.substring(at + attribute.length()),
                marked.lastIndexOf('<', at));
    }

    private String sourceText(Document document) throws Exception {
        var factory = TransformerFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        var transformer = factory.newTransformer();
        var result = new StringWriter();
        transformer.transform(new DOMSource(document), new StreamResult(result));
        return result.toString();
    }

    void save() throws Exception {
        if (!Arrays.equals(original, Files.readAllBytes(source))
                || (!target.equals(source) && Files.exists(target)))
            throw new IOException("The configuration changed on disk. Reopen the pack before saving.");
        byte[] bytes = sourceText().getBytes(StandardCharsets.UTF_8);
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), ".mascot-editor-", ".tmp");
        try {
            Files.write(temporary, bytes);
            if (source.equals(target)) {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.move(temporary, target);
            }
            source = target;
            original = bytes;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
