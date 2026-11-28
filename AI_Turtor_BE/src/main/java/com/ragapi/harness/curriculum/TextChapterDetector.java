package com.ragapi.harness.curriculum;

import com.ragapi.harness.util.ChapterHeadingUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds chapters in the extracted text of a document that has no PDF bookmarks.
 * Strategies run in order and the first one that yields enough chapters wins:
 * <ol>
 *   <li>labelled headings: "Chapter 3. Basic Logic", "Bài 2: Hàm", "Lesson 4 Loops",
 *       or a label line "CHAPTER 3" followed by the title line;</li>
 *   <li>a printed table of contents ("1. Introduction ....... 3") whose entries
 *       are then located in the body;</li>
 *   <li>top-level numbered headings ("1. Introduction", "2 Variables") that run
 *       1, 2, 3 … through the document with real sections between them.</li>
 * </ol>
 * Every detected chapter is named "Chapter N. Title" so the welcome chips,
 * the outline key and the excerpt lookup all agree on the same title.
 */
final class TextChapterDetector {

    static final int MIN_HEADINGS = 2;
    private static final int MIN_NUMBERED_HEADINGS = 3;
    private static final int MIN_NUMBERED_SECTION_CHARS = 1200;
    private static final int MAX_TITLE_CHARS = 90;
    private static final int MAX_TITLE_WORDS = 14;

    private static final String LESSON_WORDS =
            "chapter|chương|chuong|bài|bai|lesson|unit|module|lecture|topic|session|week|tuần|tuan|buổi|buoi|slot";

    /** "Chapter 3. Basic Logic" / "Bài 2: Hàm" / "Lesson 4 Loops" / running header "Chapter 3 - Basic Logic Page 21". */
    private static final Pattern LABELLED_HEADING = Pattern.compile(
            "(?imu)^[ \\t]*(" + LESSON_WORDS + ")[ \\t]+(\\d{1,3})(?:[ \\t]*[.:\\-–—)][ \\t]*|[ \\t]+)"
                    + "(\\p{L}[^\\n]{0,110}?)[ \\t]*$"
    );
    /** "CHAPTER 3" alone on a line; the title is the next non-blank line. */
    private static final Pattern LABEL_ONLY_LINE = Pattern.compile(
            "(?imu)^[ \\t]*(" + LESSON_WORDS + ")[ \\t]+(\\d{1,3})[ \\t]*[.:]?[ \\t]*$"
    );
    private static final Pattern TRAILING_PAGE_LABEL = Pattern.compile(
            "(?i)(?:[\\s.…·_]+(?:page|trang)?\\s*\\d{1,4})$"
    );
    private static final Pattern TOC_HEADING = Pattern.compile(
            "(?imu)^[ \\t]*(?:table of contents|contents|mục lục|muc luc)[ \\t]*:?[ \\t]*$"
    );
    /** Top-level TOC entry with a page number: "1. Introduction ........ 3" / "Chapter 2 Basics 9". */
    private static final Pattern TOC_ENTRY = Pattern.compile(
            "(?iu)^\\s*(?:(?:" + LESSON_WORDS + ")\\s+)?(\\d{1,2})(?![.]\\d)[.):]?\\s+(\\p{L}.*?)"
                    + "\\s*(?:[.…·_]{2,}\\s*|\\s+)(\\d{1,4})\\s*$"
    );
    /** Top-level numbered heading line in the body: "1. Introduction" / "2 Variables". */
    private static final Pattern NUMBERED_HEADING = Pattern.compile(
            "(?mu)^[ \\t]*(\\d{1,2})(?![.]\\d)[.)]?[ \\t]+(\\p{Lu}[^\\n]{1,90}?)[ \\t]*$"
    );

    /** A chapter heading found in extracted text; offset is where its section starts. */
    record TextHeading(int number, String title, int offset) {
    }

    private TextChapterDetector() {
    }

    static List<TextHeading> detect(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        List<TextHeading> labelled = labelledHeadings(content);
        if (labelled.size() >= MIN_HEADINGS) {
            return labelled;
        }
        List<TextHeading> fromToc = tableOfContentsHeadings(content);
        if (fromToc.size() >= MIN_HEADINGS) {
            return fromToc;
        }
        List<TextHeading> numbered = numberedHeadings(content);
        if (numbered.size() >= MIN_NUMBERED_HEADINGS) {
            return numbered;
        }
        return List.of();
    }

