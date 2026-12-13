package com.ragapi.harness.answer.grounding.evidence;

import com.ragapi.harness.model.RetrievedCourseChunk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the evidence passages a grounding check cited into the retrieved chunks they came from,
 * so a delivered answer cites exactly the text it was checked against, never a chunk picked by
 * word overlap. A passage is cut from the checked material at line ends, so each of its lines
 * lies in one retrieved chunk; the chunk is returned with only the text those lines span, cut
 * verbatim from the chunk so its paragraphs and page text stay intact. A line too short to
 * tell chunks apart ("}", "end if") only counts with a longer line from the same chunk, so a
 * passage of short lines alone is cited nowhere rather than possibly in the wrong place.
 * Text from no retrieved chunk (a teacher's draft note) is cited nowhere either.
 */
public final class CitedChunks {

    static final int ANCHOR_LINE_CHARS = 20;

    private CitedChunks() {
    }

    public static List<RetrievedCourseChunk> of(List<String> citedPassages, List<RetrievedCourseChunk> chunks) {
        if (citedPassages == null || citedPassages.isEmpty() || chunks == null || chunks.isEmpty()) {
            return List.of();
        }
        Map<String, RetrievedCourseChunk> cited = new LinkedHashMap<>();
        for (String passage : citedPassages) {
            if (passage == null || passage.isBlank()) {
                continue;
            }
            List<String> lines = passage.lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
            for (RetrievedCourseChunk chunk : chunks) {
                if (chunk == null || chunk.content() == null || chunk.content().isBlank()) {
                    continue;
                }
                List<String> inChunk = new ArrayList<>();
                boolean anchored = false;
                for (String line : lines) {
                    if (chunk.content().contains(line)) {
                        inChunk.add(line);
                        anchored |= line.length() >= ANCHOR_LINE_CHARS;
                    }
                }
                if (anchored) {
                    String text = span(chunk.content(), inChunk);
                    cited.putIfAbsent(key(chunk) + "|" + text, chunk.withContent(text));
                }
            }
        }
        return List.copyOf(cited.values());
    }

    /**
     * The chunk text from the first of the lines to the end of the last, found in order; the lines
     * themselves, one per line, when they do not occur in order.
     */
    private static String span(String content, List<String> lines) {
        int start = content.indexOf(lines.get(0));
        int end = start + lines.get(0).length();
        for (String line : lines.subList(1, lines.size())) {
            int at = content.indexOf(line, end);
            if (at < 0) {
                return String.join("\n", lines);
            }
            end = at + line.length();
        }
        return content.substring(start, end);
    }

    /** The chunk's id, or its material and position when it has none. */
    public static String key(RetrievedCourseChunk chunk) {
        if (chunk.chunkId() != null && !chunk.chunkId().isBlank()) {
            return chunk.chunkId();
        }
        return chunk.materialId() + "#" + chunk.chunkIndex();
    }
}
