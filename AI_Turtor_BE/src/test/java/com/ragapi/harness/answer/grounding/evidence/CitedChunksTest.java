package com.ragapi.harness.answer.grounding.evidence;

import com.ragapi.harness.model.RetrievedCourseChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CitedChunksTest {

    private static RetrievedCourseChunk chunk(String id, String content) {
        return new RetrievedCourseChunk(content, 0.8, "prj301-book", "PRJ301", null, "teacher-1",
                "COURSE_SHARED", "PDF", null, null, null, null, null, id, 3, "TEXT");
    }

    private static final RetrievedCourseChunk LIFECYCLE = chunk("c-lifecycle",
            "The container calls init once.\n\nIt then calls service for each request and destroy at shutdown.");
    private static final RetrievedCourseChunk JSPX = chunk("c-jspx",
            "JSPX documents are JSP pages written as well-formed XML.");

    @Test
    void aCitedPassageIsCutVerbatimFromTheChunkItCameFrom() {
        List<RetrievedCourseChunk> cited = CitedChunks.of(
                List.of("The container calls init once.\nIt then calls service for each request and destroy at shutdown."),
                List.of(JSPX, LIFECYCLE));

        assertThat(cited).singleElement().satisfies(chunk -> {
            assertThat(chunk.chunkId()).isEqualTo("c-lifecycle");
            // The blank line between the paragraphs is the chunk's own text, kept as it is.
            assertThat(chunk.content()).isEqualTo(LIFECYCLE.content());
            assertThat(chunk.materialId()).isEqualTo("prj301-book");
        });
    }

    @Test
    void onlyThePartOfAChunkThatWasCitedIsKept() {
        List<RetrievedCourseChunk> cited = CitedChunks.of(
                List.of("It then calls service for each request and destroy at shutdown."), List.of(LIFECYCLE));

        assertThat(cited).singleElement().satisfies(chunk ->
                assertThat(chunk.content()).isEqualTo("It then calls service for each request and destroy at shutdown."));
    }

    /** Material checked as one text can put two chunks in one passage: each is cited for its own lines. */
    @Test
    void aPassageOverTwoChunksCitesEachForItsOwnLines() {
        List<RetrievedCourseChunk> cited = CitedChunks.of(
                List.of("It then calls service for each request and destroy at shutdown.\n"
                        + "JSPX documents are JSP pages written as well-formed XML."),
                List.of(LIFECYCLE, JSPX));

        assertThat(cited).extracting(RetrievedCourseChunk::chunkId).containsExactly("c-lifecycle", "c-jspx");
    }

    @Test
    void textFromNoRetrievedChunkIsCitedNowhere() {
        assertThat(CitedChunks.of(List.of("Course-material teaching note (PREVIEW for Teacher exam)."),
                List.of(LIFECYCLE, JSPX))).isEmpty();
    }

    /** "}" appears in many chunks; a passage of such lines alone could point at the wrong one. */
    @Test
    void aPassageOfShortLinesAloneIsCitedNowhere() {
        RetrievedCourseChunk code = chunk("c-code", "public void destroy() {\n}\n");

        assertThat(CitedChunks.of(List.of("}"), List.of(code))).isEmpty();
        assertThat(CitedChunks.of(List.of("public void destroy() {\n}"), List.of(code)))
                .singleElement().satisfies(chunk -> assertThat(chunk.content()).isEqualTo("public void destroy() {\n}"));
    }

    @Test
    void aChunkWithoutAnIdIsKeyedByMaterialAndPosition() {
        RetrievedCourseChunk anonymous = new RetrievedCourseChunk("Servlets run inside a web container.", 0.7,
                "prj301-book", "PRJ301", null, "teacher-1", "COURSE_SHARED", "PDF");

        assertThat(CitedChunks.key(anonymous)).isEqualTo("prj301-book#null");
        assertThat(CitedChunks.key(LIFECYCLE)).isEqualTo("c-lifecycle");
    }
}
