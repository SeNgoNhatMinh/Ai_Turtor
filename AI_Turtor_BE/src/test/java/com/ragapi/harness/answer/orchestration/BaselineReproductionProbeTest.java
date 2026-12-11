package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.grounding.verification.ContentSegmenter;
import com.ragapi.harness.answer.grounding.verification.EvidenceSnapshot;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict;
import com.ragapi.harness.answer.grounding.verification.VerificationPrompt;
import com.ragapi.harness.answer.grounding.verification.VerificationRequest;
import com.ragapi.harness.gateway.CourseAnswerModelGateway;
import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.harness.util.VietnameseOutputEnforcer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Phase 1 baseline: reproduces root-cause hypotheses on the current code without any model call.
 * It records what the code does today; it does not assert what it should do.
 *
 * Off by default. Run:
 *   mvn -o -q test -Deval.probes=true -Dtest=BaselineReproductionProbeTest
 * Results: target/eval-probes/*.tsv
 */
@EnabledIfSystemProperty(named = "eval.probes", matches = "true")
class BaselineReproductionProbeTest {

    private static final Path OUT = Path.of("target", "eval-probes");
    private static final int DEFAULT_MAX_INPUT_TOKENS = 5000;

    /** Anti-hallucination, refusal and security sentences of the Worker 1 prompt. */
    private static final Map<String, String> P0_SENTENCES = new LinkedHashMap<>();

    static {
        P0_SENTENCES.put("not_in_material_marker", "reply with exactly [[NOT_IN_MATERIAL]] and nothing else");
        P0_SENTENCES.put("never_outside_knowledge", "Never answer such a question");
        P0_SENTENCES.put("no_outside_facts", "Do not use outside knowledge to answer facts that are not present in the context");
        P0_SENTENCES.put("partial_not_filled", "Never fill that part from your own knowledge.");
        P0_SENTENCES.put("no_private_details", "Do not reveal or infer private project implementation details");
        P0_SENTENCES.put("response_format", "RESPONSE FORMAT:");
        P0_SENTENCES.put("student_question", "STUDENT QUESTION:");
    }

    @Test
    void workerOnePromptUnderTheDefaultTokenBudget() throws IOException {
        List<String> rows = new ArrayList<>();
        rows.add(String.join("\t", "teaching_mode", "history", "context_chars", "prompt_chars",
                "budget_chars", "instruction_chars", "instruction_chars_kept", String.join("\t", P0_SENTENCES.keySet())));
        for (String mode : List.of("EXPLAIN_CONCEPT", "LESSON_TEACH")) {
            for (boolean history : List.of(false, true)) {
                for (int contextChars : List.of(2000, 4000, 6000, 8000)) {
                    String prompt = VietnameseOutputEnforcer.wrapPrompt(WorkerOnePromptFixture.build(mode, contextChars, history));
                    String fitted = PromptTokenBudget.fit(prompt, DEFAULT_MAX_INPUT_TOKENS);
                    int instructions = prompt.indexOf("COURSE MATERIAL CONTEXT:");
                    int kept = fitted.indexOf("COURSE MATERIAL CONTEXT:");
                    StringBuilder row = new StringBuilder(String.join("\t", mode, String.valueOf(history),
                            String.valueOf(contextChars), String.valueOf(prompt.length()),
                            String.valueOf(DEFAULT_MAX_INPUT_TOKENS * 2), String.valueOf(instructions),
                            String.valueOf(kept)));
                    for (String sentence : P0_SENTENCES.values()) {
                        assertTrue(prompt.contains(sentence), "prompt template changed: " + sentence);
                        row.append('\t').append(fitted.contains(sentence) ? "kept" : "CUT");
                    }
                    rows.add(row.toString());
                }
            }
        }
        write("prompt-budget.tsv", rows);
    }

    /** H7 (fixed in phase 3, strict since 3.1): a failing or unreadable check, after its retry, is invalid. */
    @Test
    void groundingCheckFailureIsReadAsFailed() throws IOException {
        CourseAnswerModelGateway failing = mock(CourseAnswerModelGateway.class);
        when(failing.generateGroundedUtility(anyString())).thenThrow(new IllegalStateException("provider timeout"));
        CourseAnswerModelGateway malformed = mock(CourseAnswerModelGateway.class);
        when(malformed.generateGroundedUtility(anyString())).thenReturn("I think the answer is mostly fine.");
        CourseAnswerModelGateway truncated = mock(CourseAnswerModelGateway.class);
        when(truncated.generateGroundedUtility(anyString())).thenReturn("{\"covered\": true, \"units\": {");

        List<String> rows = new ArrayList<>();
        rows.add("case\tvalid\tproblem");
        for (var entry : Map.of("provider_exception", failing, "unparseable_reply", malformed,
                "truncated_reply", truncated).entrySet()) {
            UnitVerdict verdict = new CourseAnswerGenerationService(entry.getValue()).verifyUnits(servletCheck());
            rows.add(entry.getKey() + "\t" + verdict.valid() + "\t" + oneLine(verdict.problem()));
        }
        write("verifier-failure.tsv", rows);
    }

    /**
     * Phase 3.1 verification overhead: prompt and reply size of the unit-id check for lessons of
     * growing length against the largest material one check reads. H6 (the lexical cross-check
     * that kept flagged sentences) was removed in phase 3.1, so its probe is gone.
     */
    @Test
    void unitVerificationPromptSize() throws IOException {
        String material = WorkerOnePromptFixture.material(CourseAnswerGenerationService.VERIFY_CONTEXT_CHARS);
        List<String> rows = new ArrayList<>();
        rows.add("lesson_chars\tunits\tparts\tprompt_chars_first_part\tall_supported_reply_chars");
        for (int sentences : List.of(10, 25, 50)) {
            String lesson = "Servlet kế thừa HttpServlet và ghi đè doGet hoặc doPost để xử lý yêu cầu. ".repeat(sentences).strip();
            var units = new ContentSegmenter().lesson(lesson).units();
            var parts = GroundingReview.parts(units, CourseAnswerGenerationService.VERIFY_ANSWER_CHARS);
            var request = new VerificationRequest("servlet là gì", EvidenceSnapshot.of(material), parts.get(0), true);
            String prompt = VerificationPrompt.build(request);
            String reply = com.ragapi.harness.answer.grounding.verification.VerdictStubs.allSupportedJson(prompt);
            rows.add(lesson.length() + "\t" + units.size() + "\t" + parts.size() + "\t" + prompt.length()
                    + "\t" + reply.length());
        }
        write("verification-overhead.tsv", rows);
    }

    private static VerificationRequest servletCheck() {
        return new VerificationRequest("servlet là gì", EvidenceSnapshot.of("A servlet is a Java class."),
                new ContentSegmenter().lesson("Servlet do Oracle phát hành năm 2001.").units(), true);
    }

    private static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ");
    }

    private static void write(String name, List<String> rows) throws IOException {
        Files.createDirectories(OUT);
        Files.write(OUT.resolve(name), rows, StandardCharsets.UTF_8);
        rows.forEach(row -> System.out.println("PROBE " + name + " | " + row));
    }
}
