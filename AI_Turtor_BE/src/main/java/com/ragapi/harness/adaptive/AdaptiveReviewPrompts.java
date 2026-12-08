package com.ragapi.harness.adaptive;
import static com.ragapi.harness.adaptive.AdaptiveReviewPolicy.CYCLE_SIZE;
import com.ragapi.harness.adaptive.AdaptiveReviewEvidence.EvidenceFacts;

import com.ragapi.harness.behavior.TeachingStrategyCatalog;
import com.ragapi.harness.memory.LearningMemoryText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;


/** The LLM prompt for the adaptive learning review. */
public final class AdaptiveReviewPrompts {

    /**
     * Bumped when the assessment prompt changes in a way that makes older
     * PENDING reviews worth re-assessing. Version 1 prompts were longer than
     * the provider budget, so the evidence was trimmed away before the model saw it.
     */
    public static final int ASSESSMENT_VERSION = 2;

    /**
     * Whole-prompt size in characters. The LLM gateway trims anything above
     * LLM_MAX_INPUT_TOKENS (default 5000 tokens, about 10,000 characters) by
     * dropping the start of the prompt, so the review must fit on its own.
     * The margin leaves room for the JSON retry note.
     */
    static final int PROMPT_CHAR_BUDGET = 8_600;
    private static final int MIN_EVIDENCE_CHARS = 1_500;
    private static final int QUESTION_CHARS = 220;
    private static final int SHORT_QUESTION_CHARS = 90;
    private static final String EVIDENCE_PLACEHOLDER = "<<EVIDENCE>>";

    private AdaptiveReviewPrompts() {}

    private record EvidenceLine(boolean quiz, String full, String compact) {}

