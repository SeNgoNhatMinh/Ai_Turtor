package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CheckerMaterialSelectorTest {

    @Test
    void thePassagesTheAnswerUsedAreChosenEvenWhenTheyComeLast() {
        String filler = "Copyright notice and the preface of the book. ".repeat(40);
        String servlet = "A Servlet handles HTTP requests. The container calls init, then service, then destroy.";
        List<String> passages = List.of(filler, filler + "x", servlet);

        String material = CheckerMaterialSelector.select(passages,
                "Servlet xử lý HTTP requests; container gọi init, service và destroy.", "Servlet là gì?", 2_000);

        assertThat(material).contains("container calls init");
        assertThat(material.length()).isLessThanOrEqualTo(2_000);
    }

    @Test
    void chosenPassagesKeepTheirOriginalOrder() {
        String material = CheckerMaterialSelector.select(
                List.of("Servlet first passage", "Unrelated words only", "Servlet container second passage"),
                "Servlet container", null, 1_000);

        assertThat(material.indexOf("first passage")).isLessThan(material.indexOf("second passage"));
    }
}
