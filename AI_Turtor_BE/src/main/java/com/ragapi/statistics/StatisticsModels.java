package com.ragapi.statistics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** JSON results of /api/learning-statistics. All counts respect the optional date range. */
public final class StatisticsModels {

    private StatisticsModels() {
    }

    /** Who is asking. fullAccess = Senior Mentor or Admin. */
    public record Viewer(String userId, String role, boolean fullAccess) {
        public boolean isAdmin() {
            return "ADMIN".equals(role);
        }
    }

    /**
     * Learning totals of a group of students.
     * correctRate = correct / answered in percent (one decimal), null when nothing was answered.
     * studentsByLevel counts each student once, at the level of their latest session.
     */
    public record Totals(
            long studentCount,
            long askedStudentCount,
            long questionCount,
            long answeredStudentCount,
            long answeredCount,
            long correctCount,
            long wrongCount,
            Double correctRate,
            long sessionCount,
            long escalationCount,
            Map<String, Long> studentsByLevel,
            LocalDateTime lastActivityAt) {
    }

    public record Range(LocalDate from, LocalDate to) {
    }

    public record Overview(
            Range range,
            long courseCount,
            long classCount,
            long studentAccountCount,
            long teacherAccountCount,
            long seniorAccountCount,
            Totals totals) {
    }

    public record CourseRow(String courseId, String courseName, long classCount, Totals totals) {
    }

    public record CourseDetail(
            Range range,
            CourseRow course,
            String classId,
            List<String> classIds,
            List<StudentRow> students) {
    }

    /** One student, either inside one course (classId set) or over all courses (courseCount set). */
    public record StudentRow(
            String studentId,
            String studentCode,
            String studentName,
            String email,
            String classId,
            long courseCount,
            long questionCount,
            long answeredCount,
            long correctCount,
            long wrongCount,
            Double correctRate,
            long sessionCount,
            long escalationCount,
            String supportLevel,
            LocalDateTime lastActivityAt) {
    }

    public record StudentCourseRow(
            String courseId,
            String courseName,
            String classId,
            long questionCount,
            long answeredCount,
            long correctCount,
            long wrongCount,
            Double correctRate,
            long sessionCount,
            long escalationCount,
            String supportLevel,
            LocalDateTime lastActivityAt) {
    }

    public record StudentDetail(Range range, StudentRow student, List<StudentCourseRow> courses) {
    }

    /** A teacher, the classes they teach and the learning totals of the students in those classes. */
    public record TeacherRow(
            String teacherId,
            String name,
            String email,
            long classCount,
            List<String> classes,
            Totals totals,
            long escalationAssigned,
            long escalationResolved,
            long escalationOpen) {
    }

    public record SeniorRow(
            String seniorId,
            String name,
            String email,
            long answerReviewsDecided,
            long knowledgeApproved,
            long knowledgeRejected,
            long expertTasksCreated,
            LocalDateTime lastActivityAt) {
    }
}
