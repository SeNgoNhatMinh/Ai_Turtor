package com.ragapi.harness.eval;

import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.orchestration.CourseAnswerGenerationStageService;
import com.ragapi.harness.answer.orchestration.CourseAnswerPreparation;
import com.ragapi.harness.answer.orchestration.CourseAnswerPreparationService;
import com.ragapi.harness.answer.orchestration.CourseAnswerResultService;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Evaluation seams for the offline answer-quality runner (scripts/eval). Off unless
 * app.eval.endpoints.enabled=true; never enable it on a deployment that serves students.
 *
 * Retrieval snapshot: the production preparation step (prompt guard, retrieval, context build)
 * without generation, so recall@k is measured and the material can be frozen per case.
 * Frozen-material answer: the production generation stage (Worker 1, workers 2-3, grounding check,
 * guards) on a stored context, so generation is measured apart from retrieval. The answer cache is
 * neither read nor written.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.eval.endpoints.enabled", havingValue = "true")
public class EvalSnapshotService {
    static final int MAX_FROZEN_CONTEXT_CHARS = 20_000;
    static final int MAX_FROZEN_CHUNKS = 40;
    private static final String AI_TRACE_ID = "aiTraceId";

    private final CourseAnswerPreparationService preparationService;
    private final CourseAnswerResultService resultService;
    private final CourseAnswerGenerationStageService generationStageService;
    private final AiWorkerTraceService traceService;
    private final CourseMaterialStoreGateway materialStore;

    public record EvalQuestion(String question, String courseId, String classId, String teachingMode) {
    }

    public record FrozenChunk(String chunkId, String materialId, String content, Double score,
                              String chapterTitle, String sectionTitle) {
    }

    public record FrozenMaterialRequest(EvalQuestion query, String retrievalQuestion, String context,
                                        List<FrozenChunk> chunks, List<String> sourceLabels, Double confidence) {
    }

    public Map<String, Object> captureRetrieval(EvalQuestion query) {
        CourseAnswerRequest request = toRequest(requireQuestion(query));
        CourseAnswerPreparation prepared = preparationService.prepare(request, System.nanoTime());
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("retrievalQuestion", prepared.retrievalQuestion());
        snapshot.put("immediateAnswer", prepared.hasImmediateAnswer());
        snapshot.put("blockedBeforeGeneration",
                !prepared.hasImmediateAnswer() && resultService.validateGrounding(prepared).isPresent());
        snapshot.put("grounded", prepared.grounded());
        snapshot.put("groundingType", prepared.groundingType());
        snapshot.put("confidence", prepared.confidence());
        snapshot.put("sourceLabels", prepared.sourceLabels() == null ? List.of() : prepared.sourceLabels());
        snapshot.put("chunks", chunkRows(prepared.chunks()));
        snapshot.put("context", prepared.context() == null ? "" : prepared.context());
        return snapshot;
    }

    public Map<String, Object> answerFromFrozenMaterial(FrozenMaterialRequest frozen) {
        if (frozen == null) {
            throw new IllegalArgumentException("frozen material is required");
        }
        EvalQuestion query = requireQuestion(frozen.query());
        String context = frozen.context() == null ? "" : frozen.context();
        if (context.isBlank() || context.length() > MAX_FROZEN_CONTEXT_CHARS) {
            throw new IllegalArgumentException("context must hold 1-" + MAX_FROZEN_CONTEXT_CHARS + " characters");
        }
        List<FrozenChunk> chunks = frozen.chunks() == null ? List.of() : frozen.chunks();
        if (chunks.size() > MAX_FROZEN_CHUNKS) {
            throw new IllegalArgumentException("at most " + MAX_FROZEN_CHUNKS + " chunks");
        }
        List<String> materialIds = chunks.stream()
                .map(FrozenChunk::materialId)
                .filter(EvalSnapshotService::hasText)
                .distinct()
                .toList();
        Map<String, CourseMaterial> materialsById = new LinkedHashMap<>();
        if (!materialIds.isEmpty()) {
            List<CourseMaterial> loaded = materialStore.findMetadataByIds(materialIds);
            if (loaded != null) {
                for (CourseMaterial material : loaded) {
                    if (material != null && material.getId() != null
                            && query.courseId().equalsIgnoreCase(material.getCourseId())) {
                        materialsById.put(material.getId(), material);
                    }
                }
            }
        }
        boolean citationMetadataComplete = materialsById.keySet().containsAll(materialIds);
        CourseAnswerRequest request = toRequest(query);
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                query.question().trim(),
                query.courseId(),
                hasText(frozen.retrievalQuestion()) ? frozen.retrievalQuestion() : query.question().trim(),
                chunks.stream().map(chunk -> toRetrievedChunk(chunk, query)).toList(),
                context,
                materialsById,
                "COURSE_MATERIAL",
                frozen.sourceLabels() == null ? List.of() : frozen.sourceLabels(),
                frozen.confidence() == null ? 0.0 : frozen.confidence(),
                true,
                true,
                false,
                null);

