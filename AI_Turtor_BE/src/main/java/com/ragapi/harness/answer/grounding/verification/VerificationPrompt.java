package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.util.GroundingPromptRules;

/**
 * The prompt of one grounding check: the labelled material, the student question, the labelled
 * units and the instructions. Nothing the checker judges or cites is shortened here; the caller
 * sizes the material and the units, and the prompt budget refuses a check that does not fit
 * instead of shortening it.
 */
public final class VerificationPrompt {

    /** The question only informs the coverage decision; a longer one is shortened visibly. */
    static final int QUESTION_CHARS = 600;
    static final String QUESTION_SHORTENED = " [question shortened]";

    private VerificationPrompt() {
    }

    public static String build(VerificationRequest request) {
        return "<course_material>\n" + request.evidence().render() + "\n</course_material>\n"
                + "<student_question>\n" + question(request.question()) + "\n</student_question>\n"
                + "<tutor_content>\n" + request.renderUnits() + "\n</tutor_content>\n\n"
                + GroundingPromptRules.verifierInstructions(
                        request.assessCoverage(), request.assessPedagogy(), request.unitIds());
    }

    private static String question(String question) {
        if (question == null || question.isBlank()) {
            return "(none)";
        }
        String text = question.strip();
        return text.length() <= QUESTION_CHARS ? text : text.substring(0, QUESTION_CHARS) + QUESTION_SHORTENED;
    }
}
