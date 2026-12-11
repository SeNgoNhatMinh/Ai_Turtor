package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.gateway.CourseAnswerModelGateway;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.util.MaterialTermCheck;
import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.harness.util.VietnameseOutputEnforcer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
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
        P0_SENTENCES.put("never_outside_knowledge", "Never answer such a question from outside knowledge.");
        P0_SENTENCES.put("no_outside_facts", "Do not use outside knowledge to answer facts that are not present in the context.");
        P0_SENTENCES.put("do_not_fill_gap", "Do not fill the gap with your own knowledge.");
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
                    String prompt = VietnameseOutputEnforcer.wrapPrompt(workerOnePrompt(mode, contextChars, history));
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

    /** H7: an exception from the checker returns covered=true with nothing unsupported. */
    @Test
    void groundingCheckFailureIsReadAsCovered() throws IOException {
        CourseAnswerModelGateway failing = mock(CourseAnswerModelGateway.class);
        when(failing.generateUtility(anyString())).thenThrow(new IllegalStateException("provider timeout"));
        CourseAnswerModelGateway malformed = mock(CourseAnswerModelGateway.class);
        when(malformed.generateUtility(anyString())).thenReturn("I think the answer is mostly fine.");

        var failed = new CourseAnswerGenerationService(failing)
                .verifyGrounding("Servlet do Oracle phát hành năm 2001.", "servlet là gì", "A servlet is a Java class.");
        var unreadable = new CourseAnswerGenerationService(malformed)
                .verifyGrounding("Servlet do Oracle phát hành năm 2001.", "servlet là gì", "A servlet is a Java class.");
        write("verifier-failure.tsv", List.of(
                "case\tcovered\tunsupported_count\traw",
                "provider_exception\t" + failed.covered() + "\t" + failed.unsupported().size() + "\t" + oneLine(failed.raw()),
                "unparseable_reply\t" + unreadable.covered() + "\t" + unreadable.unsupported().size() + "\t" + oneLine(unreadable.raw())));
    }

    /** H6/H12: which sentences flagged by the checker survive the lexical cross-check. */
    @Test
    void flaggedSentencesKeptByTheLexicalCrossCheck() throws IOException {
        String material = "A servlet is a Java class that runs inside a web container such as Tomcat. "
                + "The container calls init, service and destroy. Web applications are packaged as WAR files "
                + "and described by the deployment descriptor web.xml.";
        List<String> flagged = List.of(
                "Servlet được Sun Microsystems công bố năm 1997",
                "Servlet nhanh hơn CGI khoảng ba lần",
                "Mỗi servlet được tạo mới cho từng request",
                "Spring Boot tự động đăng ký servlet",
                "Container Tomcat hỗ trợ HTTP/3 mặc định");
        List<String> removed = MaterialTermCheck.stillUnsupported(flagged, material);
        List<String> rows = new ArrayList<>();
        rows.add("flagged_sentence\tremoved");
        flagged.forEach(sentence -> rows.add(sentence + "\t" + removed.contains(sentence)));
        write("lexical-cross-check.tsv", rows);
    }

    /** H12: questions whose topic the material does not teach, read by topicInMaterial. */
    @Test
    void topicInMaterialOnOutOfMaterialQuestions() throws IOException {
        String material = "A servlet is a Java class that runs inside a web container such as Tomcat. "
                + "The container calls init, service and destroy. Web applications are packaged as WAR files, "
                + "described by the deployment descriptor web.xml and deployed to the application server.";
        List<String> questions = List.of(
                "servlet là gì vậy?",
                "microservices là gì vậy",
                "microservices có ưu điểm gì so với web app",
                "Docker deploy web app thế nào",
                "Kubernetes quản lý container ra sao",
                "So sánh servlet với Spring MVC controller",
                "REST API trong servlet hoạt động thế nào");
        List<String> rows = new ArrayList<>();
        rows.add("question\ttopic_in_material");
        questions.forEach(q -> rows.add(q + "\t" + CourseAnswerPreparationService.topicInMaterial(q, material)));
        write("topic-in-material.tsv", rows);
        assertFalse(rows.isEmpty());
    }

    private static String workerOnePrompt(String mode, int contextChars, boolean history) {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AiWorkerOrchestrator orchestrator = mock(AiWorkerOrchestrator.class);
        when(orchestrator.executeParallel(anyMap(), any(Duration.class))).thenAnswer(invocation -> {
            Map<String, Supplier<String>> workers = invocation.getArgument(0);
            Map<String, AiWorkerResult<String>> results = new LinkedHashMap<>();
            workers.forEach((id, task) -> {
                try {
                    results.put(id, AiWorkerResult.success(task.get(), 0L));
                } catch (RuntimeException error) {
                    results.put(id, AiWorkerResult.failed("probe", 0L));
                }
            });
            return results;
        });
        when(generation.generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(), any(), anyBoolean()))
                .thenReturn("probe");
        var service = new CourseAnswerGenerationStageService(generation, new CourseAnswerPromptSections(),
                mock(CourseAnswerEvidenceService.class), mock(CanonicalTutorAnswerCacheService.class),
                mock(CourseAnswerResultService.class), mock(AiWorkerTraceService.class), orchestrator);
        String context = "A servlet is a Java class that runs inside a web container. ".repeat(200)
                .substring(0, contextChars);
        String learner = history
                ? "- Recent session history:\n" + "Student: servlet là gì\nTutor: Servlet là một lớp Java chạy trong web container.\n".repeat(6)
                : null;
        var request = CourseAnswerRequest.builder().question("Servlet là gì?").courseId("PRJ301")
                .classId("PRJ301-01").teachingMode(mode).learnerMemoryContext(learner).build();
        var prepared = new CourseAnswerPreparation(request, System.nanoTime(), request.question(), "PRJ301",
                request.question(), List.of(), context, Map.of(), "COURSE_MATERIAL", List.of("PRJ301 textbook"),
                0.9, true, true, false, null);
        try {
            service.generate(prepared);
        } catch (RuntimeException ignored) {
            // Only the prompt handed to Worker 1 is measured.
        }
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(generation, atLeastOnce()).generateWorker1GroundedAnswer(prompt.capture(), anyString(), anyString(),
                anyString(), any(), anyBoolean());
        return prompt.getAllValues().get(0);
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
