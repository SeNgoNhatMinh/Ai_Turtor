package com.ragapi.statistics;

import com.ragapi.entity.Course;
import com.ragapi.entity.User;
import com.ragapi.harness.HarnessCollections;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.StatisticsModels.CourseInfo;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

/**
 * Who created, changed and approved a course, read-only. The syllabus is the course description;
 * its approval is the latest learning guide (harness_curricula) and the approved course materials.
 */
@Component
@RequiredArgsConstructor
public class CourseInfoReader {

    private static final String MATERIALS = "course_materials";

    private final MongoTemplate mongoTemplate;
    private final UserRepository userRepository;

    public CourseInfo read(Course course) {
        String courseId = course.getCourseId();

        Query guideQuery = Query.query(Criteria.where("courseId").is(courseId))
                .with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(1);
        guideQuery.fields().include("status", "reviewedBy", "reviewedAt", "createdAt");
        Document guide = mongoTemplate.findOne(guideQuery, Document.class, HarnessCollections.CURRICULA);

        Criteria ofCourse = Criteria.where("courseId").is(courseId);
        long materials = mongoTemplate.count(Query.query(ofCourse), MATERIALS);
        Criteria approved = new Criteria().andOperator(
                Criteria.where("courseId").is(courseId), Criteria.where("approvedAt").ne(null));
        long approvedMaterials = mongoTemplate.count(Query.query(approved), MATERIALS);
        Query lastApprovalQuery = Query.query(approved)
                .with(Sort.by(Sort.Direction.DESC, "approvedAt")).limit(1);
        lastApprovalQuery.fields().include("approvedBy", "approvedByName", "approvedAt");
        Document lastApproval = mongoTemplate.findOne(lastApprovalQuery, Document.class, MATERIALS);

        String reviewer = guide == null ? null : guide.getString("reviewedBy");
        String approver = lastApproval == null ? null : lastApproval.getString("approvedByName");
        if (isBlank(approver) && lastApproval != null) {
            approver = nameOf(lastApproval.getString("approvedBy"));
        }
        return new CourseInfo(
                course.getStatus(),
                course.getCredits(),
                course.getCreatedAt(),
                course.getCreatedBy(),
                firstNonBlank(course.getCreatedByName(), nameOf(course.getCreatedBy())),
                course.getUpdatedAt(),
                firstNonBlank(course.getUpdatedByName(), nameOf(course.getUpdatedBy())),
                !isBlank(course.getDescription()),
                guide == null ? null : guide.getString("status"),
                guide == null ? null : time(guide.get("createdAt")),
                nameOf(reviewer),
                guide == null ? null : time(guide.get("reviewedAt")),
                materials,
                approvedMaterials,
                approver,
                lastApproval == null ? null : time(lastApproval.get("approvedAt")));
    }

    /** Full name of a user id; an unknown id or a free-text name is shown as it is. */
    private String nameOf(String userIdOrName) {
        if (isBlank(userIdOrName)) {
            return null;
        }
        String value = userIdOrName.trim();
        return userRepository.findById(value)
                .map(User::getFullName)
                .filter(name -> !isBlank(name))
                .orElse(value);
    }

    private static LocalDateTime time(Object value) {
        if (value instanceof Date date) {
            return LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
        }
        return value instanceof LocalDateTime local ? local : null;
    }

    private static String firstNonBlank(String first, String second) {
        return isBlank(first) ? second : first;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
