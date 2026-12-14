package com.ragapi.harness.answer.grounding.verification;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Markdown split into the units the grounding check judges and the structure around them
 * (blank lines, headings, rules, table headers). It rebuilds the markdown without the units the
 * check did not accept, so nothing is removed by guessing where a quoted sentence was.
 */
public final class SegmentedContent {

    sealed interface Line permits Structure, Prose, Block {
    }

    /**
     * A line that states nothing on its own. A table header and separator name the rows they
     * head ({@code rowIds}) and go when every row is removed.
     */
    record Structure(String text, int headingLevel, List<String> rowIds) implements Line {
        boolean blank() {
            return text.isBlank() && headingLevel == 0 && rowIds.isEmpty();
        }
    }

    /** A line of sentences after its indentation, quote or list marker. */
    record Prose(String prefix, boolean listItem, List<VerificationUnit> units) implements Line {
    }

    /** A code block, a formula block or a table row: one unit. */
    record Block(VerificationUnit unit) implements Line {
    }

    /** A sentence that draws on the one before it: "Vì vậy, ...", "Điều này ...", "Therefore ...". */
    private static final Pattern CONTINUATION = Pattern.compile(
            "^[*_\\s]*(?:vì\\s+vậy|vì\\s+thế|do\\s+đó|do\\s+vậy|bởi\\s+vậy|bởi\\s+thế|như\\s+vậy|từ\\s+đó"
                    + "|nhờ\\s+đó|nhờ\\s+vậy|kết\\s+quả\\s+là|điều\\s+này|điều\\s+đó|nghĩa\\s+là|tức\\s+là"
                    + "|therefore|thus|hence|consequently|as\\s+a\\s+result|this\\s+means)(?![\\p{L}])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /**
     * A sentence whose opening points back at what came before: a pronoun subject ("Nó ...") or,
     * before its first comma, "này", "đó", "ấy" ("Nhờ cơ chế này, ...") or "<đoạn, ví dụ, bảng...> trên"
     * ("Trong đoạn trên, ..."). A bare "trên" ("chạy trên Tomcat") is a preposition, not a reference.
     */
    private static final Pattern BACK_REFERENCE = Pattern.compile(
            "^[*_\\s]*(?:(?:nó|chúng|it|they|this|these|that|those|such)(?![\\p{L}])"
                    + "|[^,:;.!?]{0,40}?(?<![\\p{L}])(?:này|đó|ấy)(?![\\p{L}])"
                    + "|[^,:;.!?]{0,40}?(?<![\\p{L}])(?:ở|như|kể|nói|nêu|đoạn|ví\\s+dụ|bảng|mã|code|hình|sơ\\s+đồ"
                    + "|bước|công\\s+thức|lệnh|chương\\s+trình|danh\\s+sách|phần|mục|cách|kết\\s+quả|trường\\s+hợp)"
                    + "\\s+trên(?![\\p{L}])"
                    + "|[^,:;.!?]{0,40}?(?<![\\p{L}])(?:in|with|from|by|for|using)\\s+(?:this|these|that|those"
                    + "|the\\s+above)(?![\\p{L}]))",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final String original;
    private final List<Line> lines;
    private final List<VerificationUnit> units;
    /** Introducing sentence ("Ví dụ:") -> the units of the list, table, code or paragraph it introduces. */
    private final Map<String, List<String>> introduced;
    /** Continuing sentence -> the unit right before it in the same paragraph. */
    private final Map<String, String> continues;

    SegmentedContent(String original, List<Line> lines) {
        this.original = original == null ? "" : original;
        this.lines = List.copyOf(lines);
        List<VerificationUnit> all = new ArrayList<>();
        for (Line line : this.lines) {
            if (line instanceof Prose prose) {
                all.addAll(prose.units());
            } else if (line instanceof Block block) {
                all.add(block.unit());
            }
        }
        this.units = List.copyOf(all);
        this.introduced = introducers(this.lines);
        this.continues = continuations(this.lines);
    }

    public List<VerificationUnit> units() {
        return units;
    }

    /**
     * The rejected units plus the units that depend on them: a sentence that continues, concludes
     * from or points back at a rejected unit right before it in the same paragraph ("Vì vậy, ...",
     * "Nhờ cơ chế này, ..."), a paragraph that opens by pointing back at a rejected code block,
     * formula or table right above it ("Trong đoạn trên, ..."), and a sentence
     * that only introduces what follows it ("Ví dụ bảng MovieStar:") when everything it
     * introduces is rejected. The checker is told to judge such units unsupported; this holds
     * even when it does not.
     */
    public Set<String> withDependents(Set<String> rejected) {
        Set<String> all = new LinkedHashSet<>(rejected);
        boolean grew;
        do {
            int before = all.size();
            for (VerificationUnit unit : units) {
                String previous = continues.get(unit.id());
                if (previous != null && all.contains(previous)) {
                    all.add(unit.id());
                }
            }
            introduced.forEach((introducer, block) -> {
                if (!block.isEmpty() && all.containsAll(block)) {
                    all.add(introducer);
                }
            });
            grew = all.size() > before;
        } while (grew);
        return all;
    }

    /**
     * The markdown without the given units. A line, table header or heading left with nothing
     * under it goes too. Without removals the original text is returned unchanged.
     */
    public String without(Set<String> removed) {
        if (removed == null || removed.isEmpty()) {
            return original;
        }
        List<String> texts = new ArrayList<>();
        List<Integer> levels = new ArrayList<>();
        for (Line line : lines) {
            String kept = keptText(line, removed);
            if (kept != null) {
                texts.add(kept);
                levels.add(line instanceof Structure structure ? structure.headingLevel() : 0);
            }
        }
        boolean[] dropped = emptySections(texts, levels);
        List<String> out = new ArrayList<>();
        for (int index = 0; index < texts.size(); index++) {
            if (!dropped[index]) {
                out.add(texts.get(index));
            }
        }
        return String.join("\n", out).replaceAll("\\n{3,}", "\n\n").strip();
    }

    private static String keptText(Line line, Set<String> removed) {
        if (line instanceof Structure structure) {
            boolean headsOnlyRemovedRows = !structure.rowIds().isEmpty() && removed.containsAll(structure.rowIds());
            return headsOnlyRemovedRows ? null : structure.text();
        }
        if (line instanceof Block block) {
            return removed.contains(block.unit().id()) ? null : block.unit().text();
        }
        Prose prose = (Prose) line;
        List<String> kept = prose.units().stream()
                .filter(unit -> !removed.contains(unit.id()))
                .map(VerificationUnit::text)
                .toList();
        return kept.isEmpty() ? null : prose.prefix() + String.join(" ", kept);
    }

    /** Headings with nothing left before the next heading of the same or a higher level. */
    private static boolean[] emptySections(List<String> texts, List<Integer> levels) {
        boolean[] dropped = new boolean[texts.size()];
        for (int index = texts.size() - 1; index >= 0; index--) {
            int level = levels.get(index);
            if (level == 0) {
                continue;
            }
            int next = index + 1;
            while (next < texts.size() && (dropped[next] || texts.get(next).isBlank())) {
                next++;
            }
            dropped[index] = next == texts.size() || (levels.get(next) > 0 && levels.get(next) <= level);
        }
        return dropped;
    }

    private static Map<String, List<String>> introducers(List<Line> lines) {
        Map<String, List<String>> introduced = new HashMap<>();
        for (int index = 0; index < lines.size(); index++) {
            if (lines.get(index) instanceof Prose prose && !prose.units().isEmpty()) {
                VerificationUnit last = prose.units().get(prose.units().size() - 1);
                if (introducesWhatFollows(last.text())) {
                    introduced.put(last.id(), followingBlock(lines, index + 1));
                }
            }
        }
        return introduced;
    }

    /**
     * Each continuing or back-pointing sentence and the unit before it; a blank line or a heading
     * ends a paragraph. A paragraph that opens by pointing back ("Trong đoạn trên, ...") right
     * after a code block, formula or table depends on that block.
     */
    private static Map<String, String> continuations(List<Line> lines) {
        Map<String, String> continues = new HashMap<>();
        String previous = null;
        boolean previousIsBlock = false;
        String blockAbove = null;
        for (Line line : lines) {
            if (line instanceof Structure structure) {
                if (structure.headingLevel() > 0) {
                    blockAbove = null;
                } else if (structure.rowIds().isEmpty() && previous != null) {
                    blockAbove = previousIsBlock ? previous : null;
                }
                if (structure.rowIds().isEmpty()) {
                    previous = null;
                }
            } else if (line instanceof Block block) {
                previous = block.unit().id();
                previousIsBlock = true;
                blockAbove = null;
            } else {
                for (VerificationUnit unit : ((Prose) line).units()) {
                    String text = Normalizer.normalize(unit.text(), Normalizer.Form.NFC);
                    boolean pointsBack = BACK_REFERENCE.matcher(text).find();
                    if (previous != null && (pointsBack || CONTINUATION.matcher(text).find())) {
                        continues.put(unit.id(), previous);
                    } else if (previous == null && blockAbove != null && pointsBack) {
                        continues.put(unit.id(), blockAbove);
                    }
                    previous = unit.id();
                    previousIsBlock = false;
                    blockAbove = null;
                }
            }
        }
        return continues;
    }

    private static boolean introducesWhatFollows(String text) {
        String plain = text.replaceAll("[*_`\\s]+$", "");
        return plain.endsWith(":") || plain.endsWith("：");
    }

    /**
     * The units of the list, table, code block or paragraph after an introducing sentence;
     * nothing when a heading or the end comes first.
     */
    private static List<String> followingBlock(List<Line> lines, int from) {
        int index = from;
        while (index < lines.size() && lines.get(index) instanceof Structure structure && structure.blank()) {
            index++;
        }
        List<String> ids = new ArrayList<>();
        if (index == lines.size()) {
            return ids;
        }
        Line first = lines.get(index);
        if (first instanceof Prose prose && !prose.listItem()) {
            prose.units().forEach(unit -> ids.add(unit.id()));
            return ids;
        }
        boolean list = first instanceof Prose;
        for (; index < lines.size(); index++) {
            Line line = lines.get(index);
            if (line instanceof Structure structure) {
                boolean tablePart = !structure.rowIds().isEmpty();
                boolean gapInList = list && structure.blank();
                if (structure.headingLevel() > 0 || !(tablePart || gapInList)) {
                    break;
                }
            } else if (line instanceof Prose prose) {
                if (!list || !prose.listItem()) {
                    break;
                }
                prose.units().forEach(unit -> ids.add(unit.id()));
            } else {
                ids.add(((Block) line).unit().id());
            }
        }
        return ids;
    }
}
