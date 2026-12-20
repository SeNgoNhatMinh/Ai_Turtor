package com.ragapi.statistics;

import com.ragapi.statistics.StatisticsModels.Range;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * JSON result of /api/learning-statistics/insights: how the AI tutor is used, how well it
 * answers and whether students need less support over time. Population = active student
 * accounts that are enrolled in a course or were active in the range (same as the overview).
 */
public record LearningInsights(
        Range range,
        Population population,
        List<DailyPoint> daily,
        /** The same counts per ISO week (date = Monday); activeStudents counts each student once a week. */
        List<DailyPoint> weekly,
        AiQuality ai,
        EscalationSummary escalations,
        Ratings ratings,
        Progress progress,
        Engagement engagement,
        List<CourseInsight> courses) {

    /**
     * studentCount = population; activeStudentCount = students who asked the AI tutor at least once;
     * returningStudentCount = active students who asked on two or more different days.
     */
    public record Population(
            long studentCount,
            long enrolledCount,
            long activeStudentCount,
            long returningStudentCount,
            long questionCount,
            long sessionCount) {
    }

    /** One calendar day. activeStudents = students who asked at least one question that day. */
    public record DailyPoint(
            LocalDate date,
            long questions,
            long activeStudents,
            long sessions,
            long aiRequests,
            long aiAnswered,
            long escalations) {
    }

    /**
     * Every finished AI tutor request in the range (with or without a course).
     * answered = SUCCESS, PARTIAL or SKIPPED; responseSeconds over answered requests only.
     */
    public record AiQuality(
            long requestCount,
            long answeredCount,
            Map<String, Long> byStatus,
            Distribution responseSeconds) {
    }

    /** Questions sent to a teacher, by stage: waiting, in chat, resolved, cancelled. */
    public record EscalationSummary(long total, long waiting, long inChat, long resolved, long cancelled) {
    }

    /** Student ratings of AI answers: 1-5 stars, and the yes/no "helpful" and "accurate" answers. */
    public record Ratings(
            long reviewCount,
            Distribution stars,
            Map<Integer, Long> byStars,
            long helpfulYes,
            long helpfulAnswered,
            long accurateYes,
            long accurateAnswered) {
    }

    /**
     * Support level of a student in a course, first session against latest session in the range.
     * Only pairs with at least two sessions of a known level count. Improved = needs less support
     * (HIGH_SUPPORT -> STANDARD -> CHALLENGE). currentLevels = latest session of each student.
     */
    public record Progress(
            long pairCount,
            long improved,
            long same,
            long declined,
            Map<String, Map<String, Long>> transitions,
            Map<String, Long> currentLevels) {
    }

    /** Per active student (asked at least once): questions, sessions and active days. */
    public record Engagement(
            Distribution questionsPerStudent,
            Distribution sessionsPerStudent,
            Distribution activeDaysPerStudent) {
    }

    public record CourseInsight(
            String courseId,
            String courseName,
            long studentCount,
            long activeStudentCount,
            long questionCount,
            long sessionCount,
            long escalationCount,
            long aiRequestCount,
            long aiAnsweredCount,
            long progressPairs,
            long improved,
            long declined) {
    }

    /**
     * Descriptive statistics of a sample. sd is the sample standard deviation (n - 1);
     * quartiles use linear interpolation. All values are null when n = 0 (sd also when n = 1).
     */
    public record Distribution(
            long n,
            Double mean,
            Double sd,
            Double min,
            Double q1,
            Double median,
            Double q3,
            Double p90,
            Double max) {

        static final Distribution EMPTY = new Distribution(0, null, null, null, null, null, null, null, null);

        static Distribution of(List<? extends Number> values) {
            if (values == null || values.isEmpty()) return EMPTY;
            double[] sorted = values.stream().mapToDouble(Number::doubleValue).sorted().toArray();
            int n = sorted.length;
            double mean = 0;
            for (double value : sorted) mean += value;
            mean /= n;
            Double sd = null;
            if (n > 1) {
                double squares = 0;
                for (double value : sorted) squares += (value - mean) * (value - mean);
                sd = round(Math.sqrt(squares / (n - 1)));
            }
            return new Distribution(n, round(mean), sd, round(sorted[0]), round(quantile(sorted, 0.25)),
                    round(quantile(sorted, 0.5)), round(quantile(sorted, 0.75)), round(quantile(sorted, 0.9)),
                    round(sorted[n - 1]));
        }

        /** Linear interpolation between closest ranks (type 7, as in R and Excel QUARTILE.INC). */
        static double quantile(double[] sorted, double p) {
            double position = (sorted.length - 1) * p;
            int lower = (int) Math.floor(position);
            int upper = (int) Math.ceil(position);
            return sorted[lower] + (sorted[upper] - sorted[lower]) * (position - lower);
        }

        private static double round(double value) {
            return Math.round(value * 100.0) / 100.0;
        }
    }
}
