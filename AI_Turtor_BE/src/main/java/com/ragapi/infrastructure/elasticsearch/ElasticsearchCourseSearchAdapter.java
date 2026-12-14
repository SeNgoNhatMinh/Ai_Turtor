package com.ragapi.infrastructure.elasticsearch;
import static com.ragapi.util.ValidationUtils.DEFAULT_TEXT_MAX_LENGTH;
import static com.ragapi.util.ValidationUtils.requireMaxLength;
import static com.ragapi.util.ValidationUtils.requireText;

import com.ragapi.harness.gateway.CourseKnowledgeSearchGateway;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.service.llm.EmbeddingService;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.TermQuery;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.indices.ExistsRequest;
import dev.langchain4j.data.embedding.Embedding;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;


@Slf4j
@Service
@RequiredArgsConstructor
public class ElasticsearchCourseSearchAdapter implements CourseKnowledgeSearchGateway {

    private volatile Boolean cachedIndexExists;
    private volatile long cachedIndexExistsUntilNanos;

    @Override
    public boolean supportsPreparedQueryEmbedding() {
        return true;
    }

    private static final Set<String> NON_TEXTBOOK_SOURCE_TYPES = Set.of(
            "GOLD_QA",
            "KNOWLEDGE_CANDIDATE"
    );

    private final ElasticsearchClient elasticsearchClient;
    private final EmbeddingService embeddingService;

    @Value("${elasticsearch.index}")
    private String index;

    @Value("${rag.retrieval.top-k:20}")
    private int retrievalTopK;

    @Value("${rag.retrieval.num-candidates:80}")
    private int retrievalNumCandidates;

    @Override
    public Embedding prepareQueryEmbedding(String question) {
        return embeddingService.generateQueryEmbedding(
                requireMaxLength(question, "question", DEFAULT_TEXT_MAX_LENGTH));
    }

    public List<String> search(String question)
            throws IOException {

        return search(question, null, null);
    }

    public List<String> search(String question, String courseId, String classId)
            throws IOException {
        return searchWithScores(question, courseId, classId).stream()
                .map(RetrievedCourseChunk::content)
                .toList();
    }

    public List<RetrievedCourseChunk> searchWithScores(String question, String courseId, String classId)
            throws IOException {
        return searchWithScores(question, courseId, classId, null, retrievalTopK);
    }

    public List<RetrievedCourseChunk> searchApprovedKnowledgeWithScores(
            String question,
            String courseId,
            String classId,
            int maxChunks
    ) throws IOException {
        return searchWithScores(
                question,
                courseId,
                classId,
                "KNOWLEDGE_CANDIDATE",
                Math.max(1, maxChunks)
        );
    }

    @Override
    public List<RetrievedCourseChunk> searchApprovedKnowledgeWithScores(
            String question, String courseId, String classId, int maxChunks, Embedding queryEmbedding
    ) throws IOException {
        return searchWithScores(question, courseId, classId, "KNOWLEDGE_CANDIDATE", Set.of(),
                Math.max(1, maxChunks), queryEmbedding);
    }

    public List<RetrievedCourseChunk> searchTextbookWithScores(
            String question,
            String courseId,
            String classId
    ) throws IOException {
        return searchWithScores(
                question,
                courseId,
                classId,
                null,
                NON_TEXTBOOK_SOURCE_TYPES,
                retrievalTopK
        );
    }

    @Override
    public List<RetrievedCourseChunk> searchTextbookWithScores(
            String question, String courseId, String classId, Embedding queryEmbedding
    ) throws IOException {
        return searchWithScores(question, courseId, classId, null, NON_TEXTBOOK_SOURCE_TYPES,
                retrievalTopK, queryEmbedding);
    }

