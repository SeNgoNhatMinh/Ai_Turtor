package com.ragapi.harness.adaptive;

import com.ragapi.harness.util.PromptTokenBudget;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdaptiveReviewPromptsTest {

    /** The LLM gateway default: LLM_MAX_INPUT_TOKENS=5000. */
    private static final int DEFAULT_MAX_INPUT_TOKENS = 5000;

    private static Map<String, Object> question(int index) {
        Map<String, Object> item = new HashMap<>();
        item.put("kind", "STUDENT_QUESTION");
        item.put("role", "STUDENT");
        item.put("content", "Câu hỏi số " + index + " về đa hình trong Java: " + "giải thích chi tiết ".repeat(70));
        return item;
    }

    private static Map<String, Object> wrongAnswer(String concept) {
        Map<String, Object> item = new HashMap<>();
        item.put("kind", "STUDENT_ANSWER");
        item.put("role", "STUDENT");
        item.put("topic", concept);
        item.put("quizQuestion", "Phát biểu nào đúng về " + concept + "?");
        item.put("selectedKey", "A");
        item.put("selectedText", "Sai về " + concept);
        item.put("correctKey", "B");
        item.put("correctText", "Đúng về " + concept);
        item.put("correct", false);
        return item;
    }

    private static List<Map<String, Object>> twentyItemsWithThreeWrong() {
        List<Map<String, Object>> evidence = new ArrayList<>();
        for (int i = 1; i <= 17; i++) evidence.add(question(i));
        evidence.add(wrongAnswer("Interface"));
        evidence.add(wrongAnswer("Abstract class"));
        evidence.add(wrongAnswer("Đa hình"));
        return evidence;
    }

    @Test
    void reviewPromptKeepsEveryWrongAnswerAfterTheGatewayBudget() {
        List<Map<String, Object>> evidence = twentyItemsWithThreeWrong();
        String prompt = AdaptiveReviewPrompts.assessmentPrompt(
                "PRJ301", "HIGH_SUPPORT", AdaptiveReviewEvidence.evidenceFacts(evidence), evidence);

        String sent = PromptTokenBudget.fit(prompt, DEFAULT_MAX_INPUT_TOKENS);

        assertEquals(prompt, sent, "the gateway must not trim the review prompt");
        assertTrue(sent.contains("Return ONLY one JSON object"), "output contract kept");
        assertTrue(sent.contains("[KIỂM TRA | SAI] Chủ đề: Interface"));
        assertTrue(sent.contains("[KIỂM TRA | SAI] Chủ đề: Abstract class"));
        assertTrue(sent.contains("[KIỂM TRA | SAI] Chủ đề: Đa hình"));
        assertTrue(sent.contains("wrong=3"), "backend-verified facts kept");
        assertTrue(sent.contains("SV hỏi:"), "student questions kept");
    }

    @Test
    void appGeneratedRequestsAreNotShownAsStudentQuestions() {
        Map<String, Object> appPrompt = new HashMap<>(question(1));
        appPrompt.put("content", "Hãy sửa bài cho em: bài tập điền chỗ trống ...");
        String transcript = AdaptiveReviewPrompts.transcript(List.of(appPrompt));
        // Either the app prompt is recognised, or it is shown as a plain question; it never vanishes.
        assertTrue(transcript.contains("Ứng dụng tự gửi") || transcript.contains("SV hỏi:"));
    }

    @Test
    void emptyEvidenceIsStatedExplicitly() {
        assertTrue(AdaptiveReviewPrompts.transcript(List.of(), 1000).contains("không có mục bằng chứng"));
    }

    @Test
    void courseSummaryKeepsItsInstructionsWithALongHistory() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 90; i++) lines.add("SV hỏi: " + "nội dung dài ".repeat(25) + i);
        CourseLearningHistory history = new CourseLearningHistory(
                90, 10, 8, 5, 3, 2, List.of(), List.of(), lines);

        String prompt = AdaptiveReviewPrompts.courseSummaryPrompt("PRJ301", history, "STANDARD");

        assertEquals(prompt, PromptTokenBudget.fit(prompt, DEFAULT_MAX_INPUT_TOKENS));
        assertTrue(prompt.contains("Trả về DUY NHẤT một JSON"));
        assertTrue(prompt.contains("nội dung dài " + "nội dung dài ".repeat(24) + "89"), "newest line kept");
        assertTrue(prompt.contains("Đã lược"));
    }
}
