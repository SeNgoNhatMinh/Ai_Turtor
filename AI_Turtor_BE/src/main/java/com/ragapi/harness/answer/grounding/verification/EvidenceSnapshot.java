package com.ragapi.harness.answer.grounding.verification;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The course material one grounding check reads, split into passages E1, E2, ... that a verdict
 * cites. Every line of the material is kept: passages are cut at line ends, and a line
 * longer than a passage at a space. Material given as blocks (one per retrieved chunk) is split
 * block by block, so a passage never spans two chunks and a citation points into one chunk.
 * The fingerprint identifies exactly what the checker read.
 */
public record EvidenceSnapshot(List<Passage> passages, String fingerprint) {

    public record Passage(String id, String text) {
    }

    /** Small enough for a citation to point somewhere specific, large enough to keep labels cheap. */
    static final int PASSAGE_CHARS = 900;
    private static final int FINGERPRINT_BYTES = 6;

    public EvidenceSnapshot {
        passages = List.copyOf(passages);
    }

    public static EvidenceSnapshot of(String material) {
        return ofBlocks(material == null ? List.of() : List.of(material));
    }

    /** Material in blocks (one per retrieved chunk); a passage never spans two blocks. */
    public static EvidenceSnapshot ofBlocks(List<String> blocks) {
        List<Passage> passages = new ArrayList<>();
        for (String block : blocks) {
            if (block == null || block.isBlank()) {
                continue;
            }
            for (String text : split(block.strip())) {
                passages.add(new Passage("E" + (passages.size() + 1), text));
            }
        }
        return new EvidenceSnapshot(passages, buildEvidenceFingerprint(render(passages)));
    }

    public boolean isEmpty() {
        return passages.isEmpty();
    }

    public Set<String> ids() {
        Set<String> ids = new LinkedHashSet<>();
        passages.forEach(passage -> ids.add(passage.id()));
        return ids;
    }

    /** The material as the checker reads it: "[E1] ..." passages separated by blank lines. */
    public String render() {
        return render(passages);
    }

    /** True when a passage contains the value exactly. */
    public boolean contains(String value) {
        return passages.stream().anyMatch(passage -> passage.text().contains(value));
    }

    /** The material characters, without the passage labels. */
    public int materialChars() {
        return passages.stream().mapToInt(passage -> passage.text().length()).sum();
    }

    private static String render(List<Passage> passages) {
        StringBuilder rendered = new StringBuilder();
        for (Passage passage : passages) {
            if (!rendered.isEmpty()) {
                rendered.append("\n\n");
            }
            rendered.append('[').append(passage.id()).append("] ").append(passage.text());
        }
        return rendered.toString();
    }

    private static List<String> split(String material) {
        List<String> passages = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : material.split("\\R")) {
            for (String piece : pieces(line)) {
                if (!current.isEmpty() && current.length() + 1 + piece.length() > PASSAGE_CHARS) {
                    add(passages, current);
                }
                if (!current.isEmpty()) {
                    current.append('\n');
                }
                current.append(piece);
            }
        }
        add(passages, current);
        return passages;
    }

    /** A line longer than a passage, cut at spaces; a piece without a space is kept whole. */
    private static List<String> pieces(String line) {
        List<String> pieces = new ArrayList<>();
        String rest = line;
        while (rest.length() > PASSAGE_CHARS) {
            int cut = rest.lastIndexOf(' ', PASSAGE_CHARS);
            if (cut <= 0) {
                break;
            }
            pieces.add(rest.substring(0, cut));
            rest = rest.substring(cut + 1);
        }
        pieces.add(rest);
        return pieces;
    }

    private static void add(List<String> passages, StringBuilder current) {
        String text = current.toString().strip();
        if (!text.isEmpty()) {
            passages.add(text);
        }
        current.setLength(0);
    }

    /** buildEvidenceFingerprint: SHA-256 of the labelled material, shortened for traces. */
    static String buildEvidenceFingerprint(String rendered) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(rendered.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, FINGERPRINT_BYTES);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }
}
