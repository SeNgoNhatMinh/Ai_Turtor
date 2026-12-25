package com.ragapi.service.course;

import com.ragapi.entity.CourseEnrollment;
import com.ragapi.harness.entity.PedagogicalDirective;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.harness.entity.TutorSessionSummary;
import com.ragapi.entity.User;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ClassRosterService {

    private static final Set<String> STAFF_ROLES = Set.of("ADMIN", "TEACHER", "SENIOR_MENTOR", "MENTOR");
    private static final Pattern ACCOUNT_ID = Pattern.compile(
            "^[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[1-5][a-fA-F0-9]{3}-[89abAB][a-fA-F0-9]{3}-[a-fA-F0-9]{12}$"
    );

    private final UserRepository userRepository;
    private final CourseEnrollmentRepository courseEnrollmentRepository;

    /**
     * The class roster with each enrollment's account identity applied. All
     * accounts are loaded in three bulk queries up front, so a 40-student class
     * costs a handful of database round trips instead of several per student.
     * Read only: see {@link #readableRoster}.
     */
    public List<CourseEnrollment> listClassStudents(String courseId, String classId) {
        return readableRoster(courseEnrollmentRepository.findByCourseIdAndClassId(courseId, classId));
    }

    /**
     * Enrollments as a roster should show them, without writing anything. Rows whose
     * account was deleted, and rows of staff accounts, are left out of the result but
     * stay in the database; names, emails and codes come from the account in memory.
     * The stored studentId is kept, so IDs in the result always match the database
     * and later lookups by (studentId, courseId, classId) find the same row.
     */
    public List<CourseEnrollment> readableRoster(List<CourseEnrollment> enrollments) {
        if (enrollments == null || enrollments.isEmpty()) {
            return List.of();
        }
        UserLookup users = UserLookup.load(userRepository, enrollments);
        List<CourseEnrollment> roster = new ArrayList<>();
        for (CourseEnrollment enrollment : enrollments) {
            if (enrollment == null) {
                continue;
            }
            Optional<User> account = users.resolve(enrollment);
            if (isHiddenFromRoster(enrollment, account)) {
                continue;
            }
            String storedStudentId = enrollment.getStudentId();
            applyAccountIdentity(enrollment, account, false);
            enrollment.setStudentId(storedStudentId);
            roster.add(enrollment);
        }
        return roster;
    }

    /**
     * The enrollment of one student in one class: by its stored studentId first, then
     * by the account that a legacy row (keyed by email or student code) belongs to.
     */
    public Optional<CourseEnrollment> findClassEnrollment(String studentId, String courseId, String classId) {
        Optional<CourseEnrollment> exact = courseEnrollmentRepository
                .findByStudentIdAndCourseIdAndClassId(studentId, courseId, classId);
        if (exact.isPresent() || isBlank(studentId)) {
            return exact;
        }
        List<CourseEnrollment> rows = courseEnrollmentRepository.findByCourseIdAndClassId(courseId, classId);
        UserLookup users = UserLookup.load(userRepository, rows);
        return rows.stream()
                .filter(row -> users.resolve(row).map(User::getId).filter(studentId::equals).isPresent())
                .findFirst();
    }

    private static boolean isHiddenFromRoster(CourseEnrollment enrollment, Optional<User> account) {
        if (account.isEmpty()) {
            return looksLikeAccountId(enrollment.getStudentId());
        }
        return isStaffRole(account.get().getRole());
    }

    /** Accounts for a set of enrollments, matched in memory with the same precedence as {@link #resolveUser}. */
    private record UserLookup(Map<String, User> byId, Map<String, User> byEmail, Map<String, User> byStudentCode) {

        static UserLookup load(UserRepository repository, List<CourseEnrollment> enrollments) {
            Set<String> ids = new java.util.HashSet<>();
            Set<String> emails = new java.util.HashSet<>();
            Set<String> codes = new java.util.HashSet<>();
            for (CourseEnrollment enrollment : enrollments) {
                addTrimmed(ids, enrollment.getStudentId());
                addTrimmed(emails, enrollment.getStudentId());
                addTrimmed(codes, enrollment.getStudentId());
                addTrimmed(emails, enrollment.getStudentEmail());
                addTrimmed(codes, enrollment.getStudentCode());
            }
            Map<String, User> byId = new java.util.HashMap<>();
            Map<String, User> byEmail = new java.util.HashMap<>();
            Map<String, User> byStudentCode = new java.util.HashMap<>();
            if (!ids.isEmpty()) {
                repository.findAllById(ids).forEach(user -> byId.put(user.getId(), user));
            }
            if (!emails.isEmpty()) {
                repository.findByEmailIn(emails).forEach(user -> {
                    if (hasText(user.getEmail())) byEmail.putIfAbsent(user.getEmail().trim(), user);
                });
            }
            if (!codes.isEmpty()) {
                repository.findByStudentCodeIn(codes).forEach(user -> {
                    if (hasText(user.getStudentCode())) byStudentCode.putIfAbsent(user.getStudentCode().trim(), user);
                });
            }
            return new UserLookup(byId, byEmail, byStudentCode);
        }

        Optional<User> resolve(CourseEnrollment enrollment) {
            String studentId = trimToNull(enrollment.getStudentId());
            String email = trimToNull(enrollment.getStudentEmail());
            String code = trimToNull(enrollment.getStudentCode());
            for (User candidate : new User[]{
                    studentId == null ? null : byId.get(studentId),
                    studentId == null ? null : byEmail.get(studentId),
                    studentId == null ? null : byStudentCode.get(studentId),
                    email == null ? null : byEmail.get(email),
                    code == null ? null : byStudentCode.get(code)}) {
                if (candidate != null) {
                    return Optional.of(candidate);
                }
            }
            return Optional.empty();
        }

        private static void addTrimmed(Set<String> target, String value) {
            if (hasText(value)) {
                target.add(value.trim());
            }
        }
    }

    public Map<String, CourseEnrollment> indexClassStudents(String courseId, String classId) {
        Map<String, CourseEnrollment> index = new LinkedHashMap<>();
        if (isBlank(courseId) || isBlank(classId)) {
            return index;
        }
        for (CourseEnrollment enrollment : listClassStudents(courseId, classId)) {
            if (hasText(enrollment.getStudentId())) {
                index.putIfAbsent(enrollment.getStudentId().trim(), enrollment);
            }
        }
        return index;
    }

    public CourseEnrollment resolveStudent(String studentId, String courseId, String classId) {
        return resolveStudent(studentId, courseId, classId, null);
    }

    public CourseEnrollment resolveStudent(
            String studentId,
            String courseId,
            String classId,
            Map<String, CourseEnrollment> roster
    ) {
        if (isBlank(studentId)) {
            return null;
        }
        String id = studentId.trim();
        if (roster != null && roster.containsKey(id)) {
            return roster.get(id);
        }
        if (hasText(courseId) && hasText(classId)) {
            Optional<CourseEnrollment> enrollment = courseEnrollmentRepository
                    .findByStudentIdAndCourseIdAndClassId(id, courseId, classId);
            if (enrollment.isPresent()) {
                return hydrateFromUserAccount(enrollment.get());
            }
        }
        Optional<User> account = userRepository.findById(id);
        if (account.isEmpty()) {
            account = userRepository.findByEmail(id);
        }
        if (account.isEmpty()) {
            return CourseEnrollment.builder().studentId(id).build();
        }
        User user = account.get();
        return CourseEnrollment.builder()
                .studentId(id)
                .studentName(trimToNull(user.getFullName()))
                .studentEmail(trimToNull(user.getEmail()))
                .build();
    }

    public void copyIdentity(CourseEnrollment source, TutorSessionSummary summary) {
        if (source == null || summary == null) {
            return;
        }
        summary.setStudentName(trimToNull(source.getStudentName()));
        summary.setStudentCode(trimToNull(source.getStudentCode()));
        summary.setStudentEmail(trimToNull(source.getStudentEmail()));
    }

    public void copyIdentity(CourseEnrollment source, PedagogicalDirective directive) {
        if (source == null || directive == null) {
            return;
        }
        directive.setStudentName(trimToNull(source.getStudentName()));
        directive.setStudentCode(trimToNull(source.getStudentCode()));
        directive.setStudentEmail(trimToNull(source.getStudentEmail()));
    }

    public void copyIdentity(CourseEnrollment source, TutorSession session) {
        if (source == null || session == null) {
            return;
        }
        session.setStudentName(trimToNull(source.getStudentName()));
        session.setStudentCode(trimToNull(source.getStudentCode()));
        session.setStudentEmail(trimToNull(source.getStudentEmail()));
    }

    private static String trimToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    public void rejectIfStaffAccount(CourseEnrollment enrollment) {
        resolveUser(enrollment).ifPresent(user -> {
            if (isStaffRole(user.getRole())) {
                throw new IllegalArgumentException("Only STUDENT accounts can be enrolled in a class");
            }
        });
    }

    public CourseEnrollment hydrateFromUserAccount(CourseEnrollment enrollment) {
        applyAccountIdentity(enrollment, true);
        return enrollment;
    }

    public void copyProfileOnto(CourseEnrollment enrollment) {
        applyAccountIdentity(enrollment, false);
    }

    private static boolean looksLikeAccountId(String value) {
        return hasText(value) && ACCOUNT_ID.matcher(value.trim()).matches();
    }

    private boolean applyAccountIdentity(CourseEnrollment enrollment, boolean persist) {
        if (enrollment == null) {
            return false;
        }
        return applyAccountIdentity(enrollment, resolveUser(enrollment), persist);
    }

    private boolean applyAccountIdentity(CourseEnrollment enrollment, Optional<User> account, boolean persist) {
        if (enrollment == null || account == null || account.isEmpty()) {
            return false;
        }
        User user = account.get();
        boolean changed = false;
        if (hasText(user.getFullName()) && !user.getFullName().trim().equals(trimToNull(enrollment.getStudentName()))) {
            enrollment.setStudentName(user.getFullName().trim());
            changed = true;
        }
        if (hasText(user.getEmail()) && !user.getEmail().trim().equalsIgnoreCase(String.valueOf(enrollment.getStudentEmail()))) {
            enrollment.setStudentEmail(user.getEmail().trim());
            changed = true;
        }
        if (isBlank(enrollment.getStudentPhone()) && hasText(user.getPhone())) {
            enrollment.setStudentPhone(user.getPhone().trim());
            changed = true;
        }
        if (hasText(user.getStudentCode())
                && !user.getStudentCode().trim().equals(trimToNull(enrollment.getStudentCode()))) {
            enrollment.setStudentCode(user.getStudentCode().trim());
            changed = true;
        } else if (isBlank(enrollment.getStudentCode()) && hasText(enrollment.getStudentId())
                && !looksLikeAccountId(enrollment.getStudentId())) {
            enrollment.setStudentCode(enrollment.getStudentId().trim());
            changed = true;
        }
        if (hasText(user.getId()) && !user.getId().equals(enrollment.getStudentId()) && !hasCanonicalStudentCollision(enrollment, user.getId())) {
            enrollment.setStudentId(user.getId());
            changed = true;
        }
        if (changed && persist) {
            enrollment.setUpdatedAt(LocalDateTime.now());
            courseEnrollmentRepository.save(enrollment);
        }
        return changed;
    }

    private boolean hasCanonicalStudentCollision(CourseEnrollment enrollment, String accountId) {
        if (isBlank(accountId) || isBlank(enrollment.getCourseId()) || isBlank(enrollment.getClassId())) {
            return false;
        }
        return courseEnrollmentRepository
                .findByStudentIdAndCourseIdAndClassId(accountId, enrollment.getCourseId(), enrollment.getClassId())
                .filter(other -> enrollment.getId() == null || !enrollment.getId().equals(other.getId()))
                .isPresent();
    }

    Optional<User> resolveUser(CourseEnrollment enrollment) {
        if (enrollment == null) {
            return Optional.empty();
        }
        // Lookups run one at a time and stop at the first match (List.of would run all five).
        List<java.util.function.Supplier<Optional<User>>> lookups = List.of(
                () -> findUserById(enrollment.getStudentId()),
                () -> findUserByEmail(enrollment.getStudentId()),
                () -> findUserByStudentCode(enrollment.getStudentId()),
                () -> findUserByEmail(enrollment.getStudentEmail()),
                () -> findUserByStudentCode(enrollment.getStudentCode())
        );
        for (java.util.function.Supplier<Optional<User>> lookup : lookups) {
            Optional<User> candidate = lookup.get();
            if (candidate.isPresent()) {
                return candidate;
            }
        }
        return Optional.empty();
    }

    private Optional<User> findUserById(String value) {
        return hasText(value) ? emptyIfNull(userRepository.findById(value.trim())) : Optional.empty();
    }

    private Optional<User> findUserByEmail(String value) {
        return hasText(value) ? emptyIfNull(userRepository.findByEmail(value.trim())) : Optional.empty();
    }

    private Optional<User> findUserByStudentCode(String value) {
        return hasText(value) ? emptyIfNull(userRepository.findByStudentCode(value.trim())) : Optional.empty();
    }

    private static Optional<User> emptyIfNull(Optional<User> value) {
        return value == null ? Optional.empty() : value;
    }

    private static boolean isStaffRole(String role) {
        return role != null && STAFF_ROLES.contains(role.trim().toUpperCase());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
