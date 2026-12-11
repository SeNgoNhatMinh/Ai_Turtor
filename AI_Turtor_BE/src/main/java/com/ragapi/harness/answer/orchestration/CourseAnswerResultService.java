package com.ragapi.harness.answer.orchestration;

import com.ragapi.dto.AnswerStatus;
import com.ragapi.dto.CourseRagAnswer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** Applies post-retrieval guards and builds consistent answer outcomes. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseAnswerResultService {

    public Optional<CourseRagAnswer> validateGrounding(CourseAnswerPreparation prepared) {
        if (prepared.chunks().isEmpty()) {
            return Optional.of(blocked(
                    "Hệ thống chưa có tài liệu của môn " + prepared.courseId()
                            + " để AI Tutor trả lời. Câu hỏi sẽ được chuyển cho giáo viên/mentor phụ trách.",
                    0.0,
                    List.of(),
                    "No course material context was found",
                    AnswerStatus.INSUFFICIENT_MATERIAL
            ));
        }

        // Whether the retrieved material covers the question is decided by the grounded tutor
        // model that reads it (it replies with the NOT_IN_MATERIAL marker), not by word overlap.
        return Optional.empty();
    }

    /** The busy message: no usable lesson was written. */
    public CourseRagAnswer softUnavailable(String answer, List<String> sources) {
        return softUnavailable(answer, sources, AnswerStatus.GENERATION_UNAVAILABLE);
    }

    /** The busy message, for the outcome that caused it. */
    public CourseRagAnswer softUnavailable(String answer, List<String> sources, AnswerStatus status) {
        return CourseRagAnswer.builder()
                .answer(answer)
                .confidence(0.0)
                .sources(sources == null ? List.of() : sources)
                .sourceEvidence(List.of())
                .groundingType("NONE")
                .escalationRecommended(false)
                .escalationReason(null)
                .answerStatus(status)
                .build();
    }

    public CourseRagAnswer blocked(String answer, double confidence, List<String> sources, String reason,
                                   AnswerStatus status) {
        return CourseRagAnswer.builder()
                .answer(answer)
                .confidence(confidence)
                .sources(sources == null ? List.of() : sources)
                .sourceEvidence(List.of())
                .groundingType("NONE")
                .escalationRecommended(true)
                .escalationReason(reason)
                .answerStatus(status)
                .build();
    }
}