    /** Which strategy produced the chapters, for diagnostics. */
    static String strategy(String content) {
        if (content == null || content.isBlank()) {
            return "none";
        }
        if (labelledHeadings(content).size() >= MIN_HEADINGS) {
            return "labelled";
        }
        if (tableOfContentsHeadings(content).size() >= MIN_HEADINGS) {
            return "table-of-contents";
        }
        if (numberedHeadings(content).size() >= MIN_NUMBERED_HEADINGS) {
            return "numbered";
        }
        return "none";
    }

    // ---------------------------------------------------------------- labelled

    static List<TextHeading> labelledHeadings(String content) {
        Map<Integer, TextHeading> byNumber = new LinkedHashMap<>();
        Matcher matcher = LABELLED_HEADING.matcher(content);
        while (matcher.find()) {
            int number = Integer.parseInt(matcher.group(2));
            if (number <= 0 || byNumber.containsKey(number)) {
                continue;
            }
            String name = cleanTitle(matcher.group(3));
            if (!isTitleLike(name)) {
                continue;
            }
            byNumber.put(number, heading(matcher.group(1), number, name, matcher.start()));
        }
        Matcher labelOnly = LABEL_ONLY_LINE.matcher(content);
        while (labelOnly.find()) {
            int number = Integer.parseInt(labelOnly.group(2));
            if (number <= 0 || byNumber.containsKey(number)) {
                continue;
            }
            String name = cleanTitle(nextNonBlankLine(content, labelOnly.end()));
            if (!isTitleLike(name)) {
                continue;
            }
            byNumber.put(number, heading(labelOnly.group(1), number, name, labelOnly.start()));
        }
        return sorted(byNumber);
    }

    // ------------------------------------------------------- table of contents

    static List<TextHeading> tableOfContentsHeadings(String content) {
        Matcher tocHeading = TOC_HEADING.matcher(content);
        int searchLimit = Math.max(20_000, content.length() / 4);
        if (!tocHeading.find() || tocHeading.start() > searchLimit) {
            return List.of();
        }
        List<int[]> entryNumbers = new ArrayList<>();
        List<String> entryTitles = new ArrayList<>();
        int position = tocHeading.end();
        int tocEnd = position;
        int missesAfterEntries = 0;
        int linesRead = 0;
        while (position < content.length() && linesRead < 400) {
            int lineEnd = content.indexOf('\n', position);
            if (lineEnd < 0) lineEnd = content.length();
            String line = content.substring(position, lineEnd);
            position = lineEnd + 1;
            linesRead++;
            if (line.isBlank()) {
                continue;
            }
            Matcher entry = TOC_ENTRY.matcher(line);
            if (entry.matches()) {
                int number = Integer.parseInt(entry.group(1));
                String title = cleanTitle(entry.group(2));
                boolean known = entryNumbers.stream().anyMatch(n -> n[0] == number);
                if (number > 0 && !known && isTitleLike(title)) {
                    entryNumbers.add(new int[]{number});
                    entryTitles.add(title);
                }
                tocEnd = position;
                missesAfterEntries = 0;
            } else if (!entryNumbers.isEmpty() && ++missesAfterEntries > 25) {
                break;
            }
        }
        if (entryTitles.size() < MIN_HEADINGS) {
            return List.of();
        }
        Map<Integer, TextHeading> byNumber = new LinkedHashMap<>();
        int searchFrom = Math.min(tocEnd, content.length());
        for (int i = 0; i < entryTitles.size(); i++) {
            int number = entryNumbers.get(i)[0];
            String title = entryTitles.get(i);
            int offset = findHeadingLine(content, title, number, searchFrom);
            if (offset < 0) {
                continue;
            }
            byNumber.put(number, heading(number, title, offset));
            searchFrom = offset + 1;
        }
        return sorted(byNumber);
    }

