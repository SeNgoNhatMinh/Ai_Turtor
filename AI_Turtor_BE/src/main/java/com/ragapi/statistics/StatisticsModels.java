package com.ragapi.statistics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** JSON results of /api/learning-statistics. All counts respect the optional date range. */
public final class StatisticsModels {

    private StatisticsModels() {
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
            Totals totals,
            AiCompletion ai,
            /** Enrolled or active IDs that are not an active student account (locked, deleted, missing, staff). */
            long unlinkedStudentCount,
            /**
             * The same IDs by reason: LOCKED_STUDENT, TEACHER, SENIOR_MENTOR, ADMIN, DELETED, NO_ACCOUNT.
             * Staff appear here when they tried the AI tutor in a course; they are not students.
             */
            Map<String, Long> unlinkedByReason) {
    }

    /**
     * AI tutor requests of a course (or of every course) and how many the AI answered.
     * completionRate = answered / requests in percent (one decimal), null when there was no request.
     */
    public record AiCompletion(long requestCount, long answeredCount, Double completionRate) {
        public static final AiCompletion NONE = new AiCompletion(0, 0, null);
    }

    public record CourseRow(String courseId, String courseName, long classCount, Totals totals, AiCompletion ai) {
    }

    public record CourseDetail(
            Range range,
            CourseRow course,
            String classId,
            List<String> classIds,
            List<StudentRow> students,
            CourseInfo info) {
    }

    /**
     * Who created and last saved a course, whether it has a syllabus and who approved it.
     * guideStatus is the latest learning guide made from the syllabus (PENDING_REVIEW, APPROVED,
     * REJECTED, FAILED); names are null when the record does not say who it was.
     */
    public record CourseInfo(
            String status,
            Integer credits,
            LocalDateTime createdAt,
            String createdBy,
            String createdByName,
            LocalDateTime updatedAt,
            String updatedByName,
            boolean hasSyllabus,
            String guideStatus,
            LocalDateTime guideCreatedAt,
            String guideReviewedByName,
            LocalDateTime guideReviewedAt,
            long materialCount,
            long approvedMaterialCount,
            String lastApprovedByName,
            LocalDateTime lastApprovedAt) {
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

    /** What a student sees about their own work in one course (profile page). */
    public record CourseProgress(
            String courseId,
            String courseName,
            long questionCount,
            long answeredCount,
            long correctCount,
            Double correctRate) {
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
