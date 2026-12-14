package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.grounding.verification.GenerationEvidence;
import com.ragapi.harness.answer.grounding.verification.VerdictStubs;
import com.ragapi.harness.gateway.CourseAnswerModelGateway;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.turn.TurnPlan;
import com.ragapi.harness.turn.TutorAction;
import com.ragapi.harness.util.GroundingPromptRules;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The grounding review end to end with the real check and its strict reader; only the model
 * reply is stubbed. Every unit must be judged and accepted, or it is not delivered.
 */
class GroundingReviewTest {

    /** English course material (the textbook's movie schema). */
    private static final String BOOK = """
            The relation MovieStar(name, address, gender, birthdate) describes movie stars.
            The relation MovieExec(name, address, cert#, netWorth) describes movie executives.
            StarsIn(movieTitle, movieYear, starName) connects movies with the stars that appear in them.
            Movies(title, year, length, genre, studioName, producerC#) has the key (title, year);
            producerC# refers to the cert# of a MovieExec.
            Servlets extend javax.servlet.http.HttpServlet and override doGet or doPost.
            Tomcat listens on 127.0.0.1 port 8080 by default.""";

    /**
     * C1, C2: the two sentences of the first paragraph (C2 is the reported foreign-key invention);
     * C3: the sentence introducing the table; C4, C5: its rows.
     */
    private static final String SCHEMA_LESSON = """
            ## 1. Lược đồ Movies

            Bảng MovieStar lưu tên, địa chỉ, giới tính và ngày sinh của diễn viên. MovieExec có title và year làm khóa ngoại tham chiếu Movies.

            Ví dụ các bảng:

            | Bảng | Cột |
            |---|---|
            | MovieStar | name, address, gender, birthdate |
            | MovieExec | name, address, cert#, netWorth, title, year |""";

    private final CourseAnswerModelGateway model = mock(CourseAnswerModelGateway.class);
    private final GroundingReview review = new GroundingReview(
            new CourseAnswerGenerationService(model), mock(AiWorkerTraceService.class));

    private static CourseAnswerPreparation prepared() {
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("lược đồ movies gồm những bảng nào").courseId("DBI202").teachingMode("EXPLAIN_CONCEPT").build();
        return new CourseAnswerPreparation(request, System.nanoTime(), request.question(), "DBI202",
                request.question(), List.of(), BOOK, Map.of(), "COURSE_MATERIAL", List.of("DBI202"),
                0.9, true, false, false, null);
    }

    private GroundingReview.Lesson reviewSchemaLessonWith(String reply) {
        when(model.generateGroundedUtility(anyString())).thenReturn(reply);
        return review.reviewLesson(SCHEMA_LESSON, prepared(), text -> true);
    }

