package com.ragapi.dto;

import java.time.Instant;
import java.util.List;

/**
 * Where the evidence of one delivered course answer came from, kept as four separate kinds:
 * what retrieval returned ({@code retrievedChunkIds}), what the calls that wrote the answer read
 * ({@code writerModels}, {@code generationFingerprints}), what the grounding check read
 * ({@code verificationFingerprints}), and the passages the check cited for the delivered content
 * ({@code citedChunkIds}). A fingerprint only identifies text that was read; it does not show that
 * the content is correct. {@code removedUnits}: units the check did not accept and that were left out.
 */
public record AnswerProvenance(
        List<String> retrievedChunkIds,
        List<String> writerModels,
        List<String> generationFingerprints,
        List<String> verificationFingerprints,
        List<String> citedChunkIds,
        int removedUnits,
        Instant verifiedAt
) {
    public AnswerProvenance {
        retrievedChunkIds = copy(retrievedChunkIds);
        writerModels = copy(writerModels);
        generationFingerprints = copy(generationFingerprints);
        verificationFingerprints = copy(verificationFingerprints);
        citedChunkIds = copy(citedChunkIds);
    }

    private static List<String> copy(List<String> values) {
        return values == null ? List.of() : values.stream().filter(value -> value != null && !value.isBlank()).toList();
    }
}
