package com.ragapi.harness.context;

/**
 * The smallest piece of context the compiler keeps or drops: a rule, a learner fact, a turn of
 * history or one evidence passage. A unit is never cut part way; it is in the prompt whole or
 * it is reported as dropped.
 *
 * @param id         stable id, reported when the unit is dropped
 * @param text       rendered text
 * @param retention  PROTECTED units are never dropped: if they alone exceed the budget the
 *                   compile fails with {@link ContextOverflowException}
 * @param priority   among OPTIONAL units, lower priority is dropped first
 * @param evidenceId the evidence id (E1, E2…) for a material passage, else null
 */
public record ContextUnit(String id, String text, Retention retention, int priority, String evidenceId) {

    public enum Retention { PROTECTED, OPTIONAL }

    public ContextUnit {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("context unit needs an id");
        }
        text = text == null ? "" : text.strip();
        retention = retention == null ? Retention.OPTIONAL : retention;
    }

    public static ContextUnit required(String id, String text) {
        return new ContextUnit(id, text, Retention.PROTECTED, Integer.MAX_VALUE, null);
    }

    public static ContextUnit optional(String id, String text, int priority) {
        return new ContextUnit(id, text, Retention.OPTIONAL, priority, null);
    }

    public static ContextUnit evidence(String evidenceId, String text, boolean required, int priority) {
        return new ContextUnit("evidence:" + evidenceId, text,
                required ? Retention.PROTECTED : Retention.OPTIONAL,
                required ? Integer.MAX_VALUE : priority, evidenceId);
    }

    public boolean isProtected() {
        return retention == Retention.PROTECTED;
    }

    public boolean isEmpty() {
        return text.isEmpty();
    }
}