    @Test
    void removingAFundamentalDefinitionRequiresCheckingTheFinalLesson() {
        String source = "A node contains an element and a next reference. The last next reference is null. "
                + "A list also keeps a head reference.";
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Teach linked lists").courseId("CSD201").teachingMode("LESSON_TEACH").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), "CSD201", request.question(), List.of(), source, Map.of(),
                "COURSE_MATERIAL", List.of("CSD201"), 0.9, true, false, false, null);
        java.util.concurrent.atomic.AtomicInteger checks = new java.util.concurrent.atomic.AtomicInteger();
        when(model.generateGroundedUtility(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            String verdict = VerdictStubs.allSupportedJson(prompt);
            if (checks.getAndIncrement() == 0) {
                assertThat(verdict).contains("\"C2\":");
                return verdict.replaceAll("\"C2\":\"S E[0-9]+\"", "\"C2\":\"U\"");
            }
            return verdict.replace("\"pedagogicallyComplete\":true", "\"pedagogicallyComplete\":false");
        });
        String draft = "A node contains an element.\n\nnext reference explains the link.\n\n"
                + "The head identifies the first node.";
        GroundingReview.Lesson result = review.reviewLesson(draft, prepared, text -> true);
        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.NO_TEACHABLE_BODY);
        assertThat(result.markdown()).doesNotContain("next reference explains the link");
        verify(model, times(2)).generateGroundedUtility(anyString());
    }

    @Test
    void verifierCannotUsePassagesTheWriterDidNotReceive() {
        String first = "The relation MovieStar records a name and address.";
        String unseen = "The relation MovieExec records a certificate and net worth.";
        List<RetrievedCourseChunk> chunks = List.of(
                new RetrievedCourseChunk(first, 1.0, "book", "DBI202", null, null, "COURSE"),
                new RetrievedCourseChunk(unseen, 1.0, "book", "DBI202", null, null, "COURSE"));
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Explain MovieStar").courseId("DBI202").teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), "DBI202", request.question(), chunks, first + "\n" + unseen,
                Map.of(), "COURSE_MATERIAL", List.of("DBI202"), 0.9, true, false, false, null);
        GroundingReview writerBoundReview = new GroundingReview(new CourseAnswerGenerationService(model),
                mock(AiWorkerTraceService.class), List.of(GenerationEvidence.of("writer", "test", "test",
                        "COURSE MATERIAL CONTEXT:\n" + first + "\nSTUDENT QUESTION:\nExplain MovieStar")));
        when(model.generateGroundedUtility(anyString())).thenAnswer(invocation ->
                VerdictStubs.allSupportedJson(invocation.getArgument(0)));
        writerBoundReview.reviewLesson("MovieStar records a name.", prepared, text -> true);
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(model).generateGroundedUtility(prompt.capture());
        assertThat(prompt.getValue()).contains(first).doesNotContain(unseen);
    }

    @Test
    void modelApprovalCannotIntroduceAnExampleValueAbsentFromTheSource() {
        String source = "An airport list contains LAX and MSP. A linked list connects nodes with next references.";
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Explain a linked list").courseId("CSD201").teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), "CSD201", request.question(), List.of(), source, Map.of(),
                "COURSE_MATERIAL", List.of("CSD201"), 0.9, true, false, false, null);
        when(model.generateGroundedUtility(anyString())).thenAnswer(invocation ->
                VerdictStubs.allSupportedJson(invocation.getArgument(0)));
        GroundingReview.Lesson result = review.reviewLesson(
                "A linked list connects nodes with next references.\n\nAdd \"JFK\" after LAX.",
                prepared, text -> true);
        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).doesNotContain("JFK");
    }

    @Test
    void sourceSupportedButDisconnectedLessonIsWithheld() {
        TurnPlan plan = new TurnPlan("turn-1", TutorAction.TEACH_LESSON, "Servlet", "teach",
                null, null, "STANDARD", null, null, null, TurnPlan.AwaitStudent.NONE,
                false, false, false, false, 0, "rules", List.of());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Bắt đầu bài 1: Servlet").courseId("DBI202")
                .teachingMode("LESSON_TEACH").turnPlan(plan).build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), "DBI202", request.question(), List.of(), BOOK, Map.of(),
                "COURSE_MATERIAL", List.of("DBI202"), 0.9, true, false, false, null);
        when(model.generateGroundedUtility(anyString())).thenAnswer(invocation ->
                VerdictStubs.allSupportedJson(invocation.getArgument(0))
                        .replace("\"pedagogicallyComplete\":true", "\"pedagogicallyComplete\":false"));

        GroundingReview.CheckedTurn result = review.reviewLessonWithProbe(
                "A servlet overrides doGet. Tomcat listens on port 8080.", null,
                prepared, text -> true, true);

        assertThat(result.lesson().outcome()).isEqualTo(GroundingReview.Outcome.NO_TEACHABLE_BODY);
        assertThat(result.lesson().cited()).isEmpty();
    }

    @Test
    void observedChildExamplesCannotPassAsAParentDataStructuresLesson() {
        String source = """
                Chapter 3. Fundamental Data Structures.
                3.1 Using Arrays. An array stores an indexed sequence of elements.
                A game-score example maintains high scores in an array.
                3.2 Singly Linked Lists. A linked list connects nodes by references.
                """;
        String shallowLesson = """
                ## Fundamental Data Structures

                A game-score array stores high scores.
                A linked list connects nodes by references.
                Try inserting a score into the array.
                """;
        TurnPlan plan = new TurnPlan("turn-dsa", TutorAction.TEACH_LESSON,
                "Fundamental Data Structures", "teach", null, null, "STANDARD",
                null, null, null, TurnPlan.AwaitStudent.NONE,
                false, false, false, false, 0, "rules", List.of());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Tôi muốn học về Fundamental Data Structures")
                .courseId("CSD201").teachingMode("LESSON_TEACH").turnPlan(plan).build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), "CSD201", request.question(), List.of(), source, Map.of(),
                "COURSE_MATERIAL", List.of("CSD201"), 0.9, true, false, false, null);
        when(model.generateGroundedUtility(anyString())).thenAnswer(invocation ->
                VerdictStubs.allSupportedJson(invocation.getArgument(0))
                        .replace("\"pedagogicallyComplete\":true", "\"pedagogicallyComplete\":false"));

        GroundingReview.CheckedTurn result = review.reviewLessonWithProbe(
                shallowLesson, null, prepared, text -> true, true);

        assertThat(result.lesson().outcome()).isEqualTo(GroundingReview.Outcome.NO_TEACHABLE_BODY);
        assertThat(result.lesson().cited()).isEmpty();
        ArgumentCaptor<String> verifierPrompt = ArgumentCaptor.forClass(String.class);
        verify(model).generateGroundedUtility(verifierPrompt.capture());
        assertThat(verifierPrompt.getValue())
                .contains("game-score", "linked list", "pedagogicallyComplete");
    }

    @Test
    void legacyGuidedLessonAlsoRequiresPedagogicalVerdict() {
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Tôi muốn học về khóa ngoại").courseId("DBI202")
                .teachingMode("LESSON_TEACH").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), "DBI202", request.question(), List.of(), BOOK, Map.of(),
                "COURSE_MATERIAL", List.of("DBI202"), 0.9, true, false, false, null);
        when(model.generateGroundedUtility(anyString())).thenAnswer(invocation ->
                VerdictStubs.allSupportedJson(invocation.getArgument(0))
                        .replace("\"pedagogicallyComplete\":true", "\"pedagogicallyComplete\":false"));

        GroundingReview.Lesson result = review.reviewLesson(
                "MovieStar has a name. MovieExec has a name.", prepared, text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.NO_TEACHABLE_BODY);
        ArgumentCaptor<String> verifierPrompt = ArgumentCaptor.forClass(String.class);
        verify(model).generateGroundedUtility(verifierPrompt.capture());
        assertThat(verifierPrompt.getValue()).contains("pedagogicallyComplete");
    }

    private void assertRejectedAfterOneRetry(String reply) {
        GroundingReview.Lesson result = reviewSchemaLessonWith(reply);
        assertThat(result.outcome()).as(String.valueOf(reply)).isEqualTo(GroundingReview.Outcome.CHECK_FAILED);
        verify(model, times(2)).generateGroundedUtility(anyString());
    }

    @Test
    void aTruncatedVerdictIsRejected() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"units\": {\"C1\": \"S E1\", ");
    }

    /** The old schema's reply, whose empty list once passed everything: "units" is required. */
    @Test
    void aVerdictWithoutItsUnitsIsRejected() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"unsupported\": []}");
    }

    @Test
    void aVerdictWithAWrongFieldTypeIsRejected() {
        assertRejectedAfterOneRetry("{\"covered\": \"yes\", \"units\": {\"C1\": \"S E1\", \"C2\": \"S E1\", "
                + "\"C3\": \"N\", \"C4\": \"S E1\", \"C5\": \"S E1\"}}");
    }

    @Test
    void aVerdictMissingAUnitIsRejected() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U\", "
                + "\"C3\": \"N\", \"C4\": \"S E1\"}}");
    }

    @Test
    void aVerdictJudgingAUnitTwiceIsRejected() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E1\", "
                + "\"C2\": \"U\", \"C3\": \"N\", \"C4\": \"S E1\", \"C5\": \"S E1\"}}");
    }

    @Test
    void aVerdictCitingEvidenceThatWasNotShownIsRejected() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E7\", "
                + "\"C3\": \"N\", \"C4\": \"S E1\", \"C5\": \"S E1\"}}");
    }

    /**
     * The reported fail-open path: a flag the review could not find in the lesson was logged and
     * the lesson delivered. A flag now names a unit id; one that names no unit of the lesson, or
     * a quoted sentence in the old form, leaves the verdict invalid and nothing is delivered.
     */
    @Test
    void anUnsupportedClaimThatCannotBeLocatedIsNotDelivered() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E1\", "
                + "\"C3\": \"N\", \"C4\": \"S E1\", \"C5\": \"S E1\", \"C9\": \"U\"}}");
    }

    @Test
    void anOldStyleQuotedFlagIsNotDelivered() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"unsupported\": [\"MovieExec có title và year làm khoá\"]}");
    }

    /**
     * The MovieStar/MovieExec foreign-key invention: every name in the Vietnamese sentence and in
     * the table row appears in the English material, but the checker's "U" stands; no lexical
     * match overrides it. The supported Vietnamese sentence and row stay.
     */
    @Test
    void anIncorrectSchemaIsRemovedEvenThoughItsNamesAreInTheMaterial() {
        GroundingReview.Lesson result = reviewSchemaLessonWith("{\"covered\": true, \"units\": {\"C1\": \"S E1\", "
                + "\"C2\": \"U\", \"C3\": \"N\", \"C4\": \"S E1\", \"C5\": \"U\"}}");

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.removed()).isEqualTo(2);
        assertThat(result.markdown())
                .contains("Bảng MovieStar lưu tên, địa chỉ, giới tính và ngày sinh của diễn viên.")
                .contains("| MovieStar | name, address, gender, birthdate |")
                .contains("| Bảng | Cột |")
                .doesNotContain("khóa ngoại")
                .doesNotContain("cert#, netWorth, title, year");
    }

    @Test
    void aSentenceIntroducingOnlyRemovedRowsGoesWithThem() {
        GroundingReview.Lesson result = reviewSchemaLessonWith("{\"covered\": true, \"units\": {\"C1\": \"S E1\", "
                + "\"C2\": \"U\", \"C3\": \"N\", \"C4\": \"U\", \"C5\": \"U\"}}");

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo("## 1. Lược đồ Movies\n\n"
                + "Bảng MovieStar lưu tên, địa chỉ, giới tính và ngày sinh của diễn viên.");
    }

    @Test
    void anUnsupportedVietnameseSentenceIsRemovedAndTheSupportedOneKept() {
        String lesson = "Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost. Servlet do Oracle phát hành năm 2001.";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo("Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost.");
    }

    /** The trace view summarises the check from one recorded outcome event: what was decided and what was removed. */
    @Test
    void theOutcomeOfTheLessonCheckIsRecordedForTheTrace() {
        AiWorkerTraceService trace = mock(AiWorkerTraceService.class);
        when(trace.currentTraceId()).thenReturn("trace-1");
        GroundingReview traced = new GroundingReview(new CourseAnswerGenerationService(model), trace);
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U\"}}");

        traced.reviewLesson("Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost. Servlet do Oracle phát hành năm 2001.",
                prepared(), text -> true);

        verify(trace).recordOutput("trace-1", "grounding-outcome", "Kết quả kiểm tra bám tài liệu", "VERIFY_GROUNDING",
                "{\"part\":\"lesson\",\"outcome\":\"DELIVER\",\"units\":2,\"removed\":[\"C2\"]}", null);
    }

    @Test
    void aFailedCheckIsRecordedForTheTraceToo() {
        AiWorkerTraceService trace = mock(AiWorkerTraceService.class);
        when(trace.currentTraceId()).thenReturn("trace-1");
        GroundingReview traced = new GroundingReview(new CourseAnswerGenerationService(model), trace);
        when(model.generateGroundedUtility(anyString())).thenReturn("{\"covered\": true");

        traced.reviewLesson(SCHEMA_LESSON, prepared(), text -> true);

        verify(trace).recordOutput("trace-1", "grounding-outcome", "Kết quả kiểm tra bám tài liệu", "VERIFY_GROUNDING",
                "{\"part\":\"lesson\",\"outcome\":\"CHECK_FAILED\",\"units\":5,\"removed\":[]}", null);
    }

    /** The material uses javax.servlet; a jakarta.servlet example is not the textbook's code. */
    @Test
    void anUnsupportedCodeBlockIsRemovedWhole() {
        String lesson = """
                Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost.

                Ví dụ code:

                ```java
                import jakarta.servlet.http.HttpServlet;
                public class HelloServlet extends HttpServlet { }
                ```""";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"N\", \"C3\": \"U\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo("Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost.");
    }

    /** Coverage is asked in the first check only; a later part's unsupported unit is still removed. */
    @Test
    void aLongLessonHasEveryPartCheckedAndALaterUnsupportedUnitRemoved() {
        String sentence = "Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost để xử lý yêu cầu của trình duyệt.";
        StringBuilder lesson = new StringBuilder("## 1. Servlet\n\n");
        for (int index = 0; index < 50; index++) {
            lesson.append("- ").append(sentence).append('\n');
        }
        lesson.append("- Servlet chạy nhanh nhất khi dùng Quarkus.\n");
        ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
        when(model.generateGroundedUtility(prompts.capture()))
                .thenAnswer(invocation -> reply(invocation.getArgument(0), text -> text.contains("Quarkus") ? "U" : "S E1"));

        GroundingReview.Lesson result = review.reviewLesson(lesson.toString(), prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.removed()).isEqualTo(1);
        assertThat(result.markdown()).doesNotContain("Quarkus").contains(sentence);
        List<String> sent = prompts.getAllValues();
        assertThat(sent).hasSizeGreaterThan(1);
        assertThat(sent.get(0)).contains(GroundingPromptRules.COVERAGE_INSTRUCTION);
        assertThat(sent.subList(1, sent.size())).noneMatch(prompt -> prompt.contains(GroundingPromptRules.COVERAGE_INSTRUCTION));
        assertThat(sent.get(sent.size() - 1)).contains("Quarkus");
    }

    @Test
    void aCheckThatTimesOutTwiceDeliversNothing() {
        when(model.generateGroundedUtility(anyString())).thenThrow(new IllegalStateException("Request timed out after 12s"));

        GroundingReview.Lesson result = review.reviewLesson(SCHEMA_LESSON, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.CHECK_FAILED);
        verify(model, times(2)).generateGroundedUtility(anyString());
    }

    @Test
    void anEmptyReplyIsRejected() {
        assertRejectedAfterOneRetry("");
    }

    /** No provider answered: the gateway returns null. */
    @Test
    void noReplyIsRejected() {
        assertRejectedAfterOneRetry(null);
    }

    /** A reply cut off by the provider's output limit in the middle of the units. */
    @Test
    void aReplyCutOffByTheOutputLimitIsRejected() {
        assertRejectedAfterOneRetry("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U\", \"C3\": \"N\", \"C4\": \"S E");
    }

    @Test
    void aFullySupportedLessonIsDeliveredUnchanged() {
        GroundingReview.Lesson result = reviewSchemaLessonWith("{\"covered\": true, \"units\": {\"C1\": \"S E1\", "
                + "\"C2\": \"S E1\", \"C3\": \"N\", \"C4\": \"S E1\", \"C5\": \"S E1 E1\"}}");

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.removed()).isZero();
        assertThat(result.markdown()).isSameAs(SCHEMA_LESSON);
    }

    @Test
    void materialThatDoesNotTeachTheQuestionIsNotCovered() {
        GroundingReview.Lesson result = reviewSchemaLessonWith("{\"covered\": false, \"units\": {\"C1\": \"U\", "
                + "\"C2\": \"U\", \"C3\": \"N\", \"C4\": \"U\", \"C5\": \"U\"}}");

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.NOT_COVERED);
        verify(model, times(1)).generateGroundedUtility(anyString());
    }

    /** A material-grounded partial refusal: the sentence naming what the material lacks states no fact and stays. */
    @Test
    void aSentenceSayingTheMaterialLacksAPartIsKept() {
        String lesson = "Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost. Tài liệu không đề cập đến Spring Boot.";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"N\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo(lesson);
    }

    /** "No claim" is not accepted for code, a table row or a quiz item: they always state something. */
    @Test
    void aTableRowJudgedAsStatingNothingIsRemoved() {
        GroundingReview.Lesson result = reviewSchemaLessonWith("{\"covered\": true, \"units\": {\"C1\": \"S E1\", "
                + "\"C2\": \"S E1\", \"C3\": \"N\", \"C4\": \"S E1\", \"C5\": \"N\"}}");

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).doesNotContain("netWorth, title");
    }

    @Test
    void nothingTeachableLeftIsNotDelivered() {
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"U\", \"C2\": \"U\", \"C3\": \"N\", \"C4\": \"U\", \"C5\": \"U\"}}");

        GroundingReview.Lesson result = review.reviewLesson(SCHEMA_LESSON, prepared(), text -> text.contains("Bảng"));

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.NO_TEACHABLE_BODY);
        assertThat(result.markdown()).doesNotContain("khóa ngoại").doesNotContain("MovieStar");
    }

    @Test
    void anUnsupportedQuizItemIsDroppedTheRestRenumberedAndTheExerciseKept() {
        String practice = "## Bài tập có hướng dẫn\n\n1. Servlet ghi đè ____ để xử lý yêu cầu GET.";
        String quiz = """
                Q1.
                Servlet kế thừa lớp nào?
                A. HttpServlet
                B. Thread
                Đáp án đúng: A
                Q2.
                Servlet ra đời năm nào?
                A. 1997
                B. 2001
                Đáp án đúng: A""";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"units\": {\"C1\": \"S E1\", \"C2\": \"S E1\", \"C3\": \"U\"}}");

        GroundingReview.Supplement result = review.reviewSupplement(practice, quiz, prepared());

        assertThat(result.practice()).isEqualTo(practice);
        assertThat(result.quiz()).isEqualTo("""
                Q1.
                Servlet kế thừa lớp nào?
                A. HttpServlet
                B. Thread
                Đáp án đúng: A""");
    }

    @Test
    void aRemovedFirstQuizItemLeavesTheNextNumberedOne() {
        String quiz = """
                **Câu 1.** Servlet ra đời năm nào?
                A. 1997
                B. 2001
                Đáp án đúng: A

                **Câu 2.** Servlet kế thừa lớp nào?
                A. HttpServlet
                B. Thread
                Đáp án đúng: A

                **Câu 3.** Tomcat mặc định lắng nghe cổng nào?
                A. 8080
                B. 21
                Đáp án đúng: A""";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"units\": {\"C1\": \"U\", \"C2\": \"S E1\", \"C3\": \"S E1\"}}");

        GroundingReview.Supplement result = review.reviewSupplement(null, quiz, prepared());

        assertThat(result.quiz()).isEqualTo("""
                **Câu 1.** Servlet kế thừa lớp nào?
                A. HttpServlet
                B. Thread
                Đáp án đúng: A

                **Câu 2.** Tomcat mặc định lắng nghe cổng nào?
                A. 8080
                B. 21
                Đáp án đúng: A""");
    }

    @Test
    void aQuizWithNoSupportedItemIsDropped() {
        String quiz = "Q1.\nServlet ra đời năm nào?\nA. 1997\nB. 2001\nĐáp án đúng: A";
        when(model.generateGroundedUtility(anyString())).thenReturn("{\"units\": {\"C1\": \"U\"}}");

        GroundingReview.Supplement result = review.reviewSupplement(null, quiz, prepared());

        assertThat(result.quiz()).isNull();
    }

    @Test
    void aSupplementWithoutAValidVerdictDropsBoth() {
        when(model.generateGroundedUtility(anyString())).thenReturn("{\"units\": {\"C1\": \"S E1\"");

        GroundingReview.Supplement result = review.reviewSupplement(
                "## Bài tập có hướng dẫn\n\n1. Servlet ghi đè ____ để xử lý yêu cầu GET.",
                "Q1.\nServlet kế thừa lớp nào?\nA. HttpServlet\nB. Thread\nĐáp án đúng: A", prepared());

        assertThat(result.practice()).isNull();
        assertThat(result.quiz()).isNull();
    }

    @Test
    void aSupportedSupplementIsKept() {
        String quiz = "Q1.\nServlet kế thừa lớp nào?\nA. HttpServlet\nB. Thread\nĐáp án đúng: A";
        when(model.generateGroundedUtility(anyString())).thenReturn("{\"units\": {\"C1\": \"S E1\"}}");

        GroundingReview.Supplement result = review.reviewSupplement(null, quiz, prepared());

        assertThat(result.quiz()).isEqualTo(quiz);
        assertThat(result.practice()).isNull();
    }

    /** A checker that calls a dated or named fact "no claim" does not get it delivered. */
    @Test
    void aFactualSentenceJudgedAsStatingNothingIsRemoved() {
        String lesson = "Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost. Servlet ra đời năm 1997. "
                + "MovieExec có title và year làm khóa ngoại. Hãy thử viết lại định nghĩa bằng lời của bạn.";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"N\", \"C3\": \"N\", \"C4\": \"N\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo("Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost. "
                + "Hãy thử viết lại định nghĩa bằng lời của bạn.");
    }

    /** A conclusion drawn from a removed sentence goes with it, even when the checker passed it. */
    @Test
    void aConclusionFromARemovedSentenceGoesWithIt() {
        String lesson = "MovieExec có title và year làm khóa ngoại. Vì vậy, có thể nối MovieExec với Movies qua title.\n"
                + "Do đó, truy vấn phim của một nhà sản xuất chỉ cần một phép nối.\n\n"
                + "Bảng MovieStar lưu tên, địa chỉ, giới tính và ngày sinh của diễn viên.";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"U\", \"C2\": \"S E1\", \"C3\": \"S E1\", \"C4\": \"S E1\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo("Bảng MovieStar lưu tên, địa chỉ, giới tính và ngày sinh của diễn viên.");
    }

    /**
     * A JSP lesson was delivered opening with "Nhờ cơ chế này, ..." after the two sentences it
     * points at were removed; its "`<%= ... %>`" bullets were split into two units each.
     */
    @Test
    void aSentencePointingBackAtRemovedSentencesGoesWithThemAndInlineCodeStaysWhole() {
        String lesson = """
                ## 1. Giải thích

                JSP là công nghệ phía máy chủ cho phép nhúng mã Java vào HTML. Khi có yêu cầu, máy chủ biên dịch file `.jsp` thành servlet. Nhờ cơ chế này, nội dung hiển thị thay đổi theo dữ liệu.

                Các thành phần:

                - **Expression** (`<%= ... %>`) để chèn giá trị Java vào HTML.
                - **Declaration** (`<%! ... %>`) để khai báo biến dùng chung.""";
        when(model.generateGroundedUtility(anyString())).thenReturn("{\"covered\": true, \"units\": {\"C1\": \"U\", "
                + "\"C2\": \"U\", \"C3\": \"S E1\", \"C4\": \"N\", \"C5\": \"S E1\", \"C6\": \"S E1\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.removed()).isEqualTo(3);
        assertThat(result.markdown()).isEqualTo("""
                ## 1. Giải thích

                Các thành phần:

                - **Expression** (`<%= ... %>`) để chèn giá trị Java vào HTML.
                - **Declaration** (`<%! ... %>`) để khai báo biến dùng chung.""");
    }

    /**
     * PrivacySanitizer masks every IP address in the check prompt as [IP_ADDRESS], in the material
     * and in the content alike, so the checker cannot tell two addresses apart. A masked value
     * is delivered only when it appears in the material the check read.
     */
    @Test
    void aValueTheCheckerSawOnlyMaskedMustAppearInTheMaterial() {
        var sanitizer = new com.ragapi.service.llm.PrivacySanitizer(true);
        assertThat(sanitizer.sanitize("192.168.1.10")).isEqualTo(sanitizer.sanitize("127.0.0.1"));
        String lesson = "Tomcat lắng nghe tại 127.0.0.1 cổng 8080. Tomcat cũng nhận kết nối tại 192.168.1.10.";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E1\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo("Tomcat lắng nghe tại 127.0.0.1 cổng 8080.");
    }

    @Test
    void aUnitTooLongForOneCheckIsRemovedWithoutBeingSent() {
        String code = "```java\n" + "out.println(\"<p>Servlet</p>\");\n".repeat(120) + "```";
        String lesson = "Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost.\n\nVí dụ:\n\n" + code;
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        when(model.generateGroundedUtility(prompt.capture()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"N\"}}");

        GroundingReview.Lesson result = review.reviewLesson(lesson, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).isEqualTo("Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost.");
        assertThat(prompt.getValue()).doesNotContain("out.println").endsWith("Unit ids: C1, C2");
    }

    @Test
    void contentThatIsOnlyOneOversizedUnitIsNotCheckedOrDelivered() {
        String code = "```java\n" + "out.println(\"<p>Servlet</p>\");\n".repeat(120) + "```";

        GroundingReview.Lesson result = review.reviewLesson(code, prepared(), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.CHECK_FAILED);
        verify(model, times(0)).generateGroundedUtility(anyString());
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

    private static final Pattern UNIT_LINE = Pattern.compile("(?m)^\\[(C\\d+)] (.*)$");

    /** A checker reply that judges each unit of the prompt with {@code judge}. */
    private static String reply(String prompt, Function<String, String> judge) {
        String content = prompt.substring(prompt.indexOf("<tutor_content>"), prompt.indexOf("</tutor_content>"));
        List<String> results = new ArrayList<>();
        Matcher unit = UNIT_LINE.matcher(content);
        while (unit.find()) {
            results.add("\"" + unit.group(1) + "\":\"" + judge.apply(unit.group(2)) + "\"");
        }
        String covered = prompt.contains(GroundingPromptRules.COVERAGE_INSTRUCTION) ? "\"covered\":true," : "";
        return "{" + covered + "\"units\":{" + String.join(",", results) + "}}";
    }

    private static RetrievedCourseChunk chunk(String content) {
        return new RetrievedCourseChunk(content, 0.9, "m1", "PRJ301", null, null, "COURSE", "TEXTBOOK",
                "d1", null, null, null, null, "c1", 0, "PARAGRAPH", "en", List.of());
    }

    /** Two lines too long to share one passage: the check reads them as E1 and E2. */
    private static final String SERVLET_LINE = "Servlets extend javax.servlet.http.HttpServlet and override doGet or doPost. "
            + "servlet ".repeat(90).strip();
    private static final String TOMCAT_LINE = "Tomcat listens on 127.0.0.1 port 8080 by default. "
            + "tomcat ".repeat(40).strip();
    private static final String TWO_PASSAGE_LESSON =
            "Servlet kế thừa javax.servlet.http.HttpServlet và ghi đè doGet. Tomcat lắng nghe cổng 8080.";

    private static CourseAnswerPreparation preparedWith(String context) {
        return preparedWith(context, List.of());
    }

    private static CourseAnswerPreparation preparedWith(String context, List<RetrievedCourseChunk> chunks) {
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("servlet là gì").courseId("PRJ301").teachingMode("EXPLAIN_CONCEPT").build();
        return new CourseAnswerPreparation(request, System.nanoTime(), request.question(), "PRJ301",
                request.question(), chunks, context, Map.of(), "COURSE_MATERIAL", List.of("PRJ301"),
                0.9, true, false, false, null);
    }

    private static RetrievedCourseChunk chunk(String id, String content) {
        return new RetrievedCourseChunk(content, 0.8, "prj301-book", "PRJ301", null, "teacher-1",
                "COURSE_SHARED", "PDF", null, null, null, null, null, id, 1, "TEXT");
    }

    /**
     * The checker can read more than the writer after prompt truncation. A claim supported
     * exclusively by unseen passages must be removed even if the check calls it supported.
     */
    @Test
    void aClaimSupportedOnlyByUnreadPassagesIsNotDelivered() {
        AiWorkerTraceService traces = mock(AiWorkerTraceService.class);
        GenerationEvidence shortened = GenerationEvidence.of("worker-1-answer", "groq-worker1", "openai/gpt-oss-120b",
                GroundingPromptRules.HEADER + "\nrules\n\nCOURSE MATERIAL CONTEXT:\n" + SERVLET_LINE
                        + "\n[...]\n\nSTUDENT QUESTION:\nservlet là gì");
        GroundingReview withWriter = new GroundingReview(new CourseAnswerGenerationService(model), traces,
                List.of(shortened));
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E2\"}}");

        GroundingReview.Lesson result = withWriter.reviewLesson(TWO_PASSAGE_LESSON,
                preparedWith(SERVLET_LINE + "\n" + TOMCAT_LINE), text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.markdown()).contains("HttpServlet").doesNotContain("8080");
        ArgumentCaptor<String> label = ArgumentCaptor.forClass(String.class);
        verify(traces).recordOutput(any(), eq("grounding-check-material"), label.capture(),
                eq("VERIFY_GROUNDING"), anyString(), any());
        assertThat(label.getValue()).contains("mô hình viết bài không đọc E2");
        ArgumentCaptor<String> verdict = ArgumentCaptor.forClass(String.class);
        verify(traces).recordOutput(any(), eq("grounding-check"), anyString(), eq("VERIFY_GROUNDING"),
                verdict.capture(), any());
        assertThat(verdict.getValue())
                .contains("worker-1-answer: groq-worker1 / openai/gpt-oss-120b",
                        "(shortened to fit the token budget)",
                        "evidence passages the writer did not read: E2",
                        "units supported only by passages the writer did not read: C2 (E2)");
    }

    @Test
    void theTraceSaysWhenTheWriterMaterialWasNotRecorded() {
        AiWorkerTraceService traces = mock(AiWorkerTraceService.class);
        GroundingReview withoutWriter = new GroundingReview(new CourseAnswerGenerationService(model), traces);
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E2\"}}");

        withoutWriter.reviewLesson(TWO_PASSAGE_LESSON, preparedWith(SERVLET_LINE + "\n" + TOMCAT_LINE), text -> true);

        ArgumentCaptor<String> verdict = ArgumentCaptor.forClass(String.class);
        verify(traces).recordOutput(any(), eq("grounding-check"), anyString(), eq("VERIFY_GROUNDING"),
                verdict.capture(), any());
        assertThat(verdict.getValue()).contains("--- material the lesson was written from ---\nnot recorded");
    }

    private static final RetrievedCourseChunk SERVLET_CHUNK = chunk("c-servlet",
            "Servlets extend javax.servlet.http.HttpServlet and override doGet or doPost.");
    private static final RetrievedCourseChunk TOMCAT_CHUNK = chunk("c-tomcat",
            "Tomcat listens on 127.0.0.1 port 8080 by default.");

    /** The checker reads one passage per retrieved chunk, so each citation points into one chunk. */
    @Test
    void theCheckReadsOnePassagePerRetrievedChunk() {
        CourseAnswerPreparation prepared = preparedWith(SERVLET_CHUNK.content() + "\n" + TOMCAT_CHUNK.content(),
                List.of(SERVLET_CHUNK, TOMCAT_CHUNK));

        assertThat(GroundingReview.checkerBlocks(prepared, "lesson"))
                .containsExactly(SERVLET_CHUNK.content(), TOMCAT_CHUNK.content());
    }

    @Test
    void aDraftNoteBeforeTheChunksIsItsOwnBlockAndAnOtherContextStaysWhole() {
        String note = "Course-material teaching note (PREVIEW for Teacher exam).";
        CourseAnswerPreparation withNote = preparedWith(note + "\n\n" + SERVLET_CHUNK.content() + "\n"
                + TOMCAT_CHUNK.content(), List.of(SERVLET_CHUNK, TOMCAT_CHUNK));
        CourseAnswerPreparation rebuilt = preparedWith(SERVLET_CHUNK.content() + " (summary)", List.of(SERVLET_CHUNK));

        assertThat(GroundingReview.checkerBlocks(withNote, "lesson"))
                .containsExactly(note, SERVLET_CHUNK.content(), TOMCAT_CHUNK.content());
        assertThat(GroundingReview.checkerBlocks(rebuilt, "lesson"))
                .containsExactly(SERVLET_CHUNK.content() + " (summary)");
    }

    /** A removed unit's citation is not shown: only what the student reads is cited. */
    @Test
    void onlyTheUnitsThatAreDeliveredAreCited() {
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U\"}}");

        GroundingReview.Lesson result = review.reviewLesson(TWO_PASSAGE_LESSON,
                preparedWith(SERVLET_CHUNK.content() + "\n" + TOMCAT_CHUNK.content(), List.of(SERVLET_CHUNK, TOMCAT_CHUNK)),
                text -> true);

        assertThat(result.outcome()).isEqualTo(GroundingReview.Outcome.DELIVER);
        assertThat(result.removed()).isEqualTo(1);
        assertThat(result.cited()).extracting(passage -> passage.text()).containsExactly(SERVLET_CHUNK.content());
        assertThat(result.evidenceFingerprints()).singleElement().asString().matches("[0-9a-f]{12}");
    }

    @Test
    void aSupplementCitesOnlyThePartsThatAreKept() {
        String quiz = """
                Q1.
                Tomcat mặc định lắng nghe ở cổng nào?
                A. 80
                B. 8080
                C. 443
                D. 21
                Đáp án đúng: B
                Giải thích: Tomcat lắng nghe cổng 8080.""";
        String practice = "## Bài tập có hướng dẫn\n\nServlet ghi đè ____ để xử lý GET.";
        when(model.generateGroundedUtility(anyString()))
                .thenReturn("{\"units\": {\"C1\": \"U\", \"C2\": \"S E2\"}}");

        GroundingReview.Supplement result = review.reviewSupplement(practice, quiz,
                preparedWith(SERVLET_CHUNK.content() + "\n" + TOMCAT_CHUNK.content(), List.of(SERVLET_CHUNK, TOMCAT_CHUNK)));

        assertThat(result.practice()).isNull();
        assertThat(result.quiz()).isEqualTo(quiz);
        assertThat(result.cited()).extracting(passage -> passage.text()).containsExactly(TOMCAT_CHUNK.content());
    }
}
