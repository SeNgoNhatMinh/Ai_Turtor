package com.ragapi.harness.answer.grounding.verification;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CitationAnchorCheckTest {

    private static final List<String> SORTING = List.of(
            "Quicksort picks a pivot and partitions the array; mergesort splits the array in halves.",
            "A stack is a collection where elements are pushed and popped in last-in first-out order.");

    private static CitationAnchorCheck.CheckedUnit unit(String text) {
        return new CitationAnchorCheck.CheckedUnit(text, SORTING);
    }

    @Test
    void aLessonInTermsTheMaterialNeverUsesIsCaught() {
        List<CitationAnchorCheck.CheckedUnit> units = List.of(
                unit("Blockchain là chuỗi khối liên kết bằng mật mã."),
                unit("Mạng peer-to-peer lưu bản sao ledger."),
                unit("Consensus giúp các nút đồng thuận."),
                unit("Cryptography xác thực giao dịch."));

        assertThat(CitationAnchorCheck.lessonLooksUnrelated(units)).isTrue();
    }

    @Test
    void aTranslatedLessonKeepsItsTechnicalTerms() {
        List<CitationAnchorCheck.CheckedUnit> units = List.of(
                unit("Quicksort chọn một pivot rồi chia mảng."),
                unit("Mergesort chia đôi mảng."),
                // The check may cite the sorting passage here; the term is in another passage it read.
                unit("Stack hoạt động theo nguyên tắc vào sau ra trước."),
                // One paraphrase without a shared term is normal.
                unit("Thuật toán này hoạt động theo kiểu chia để trị (divide and conquer)."));

        assertThat(CitationAnchorCheck.lessonLooksUnrelated(units)).isFalse();
    }

    @Test
    void vietnameseWordsWithoutDiacriticsAreNotTechnicalTerms() {
        assertThat(CitationAnchorCheck.anchors("Khai báo tham số trong code theo cách này, truy cập Servlet"))
                .containsExactly("servlet");
        // Sentences only in Vietnamese prose say nothing about the material and are not judged.
        List<CitationAnchorCheck.CheckedUnit> units = List.of(
                unit("Có thể khai báo trong hàm."),
                unit("Truy cập theo chỉ số."),
                unit("Tham số thay đổi được."));

        assertThat(CitationAnchorCheck.lessonLooksUnrelated(units)).isFalse();
    }

    @Test
    void tooFewTechnicalUnitsAreNotJudged() {
        List<CitationAnchorCheck.CheckedUnit> units = List.of(
                unit("Blockchain là chuỗi khối."),
                unit("Ngăn xếp là cấu trúc dữ liệu."));

        assertThat(CitationAnchorCheck.lessonLooksUnrelated(units)).isFalse();
    }
}
