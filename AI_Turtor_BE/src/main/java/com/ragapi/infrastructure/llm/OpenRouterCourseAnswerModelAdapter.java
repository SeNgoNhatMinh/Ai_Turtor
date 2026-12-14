package com.ragapi.infrastructure.llm;

import com.ragapi.service.llm.OpenRouterChatService;
import com.ragapi.harness.gateway.CourseAnswerModelGateway;
import com.ragapi.harness.gateway.LlmCall;
import com.ragapi.harness.gateway.LlmReply;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** OpenRouter/Ollama adapter exposed to course-answer services through a gateway. */
@Component
@RequiredArgsConstructor
public class OpenRouterCourseAnswerModelAdapter implements CourseAnswerModelGateway {

    private final OpenRouterChatService chatService;

    @Override
    public String generate(String prompt, String userMessage) {
        return chatService.generate(prompt, userMessage);
    }

    @Override
    public String generateQualityFallback(String prompt, String userMessage) {
        return chatService.generateQualityFallback(prompt, userMessage);
    }

    @Override
    public String generateWorker1(String prompt, String userMessage) {
        return chatService.generateWorker1Answer(prompt, userMessage);
    }

    @Override
    public String generateUtility(String prompt) {
        return chatService.generateUtility(prompt);
    }

    @Override
    public String generateGroundedUtility(String prompt) {
        return chatService.generateGroundedUtility(prompt);
    }

    @Override
    public boolean isOllamaOnlyActive() {
        return chatService.isOllamaOnlyActive();
    }

    /** Renders the source again for each provider attempt; see {@link OpenRouterChatService#call}. */
    @Override
    public LlmReply call(LlmCall call) {
        return chatService.call(call);
    }
}