    public List<RetrievedCourseChunk> searchTextbookKeywordWithScores(
            String question,
            String courseId,
            String classId,
            int topK
    ) throws IOException {
        String safeQuestion = requireMaxLength(question, "question", DEFAULT_TEXT_MAX_LENGTH);
        String safeCourseId = requireText(courseId, "courseId");
        if (topK <= 0) {
            return List.of();
        }
        if (classId != null && !classId.isBlank()) {
            log.debug("classId={} is kept as metadata but ignored for keyword RAG search filtering", classId);
        }
        if (!indexExists()) {
            log.warn("Elasticsearch index {} does not exist yet. Returning empty keyword RAG context.", index);
            return List.of();
        }

        List<Query> filters = buildScopeFilters(safeCourseId, null, NON_TEXTBOOK_SOURCE_TYPES);
        Query contentQuery = Query.of(q -> q.match(m -> m
                .field("content")
                .query(safeQuestion)
        ));

        SearchResponse<Map> response = elasticsearchClient.search(s -> s
                        .index(index)
                        .size(Math.max(1, topK))
                        .query(q -> q.bool(b -> {
                            b.must(contentQuery);
                            for (Query filter : filters) {
                                b.filter(filter);
                            }
                            return b;
                        })),
                Map.class
        );

        List<RetrievedCourseChunk> results = new ArrayList<>();
        response.hits().hits().forEach(hit -> {
            Map source = hit.source();
            if (source == null) {
                return;
            }
            RetrievedCourseChunk chunk = toSearchChunk(source, hit.score());
            if (chunk != null && isVisibleForClass(chunk, classId)) {
                results.add(chunk);
            }
        });
        log.info("Found {} keyword matching textbook chunks", results.size());
        return results;
    }

    /**
     * Optional teaching-note outlines indexed from Senior-approved Gold Q&A.
     * Keep topK small — textbooks remain the primary retrieval source.
     */
    public List<RetrievedCourseChunk> searchGoldQaTeachingNotesWithScores(
            String question,
            String courseId,
            String classId,
            int maxChunks
    ) throws IOException {
        if (maxChunks <= 0) {
            return List.of();
        }
        return searchWithScores(
                question,
                courseId,
                classId,
                "GOLD_QA",
                Math.max(1, Math.min(maxChunks, 3))
        );
    }

    @Override
    public List<RetrievedCourseChunk> searchGoldQaTeachingNotesWithScores(
            String question, String courseId, String classId, int maxChunks, Embedding queryEmbedding
    ) throws IOException {
        if (maxChunks <= 0) return List.of();
        return searchWithScores(question, courseId, classId, "GOLD_QA", Set.of(),
                Math.max(1, Math.min(maxChunks, 3)), queryEmbedding);
    }

    private List<RetrievedCourseChunk> searchWithScores(
            String question,
            String courseId,
            String classId,
            String sourceType,
            int topK
    ) throws IOException {
        return searchWithScores(question, courseId, classId, sourceType, Set.of(), topK, null);
    }

    private List<RetrievedCourseChunk> searchWithScores(
            String question,
            String courseId,
            String classId,
            String sourceType,
            Set<String> excludedSourceTypes,
            int topK
    ) throws IOException {
        return searchWithScores(question, courseId, classId, sourceType, excludedSourceTypes, topK, null);
    }

