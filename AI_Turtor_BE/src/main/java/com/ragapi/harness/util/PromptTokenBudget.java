package com.ragapi.harness.util;

import lombok.extern.slf4j.Slf4j;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps one chat request inside a provider token budget.
 * Groq's on-demand tier rejects a request whose size exceeds the whole
 * tokens-per-minute limit, and the student then receives no lesson.
 *
 * A material-grounded prompt (one that carries {@link GroundingPromptRules#HEADER}) is shortened by
 * priority: teaching-style guidance first, then the lesson-format and detailed material rules (down to
 * a floor each), then course material down to a floor, then to a minimum. The grounding rules, the student
 * question and everything after it are never shortened; when they do not fit, the request is refused
 * with {@link PromptBudgetExceededException} rather than sent without them.
 *
 * A grounding verification prompt (one that carries {@link GroundingPromptRules#VERIFIER_MARKER}) is
 * never shortened at all: a check that read only part of the material, the content or its
 * instructions could pass what it never saw, so one that does not fit is refused.
 */
@Slf4j
public final class PromptTokenBudget {

    /** Conservative for Vietnamese and code: one token per two characters. */
    static final int CHARS_PER_TOKEN = 2;

    private static final int SECTION_FLOOR_CHARS = 400;
    private static final Pattern LIMIT_THEN_REQUESTED = Pattern.compile(
            "limit\\s+(\\d+)\\D{0,40}requested\\s+(\\d+)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern REQUESTED_THEN_LIMIT = Pattern.compile(
            "requested\\s+(\\d+)\\D{0,40}limit\\s+(\\d+)",
            Pattern.CASE_INSENSITIVE
    );
    /** Optional tutor notes. The textbook excerpt is not in this list. */
    private static final String[] TRIMMABLE_SECTIONS = {
            "ACTIVE PEDAGOGICAL DIRECTIVES:",
            "STUDENT LEARNING CONTEXT:"
    };
    /** Teaching-style guidance (P3): removed whole, in this order, before any course material is cut. */
    private static final String[] OPTIONAL_SECTIONS = {
            "IN-CONVERSATION ADAPTATION:",
            "CHATGPT-LIKE READABILITY:",
            "PERSONALIZED TUTORING:",
            "TEACHING STYLE:",
            "LANGUAGE:",
            "STUDENT LEARNING CONTEXT:",
            "ACTIVE PEDAGOGICAL DIRECTIVES:"
    };
    /** Lesson-format and detailed material rules (P1): shortened, only as far as needed, before any material is cut. */
    private static final String[] SHRINKABLE_RULE_SECTIONS = {
            "RESPONSE FORMAT:",
            "STRICT COURSE RAG RULES:"
    };
    /** Course material kept before it is cut further, to {@link #CONTEXT_MIN_CHARS}. */
    static final int CONTEXT_FLOOR_CHARS = 3_000;
    /** Less course material than this is not worth a grounded answer: the request is refused instead. */
    static final int CONTEXT_MIN_CHARS = 600;
    private static final String CUT_MARK = "\n[...]";
    private static final String CONTEXT_HEADER = "COURSE MATERIAL CONTEXT:";
    private static final String[] SECTION_END_MARKERS = {
            "\nLANGUAGE:",
            "\nSTRICT COURSE RAG RULES:",
            "\nTEACHING STYLE:",
            "\nPERSONALIZED TUTORING:",
            "\nIN-CONVERSATION ADAPTATION:",
            "\nCHATGPT-LIKE READABILITY:",
            "\nSTUDENT QUESTION:",
            "\nSTUDENT LESSON:",
            "\nCOURSE MATERIAL CONTEXT:",
            "\nACTIVE PEDAGOGICAL DIRECTIVES:",
            "\nSTUDENT LEARNING CONTEXT:",
            "\nSOURCE MATERIAL IDS:",
            "\nRESPONSE FORMAT:",
            "\nSCOPE:",
            "\nWORKER-",
            "\nMANDATORY "
    };

    private PromptTokenBudget() {
    }

    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return (text.length() + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN;
    }

    public static String fit(String prompt, int maxInputTokens) {
        return fit(prompt, maxInputTokens, CHARS_PER_TOKEN);
    }

    /**
     * @param charsPerToken characters counted as one token; keep it conservative until it is
     *                      calibrated from the provider usage that OpenRouterChatService logs
     */
    public static String fit(String prompt, int maxInputTokens, int charsPerToken) {
        if (prompt == null || maxInputTokens <= 0) {
            return prompt;
        }
        return fitChars(prompt, Math.max(1, maxInputTokens) * Math.max(1, charsPerToken));
    }

    /**
     * As {@link #fit(String, int, int)} with a fractional ratio: the character budget is
     * {@code floor(maxInputTokens * charsPerToken)}, so a whole ratio gives the same budget.
     */
    public static String fit(String prompt, int maxInputTokens, double charsPerToken) {
        if (prompt == null || maxInputTokens <= 0) {
            return prompt;
        }
        double ratio = Math.max(1.0d, charsPerToken);
        return fitChars(prompt, (int) Math.max(1, Math.floor(Math.max(1, maxInputTokens) * ratio)));
    }

    /**
     * The provider's own "Limit" and "Requested" counts from an oversize error, as
     * {@code {limit, requested}}; null when the error does not carry both.
     */
    public static int[] reportedLimitAndRequested(String errorText) {
        int[] parsed = parseLimitRequested(errorText);
        return parsed == null ? null : parsed.clone();
    }

    /** True for a material-grounded answer prompt, whose grounding rules must survive any fitting. */
    public static boolean isGroundedPrompt(String prompt) {
        return prompt != null && prompt.contains(GroundingPromptRules.HEADER);
    }

    /** True for a grounding verification prompt, which is sent whole or not at all. */
    public static boolean isVerificationPrompt(String prompt) {
        return prompt != null && prompt.contains(GroundingPromptRules.VERIFIER_MARKER);
    }

    /**
     * True when the provider rejected the request because the input itself is
     * larger than its token limit. Output-token limits are a different failure.
     */
    public static boolean inputExceedsReportedLimit(String errorText) {
        if (errorText == null || errorText.isBlank()) {
            return false;
        }
        String text = errorText.toLowerCase(Locale.ROOT);
        if (text.contains("output token") || text.contains("otpm")) {
            return false;
        }
        if (!text.contains("request too large") && !text.contains("tokens per minute")) {
            return false;
        }
        int[] limitRequested = parseLimitRequested(errorText);
        return limitRequested != null && limitRequested[1] > limitRequested[0];
    }

    /** Shorten a rejected prompt using the provider's own Limit and Requested counts. */
    public static String shrinkToReportedLimit(String prompt, String errorText) {
        if (prompt == null || prompt.isEmpty()) {
            return prompt;
        }
        int[] limitRequested = parseLimitRequested(errorText);
        int targetChars;
        if (limitRequested == null || limitRequested[1] <= 0) {
            targetChars = Math.max(800, prompt.length() * 3 / 4);
        } else {
            int limit = limitRequested[0];
            int requested = limitRequested[1];
            targetChars = (int) Math.floor(prompt.length() * (limit * 0.75d) / requested);
            targetChars = Math.max(800, targetChars);
        }
        if (targetChars >= prompt.length()) {
            targetChars = Math.max(800, prompt.length() * 3 / 4);
        }
        try {
            return fitChars(prompt, targetChars);
        } catch (PromptBudgetExceededException tooLarge) {
            // Unchanged: the chain then treats this provider as failed and tries the next one.
            return prompt;
        }
    }

    static String fitChars(String prompt, int maxChars) {
        if (prompt.length() <= maxChars) {
            return prompt;
        }
        if (isVerificationPrompt(prompt)) {
            log.warn("Grounding verification prompt does not fit the input budget ({} > {} chars); not sending it shortened",
                    prompt.length(), maxChars);
            throw new PromptBudgetExceededException(prompt.length(), prompt.length(), maxChars);
        }
        if (isGroundedPrompt(prompt)) {
            return fitGrounded(prompt, maxChars);
        }
        String fitted = prompt;
        for (String header : TRIMMABLE_SECTIONS) {
            if (fitted.length() <= maxChars) {
                return fitted;
            }
            fitted = shrinkSection(fitted, header, maxChars);
        }
        if (fitted.length() <= maxChars) {
            return fitted;
        }
        return keepLesson(fitted, maxChars);
    }

    private static String fitGrounded(String prompt, int maxChars) {
        String fitted = fitGroundedSteps(prompt, maxChars);
        if (fitted.length() != prompt.length()) {
            log.info("Grounded prompt fitted: chars {} -> {} (limit {}), course material chars {} -> {}",
                    prompt.length(), fitted.length(), maxChars, materialChars(prompt), materialChars(fitted));
        }
        return fitted;
    }

    private static String fitGroundedSteps(String prompt, int maxChars) {
        String fitted = prompt;
        for (String header : TRIMMABLE_SECTIONS) {
            if (fitted.length() <= maxChars) return fitted;
            fitted = shrinkSection(fitted, header, maxChars);
        }
        for (String header : OPTIONAL_SECTIONS) {
            if (fitted.length() <= maxChars) return fitted;
            fitted = removeSection(fitted, header);
        }
        // The material outranks the detailed format rules: without it Worker 1 can only refuse
        // (measured 2026-12-11: "Servlet là gì?" got 3,006 of 7,982 material characters and refused).
        for (String header : SHRINKABLE_RULE_SECTIONS) {
            if (fitted.length() <= maxChars) return fitted;
            fitted = shrinkSection(fitted, header, maxChars);
        }
        if (fitted.length() <= maxChars) return fitted;
        fitted = shrinkContext(fitted, maxChars, CONTEXT_FLOOR_CHARS);
        if (fitted.length() <= maxChars) return fitted;
        fitted = shrinkContext(fitted, maxChars, CONTEXT_MIN_CHARS);
        if (fitted.length() <= maxChars) return fitted;
        throw new PromptBudgetExceededException(prompt.length(), fitted.length(), maxChars);
    }

    /** The COURSE MATERIAL CONTEXT body of a prompt (up to the student question), or "" when it has none. */
    public static String materialBody(String prompt) {
        if (prompt == null) {
            return "";
        }
        int questionAt = questionStart(prompt);
        int end = questionAt >= 0 ? questionAt : prompt.length();
        int contextAt = prompt.lastIndexOf(CONTEXT_HEADER, end);
        return contextAt < 0 ? "" : prompt.substring(contextAt + CONTEXT_HEADER.length(), end).strip();
    }

    /** True when the course material in a prompt was shortened to fit a token budget. */
    public static boolean materialShortened(String prompt) {
        return materialBody(prompt).endsWith(CUT_MARK.strip());
    }

    /** Length of the COURSE MATERIAL CONTEXT body (up to the student question). */
    static int materialChars(String prompt) {
        int questionAt = questionStart(prompt);
        int end = questionAt >= 0 ? questionAt : prompt.length();
        int contextAt = prompt.lastIndexOf(CONTEXT_HEADER, end);
        return contextAt < 0 ? 0 : end - contextAt - CONTEXT_HEADER.length();
    }

    /** Removes one instruction section (header and body) that sits before the course material. */
    private static String removeSection(String prompt, String header) {
        int limit = materialStart(prompt);
        int headerAt = prompt.indexOf("\n" + header);
        if (headerAt < 0 || headerAt >= limit) {
            return prompt;
        }
        int end = sectionEnd(prompt, headerAt + 1 + header.length());
        return prompt.substring(0, headerAt) + prompt.substring(end);
    }

    /** Shortens COURSE MATERIAL CONTEXT from its end, keeping at least {@code floor} characters. */
    private static String shrinkContext(String prompt, int maxChars, int floor) {
        int questionAt = questionStart(prompt);
        int end = questionAt >= 0 ? questionAt : prompt.length();
        int contextAt = prompt.lastIndexOf(CONTEXT_HEADER, end);
        if (contextAt < 0) {
            return prompt;
        }
        int bodyStart = contextAt + CONTEXT_HEADER.length();
        String body = prompt.substring(bodyStart, end);
        int overflow = prompt.length() - maxChars + CUT_MARK.length();
        int removable = body.length() - floor;
        if (overflow <= 0 || removable <= 0) {
            return prompt;
        }
        String kept = body.substring(0, body.length() - Math.min(removable, overflow));
        int lineEnd = kept.lastIndexOf('\n');
        if (lineEnd > kept.length() - 300 && lineEnd > floor) {
            kept = kept.substring(0, lineEnd);
        }
        return prompt.substring(0, bodyStart) + kept.stripTrailing() + CUT_MARK + prompt.substring(end);
    }

    private static int materialStart(String prompt) {
        int questionAt = questionStart(prompt);
        int contextAt = prompt.lastIndexOf(CONTEXT_HEADER, questionAt >= 0 ? questionAt : prompt.length());
        return contextAt >= 0 ? contextAt : questionAt >= 0 ? questionAt : prompt.length();
    }

    /**
     * The textbook excerpt and the student question stay. The long instruction
     * preamble is what shrinks, because cutting the chapter makes a shallow answer.
     */
    private static String keepLesson(String prompt, int maxChars) {
        int questionAt = questionStart(prompt);
        String question = questionAt >= 0 ? prompt.substring(questionAt) : "";
        int contextAt = prompt.lastIndexOf(CONTEXT_HEADER);
        if (contextAt >= 0 && (questionAt < 0 || contextAt < questionAt)) {
            int contextEnd = questionAt > contextAt ? questionAt : prompt.length();
            String context = prompt.substring(contextAt, contextEnd);
            String lesson = context + question;
            if (lesson.length() >= maxChars) {
                return fitProtectedLesson(context, question, maxChars);
            }
            int instructionRoom = maxChars - lesson.length();
            String instructions = prompt.substring(0, contextAt);
            if (instructions.length() > instructionRoom) {
                instructions = instructions.substring(0, Math.max(0, instructionRoom)).stripTrailing();
            }
            return instructions + lesson;
        }
        if (question.length() >= maxChars) {
            return question.substring(0, maxChars);
        }
        int headBudget = maxChars - question.length();
        String head = questionAt > 0 ? prompt.substring(0, questionAt) : prompt;
        if (head.length() > headBudget) {
            head = head.substring(Math.max(0, head.length() - headBudget));
        }
        return head + question;
    }

    private static String fitProtectedLesson(String context, String question, int maxChars) {
        if (question.length() >= maxChars) {
            return question.substring(question.length() - maxChars);
        }
        int contextRoom = maxChars - question.length();
        String keptContext = context.length() <= contextRoom
                ? context
                : context.substring(0, contextRoom).stripTrailing();
        return keptContext + question;
    }

    private static int questionStart(String prompt) {
        int questionAt = prompt.lastIndexOf("\nSTUDENT QUESTION:");
        int lessonAt = prompt.lastIndexOf("\nSTUDENT LESSON:");
        if (questionAt < 0) {
            return lessonAt;
        }
        if (lessonAt < 0) {
            return questionAt;
        }
        return Math.max(questionAt, lessonAt);
    }

    private static String shrinkSection(String prompt, String header, int maxChars) {
        String current = prompt;
        while (current.length() > maxChars) {
            int headerAt = current.indexOf(header);
            if (headerAt < 0) {
                break;
            }
            int bodyStart = headerAt + header.length();
            int bodyEnd = sectionEnd(current, bodyStart);
            String body = current.substring(bodyStart, bodyEnd);
            int removable = Math.max(0, body.length() - SECTION_FLOOR_CHARS);
            int overflow = current.length() - maxChars;
            if (removable == 0 || overflow <= 0) {
                break;
            }
            int cut = Math.min(removable, overflow);
            String kept = body.substring(0, body.length() - cut).stripTrailing();
            if (cut >= 24) {
                kept = kept + "\n[...]";
            }
            String next = current.substring(0, bodyStart) + kept + current.substring(bodyEnd);
            if (next.length() >= current.length()) {
                break;
            }
            current = next;
        }
        return current;
    }

    private static int sectionEnd(String prompt, int bodyStart) {
        int end = prompt.length();
        for (String marker : SECTION_END_MARKERS) {
            int at = prompt.indexOf(marker, bodyStart);
            if (at >= bodyStart && at < end) {
                end = at;
            }
        }
        return end;
    }

    private static int[] parseLimitRequested(String errorText) {
        if (errorText == null) {
            return null;
        }
        Matcher limitFirst = LIMIT_THEN_REQUESTED.matcher(errorText);
        if (limitFirst.find()) {
            return new int[] {Integer.parseInt(limitFirst.group(1)), Integer.parseInt(limitFirst.group(2))};
        }
        Matcher requestedFirst = REQUESTED_THEN_LIMIT.matcher(errorText);
        if (requestedFirst.find()) {
            return new int[] {Integer.parseInt(requestedFirst.group(2)), Integer.parseInt(requestedFirst.group(1))};
        }
        return null;
    }
}
