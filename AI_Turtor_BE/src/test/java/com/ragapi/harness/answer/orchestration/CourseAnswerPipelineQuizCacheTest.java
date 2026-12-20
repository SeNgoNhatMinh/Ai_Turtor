package com.ragapi.harness.answer.orchestration;

import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.review.TutorCacheHitAuditService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseAnswerPipelineQuizCacheTest {

    @Test
    void cachedLessonWithOneQuizIsRegenerated() throws Exception {
        CourseAnswerPreparationService preparation = mock(CourseAnswerPreparationService.class);
        CourseAnswerResultService results = mock(CourseAnswerResultService.class);
        CanonicalTutorAnswerCacheService cache = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerGenerationStageService generation = mock(CourseAnswerGenerationStageService.class);
        AiWorkerTraceService traces = mock(AiWorkerTraceService.class);
        CourseAnswerPipelineService pipeline = new CourseAnswerPipelineService(
                preparation, results, cache, mock(TutorCacheHitAuditService.class),
                generation, mock(CourseAnswerEvidenceService.class), traces);
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Teach file I/O").courseId("COURSE-1")
                .classId("CLASS-1").teachingMode("LESSON_TEACH").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request, System.nanoTime(), request.question(), "COURSE-1", request.question(),
                List.of(), "File I/O source passage.", Map.of(),
                "COURSE_MATERIAL", List.of("Course source"), 0.9, true, false, false, null);
        CourseRagAnswer old = CourseRagAnswer.builder().answer("""
                ## Giải thích
                A file stores data.

                ## Kiểm tra hiểu
                Q1.
                Which mode opens a file for writing?
                A. read
                B. write
                C. append
                D. binary
                Đáp án đúng: B
                Giải thích: Write mode opens the file for writing.
                """).build();
        CourseRagAnswer regenerated = CourseRagAnswer.builder().answer("New checked lesson").build();
        when(preparation.prepare(org.mockito.ArgumentMatchers.same(request), anyLong())).thenReturn(prepared);
        when(results.validateGrounding(prepared)).thenReturn(Optional.empty());
        when(cache.lookupExactRagAnswer("COURSE-1", "CLASS-1", request.question(), null))
                .thenReturn(Optional.of(old));
        when(generation.generate(prepared)).thenReturn(regenerated);
        when(traces.newTraceId()).thenReturn("quiz-cache-one-test");

        assertSame(regenerated, pipeline.answer(request));
        verify(generation).generate(prepared);
    }

    @ParameterizedTest
    @ValueSource(strings = {"LESSON_TEACH", "EXAM_PRACTICE"})
    void answerWithoutQuizIsRegeneratedInsteadOfReturnedFromCache(String teachingMode) throws Exception {
        CourseAnswerPreparationService preparation = mock(CourseAnswerPreparationService.class);
        CourseAnswerResultService results = mock(CourseAnswerResultService.class);
        CanonicalTutorAnswerCacheService cache = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerGenerationStageService generation = mock(CourseAnswerGenerationStageService.class);
        AiWorkerTraceService traces = mock(AiWorkerTraceService.class);
        CourseAnswerPipelineService pipeline = new CourseAnswerPipelineService(
                preparation, results, cache, mock(TutorCacheHitAuditService.class),
                generation, mock(CourseAnswerEvidenceService.class), traces);
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Teach the next lesson").courseId("COURSE-1")
                .classId("CLASS-1").teachingMode(teachingMode).build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request, System.nanoTime(), request.question(), "COURSE-1", request.question(),
                List.of(), "Definition and explanation from the course document.", Map.of(),
                "COURSE_MATERIAL", List.of("Course source"), 0.9, true, false, false, null);
        CourseRagAnswer old = CourseRagAnswer.builder()
                .answer("## Giải thích\nDefinition and explanation from the course document.")
                .build();
        CourseRagAnswer regenerated = CourseRagAnswer.builder().answer("New checked lesson").build();
        when(preparation.prepare(org.mockito.ArgumentMatchers.same(request), anyLong())).thenReturn(prepared);
        when(results.validateGrounding(prepared)).thenReturn(Optional.empty());
        when(cache.lookupExactRagAnswer("COURSE-1", "CLASS-1", request.question(), null))
                .thenReturn(Optional.of(old));
        when(generation.generate(prepared)).thenReturn(regenerated);
        when(traces.newTraceId()).thenReturn("quiz-cache-test");

        assertSame(regenerated, pipeline.answer(request));
        verify(generation).generate(prepared);
    }
}
