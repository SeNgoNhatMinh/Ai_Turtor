package com.ragapi.harness.answer.grounding.verification;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A model-free check of the grounding verdict. The checker can be the same small model that wrote
 * the lesson, and it once judged a whole "blockchain" lesson supported by CSD201 passages that never
 * mention blockchain. Technical terms survive translation ("Servlet là một chương trình Java nhỏ"
 * keeps Servlet and Java), so a supported unit should share at least one Latin-script term with the
 * material the check read. One paraphrase without a shared term is normal; a lesson whose supported
 * units mostly use terms the material never does was not taken from it.
 *
 * <p>The units are compared with all the passages the check read, not only the ones it cited: the
 * checker sometimes cites the wrong passage for a sentence another passage supports, and that is
 * not a fabrication.
 */
public final class CitationAnchorCheck {

    /** A word written only in ASCII letters and digits, at least four characters. */
    private static final Pattern ANCHOR = Pattern.compile("(?<![\\p{L}\\p{N}])[A-Za-z][A-Za-z0-9]{3,}(?![\\p{L}\\p{N}])");
    /**
     * A Vietnamese syllable without diacritics ("trong", "theo", "khai", "tham", "nghia"): ordinary
     * prose, not a technical term.
     */
    private static final Pattern VIETNAMESE_SYLLABLE =
            Pattern.compile("(?:ngh|ng|nh|ch|gh|gi|kh|ph|qu|th|tr|[bcdghklmnpqrstvx])?[aeiouy]{1,3}(?:ch|ng|nh|[cmnpt])?");
    /** English words Vietnamese lessons use as ordinary prose. */
    private static final Set<String> PROSE = Set.of("code");
    /** Fewer anchored units than this say too little to judge. */
    static final int MIN_ANCHORED_UNITS = 3;
    /** Below this share of anchored units matching the material, the lesson is not grounded. */
    static final double MIN_MATCHING_SHARE = 0.34;

    /** One supported unit and the text of the passages the check read with it. */
    public record CheckedUnit(String text, List<String> material) {
    }

    /** True when the supported units mostly use technical terms the material never does. */
    public static boolean lessonLooksUnrelated(List<CheckedUnit> units) {
        int anchored = 0;
        int matching = 0;
        for (CheckedUnit unit : units) {
            Set<String> anchors = anchors(unit.text());
            if (anchors.isEmpty() || unit.material() == null || unit.material().isEmpty()) {
                continue;
            }
            anchored++;
            String material = fold(String.join("\n", unit.material()));
            if (anchors.stream().anyMatch(anchor -> material.contains(stem(anchor)))) {
                matching++;
            }
        }
        return anchored >= MIN_ANCHORED_UNITS && matching < MIN_MATCHING_SHARE * anchored;
    }

    static Set<String> anchors(String text) {
        Set<String> anchors = new LinkedHashSet<>();
        if (text == null) {
            return anchors;
        }
        Matcher matcher = ANCHOR.matcher(Normalizer.normalize(text, Normalizer.Form.NFC));
        while (matcher.find()) {
            String word = matcher.group().toLowerCase(Locale.ROOT);
            if (!PROSE.contains(word) && !VIETNAMESE_SYLLABLE.matcher(word).matches()) {
                anchors.add(word);
            }
        }
        return anchors;
    }

    /** "objects" and "object", "hashing" and "hash" meet on a short stem. */
    private static String stem(String anchor) {
        return anchor.length() > 6 ? anchor.substring(0, 6) : anchor;
    }

    private static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private CitationAnchorCheck() {
    }
}
