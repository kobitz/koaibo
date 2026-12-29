# VM test: screen edge fix

1. Click the copy button on the box below.
2. Open Terminal, press Ctrl+Shift+V, then Enter.
3. Log out and back in.

```bash
sed -i 's/move_frame(false, x, y);/move_frame(true, x, y);/' ~/.local/share/gnome-shell/extensions/windows@koaibo.github.io/extension.js && echo "DONE - now log out and back in"
```

To undo, before installing a newer Koaibo:

```bash
sed -i 's/move_frame(true, x, y);/move_frame(false, x, y);/' ~/.local/share/gnome-shell/extensions/windows@koaibo.github.io/extension.js && echo "UNDONE"
```
