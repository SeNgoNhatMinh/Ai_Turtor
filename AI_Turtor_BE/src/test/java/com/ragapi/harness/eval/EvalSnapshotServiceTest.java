package com.ragapi.harness.eval;

import com.ragapi.controller.AdminEvalController;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EvalSnapshotServiceTest {

    private CourseAnswerPreparationService preparation;
    private CourseAnswerResultService results;
    private CourseAnswerGenerationStageService generation;
    private AiWorkerTraceService traces;
    private CourseMaterialStoreGateway materialStore;
    private EvalSnapshotService service;

    @BeforeEach
    void setUp() {
        preparation = mock(CourseAnswerPreparationService.class);
        results = mock(CourseAnswerResultService.class);
        generation = mock(CourseAnswerGenerationStageService.class);
        traces = mock(AiWorkerTraceService.class);
        materialStore = mock(CourseMaterialStoreGateway.class);
        when(traces.newTraceId()).thenReturn("eval-trace-1");
        service = new EvalSnapshotService(preparation, results, generation, traces, materialStore);
    }

    @AfterEach
    void clearMdc() {
        MDC.remove("aiTraceId");
    }

    @Test
    void seamsExistOnlyWhenTheEvalPropertyIsTrue() {
        for (Class<?> type : List.of(EvalSnapshotService.class, AdminEvalController.class)) {
            ConditionalOnProperty condition = type.getAnnotation(ConditionalOnProperty.class);
            assertEquals("app.eval.endpoints.enabled", condition.name()[0]);
            assertEquals("true", condition.havingValue());
            assertFalse(condition.matchIfMissing());
        }
    }

    @Test
    void retrievalSnapshotKeepsTheRankOrderAndDoesNotGenerate() {
        var request = CourseAnswerRequest.builder().question("servlet là gì").courseId("PRJ301").build();
        var prepared = new CourseAnswerPreparation(request, 0L, "servlet là gì", "PRJ301", "what is a servlet",
                List.of(chunk("m1#c7", "Servlet text"), chunk("m1#c2", "Container text")),
                "COURSE MATERIAL", Map.of(), "COURSE_MATERIAL", List.of("PRJ301 book"), 0.8, true, false, false, null);
        when(preparation.prepare(any(), anyLong())).thenReturn(prepared);
        when(results.validateGrounding(prepared)).thenReturn(Optional.empty());

        Map<String, Object> snapshot = service.captureRetrieval(
                new EvalSnapshotService.EvalQuestion("servlet là gì", "PRJ301", null, null));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> chunks = (List<Map<String, Object>>) snapshot.get("chunks");
        assertEquals(List.of("m1#c7", "m1#c2"), chunks.stream().map(row -> row.get("chunkId")).toList());
        assertEquals(1, chunks.get(0).get("rank"));
        assertEquals("what is a servlet", snapshot.get("retrievalQuestion"));
        assertEquals("COURSE MATERIAL", snapshot.get("context"));
        assertEquals(false, snapshot.get("blockedBeforeGeneration"));
        verifyNoInteractions(generation);
    }

    @Test
    void frozenAnswerUsesTheStoredContextAndNeverTheCache() {
        CourseMaterial material = new CourseMaterial();
        material.setId("m1");
        material.setCourseId("PRJ301");
        material.setTitle("Course material");
        when(materialStore.findMetadataByIds(List.of("m1"))).thenReturn(List.of(material));
        AtomicReference<String> traceDuringGeneration = new AtomicReference<>();
        when(generation.generate(any())).thenAnswer(invocation -> {
            traceDuringGeneration.set(MDC.get("aiTraceId"));
            return CourseRagAnswer.builder()
                    .answer("Servlet là lớp Java chạy trong container.")
                    .escalationRecommended(false)
                    .groundingType("COURSE_MATERIAL")
                    .sourceEvidence(List.of(RagSourceEvidence.builder().chunkId("m1#c7").build()))
                    .build();
        });

        Map<String, Object> result = service.answerFromFrozenMaterial(new EvalSnapshotService.FrozenMaterialRequest(
                new EvalSnapshotService.EvalQuestion("servlet là gì", "PRJ301", "SE1840", "EXPLAIN_CONCEPT"),
                "what is a servlet",
                "COURSE MATERIAL CONTEXT: A servlet is a Java class.",
                List.of(new EvalSnapshotService.FrozenChunk("m1#c7", "m1", "A servlet is a Java class.", 0.9, "Ch 1", null)),
                List.of("PRJ301 book"),
                0.9));

        ArgumentCaptor<CourseAnswerPreparation> captured = ArgumentCaptor.forClass(CourseAnswerPreparation.class);
        verify(generation).generate(captured.capture());
        CourseAnswerPreparation prepared = captured.getValue();
        assertEquals("COURSE MATERIAL CONTEXT: A servlet is a Java class.", prepared.context());
        assertTrue(prepared.skipAnswerCache());
        assertEquals("m1#c7", prepared.chunks().get(0).chunkId());
        assertEquals(material, prepared.materialsById().get("m1"));
        assertEquals("EXPLAIN_CONCEPT", prepared.request().teachingMode());
        assertEquals("eval-trace-1", traceDuringGeneration.get());
        assertEquals("eval-trace-1", result.get("aiTraceId"));
        assertEquals(List.of("m1#c7"), result.get("citedChunkIds"));
        assertEquals(true, result.get("citationMetadataComplete"));
        assertNull(MDC.get("aiTraceId"));
        verify(preparation, never()).prepare(any(), anyLong());
    }

    @Test
    void frozenAnswerDoesNotUseMetadataFromAnotherCourse() {
        CourseMaterial otherCourse = new CourseMaterial();
        otherCourse.setId("m1");
        otherCourse.setCourseId("OTHER");
        when(materialStore.findMetadataByIds(List.of("m1"))).thenReturn(List.of(otherCourse));
        when(generation.generate(any())).thenReturn(CourseRagAnswer.builder()
                .answer("Example lesson").build());

        Map<String, Object> result = service.answerFromFrozenMaterial(
                new EvalSnapshotService.FrozenMaterialRequest(
                        new EvalSnapshotService.EvalQuestion("learn a topic", "PRJ301", null, "LESSON_TEACH"),
                        null, "Source material", List.of(new EvalSnapshotService.FrozenChunk(
                        "chunk-1", "m1", "Source material", 0.9, "Chapter", "Section")),
                        List.of(), 0.9));

        ArgumentCaptor<CourseAnswerPreparation> captured = ArgumentCaptor.forClass(CourseAnswerPreparation.class);
        verify(generation).generate(captured.capture());
        assertTrue(captured.getValue().materialsById().isEmpty());
        assertEquals(false, result.get("citationMetadataComplete"));
    }

    @Test
    void frozenAnswerRejectsMissingOrOversizedMaterial() {
        var question = new EvalSnapshotService.EvalQuestion("servlet là gì", "PRJ301", null, null);
        assertThrows(IllegalArgumentException.class, () -> service.answerFromFrozenMaterial(
                new EvalSnapshotService.FrozenMaterialRequest(question, null, " ", List.of(), List.of(), null)));
        String huge = "x".repeat(EvalSnapshotService.MAX_FROZEN_CONTEXT_CHARS + 1);
        assertThrows(IllegalArgumentException.class, () -> service.answerFromFrozenMaterial(
                new EvalSnapshotService.FrozenMaterialRequest(question, null, huge, List.of(), List.of(), null)));
        assertThrows(IllegalArgumentException.class, () -> service.captureRetrieval(
                new EvalSnapshotService.EvalQuestion(" ", "PRJ301", null, null)));
        verifyNoInteractions(generation);
    }

    private static RetrievedCourseChunk chunk(String id, String content) {
        return new RetrievedCourseChunk(content, 0.7, "m1", "PRJ301", null, null, null, null, null, null,
                null, null, null, id, null, null, null, List.of());
    }
}
