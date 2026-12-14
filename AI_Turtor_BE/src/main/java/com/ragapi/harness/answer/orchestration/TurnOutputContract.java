package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.turn.TutorAction;

/**
 * Worker 1's response format for each action of a planned turn. Only the lesson-shaped actions teach
 * before any question; a hint, a check of an attempt, a diagnostic question and a recap are not padded
 * into a lesson. Only lesson-shaped actions may end with the one probe question.
 */
final class TurnOutputContract {

    private TurnOutputContract() {
    }

    static String purpose(TutorAction action) {
        return switch (action) {
            case EXPLAIN -> "answer the student's question by explaining it from the material.";
            case TEACH_LESSON -> "teach a complete guided lesson on the target concept.";
            case RETEACH -> "the student just answered a check question wrongly: correct that mistake, then teach "
                    + "the concept again in a different, simpler way.";
            case HINT -> "give one hint toward the open question, without giving its answer.";
            case CHECK_ATTEMPT -> "judge the student's own attempt against the material.";
            case ASK_DIAGNOSIS -> "ask one short question to find out what the student does not understand.";
            case RECAP -> "summarize what this conversation covered.";
        };
    }

    static String forAction(TutorAction action, boolean probeAllowed) {
        String common = """
                - Write the answer as GitHub-flavored Markdown, directly (no JSON, no quoted string).
                - Use only COURSE MATERIAL CONTEXT. If it does not cover what the student asks, reply with exactly
                  [[NOT_IN_MATERIAL]] and nothing else.
                - Do not write "## Học chuyên sâu", "## Quiz tự luyện" or a sources section: they are added separately.
                """;
        String shape = switch (action) {
            case EXPLAIN -> """
                    - TEACH FIRST: start with a direct answer of 1-2 sentences, then explain in short paragraphs under
                      numbered headings ("## 1. ...", "## 2. ..."). An answer made only of questions is invalid.
                    - Show an example only when COURSE MATERIAL CONTEXT shows one, copied unchanged.
                    """;
            case TEACH_LESSON -> """
                    - TEACH FIRST: a complete guided lesson under numbered headings ("## 1. ...", "## 2. ..."):
                      define the selected concept, explain why it is needed and where it fits in the source's
                      hierarchy, then teach its key ideas in prerequisite order. Explain the relationship
                      between ideas before showing the material's own example (copied unchanged).
                      An example is an application of an explained idea, not the definition of the topic.
                      End with a short summary of what was actually taught.
                    - Derive the key ideas from the source headings and passages. Explain the mechanism, reasoning,
                      or usage appropriate to the material. For a relevant procedure, quantitative result, worked
                      trace, observation or language example, explain the source-supported steps and outcome.
                      Never claim to have covered a parent topic or longer source section when only a child
                      concept or excerpt was supplied. State which part remains for later lessons.
                    """;
            case RETEACH -> """
                    - Start with "## 1. Chẩn đoán lỗi sai": name the option the student chose and the correct option
                      (see Observed error in TURN PLAN) and explain in 2-3 sentences, from the material, why the
                      chosen option is wrong and the correct one is right.
                    - Then "## 2. Giảng lại dễ hiểu": teach the concept again, differently and in smaller steps.
                    """;
            case HINT -> """
                    - Give ONE hint of at most 4 short sentences that points to the idea or the part of the material
                      the student needs. No headings, no quiz, no list of options.
                    - Do NOT give the final answer, the correct option or a full solution.
                    - End with one short question that asks the student to try again.
                    """;
            case CHECK_ATTEMPT -> """
                    - The first line is exactly one of: "**Kết quả:** Đúng", "**Kết quả:** Đúng một phần",
                      "**Kết quả:** Chưa đúng".
                    - Then name the part of the student's own attempt you are judging, say what is right and what is
                      not, and explain the correct idea from the material in 2-5 sentences.
                    - Do not teach a whole new lesson and do not write a quiz.
                    """;
            case ASK_DIAGNOSIS -> """
                    - Ask exactly ONE short question (one sentence ending with "?") that finds out which part of the
                      target concept the student does not understand; you may offer 2-3 short choices inside it.
                    - No explanation, no headings, no lesson, no second question.
                    """;
            case RECAP -> """
                    - Summarize what the conversation covered on the target concept in 3-6 short bullets, each one a
                      point the material states. No new material, no quiz, no question list.
                    """;
        };
        // The quiz layout is described line by line: a "<question>" placeholder gets copied into the text.
        String probe = probeAllowed && action.allowsProbe()
                ? """
                - After the lesson you MAY end with ONE short check question under the heading "## Kiểm tra hiểu".
                  Write exactly one item (Q1 only). Its question, options and answer come from what you taught
                  and from the material.
                """ + CourseAnswerWorkerPipeline.QUIZ_ITEM_FORMAT.strip() + "\n"
                : """
                - Do NOT write any quiz, multiple-choice item or "## Kiểm tra hiểu" section.
                """;
        return ("Action " + action.name() + ":\n" + common + shape + probe).strip();
    }
}
