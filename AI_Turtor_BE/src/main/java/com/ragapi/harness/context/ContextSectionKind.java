package com.ragapi.harness.context;

/**
 * The parts of a compiled tutor context, in the order they are rendered. The turn plan sits
 * right before the student's turn and the output contract closes the prompt, so the parts the
 * answer must follow are the last ones the model reads.
 */
public enum ContextSectionKind {
    CORE_POLICY,
    LEARNER_SLICE,
    CONVERSATION_SLICE,
    EVIDENCE_PACK,
    TURN_PLAN,
    USER_TURN,
    OUTPUT_CONTRACT
}