    private List<RetrievedCourseChunk> searchWithScores(
            String question,
            String courseId,
            String classId,
            String sourceType,
            Set<String> excludedSourceTypes,
            int topK,
            Embedding preparedQueryEmbedding
    ) throws IOException {

        String safeQuestion = requireMaxLength(question, "question", DEFAULT_TEXT_MAX_LENGTH);
        String safeCourseId = requireText(courseId, "courseId");

        log.debug("Generating embedding for question");

        Embedding queryEmbedding = preparedQueryEmbedding == null
                ? embeddingService.generateQueryEmbedding(safeQuestion)
                : preparedQueryEmbedding;

        List<Float> queryVector = new ArrayList<>();
        for (float f : queryEmbedding.vector()) {
            queryVector.add(f);
        }

        log.debug("Performing KNN search in Elasticsearch");

        List<Query> filters = buildScopeFilters(safeCourseId, sourceType, excludedSourceTypes);
        if (classId != null && !classId.isBlank()) {
            log.debug("classId={} is kept as metadata but ignored for RAG search filtering", classId);
        }

        if (!indexExists()) {
            log.warn("Elasticsearch index {} does not exist yet. Returning empty RAG context.", index);
            return List.of();
        }

        SearchResponse<Map> response =
                elasticsearchClient.search(s -> s
                                .index(index)
                                .knn(k -> {
                                    k.field("vector")
                                            .queryVector(queryVector)
                                            .k(Math.max(1, topK))
                                            .numCandidates(Math.max(Math.max(1, topK), retrievalNumCandidates));

                                    if (!filters.isEmpty()) {
                                        k.filter(filters);
                                    }

                                    return k;
                                }),
                        Map.class
                );

        List<RetrievedCourseChunk> results = new ArrayList<>();

        response.hits().hits().forEach(hit -> {

            Map source = hit.source();

            if(source != null) {
                RetrievedCourseChunk chunk = toSearchChunk(source, hit.score());
                if (chunk != null && isVisibleForClass(chunk, classId)) {
                    results.add(chunk);
                }
            }
        });

        log.info("Found {} matching chunks sourceType={}", results.size(), sourceType);

        return results;
    }

    private RetrievedCourseChunk toSearchChunk(Map source, Double score) {
        Object childContent = source.get("content");
        Object parentContent = source.get("parentContent");
        boolean childHasText = childContent != null && !childContent.toString().isBlank();
        Object content = childHasText ? childContent : parentContent;
        if (content == null) {
            return null;
        }
        return new RetrievedCourseChunk(
                content.toString(),
                score,
                Objects.toString(source.get("materialId"), null),
                Objects.toString(source.get("courseId"), null),
                Objects.toString(source.get("classId"), null),
                Objects.toString(source.get("teacherId"), null),
                Objects.toString(source.get("materialScope"), null),
                Objects.toString(source.get("sourceType"), null),
                Objects.toString(source.get("documentId"), null),
                Objects.toString(source.get("chapterId"), null),
                Objects.toString(source.get("chapterTitle"), null),
                Objects.toString(source.get("sectionId"), null),
                Objects.toString(source.get("sectionTitle"), null),
                Objects.toString(source.get("chunkId"), null),
                source.get("chunkIndex") instanceof Number number ? number.intValue() : null,
                childHasText
                        ? Objects.toString(source.get("nodeType"), "CHUNK")
                        : "SECTION",
                Objects.toString(source.get("language"), null),
                source.get("technicalTerms") instanceof List<?> terms
                        ? terms.stream().map(String::valueOf).toList()
                        : List.of()
        );
    }

