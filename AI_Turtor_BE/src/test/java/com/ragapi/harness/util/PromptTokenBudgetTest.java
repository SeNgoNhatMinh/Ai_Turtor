package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptTokenBudgetTest {

    @Test
    void leavesAPromptThatAlreadyFitsUntouched() {
        String prompt = """
                COURSE MATERIAL CONTEXT:
                Files store bytes.
                STUDENT QUESTION:
                Bài 3: Files
                """;

        assertEquals(prompt, PromptTokenBudget.fit(prompt, 5_000));
    }

    @Test
    void keepsTheChapterWhenTheInstructionBlockIsWhatOverflows() {
        String chapter = "Files store bytes on disk. " + "A stream reads one byte at a time. ".repeat(80);
        String prompt = "RULE ".repeat(12_000)
                + "\nCOURSE MATERIAL CONTEXT:\n"
                + chapter
                + "\nSTUDENT QUESTION:\nBài 3: Files";

        String fitted = PromptTokenBudget.fit(prompt, 5_000);

        assertTrue(fitted.length() <= 5_000 * PromptTokenBudget.CHARS_PER_TOKEN);
        assertTrue(fitted.contains(chapter));
        assertTrue(fitted.contains("Bài 3: Files"));
        assertTrue(fitted.indexOf("COURSE MATERIAL CONTEXT:") < fitted.indexOf("Files store bytes"));
    }

    @Test
    void keepsTheStudentQuestionWhenTheMaterialExcerptIsTooLong() {
        String prompt = "RULES\nCOURSE MATERIAL CONTEXT:\n"
                + "A".repeat(30_000)
                + "\nSTUDENT QUESTION:\nBài 3: Files";

        String fitted = PromptTokenBudget.fit(prompt, 5_000);

        assertTrue(fitted.length() <= 5_000 * PromptTokenBudget.CHARS_PER_TOKEN);
        assertTrue(PromptTokenBudget.estimateTokens(fitted) <= 5_000);
        assertTrue(fitted.contains("STUDENT QUESTION:"));
        assertTrue(fitted.contains("Bài 3: Files"));
        assertTrue(fitted.contains("COURSE MATERIAL CONTEXT:"));
        assertTrue(fitted.length() < prompt.length());
    }

    @Test
    void detectsAnInputThatExceedsTheProviderTokenLimit() {
        String error = "Request too large for model on tokens per minute (TPM): Limit 8000, Requested 9334";

        assertTrue(PromptTokenBudget.inputExceedsReportedLimit(error));
    }

    @Test
    void ignoresAnOutputTokenLimit() {
        String error = "Request too large on output tokens per minute (OTPM): Limit 1000, Requested 2048";

        assertFalse(PromptTokenBudget.inputExceedsReportedLimit(error));
    }

    @Test
    void shrinksARejectedPromptUsingTheReportedLimitAndKeepsTheQuestion() {
        String prompt = "COURSE MATERIAL CONTEXT:\n"
                + "B".repeat(20_000)
                + "\nSTUDENT QUESTION:\nFiles";
        String error = "Request too large for model on tokens per minute (TPM): Limit 8000, Requested 9334";

        String shorter = PromptTokenBudget.shrinkToReportedLimit(prompt, error);

        assertTrue(shorter.length() < prompt.length());
        assertTrue(shorter.contains("STUDENT QUESTION:"));
        assertTrue(shorter.endsWith("Files"));
    }

    private static String groundedPrompt(int materialChars, int formatChars) {
        return "You are a tutor.\n\n" + GroundingPromptRules.BLOCK
                + "\nLANGUAGE:\n" + "- Answer in Vietnamese.\n".repeat(20)
                + "\nSTRICT COURSE RAG RULES:\n" + "- Answer only from the context.\n".repeat(60)
                + "\nTEACHING STYLE:\n" + "- Use a friendly analogy.\n".repeat(80)
                + "\nPERSONALIZED TUTORING:\n" + "- Adapt to the student.\n".repeat(100)
                + "\nACTIVE PEDAGOGICAL DIRECTIVES:\n- No active teacher directive.\n"
                + "\nSTUDENT LEARNING CONTEXT:\n- No prior learner memory.\n"
                + "\nRESPONSE FORMAT:\n" + "- Start with ## Tóm tắt.\n".repeat(formatChars / 25)
                + "\nSCOPE:\ncourseId: PRJ301\n"
                + "\nCOURSE MATERIAL CONTEXT:\n" + "A servlet is a Java class.\n".repeat(materialChars / 27)
                + "\nSTUDENT QUESTION:\nServlet là gì?\n"
                + "\nMANDATORY VIETNAMESE OUTPUT (CRITICAL):\n- Dùng tiếng Việt có dấu.\n";
    }

    @Test
    void groundedPromptLosesTeachingStyleBeforeAnyMaterial() {
        String prompt = groundedPrompt(3_000, 1_000);
        String material = prompt.substring(prompt.indexOf("COURSE MATERIAL CONTEXT:"), prompt.indexOf("\nSTUDENT QUESTION:"));

        String fitted = PromptTokenBudget.fitChars(prompt, prompt.length() - 2_000);

        assertTrue(fitted.length() <= prompt.length() - 2_000);
        assertTrue(fitted.contains(GroundingPromptRules.BLOCK));
        assertTrue(fitted.contains(material));
        assertFalse(fitted.contains("IN-CONVERSATION") || fitted.contains("PERSONALIZED TUTORING:"));
        assertTrue(fitted.contains("STRICT COURSE RAG RULES:"));
    }

    @Test
    void groundedPromptKeepsItsRulesAndQuestionWhenMaterialMustShrink() {
        String prompt = groundedPrompt(12_000, 4_000);

        String fitted = PromptTokenBudget.fit(prompt, 5_000);

        assertTrue(fitted.length() <= 10_000);
        assertTrue(fitted.contains(GroundingPromptRules.BLOCK));
        assertTrue(fitted.endsWith("- Dùng tiếng Việt có dấu.\n"));
        assertTrue(fitted.contains("STUDENT QUESTION:\nServlet là gì?"));
        String material = fitted.substring(fitted.indexOf("COURSE MATERIAL CONTEXT:"), fitted.indexOf("\nSTUDENT QUESTION:"));
        assertTrue(material.length() >= PromptTokenBudget.CONTEXT_FLOOR_CHARS, "material: " + material.length());
        assertTrue(material.endsWith("[...]"));
    }

    @Test
    void groundedPromptIsRefusedRatherThanSentWithoutItsRules() {
        String prompt = groundedPrompt(2_000, 400);

        assertThrows(PromptBudgetExceededException.class,
                () -> PromptTokenBudget.fitChars(prompt, GroundingPromptRules.BLOCK.length() + 200));
        // A provider's "too large" reply cannot force the rules out either: the prompt comes back unchanged.
        String error = "Request too large for model on tokens per minute (TPM): Limit 100, Requested 9334";
        assertEquals(prompt, PromptTokenBudget.shrinkToReportedLimit(prompt, error));
    }

    /**
     * A grounding check that read only part of the material, the content or its instructions
     * could pass what it never saw: it is sent whole or refused, also after a provider's
     * "request too large" (the chain then tries the next provider).
     */
    @Test
    void aVerificationPromptIsNeverShortened() {
        String prompt = "<course_material>\n[E1] " + "Servlets run in Tomcat. ".repeat(900)
                + "\n</course_material>\n<tutor_content>\n[C1] Servlet chạy trong Tomcat.\n</tutor_content>\n\n"
                + GroundingPromptRules.verifierInstructions(true, java.util.List.of("C1"));

        assertTrue(PromptTokenBudget.isVerificationPrompt(prompt));
        assertThrows(PromptBudgetExceededException.class, () -> PromptTokenBudget.fit(prompt, 5_000, 3));
        assertEquals(prompt, PromptTokenBudget.shrinkToReportedLimit(prompt,
                "Request too large for model: Limit 6000, Requested 9000"));
        assertEquals(prompt, PromptTokenBudget.fit(prompt, 10_000, 3));
    }
}
