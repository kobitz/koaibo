package com.group_finity.mascot;

import java.util.List;
import javax.swing.SwingUtilities;

/** The moves and restrictions shared by both manual battle menus. */
final class ManualMoves {
    private ManualMoves() {}

    static boolean hasMenu(Mascot mascot) {
        return mascot.getOwnerId() < 0 && mascot.supportsBattleMoves();
    }

    static List<String> assigned(Mascot mascot) {
        return mascot.moveSlots().stream().filter(move -> !move.isEmpty()).toList();
    }

    static String unavailable(Mascot mascot, String move) {
        if (mascot.itemBlocksMove(move))
            return "Its held item stops it using moves that do no direct damage.";
        if (mascot.isAsleep()) return "Asleep.";
        String locked = mascot.choiceLockedMove();
        return locked.isEmpty() || locked.equals(move) ? null : "Locked into " + locked + ".";
    }

    static void select(Mascot mascot, String move) {
        SwingUtilities.invokeLater(() -> {
            if (mascot.isDisposed() || mascot.isMoveFainted() || !hasMenu(mascot)
                    || !mascot.moveSlots().contains(move) || unavailable(mascot, move) != null) return;
            mascot.noteMoveCast(move);
            if (mascot.isSelfMove(move)) mascot.requestSelfMove(move);
            else MoveTargeting.arm(mascot, move);
        });
    }
}