        String traceId = traceService.newTraceId();
        String previousTraceId = MDC.get(AI_TRACE_ID);
        MDC.put(AI_TRACE_ID, traceId);
        long started = System.nanoTime();
        try {
            CourseRagAnswer answer = generationStageService.generate(prepared);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("aiTraceId", traceId);
            result.put("latencyMs", (System.nanoTime() - started) / 1_000_000L);
            result.put("answer", answer.getAnswer());
            result.put("escalationRecommended", Boolean.TRUE.equals(answer.getEscalationRecommended()));
            result.put("escalationReason", answer.getEscalationReason());
            result.put("groundingType", answer.getGroundingType());
            result.put("answerStatus", answer.getAnswerStatus());
            result.put("citationMetadataComplete", citationMetadataComplete);
            result.put("confidence", answer.getConfidence());
            result.put("sources", answer.getSources() == null ? List.of() : answer.getSources());
            result.put("citedChunkIds", citedChunkIds(answer.getSourceEvidence()));
            return result;
        } finally {
            if (previousTraceId == null) {
                MDC.remove(AI_TRACE_ID);
            } else {
                MDC.put(AI_TRACE_ID, previousTraceId);
            }
        }
    }

    private static EvalQuestion requireQuestion(EvalQuestion query) {
        if (query == null || !hasText(query.question()) || !hasText(query.courseId())) {
            throw new IllegalArgumentException("question and courseId are required");
        }
        return query;
    }

    private static CourseAnswerRequest toRequest(EvalQuestion query) {
        return CourseAnswerRequest.builder()
                .question(query.question().trim())
                .courseId(query.courseId().trim())
                .classId(hasText(query.classId()) ? query.classId().trim() : null)
                .teachingMode(hasText(query.teachingMode()) ? query.teachingMode().trim() : null)
                .build();
    }

    private static RetrievedCourseChunk toRetrievedChunk(FrozenChunk chunk, EvalQuestion query) {
        return new RetrievedCourseChunk(
                chunk.content() == null ? "" : chunk.content(),
                chunk.score(),
                chunk.materialId(),
                query.courseId(),
                query.classId(),
                null,
                null,
                null,
                null,
                null,
                chunk.chapterTitle(),
                null,
                chunk.sectionTitle(),
                chunk.chunkId(),
                null,
                null,
                null,
                List.of());
    }

    private static List<Map<String, Object>> chunkRows(List<RetrievedCourseChunk> chunks) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (chunks == null) {
            return rows;
        }
        int rank = 1;
        for (RetrievedCourseChunk chunk : chunks) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rank", rank++);
            row.put("chunkId", chunk.chunkId());
            row.put("materialId", chunk.materialId());
            row.put("score", chunk.score());
            row.put("chapterTitle", chunk.chapterTitle());
            row.put("sectionTitle", chunk.sectionTitle());
            row.put("content", chunk.content() == null ? "" : chunk.content());
            rows.add(row);
        }
        return rows;
    }

    private static List<String> citedChunkIds(List<RagSourceEvidence> evidence) {
        if (evidence == null) {
            return List.of();
        }
        return evidence.stream()
                .map(RagSourceEvidence::getChunkId)
                .filter(EvalSnapshotService::hasText)
                .toList();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
