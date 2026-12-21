package com.group_finity.mascot.editor;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.swing.undo.AbstractUndoableEdit;
import javax.swing.undo.UndoManager;

/** Reversible document edits. Saving marks a revision without discarding its history. */
final class EditHistory {
    private final UndoManager edits = new UndoManager();
    private final Runnable changed;
    private Object revision = new Object();
    private Object saved = revision;
    private Object group;
    private Change groupedEdit;

    EditHistory(Runnable changed) {
        this.changed = changed;
    }

    boolean canUndo() { return edits.canUndo(); }
    boolean canRedo() { return edits.canRedo(); }
    boolean dirty() { return revision != saved; }

    void saved() {
        endGroup();
        saved = revision;
        changed.run();
    }

    void undo() {
        endGroup();
        edits.undo();
        changed.run();
    }

    void redo() {
        endGroup();
        edits.redo();
        changed.run();
    }

    void endGroup() {
        group = null;
        groupedEdit = null;
    }

    void record(Runnable undo, Runnable redo) {
        record(undo, redo, null);
    }

    void apply(Runnable undo, Runnable redo) {
        redo.run();
        record(undo, redo);
    }

    private void record(Runnable undo, Runnable redo, Object merge) {
        Object next = new Object();
        if (merge != null && merge == group) {
            groupedEdit.forward = redo;
            groupedEdit.after = next;
        } else {
            Change edit = new Change(undo, redo, revision, next);
            edits.addEdit(edit);
            group = merge;
            groupedEdit = merge == null ? null : edit;
        }
        revision = next;
        changed.run();
    }

    boolean setAttribute(Element node, String name, String text, Object merge) {
        boolean existed = node.hasAttribute(name);
        String previous = node.getAttribute(name);
        if (existed && previous.equals(text))
            return false;
        Runnable redo = () -> node.setAttribute(name, text);
        redo.run();
        record(() -> {
            if (existed)
                node.setAttribute(name, previous);
            else
                node.removeAttribute(name);
        }, redo, merge);
        return true;
    }

    void added(Node node) {
        Node parent = node.getParentNode();
        Node next = node.getNextSibling();
        record(() -> parent.removeChild(node), () -> parent.insertBefore(node, next));
    }

    void remove(Node node) {
        Node parent = node.getParentNode();
        Node next = node.getNextSibling();
        apply(() -> parent.insertBefore(node, next), () -> parent.removeChild(node));
    }

    void moveBefore(Node node, Node next) {
        Node parent = node.getParentNode();
        Node previousNext = node.getNextSibling();
        apply(() -> parent.insertBefore(node, previousNext), () -> parent.insertBefore(node, next));
    }

    private final class Change extends AbstractUndoableEdit {
        private final Runnable backward;
        private Runnable forward;
        private final Object before;
        private Object after;

        Change(Runnable backward, Runnable forward, Object before, Object after) {
            this.backward = backward;
            this.forward = forward;
            this.before = before;
            this.after = after;
        }

        @Override public void undo() {
            super.undo();
            backward.run();
            revision = before;
        }

        @Override public void redo() {
            super.redo();
            forward.run();
            revision = after;
        }
    }
}
