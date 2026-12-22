package com.ragapi.statistics;

import com.ragapi.statistics.StatisticsModels.Range;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** JSON result of /api/learning-statistics/students/{studentId}/timeline: what one student did, course by course. */
public final class StudentTimeline {

    private StudentTimeline() {
    }

    public record Timeline(Range range, String studentId, List<CourseTimeline> courses) {
    }

    /**
     * One course of the student. firstLevel / latestLevel: level of the first and latest session of a known
     * level in the range; trend IMPROVED (needs less support), SAME or DECLINED (needs more support), null with
     * fewer than 2 such sessions. quizAverage over submitted self-practice quizzes.
     */
    public record CourseTimeline(
            String courseId,
            String courseName,
            String firstLevel,
            String latestLevel,
            String trend,
            long sessionCount,
            long questionCount,
            long quizCount,
            Double quizAverage,
            long escalationCount,
            LocalDateTime lastActivityAt,
            List<SessionPoint> sessions,
            List<QuizPoint> quizzes,
            List<QuestionDay> questionDays,
            List<EscalationPoint> escalations) {
    }

    /** A session ("lượt học") and its support level (UNKNOWN when none was set). */
    public record SessionPoint(LocalDateTime at, String supportLevel) {
    }

    /** A submitted self-practice quiz and its score in percent (null when the attempt has no score). */
    public record QuizPoint(LocalDateTime at, Double percent) {
    }

    /** Questions the student sent to the AI tutor on one day. */
    public record QuestionDay(LocalDate date, long count) {
    }

    /** A question sent to a teacher, its status now and the teacher who took it. */
    public record EscalationPoint(LocalDateTime at, String status, String teacherName) {
    }
}
