package com.ragapi.harness.scope;

import com.ragapi.harness.entity.OffTopicQuestion;
import com.ragapi.harness.repository.OffTopicQuestionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OffTopicQuestionServiceTest {
    private final OffTopicQuestionRepository repository = mock(OffTopicQuestionRepository.class);
    private final OffTopicQuestionService service = new OffTopicQuestionService(repository);

    @Test
    void recordsARefusedQuestionAsNew() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        OffTopicQuestion saved = service.record(new OffTopicQuestionService.Turn(
                "s1", " OSG202 ", "SE1801", "c1", "m1", "Cá koi ăn gì?",
                "Câu hỏi này không liên quan đến môn OSG202", "no chapter covers fish", "SCOPE_GATE"));

        assertEquals("OSG202", saved.getCourseId());
        assertEquals(OffTopicQuestion.STATUS_NEW, saved.getStatus());
        assertEquals("SCOPE_GATE", saved.getSource());
        assertNotNull(saved.getCreatedAt());
    }

    @Test
    void savingErrorsNeverBreakTheStudentTurn() {
        when(repository.save(any())).thenThrow(new RuntimeException("db down"));

        assertNull(service.record(new OffTopicQuestionService.Turn(
                "s1", "OSG202", null, null, null, "hello?", "reply", null, null)));
    }

    @Test
    void skipsTurnsWithoutCourseOrQuestion() {
        assertNull(service.record(new OffTopicQuestionService.Turn(
                "s1", " ", null, null, null, "q", "r", null, null)));
        assertNull(service.record(new OffTopicQuestionService.Turn(
                "s1", "OSG202", null, null, null, " ", "r", null, null)));
        verifyNoInteractions(repository);
    }

    @Test
    void inCourseDecisionNeedsTheTeacherAnswer() {
        when(repository.findById("q1")).thenReturn(Optional.of(item("q1")));

        assertThrows(IllegalArgumentException.class,
                () -> service.review("q1", "t1", "IN_COURSE", null, " "));
    }

    @Test
    void reviewStoresDecisionAndAnswer() {
        when(repository.findById("q1")).thenReturn(Optional.of(item("q1")));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        OffTopicQuestion reviewed = service.review("q1", "t1", "in_course", "chim cánh cụt = Linux", "Linux là ...");

        assertEquals(OffTopicQuestion.STATUS_IN_COURSE, reviewed.getStatus());
        assertEquals("Linux là ...", reviewed.getTeacherAnswer());
        assertEquals("t1", reviewed.getReviewedBy());
        assertNotNull(reviewed.getReviewedAt());
    }

    @Test
    void confirmingOffTopicDropsAnyAnswer() {
        when(repository.findById("q1")).thenReturn(Optional.of(item("q1")));
        ArgumentCaptor<OffTopicQuestion> saved = ArgumentCaptor.forClass(OffTopicQuestion.class);
        when(repository.save(saved.capture())).thenAnswer(call -> call.getArgument(0));

        service.review("q1", "t1", "CONFIRMED_OFF_TOPIC", null, "ignored text");

        assertNull(saved.getValue().getTeacherAnswer());
    }

    @Test
    void unknownStatusIsRejected() {
        when(repository.findById("q1")).thenReturn(Optional.of(item("q1")));

        assertThrows(IllegalArgumentException.class, () -> service.review("q1", "t1", "DONE", null, null));
        assertThrows(IllegalArgumentException.class, () -> service.list("OSG202", "DONE"));
    }

    @Test
    void exportHasOneRowPerTeacherAnswerAndNeutralisesFormulas() {
        OffTopicQuestion answered = item("q1");
        answered.setStatus(OffTopicQuestion.STATUS_IN_COURSE);
        answered.setQuestion("=HYPERLINK(\"x\")");
        answered.setTeacherAnswer("He said \"hi\"");
        when(repository.findByCourseIdAndStatusOrderByCreatedAtDesc("OSG202", OffTopicQuestion.STATUS_IN_COURSE))
                .thenReturn(List.of(answered));

        String csv = service.exportCsv("OSG202");

        String[] lines = csv.split("\n");
        assertEquals("question,answer,teacher_note,reviewed_at", lines[0]);
        assertTrue(lines[1].startsWith("\"'=HYPERLINK(\"\"x\"\")\",\"He said \"\"hi\"\"\""), lines[1]);
        assertEquals(2, lines.length);
    }

    private static OffTopicQuestion item(String id) {
        return OffTopicQuestion.builder().id(id).courseId("OSG202").question("q")
                .status(OffTopicQuestion.STATUS_NEW).build();
    }
}
