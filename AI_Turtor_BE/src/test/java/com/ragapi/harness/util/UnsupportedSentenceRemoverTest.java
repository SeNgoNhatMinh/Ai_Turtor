package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UnsupportedSentenceRemoverTest {

    @Test
    void removesOnlyTheExactSentence() {
        var result = UnsupportedSentenceRemover.remove(
                "## Servlet\nA servlet handles requests.  It runs on Quarkus since 2019.\n- Item kept",
                List.of("It runs on Quarkus since 2019."));

        assertThat(result.removed()).isEqualTo(1);
        assertThat(result.markdown()).isEqualTo("## Servlet\nA servlet handles requests.\n- Item kept");
    }

    @Test
    void aBulletLeftEmptyIsDropped() {
        var result = UnsupportedSentenceRemover.remove(
                "Intro line here.\n- Micronaut builds microservices fast.\n- Servlets map URLs.",
                List.of("Micronaut builds microservices fast."));

        assertThat(result.markdown()).isEqualTo("Intro line here.\n- Servlets map URLs.");
    }

    @Test
    void codeHeadingsAndMisquotesAreLeftAlone() {
        String markdown = "## Spring Boot setup here\n```java\nSpring Boot setup here\n```\nText stays as it is.";

        var result = UnsupportedSentenceRemover.remove(markdown,
                List.of("Spring Boot setup here", "Text stays as it was."));

        assertThat(result.removed()).isZero();
        assertThat(result.markdown()).isEqualTo(markdown);
    }
}
