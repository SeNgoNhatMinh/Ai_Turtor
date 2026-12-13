package com.ragapi.harness.turn;

/**
 * A question the tutor asked and the student has not answered yet. The answer key is never
 * stored here: it stays on the assistant message, so a hint cannot leak it.
 *
 * @param itemId    stable id, {@code messageId + "#" + itemIndex}
 * @param messageId the assistant message that asked it
 * @param itemIndex 1-based position of the item in that message
 * @param concept   the concept it checks, when known
 * @param askedAtVersion learner-state version that recorded it
 */
public record PendingItem(
        Kind kind,
        String itemId,
        String messageId,
        int itemIndex,
        String concept,
        long askedAtVersion
) {
    public enum Kind { PROBE, QUIZ_ITEM, EXERCISE }

    public static String itemId(String messageId, int itemIndex) {
        return messageId + "#" + itemIndex;
    }
}
