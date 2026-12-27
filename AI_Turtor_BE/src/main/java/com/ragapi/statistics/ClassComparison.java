package com.ragapi.statistics;

import com.ragapi.statistics.StatisticsModels.Range;
import com.ragapi.statistics.StatisticsModels.Totals;

import java.util.List;

/** JSON result of /api/learning-statistics/courses/{courseId}/classes: the classes of one course side by side. */
public final class ClassComparison {

    private ClassComparison() {
    }

    public record CourseClasses(Range range, String courseId, String courseName, List<ClassRow> classes) {
    }

    /** An ACTIVE class with students where nobody has ever asked the AI tutor in the course of the class. */
    public record UnusedClass(
            String courseId,
            String courseName,
            String classId,
            String semesterId,
            String teacherName,
            long studentCount) {
    }

    /**
     * One class of the course. classId == null is the row of students in the course without a class
     * (active in the course or practised a quiz there, but not enrolled in a class).
     * progressPairs / improved / declined: students of the class with at least 2 sessions of a known
     * level in the range, and how many moved to a level that needs less (improved) or more (declined) support.
     * quiz*: submitted self-practice quizzes of the class's students in this course, in the range.
     */
    public record ClassRow(
            String classId,
            String semesterId,
            String status,
            String teacherId,
            String teacherName,
            Totals totals,
            long progressPairs,
            long improved,
            long declined,
            long quizStudentCount,
            long quizAttemptCount,
            Double quizAverage,
            long quizLowCount) {
    }
}
