package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.RetrievedCourseChunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CourseAnswerResultServiceTest {

    private final CourseAnswerResultService service =
            new CourseAnswerResultService();

    @Test
    void retrievedMaterialGoesToTheTutorModelWhichDecidesCoverage() {
        // Word overlap no longer blocks: the excerpt omits the method, the grounded model decides.
        assertTrue(service.validateGrounding(preparation(
                "getParameterMap() trả về gì?", "doGet reads one query parameter.")).isEmpty());
    }

    @Test
    void noRetrievedMaterialIsHandedToTheTeacher() {
        var blocked = service.validateGrounding(preparation("Servlet là gì?", null));

        assertFalse(blocked.isEmpty());
        assertTrue(Boolean.TRUE.equals(blocked.orElseThrow().getEscalationRecommended()));
    }

    private CourseAnswerPreparation preparation(String question, String context) {
        return new CourseAnswerPreparation(
                CourseAnswerRequest.builder().question(question).courseId("PRJ301").build(),
                0L,
                question,
                "PRJ301",
                question,
                context == null ? List.of() : List.of(new RetrievedCourseChunk(
                        context, 0.9, "material-1", "PRJ301", null, null, null, null, null,
                        null, null, null, null, null, null, null, null, null
                )),
                context,
                Map.of(),
                "TEXTBOOK",
                List.of("material-1"),
                0.9,
                true,
                true,
                false,
                null
        );
    }
}
