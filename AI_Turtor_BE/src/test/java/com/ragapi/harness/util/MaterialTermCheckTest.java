package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MaterialTermCheckTest {

    private static final String MATERIAL = """
            Exercise 2.3.1: A suitable schema for relation Printer is Printer(model, color, type, price).
            CREATE TABLE Printer (model INT, color CHAR(1), PRIMARY KEY (model));
            A filter's init method is called when the application starts. Servlets run in Tomcat.
            """;

    /** The part of MATERIAL the checker read: the Printer lines are not in it. */
    private static final String CHECKED = "A filter's init method is called when the application starts. Servlets run in Tomcat.";

    @Test
    void aFlaggedSentenceNamingThingsOnlyInTheUnreadMaterialIsKept() {
        List<String> left = MaterialTermCheck.stillUnsupported(List.of(
                "A suitable schema for relation Printer.",
                "CREATE TABLE Printer (model INT, PRIMARY KEY (model));",
                "Microservices run on Spring Boot, Micronaut or Quarkus."), CHECKED, MATERIAL);

        assertThat(left).containsExactly("Microservices run on Spring Boot, Micronaut or Quarkus.");
    }

    @Test
    void aFlaggedSentenceWhoseNamesTheCheckerReadIsRemoved() {
        List<String> flagged = List.of("Servlets run in Tomcat 11 with HTTP/3.", "A suitable schema for relation Printer.");

        assertThat(MaterialTermCheck.stillUnsupported(flagged, MATERIAL, MATERIAL)).containsExactlyElementsOf(flagged);
    }

    @Test
    void aFlaggedSentenceWithoutNamesIsRemoved() {
        List<String> flagged = List.of("Khóa ngoại (foreign key) là một tập thuộc tính", "Mỗi servlet được tạo mới cho từng request");

        assertThat(MaterialTermCheck.stillUnsupported(flagged, CHECKED, MATERIAL)).containsExactlyElementsOf(flagged);
    }
}
