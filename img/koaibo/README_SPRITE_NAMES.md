# Koaibo — descriptive sprite names

Naming-only migration of the supplied Koaibo pack. Lowercase snake_case and zero-padded animation sequences follow Frieren's convention. `shime1.png` is unchanged.

- 174 filenames renamed; all 175 runtime sprites preserved byte-for-byte.
- `conf/actions.xml` and `conf/face.xml` references updated; anchors, velocity, timing, face rotations, behaviors, and other configurations unchanged.
- 23 sprites have no action reference. They are retained under `legacy_` names; a face rotation hint may still refer to one of them.
- `sprite_manifest.json` uses the current names and records previous filenames and action usage.
- `sprite_renumber_map.json` preserves the historical maps and adds named mappings.
- `previews/named_sprite_index.png` is the new contact sheet. Older previews, version notes, and source_art build scripts are historical and intentionally retain their original numbering.

Install with Koaibo closed: back up the existing `img/koaibo` folder outside `img`, then replace it with the `koaibo` folder in this archive. Do not merge; doing so leaves the old filenames. If your installed `conf/memory.json` is newer, keep your local copy.

Static validation: archive integrity, all Image references, reverse filename substitution, and byte-identical PNG contents checked. The Windows application was not run; test movement, wall/ceiling transitions and dynamic face rendering after installation.
