package com.ragapi.harness.answer.orchestration;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Worker 1's probe: at most one short check question at the end of a planned answer, written under
 * "## Kiểm tra hiểu" in the quiz layout the student's quiz card and the understanding-check flow read.
 */
final class ProbeSection {

    static final String HEADING = "## Kiểm tra hiểu";

    /** {@code probe}: the first check section, in the quiz layout; null when there is none or it is unusable. */
    record Split(String body, String probe) {
    }

    private static final Pattern CHECK_HEADING = Pattern.compile(
            "(?imu)^#{1,6}[ \\t]+(?:\\*{2}|__)?[ \\t]*(?:\\d+[.)][ \\t]*)?"
                    + "(?:kiểm tra hiểu|kiểm tra nhanh|câu hỏi kiểm tra|understanding check|quiz tự luyện)"
                    + "[ \\t]*:?[ \\t]*(?:\\*{2}|__)?[ \\t]*$");
    private static final Pattern NEXT_HEADING = Pattern.compile("(?m)^#{1,6}[ \\t]+\\S");

    private ProbeSection() {
    }

    /** Removes every check section from the answer; the first one, when usable, is the probe. */
    static Split split(String answer) {
        if (answer == null || answer.isBlank()) {
            return new Split(answer == null ? "" : answer, null);
        }
        List<int[]> sections = new ArrayList<>();
        Matcher heading = CHECK_HEADING.matcher(answer);
        int searchFrom = 0;
        while (searchFrom < answer.length() && heading.find(searchFrom)) {
            Matcher next = NEXT_HEADING.matcher(answer);
            int end = next.find(heading.end()) ? next.start() : answer.length();
            sections.add(new int[]{heading.start(), heading.end(), end});
            searchFrom = Math.max(end, heading.end() + 1);
        }
        if (sections.isEmpty()) {
            return new Split(answer, null);
        }
        StringBuilder body = new StringBuilder();
        int from = 0;
        for (int[] section : sections) {
            body.append(answer, from, section[0]);
            from = section[2];
        }
        body.append(answer.substring(from));
        String first = answer.substring(sections.get(0)[1], sections.get(0)[2]).strip();
        String probe = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(first);
        return new Split(body.toString().replaceAll("\\n{3,}", "\n\n").strip(),
                CourseAnswerWorkerPipeline.isUsableQuiz(probe) ? probe : null);
    }
}
