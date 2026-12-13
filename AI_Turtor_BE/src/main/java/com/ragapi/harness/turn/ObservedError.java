package com.ragapi.harness.turn;

/**
 * A wrong answer the student gave, as recorded by the understanding check. RETEACH aims at it.
 *
 * @param attemptId      the understanding-check attempt id
 * @param messageId      the assistant message whose item was answered
 * @param itemIndex      1-based item position
 * @param selectedKey    option the student chose
 * @param correctKey     the correct option
 * @param selectedOption text of the chosen option, when known
 * @param correctOption  text of the correct option, when known
 * @param concept        the concept the item checks, when known
 */
public record ObservedError(
        String attemptId,
        String messageId,
        int itemIndex,
        String selectedKey,
        String correctKey,
        String selectedOption,
        String correctOption,
        String concept
) {
}
