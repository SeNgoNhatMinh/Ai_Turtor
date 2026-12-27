package com.ragapi.harness.answer.orchestration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerQuizMarkdownNormalizerTest {

    @Test
    void keepsValidItemsWhenOneWorkerItemIsMalformed() {
        String workerOutput = """
                Q1.
                What does photosynthesis convert?
                A. Light energy into chemical energy
                B. Chemical energy into light energy
                C. Water into rock
                D. Heat into gravity
                Đáp án đúng: A
                Giải thích: It stores light energy as chemical energy.

                Q2.
                This item has no answer key.
                A. First
                B. Second
                C. Third
                D. Fourth

                Q3.
                What moves during osmosis?
                A. Rocks
                B. Light
                C. Water
                D. Gravity
                Đáp án đúng: C
                Giải thích: Water crosses the membrane.
                """;

        String usable = CourseAnswerWorkerPipeline.usableQuizItems(workerOutput);

        assertThat(usable).contains("Q1.\nWhat does photosynthesis", "Q2.\nWhat moves during osmosis")
                .doesNotContain("This item has no answer key", "Q3.");
        assertThat(CourseAnswerWorkerPipeline.isUsableQuiz(usable)).isTrue();
    }

    @Test
    void acceptsOnlyVerifiedItemsWhenCheckerOmitsOneItem() {
        String quiz = """
                Q1.
                What does photosynthesis convert?
                A. Light energy into chemical energy
                B. Heat into gravity
                C. Water into rock
                D. Light into sound
                Đáp án đúng: A
                Giải thích: Light energy becomes chemical energy.

                Q2.
                What moves during osmosis?
                A. Rocks
                B. Gravity
                C. Water
                D. Light
                Đáp án đúng: C
                Giải thích: Water crosses the membrane.
                """;
        String lesson = "Photosynthesis converts light energy into chemical energy. "
                + "Osmosis moves water across a membrane.";
        String source = lesson;
        String oneVerdict = """
                {"items":[{"index":2,"valid":true,
                "lessonQuote":"Osmosis moves water across a membrane",
                "sourceQuote":"Osmosis moves water across a membrane",
                "optionTruth":{"A":false,"B":false,"C":true,"D":false}}]}
                """;

        String accepted = CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, source, oneVerdict);

        assertThat(accepted).contains("Q1.\nWhat moves during osmosis")
                .doesNotContain("photosynthesis", "Q2.");
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, source,
                oneVerdict.replace("\"index\":2", "\"index\":3"))).isBlank();
    }

    @Test
    void sourceEvidenceMustActuallyExistBeforeQuizIsAccepted() {
        String quiz = """
                Q1.
                What does a servlet container call for each request?
                A. The service method
                B. A printer driver
                C. The database backup
                D. The operating system shutdown
                Đáp án đúng: A
                Giải thích: The service method handles requests.
                """;
        String lesson = "The servlet container calls the service method for each request.";
        String source = "The servlet container invokes the service method for every request.";
        String verdict = "{\"items\":[{\"index\":1,\"valid\":true,"
                + "\"lessonQuote\":\"calls the service method for each request\","
                + "\"sourceQuote\":\"%s\","
                + "\"optionTruth\":{\"A\":true,\"B\":false,\"C\":false,\"D\":false}}]}";

        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, source,
                verdict.formatted("A fabricated passage that is not in the source"))).isBlank();
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, source,
                verdict.formatted("invokes the service method for every request")))
                .contains("Đáp án đúng: A");
    }

    @Test
    void evidenceQuoteMayOmitPunctuationButMustPreserveTheActualWords() {
        String quiz = """
                Q1.
                Which mode opens a file for writing?
                A. 'r'
                B. 'w'
                C. 'a'
                D. 'rb'
                Đáp án đúng: B
                Giải thích: The w mode writes a file.
                """;
        String lesson = "The mode 'w' opens a file for writing.";
        String source = "The mode 'w' opens a file for writing.";
        String verdict = "{\"items\":[{\"index\":1,\"valid\":true,"
                + "\"lessonQuote\":\"The mode w opens a file for writing\","
                + "\"sourceQuote\":\"The mode w opens a file for writing\","
                + "\"optionTruth\":{\"A\":false,\"B\":true,\"C\":false,\"D\":false}}]}";

        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, source, verdict))
                .contains("Đáp án đúng: B");
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, "Only reading is covered.", verdict))
                .isBlank();
    }

    @Test
    void semanticCheckerDoesNotSeeTheAuthorsMarkedAnswerOrExplanation() {
        String quiz = """
                Q1.
                Which expression accesses the value?
                A. ${user['name']}
                B. ${user.name}
                C. ${other.name}
                D. A literal string
                Đáp án đúng: B
                Giải thích: The author believes only B works.
                """;

        String blind = CourseAnswerWorkerPipeline.blindQuizForValidation(quiz);

        assertThat(blind).contains("${user['name']}", "${user.name}")
                .doesNotContain("Đáp án đúng", "The author believes");
    }

    @Test
    void rejectsNotationAlternativesEvenWhenTheModelMarksOnlyOneAsCorrect() {
        String bracketAndDot = """
                Q1.
                Which expression reads the name?
                A. ${user['name']}
                B. ${user.name}
                C. An unrelated literal
                D. Another unrelated literal
                Đáp án đúng: B
                Giải thích: This author chose B.
                """;
        String twoPrefixes = """
                Q1.
                Which expression delimiter is valid?
                A. <%%>
                B. #{...}
                C. A literal
                D. ${...}
                Đáp án đúng: D
                Giải thích: This author chose D.
                """;
        String distinctFacts = """
                Q1.
                What is the purpose of this concept?
                A. Display a value
                B. Restart the computer
                C. Compress a file
                D. Delete the database
                Đáp án đúng: A
                Giải thích: The lesson explains displaying a value.
                """;

        assertThat(CourseAnswerWorkerPipeline.hasNearEquivalentOptions(bracketAndDot)).isTrue();
        assertThat(CourseAnswerWorkerPipeline.hasNearEquivalentOptions(twoPrefixes)).isTrue();
        assertThat(CourseAnswerWorkerPipeline.hasNearEquivalentOptions(distinctFacts)).isFalse();
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(bracketAndDot,
                "Which expression reads the name?",
                "{\"items\":[{\"index\":1,\"valid\":true,"
                        + "\"lessonQuote\":\"Which expression reads the name?\","
                        + "\"optionTruth\":{\"A\":false,\"B\":true,\"C\":false,\"D\":false}}]}"))
                .isBlank();
    }

    @Test
    void rejectsRepeatedUnintroducedMarkerCopiedIntoEveryChoice() {
        String quiz = """
                Q1.
                Web container làm gì với servlet?
                A. P1: biên dịch mã nguồn Java.
                B. P1: quản lý kết nối cơ sở dữ liệu.
                C. P1: cung cấp giao diện đồ họa.
                D. P1: gọi init(), service(), destroy().
                Đáp án đúng: D
                Giải thích: Web container quản lý vòng đời servlet.
                """;

        assertThat(CourseAnswerWorkerPipeline.isUsableQuiz(quiz)).isFalse();
    }

    @Test
    void keepsRealProcessIdentifierWhenQuestionIntroducesIt() {
        String quiz = """
                Q1.
                Trong tình huống deadlock, P1 đang chờ tài nguyên nào?
                A. P1: đang chờ tài nguyên R1.
                B. P1: đang chờ tài nguyên R2.
                C. P1: đang chờ cả hai tài nguyên.
                D. P1: không chờ tài nguyên nào.
                Đáp án đúng: B
                Giải thích: Theo tình huống, P1 chờ R2.
                """;

        assertThat(CourseAnswerWorkerPipeline.isUsableQuiz(quiz)).isTrue();
    }

    @Test
    void rejectsDuplicateVisibleChoicesFromRemediationWorker() {
        String quiz = """
                Q1.
                Hai lần gọi write() với 'Python' rồi ' Rocks' tạo nội dung nào?
                A. Python Rocks
                B.  Python   Rocks
                C. Python\\n Rocks
                Đáp án đúng: A
                Giải thích: write không tự thêm ký tự xuống dòng.
                """;

        assertThat(CourseAnswerWorkerPipeline.isUsableQuiz(quiz)).isFalse();
        assertThat(CourseAnswerWorkerPipeline.usableQuizItems(quiz)).isBlank();
    }

    @Test
    void rejectsMultiItemQuizWhenOneItemHasNoAnswerOrExplanation() {
        String quiz = """
                Q1.
                Which operation is taught?
                A. First
                B. Second
                C. Third
                D. Fourth
                Đáp án đúng: A
                Giải thích: The first operation is taught.
                Q2.
                What follows after the operation?
                A. First
                B. Second
                C. Third
                D. Fourth
                """;

        assertThat(CourseAnswerWorkerPipeline.isUsableQuiz(quiz)).isFalse();
    }

    @Test
    void acceptsAQuestionWithMultilineCodeWhenEveryItemHasOneKey() {
        String quiz = """
                Q1.
                What will this program print?
                >>> value = 'Hi'
                >>> print(value)
                A. Hi
                B. Nothing
                C. An error
                D. A number
                Đáp án đúng: A
                Giải thích: print displays the string.
                """;

        assertThat(CourseAnswerWorkerPipeline.isUsableQuiz(quiz)).isTrue();
    }

    @Test
    void preservesEscapedNewlineInsideARealMultilineCodeOption() {
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown("""
                Q1.
                Which call ends with a newline?
                A. print(x, end='')
                B. print(x, end='\\n')
                C. print(x, end=' ')
                D. print(x, end='-')
                Đáp án đúng: B
                Giải thích: The newline escape prints a line break.
                """);

        assertThat(normalized).contains("B. print(x, end='\\n')")
                .doesNotContain("B. print(x, end='\n')");
        assertThat(CourseAnswerWorkerPipeline.isUsableQuiz(normalized)).isTrue();
    }

    @Test
    void quizAuthorReceivesTheActualTaughtLessonWithoutFutureTopics() {
        String prompt = CourseAnswerWorkerPipeline.quizForTaughtLesson(
                "COURSE MATERIAL CONTEXT:\nA and B", """
                        ## Giải thích
                        The lesson explains operation A.
                        ## Học chuyên sâu
                        Operation B is a future topic.
                        """);

        assertThat(prompt).contains("STUDENT LESSON:", "The lesson explains operation A")
                .doesNotContain("Operation B is a future topic")
                .contains("Exactly one choice must be true", "A fact present only in the source");
    }

    @Test
    void quizRecoveryUsesBoundedSourceAndLessonWithoutDroppingTheDefinition() {
        String lesson = "A data structure organizes information for efficient use.\n" + "Example. ".repeat(900);
        String context = "A data structure organizes information.\n" + "Source. ".repeat(900);
        String prompt = CourseAnswerWorkerPipeline.quizRecoveryPrompt("Teach the topic", lesson, context);

        assertThat(prompt).hasSizeLessThan(6_000)
                .contains("A data structure organizes information for efficient use")
                .contains("COURSE MATERIAL CONTEXT:", "STUDENT LESSON:")
                .doesNotContain("Source. ".repeat(300));
    }

    @Test
    void completedReviewDoesNotStartAnotherTeachingCycle() {
        String question = "Học sinh đã nộp cả bài tập có hướng dẫn và quiz.\n"
                + "Các câu trắc nghiệm đều đúng.";
        String grading = """
                ## 1. Chỗ điền
                - Chỗ 1: Đúng. Em đã áp dụng quy tắc chính xác.
                ## 3. Giảng lại theo concept đã hỏi
                Nội dung lặp không cần thiết.
                ## Bài tập có hướng dẫn
                Điền ____.
                """;

        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question, grading)).isFalse();
        assertThat(CourseAnswerWorkerPipeline.stripCompletedReviewExtras(grading))
                .contains("Chỗ 1: Đúng")
                .doesNotContain("Nội dung lặp", "Điền ____");
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question,
                "## Chỗ điền\n- Chỗ 1: Chưa đúng vì nhầm điều kiện.")).isTrue();
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(
                question + "\nCâu trắc nghiệm chưa đúng:\n- Câu 1: hiểu sai điều kiện\n",
                "## Chỗ điền\n- Chỗ 1: Đúng.")).isTrue();
    }

    @Test
    void reviewCompletionRequiresEveryPracticeVerdictAndNoWrongQuiz() {
        String question = "Học sinh đã nộp cả bài tập có hướng dẫn và quiz.\n"
                + "Số chỗ cần chấm: 2\nCác câu trắc nghiệm đều đúng.";
        String allCorrect = "## 1. Chỗ điền\n- Chỗ 1: Đúng.\n- Chỗ 2: Đúng.\n";
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question, allCorrect)).isFalse();
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question,
                "## 1. Chỗ điền\n- Chỗ 1: Đúng.\nĐáp án đúng là A.\n")).isTrue();
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question,
                "## 1. Chỗ điền\n- Chỗ 1: Đúng.\n- Chỗ 2: Chưa đúng.\n")).isTrue();
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question,
                "Đáp án đúng. Không có phần chấm từng chỗ.")).isTrue();
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(
                question + "\nCâu trắc nghiệm chưa đúng:\n- Câu 1: Sai\n", allCorrect)).isTrue();
    }

    @Test
    void legacyReviewMustGradeBothNamedBlanksBeforeMarkingLessonComplete() {
        String question = """
                Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.
                Bài tập có hướng dẫn đã điền:
                Mình điền bài tập có hướng dẫn như sau:
                ```
                1. IBM System/370: Kiến trúc được giới thiệu năm 1970.
                2. RISC (Reduced Instruction Set Computer): Một xu hướng kiến trúc.
                ```
                Các câu trắc nghiệm đều đúng.
                """;
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question,
                "## 1. Chỗ điền\n- Chỗ 1: Đúng.")).isTrue();
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question,
                "## 1. Chỗ điền\n- Chỗ 1: Đúng.\n- Chỗ 2: Đúng.")).isFalse();
    }

    @Test
    void semanticReviewDropsUnsupportedQuizItemAndRenumbersTheRest() {
        String quiz = """
                Q1.
                What does the lesson say about input?
                A. It returns text
                B. It returns a list
                C. It returns a file
                D. It returns nothing
                Đáp án đúng: A
                Giải thích: Input returns text.
                Q2.
                What happens in the unshown process?
                A. First state
                B. Second state
                C. Third state
                D. Fourth state
                Đáp án đúng: B
                Giải thích: The second state follows.
                Q3.
                What does the lesson say about print?
                A. It deletes text
                B. It reads text
                C. It displays text
                D. It sorts text
                Đáp án đúng: C
                Giải thích: Print displays text.
                """;
        String lesson = "The lesson says input returns text and print displays text.";
        String verdict = """
                {"items":[
                  {"index":1,"valid":true,"lessonQuote":"input returns text","optionTruth":{"A":true,"B":false,"C":false,"D":false}},
                  {"index":2,"valid":false,"lessonQuote":""},
                  {"index":3,"valid":true,"lessonQuote":"print displays text","optionTruth":{"A":false,"B":false,"C":true,"D":false}}
                ]}
                """;

        String accepted = CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, verdict);

        assertThat(accepted).contains("What does the lesson say about input?",
                "Q2.\nWhat does the lesson say about print?")
                .doesNotContain("unshown process", "Q3.");
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson,
                verdict.replace("input returns text", "invented quote")))
                .doesNotContain("What does the lesson say about input?");
    }

    @Test
    void multipleDefensibleOptionsOrMissingPerOptionVerdictsAreRejected() {
        String quiz = """
                Q1.
                Cách nào tránh chương trình dừng khi chuyển abc sang số?
                A. try: int('abc') except ValueError: pass
                B. try: int('abc') except ValueError: print('Lỗi')
                C. int('abc')
                D. str('abc')
                Đáp án đúng: B
                Giải thích: Bắt ValueError để tránh chương trình dừng.
                """;
        String lesson = "Bắt ValueError để tránh chương trình dừng.";
        String bothCorrect = """
                {"items":[{"index":1,"valid":true,"lessonQuote":"Bắt ValueError để tránh chương trình dừng",
                "optionTruth":{"A":true,"B":true,"C":false,"D":false}}]}
                """;
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson, bothCorrect)).isBlank();
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson,
                bothCorrect.replace("\"A\":true,", "\"A\":false,"))).isNotBlank();
        assertThat(CourseAnswerWorkerPipeline.filterValidatedQuiz(quiz, lesson,
                bothCorrect.replaceAll(",\\s*\"optionTruth\":\\{[^}]+}", ""))).isBlank();
    }

    @Test
    void missingRequiredQuizCannotCompleteAnOtherwiseCorrectReview() {
        String question = "Học sinh đã nộp bài tập có hướng dẫn. Hãy sửa bài.\n"
                + "Số chỗ cần chấm: 1\nQuiz bắt buộc chưa tạo được ở bài trước; chưa được xác nhận hoàn thành.";
        String graded = "## 1. Chỗ điền\n- Chỗ 1: Đúng. input trả về str.";
        assertThat(CourseAnswerWorkerPipeline.reviewHasIncorrectPractice(question, graded)).isFalse();
        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(question, graded)).isTrue();
    }

    @Test
    void splitsInlineOptionsAndAnswerLabelsOntoOwnLines() {
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown("""
                Q1. Khi nào nên dùng encodeURL? A. redirect B. forward C. body D. cookie Đáp án đúng: B Giải thích: forward nội bộ.
                Q2. encodeRedirectURL dùng khi nào? A. forward B. redirect C. header D. query Đáp án đúng: B Giải thích: khi redirect.
                """);

        assertThat(normalized).contains(
                "Q1.\n",
                "\nA. redirect\n",
                "\nB. forward\n",
                "\nĐáp án đúng: B\n",
                "\nGiải thích: forward nội bộ.",
                "Q2.\n"
        );
        assertThat(normalized).doesNotContain("A. redirect B. forward");
    }

    @Test
    void leavesALetterInsideTheQuestionSentenceAlone() {
        // Worker 2 output from 2026-12-08: "tài nguyên B. P2" is part of the question.
        String raw = """
                Q3.
                Giả sử một hệ thống có hai tiến trình, P1 và P2. P1 yêu cầu tài nguyên A, sau đó yêu cầu tài nguyên B. P2 yêu cầu tài nguyên B, sau đó yêu cầu tài nguyên A. Điều này mô tả một tình huống nào?
                A. Một ví dụ về hệ thống hoạt động hiệu quả.
                B. Một ví dụ về deadlock.
                C. Một ví dụ về hệ thống có độ tin cậy cao.
                D. Một ví dụ về hệ thống có tính mở rộng cao.
                Đáp án đúng: B
                Giải thích: Hai tiến trình chờ nhau.
                """;

        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(raw);

        assertThat(normalized).contains(
                "tài nguyên B. P2 yêu cầu tài nguyên B, sau đó yêu cầu tài nguyên A. Điều này mô tả một tình huống nào?\n"
                        + "A. Một ví dụ về hệ thống hoạt động hiệu quả.\n");
    }

    @Test
    void keepsAnOptionThatEndsWithALetterOnItsOwnLine() {
        // "... A trước rồi đến B." must not swallow the next option onto its line.
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown("""
                Q1.
                Biện pháp nào hiệu quả nhất?
                A. Ưu tiên P1.
                B. Yêu cầu tài nguyên theo thứ tự cố định: A trước rồi đến B.
                C. Cho phép P1 giữ A trong khi chờ B.
                D. Tự động giải phóng B.
                Đáp án đúng: B
                """);

        assertThat(normalized).contains(
                "\nB. Yêu cầu tài nguyên theo thứ tự cố định: A trước rồi đến B.\nC. Cho phép P1 giữ A trong khi chờ B.\n");
        assertThat(normalized).doesNotContain("B. C.");
    }

    @Test
    void splitsInlineOptionsThatFollowALetterInTheQuestion() {
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(
                "Q1. P1 giữ tài nguyên B. P2 giữ A. Đây là gì? A. Deadlock B. Starvation C. Livelock D. Race");

        assertThat(normalized).contains(
                "P1 giữ tài nguyên B. P2 giữ A. Đây là gì?\nA. Deadlock\nB. Starvation\nC. Livelock\nD. Race");
    }

    @Test
    void expandsLiteralEscapedNewlines() {
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(
                "Q1. hỏi?\\nA. một\\nB. hai\\nĐáp án đúng: B\\nGiải thích: ok"
        );
        assertThat(normalized).contains("\nA. một\n", "\nĐáp án đúng: B\n");
    }
}
