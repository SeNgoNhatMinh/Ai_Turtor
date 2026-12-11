package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.util.GroundingPromptRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationEvidenceTest {

    /** Two lines too long to share one passage: the snapshot makes them E1 and E2. */
    private static final String SERVLET_LINE = "Servlets extend javax.servlet.http.HttpServlet and override doGet or doPost. "
            + "servlet ".repeat(90).strip();
    private static final String TOMCAT_LINE = "Tomcat listens on 127.0.0.1 port 8080 by default. "
            + "tomcat ".repeat(40).strip();
    private static final String MATERIAL = SERVLET_LINE + "\n" + TOMCAT_LINE;

    private static String prompt(String material) {
        return GroundingPromptRules.HEADER + "\nrules\n\nCOURSE MATERIAL CONTEXT:\n" + material
                + "\n\nSTUDENT QUESTION:\nServlet là gì?";
    }

    @Test
    void readsTheMaterialSectionOfThePromptAsSent() {
        GenerationEvidence evidence = GenerationEvidence.of("worker-1-answer", "groq", "gpt-oss-120b", prompt(MATERIAL));

        assertThat(evidence.material()).isEqualTo(MATERIAL);
        assertThat(evidence.shortened()).isFalse();
        assertThat(evidence.fingerprint()).matches("[0-9a-f]{12}");
        assertThat(evidence.summary()).contains("groq / gpt-oss-120b", MATERIAL.length() + " material chars");
    }

    @Test
    void passagesCutFromAShortenedPromptAreUnread() {
        EvidenceSnapshot checked = EvidenceSnapshot.of(MATERIAL);
        assertThat(checked.ids()).containsExactly("E1", "E2");
        GenerationEvidence shortened = GenerationEvidence.of("worker-1-answer", "groq", "gpt-oss-120b",
                prompt(SERVLET_LINE + "\n[...]"));

        assertThat(shortened.shortened()).isTrue();
        assertThat(GenerationEvidence.unread(checked, List.of(shortened))).containsExactly("E2");
    }

    /** A line cut in the middle was not read whole, so its passage is not counted as read. */
    @Test
    void aPassageCutMidLineIsUnread() {
        EvidenceSnapshot checked = EvidenceSnapshot.of(MATERIAL);
        GenerationEvidence cut = GenerationEvidence.of("answer", "groq", "m",
                prompt(SERVLET_LINE + "\n" + TOMCAT_LINE.substring(0, 30) + "\n[...]"));

        assertThat(GenerationEvidence.unread(checked, List.of(cut))).containsExactly("E2");
    }

    /** The writer saw an e-mail only as a placeholder; that line cannot be compared and is skipped. */
    @Test
    void aMaskedValueDoesNotMakeAPassageUnread() {
        String material = "Contact the lab at lab@example.edu for accounts.\nServlets override doGet.";
        EvidenceSnapshot checked = EvidenceSnapshot.of(material);
        GenerationEvidence masked = GenerationEvidence.of("answer", "groq", "m",
                prompt("Contact the lab at [EMAIL] for accounts.\nServlets override doGet."));

        assertThat(GenerationEvidence.unread(checked, List.of(masked))).isEmpty();
    }

    /** With a retry, a passage counts as read when any answer-writing call read it. */
    @Test
    void aPassageReadByAnyCallIsRead() {
        EvidenceSnapshot checked = EvidenceSnapshot.of(MATERIAL);
        GenerationEvidence first = GenerationEvidence.of("worker-1-answer", "groq", "m", prompt(SERVLET_LINE + "\n[...]"));
        GenerationEvidence retry = GenerationEvidence.of("answer-quality-fallback", "nvidia", "m", prompt(MATERIAL));

        assertThat(GenerationEvidence.unread(checked, List.of(first, retry))).isEmpty();
        assertThat(GenerationEvidence.unread(checked, List.of())).containsExactly("E1", "E2");
    }

    @Test
    void aPromptWithoutMaterialHasNone() {
        GenerationEvidence none = GenerationEvidence.of("answer", "groq", "m", "Say hello.");

        assertThat(none.hasMaterial()).isFalse();
        assertThat(none.shortened()).isFalse();
    }
}