    /** Evidence lines the LLM reads, oldest first, fitted to {@code maxChars}. */
    static String transcript(List<Map<String, Object>> evidence, int maxChars) {
        if (evidence == null || evidence.isEmpty()) return "(không có mục bằng chứng nào trong chu kỳ này)";
        List<EvidenceLine> lines = new ArrayList<>();
        for (Map<String, Object> item : evidence) {
            EvidenceLine line = evidenceLine(item);
            if (line != null) lines.add(line);
        }
        if (lines.isEmpty()) return "(không có mục bằng chứng nào trong chu kỳ này)";

        // 1) shorten student questions, 2) drop the oldest questions, 3) drop the oldest quiz lines.
        boolean[] compact = new boolean[lines.size()];
        boolean[] dropped = new boolean[lines.size()];
        for (int i = 0; i < lines.size() && size(lines, compact, dropped) > maxChars; i++) {
            if (!lines.get(i).quiz()) compact[i] = true;
        }
        for (int i = 0; i < lines.size() && size(lines, compact, dropped) > maxChars; i++) {
            if (!lines.get(i).quiz()) dropped[i] = true;
        }
        for (int i = 0; i < lines.size() && size(lines, compact, dropped) > maxChars; i++) {
            dropped[i] = true;
        }
        int droppedCount = 0;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (dropped[i]) {
                droppedCount++;
                continue;
            }
            if (!out.isEmpty()) out.append('\n');
            out.append(compact[i] ? lines.get(i).compact() : lines.get(i).full());
        }
        if (droppedCount > 0) {
            out.insert(0, "(Đã lược " + droppedCount + " mục cũ nhất để vừa giới hạn độ dài.)\n");
        }
        return out.toString();
    }

    static String transcript(List<Map<String, Object>> evidence) {
        return transcript(evidence, Integer.MAX_VALUE);
    }

    private static int size(List<EvidenceLine> lines, boolean[] compact, boolean[] dropped) {
        int total = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (dropped[i]) continue;
            total += (compact[i] ? lines.get(i).compact() : lines.get(i).full()).length() + 1;
        }
        return total;
    }

    private static EvidenceLine evidenceLine(Map<String, Object> item) {
        if (item == null) return null;
        if ("STUDENT_ANSWER".equals(item.get("kind"))) {
            String line = quizLine(item);
            return new EvidenceLine(true, line, line);
        }
        String content = text(item.get("content"));
        if (content.isBlank()) return null;
        if (LearningMemoryText.isAppGeneratedPrompt(content)) {
            String line = "(Ứng dụng tự gửi yêu cầu chấm/ôn bài thay sinh viên — không phải câu hỏi của sinh viên)";
            return new EvidenceLine(false, line, line);
        }
        String prefix = "STUDENT".equalsIgnoreCase(text(item.get("role"))) ? "SV hỏi: " : text(item.get("role")) + ": ";
        return new EvidenceLine(false,
                prefix + "\"" + cut(content, QUESTION_CHARS) + "\"",
                prefix + "\"" + cut(content, SHORT_QUESTION_CHARS) + "\"");
    }

    private static String quizLine(Map<String, Object> item) {
        Object correct = item.get("correct");
        String label = Boolean.TRUE.equals(item.get("recheck")) ? "KIỂM TRA LẠI" : "KIỂM TRA";
        String outcome = correct == null ? "BỎ QUA" : Boolean.TRUE.equals(correct) ? "ĐÚNG" : "SAI";
        StringBuilder line = new StringBuilder("[").append(label).append(" | ").append(outcome).append("] ");
        String topic = text(item.get("topic"));
        if (!topic.isBlank()) line.append("Chủ đề: ").append(cut(topic, 80)).append(" | ");
        line.append("Câu: \"").append(cut(text(item.get("quizQuestion")), 160)).append("\"");
        if (correct != null) {
            line.append(" | SV chọn ").append(text(item.get("selectedKey")));
            String selected = text(item.get("selectedText"));
            if (!selected.isBlank()) line.append(" (").append(cut(selected, 70)).append(")");
            if (!Boolean.TRUE.equals(correct)) {
                line.append(" | Đúng là ").append(text(item.get("correctKey")));
                String right = text(item.get("correctText"));
                if (!right.isBlank()) line.append(" (").append(cut(right, 70)).append(")");
            }
        }
        return line.toString();
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).replaceAll("\\s+", " ").trim();
    }

    private static String cut(String value, int max) {
        String clean = text(value);
        return clean.length() <= max ? clean : clean.substring(0, Math.max(0, max - 1)).stripTrailing() + "…";
    }

    public static String assessmentPrompt(String courseId, String currentSupportLevel,
                                          EvidenceFacts facts, List<Map<String, Object>> evidence) {
        String template = """
                You review a student's learning for an AI Tutor and suggest the support
                level for the next cycle. Return ONLY one JSON object, no Markdown, no text
                outside it, with exactly these 12 keys:
                knowledgePercent, practicePercent, independencePercent, confidencePercent
                  (integers 0-100), summary (short Vietnamese string), strengths,
                knowledgeGaps, teachingRecommendations, learnsBestWith, struggleSignals
                  (arrays of short Vietnamese strings, up to 4 each),
                strategyRecommendations (0-3 objects: strategyCode, reason,
                  supportingEvidence [{evidenceType, referenceId, description}],
                  targetLearningProblem, expectedOutcome, priority HIGH|MEDIUM|LOW,
                  confidence 0.0-1.0, suggestedDuration e.g. NEXT_5_SESSIONS),
                suggestedSupportLevel (HIGH_SUPPORT, STANDARD or CHALLENGE).
                Do not add overallPercent or any other key. All text in Vietnamese.

                RULES
                - The EVIDENCE section at the end is the real record of this cycle. Base
                  every claim on it. Never say that no data was provided when it lists items;
                  if it is thin, say exactly what is missing.
                - [KIỂM TRA | SAI] is a wrong understanding-check answer: name its concept in
                  knowledgeGaps. [KIỂM TRA | ĐÚNG] shows that one question was answered, not
                  full mastery. [KIỂM TRA LẠI ...] is an easier re-check after a re-teach: a
                  wrong re-check is the SAME gap, a correct one shows recovery.
                - [... | BỎ QUA] means not answered: missing evidence, never a wrong answer.
                - Asking questions is not weakness. The student's own words still count:
                  repeated "em không hiểu" or the same question again signal a need for more
                  support; correct self-explanations and deeper "why/what if" questions
                  signal readiness for less. App-sent grading requests are not questions.
                - AI Tutor explanations or code never prove the student understood.
                - Do not invent quiz results, attempts, gaps or evidence.
                - summary: 2-4 Vietnamese sentences citing the concrete evidence (how many
                  checks were right/wrong, on which concepts, what the student asked).
                - knowledgePercent: understanding shown in answers and explanations.
                  practicePercent: applying it (own code, solved tasks). independencePercent:
                  reasoning and fixing mistakes without being handed the answer.
                  confidencePercent: how reliable THIS review is given the amount of evidence.
                - HIGH_SUPPORT: repeated wrong answers or misunderstandings on important
                  concepts. CHALLENGE: several pieces of evidence of reliable understanding,
                  application and independence (no mistakes alone is not enough).
                  Otherwise STANDARD. Keep the current level when evidence does not justify
                  a change; never change it for one isolated mistake or success.
                - The level is only a suggestion; the teacher decides. Never write the
                  student's name or code. Do not describe future quizzes as done.
                - strategyRecommendations use ONLY real evidence; return [] if it is weak.
                  teachingRecommendations mirror them as short Vietnamese phrases.
                STRATEGY_CATALOG
                INPUT
                Course: %s
                Current support level: %s
                Questions per review cycle: %d
                Backend-verified quiz facts (re-checks excluded): %s

                STUDENT LESSON: EVIDENCE (oldest first)
                %s
                """.formatted(courseId, currentSupportLevel, CYCLE_SIZE, facts.describe(), EVIDENCE_PLACEHOLDER)
                .replace("STRATEGY_CATALOG", TeachingStrategyCatalog.reviewCatalogPrompt());
        int room = Math.max(MIN_EVIDENCE_CHARS, PROMPT_CHAR_BUDGET - (template.length() - EVIDENCE_PLACEHOLDER.length()));
        return template.replace(EVIDENCE_PLACEHOLDER, transcript(evidence, room));
    }

    /** Teacher-facing narrative over the student's whole course history; never changes the level. */
    public static String courseSummaryPrompt(String courseId, CourseLearningHistory history, String currentLevel) {
        String template = """
                Bạn là trợ lý phân tích học tập cho giảng viên. Hãy đọc TOÀN BỘ lịch sử
                học của một sinh viên trong một môn học và tóm tắt để giảng viên theo dõi.

                Trả về DUY NHẤT một JSON hợp lệ với đúng 5 khóa:
                summary (chuỗi tiếng Việt, 2-3 câu: tình hình chung và dữ kiện chính),
                strengths (mảng tối đa 3 cụm ngắn), knowledgeGaps (mảng tối đa 4 cụm
                ngắn, nêu tên khái niệm), teachingRecommendations (mảng tối đa 3 việc
                giảng viên nên làm), trajectory (chuỗi tiếng Việt 1-2 câu: đầu kỳ thế
                nào, gần đây thế nào). Không lặp lại cùng ý giữa summary và trajectory.
                Gọi mức hỗ trợ bằng tên tiếng Việt: "Hỗ trợ cao", "Tiêu chuẩn",
                "Thử thách"; không viết mã như HIGH_SUPPORT.

                Quy tắc:
                - Chỉ dùng dữ kiện được cung cấp, không bịa số liệu hay sự kiện.
                - Câu kiểm tra "BỎ QUA" nghĩa là sinh viên không trả lời: KHÔNG tính
                  là trả lời sai, không suy ra lỗ hổng kiến thức từ việc bỏ qua; chỉ
                  nêu trung tính nếu sinh viên bỏ qua thường xuyên.
                - Câu trả lời/giải thích của AI Tutor không phải bằng chứng sinh viên
                  đã hiểu; chỉ câu hỏi, câu trả lời kiểm tra và việc sinh viên tự làm
                  mới là bằng chứng.
                - Không đề xuất đổi mức hỗ trợ trong bản tóm tắt này; mức hỗ trợ do
                  các lần đánh giá theo chu kỳ quyết định.

                Môn học: %s
                Tổng số câu hỏi sinh viên đã hỏi trong môn: %d
                Kiểm tra hiểu bài: đã ra %d câu, sinh viên trả lời %d (đúng %d, sai %d), bỏ qua %d câu.
                Mức hỗ trợ hiện tại: %s

                Lịch sử học (theo thứ tự thời gian):
                %s
                """.formatted(courseId, history.totalQuestions(), history.quizGiven(), history.quizAnswered(),
                history.quizCorrect(), history.quizWrong(), history.quizSkipped(), currentLevel,
                EVIDENCE_PLACEHOLDER);
        int room = Math.max(MIN_EVIDENCE_CHARS,
                PROMPT_CHAR_BUDGET - (template.length() - EVIDENCE_PLACEHOLDER.length()));
        return template.replace(EVIDENCE_PLACEHOLDER, recentLines(history.modelLines(), room));
    }

    /** The most recent history lines that fit in {@code maxChars}, kept in order. */
    static String recentLines(List<String> lines, int maxChars) {
        if (lines == null || lines.isEmpty()) return "(chưa có dữ liệu)";
        List<String> kept = new ArrayList<>();
        int total = 0;
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i) == null ? "" : lines.get(i);
            if (total + line.length() + 1 > maxChars && !kept.isEmpty()) break;
            kept.add(0, line);
            total += line.length() + 1;
        }
        int dropped = lines.size() - kept.size();
        String body = String.join("\n", kept);
        return dropped > 0
                ? "(Đã lược " + dropped + " dòng cũ nhất; số liệu tổng ở trên vẫn tính toàn bộ môn.)\n" + body
                : body;
    }

    /** Plain statistics shown when the course-summary model is unavailable. */
    public static String fallbackCourseSummary(String courseId, CourseLearningHistory history, String currentLevel) {
        return "Sinh viên đã hỏi " + history.totalQuestions() + " câu trong môn " + courseId
                + ". Trong " + history.quizGiven() + " câu kiểm tra hiểu bài, sinh viên đã trả lời "
                + history.quizAnswered() + " câu (đúng " + history.quizCorrect() + ", sai " + history.quizWrong()
                + ") và bỏ qua " + history.quizSkipped() + " câu. Mức hỗ trợ hiện tại: "
                + currentLevel + ". (Bản tóm tắt tự động bằng AI tạm thời không khả dụng"
                + " nên đây là tóm tắt theo số liệu thô.)";
    }
}
