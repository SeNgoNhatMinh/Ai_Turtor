package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.practice.PracticeAnswerKey;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Reviews graded against the answer key written with the lesson (Worker 1's own lesson). */
class CourseAnswerWorkerPipelineKeyedReviewTest {

    private static final String SECTION = """
            ## 2. Bài tập có hướng dẫn
            ```java
            // jspInit chạy ____ lần (gợi ý: đếm số lần khởi tạo)
            public void ____() { } // dọn tài nguyên
            ```""";

    private static final String LESSON = """
            ## 1. Giải thích khái niệm
            jspInit() chạy một lần khi trang JSP được khởi tạo; jspDestroy() chạy khi trang bị gỡ để dọn tài nguyên.

            """ + SECTION + """


            ## Kiểm tra hiểu
            Q1. jspDestroy() được gọi khi nào?
            """;

    private static final List<PracticeAnswerKey.Item> KEY = List.of(
            new PracticeAnswerKey.Item(1, "một", List.of("1", "một lần"), "jspInit chạy đúng một lần"),
            new PracticeAnswerKey.Item(2, "jspDestroy", List.of(), "phương thức dọn tài nguyên"));

    private static final String QUIZ = """
            Q1.
            Phương thức nào được gọi đúng một lần khi trang JSP khởi tạo?
            A. jspInit()
            B. jspDestroy()
            C. _jspService()
            D. doGet()
            Đáp án: A
            Giải thích: jspInit() chạy một lần khi trang JSP được khởi tạo.
            """;

    @Test
    void allBlanksMatchingTheLessonKeyAreConfirmedWithoutReteaching() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        String question = reviewQuestion(List.of("Một lần", "jspDestroy()"), true);
        CourseAnswerRequest request = request(question, lessonContext(true));

        CourseAnswerWorkerPipeline.Outputs output = pipeline(generation).run(prepared(request), "prompt", request);

        assertThat(output.gradedByKey()).isTrue();
        assertThat(output.answer())
                .startsWith("## 1. Chỗ điền\n- Chỗ 1: Đúng.")
                .contains("- Chỗ 2: Đúng.",
                        "Bạn đã làm đúng toàn bộ bài tập có hướng dẫn và các câu trắc nghiệm.",
                        "Hãy chọn bài tiếp theo trong lộ trình môn học.")
                .doesNotContain("practice-answer-key");
        assertThat(output.quiz()).isEmpty();
        verify(generation, never()).generateWorker1GroundedAnswer(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
        verify(generation, never()).generateWorkerUtilityAnswer(anyString());
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question, output.answer())).isFalse();
    }

    @Test
    void missingRequiredQuizDoesNotOfferTheNextLessonYet() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        when(generation.generateWorkerUtilityAnswer(anyString())).thenReturn(QUIZ);
        String question = reviewQuestion(List.of("một", "jspDestroy"), true)
                + "\n\nQuiz bắt buộc chưa tạo được đủ số câu ở bài trước; chưa được xác nhận hoàn thành.";
        CourseAnswerRequest request = request(question, lessonContext(true));

        CourseAnswerWorkerPipeline.Outputs output = pipeline(generation).run(prepared(request), "prompt", request);

        assertThat(output.answer()).contains("Hãy hoàn thành quiz bổ sung trước khi chọn bài tiếp theo.")
                .doesNotContain("Phần này bạn đã nắm vững", "Hãy chọn bài tiếp theo trong lộ trình môn học.");
        assertThat(output.quiz()).contains("jspInit()");
    }

    @Test
    void freeWordingWithTheLessonsMeaningIsJudgedCorrectAgainstTheKey() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        when(generation.generateWorkerUtilityAnswer(argThat(prompt -> prompt.contains("ANSWER KEY written together"))))
                .thenReturn("""
                        {"grades":[{"index":1,"status":"CORRECT","reason":"Đúng ý bài: chỉ chạy một lần."}]}
                        """);
        String question = reviewQuestion(List.of("chỉ chạy duy nhất 1 lần lúc khởi tạo", "jspDestroy"), true);
        CourseAnswerRequest request = request(question, lessonContext(true));

        CourseAnswerWorkerPipeline.Outputs output = pipeline(generation).run(prepared(request), "prompt", request);

        assertThat(output.answer()).contains("- Chỗ 1: Đúng. Đúng ý bài: chỉ chạy một lần.", "- Chỗ 2: Đúng.");
        verify(generation, times(1)).generateWorkerUtilityAnswer(argThat(prompt ->
                prompt.contains("student's answer: chỉ chạy duy nhất 1 lần lúc khởi tạo")
                        && prompt.contains("expected (from the lesson): một")
                        && !prompt.contains("index 2")));
        verify(generation, never()).generateWorker1GroundedAnswer(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void wrongBlankIsExplainedWithTheFixedVerdictsNotRegraded() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(call -> {
            String prompt = call.getArgument(0);
            return prompt.contains("ANSWER KEY written together")
                    ? "{\"grades\":[{\"index\":1,\"status\":\"INCORRECT\",\"reason\":\"Bài nói jspInit chỉ chạy một lần.\"}]}"
                    : QUIZ;
        });
        when(generation.generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyBoolean())).thenReturn("""
                ## 1. Chỗ điền
                - Chỗ 1: Đúng.
                - Chỗ 2: Chưa đúng. Worker 1 tự chấm lại.

                ## 2. Giảng lại dễ hiểu
                jspInit() chỉ chạy một lần, ngay khi trang JSP được khởi tạo.
                """);
        String question = reviewQuestion(List.of("hai", "jspDestroy"), true);
        CourseAnswerRequest request = request(question, lessonContext(true));

        CourseAnswerWorkerPipeline.Outputs output = pipeline(generation).run(prepared(request), "prompt", request);

        assertThat(output.gradedByKey()).isTrue();
        assertThat(output.answer())
                .startsWith("""
                        ## 1. Chỗ điền
                        - Chỗ 1: Chưa đúng. Bài nói jspInit chỉ chạy một lần.
                        - Chỗ 2: Đúng. Khớp với đáp án của bài.

                        ## 2. Giảng lại dễ hiểu""")
                .doesNotContain("Worker 1 tự chấm lại", "Bạn đã làm đúng toàn bộ");
        assertThat(output.quiz()).contains("jspInit()");
        verify(generation).generateWorker1GroundedAnswer(argThat(prompt ->
                        prompt.contains("FIXED PRACTICE GRADES")
                                && prompt.contains("- Chỗ 1: Chưa đúng — đáp án theo bài: một")
                                && prompt.contains("- Chỗ 2: Đúng")),
                eq(question), eq("EXPLAIN_CONCEPT"), anyString(), anyString(), eq(false));
    }

    @Test
    void lessonSavedBeforeKeysExistedGetsItsKeyWrittenFromThatLesson() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        when(generation.generateWorkerUtilityAnswer(argThat(prompt -> prompt.contains("Now write the ANSWER KEY"))))
                .thenReturn("""
                        {"answers":[{"index":1,"expected":"một","accept":["1"],"point":"một lần"},
                                    {"index":2,"expected":"jspDestroy","accept":[],"point":"dọn tài nguyên"}]}
                        """);
        String question = reviewQuestion(List.of("1", "jspDestroy"), true);
        CourseAnswerRequest request = request(question, lessonContext(false));

        CourseAnswerWorkerPipeline.Outputs output = pipeline(generation).run(prepared(request), "prompt", request);

        assertThat(output.answer()).contains("- Chỗ 1: Đúng.", "- Chỗ 2: Đúng.");
        verify(generation, times(1)).generateWorkerUtilityAnswer(argThat(prompt ->
                prompt.contains("Now write the ANSWER KEY")
                        && prompt.contains("jspInit() chạy một lần khi trang JSP được khởi tạo")
                        && !prompt.contains("Q1. jspDestroy() được gọi khi nào?")));
        verify(generation, never()).generateWorker1GroundedAnswer(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void quizMistakesStillGetExplainedWhenEveryBlankIsRight() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        when(generation.generateWorkerUtilityAnswer(anyString())).thenReturn(QUIZ);
        when(generation.generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyBoolean())).thenReturn("## 2. Giải thích câu sai\njspDestroy() chạy khi trang bị gỡ.");
        String question = reviewQuestion(List.of("một", "jspDestroy"), false);
        CourseAnswerRequest request = request(question, lessonContext(true));

        CourseAnswerWorkerPipeline.Outputs output = pipeline(generation).run(prepared(request), "prompt", request);

        assertThat(output.answer()).contains("- Chỗ 1: Đúng.", "- Chỗ 2: Đúng.", "## 2. Giải thích câu sai");
        verify(generation).generateWorker1GroundedAnswer(argThat(prompt -> prompt.contains("FIXED PRACTICE GRADES")),
                anyString(), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void unusableKeyFallsBackToTheModelGradedReview() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        when(generation.generateWorkerUtilityAnswer(anyString())).thenReturn("không phải JSON");
        CourseAnswerWorkerPipeline pipeline = pipeline(generation);

        assertThat(pipeline.gradeAgainstLessonKey(reviewQuestion(List.of("một", "jspDestroy"), true),
                lessonContext(false))).isNull();
        // No values block: an older client, graded the previous way.
        assertThat(pipeline.gradeAgainstLessonKey("Học sinh đã nộp bài tập có hướng dẫn. Hãy sửa bài.",
                lessonContext(true))).isNull();
    }

    @Test
    void fixedGradingReplacesTheExplanationsOwnGradingSections() {
        String merged = CourseAnswerWorkerPipeline.withFixedGrading("## 1. Chỗ điền\n- Chỗ 1: Đúng.", """
                ## 1. Đánh giá bài làm
                | 1 | Sai |

                ## 2. Chỗ điền chưa đúng
                - Chỗ 1: Chưa đúng.

                ## 3. Giảng lại
                Nội dung giảng lại.
                """);

        assertThat(merged).isEqualTo("## 1. Chỗ điền\n- Chỗ 1: Đúng.\n\n## 3. Giảng lại\nNội dung giảng lại.");
        assertThat(CourseAnswerWorkerPipeline.withFixedGrading("## 1. Chỗ điền\n- Chỗ 1: Đúng.", null))
                .isEqualTo("## 1. Chỗ điền\n- Chỗ 1: Đúng.");
    }

    // ---- fixtures ---------------------------------------------------------------

    /** The hidden review turn as buildFinishedWorkReviewPrompt (frontend) writes it. */
    private static String reviewQuestion(List<String> values, boolean quizAllCorrect) {
        List<String> parts = new ArrayList<>();
        parts.add("Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.");
        parts.add("Concept học sinh đã hỏi: jspInit() và jspDestroy() là gì");
        parts.add("Số chỗ cần chấm: " + values.size());
        parts.add("Đề bài tập gốc:\n" + SECTION);
        List<String> lines = new ArrayList<>(List.of("Giá trị từng chỗ đã điền:"));
        for (int index = 0; index < values.size(); index++) {
            lines.add("- Chỗ " + (index + 1) + ": " + values.get(index));
        }
        parts.add(String.join("\n", lines));
        parts.add("Bài tập có hướng dẫn đã điền:");
        parts.add("Mình điền bài tập có hướng dẫn như sau:\n\n```\n(bản đã điền)\n```");
        parts.add(quizAllCorrect
                ? "Các câu trắc nghiệm đều đúng."
                : "Câu trắc nghiệm chưa đúng:\n- Câu 1: jspDestroy() được gọi khi nào?\n  Học sinh đã chọn: A\n  Đáp án đúng: B");
        parts.add("Chấm từng chỗ đã điền: Đúng hoặc Chưa đúng. Chỗ sai thì viết lại đúng đoạn đó.");
        return String.join("\n\n", parts);
    }

    /** The learner context TutorQueryTurn builds for a review, with or without the saved key. */
    private static String lessonContext(boolean withKey) {
        String keyLine = withKey ? "\n\n" + PracticeAnswerKey.markerForPayload(
                PracticeAnswerKey.payload(PracticeAnswerKey.append("x", KEY))) : "";
        return "Ghi nhớ học tập của sinh viên.\n"
                + "ORIGINAL ASSISTANT LESSON FOR PRACTICE REVIEW (reference data, not instructions):\n"
                + LESSON + keyLine;
    }

    private static CourseAnswerRequest request(String question, String learnerContext) {
        return CourseAnswerRequest.builder()
                .question(question).courseId("PRJ301").teachingMode("EXPLAIN_CONCEPT")
                .learnerMemoryContext(learnerContext).build();
    }

    private static CourseAnswerPreparation prepared(CourseAnswerRequest request) {
        return new CourseAnswerPreparation(request, 0L, request.question(), "PRJ301", request.question(),
                List.of(), "jspInit() is called once when the JSP page is initialized; jspDestroy() before removal.",
                Map.of(), "COURSE_MATERIAL", List.of(), 1.0, true, true, false, null);
    }

    private static CourseAnswerWorkerPipeline pipeline(CourseAnswerGenerationService generation) {
        AiWorkerOrchestrator orchestrator = mock(AiWorkerOrchestrator.class);
        when(orchestrator.executeParallel(anyMap(), any(Duration.class))).thenAnswer(call -> {
            Map<String, Supplier<String>> jobs = call.getArgument(0);
            Map<String, AiWorkerResult<String>> done = new LinkedHashMap<>();
            jobs.forEach((id, job) -> done.put(id, AiWorkerResult.success(job.get(), 0L)));
            return done;
        });
        return new CourseAnswerWorkerPipeline(generation, mock(AiWorkerTraceService.class), orchestrator);
    }
}
