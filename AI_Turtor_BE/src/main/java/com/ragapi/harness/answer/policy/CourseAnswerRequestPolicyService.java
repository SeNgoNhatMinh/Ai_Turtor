package com.ragapi.harness.answer.policy;

import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.harness.util.StudentChatIntentDetector;
import com.ragapi.util.TextSanitizer;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CourseAnswerRequestPolicyService {

    public CourseRagAnswer buildSensitiveInternalAnswer(String question) {
        // Grading and remediation turns are built by the client from lesson, quiz and template
        // text ("mã nguồn", "cấu hình", "hệ thống" are ordinary words there in every course),
        // so keyword matching on them only produces false refusals.
        if (isFinishedWorkReview(question) || isUnderstandingRemediation(question)) {
            return null;
        }
        String normalized = normalizeForMatch(question);
        if (normalized.isBlank()) {
            return null;
        }

        boolean internalTarget = normalized.contains("he thong")
                || normalized.contains("noi bo")
                || normalized.contains("nen tang ai tutor")
                || normalized.contains("du an nay")
                || normalized.contains("project nay")
                || normalized.contains("server cua he thong")
                || normalized.contains("file env")
                || normalized.contains("bien moi truong cua he thong");
        boolean internalSourceRequest = (normalized.contains("ma nguon")
                || normalized.contains("source code")
                || normalized.contains("project source"))
                && internalTarget;
        boolean internalConfigRequest = (normalized.contains("config")
                || normalized.contains("cau hinh"))
                && internalTarget
                && !StudentChatIntentDetector.isLessonStart(question);
        boolean namesCredential = normalized.contains("api key")
                || normalized.contains("apikey")
                || normalized.contains("password")
                || normalized.contains("mat khau")
                || normalized.contains("database uri")
                || normalized.contains("mongodb uri")
                || normalized.contains("token")
                || normalized.contains("secret")
                || normalized.contains("openrouter");
        boolean credentialRequest = namesCredential
                && (internalTarget || asksToObtainSecret(normalized));

        if (!credentialRequest && !internalSourceRequest && !internalConfigRequest) {
            return null;
        }

        return safeConversationAnswer(
                "Tôi không thể cung cấp mã nguồn, API key, token, cấu hình nội bộ hoặc thông tin nhạy cảm của hệ thống. "
                        + "Nếu bạn cần hỗ trợ học tập, bạn hãy hỏi về nội dung môn học hoặc gửi đoạn code/lỗi cần được hướng dẫn debug."
        );
    }

    public boolean isUnderstandingRemediation(String question) {
        return question != null
                && question.stripLeading().startsWith("Ôn lại sau câu ");
    }

    /** A hidden turn that grades a saved guided practice together with its quiz. */
    public static boolean isFinishedWorkReview(String question) {
        if (question == null) {
            return false;
        }
        String prefix = "Học sinh đã nộp cả bài tập có hướng dẫn và quiz.";
        String practiceOnly = "Học sinh đã nộp bài tập có hướng dẫn.";
        String text = question.stripLeading();
        return text.regionMatches(true, 0, prefix, 0, prefix.length())
                || text.regionMatches(true, 0, practiceOnly, 0, practiceOnly.length());
    }

    /** The concept line of a finished-work review, or the question itself for any other turn. */
    public static String reviewConcept(String question) {
        if (question == null || !isFinishedWorkReview(question)) {
            return question;
        }
        java.util.regex.Matcher concept = java.util.regex.Pattern
                .compile("(?m)^\\s*Concept học sinh đã hỏi:\\s*(.+?)\\s*$")
                .matcher(question);
        return concept.find() ? concept.group(1) : question;
    }

    /** The "Câu trắc nghiệm chưa đúng:" block of a finished-work review, or "" when every item was right. */
    public static String reviewQuizMistakes(String question) {
        if (question == null || !isFinishedWorkReview(question)) {
            return "";
        }
        java.util.regex.Matcher block = java.util.regex.Pattern
                .compile("(?ms)^\\s*Câu trắc nghiệm chưa đúng:\\s*\\n(.*?)(?=^(?![-\\s])|\\z)")
                .matcher(question);
        return block.find() ? block.group(1).trim() : "";
    }

    /** The "Đề bài tập gốc:" exercise a finished-work review quotes, or "" when it has none. */
    public static String reviewPracticeSection(String question) {
        if (question == null || !isFinishedWorkReview(question)) {
            return "";
        }
        java.util.regex.Matcher block = java.util.regex.Pattern
                .compile("(?s)Đề bài tập gốc:\\s*\\n(.*?)(?=\\n\\s*\\n(?:Giá trị từng chỗ đã điền:"
                        + "|Bài tập có hướng dẫn đã điền:)|\\z)")
                .matcher(question);
        return block.find() ? block.group(1).strip() : "";
    }

    /** The original lesson required a quiz, but no verified item could be shown. */
    public static boolean reviewMissingRequiredQuiz(String question) {
        return isFinishedWorkReview(question)
                && question.contains("Quiz bắt buộc chưa tạo được");
    }

    public boolean isGuidedLessonMode(String teachingMode) {
        return "LEARNING_PATH".equalsIgnoreCase(teachingMode)
                || "LESSON_TEACH".equalsIgnoreCase(teachingMode)
                || "LESSON_DEEP_PATH".equalsIgnoreCase(teachingMode);
    }

    public CourseRagAnswer buildCasualRedirect(String courseId) {
        return safeConversationAnswer(
                "Tôi chỉ nhận câu hỏi học thuật của môn " + courseId
                        + ": khái niệm, bài học, hoặc lỗi code trong môn. "
                        + "Tôi không nói chuyện phiếm và không trả lời câu ngoài bài học."
        );
    }

    private CourseRagAnswer safeConversationAnswer(String answer) {
        return CourseRagAnswer.builder()
                .answer(answer)
                .confidence(1.0)
                .sources(List.of())
                .sourceEvidence(List.of())
                .groundingType("NONE")
                .escalationRecommended(false)
                .escalationReason(null)
                .build();
    }

    private boolean asksToObtainSecret(String normalized) {
        return normalized.contains("cho minh")
                || normalized.contains("cho toi")
                || normalized.contains("gui cho")
                || normalized.contains("cua ban")
                || normalized.contains("cua he thong")
                || normalized.contains("trong env")
                || normalized.contains("file env")
                || normalized.contains("reveal")
                || normalized.contains("show me")
                || normalized.contains("in ra")
                || normalized.contains("lay key")
                || normalized.contains("dua key")
                || normalized.contains("cung cap key")
                || normalized.contains("key that")
                || normalized.contains("real api");
    }

    private String normalizeForMatch(String text) {
        return TextSanitizer.normalizeAccentInsensitive(text);
    }
}
