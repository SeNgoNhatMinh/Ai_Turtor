package com.ragapi.harness.behavior;

/**
 * The primary teaching-strategy instruction of one course answer.
 *
 * <p>It is written into the pedagogical context, but the lesson prompt moves it after the student
 * question: the token budget drops ACTIVE PEDAGOGICAL DIRECTIVES whole when a prompt is too long,
 * and with a normal amount of course material it always was, so no answer was ever written in the
 * strategy shown to the student. Everything after the student question is sent whole.
 */
public final class StrategyPromptBlock {

    public static final String HEADER = "PRIMARY TEACHING STRATEGY FOR THIS ANSWER";
    private static final String END = "Do not name the strategy to the student.";

    private StrategyPromptBlock() {
    }

    public static String of(StrategyExperimentService.StrategyChoice choice) {
        return HEADER + " (chosen from this student's own check results): "
                + choice.name() + " [" + choice.code() + "]\n"
                + choice.instruction() + "\n"
                + "Shape the whole explanation with this strategy; any other strategy notes are secondary. "
                + "It changes how you explain, never which facts you state: every fact still comes from "
                + "COURSE MATERIAL CONTEXT. " + END;
    }

    /** A pedagogical context split into its strategy block (or null) and everything else. */
    public record Split(String strategy, String rest) {
    }

    public static Split split(String pedagogicalContext) {
        if (pedagogicalContext == null || pedagogicalContext.isBlank()) {
            return new Split(null, pedagogicalContext);
        }
        int start = pedagogicalContext.indexOf(HEADER);
        if (start < 0) {
            return new Split(null, pedagogicalContext);
        }
        int endAt = pedagogicalContext.indexOf(END, start);
        int end = endAt < 0 ? pedagogicalContext.length() : endAt + END.length();
        String strategy = pedagogicalContext.substring(start, end).strip();
        String rest = (pedagogicalContext.substring(0, start) + pedagogicalContext.substring(end)).strip();
        return new Split(strategy, rest);
    }
}
