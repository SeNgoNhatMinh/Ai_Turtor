package com.ragapi.harness.answer.grounding;

import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.util.GroundingPromptRules;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GenerationEvidenceLogTest {

    private static final String GROUNDED = GroundingPromptRules.HEADER + "\nrules\n\nCOURSE MATERIAL CONTEXT:\n"
            + "Servlets override doGet.\n\nSTUDENT QUESTION:\nServlet là gì?";

    private final AiWorkerTraceService traces = mock(AiWorkerTraceService.class);
    private final GenerationEvidenceLog log = new GenerationEvidenceLog(traces);

    @Test
    void keepsAndTracesWhatTheWriterOfAGroundedAnswerRead() {
        when(traces.currentTraceId()).thenReturn("trace-1");

        log.onAnswerGenerated("worker-1-answer", "groq", "gpt-oss-120b", GROUNDED);

        assertThat(log.forTrace("trace-1")).singleElement()
                .satisfies(evidence -> assertThat(evidence.material()).isEqualTo("Servlets override doGet."));
        verify(traces).recordOutput(eq("trace-1"), eq("generation-evidence"), anyString(),
                eq("GENERATION_EVIDENCE"), contains("worker-1-answer: groq / gpt-oss-120b"), any());
    }

    @Test
    void ignoresAPromptWithoutCourseMaterialOrWithoutATrace() {
        when(traces.currentTraceId()).thenReturn("trace-1");
        log.onAnswerGenerated("answer", "groq", "m", "Chào bạn, hôm nay học gì?");
        when(traces.currentTraceId()).thenReturn(null);
        log.onAnswerGenerated("answer", "groq", "m", GROUNDED);

        assertThat(log.forTrace("trace-1")).isEmpty();
        assertThat(log.forTrace(null)).isEmpty();
        verify(traces, never()).recordOutput(any(), any(), any(), any(), any(), any());
    }

    @Test
    void keepsOnlyRecentCallsAndRecentTraces() {
        when(traces.currentTraceId()).thenReturn("trace-0");
        for (int call = 0; call < GenerationEvidenceLog.MAX_PER_TRACE + 2; call++) {
            log.onAnswerGenerated("answer-" + call, "groq", "m", GROUNDED);
        }
        assertThat(log.forTrace("trace-0")).hasSize(GenerationEvidenceLog.MAX_PER_TRACE)
                .last().satisfies(evidence -> assertThat(evidence.operation())
                        .isEqualTo("answer-" + (GenerationEvidenceLog.MAX_PER_TRACE + 1)));

        for (int trace = 1; trace <= GenerationEvidenceLog.MAX_TRACES; trace++) {
            when(traces.currentTraceId()).thenReturn("trace-" + trace);
            log.onAnswerGenerated("answer", "groq", "m", GROUNDED);
        }
        assertThat(log.forTrace("trace-0")).isEmpty();
        assertThat(log.forTrace("trace-" + GenerationEvidenceLog.MAX_TRACES)).hasSize(1);
    }
}
