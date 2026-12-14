package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.answer.grounding.verification.VerificationUnit.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ContentSegmenterTest {

    private static List<String> texts(SegmentedContent content) {
        return content.units().stream().map(VerificationUnit::text).toList();
    }

    @Test
    void sentencesAreUnitsAndHeadingsAndBlankLinesAreStructure() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                ## 1. Servlet

                Servlet là một lớp Java. Nó chạy trong **web container**!
                - **Servlet**: xử lý yêu cầu HTTP.""");

        assertThat(content.units()).extracting(VerificationUnit::id).containsExactly("C1", "C2", "C3");
        assertThat(texts(content)).containsExactly(
                "Servlet là một lớp Java.", "Nó chạy trong **web container**!", "**Servlet**: xử lý yêu cầu HTTP.");
        assertThat(content.units()).allMatch(unit -> unit.kind() == Kind.STATEMENT);
    }

    @Test
    void anEllipsisInsideASentenceDoesNotEndIt() {
        SegmentedContent content = new ContentSegmenter().lesson(
                "Servlet trả về HTML, JSON, XML, … cho trình duyệt. Các servlet được khai báo trong web.xml.");

        assertThat(texts(content)).containsExactly(
                "Servlet trả về HTML, JSON, XML, … cho trình duyệt.", "Các servlet được khai báo trong web.xml.");
    }

    @Test
    void numbersAndPackageNamesDoNotEndASentence() {
        SegmentedContent content = new ContentSegmenter().lesson(
                "Phiên bản 4.0 dùng javax.servlet.http.HttpServlet. Hằng số π ≈ 3.14 không đổi.");

        assertThat(texts(content)).containsExactly(
                "Phiên bản 4.0 dùng javax.servlet.http.HttpServlet.", "Hằng số π ≈ 3.14 không đổi.");
    }

    @Test
    void codeFormulaAndTableRowsAreWholeUnits() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                Ví dụ:

                ```java
                String a = "x. Y";
                ```

                $$
                E = mc^2. F = ma
                $$

                | Bảng | Khóa |
                |---|---|
                | Movies | (title, year) |
                | MovieExec | cert# |""");

        assertThat(content.units()).extracting(VerificationUnit::kind).containsExactly(
                Kind.STATEMENT, Kind.CODE_BLOCK, Kind.FORMULA, Kind.TABLE_ROW, Kind.TABLE_ROW);
        assertThat(content.units().get(1).text()).isEqualTo("```java\nString a = \"x. Y\";\n```");
        assertThat(content.units().get(3).context()).isEqualTo("| Bảng | Khóa |");
        assertThat(content.units().get(3).render()).isEqualTo("[C4] (table row; header | Bảng | Khóa |) | Movies | (title, year) |");
    }

    @Test
    void anUnclosedCodeBlockRunsToTheEnd() {
        SegmentedContent content = new ContentSegmenter().lesson("Mở đầu.\n```java\nint x = 1;\nint y = 2;");

        assertThat(content.units()).extracting(VerificationUnit::kind).containsExactly(Kind.STATEMENT, Kind.CODE_BLOCK);
        assertThat(content.units().get(1).text()).isEqualTo("```java\nint x = 1;\nint y = 2;");
    }

    @Test
    void withoutRemovalsTheOriginalIsReturnedUnchanged() {
        String markdown = "## A\n\nCâu một.  Câu hai.\n\n\n- Ý một.";
        SegmentedContent content = new ContentSegmenter().lesson(markdown);

        assertThat(content.without(Set.of())).isSameAs(markdown);
    }

    @Test
    void removingUnitsKeepsTheRestOfTheLineAndItsMarker() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                ## 1. Servlet
                - Servlet là lớp Java. Servlet do Oracle phát hành năm 2001.
                - Servlet nhanh gấp ba lần CGI.
                > Servlet chạy trong Tomcat.""");

        assertThat(content.without(Set.of("C2", "C3")))
                .isEqualTo("## 1. Servlet\n- Servlet là lớp Java.\n> Servlet chạy trong Tomcat.");
    }

    @Test
    void aHeadingLeftWithoutContentGoesAndOneWithASubsectionStays() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                ## 1. Khái niệm
                Câu một.

                ## 2. Ví dụ
                ### 2.1 Bảng
                Câu hai.

                ## 3. Lịch sử
                ### 3.1 Năm ra đời
                Câu ba.""");

        assertThat(content.without(Set.of("C3")))
                .isEqualTo("## 1. Khái niệm\nCâu một.\n\n## 2. Ví dụ\n### 2.1 Bảng\nCâu hai.");
    }

    @Test
    void anIntroductionGoesWhenEverythingItIntroducesGoes() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                Các bước:

                1. Bước một.

                2. Bước hai.

                Kết thúc.""");

        assertThat(content.withDependents(Set.of("C2"))).containsExactly("C2");
        assertThat(content.withDependents(Set.of("C2", "C3"))).containsExactlyInAnyOrder("C1", "C2", "C3");
        assertThat(content.without(content.withDependents(Set.of("C2", "C3")))).isEqualTo("Kết thúc.");
    }

    @Test
    void aTableHeaderGoesWithItsLastRow() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                Câu một.

                | A | B |
                |---|---|
                | 1 | 2 |""");

        assertThat(content.without(Set.of("C2"))).isEqualTo("Câu một.");
    }

    @Test
    void quizItemsAreSplitAtTheirMarkersAndIdsContinueAcrossParts() {
        ContentSegmenter segmenter = new ContentSegmenter();
        VerificationUnit exercise = segmenter.exercise("## Bài tập\n\n1. Điền ____.");
        List<VerificationUnit> items = segmenter.quizItems("""
                **Q1.** Câu hỏi một?
                A. x
                Đáp án đúng: A
                Q2. Câu hỏi hai?
                A. y
                Đáp án đúng: A""");

        assertThat(exercise.id()).isEqualTo("C1");
        assertThat(exercise.kind()).isEqualTo(Kind.EXERCISE);
        assertThat(items).extracting(VerificationUnit::id).containsExactly("C2", "C3");
        assertThat(items.get(1).text()).startsWith("Q2. Câu hỏi hai?").endsWith("Đáp án đúng: A");
        assertThat(segmenter.quizItems("Không có đánh số câu hỏi.")).hasSize(1);
    }

    @Test
    void aConclusionDependsOnlyOnTheUnitBeforeItInTheSameParagraph() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                Câu một. Vì vậy, câu hai. **Do đó** câu ba.

                Như vậy, câu bốn mở đoạn mới.""");

        assertThat(content.withDependents(Set.of("C1"))).containsExactlyInAnyOrder("C1", "C2", "C3");
        assertThat(content.withDependents(Set.of("C3"))).containsExactly("C3");
    }

    /** A JSP lesson split "`<%= ... %>`" at its "..." and could deliver "`<%= ..." cut open. */
    @Test
    void aSentenceNeverEndsInsideInlineCode() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                - **Expression** (`<%= ... %>`) để chèn giá trị Java vào HTML.
                - **Declaration** (`<%! ... %>`) khai báo biến. Dùng ``a `b`. C`` khi cần.
                Dấu ` chưa đóng. Câu sau.""");

        assertThat(texts(content)).containsExactly(
                "**Expression** (`<%= ... %>`) để chèn giá trị Java vào HTML.",
                "**Declaration** (`<%! ... %>`) khai báo biến.",
                "Dùng ``a `b`. C`` khi cần.",
                "Dấu ` chưa đóng.",
                "Câu sau.");
        assertThat(content.without(Set.of("C1", "C4", "C5")))
                .isEqualTo("- **Declaration** (`<%! ... %>`) khai báo biến. Dùng ``a `b`. C`` khi cần.");
    }

    /** A JSP lesson opened with "Nhờ cơ chế này, ..." after the sentences it points at were removed. */
    @Test
    void aSentencePointingBackGoesWithTheSentenceItPointsAt() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                JSP là công nghệ phía máy chủ. Khi có yêu cầu, máy chủ chuyển JSP thành servlet. Nhờ cơ chế này, nội dung thay đổi theo dữ liệu. Nó chạy trong web container.
                Servlet chạy trên Tomcat. Trong trường hợp này, Tomcat là web container.""");

        assertThat(content.withDependents(Set.of("C1"))).containsExactly("C1");
        assertThat(content.withDependents(Set.of("C2"))).containsExactlyInAnyOrder("C2", "C3", "C4");
        // "chạy trên Tomcat" is a preposition, not a reference to the sentence before it.
        assertThat(content.withDependents(Set.of("C4"))).containsExactly("C4");
        assertThat(content.withDependents(Set.of("C5"))).containsExactlyInAnyOrder("C5", "C6");
    }

    @Test
    void aParagraphExplainingTheCodeAboveGoesWithTheCode() {
        SegmentedContent content = new ContentSegmenter().lesson("""
                Ví dụ:

                ```jsp
                <p><%= new java.util.Date() %></p>
                ```

                Trong đoạn trên, expression chèn thời gian hiện tại.

                Trang JSP được dịch thành servlet.""");

        assertThat(content.withDependents(Set.of("C2"))).containsExactlyInAnyOrder("C1", "C2", "C3");
        assertThat(content.withDependents(Set.of("C1"))).containsExactly("C1");
        assertThat(content.without(content.withDependents(Set.of("C2"))))
                .isEqualTo("Trang JSP được dịch thành servlet.");
    }

    @Test
    void numbersAndCodeLikeNamesAreSpecificButExerciseLayoutIsNot() {
        ContentSegmenter segmenter = new ContentSegmenter();

        assertThat(segmenter.lesson("Servlet ra đời năm 1997.").units().get(0).namesSpecificValue()).isTrue();
        assertThat(segmenter.lesson("Bảng MovieExec có cột cert#.").units().get(0).namesSpecificValue()).isTrue();
        assertThat(segmenter.lesson("Khai báo trong web.xml.").units().get(0).namesSpecificValue()).isTrue();
        assertThat(segmenter.lesson("Tài liệu không đề cập đến Spring Boot.").units().get(0).namesSpecificValue()).isFalse();
        assertThat(segmenter.exercise("## Bài tập có hướng dẫn\n\n1. Điền vào chỗ trống: ____").namesSpecificValue()).isFalse();
        assertThat(segmenter.exercise("## Bài tập\n\n1. Viết servlet dùng WebFlux: ____").namesSpecificValue()).isTrue();
    }

    @Test
    void aNumberingLabelStaysWithItsTitle() {
        List<VerificationUnit> units = new ContentSegmenter().lesson("""
                - **1.1. Yêu cầu từ trình duyệt**
                  Trình duyệt gửi một HTTP request tới trang JSP.
                """).units();

        assertThat(units).extracting(VerificationUnit::text)
                .containsExactly("**1.1. Yêu cầu từ trình duyệt**", "Trình duyệt gửi một HTTP request tới trang JSP.");
        assertThat(units.get(0).namesSpecificValue()).isFalse();
    }
}
