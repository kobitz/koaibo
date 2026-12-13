# Save Data and Save Location

**Desktop & Tools → Save Data** is an image-set option. Enable it from any copy to save all current copies of that set, including per-instance scale, manual-only mode, floor collision, tooltip, assistant mode, disabled toggleable behaviors, default eye tracking and damage taken. Shared image-set/global options continue to use their existing settings. This is not a backup of AI memory, transient script state, or current animation frames.

**Save Location** is per instance and captures position, facing and behavior at the time it is checked. Turn it off to clear that location without discarding the instance's settings. On restart, pinned copies are placed at their saved locations; other saved copies use normal spawning. A selected set with Save Data disabled uses normal spawning unless it has pins. An entirely empty saved population falls back to one mascot so the engine does not immediately exit. The saved behavior is restarted, not resumed partway through a frame.

Save Data is checkpointed when normal settings are written and at graceful exit, not every animation tick. A forced termination can lose changes since the previous checkpoint. Dismissing a copy removes its pin and excludes it from subsequent checkpoints. Turning Save Data off clears stored data for that set without unpinning copies or changing live settings. When a copy transforms its stable identity stays the same; its new image set determines whether its data is saved. Koaibo disguises also keep their original form and face across a restart when saved or pinned. A new copy gets a new ID. Selecting a different image set retains stored records for unloaded packs.

Legacy pinned sensor choices automatically enable Save Data for their set and migrate to independent instance records. Older shared settings remain shared. Existing `PinnedMascot.<id>` records are reused; newly created instances have UUIDs. `SavedMascot.<id>` is a versioned settings record, with no location fields. Never distribute these personal records in installers or pack archives. The legacy global per-set scale/assistant defaults remain available for unsaved copies.

Windows smoke test: create three copies, assign CPU/GPU/RAM tracking and different scales, pin just one, enable Save Data, exit normally and restart. Verify three copies, exactly one pin, distinct settings, and automatic reaction overrides. Unpin and restart, then dismiss one and restart; verify counts and tracking. Disable Save Data while pinning one, restart and confirm only the pin returns with normal defaults. Also test language/global scale reload, changing selected packs and transformations.

## Respawning from the Mascot Library

Use **Respawn** beside **Call Another** to reload a set's XML and battle profile. **Respawn All** reloads the active population. Both refresh shared battle definitions, including `img/moves/conf/moves.txt`. A live instance keeps its current build and overrides, which take precedence over edited defaults. A saved instance and its live copy count once. Temporary projectiles and substitutes disappear with their owner.

Unpinned mascots enter from the top of the primary screen. A valid pin restores its behavior, position and facing. A pin outside all connected displays falls back to the centre of a display without rewriting the saved coordinates. Respawning a saved-only set activates it. Pending Library selection changes still require **Apply Selection**.

Use the Settings window for global preferences. Respawn does not reread the running application's `conf/settings.properties` or replace cached pose artwork.
