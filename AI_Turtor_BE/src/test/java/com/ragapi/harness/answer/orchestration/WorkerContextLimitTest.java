package com.ragapi.harness.answer.orchestration;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.ragapi.harness.answer.orchestration.CourseAnswerWorkerPipeline.WORKER_CONTEXT_MAX_CHARS;
import static com.ragapi.harness.answer.orchestration.CourseAnswerWorkerPipeline.limitWorkerContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The checked lesson a long quiz or the deep-study titles are written from is limited in size. The
 * cut must never fall inside a code or formula block or mid-line: a quiz written from half a code
 * sample asks about code the student never saw.
 */
class WorkerContextLimitTest {

    @Test
    void aCodeBlockAcrossTheLimitIsLeftOutWholeAndEveryEarlierBlockIsKept() {
        List<String> blocks = paragraphs(19);
        String code = "```python\n" + "for i in range(10):\n    if i % 2 == 0:\n        continue\n    print(i)\n".repeat(12) + "```";
        blocks.add(code);
        blocks.addAll(paragraphs(5));
        String lesson = String.join("\n\n", blocks);
        int codeStart = lesson.indexOf("```python");
        assertTrue(codeStart < WORKER_CONTEXT_MAX_CHARS && codeStart + code.length() > WORKER_CONTEXT_MAX_CHARS,
                "fixture: the code block crosses the limit");

        String kept = limitWorkerContext(lesson);

        assertTrue(lesson.startsWith(kept));
        assertTrue(kept.length() <= WORKER_CONTEXT_MAX_CHARS);
        assertEquals(0, fenceLines(kept, "```"), "no half code block");
        assertEquals(lesson.substring(0, codeStart).stripTrailing(), kept, "every block before the code is kept");
    }

    @Test
    void aFormulaBlockAcrossTheLimitIsNeverCutInside() {
        List<String> blocks = paragraphs(20);
        blocks.add("$$\n" + "a_{n+1} = a_n + d \\\\\n".repeat(60) + "$$");
        String lesson = String.join("\n\n", blocks);

        String kept = limitWorkerContext(lesson);

        assertTrue(kept.length() <= WORKER_CONTEXT_MAX_CHARS);
        assertEquals(0, fenceLines(kept, "$$") % 2, "a $$ block is whole or absent");
        assertTrue(lesson.startsWith(kept));
    }

    @Test
    void materialWithoutBlankLinesIsCutAtALineEnd() {
        StringBuilder material = new StringBuilder();
        for (int line = 1; material.length() < 12_000; line++) {
            material.append("Dòng ").append(line).append(": the continue statement skips the rest of the loop body.\n");
        }

        String kept = limitWorkerContext(material.toString());

        assertTrue(kept.length() <= WORKER_CONTEXT_MAX_CHARS);
        assertTrue(kept.length() > WORKER_CONTEXT_MAX_CHARS - 200, "no large part of the room is thrown away");
        assertEquals('\n', material.charAt(kept.length()), "the cut falls at a line end");
    }

    @Test
    void aFirstCodeBlockLargerThanTheLimitIsKeptWholeForTheProviderLayerToFit() {
        String code = "```java\n" + "System.out.println(\"continue\");\n".repeat(400) + "```";
        String lesson = code + "\n\nSau vòng lặp, chương trình chạy tiếp.";

        String kept = limitWorkerContext(lesson);

        assertEquals(code, kept);
    }

    @Test
    void shortTextIsUnchanged() {
        assertEquals("Lệnh break thoát vòng lặp.", limitWorkerContext("Lệnh break thoát vòng lặp."));
        assertEquals("(No course context was retrieved.)", limitWorkerContext("  "));
    }

    private static List<String> paragraphs(int count) {
        List<String> blocks = new ArrayList<>();
        for (int index = 1; index <= count; index++) {
            blocks.add("Đoạn " + index + ": " + "Lệnh continue bỏ qua phần còn lại của lần lặp. ".repeat(8).strip());
        }
        return blocks;
    }

    private static long fenceLines(String text, String fence) {
        return text.lines().map(String::strip).filter(line -> line.startsWith(fence)).count();
    }
}
