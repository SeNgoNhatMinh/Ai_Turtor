package com.ragapi.harness.answer.orchestration;

import com.ragapi.dto.RagQueryIntent;
import com.ragapi.dto.cotraining.ChapterPreviewView;
import com.ragapi.harness.answer.context.CourseLessonContextService;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import com.ragapi.harness.aiworker.PromptGuardService;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.CourseContextRetrievalResult;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.retrieval.CourseContextRetrievalService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseAnswerPreparationServiceTest {
    @Mock CourseContextRetrievalService retrievalService;
    @Mock CourseAnswerRequestPolicyService requestPolicyService;
    @Mock CourseLessonContextService lessonContextService;
    @Mock CourseAnswerEvidenceService evidenceService;
    @Mock PromptGuardService promptGuardService;

    @Test
    void missingSelectedChapterDoesNotAnswerFromGeneralCourseRetrieval() {
        RagQueryIntent intent = RagQueryIntent.builder().chapterKey("selected-chapter").build();
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Bắt đầu bài 6: Selected chapter")
                .courseId("PRJ301")
                .ragQueryIntent(intent)
                .build();
        when(lessonContextService.retrieveImprovePlanChunks(intent, "PRJ301", null)).thenReturn(List.of());
        when(retrievalService.retrieve(anyString(), eq("PRJ301"), isNull(), eq(false),
                isNull(), eq(intent), anyList()))
                .thenReturn(new CourseContextRetrievalResult("", "Selected chapter", List.of(), Map.of()));
        CourseAnswerPreparationService service = new CourseAnswerPreparationService(
                retrievalService, requestPolicyService, lessonContextService, evidenceService, promptGuardService);

        CourseAnswerPreparation prepared = service.prepare(request, System.nanoTime(), false);

        assertThat(prepared.hasImmediateAnswer()).isTrue();
        assertThat(prepared.chunks()).isEmpty();
        assertThat(prepared.immediateAnswer().getAnswer()).contains("đúng chương đã chọn");
    }

    @Test
    void largeSelectedLessonReturnsSourceOutlineBeforeGeneration() {
        RagQueryIntent intent = RagQueryIntent.builder().chapterKey("chapter-4").build();
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Bắt đầu bài 4: Cache Memory")
                .courseId("PRJ301")
                .teachingMode("LESSON_TEACH")
                .ragQueryIntent(intent)
                .build();
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("PRJ301").chapterKey("chapter-4").title("Cache Memory")
                .hasMaterialContent(true).excerpt("source excerpt").build();
        when(lessonContextService.retrieveImprovePlanChunks(intent, "PRJ301", null)).thenReturn(List.of());
        when(retrievalService.retrieve(anyString(), eq("PRJ301"), isNull(), eq(false),
                isNull(), eq(intent), anyList()))
                .thenReturn(new CourseContextRetrievalResult("", "Cache Memory", List.of(), Map.of()));
        when(lessonContextService.resolveLessonPreview(anyString(), eq("PRJ301"), eq(intent)))
                .thenReturn(preview);
        when(lessonContextService.hasUsableLessonPreview(preview)).thenReturn(true);
        when(lessonContextService.lessonScopeExceedsBudget(preview)).thenReturn(true);
        when(lessonContextService.pinLessonPreviewChunk(eq(preview), anyList()))
                .thenReturn(List.of(new RetrievedCourseChunk("source excerpt", 0.9, "material-1",
                        "PRJ301", null, null, "COURSE_SHARED", "COURSE_MATERIAL", "material-1",
                        "chapter-4", "Cache Memory", null, null, "chunk-1", 0, "CHUNK")));
        when(lessonContextService.oversizedChapterSections(preview))
                .thenReturn(List.of("Memory hierarchy", "Cache principles"));
        CourseAnswerPreparationService service = new CourseAnswerPreparationService(
                retrievalService, requestPolicyService, lessonContextService, evidenceService, promptGuardService);

        CourseAnswerPreparation prepared = service.prepare(request, System.nanoTime(), false);

        assertThat(prepared.hasImmediateAnswer()).isTrue();
        assertThat(prepared.immediateAnswer().getAnswer())
                .contains("Memory hierarchy", "Cache principles", "Bắt đầu từ Bài 1")
                .doesNotContain("đã học xong");
        assertThat(prepared.immediateAnswer().getAnswerStatus())
                .isEqualTo(com.ragapi.dto.AnswerStatus.ROADMAP);
    }

    @Test
    void oversizedUnstructuredSourceDoesNotPretendToTeachAllOfIt() {
        RagQueryIntent intent = RagQueryIntent.builder().chapterKey("whole-document").build();
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Bắt đầu bài 1: Whole document")
                .courseId("SCI")
                .teachingMode("LESSON_TEACH")
                .ragQueryIntent(intent)
                .build();
        ChapterPreviewView preview = ChapterPreviewView.builder()
                .courseId("SCI").chapterKey("whole-document").title("Whole document")
                .hasMaterialContent(true).excerpt("source excerpt").build();
        when(lessonContextService.retrieveImprovePlanChunks(intent, "SCI", null)).thenReturn(List.of());
        when(retrievalService.retrieve(anyString(), eq("SCI"), isNull(), eq(false),
                isNull(), eq(intent), anyList()))
                .thenReturn(new CourseContextRetrievalResult("", "Whole document", List.of(), Map.of()));
        when(lessonContextService.resolveLessonPreview(anyString(), eq("SCI"), eq(intent)))
                .thenReturn(preview);
        when(lessonContextService.hasUsableLessonPreview(preview)).thenReturn(true);
        when(lessonContextService.pinLessonPreviewChunk(eq(preview), anyList()))
                .thenReturn(List.of(new RetrievedCourseChunk("source excerpt", 0.9, "book",
                        "SCI", null, null, "COURSE_SHARED", "COURSE_MATERIAL", "book",
                        "whole-document", "Whole document", null, null, "chunk-1", 0, "CHUNK")));
        when(lessonContextService.lessonScopeExceedsBudget(preview)).thenReturn(true);
        CourseAnswerPreparationService service = new CourseAnswerPreparationService(
                retrievalService, requestPolicyService, lessonContextService, evidenceService, promptGuardService);

        CourseAnswerPreparation prepared = service.prepare(request, System.nanoTime(), false);

        assertThat(prepared.hasImmediateAnswer()).isTrue();
        assertThat(prepared.immediateAnswer().getAnswer())
                .contains("chưa có mục nhỏ đủ tin cậy", "khái niệm hoặc kỹ năng cụ thể");
    }
}
