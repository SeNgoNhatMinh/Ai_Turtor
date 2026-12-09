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

    @Test
    void aFlaggedSentenceNamingOnlyMaterialThingsIsKept() {
        List<String> left = MaterialTermCheck.stillUnsupported(List.of(
                "A suitable schema for relation Printer.",
                "CREATE TABLE Printer (model INT, PRIMARY KEY (model));",
                "Microservices run on Spring Boot, Micronaut or Quarkus."), MATERIAL);

        assertThat(left).containsExactly("Microservices run on Spring Boot, Micronaut or Quarkus.");
    }

    @Test
    void aSentenceWithoutNamesStaysFlagged() {
        assertThat(MaterialTermCheck.stillUnsupported(List.of("nó rất nhanh và phổ biến."), MATERIAL))
                .hasSize(1);
    }

    @Test
    void anAnswerBuiltFromOutsideNamesIsNotMistakenForMaterial() {
        String outside = "Microservices dùng Spring Boot, Micronaut, Quarkus, Docker, Kubernetes, gRPC, HTTP/REST, JAR và VM.";
        String inside = "Trong bài, Printer có model, color. CREATE TABLE Printer dùng PRIMARY KEY. "
                + "Servlets chạy trong Tomcat; init của filter chạy khi app starts. Exercise 2.3.1 dùng CHAR và INT. Lệnh CREATE TABLE đặt PRIMARY KEY.";

        assertThat(MaterialTermCheck.mostlyMaterialTerms(outside, MATERIAL)).isFalse();
        assertThat(MaterialTermCheck.mostlyMaterialTerms(inside, MATERIAL)).isTrue();
    }
}
