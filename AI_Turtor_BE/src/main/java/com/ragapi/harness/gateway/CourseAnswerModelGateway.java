package com.ragapi.harness.gateway;

import com.ragapi.harness.context.CompiledPrompt;
import com.ragapi.harness.context.PromptBudget;

/** Model operations required by the course answer domain. */
public interface CourseAnswerModelGateway {

    String generate(String prompt, String userMessage);

    String generateQualityFallback(String prompt, String userMessage);

    /** Worker 1 main-answer generation on its preferred model order. */
    String generateWorker1(String prompt, String userMessage);

    String generateUtility(String prompt);

    /** A utility call that writes or checks course content: fixed models only. Null when it failed. */
    String generateGroundedUtility(String prompt);

    boolean isOllamaOnlyActive();

    /**
     * A turn-pipeline call: the source is rendered for each provider attempt's own budget. This
     * default renders once at the previous budget, for gateways that do not implement it.
     */
    default LlmReply call(LlmCall call) {
        long started = System.nanoTime();
        CompiledPrompt prompt = call.source().render(PromptBudget.legacyDefault());
        String text = switch (call.role()) {
            case WRITER -> generateWorker1(prompt.text(), call.studentQuestion());
            case REVIEWER, QUIZ -> generateGroundedUtility(prompt.text());
            case PLANNER, UTILITY -> generateUtility(prompt.text());
        };
        return new LlmReply(text, null, null, null, prompt, 1, null, null,
                (System.nanoTime() - started) / 1_000_000L);
    }
}
