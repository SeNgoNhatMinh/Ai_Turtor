package com.ragapi.statistics;

import com.ragapi.statistics.LearningInsights.Distribution;
import com.ragapi.statistics.StatisticsModels.Range;

import java.time.LocalDateTime;
import java.util.List;

/**
 * JSON result of /api/learning-statistics/reply-times: how long students wait for a teacher's first reply
 * after they pick the teacher for a question the AI tutor sent on. All times are in minutes.
 */
public final class ReplyTimes {

    private ReplyTimes() {
    }

    /** waiting holds at most {@link ReplyTimeService#WAITING_LIST_LIMIT} questions, longest wait first. */
    public record Report(Range range, Summary summary, List<TeacherReply> teachers, List<WaitingQuestion> waiting) {
    }

    /**
     * assigned: questions given to a teacher in the range (the student picked the teacher). replied: the teacher
     * wrote in the chat. waiting: no reply yet and the question is still open. closedWithoutReply: closed or
     * cancelled with no reply in the chat. replyMinutes: from the pick to the first reply.
     * overdue: the part of waiting that has waited {@link ReplyTimeService#OVERDUE_HOURS} hours or more.
     * notPicked: open questions sent in the range for which the student has not picked a teacher yet. They are not
     * in assigned or waiting, and they are the same requests as "Chưa chọn giảng viên" on the support page.
     */
    public record Summary(long assigned, long replied, long waiting, long closedWithoutReply, Distribution replyMinutes,
                          long overdue, long notPicked, Double oldestNotPickedMinutes) {
    }

    /** One teacher. oldestWaitingMinutes: how long the oldest open question has waited until now (null if none). */
    public record TeacherReply(
            String teacherId,
            String name,
            long assigned,
            long replied,
            long waiting,
            long closedWithoutReply,
            Distribution replyMinutes,
            Double oldestWaitingMinutes) {
    }

    /** A question with no reply yet; {@code removedByTeacher}: the teacher took it out of the support inbox. */
    public record WaitingQuestion(
            String escalationId,
            String studentName,
            String courseId,
            String courseName,
            String teacherId,
            String teacherName,
            LocalDateTime assignedAt,
            double waitedMinutes,
            boolean removedByTeacher) {
    }
}
