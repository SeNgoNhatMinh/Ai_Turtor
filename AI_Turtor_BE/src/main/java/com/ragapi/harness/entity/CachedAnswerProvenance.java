package com.ragapi.harness.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * What a cached course answer was checked against, stored with it so that a later hit is reused
 * only while that evidence is unchanged. {@code materialVersions}: for each material the delivered
 * content cites, its content hash and index time when it was checked. {@code contentHash}: SHA-256
 * of the stored answer, so content changed after the check is never served as checked.
 * Fingerprints identify what was read; they do not show that the content is correct.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CachedAnswerProvenance {
    private Map<String, String> materialVersions;
    private List<String> retrievedChunkIds;
    private List<String> citedChunkIds;
    private List<String> writerModels;
    private List<String> generationFingerprints;
    private List<String> verificationFingerprints;
    private Integer removedUnits;
    private LocalDateTime verifiedAt;
    private String contentHash;
}
