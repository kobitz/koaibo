# Orb Capsule

The Orb Capsule bounces, rolls and spins. After resting for a short time, it rolls on its own and alternates direction. A direct throw can catch a mascot on the floor, a wall or a ceiling. The ball can capture up to the point of its first terrain contact. Drops, idle rolls and later bounces cannot capture. The ball only bounces from window sides and undersides where the contact point is exposed.

Open the ball’s **Run Behavior** menu and choose **Release** next to a stored mascot. The released mascot appears at the beam tip and enters its own Fall behavior. Release works if the set or an ancestor in its transformation chain is active in the Mascot Library. Balls and temporary battle effects cannot be captured.

Each ball stores its own saved-instance records. Captures retain the instance ID, damage, status, stat stages, scale, build and behavior overrides. The original location is cleared. A capture uses a warm beam that retracts toward the ball. A release uses a cool beam that extends out to the spawn point.

Each ball keeps its inventory across restarts, even when ordinary instance saving is off. Captured copies do not appear on the desktop at startup. Copies left outside the ball can still return. A filled ball keeps its inventory if you dismiss or deselect it. Use Respawn in the Mascot Library to recover a dismissed ball, or activate the set again if you deselected it. Releasing a mascot moves its saved record back to the desktop. Selected capsule sets without a saved ball start with one empty ball. Unpinned balls enter from inside the primary screen. The Thrown action in the pack opts in with `CaptureOnThrow="true"`. The rolling actions use `IdleRollSpeed` to control passive movement. `IdleRollDelay` controls the pause in ticks and defaults to 60.
