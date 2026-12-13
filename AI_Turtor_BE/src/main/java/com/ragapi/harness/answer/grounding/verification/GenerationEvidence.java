package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.service.llm.PrivacySanitizer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The course material one answer-writing call actually read: the material section of the prompt
 * as it was sent, privacy-masked and, when it did not fit the token budget, shortened. It is
 * recorded for the trace only, so the trace shows whether a passage the grounding check relied on
 * was ever in front of the model that wrote the answer. The check itself still reads the whole
 * retrieved material: a correct sentence is not removed because the writer's prompt was shortened.
 * Its fingerprint hashes different text from {@link EvidenceSnapshot#fingerprint()}; the two are
 * not comparable.
 */
public record GenerationEvidence(String operation, String provider, String model, String material,
                                 boolean shortened, String fingerprint) {

    public GenerationEvidence {
        material = material == null ? "" : material;
    }

    public static GenerationEvidence of(String operation, String provider, String model, String sentPrompt) {
        String material = PromptTokenBudget.materialBody(sentPrompt);
        return new GenerationEvidence(operation, provider, model, material,
                PromptTokenBudget.materialShortened(sentPrompt),
                EvidenceSnapshot.buildEvidenceFingerprint(material));
    }

    public boolean hasMaterial() {
        return !material.isBlank();
    }

    /**
     * True when every line of the passage is in this material. The writer saw a value that privacy
     * masking replaces (an e-mail or IP address...) only as a placeholder, so such a value is cut
     * out of the line and the text around it must be in the material instead.
     */
    public boolean read(EvidenceSnapshot.Passage passage) {
        for (String line : passage.text().split("\\R")) {
            for (String fragment : withoutMaskedValues(line)) {
                if (!material.contains(fragment)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<String> withoutMaskedValues(String line) {
        String text = line;
        for (String value : PrivacySanitizer.maskedValues(line)) {
            text = text.replace(value, "\u0000");
        }
        List<String> fragments = new ArrayList<>();
        for (String fragment : text.split("\u0000")) {
            if (!fragment.isBlank()) {
                fragments.add(fragment.strip());
            }
        }
        return fragments;
    }

    /** Passages of the check's evidence that none of these answer-writing calls read. */
    public static Set<String> unread(EvidenceSnapshot evidence, Collection<GenerationEvidence> generations) {
        Set<String> unread = new LinkedHashSet<>();
        for (EvidenceSnapshot.Passage passage : evidence.passages()) {
            if (generations.stream().noneMatch(generation -> generation.read(passage))) {
                unread.add(passage.id());
            }
        }
        return unread;
    }

    /** One line for the trace: who wrote the answer and from how much material. */
    public String summary() {
        return operation + ": " + provider + " / " + model + "; " + material.length()
                + " material chars" + (shortened ? " (shortened to fit the token budget)" : "")
                + "; sha256 " + fingerprint;
    }
}
