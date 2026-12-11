package com.ragapi.harness.review;

import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.repository.CourseMaterialRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * The version of a course material, as far as a cached answer is concerned: its content hash and
 * when it was last indexed. Re-indexing changes the version even when the text is the same, so
 * a re-index retires the answers that cite the material, as an upload or edit does.
 */
@Service
@RequiredArgsConstructor
public class MaterialVersionService {

    /** The version of a material that metadata could not be loaded for: it never matches. */
    static final String MISSING = "missing";

    private final CourseMaterialRepository materialRepository;

    public static String versionOf(CourseMaterial material) {
        if (material == null) {
            return MISSING;
        }
        return (material.getContentHash() == null ? "-" : material.getContentHash())
                + "@" + (material.getIndexedAt() == null ? "-" : material.getIndexedAt().toString());
    }

    /** The version of every material the chunks come from, as the answer saw them. */
    public static Map<String, String> versionsOf(Collection<RetrievedCourseChunk> chunks,
                                                 Map<String, CourseMaterial> materialsById) {
        Map<String, String> versions = new TreeMap<>();
        if (chunks == null) {
            return versions;
        }
        for (RetrievedCourseChunk chunk : chunks) {
            if (chunk != null && chunk.materialId() != null && !chunk.materialId().isBlank()) {
                versions.put(chunk.materialId(),
                        versionOf(materialsById == null ? null : materialsById.get(chunk.materialId())));
            }
        }
        return versions;
    }

    /** The current version of each material that still exists. */
    public Map<String, String> current(Collection<String> materialIds) {
        Map<String, String> versions = new LinkedHashMap<>();
        if (materialIds == null || materialIds.isEmpty()) {
            return versions;
        }
        for (CourseMaterial material : materialRepository.findAllByIdWithoutContent(
                materialIds.stream().filter(Objects::nonNull).toList())) {
            versions.put(material.getId(), versionOf(material));
        }
        return versions;
    }

    /** True when every material was recorded and none has changed or gone since. */
    public boolean unchanged(Map<String, String> recorded) {
        if (recorded == null || recorded.isEmpty() || recorded.containsValue(MISSING)) {
            return false;
        }
        Map<String, String> current = current(recorded.keySet());
        return recorded.entrySet().stream().allMatch(entry -> entry.getValue().equals(current.get(entry.getKey())));
    }
}
