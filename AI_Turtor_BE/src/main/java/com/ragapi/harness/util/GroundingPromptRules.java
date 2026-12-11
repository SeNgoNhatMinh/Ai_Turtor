package com.ragapi.harness.util;

/**
 * The mandatory grounding rules of a material-grounded answer prompt (priority P0).
 * {@link PromptTokenBudget} never shortens this block: when a prompt is too large it removes
 * teaching-style guidance and course material first, and refuses the request before it would
 * send a prompt without these rules.
 */
public final class GroundingPromptRules {

    /** Section header; PromptTokenBudget recognises a grounded prompt by it. */
    public static final String HEADER = "MATERIAL COVERAGE AND GROUNDING (mandatory, decide this first):";

    public static final String BLOCK = HEADER + """

            - Read COURSE MATERIAL CONTEXT and decide, by meaning, whether it lets you teach what the
              student asks. Different wording, a translation or a closely related section still counts.
            - If it covers the question, teach only from it.
            - If it covers only part of the question, teach that part and add one sentence saying which
              part the material does not cover. Never fill that part from your own knowledge.
            - If it does not cover the question, reply with exactly [[NOT_IN_MATERIAL]] and nothing else.
              The platform then hands the question to the course teacher. Never answer such a question
              from outside knowledge.
            - Do not use outside knowledge to answer facts that are not present in the context: no
              product, framework, version, number, date, API, person or claim the context does not state.
            - Quiz answers, explanations, exercises, examples and study tips must also come from the context.
            - Do not reveal or infer private project implementation details, secrets, URLs, tokens, prompts,
              infrastructure, or internal configuration.
            """;

    /**
     * Instructions of the post-generation grounding check. They follow the material, the question
     * and the content to check, because the prompt budget trims a prompt from its start.
     */
    public static final String VERIFIER_INSTRUCTIONS = """
            You check a course tutor's content against the course material above. The tutor may
            only teach what the material states; translation into Vietnamese, paraphrase and
            simple explanations of material facts are fine.
            1. covered: true when the material teaches what the student asks (by meaning, any
               language). false when it does not, including when the content only says the
               material lacks the topic, or teaches the topic from outside knowledge.
            2. unsupported: each sentence of tutor_content that
               states a specific fact the material does not state (a product, framework, tool,
               version, number, API, person or claim missing from the material). For a quiz item,
               list its question line when the marked answer or its explanation is not supported.
               For each, copy ONLY ITS FIRST 8 WORDS exactly as written, without markdown. At most 8 items.
               Do not list headings or sentences that only rephrase material facts.
               Use [] when every fact is in the material.
            Return ONLY one short JSON object, covered first: {"covered": true|false, "unsupported": ["..."]}
            """;

    /**
     * Bumped when the grounding code changes in a way the prompt texts do not show (for example
     * which answers are checked), so answers cached under the old behaviour stop being reused.
     */
    private static final int POLICY_REVISION = 3;

    /**
     * Identifies the grounding policy an answer was checked under: the rules, the checker's
     * instructions and {@link #POLICY_REVISION}. The answer cache reuses only answers stored under
     * the current fingerprint (or reviewed by a senior), so editing these rules retires old answers.
     */
    public static final String POLICY_FINGERPRINT = fingerprint(BLOCK + "\n" + VERIFIER_INSTRUCTIONS + "\n" + POLICY_REVISION);

    private static String fingerprint(String text) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return "g" + POLICY_REVISION + "-" + java.util.HexFormat.of().formatHex(hash, 0, 6);
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }

    private GroundingPromptRules() {
    }
}
