package com.ragapi.harness.routing;

import com.ragapi.dto.AiQueryRequest;
import com.ragapi.harness.curriculum.CourseChapterExcerptCache;
import com.ragapi.harness.util.ChapterKeyUtils;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TutorQueryTurnScopeTest {

    @Test
    void namedCourseTopicStartsTeachingInsteadOfListingUnrelatedChapters() {
        assertThat(TutorQueryTurn.namedTopicSubIntent("Tôi muốn học đại số quan hệ"))
                .isEqualTo("LESSON_TEACH");
        assertThat(TutorQueryTurn.namedTopicSubIntent("Teach me linked lists"))
                .isEqualTo("LESSON_TEACH");
        assertThat(TutorQueryTurn.namedTopicSubIntent("Cho tôi lộ trình học đại số quan hệ"))
                .isEqualTo("LEARNING_PATH");
        assertThat(TutorQueryTurn.namedTopicSubIntent("Give me a study plan for linked lists"))
                .isEqualTo("LEARNING_PATH");
    }

    @Test
    void conflictingPriorRoadmapPromptsForTheLessonTitleInsteadOfGuessing() {
        assertThat(TutorQueryTurn.conflictingLessonReply(
                "Bắt đầu Bài 5: Sessions",
                "Bắt đầu bài 5: Configuring RESTful Web Services with Spring MVC"))
                .contains("Sessions", "Spring MVC", "chưa khớp");
        assertThat(TutorQueryTurn.conflictingLessonReply(
                "Bắt đầu Bài 5: Sessions", "Bắt đầu bài 5: Sessions"))
                .isNull();
    }

    @Test
    void clickedLessonWithOnlySourceChapterTitleKeepsItsRetrievalProvenance() {
        TutorQueryService service = mock(TutorQueryService.class, CALLS_REAL_METHODS);
        AiQueryRequest request = new AiQueryRequest();
        request.setInteractionType("GUIDED_LESSON");
        request.setChapterTitle("Chapter 2: Using Web Containers");

        var intent = service.buildSourceBackedIntent(request,
                "Tôi muốn tìm hiểu về Bài 2: Sử dụng Web Container (Web Containers).");

        assertThat(intent).isNotNull();
        assertThat(intent.getChapterTitle()).isEqualTo("Chapter 2: Using Web Containers");
    }

    @Test
    void courseChapterEvidenceOverridesOnlyMatchingGuidedLessonScope() {
        CourseChapterExcerptCache cache = mock(CourseChapterExcerptCache.class);
        String title = "Chapter 2: Using Web Containers";
        String key = ChapterKeyUtils.toChapterKey(title);
        when(cache.find("PRJ301", key)).thenReturn(Optional.of(
                new CourseChapterExcerptCache.ChapterExcerpt(key, title,
                        "A web container manages web application components.", "material-1")));
        AiQueryRequest request = new AiQueryRequest();
        request.setInteractionType("GUIDED_LESSON");
        request.setChapterTitle(title);

        assertThat(TutorQueryTurn.verifiedCourseLesson(cache, "PRJ301", request)).isTrue();
        assertThat(TutorQueryTurn.verifiedCourseLesson(cache, "UNRELATED", request)).isFalse();
        request.setChapterKey("unrelated-chapter");
        assertThat(TutorQueryTurn.verifiedCourseLesson(cache, "PRJ301", request)).isFalse();
    }

    @Test
    void askBackWrittenByTheModelOpensTheAnswerOnce() {
        String line = "Có phải bạn đang muốn hỏi về chủ đề X của môn không?";

        String answer = TutorQueryTurn.withClarification("## 1. Giải thích khái niệm\nNội dung ...", line);

        assertThat(answer).startsWith("> " + line + "\n\n## 1.");
        assertThat(TutorQueryTurn.withClarification(answer, line)).isEqualTo(answer);
    }

    @Test
    void refusalComesFromTheModelAndFallsBackOnlyWhenItIsMissing() {
        assertThat(TutorQueryTurn.refusalMessage("Câu này không thuộc môn PRJ301, bạn thử hỏi về Servlet nhé.", "PRJ301"))
                .isEqualTo("Câu này không thuộc môn PRJ301, bạn thử hỏi về Servlet nhé.");
        assertThat(TutorQueryTurn.refusalMessage(" ", "PRJ301")).contains("ngoài phạm vi môn PRJ301");
    }

    @Test
    void unclearReplyComesFromTheModelAndFallsBackOnlyWhenMissing() {
        assertThat(TutorQueryTurn.replyOrFallback("Bạn muốn hỏi về Servlet hay JSP?", "PRJ301"))
                .isEqualTo("Bạn muốn hỏi về Servlet hay JSP?");
        assertThat(TutorQueryTurn.replyOrFallback(null, "PRJ301")).contains("PRJ301");
    }

    @Test
    void practiceUsesTheSelectedLessonInsteadOfReopeningTheCourseOutline() {
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập luyện tập", null,
                null, "Bài 2: Web Container"))
                .isEqualTo("Cho tôi bài tập luyện tập về Bài 2: Web Container");
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập luyện tập", null,
                "Cache Memory", "Bài 2: Web Container"))
                .isEqualTo("Cho tôi bài tập luyện tập về Cache Memory");
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập luyện tập", null,
                null, null)).isNull();
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập về CPU", null,
                "Cache Memory", null)).isEqualTo("Cho tôi bài tập luyện tập về CPU");
    }

    @Test
    void submittedWorkCannotBeRewrittenAsANewPracticeLesson() {
        String review = "Học sinh đã nộp bài tập có hướng dẫn. Hãy sửa bài.\n"
                + "Đề bài tập gốc: print(____)\nQuiz bắt buộc chưa tạo được ở bài trước.";
        assertThat(TutorQueryTurn.isStandalonePracticeRequest(review, "EXAM_PRACTICE")).isFalse();
        assertThat(TutorQueryTurn.isStandalonePracticeRequest("Cho tôi bài tập về print", "EXAM_PRACTICE"))
                .isTrue();
    }
}
