package com.ragapi.service.llm;

/**
 * Told which prompt a student-facing answer was actually generated from: after privacy masking,
 * fitting to the token budget and any shortening a provider asked for. This lets the course-answer
 * pipeline record exactly which course material the answering model read.
 * An observer must not throw; a failure is logged and ignored.
 */
@FunctionalInterface
public interface GenerationObserver {

    void onAnswerGenerated(String operation, String provider, String model, String sentPrompt);
}
