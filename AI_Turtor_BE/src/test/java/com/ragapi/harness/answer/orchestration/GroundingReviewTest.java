package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService.GroundingVerdict;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.RetrievedCourseChunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GroundingReviewTest {

    private static final String BOOK = "Servlets inherit from GenericServlet. The container calls init, service and destroy.";

    private final CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
    private final GroundingReview review = new GroundingReview(generation, mock(AiWorkerTraceService.class));

    private static CourseAnswerPreparation prepared() {
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("servlet là gì").courseId("PRJ301").teachingMode("EXPLAIN_CONCEPT").build();
        return new CourseAnswerPreparation(request, System.nanoTime(), request.question(), "PRJ301",
                request.question(), List.of(), BOOK, Map.of(), "COURSE_MATERIAL", List.of("PRJ301"),
                0.9, true, false, false, null);
    }

    @Test
    void contentIsSplitAtBlankLinesWithinTheLimit() {
        String paragraph = "Servlet xử lý yêu cầu HTTP. ".repeat(20).strip();
        String content = String.join("\n\n", paragraph, paragraph, paragraph, paragraph, paragraph);

        List<String> parts = GroundingReview.parts(content, 1_200);

        assertThat(parts).hasSizeGreaterThan(1).allMatch(part -> part.length() <= 1_200);
        assertThat(String.join("\n\n", parts)).isEqualTo(content);
        assertThat(GroundingReview.parts("x".repeat(2_500), 1_000)).hasSize(3).allMatch(part -> part.length() <= 1_000);
    }

    @Test
    void everyPartOfALongLessonIsCheckedAndOneFailedPartFailsTheLesson() {
        String paragraph = "Servlet kế thừa GenericServlet và được container gọi init. ".repeat(25).strip();
        String lesson = "## 1. Servlet\n\n" + paragraph + "\n\n" + paragraph.replace("init", "destroy");
        when(generation.verifyGrounding(anyString(), anyString(), anyString()))
                .thenReturn(new GroundingVerdict(true, List.of(), "{}"));
        when(generation.verifyGrounding(contains("destroy"), anyString(), anyString()))
                .thenReturn(GroundingVerdict.failed("timeout"));

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.CHECK_FAILED);
        verify(generation, times(2)).verifyGrounding(anyString(), anyString(), anyString());
    }

    @Test
    void aFlagThatMatchesNeitherPartDropsBoth() {
        when(generation.verifyGrounding(anyString(), anyString(), anyString()))
                .thenReturn(new GroundingVerdict(true, List.of("Câu này không có trong nội dung đã viết"), "{}"));

        GroundingReview.Supplement result = review.reviewSupplement(
                "## Bài tập có hướng dẫn\n\n1. Servlet được container gọi ____ khi khởi tạo.",
                "Q1.\nContainer gọi phương thức nào trước tiên?\nA. init\nB. destroy\nĐáp án đúng: A", prepared());

        assertThat(result.practice()).isNull();
        assertThat(result.quiz()).isNull();
    }

    @Test
    void aSupportedSupplementIsKept() {
        when(generation.verifyGrounding(anyString(), anyString(), anyString()))
                .thenReturn(new GroundingVerdict(true, List.of(), "{}"));
        String quiz = "Q1.\nContainer gọi phương thức nào trước tiên?\nA. init\nB. destroy\nĐáp án đúng: A";

        GroundingReview.Supplement result = review.reviewSupplement(null, quiz, prepared());

        assertThat(result.quiz()).isEqualTo(quiz);
        assertThat(result.practice()).isNull();
    }

    @Test
    void theCheckerReadsAllTheMaterialWorkerOneReadWhenItFits() {
        String jspx = "JSPX documents use XML syntax. A JSPX page declares jsp:root and the JSP namespace.";
        String servlet = "A servlet is a Java class that handles HTTP requests inside a web container.";
        String context = jspx + "\n\n" + servlet;
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("servlet là gì").courseId("PRJ301").teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), "PRJ301", request.question(),
                List.of(chunk(jspx), chunk(servlet)), context, Map.of(), "COURSE_MATERIAL",
                List.of("PRJ301"), 0.9, true, false, false, null);

        String material = GroundingReview.checkerMaterial(prepared,
                "Servlet là một lớp Java xử lý yêu cầu HTTP bên trong web container.");

        assertThat(material).isEqualTo(context);
    }

    private static RetrievedCourseChunk chunk(String content) {
        return new RetrievedCourseChunk(content, 0.9, "m1", "PRJ301", null, null, "COURSE", "TEXTBOOK",
                "d1", null, null, null, null, "c1", 0, "PARAGRAPH", "en", List.of());
    }
}
