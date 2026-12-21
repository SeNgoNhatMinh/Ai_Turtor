package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CourseAnswerWorkerPipelineQuizRecoveryTest {
    private static final String LESSON = "Expression Language accesses scoped attributes in JSP pages. "
            + "It displays a value without a Java scriptlet.";
    private static final String CONTEXT = "Copyright and unrelated introduction. ".repeat(65)
            + "\n\nExpression Language accesses scoped attributes in JSP pages.";
    private static final String QUIZ = """
            Q1.
            Expression Language dùng để làm gì trong trang JSP?
            A. Tạo kết nối mạng
            B. Truy cập thuộc tính theo phạm vi
            C. Biên dịch mã Java
            D. Khởi động máy chủ
            Đáp án đúng: B
            Giải thích: EL truy cập scoped attributes trong JSP.
            """;
    private static final String FILE_LESSON = "Chế độ ghi 'w' tạo mới hoặc ghi đè nội dung cũ. "
            + "Phương thức write() không tự thêm ký tự xuống dòng.";
    private static final String FILE_SOURCE = "The mode 'w' opens a file for writing and truncates existing content. "
            + "The write method does not add the newline.";
    private static final String VERIFIED_FILE_QUIZ = """
            Q1.
            write() có tự thêm ký tự xuống dòng không?
            A. Có, luôn luôn
            B. Không, phải tự thêm
            C. Chỉ thêm khi đọc
            D. Chỉ thêm khi đóng
            Đáp án đúng: B
            Giải thích: write() không tự thêm ký tự xuống dòng.
            """;
    private static final String TOP_UP_FILE_QUIZ = """
            Q1.
            Chế độ nào tạo mới hoặc ghi đè nội dung cũ khi mở tệp để ghi?
            A. 'r'
            B. 'w'
            C. 'a'
            D. 'rb'
            Đáp án đúng: B
            Giải thích: Chế độ 'w' ghi đè nội dung cũ.
            """;

    @Test
    void retriesARejectedQuizWithRelevantSourceAndStillRequiresIndependentApproval() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger candidates = new AtomicInteger();
        AtomicInteger checks = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            if (prompt.contains("independent assessment checker")) {
                assertThat(prompt).contains("Expression Language accesses scoped attributes");
                return checks.incrementAndGet() == 1
                        ? "{\"items\":[{\"index\":1,\"valid\":false,\"lessonQuote\":\"\"}]}"
                        : validVerdict();
            }
            assertThat(prompt).contains("Expression Language accesses scoped attributes");
            candidates.incrementAndGet();
            return QUIZ;
        });

        String result = pipeline(generation).recoverQuizForFinalLesson(
                "Tôi muốn tìm hiểu bài 6", LESSON, CONTEXT);

        assertThat(result).contains("Đáp án đúng: B");
        assertThat(candidates.get()).isEqualTo(2);
        assertThat(checks.get()).isEqualTo(3);
    }

    @Test
    void neverPublishesQuizWhenBothBoundedChecksRejectIt() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger checks = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            if (!prompt.contains("independent assessment checker")) return QUIZ;
            checks.incrementAndGet();
            return "{\"items\":[{\"index\":1,\"valid\":false,\"lessonQuote\":\"\"}]}";
        });

        assertThat(pipeline(generation).recoverQuizForFinalLesson("bài 6", LESSON, CONTEXT)).isBlank();
        assertThat(checks.get()).isEqualTo(2);
    }

    @Test
    void counterexampleCheckCanRejectAnInitiallyApprovedQuiz() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger checks = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            if (!prompt.contains("independent assessment checker")) return QUIZ;
            if (checks.incrementAndGet() % 2 == 0) {
                return "{\"items\":[{\"index\":1,\"valid\":false,\"lessonQuote\":\"\","
                        + "\"optionTruth\":{\"A\":true,\"B\":true,\"C\":false,\"D\":false}}]}";
            }
            return validVerdict();
        });

        assertThat(pipeline(generation).recoverQuizForFinalLesson("bài 6", LESSON, CONTEXT)).isBlank();
        assertThat(checks.get()).isEqualTo(4);
    }

    @Test
    void addsSecondVerifiedQuestionFromDifferentTaughtFactAndSource() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger checks = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            if (prompt.contains("independent assessment checker")) {
                checks.incrementAndGet();
                assertThat(prompt).contains(FILE_LESSON, "truncates existing content");
                return fileModeVerdict();
            }
            assertThat(prompt).contains("STUDENT LESSON:", "COURSE MATERIAL CONTEXT:",
                    "write() có tự thêm ký tự xuống dòng không?");
            return TOP_UP_FILE_QUIZ;
        });

        String result = pipeline(generation).completeVerifiedLessonQuiz(
                "Học về tệp tin", FILE_LESSON, FILE_SOURCE, VERIFIED_FILE_QUIZ);

        assertThat(result).contains("Q1.\nwrite()", "Q2.\nChế độ nào")
                .doesNotContain("Q3.");
        assertThat(checks.get()).isEqualTo(2);
    }

    @Test
    void keepsVerifiedFirstQuestionButDoesNotCountRepeatedQuestionAsSecond() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger attempts = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            attempts.incrementAndGet();
            return VERIFIED_FILE_QUIZ;
        });

        assertThat(pipeline(generation).completeVerifiedLessonQuiz(
                "Học về tệp tin", FILE_LESSON, FILE_SOURCE, VERIFIED_FILE_QUIZ))
                .contains("Q1.\nwrite()")
                .doesNotContain("Q2.");
        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    void doesNotPublishSecondQuestionWithoutIndependentEvidenceApproval() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger checks = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            if (!prompt.contains("independent assessment checker")) return TOP_UP_FILE_QUIZ;
            checks.incrementAndGet();
            return "{\"items\":[{\"index\":1,\"valid\":false,\"lessonQuote\":\"\","
                    + "\"sourceQuote\":\"\"}]}";
        });

        assertThat(pipeline(generation).completeVerifiedLessonQuiz(
                "Học về tệp tin", FILE_LESSON, FILE_SOURCE, VERIFIED_FILE_QUIZ))
                .contains("Q1.\nwrite()")
                .doesNotContain("Q2.");
        assertThat(checks.get()).isEqualTo(3);
    }

    @Test
    void topsUpTwoVerifiedItemsToThreeOnlyAfterBothIndependentChecks() {
        String lesson = "Tomcat runs servlets. Jetty is a web container. "
                + "WebLogic is a full application server. A WAR is deployed in webapps.";
        String source = "Tomcat runs servlets. Jetty is a web container. "
                + "WebLogic is a full application server. A WAR is deployed in webapps.";
        String firstTwo = """
                Q1. Which server runs servlets?
                A. Tomcat
                B. SQL
                C. Python
                D. Redis
                Đáp án đúng: A
                Giải thích: Tomcat runs servlets.

                Q2. Which is a full application server?
                A. Jetty
                B. WebLogic
                C. Redis
                D. SQL
                Đáp án đúng: B
                Giải thích: WebLogic is a full application server.
                """;
        String third = """
                Q1. Where is a WAR deployed?
                A. conf
                B. bin
                C. webapps
                D. logs
                Đáp án đúng: C
                Giải thích: A WAR is deployed in webapps.
                """;
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger checks = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            if (!prompt.contains("independent assessment checker")) return third;
            checks.incrementAndGet();
            assertThat(prompt).contains("A WAR is deployed in webapps")
                    .contains("sourceQuote")
                    .hasSizeLessThan(10_000);
            return "{\"items\":[{\"index\":1,\"valid\":true,"
                    + "\"lessonQuote\":\"A WAR is deployed in webapps\","
                    + "\"sourceQuote\":\"A WAR is deployed in webapps\","
                    + "\"optionTruth\":{\"A\":false,\"B\":false,\"C\":true,\"D\":false}}]}";
        });

        String result = pipeline(generation).completeVerifiedLessonQuiz(
                "Learn web containers", lesson, source, firstTwo);

        assertThat(CourseAnswerWorkerPipeline.quizItemCount(result)).isEqualTo(3);
        assertThat(result).contains("Where is a WAR deployed?");
        assertThat(checks.get()).isEqualTo(2);
    }

    @Test
    void rechecksItemsOmittedByPartialChallengeInsteadOfDroppingThem() {
        String facts = "Tomcat runs servlets. Jetty is a web container. A WAR is deployed in webapps.";
        String threeQuestions = """
                Q1.
                Which runtime runs servlets?
                A. Tomcat
                B. SQL
                C. Python
                D. Redis
                Đáp án đúng: A
                Giải thích: Tomcat runs servlets.

                Q2.
                Which tool is a web container?
                A. Redis
                B. Jetty
                C. SQL
                D. Python
                Đáp án đúng: B
                Giải thích: Jetty is a web container.

                Q3.
                Where is a WAR deployed?
                A. conf
                B. bin
                C. webapps
                D. logs
                Đáp án đúng: C
                Giải thích: A WAR is deployed in webapps.
                """;
        String first = verdict(1, "Tomcat runs servlets", "A");
        String second = verdict(2, "Jetty is a web container", "B");
        String third = verdict(3, "A WAR is deployed in webapps", "C");
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AtomicInteger checks = new AtomicInteger();
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            int call = checks.incrementAndGet();
            if (!prompt.contains("trying to DISPROVE")) {
                return "{\"items\":[" + first + "," + second + "," + third + "]}";
            }
            if (call == 2) return "{\"items\":[" + first + "]}";
            if (prompt.contains("Which tool is a web container?")) {
                return "{\"items\":[" + verdict(1, "Jetty is a web container", "B") + "]}";
            }
            return "{\"items\":[" + verdict(1, "A WAR is deployed in webapps", "C") + "]}";
        });

        String result = pipeline(generation).verifyQuizItems(threeQuestions, facts, facts);

        assertThat(CourseAnswerWorkerPipeline.quizItemCount(result)).isEqualTo(3);
        assertThat(result).contains("Which runtime runs servlets?", "Which tool is a web container?",
                "Where is a WAR deployed?");
        assertThat(checks.get()).isEqualTo(4);
    }

    private static String verdict(int index, String quote, String correct) {
        return "{\"index\":" + index + ",\"valid\":true,\"lessonQuote\":\"" + quote
                + "\",\"sourceQuote\":\"" + quote + "\",\"optionTruth\":{"
                + "\"A\":" + "A".equals(correct) + ",\"B\":" + "B".equals(correct)
                + ",\"C\":" + "C".equals(correct) + ",\"D\":" + "D".equals(correct) + "}}";
    }

    private static String fileModeVerdict() {
        return "{\"items\":[{\"index\":1,\"valid\":true,"
                + "\"lessonQuote\":\"Chế độ ghi 'w' tạo mới hoặc ghi đè nội dung cũ\","
                + "\"sourceQuote\":\"The mode 'w' opens a file for writing and truncates existing content\","
                + "\"optionTruth\":{\"A\":false,\"B\":true,\"C\":false,\"D\":false}}]}";
    }

    private static String validVerdict() {
        return "{\"items\":[{\"index\":1,\"valid\":true,"
                + "\"lessonQuote\":\"Expression Language accesses scoped attributes\","
                + "\"sourceQuote\":\"Expression Language accesses scoped attributes in JSP pages\","
                + "\"optionTruth\":{\"A\":false,\"B\":true,\"C\":false,\"D\":false}}]}";
    }

    private static CourseAnswerWorkerPipeline pipeline(CourseAnswerGenerationService generation) {
        return new CourseAnswerWorkerPipeline(generation, mock(AiWorkerTraceService.class),
                mock(AiWorkerOrchestrator.class));
    }
}
