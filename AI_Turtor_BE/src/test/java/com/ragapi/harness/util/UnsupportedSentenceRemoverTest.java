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
    void anEllipsisInsideASentenceDoesNotEndIt() {
        var result = UnsupportedSentenceRemover.remove("""
                Servlet là một lớp Java. Servlet nhận các yêu cầu HTTP và trả về HTML, JSON, XML, … cho trình duyệt.
                Các servlet được khai báo trong web.xml.""",
                List.of("Servlet nhận các yêu cầu HTTP"));

        assertThat(result.removed()).isEqualTo(1);
        assertThat(result.markdown()).isEqualTo("Servlet là một lớp Java.\nCác servlet được khai báo trong web.xml.");
    }

    @Test
    void aBulletLeftEmptyIsDropped() {
        var result = UnsupportedSentenceRemover.remove(
                "Intro line here.\n- Micronaut builds microservices fast.\n- Servlets map URLs.",
                List.of("Micronaut builds microservices fast."));

        assertThat(result.markdown()).isEqualTo("Intro line here.\n- Servlets map URLs.");
    }

    @Test
    void theFirstWordsOfASentenceFindItThroughBoldAndListMarkers() {
        String markdown = """
                Kiến trúc microservices là một phong cách thiết kế phần mềm lớn. Servlet xử lý request.
                - **Giao tiếp nhẹ**: Sử dụng message broker (Kafka, RabbitMQ) để trao đổi dữ liệu.
                - **Servlet**: chạy trong web container.""";

        var result = UnsupportedSentenceRemover.remove(markdown, List.of(
                "Kiến trúc microservices là một phong cách thiết",
                "Giao tiếp nhẹ: Sử dụng message broker (Kafka,"));

        assertThat(result.removed()).isEqualTo(2);
        assertThat(result.markdown()).isEqualTo("Servlet xử lý request.\n- **Servlet**: chạy trong web container.");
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
