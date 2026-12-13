package com.ragapi.harness.answer.grounding;

import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.grounding.verification.GenerationEvidence;
import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.service.llm.GenerationObserver;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps, per chat trace, which course material the calls that wrote the answer actually read, and
 * writes each one to the trace. The grounding check of the same turn reads it back to mark the
 * passages the writer never saw. Only material-grounded prompts inside a trace are kept, and only
 * for the most recent traces: this is an observability record, not a store.
 */
@Component
public class GenerationEvidenceLog implements GenerationObserver {

    static final int MAX_TRACES = 64;
    static final int MAX_PER_TRACE = 4;

    private final AiWorkerTraceService traceService;
    private final Map<String, List<GenerationEvidence>> byTrace = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<GenerationEvidence>> eldest) {
            return size() > MAX_TRACES;
        }
    };

    public GenerationEvidenceLog(AiWorkerTraceService traceService) {
        this.traceService = traceService;
    }

    @Override
    public void onAnswerGenerated(String operation, String provider, String model, String sentPrompt) {
        String traceId = traceService.currentTraceId();
        if (traceId == null || !PromptTokenBudget.isGroundedPrompt(sentPrompt)) {
            return;
        }
        GenerationEvidence evidence = GenerationEvidence.of(operation, provider, model, sentPrompt);
        if (!evidence.hasMaterial()) {
            return;
        }
        synchronized (byTrace) {
            List<GenerationEvidence> recorded = byTrace.computeIfAbsent(traceId, ignored -> new ArrayList<>());
            if (recorded.size() >= MAX_PER_TRACE) {
                recorded.remove(0);
            }
            recorded.add(evidence);
        }
        traceService.recordOutput(traceId, "generation-evidence",
                "Tài liệu mô hình viết câu trả lời đã đọc (" + evidence.material().length() + " ký tự"
                        + (evidence.shortened() ? ", đã bị cắt" : "") + "; sha256 " + evidence.fingerprint() + ")",
                "GENERATION_EVIDENCE", evidence.summary(), null);
    }

    /** What the answer-writing calls of this trace read, oldest first; empty when nothing was recorded. */
    public List<GenerationEvidence> forTrace(String traceId) {
        if (traceId == null) {
            return List.of();
        }
        synchronized (byTrace) {
            List<GenerationEvidence> recorded = byTrace.get(traceId);
            return recorded == null ? List.of() : List.copyOf(recorded);
        }
    }
}
