package com.ragapi.harness.util;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A question that cites a chapter number the course does not have ("theo chương 40…") rests on a
 * false premise. The tutor only sees retrieved excerpts (and the scope check may reword the
 * question without the number), so the platform detects it from the student's own words.
 */
public final class MissingChapterNote {

    private static final Pattern QUESTION_CHAPTER = Pattern.compile("\\b(?:chuong|chapter)\\s*0*(\\d{1,3})\\b");
    private static final Pattern TITLE_CHAPTER = Pattern.compile("\\b(?:chuong|chapter)\\s*0*(\\d{1,3})\\b");

    /** {@code chapter}: the number the student cited; {@code highest}: the course's last numbered chapter. */
    public record Missing(int chapter, int highest) {
    }

    /** The cited chapter number when no chapter title of the course carries it. */
    public static Optional<Missing> forQuestion(String question, List<String> chapterTitles) {
        if (question == null || chapterTitles == null || chapterTitles.isEmpty()) {
            return Optional.empty();
        }
        Matcher asked = QUESTION_CHAPTER.matcher(fold(question));
        if (!asked.find()) {
            return Optional.empty();
        }
        int number = Integer.parseInt(asked.group(1));
        int highest = 0;
        for (String title : chapterTitles) {
            if (title == null) {
                continue;
            }
            Matcher numbered = TITLE_CHAPTER.matcher(fold(title));
            while (numbered.find()) {
                int chapter = Integer.parseInt(numbered.group(1));
                if (chapter == number) {
                    return Optional.empty();
                }
                highest = Math.max(highest, chapter);
            }
        }
        // Unnumbered titles prove nothing; a number below the last chapter may be a gap in the outline.
        if (highest == 0 || number <= highest) {
            return Optional.empty();
        }
        return Optional.of(new Missing(number, highest));
    }

    private static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D')
                .toLowerCase(Locale.ROOT);
    }

    private MissingChapterNote() {
    }
}
