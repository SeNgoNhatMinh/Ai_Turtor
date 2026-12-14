package com.ragapi.dto;

/**
 * What became of a course-material answer, set where the outcome is decided (the grounding check,
 * the writer's refusal, a failed generation), never inferred from the answer text. An answer that
 * was not checked against course material (a graded work review, small talk, a scope reply) has none.
 */
public enum AnswerStatus {
    /** Every delivered part passed the grounding check, or a senior reviewed it. */
    VERIFIED,
    /** Passed the check after parts the material does not support were removed. */
    PARTIAL,
    /** A generated lesson lost required teaching content during validation and was withheld. */
    INCOMPLETE,
    /** Source-grounded chapter plan; its learning units have not yet been taught. */
    ROADMAP,
    /** The course material does not teach what was asked; nothing was taught. */
    INSUFFICIENT_MATERIAL,
    /** A lesson was written, but the grounding check could not be completed, so it was withheld. */
    VERIFICATION_UNAVAILABLE,
    /** No usable lesson could be written. */
    GENERATION_UNAVAILABLE;

    /** The status of a lesson that passed the check with {@code removedUnits} units removed. */
    public static AnswerStatus ofCheckedLesson(int removedUnits) {
        return removedUnits > 0 ? PARTIAL : VERIFIED;
    }

    /** The API and stored form: the constant's name, or null. */
    public static String nameOf(AnswerStatus status) {
        return status == null ? null : status.name();
    }
}