    public List<String> listChapterTitles(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return List.of();
        }
        try {
            if (!indexExists()) {
                return List.of();
            }
            SearchResponse<Void> response = elasticsearchClient.search(request -> request
                            .index(index)
                            .size(0)
                            .query(query -> query.term(term -> term
                                    .field("courseId.keyword")
                                    .value(courseId.trim())))
                            .aggregations("chapters", aggregation -> aggregation.terms(terms -> terms
                                    .field("chapterTitle.keyword")
                                    .size(200))),
                    Void.class);
            if (response.aggregations() == null || response.aggregations().get("chapters") == null) {
                return List.of();
            }
            List<String> titles = new ArrayList<>();
            response.aggregations().get("chapters").sterms().buckets().array().forEach(bucket -> {
                if (bucket.key() != null && !bucket.key().stringValue().isBlank()) {
                    titles.add(bucket.key().stringValue());
                }
            });
            return titles;
        } catch (Exception exception) {
            log.warn("Could not list indexed chapter titles for courseId={}: {}", courseId, exception.getMessage());
            return List.of();
        }
    }

    /** Chapter text already stored at index time. Does not create a query embedding. */
    public List<RetrievedCourseChunk> listStoredChunks(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return List.of();
        }
        try {
            if (!indexExists()) {
                return List.of();
            }
            List<RetrievedCourseChunk> stored = new ArrayList<>();
            int from = 0;
            int pageSize = 500;
            while (from < 4_000) {
                int offset = from;
                SearchResponse<Map> response = elasticsearchClient.search(request -> request
                                .index(index)
                                .from(offset)
                                .size(pageSize)
                                .source(source -> source.filter(filter -> filter.includes(
                                        "content", "chapterTitle", "chapterId", "sectionTitle", "sectionId",
                                        "materialId", "documentId", "chunkId", "chunkIndex",
                                        "courseId", "nodeType", "language", "sourceType")))
                                .query(query -> query.bool(bool -> bool
                                        .filter(filter -> filter.term(term -> term
                                                .field("courseId.keyword")
                                                .value(courseId.trim()))))),
                        Map.class);
                List<? extends co.elastic.clients.elasticsearch.core.search.Hit<Map>> hits =
                        response.hits().hits();
                if (hits == null || hits.isEmpty()) {
                    break;
                }
                for (var hit : hits) {
                    if (hit.source() == null) {
                        continue;
                    }
                    String sourceType = Objects.toString(hit.source().get("sourceType"), "");
                    if ("GOLD_QA".equalsIgnoreCase(sourceType)
                            || "KNOWLEDGE_CANDIDATE".equalsIgnoreCase(sourceType)) {
                        continue;
                    }
                    RetrievedCourseChunk chunk = toSearchChunk(hit.source(), 1.0);
                    if (chunk != null) {
                        stored.add(chunk);
                    }
                }
                if (hits.size() < pageSize) {
                    break;
                }
                from += pageSize;
            }
            return stored;
        } catch (Exception exception) {
            log.warn("Could not read stored chapter chunks for courseId={}: {}", courseId, exception.getMessage());
            return List.of();
        }
    }

    private boolean isVisibleForClass(RetrievedCourseChunk chunk, String requestedClassId) {
        String chunkClassId = chunk.classId();
        if (chunkClassId == null || chunkClassId.isBlank() || "null".equalsIgnoreCase(chunkClassId)) {
            return true;
        }
        return requestedClassId != null && chunkClassId.equalsIgnoreCase(requestedClassId.trim());
    }

    private boolean indexExists() throws IOException {
        long now = System.nanoTime();
        Boolean cached = cachedIndexExists;
        if (cached != null && now < cachedIndexExistsUntilNanos) {
            return cached;
        }
        boolean exists = elasticsearchClient.indices()
                .exists(ExistsRequest.of(e -> e.index(index)))
                .value();
        cachedIndexExists = exists;
        cachedIndexExistsUntilNanos = now + java.time.Duration.ofSeconds(exists ? 300 : 2).toNanos();
        return exists;
    }
    private List<Query> buildScopeFilters(
            String courseId,
            String sourceType,
            Set<String> excludedSourceTypes
    ) {

        List<Query> filters = new ArrayList<>();

        if (courseId != null && !courseId.isBlank()) {
            filters.add(TermQuery.of(t -> t
                    .field("courseId.keyword")
                    .value(courseId)
            )._toQuery());
        }
        if (sourceType != null && !sourceType.isBlank()) {
            filters.add(TermQuery.of(t -> t
                    .field("sourceType.keyword")
                    .value(sourceType)
            )._toQuery());
        }

        if (excludedSourceTypes != null) {
            excludedSourceTypes.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(value -> !value.isBlank())
                    .forEach(value -> {
                        Query excluded = TermQuery.of(t -> t
                                .field("sourceType.keyword")
                                .value(value)
                        )._toQuery();
                        filters.add(Query.of(q -> q.bool(b -> b.mustNot(excluded))));
                    });
        }

        return filters;
    }
}


