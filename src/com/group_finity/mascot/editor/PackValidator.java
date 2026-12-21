package com.group_finity.mascot.editor;

import com.group_finity.mascot.config.PackConfigurationFiles.Kind;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PackValidator {
    record Issue(Kind kind, Element entry, Element target, String field, String location, String message) {
        @Override public String toString() { return location + "  \u2014  " + message; }
    }

    private static final List<String> ACTION_TYPES = List.of(
            "Embedded", "Move", "Stay", "Animate", "AnimateWithLoop", "Sequence", "Select");
    private static final List<String> NUMBERS = List.of(
            "Duration", "TargetX", "TargetY", "InitialVX", "InitialVY", "Gravity", "ResistanceX", "ResistanceY");
    private static final List<String> BOOLEANS = List.of(
            "Condition", "Draggable", "LookRight", "Loop", "IsTurn", "AvoidForcedZones");

    private final Set<Issue> issues = new LinkedHashSet<>();
    private final Map<String, Element> actions = new LinkedHashMap<>();
    private final Map<String, Element> templates = new LinkedHashMap<>();
    private final Map<String, Boolean> sprites = new HashMap<>();
    private final Set<Element> usedTemplates = new HashSet<>();
    private final Set<Element> visited = new HashSet<>();
    private final Set<Element> path = new HashSet<>();

    static List<Issue> validate(PackDocument actionFile, PackDocument behaviorFile) {
        var validator = new PackValidator();
        if (actionFile == null)
            validator.unavailable(Kind.ACTIONS);
        else
            validator.checkActions(actionFile);
        if (behaviorFile == null)
            validator.unavailable(Kind.BEHAVIORS);
        else
            for (Element entry : behaviorFile.entries())
                validator.checkBehavior(behaviorFile, entry, entry, actionFile != null);
        return List.copyOf(validator.issues);
    }

    private void unavailable(Kind kind) {
        issues.add(new Issue(kind, null, null, "", kind.filename, "Configuration could not be opened."));
    }

    private void checkActions(PackDocument doc) {
        for (Element entry : doc.entries())
            actions.put(doc.get(entry, "Name"), entry);
        for (Element list : doc.children(doc.xml.getDocumentElement(), "ActionList"))
            for (Element entry : doc.children(list, "AnimationTemplate"))
                templates.put(doc.get(entry, "Name"), entry);
        for (Element entry : doc.entries())
            checkAction(doc, entry, entry);
        for (Element template : templates.values()) {
            if (usedTemplates.contains(template))
                continue;
            List<Element> frames = doc.children(template, "Pose");
            for (int i = 0; i < frames.size(); i++)
                checkPose(doc, template, frames.get(i), i + 1, null, null, false);
        }
    }

    private void checkAction(PackDocument doc, Element entry, Element node) {
        if (!visited.add(node))
            return;
        path.add(node);
        String type = doc.get(node, "Type");
        if (ACTION_TYPES.stream().map(doc::alias).noneMatch(type::equals))
            add(doc, entry, node, "Type", 0, type.isEmpty() ? "Action type is required." : "Unknown action type " + quote(type) + ".");
        if (type.equals(doc.alias("Embedded")) && doc.get(node, "Class").isBlank())
            add(doc, entry, node, "Class", 0, "Embedded action needs a class name.");
        if (entry == node && doc.get(node, "Name").isBlank())
            add(doc, entry, node, "Name", 0, "Action name is required.");
        checkParameters(doc, entry, node);
        for (Element child : PackDocument.children(node)) {
            if (doc.is(child, "Action")) {
                checkAction(doc, entry, child);
            } else if (doc.is(child, "Animation")) {
                checkAnimation(doc, entry, child);
            } else if (doc.is(child, "ActionReference")) {
                checkParameters(doc, entry, child);
                String name = doc.get(child, "Name");
                Element target = actions.get(name);
                if (name.isBlank() || target == null)
                    brokenAction(doc, entry, child, "Name", name);
                else if (path.contains(target))
                    add(doc, entry, child, "Name", 0, "Circular action reference to " + quote(name) + ".");
                else
                    checkAction(doc, target, target);
            }
        }
        path.remove(node);
    }

    private void checkAnimation(PackDocument doc, Element entry, Element animation) {
        checkParameter(doc, entry, animation, "Condition", "true or false", PackValidator::bool);
        checkParameter(doc, entry, animation, "IsTurn", "true or false", PackValidator::bool);
        String name = doc.get(animation, "Template");
        Element template = name.isEmpty() ? null : templates.get(name);
        if (!name.isEmpty() && template == null)
            add(doc, entry, animation, "Template", 0, "Animation template " + quote(name) + " was not found.");
        if (template != null)
            usedTemplates.add(template);
        List<Element> frames = doc.children(template == null ? animation : template, "Pose");
        for (int i = 0; i < frames.size(); i++)
            checkPose(doc, template == null ? entry : template, frames.get(i), i + 1, entry,
                    template == null ? null : animation, true);
    }

    private void checkPose(PackDocument doc, Element entry, Element pose, int frame, Element action,
                           Element overrides, boolean required) {
        checkSprite(doc, entry, pose, "Image", frame);
        checkSprite(doc, entry, pose, "ImageRight", frame);
        boolean hasSprite = has(doc, pose, "Image");
        checkPoseValue(doc, entry, pose, frame, action, overrides, "ImageAnchor",
                "two whole numbers separated by a comma", PackValidator::pair, required && hasSprite);
        checkPoseValue(doc, entry, pose, frame, action, overrides, "Velocity",
                "two whole numbers separated by a comma", PackValidator::pair, required);
        checkPoseValue(doc, entry, pose, frame, action, overrides, "Duration",
                "a positive whole number of ticks", value -> integer(value, 1), required);
    }

    private void checkPoseValue(PackDocument doc, Element entry, Element pose, int frame, Element action,
                                Element overrides, String key, String expected,
                                java.util.function.Predicate<String> valid, boolean required) {
        if (overrides != null && has(doc, overrides, key)) {
            if (!valid.test(doc.get(overrides, key)))
                invalid(doc, action, overrides, key, 0, expected);
        } else if ((required || has(doc, pose, key)) && !valid.test(doc.get(pose, key))) {
            invalid(doc, entry, pose, key, frame, expected);
        }
    }

    private void checkSprite(PackDocument doc, Element entry, Element pose, String key, int frame) {
        if (!has(doc, pose, key))
            return;  // Poses without an image can deliberately leave the previous sprite in place.
        String value = doc.get(pose, key);
        if (!sprites.computeIfAbsent(value, name -> spriteExists(doc, name)))
            add(doc, entry, pose, key, frame, doc.alias(key) + " sprite " + quote(value) + " was not found in this pack.");
    }

    private static boolean spriteExists(PackDocument doc, String name) {
        try {
            var file = doc.spritePath(name);
            return file != null && Files.isRegularFile(file);
        } catch (InvalidPathException error) {
            return false;
        }
    }

    private void checkBehavior(PackDocument doc, Element entry, Element node, boolean haveActions) {
        if (doc.is(node, "Behaviour") || doc.is(node, "BehaviourReference")) {
            String name = doc.get(node, "Name");
            if (name.isBlank())
                add(doc, entry, node, "Name", 0, "Behavior name is required.");
            if (!integer(doc.get(node, "Frequency"), 0))
                invalid(doc, entry, node, "Frequency", 0, "a nonnegative whole number");
            String key = has(doc, node, "Action") ? "Action" : "Name";
            String action = doc.get(node, key);
            if (haveActions && (key.equals("Action") || !action.isBlank()) && !actions.containsKey(action))
                brokenAction(doc, entry, node, key, action);
            checkParameters(doc, entry, node);
            for (String flag : List.of("Hidden", "Toggleable", "ClearTintOnDisable")) {
                if (has(doc, node, flag) && !bool(doc.get(node, flag).toLowerCase(java.util.Locale.ROOT)))
                    invalid(doc, entry, node, flag, 0, "true or false");
            }
        } else if (doc.is(node, "Condition")) {
            checkParameter(doc, entry, node, "Condition", "true or false", PackValidator::bool);
        }
        for (Element child : PackDocument.children(node))
            checkBehavior(doc, entry, child, haveActions);
    }

    private void checkParameters(PackDocument doc, Element entry, Element node) {
        for (String key : NUMBERS)
            checkParameter(doc, entry, node, key, "a number", PackValidator::number);
        for (String key : BOOLEANS)
            checkParameter(doc, entry, node, key, "true or false", PackValidator::bool);
    }

    private void checkParameter(PackDocument doc, Element entry, Element node, String key, String expected,
                                java.util.function.Predicate<String> valid) {
        String value = doc.get(node, key);
        if (has(doc, node, key) && !expression(value) && !valid.test(value))
            invalid(doc, entry, node, key, 0, expected + " or an expression");
    }

    private void brokenAction(PackDocument doc, Element entry, Element target, String key, String name) {
        add(doc, entry, target, key, 0, name.isBlank() ? "Action reference is empty."
                : "Action " + quote(name) + " was not found.");
    }

    private void invalid(PackDocument doc, Element entry, Element target, String key, int frame, String expected) {
        add(doc, entry, target, key, frame, doc.alias(key) + " must be " + expected + ".");
    }

    private void add(PackDocument doc, Element entry, Element target, String key, int frame, String message) {
        String name = doc.get(entry, "Name");
        String location = entry.getTagName() + (name.isBlank() ? "" : " " + name);
        var parts = new java.util.ArrayDeque<String>();
        for (Element node = target; node != entry && node.getParentNode() instanceof Element parent; node = parent) {
            String label = node.getTagName();
            if (doc.is(node, "Pose")) {
                label = "Frame " + frame;
            } else if (doc.is(node, "Animation")) {
                label = "Animation " + (doc.children(parent, "Animation").indexOf(node) + 1);
            } else if (!doc.get(node, "Name").isBlank()) {
                label += " " + doc.get(node, "Name");
            }
            parts.addFirst(label);
        }
        if (!parts.isEmpty())
            location += " / " + String.join(" / ", parts);
        issues.add(new Issue(doc.kind, entry, target, key, location, message));
    }

    private static boolean has(PackDocument doc, Element node, String key) {
        return node.hasAttribute(doc.alias(key));
    }

    private static String quote(String value) { return "\u201c" + value + "\u201d"; }
    private static boolean bool(String value) { return value.equals("true") || value.equals("false"); }

    private static boolean expression(String value) {
        return value.length() > 3 && (value.startsWith("${") || value.startsWith("#{")) && value.endsWith("}")
                && !value.substring(2, value.length() - 1).isBlank();
    }

    private static boolean pair(String value) {
        String[] parts = value.split(",", -1);
        return parts.length == 2 && integer(parts[0], Integer.MIN_VALUE) && integer(parts[1], Integer.MIN_VALUE);
    }

    private static boolean integer(String value, int minimum) {
        try {
            return Integer.parseInt(value) >= minimum;
        } catch (NumberFormatException error) {
            return false;
        }
    }

    private static boolean number(String value) {
        try {
            return Double.isFinite(Double.parseDouble(value));
        } catch (NumberFormatException error) {
            return false;
        }
    }
}
