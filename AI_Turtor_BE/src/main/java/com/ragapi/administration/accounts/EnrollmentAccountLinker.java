package com.ragapi.administration.accounts;

import com.ragapi.entity.CourseEnrollment;
import com.ragapi.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Links class enrollments made before the student had an account. The class import stores the
 * student code or email it was given as studentId when no account exists yet; announcements and
 * learning statistics match enrollments by account id only, so such a row is invisible to them
 * until it carries the account id. The roster API is read only, so the link is written here,
 * when the account is created.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EnrollmentAccountLinker {

    private final MongoTemplate mongoTemplate;

    /**
     * For each new STUDENT account, rewrites the enrollments whose studentId is the account's
     * student code or email to the account id. A row is left alone when the student already has
     * an enrollment with the account id in the same class (the unique index forbids a second one).
     *
     * @return how many enrollments were linked
     */
    public int linkNewAccounts(Collection<User> accounts) {
        Map<String, User> byKey = new HashMap<>();
        if (accounts != null) {
            for (User account : accounts) {
                if (!isLinkable(account)) continue;
                for (String key : keys(account)) {
                    byKey.putIfAbsent(key, account);
                }
            }
        }
        if (byKey.isEmpty()) return 0;

        List<CourseEnrollment> rows = mongoTemplate.find(
                Query.query(Criteria.where("studentId").in(byKey.keySet())), CourseEnrollment.class);
        int linked = 0;
        LocalDateTime now = LocalDateTime.now();
        for (CourseEnrollment row : rows) {
            User account = row.getStudentId() == null ? null : byKey.get(row.getStudentId());
            if (account == null || account.getId().equals(row.getStudentId())) continue;
            boolean alreadyEnrolled = mongoTemplate.exists(Query.query(Criteria.where("studentId").is(account.getId())
                    .and("courseId").is(row.getCourseId())
                    .and("classId").is(row.getClassId())), CourseEnrollment.class);
            if (alreadyEnrolled) continue;
            Update update = new Update().set("studentId", account.getId()).set("updatedAt", now);
            if (hasText(account.getStudentCode())) update.set("studentCode", account.getStudentCode().trim());
            if (hasText(account.getEmail())) update.set("studentEmail", account.getEmail().trim());
            mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(row.getId())), update, CourseEnrollment.class);
            linked++;
        }
        if (linked > 0) {
            log.info("Linked {} class enrollments to newly created student accounts", linked);
        }
        return linked;
    }

    private static boolean isLinkable(User account) {
        return account != null && hasText(account.getId()) && account.getDeletedAt() == null
                && "STUDENT".equalsIgnoreCase(account.getRole());
    }

    /** The code and email as typed, upper and lower case: the import keeps the value it was given. */
    private static Set<String> keys(User account) {
        Set<String> keys = new LinkedHashSet<>();
        for (String value : new String[]{account.getStudentCode(), account.getEmail()}) {
            if (!hasText(value)) continue;
            String trimmed = value.trim();
            keys.add(trimmed);
            keys.add(trimmed.toUpperCase(Locale.ROOT));
            keys.add(trimmed.toLowerCase(Locale.ROOT));
        }
        return keys;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
