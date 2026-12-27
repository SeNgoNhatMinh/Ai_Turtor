package com.ragapi.statistics;

import com.ragapi.entity.Course;
import com.ragapi.entity.User;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.repository.CourseRepository;
import com.ragapi.repository.UserRepository;
import com.ragapi.statistics.LearningInsights.Distribution;
import com.ragapi.statistics.ReplyTimes.Report;
import com.ragapi.statistics.ReplyTimes.Summary;
import com.ragapi.statistics.ReplyTimes.TeacherReply;
import com.ragapi.statistics.ReplyTimes.WaitingQuestion;
import com.ragapi.statistics.StatisticsModels.Range;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.ragapi.statistics.ActivityIndex.inRange;
import static com.ragapi.statistics.ActivityIndex.isBlank;

/**
 * "Thời gian chờ giảng viên": for each question the AI tutor sent on and the student gave to a teacher, the time
 * from that moment (mentorAssignedAt, when the chat room is made) to the teacher's first message in the chat.
 * The escalation has no "teacher accepted" time, so the first teacher message is the moment the teacher takes
 * the question. Questions the student never gave to a teacher have no waiting time; the open ones are counted
 * apart as "notPicked". Read-only; Admin only.
 */
@Service
@RequiredArgsConstructor
public class ReplyTimeService {

    static final int WAITING_LIST_LIMIT = 100;
    /** A question that waits this long for the teacher's first reply is "overdue". */
    static final int OVERDUE_HOURS = 24;

    private final StatisticsDataReader reader;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;

    public Report replyTimes(LocalDate from, LocalDate to) {
        return replyTimes(from, to, LocalDateTime.now());
    }

