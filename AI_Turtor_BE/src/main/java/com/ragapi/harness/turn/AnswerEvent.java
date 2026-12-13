package com.ragapi.harness.turn;

/**
 * The student answered one understanding-check item.
 *
 * @param itemIndex      1-based item position ({@code quizIndex + 1})
 * @param attemptId      the check attempt id; an answer is recorded once per attempt id
 * @param selectedOption text of the chosen option, when known
 * @param correctOption  text of the correct option, when known
 * @param concept        what the item checks (its question), when known
 */
public record AnswerEvent(
        String conversationId,
        String messageId,
        int itemIndex,
        String attemptId,
        boolean correct,
        String selectedKey,
        String correctKey,
        String selectedOption,
        String correctOption,
        String concept
) {
}
