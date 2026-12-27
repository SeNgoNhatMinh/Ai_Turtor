package com.ragapi.statistics;

import com.ragapi.statistics.LearningInsights.Distribution;
import com.ragapi.statistics.StatisticsModels.Range;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** JSON results of the "Quiz luyện tập" and "Sinh viên cần chú ý" statistics (Admin, read-only). */
public final class PracticeStatistics {

    private PracticeStatistics() {
    }

    /**
     * Self-practice quizzes of active student accounts in the range.
     * attemptCount = submitted quizzes (by submittedAt); unfinishedCount = quizzes created in the range and
     * never submitted; studentCount = students with at least one submitted quiz; scopeStudentCount =
     * active students enrolled in any course or with a submitted quiz (the base of the "students who
     * practised" rate, so it never passes 100%).
     * scores = percentage of each submitted quiz; scoreBands = submitted quizzes per band (LOW &lt; 50,
     * MEDIUM 50-79, HIGH &gt;= 80).
     */
    public record QuizStatistics(
            Range range,
            long attemptCount,
            long unfinishedCount,
            long studentCount,
            long scopeStudentCount,
            Distribution scores,
            Map<String, Long> scoreBands,
            List<QuizWeek> weekly,
            List<QuizCourse> courses) {
    }

    /** One ISO week (date = Monday): submitted quizzes and their average percentage (null when none). */
    public record QuizWeek(LocalDate date, long attemptCount, Double averagePercent) {
    }

    /** One course: students who submitted, submitted and unfinished quizzes, average and low scores. */
    public record QuizCourse(
            String courseId,
            String courseName,
            long studentCount,
            long attemptCount,
            long unfinishedCount,
            Double averagePercent,
            long lowCount) {
    }

    /**
     * Students who need a look, with every reason. The thresholds are sent back so the page can explain them.
     * counts = students per reason type.
     */
    public record AttentionList(
            Range range,
            int inactiveDays,
            double lowQuizPercent,
            int minQuizCount,
            Map<String, Long> counts,
            List<AttentionStudent> students) {
    }

    /** classes: "course/class" of each enrollment, or only the course when it has no class. */
    public record AttentionStudent(
            String studentId,
            String studentCode,
            String studentName,
            String email,
            List<String> classes,
            LocalDateTime lastActivityAt,
            List<Reason> reasons) {
    }

    /**
     * One reason. type = HIGH_SUPPORT (latest session in the course is at "Hỗ trợ cao"), DECLINED (support
     * level went up between the first and latest session in the course), LOW_QUIZ (average quiz score below
     * the threshold over at least minQuizCount quizzes), INACTIVE (no learning activity for inactiveDays days),
     * NEVER_USED (enrolled, but no learning activity at all; always the only reason of that student).
     * Fields not used by a type are null.
     */
    public record Reason(
            String type,
            String courseId,
            String fromLevel,
            String toLevel,
            Double quizAverage,
            Long quizCount,
            Long inactiveDays) {
    }
}
