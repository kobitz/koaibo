# Pokéball mascot (design)

A mostly inert ball that stores mascots dropped or thrown into it and lets you release them again.

**Storage.** Each ball keeps its own list of `SavedMascotData.Entry` records (the same record used for saved mascots, so a stored mascot keeps its scale, damage, ability, item, moves, stat points, status, stat stages and every other saved setting). Position and behaviour are not kept; a released mascot appears at the ball and falls or hops out.

**Run Behaviors menu.** Built from the ball's list. Clicking an entry releases it.
- Image set not enabled: stored but greyed out, like a locked move.
- Fainted: greyed out and not releasable, name tinted red to show it is fainted rather than unavailable.
- Already out (the same saved ID is on the desktop): greyed out as "already out"; its name is yellow with a question mark, and clicking it sends the ball hopping over to recapture that mascot.

**Movement.** One sprite. Bounce and roll come from the ball's velocity at landing (its velocity delta), rotation is a transform, so no extra bounce or roll sprites are needed. Collision on by default.

**Capture.** The ball hops, opens and fires a beam; the target's brightness ramps towards the beam colour and the target vanishes into the ball. **Release** is the reverse: the ball opens, fires the beam, the mascot appears at full brightness and fades to normal while the beam dies.

**Done:** status and stat stages are saved with a mascot (`status` setting, `BattleStatus.export/restore`).