    /** Start of the body line that carries this TOC title (optionally numbered), or -1. */
    private static int findHeadingLine(String content, String title, int number, int from) {
        String wanted = normalize(title);
        if (wanted.isBlank()) {
            return -1;
        }
        int position = from;
        while (position < content.length()) {
            int lineEnd = content.indexOf('\n', position);
            if (lineEnd < 0) lineEnd = content.length();
            String line = normalize(content.substring(position, lineEnd));
            if (!line.isBlank() && line.length() <= wanted.length() + 24) {
                String withoutNumber = line.replaceFirst(
                        "^(?:(?:" + LESSON_WORDS + ")\\s+)?" + number + "\\s+", "");
                if (withoutNumber.equals(wanted) || line.equals(wanted)) {
                    return position;
                }
            }
            position = lineEnd + 1;
        }
        return -1;
    }

    // ---------------------------------------------------------------- numbered

    static List<TextHeading> numberedHeadings(String content) {
        Map<Integer, TextHeading> byNumber = new LinkedHashMap<>();
        Matcher matcher = NUMBERED_HEADING.matcher(content);
        int expected = 1;
        int lastOffset = -1;
        while (matcher.find()) {
            int number = Integer.parseInt(matcher.group(1));
            if (number != expected) {
                continue;
            }
            if (lastOffset >= 0 && matcher.start() - lastOffset < MIN_NUMBERED_SECTION_CHARS) {
                continue;
            }
            String title = cleanTitle(matcher.group(2));
            if (!isTitleLike(title) || title.matches(".*[.,;:!?]$")) {
                continue;
            }
            byNumber.put(number, heading(number, title, matcher.start()));
            lastOffset = matcher.start();
            expected++;
        }
        List<TextHeading> headings = sorted(byNumber);
        if (headings.size() < MIN_NUMBERED_HEADINGS) {
            return List.of();
        }
        // The last section must also be a real section, not a trailing list item.
        TextHeading last = headings.get(headings.size() - 1);
        if (content.length() - last.offset() < MIN_NUMBERED_SECTION_CHARS / 2) {
            return headings.subList(0, headings.size() - 1);
        }
        return headings;
    }

    // ------------------------------------------------------------------ shared

    private static TextHeading heading(int number, String name, int offset) {
        return heading("chapter", number, name, offset);
    }

    /** Vietnamese "Chương" stays as written; every other label is normalized to "Chapter". */
    private static TextHeading heading(String label, int number, String name, int offset) {
        String lower = label == null ? "" : label.toLowerCase(Locale.ROOT);
        String word = lower.equals("chương") || lower.equals("chuong") ? "Chương" : "Chapter";
        return new TextHeading(number, word + " " + number + ". " + name, offset);
    }

    private static List<TextHeading> sorted(Map<Integer, TextHeading> byNumber) {
        List<TextHeading> headings = new ArrayList<>(byNumber.values());
        headings.sort(Comparator.comparingInt(TextHeading::offset));
        return List.copyOf(headings);
    }

    private static String cleanTitle(String raw) {
        if (raw == null) {
            return "";
        }
        String name = TRAILING_PAGE_LABEL.matcher(raw.trim()).replaceFirst("").trim();
        return name.replaceAll("\\s{2,}", " ").trim();
    }

    static boolean isTitleLike(String name) {
        if (name == null || name.isBlank() || name.length() > MAX_TITLE_CHARS) {
            return false;
        }
        if (name.codePoints().filter(Character::isLetter).count() < 3) {
            return false;
        }
        if (name.split("\\s+").length > MAX_TITLE_WORDS) {
            return false;
        }
        // A sentence that happens to start with "Chapter 3 shows…" is not a heading.
        return !name.matches(".*[,;]$") && !ChapterHeadingUtils.isSentenceLikeHeading(name);
    }

    private static String nextNonBlankLine(String content, int from) {
        int position = from;
        int scanned = 0;
        while (position < content.length() && scanned < 4) {
            int lineEnd = content.indexOf('\n', position);
            if (lineEnd < 0) lineEnd = content.length();
            String line = content.substring(position, lineEnd).trim();
            position = lineEnd + 1;
            if (!line.isEmpty()) {
                return line;
            }
            scanned++;
        }
        return "";
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