    Report replyTimes(LocalDate from, LocalDate to, LocalDateTime now) {
        reader.prefetch();
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
        LocalDateTime start = from == null ? null : from.atStartOfDay();
        LocalDateTime end = to == null ? null : to.atTime(LocalTime.MAX);

        List<QuestionEscalation> assigned = new ArrayList<>();
        Set<String> students = activeStudentIds();
        long notPicked = 0;
        Double oldestNotPicked = null;
        for (QuestionEscalation escalation : reader.escalations(null, null)) {
            if (isNotPicked(escalation, students) && inRange(escalation.getCreatedAt(), start, end)) {
                double waited = minutesBetween(escalation.getCreatedAt(), now);
                notPicked++;
                oldestNotPicked = oldestNotPicked == null ? waited : Math.max(oldestNotPicked, waited);
            }
            if (isBlank(escalation.getAssignedMentorId()) || isBlank(escalation.getChatRoomId())) continue;
            if (inRange(assignedAt(escalation), start, end)) assigned.add(escalation);
        }
        Map<String, LocalDateTime> firstReply = reader.firstStaffReplies(
                assigned.stream().map(QuestionEscalation::getChatRoomId).distinct().toList());

        Map<String, Counter> byTeacher = new HashMap<>();
        Counter total = new Counter(null);
        List<WaitingQuestion> waiting = new ArrayList<>();
        for (QuestionEscalation escalation : assigned) {
            Counter teacher = byTeacher.computeIfAbsent(escalation.getAssignedMentorId(),
                    key -> new Counter(escalation.getAssignedMentorName()));
            LocalDateTime pickedAt = assignedAt(escalation);
            LocalDateTime reply = firstReply.get(escalation.getChatRoomId());
            teacher.assigned++;
            total.assigned++;
            if (reply != null) {
                double minutes = minutesBetween(pickedAt, reply);
                teacher.minutes.add(minutes);
                total.minutes.add(minutes);
            } else if (isOpen(escalation.getStatus())) {
                double waited = minutesBetween(pickedAt, now);
                teacher.waiting++;
                total.waiting++;
                teacher.oldestWaiting = teacher.oldestWaiting == null ? waited : Math.max(teacher.oldestWaiting, waited);
                waiting.add(new WaitingQuestion(escalation.getId(), escalation.getUserName(), escalation.getCourseId(),
                        null, escalation.getAssignedMentorId(), null, pickedAt, waited,
                        escalation.getHiddenFromMentorInboxAt() != null));
            } else {
                teacher.closed++;
                total.closed++;
            }
        }

        Map<String, String> names = teacherNames(byTeacher);
        Map<String, String> courseNames = courseNames();
        List<TeacherReply> teachers = new ArrayList<>();
        byTeacher.forEach((teacherId, counter) -> teachers.add(new TeacherReply(teacherId,
                names.getOrDefault(teacherId, counter.name), counter.assigned, counter.minutes.size(),
                counter.waiting, counter.closed, Distribution.of(counter.minutes), counter.oldestWaiting)));
        teachers.sort(Comparator.comparingLong(TeacherReply::waiting).reversed()
                .thenComparing(TeacherReply::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        List<WaitingQuestion> waitingRows = waiting.stream()
                .sorted(Comparator.comparingDouble(WaitingQuestion::waitedMinutes).reversed())
                .limit(WAITING_LIST_LIMIT)
                .map(row -> new WaitingQuestion(row.escalationId(), row.studentName(), row.courseId(),
                        courseNames.get(row.courseId()), row.teacherId(),
                        names.getOrDefault(row.teacherId(), byTeacher.get(row.teacherId()).name),
                        row.assignedAt(), row.waitedMinutes(), row.removedByTeacher()))
                .toList();
        Summary summary = new Summary(total.assigned, total.minutes.size(), total.waiting, total.closed,
                Distribution.of(total.minutes),
                waiting.stream().filter(row -> row.waitedMinutes() >= OVERDUE_HOURS * 60.0).count(),
                notPicked, oldestNotPicked);
        return new Report(new Range(from, to), summary, teachers, waitingRows);
    }

    /** When the student gave the question to the teacher; older records may only have createdAt. */
    public static LocalDateTime assignedAt(QuestionEscalation escalation) {
        return escalation.getMentorAssignedAt() != null ? escalation.getMentorAssignedAt() : escalation.getCreatedAt();
    }

    /**
     * Open and without a chat: the student has not picked a teacher. Same requests as the "waiting" group of the
     * admin support page (not archived there, sent by an active student).
     */
    private static boolean isNotPicked(QuestionEscalation escalation, Set<String> students) {
        return isBlank(escalation.getChatRoomId())
                && "waiting".equals(LearningInsightsService.stage(escalation.getStatus()))
                && escalation.getHiddenFromAdminAt() == null
                && students.contains(escalation.getUserId());
    }

    private Set<String> activeStudentIds() {
        Set<String> ids = new HashSet<>();
        for (User user : userRepository.findByRoleInAndIsActiveTrue(List.of("STUDENT"))) {
            if (user.getDeletedAt() == null && user.getId() != null) ids.add(user.getId());
        }
        return ids;
    }

    /** Still waiting for the teacher: not answered, closed or cancelled. */
    public static boolean isOpen(String status) {
        String value = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        return !LearningStatisticsService.ESCALATION_RESOLVED.contains(value) && !"CANCELLED".equals(value);
    }

    private static double minutesBetween(LocalDateTime from, LocalDateTime to) {
        if (from == null || to == null || to.isBefore(from)) return 0;
        return Duration.between(from, to).toSeconds() / 60.0;
    }

    private Map<String, String> teacherNames(Map<String, Counter> byTeacher) {
        Map<String, String> names = new HashMap<>();
        for (User user : userRepository.findAllById(byTeacher.keySet())) {
            String name = !isBlank(user.getFullName()) ? user.getFullName() : user.getEmail();
            if (!isBlank(name)) names.put(user.getId(), name);
        }
        return names;
    }

    private Map<String, String> courseNames() {
        Map<String, String> names = new HashMap<>();
        for (Course course : courseRepository.findAll()) {
            if (!isBlank(course.getCourseId())) names.put(course.getCourseId(), course.getCourseName());
        }
        return names;
    }

    private static final class Counter {
        final String name;
        final List<Double> minutes = new ArrayList<>();
        long assigned;
        long waiting;
        long closed;
        Double oldestWaiting;

        Counter(String name) {
            this.name = name;
        }
    }
}
