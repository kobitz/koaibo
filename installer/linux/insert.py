"""Insert into one already focused editable control. Never synthesize keys."""
import sys
import gi
gi.require_version("Atspi", "2.0")
from gi.repository import Atspi as A


def children(node):
    for i in range(min(node.get_child_count(), 512)):
        item = node.get_child_at_index(i)
        if item:
            yield item


def eligible(node):
    state = node.get_state_set()
    return (node.get_role() in (A.Role.TEXT, A.Role.ENTRY, A.Role.PARAGRAPH)
            and all(state.contains(flag) for flag in (A.StateType.FOCUSED, A.StateType.EDITABLE,
                                                       A.StateType.SHOWING, A.StateType.ENABLED)))


def insert(pid, text):
    if pid <= 1 or not text or any(ord(c) < 32 for c in text):
        return False
    frames = [frame for app in children(A.get_desktop(0)) if app.get_process_id() == pid
              for frame in children(app) if frame.get_state_set().contains(A.StateType.ACTIVE)]
    if len(frames) != 1:
        return False
    frame, = frames
    todo, fields = [frame], []
    for _ in range(1500):
        if not todo:
            break
        node = todo.pop()
        if eligible(node):
            fields.append(node)
        elif node.get_role() not in (A.Role.PASSWORD_TEXT, A.Role.TERMINAL):
            todo.extend(children(node))
    if todo or len(fields) != 1:
        return False
    field, = fields
    caret = field.get_caret_offset()
    field.clear_cache()
    frame.clear_cache()
    if (caret < 0 or field.get_n_selections() or field.get_process_id() != pid or not eligible(field)
            or not frame.get_state_set().contains(A.StateType.ACTIVE)):
        return False
    return field.insert_text(caret, text, len(text.encode("utf-8")))


if __name__ == "__main__":
    A.init()
    sys.exit(0 if insert(int(sys.argv[1]), sys.stdin.read()) else 1)
