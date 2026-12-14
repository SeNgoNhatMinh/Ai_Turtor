package com.ragapi.harness.answer.grounding.verification;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceSnapshotTest {

    @Test
    void theMaterialIsSplitIntoLabelledPassagesWithoutLosingAWord() {
        String line = "A servlet is a Java class that handles HTTP requests inside a web container.";
        String material = (line + "\n").repeat(40).strip();

        EvidenceSnapshot snapshot = EvidenceSnapshot.of(material);

        assertThat(snapshot.passages()).hasSizeGreaterThan(1)
                .allMatch(passage -> passage.text().length() <= EvidenceSnapshot.PASSAGE_CHARS);
        assertThat(snapshot.ids()).startsWith("E1", "E2");
        assertThat(String.join("\n", snapshot.passages().stream().map(EvidenceSnapshot.Passage::text).toList()))
                .isEqualTo(material);
        assertThat(snapshot.render()).startsWith("[E1] " + line);
    }

    @Test
    void aLineLongerThanAPassageIsCutAtSpaces() {
        String material = "word ".repeat(500).strip();

        EvidenceSnapshot snapshot = EvidenceSnapshot.of(material);

        assertThat(snapshot.passages()).hasSizeGreaterThan(1);
        assertThat(String.join(" ", snapshot.passages().stream().map(EvidenceSnapshot.Passage::text).toList()))
                .isEqualTo(material);
    }

    @Test
    void theFingerprintIdentifiesWhatTheCheckerRead() {
        assertThat(EvidenceSnapshot.of("Servlets run in Tomcat.").fingerprint())
                .isEqualTo(EvidenceSnapshot.of("Servlets run in Tomcat.").fingerprint())
                .isNotEqualTo(EvidenceSnapshot.of("Servlets run in Jetty.").fingerprint())
                .hasSize(12);
        assertThat(EvidenceSnapshot.of(" ").isEmpty()).isTrue();
    }

    /** Two short chunks would fit one passage; given as blocks, each is its own passage. */
    @Test
    void aPassageNeverSpansTwoBlocks() {
        EvidenceSnapshot snapshot = EvidenceSnapshot.ofBlocks(List.of(
                "Parallel applications use cluster middleware.",
                " ",
                "Write-through updates main memory on every cache write."));

        assertThat(snapshot.passages()).extracting(EvidenceSnapshot.Passage::text).containsExactly(
                "Parallel applications use cluster middleware.",
                "Write-through updates main memory on every cache write.");
        assertThat(snapshot.ids()).containsExactly("E1", "E2");
        assertThat(EvidenceSnapshot.of("Parallel applications use cluster middleware.\n"
                + "Write-through updates main memory on every cache write.").passages()).hasSize(1);
    }
}
