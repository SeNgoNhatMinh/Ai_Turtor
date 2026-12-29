package com.ragapi.harness.answer.generation;

import com.ragapi.harness.gateway.CourseAnswerModelGateway;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseAnswerGenerationServiceTest {

    @Test
    void promptDoesNotReconstructUnreadableVisualNotation() {
        CourseAnswerPromptSections sections = new CourseAnswerPromptSections();
        String lesson = sections.teachingStyleBlock(false, true, false, false, false);
        String answer = sections.teachingStyleBlock(false, false, false, false, false);

        assertTrue(lesson.contains("Never reconstruct a symbol from general knowledge"));
        assertTrue(answer.contains("Never reconstruct a symbol from general knowledge"));
        assertTrue(lesson.contains("Every table row must have the same number"));
    }

    @Test
    void remediationResponseFormatAgreesWithTheCompletionGuard() {
        String format = new CourseAnswerPromptSections().responseFormatBlock(
                false, false, false, true, false, false);

        assertTrue(format.contains("### Giải thích khái niệm (Conceptual Explanation)"));
        assertTrue(format.contains("### Minh họa trực quan (Visual Representation)"));
        assertFalse(format.contains("Never leave this heading empty. Do not open"));
    }

    @Test
    void completeRemediationFromWorkerOneDoesNotCallUtilityModelAgain() {
        CourseAnswerModelGateway model = mock(CourseAnswerModelGateway.class);
        String question = "Ôn lại sau câu trả lời chưa đúng. JDBC dùng để làm gì?";
        when(model.generateWorker1("prompt", question)).thenReturn("""
                ## 1. Chẩn đoán lỗi sai
                Em đã nhầm JDBC với giao diện trình duyệt.

                ## 2. Giảng lại dễ hiểu
                ### Giải thích khái niệm (Conceptual Explanation)
                JDBC giúp chương trình Java kết nối và làm việc với cơ sở dữ liệu.

                ### Minh họa trực quan (Visual Representation)
                Java → JDBC → cơ sở dữ liệu.
                """);
        CourseAnswerGenerationService service = new CourseAnswerGenerationService(model);

        String answer = service.generateWorker1GroundedAnswer(
                "prompt", question, "EXPLAIN_CONCEPT", "JDBC kết nối Java với cơ sở dữ liệu.", "", false);

        assertTrue(answer.contains("### Giải thích khái niệm (Conceptual Explanation)"));
        assertTrue(answer.contains("### Minh họa trực quan (Visual Representation)"));
        verify(model, never()).generateUtility(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void lessonTeachFillsAMissingCheckFromThePinnedChapter() {
        CourseAnswerModelGateway model = mock(CourseAnswerModelGateway.class);
        when(model.generate("prompt", "Bắt đầu bài 1: print và input"))
                .thenReturn("""
                        ## Giải thích
                        `print()` hiển thị dữ liệu ra màn hình để người học quan sát kết quả chương trình.

                        `input()` dừng chương trình để nhận dữ liệu do người dùng nhập từ bàn phím.

                        Hai câu lệnh giúp chương trình đầu tiên vừa đưa thông tin ra vừa nhận thông tin vào.

                        Dữ liệu nhận từ `input()` có thể được lưu vào biến để chương trình sử dụng ở bước tiếp theo.

                        ## Học chuyên sâu
                        - Dữ liệu trả về từ input

                        ## Bài tiếp theo
                        - Bài 2: biến và kiểu dữ liệu
                        """);
        when(model.generateUtility(contains("Create exactly one short Vietnamese multiple-choice"))).thenReturn("""
                ## Kiểm tra hiểu
                Câu hỏi: Lệnh nào nhận dữ liệu người dùng nhập?
                A. print()
                B. input()
                C. len()
                Đáp án: B
                Giải thích: input() nhận dữ liệu từ người dùng.
                """);
        CourseAnswerGenerationService service = new CourseAnswerGenerationService(model);

        String answer = service.generateGroundedAnswer(
                "prompt",
                "Bắt đầu bài 1: print và input",
                "LESSON_TEACH",
                "Tài liệu: print hiển thị dữ liệu; input nhận dữ liệu người dùng nhập.",
                "Bài 1: print và input\nBài 2: biến và kiểu dữ liệu"
        );

        assertTrue(answer.contains("## Giải thích"));
        assertTrue(answer.contains("## Kiểm tra hiểu"));
        assertTrue(answer.contains("Đáp án: B"));
        org.junit.jupiter.api.Assertions.assertFalse(answer.contains("## Bài tiếp theo"));
    }

    @Test
    void lessonTeachKeepsExistingUnderstandingCheckWithoutExtraGeneration() {
        CourseAnswerModelGateway model = mock(CourseAnswerModelGateway.class);
        when(model.generate("prompt", "Bắt đầu bài 1: print và input"))
                .thenReturn("""
                        ## Giải thích
                        `print()` hiển thị dữ liệu ra màn hình, còn `input()` nhận dữ liệu người dùng nhập.
                        Đây là hai thao tác nhập và xuất cơ bản trong một chương trình Python đầu tiên.
                        Người học có thể lưu dữ liệu nhận được vào biến và hiển thị lại bằng `print()`.
                        Cách kết hợp này tạo nên một tương tác đơn giản giữa chương trình và người dùng.

                        ## Kiểm tra hiểu
                        Câu hỏi: Hàm nào nhận dữ liệu nhập?
                        A. print()
                        B. input()
                        C. len()
                        Đáp án: B
                        Giải thích: `input()` nhận dữ liệu từ người dùng.
                        """);
        CourseAnswerGenerationService service = new CourseAnswerGenerationService(model);

        String answer = service.generateGroundedAnswer(
                "prompt",
                "Bắt đầu bài 1: print và input",
                "LESSON_TEACH",
                "Tài liệu: print hiển thị dữ liệu; input nhận dữ liệu người dùng nhập.",
                ""
        );

        assertTrue(answer.contains("## Kiểm tra hiểu"));
        verify(model, never()).generateUtility(contains("Create exactly one short Vietnamese multiple-choice"));
    }

    @Test
    void remediationGeneratesMissingConceptualAndVisualSections() {
        CourseAnswerModelGateway model = mock(CourseAnswerModelGateway.class);
        String question = """
                Ôn lại sau câu trả lời chưa đúng.
                Câu vừa làm: JDBC dùng để làm gì?
                """;
        when(model.generate("prompt", question)).thenReturn("""
                ## Giảng lại dễ hiểu
                JDBC giúp Java làm việc với cơ sở dữ liệu.
                """);
        when(model.generateUtility(contains("MISSING SECTION(S):"))).thenReturn("""
                ### Giải thích khái niệm (Conceptual Explanation)
                JDBC là giao diện giúp chương trình Java gửi thao tác đến cơ sở dữ liệu.

                ### Minh họa trực quan (Visual Representation)
                Java → JDBC API → Driver → Database
                """);
        when(model.generateUtility(contains("Paraphrase the question"))).thenReturn("""
                ## Kiểm tra hiểu
                Câu hỏi: JDBC giúp Java làm việc với thành phần nào?
                A. Cơ sở dữ liệu
                B. Trình duyệt
                C. Bàn phím
                Đáp án: A
                Giải thích: JDBC hỗ trợ kết nối và thao tác với cơ sở dữ liệu.
                """);
        CourseAnswerGenerationService service = new CourseAnswerGenerationService(model);

        String answer = service.generateGroundedAnswer(
                "prompt",
                question,
                "EXPLAIN_CONCEPT",
                "JDBC là API để Java kết nối và thao tác với cơ sở dữ liệu.",
                ""
        );

        assertTrue(answer.contains("### Giải thích khái niệm (Conceptual Explanation)"));
        assertTrue(answer.contains("### Minh họa trực quan (Visual Representation)"));
        assertTrue(answer.indexOf("### Giải thích khái niệm") < answer.indexOf("## Kiểm tra hiểu"));
        assertTrue(answer.indexOf("### Minh họa trực quan") < answer.indexOf("## Kiểm tra hiểu"));
    }

    @Test
    void remediationAddsParaphrasedCheckWhenTheReteachOmitsIt() {
        CourseAnswerModelGateway model = mock(CourseAnswerModelGateway.class);
        String question = """
                Ôn lại sau câu trả lời chưa đúng.
                Câu vừa làm: Vì sao tuple sắp xếp theo giá trị phải là (val, key)?
                """;
        when(model.generate("prompt", question)).thenReturn("""
                ## Giảng lại dễ hiểu
                Khi sort so sánh từ trái sang phải, value phải đứng trước.

                ### Minh họa trực quan (Visual Representation)
                `l.append((val, key))` đưa value lên đầu tuple.
                """);
        when(model.generateUtility(contains("Paraphrase the question"))).thenReturn("""
                ## Kiểm tra hiểu
                Câu hỏi: Muốn sort giảm dần theo value thì tuple phải xếp thế nào?
                A. (key, val)
                B. (val, key)
                C. chỉ có key
                Đáp án: B
                Giải thích: Phần tử đầu tiên được so sánh trước.
                """);
        CourseAnswerGenerationService service = new CourseAnswerGenerationService(model);

        String answer = service.generateGroundedAnswer(
                "prompt",
                question,
                "EXPLAIN_CONCEPT",
                "sort so sánh từ trái sang phải; append((val, key)) đưa value lên đầu.",
                ""
        );

        assertTrue(answer.contains("## Giảng lại dễ hiểu"));
        assertTrue(answer.contains("Muốn sort giảm dần theo value"));
        assertTrue(answer.contains("Đáp án: B"));
    }

    @org.junit.jupiter.api.Test
    void groundingVerdictIsReadFromTheModelJsonAndFailsOpen() {
        var verdict = CourseAnswerGenerationService.parseGroundingVerdict(
                "Here: {\"covered\": false, \"unsupported\": [\"Quarkus is fast.\", \"\"]}");
        assertTrue(!verdict.covered());
        assertTrue(verdict.unsupported().equals(java.util.List.of("Quarkus is fast.")));

        assertTrue(CourseAnswerGenerationService.parseGroundingVerdict("no json").covered());
        assertTrue(CourseAnswerGenerationService.parseGroundingVerdict("{\"unsupported\": []}").covered());
        assertTrue(CourseAnswerGenerationService.parseGroundingVerdict(null).covered());
    }

    @org.junit.jupiter.api.Test
    void aVerdictCutOffByTheOutputLimitIsStillRead() {
        var verdict = CourseAnswerGenerationService.parseGroundingVerdict(
                "{\n  \"covered\": false,\n  \"unsupported\": [\n    \"Kiến trúc microservices là một\",\n    \"Tự chịu lỗi: Khi một dịch vụ gặp sự cố, các dịch vụ còn");
        assertTrue(!verdict.covered());
        assertTrue(verdict.unsupported().equals(java.util.List.of("Kiến trúc microservices là một")));
    }
}
