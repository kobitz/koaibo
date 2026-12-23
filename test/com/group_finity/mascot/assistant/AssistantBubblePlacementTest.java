package com.group_finity.mascot.assistant;

import java.awt.Rectangle;
import java.util.List;
import com.group_finity.mascot.effect.StatusBadge;

public final class AssistantBubblePlacementTest
{
    public static void main(String[] args)
    {
        final Rectangle left = new Rectangle(-1920, 0, 1920, 1080);
        final Rectangle right = new Rectangle(0, 0, 1920, 1080);
        final Rectangle upper = new Rectangle(-1600, -900, 1600, 900);
        final Rectangle[] screens = { right, left, upper };

        check(left, AssistantBubble.nearestScreen(-1915, 380, screens));
        check(left, AssistantBubble.nearestScreen(-1955, 380, screens));
        check(left, AssistantBubble.nearestScreen(-1900, 1080, screens));
        check(right, AssistantBubble.nearestScreen(0, 380, screens));
        check(upper, AssistantBubble.nearestScreen(-1000, -850, screens));

        // A narrow gap between the monitor edge and window cannot fit the bubble.
        // Fall back to the anchor's monitor while retaining the work area height.
        final Rectangle work = new Rectangle(-1920, 0, 1920, 1040);
        final Rectangle gap = new Rectangle(-1920, 0, 20, 1040);
        check(work, AssistantBubble.insideWalls(work, gap, 250, 120));
        final Rectangle floorMascot = new Rectangle(-1900, 960, 80, 80);
        final Rectangle ceilingMascot = new Rectangle(-1900, 0, 80, 80);
        final Rectangle chatAbove = AssistantBubble.chatArea(work, floorMascot,
            new StatusBadge.Placement(915, 956, true), 120);
        final Rectangle chatBelow = AssistantBubble.chatArea(work, ceilingMascot,
            new StatusBadge.Placement(84, 125, false), 120);
        if (chatAbove.getMaxY() >= 915 || chatBelow.y <= 125)
            throw new AssertionError("Chat must stay farther from the mascot than the badge.");
        final Rectangle middleMascot = new Rectangle(-1900, 130, 80, 80);
        final Rectangle fallback = AssistantBubble.chatArea(work, middleMascot,
            new StatusBadge.Placement(85, 126, true), 120);
        if (fallback.y <= middleMascot.getMaxY())
            throw new AssertionError("Chat should use the opposite side when the preferred stack cannot fit.");
        check(work, AssistantBubble.chatArea(work, floorMascot, null, 120));
        final var oldChat = new AssistantBubble.Message("Older message", null);
        oldChat.fromChatter = true;
        oldChat.alpha = 0.5f;
        final var newChat = new AssistantBubble.Message("Newer message", null);
        newChat.fromChatter = true;
        final var label = new AssistantBubble.Message("Viewer", null);
        final var stack = List.of(oldChat, newChat, label);
        if (!AssistantBubble.chatRows(stack, label).equals(List.of(oldChat, newChat)))
            throw new AssertionError("The name label must be separate from the rendered message stack.");
        if (!AssistantBubble.chatRows(stack, null).equals(stack))
            throw new AssertionError("Ordinary messages must keep their existing order.");
        if (AssistantBubble.chatterOpacity(stack) != 1f)
            throw new AssertionError("A new message should restore full label opacity.");
        newChat.alpha = 0f;
        if (AssistantBubble.chatterOpacity(stack) != 0.5f)
            throw new AssertionError("An older visible message must keep the label visible.");
        oldChat.alpha = 0f;
        if (AssistantBubble.chatterOpacity(stack) != 0f)
            throw new AssertionError("The label must fade out when its chat messages have faded.");
        var reply = new AssistantBubble.Message("A chat message", null, "@viewer");
        if (!"@viewer ".equals(reply.replyPrefix()) || reply.hasReplyText("@viewer")
            || !reply.hasReplyText("@viewer thanks!") || !label.replyPrefix().isEmpty())
            throw new AssertionError("Chat replies should start with a single editable mention and require a reply.");
        System.out.println("AssistantBubblePlacementTest passed.");
    }

    private static void check(Rectangle expected, Rectangle actual)
    {
        if (!expected.equals(actual))
            throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
