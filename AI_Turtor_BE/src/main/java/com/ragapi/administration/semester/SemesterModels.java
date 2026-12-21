package com.ragapi.administration.semester;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class SemesterModels {

    private SemesterModels() {
    }

    public enum Status { UPCOMING, ONGOING, ENDED, NO_DATES }

    /** Create or edit body. The code cannot change after creation (classes point to it). */
    public record SemesterRequest(String code, String name, LocalDate startDate, LocalDate endDate) {
    }

    public record SemesterView(
            String id,
            String code,
            String name,
            LocalDate startDate,
            LocalDate endDate,
            Status status,
            long classCount,
            LocalDateTime createdAt,
            String createdBy,
            String createdByName,
            LocalDateTime updatedAt,
            String updatedBy,
            String updatedByName
    ) {
    }

    public record ClassRef(String courseId, String classId) {
    }

    /** Classes to put in the term and classes to take out of it. */
    public record ClassAssignment(List<ClassRef> add, List<ClassRef> remove) {
    }

    public record SemesterClass(
            String courseId,
            String courseName,
            String classId,
            String teacherId,
            String teacherName,
            String status,
            String semesterId
    ) {
    }
}
