package com.ragapi.harness.retrieval;
import com.ragapi.service.course.CourseMaterialChunkingService;

import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.entity.CourseMaterial;
import com.ragapi.harness.util.RagStageTimer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Expands precise child hits to their containing section. This is intentionally
 * local and deterministic: it does not add a network reranker or ask an LLM to
 * summarize the source.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CourseSectionExpansionService {

    private static final int MAX_PARENT_SECTIONS = 6;
    private static final int MAX_PARENT_CHARS = 3_600;

    private final CourseMaterialChunkingService chunkingService;

    public List<RetrievedCourseChunk> expand(
            List<RetrievedCourseChunk> rankedChildren,
            Map<String, CourseMaterial> materialsById
    ) {
        long started = RagStageTimer.start();
        int beforeChars = totalChars(rankedChildren);
        try {
        if (rankedChildren == null || rankedChildren.isEmpty() || materialsById == null || materialsById.isEmpty()) {
            return rankedChildren == null ? List.of() : rankedChildren;
        }

        Map<String, List<CourseMaterialChunkingService.HierarchicalChunk>> hierarchyCache = new LinkedHashMap<>();
        LinkedHashMap<String, RetrievedCourseChunk> parents = new LinkedHashMap<>();

        for (RetrievedCourseChunk child : rankedChildren) {
            if (child == null || parents.size() >= MAX_PARENT_SECTIONS) break;
            if ("SECTION".equalsIgnoreCase(child.nodeType())
                    && child.sectionId() != null && !child.sectionId().isBlank()) {
                parents.putIfAbsent(child.materialId() + '|' + child.sectionId(), child);
                continue;
            }
            CourseMaterial material = materialsById.get(child.materialId());
            if (!isExpandableTextbook(material, child)) continue;

            CourseMaterialChunkingService.HierarchicalChunk matched = findChild(child, material, hierarchyCache);
            if (matched == null || matched.parentContent() == null || matched.parentContent().isBlank()) continue;

            RetrievedCourseChunk parentChunk = toParentChunk(child, matched);
            if (parentChunk == null || !containsText(parentChunk.content(), child.content())) continue;

            String parentKey = material.getId() + '|' + matched.sectionId();
            parents.putIfAbsent(parentKey, parentChunk);
        }

        if (parents.isEmpty()) return rankedChildren;

        List<RetrievedCourseChunk> expanded = new ArrayList<>(parents.values());
        for (RetrievedCourseChunk child : rankedChildren) {
            boolean coveredByParent = expanded.stream().anyMatch(parent -> isCovered(parent, child));
            if (!coveredByParent) expanded.add(child);
        }
        log.info("Parent-child retrieval expanded {} child hits into {} parent sections ({} total candidates)",
                rankedChildren.size(), parents.size(), expanded.size());
        log.info("Section expansion context chars before={} after={} added={}",
                beforeChars, totalChars(expanded), Math.max(0, totalChars(expanded) - beforeChars));
        return expanded;
        } finally {
            RagStageTimer.record("T9_SECTION_EXPANSION", started);
        }
    }

    public boolean requiresExpansion(List<RetrievedCourseChunk> chunks) {
        return chunks != null && chunks.stream().anyMatch(chunk -> chunk != null
                && !"SECTION".equalsIgnoreCase(chunk.nodeType()));
    }

    private int totalChars(List<RetrievedCourseChunk> chunks) {
        if (chunks == null) return 0;
        return chunks.stream().filter(Objects::nonNull).map(RetrievedCourseChunk::content)
                .filter(Objects::nonNull).mapToInt(String::length).sum();
    }

    private boolean isCovered(
            RetrievedCourseChunk parent, RetrievedCourseChunk child) {
        if (!Objects.equals(parent.materialId(), child.materialId())) return false;
        return containsText(parent.content(), child.content());
    }

    private boolean containsText(String parent, String child) {
        if (parent == null || child == null || child.isBlank()) return false;
        return normalize(parent).contains(normalize(child));
    }

    private CourseMaterialChunkingService.HierarchicalChunk findChild(
            RetrievedCourseChunk child,
            CourseMaterial material,
            Map<String, List<CourseMaterialChunkingService.HierarchicalChunk>> hierarchyCache
    ) {
        List<CourseMaterialChunkingService.HierarchicalChunk> hierarchy = hierarchyCache.computeIfAbsent(
                material.getId(),
                ignored -> chunkingService.chunkHierarchically(material)
        );
        if (child.chunkId() != null && !child.chunkId().isBlank()) {
            for (CourseMaterialChunkingService.HierarchicalChunk candidate : hierarchy) {
                if (child.chunkId().equals(candidate.chunkId()) && sameLocation(child, candidate)) return candidate;
            }
        }
        // Repeated boilerplate may occur in several sections. Text alone is
        // insufficient to choose a parent; legacy hits without a section ID
        // remain child evidence rather than acquiring an invented parent.
        if (child.sectionId() == null || child.sectionId().isBlank()) return null;
        String needle = normalize(child.content());
        if (needle.isBlank()) return null;
        for (CourseMaterialChunkingService.HierarchicalChunk candidate : hierarchy) {
            if (!sameLocation(child, candidate)) continue;
            String candidateText = normalize(candidate.content());
            if (candidateText.equals(needle) || candidateText.contains(needle) || needle.contains(candidateText)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean sameLocation(RetrievedCourseChunk child,
                                 CourseMaterialChunkingService.HierarchicalChunk candidate) {
        return (child.documentId() == null || child.documentId().isBlank()
                || child.documentId().equals(candidate.documentId()))
                && (child.chapterId() == null || child.chapterId().isBlank()
                || child.chapterId().equals(candidate.chapterId()))
                && (child.sectionId() == null || child.sectionId().isBlank()
                || child.sectionId().equals(candidate.sectionId()));
    }

    private RetrievedCourseChunk toParentChunk(
            RetrievedCourseChunk child,
            CourseMaterialChunkingService.HierarchicalChunk matched
    ) {
        String parentContent = parentWindow(matched.parentContent(), child.content(), MAX_PARENT_CHARS);
        if (parentContent == null || parentContent.isBlank()) return null;
        return new RetrievedCourseChunk(
                parentContent,
                child.score(),
                child.materialId(),
                child.courseId(),
                child.classId(),
                child.teacherId(),
                child.materialScope(),
                child.sourceType(),
                matched.documentId(),
                matched.chapterId(),
                matched.chapterTitle(),
                matched.sectionId(),
                matched.sectionTitle(),
                null,
                -1,
                "SECTION"
        );
    }

    private boolean isExpandableTextbook(CourseMaterial material, RetrievedCourseChunk child) {
        if (material == null || material.getContent() == null || material.getContent().isBlank()) return false;
        String sourceType = child.sourceType();
        return !"GOLD_QA".equalsIgnoreCase(sourceType)
                && !"KNOWLEDGE_CANDIDATE".equalsIgnoreCase(sourceType);
    }

    private String parentWindow(String value, String childContent, int maxChars) {
        if (value == null || value.isBlank()) return null;
        if (value.length() <= maxChars) return value;
        if (childContent == null || childContent.isBlank() || value.indexOf(childContent) < 0) return null;
        int childPosition = value.indexOf(childContent);
        int start = Math.max(0, childPosition - 800);
        if (start > 0) {
            int nextSpace = value.indexOf(' ', start);
            if (nextSpace > 0) start = nextSpace + 1;
        }
        int hardEnd = Math.min(value.length(), start + maxChars);
        int end = hardEnd;
        if (hardEnd < value.length()) {
            int sentence = Math.max(value.lastIndexOf(". ", hardEnd), value.lastIndexOf('\n', hardEnd));
            int space = value.lastIndexOf(' ', hardEnd);
            if (sentence > start + maxChars / 2) end = sentence + 1;
            else if (space > start) end = space;
        }
        return value.substring(start, end).trim();
    }

    private String normalize(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ").trim();
    }
}
