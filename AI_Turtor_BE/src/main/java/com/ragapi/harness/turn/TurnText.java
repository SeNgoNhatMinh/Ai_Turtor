package com.ragapi.harness.turn;

import com.ragapi.util.TextSanitizer;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Accent-free phrase matching for the turn planner: Vietnamese with or without diacritics, and English. */
final class TurnText {

    private TurnText() {
    }

    /** Lowercase, no diacritics, đ → d, punctuation → single spaces. */
    static String fold(String text) {
        return TextSanitizer.normalizeAccentInsensitive(text == null ? "" : text).replaceAll("\\s+", " ").trim();
    }

    static boolean hasPhrase(String folded, String phrase) {
        return (" " + folded + " ").contains(" " + phrase + " ");
    }

    static boolean hasAny(String folded, List<String> phrases) {
        for (String phrase : phrases) {
            if (hasPhrase(folded, phrase)) {
                return true;
            }
        }
        return false;
    }

    /** "gợi ý", "hint", "bí quá": the student wants a nudge, not the answer. */
    static final List<String> HINT = List.of(
            "goi y", "hint", "give me a hint", "meo", "bi qua", "bi roi", "bi that su",
            "khong biet lam", "chua biet lam", "ko biet lam", "khong biet bat dau", "huong giai", "huong lam",
            "lam sao de giai", "giai sao", "lam the nao de giai", "stuck");

    /** "không hiểu", "rối quá": the student is lost. */
    static final List<String> CONFUSION = List.of(
            "khong hieu", "chua hieu", "ko hieu", "k hieu", "hok hieu", "hong hieu", "chang hieu", "kho hieu",
            "khong ro", "chua ro", "roi qua", "lu qua", "mo ho", "confused", "dont understand",
            "don t understand", "do not understand", "i m lost", "im lost");

    /** "tóm tắt", "tổng kết": a summary of what was covered. */
    static final List<String> RECAP = List.of(
            "tom tat", "tom lai", "tom gon", "tong ket", "tong hop lai", "on lai nhung gi", "nhac lai",
            "recap", "summary", "summarize", "summarise", "sum up");

    /** Deeper study of the current topic. */
    static final List<String> DEEP_STUDY = List.of(
            "hoc chuyen sau", "hoc tiep", "dao sau", "tim hieu sau hon", "tim hieu them", "nang cao",
            "mo rong them", "go deeper", "deep dive", "learn more");

    /** A quiz, exercises or practice the student asks for. */
    private static final Pattern PRACTICE_REQUEST = Pattern.compile(
            "\\b(?:quiz|trac nghiem|luyen tap|on thi|de thi thu|test me|practice|exercises?|thuc hanh)\\b"
                    + "|\\b(?:cho|tao|ra|giao|them|lam)\\s+(?:(?:toi|em|minh|tui|to)\\s+)?"
                    + "(?:(?:mot vai|vai|mot so|them|it|may|mot)\\s+)?(?:bai tap|cau hoi|cau trac nghiem)\\b"
                    + "|\\bkiem tra\\s+(?:kien thuc|hieu biet|toi|em|minh|lai kien thuc)\\b");

    /** Exercises rather than a quiz: the student will try a task. */
    private static final Pattern EXERCISE_REQUEST = Pattern.compile(
            "\\b(?:bai tap|thuc hanh|exercises?|practice|luyen tap)\\b");

    /** Studying a numbered chapter or lesson. */
    private static final Pattern CHAPTER_STUDY = Pattern.compile(
            "\\b(?:hoc|on|on tap|tim hieu|day|giang)\\s+(?:chuong|bai|phan|unit|chapter|lesson)\\s+\\d+\\b");

    /** The student's own answer to the open question: "đáp án là B", "em chọn C", a lone letter. */
    private static final Pattern ATTEMPT = Pattern.compile(
            "^(?:dap an|cau tra loi|tra loi|em chon|minh chon|toi chon|tui chon|chon|theo em|theo minh|"
                    + "em nghi|minh nghi|toi nghi|em tra loi|bai lam cua em|em lam|ket qua cua em|my answer)\\b"
                    + "|^[a-d]$"
                    + "|\\b(?:dap an|chon|phuong an|answer)\\s+(?:la\\s+|is\\s+)?[a-d]\\b");

    /** Words that carry no concept in a confusion message. */
    private static final Set<String> FILLER = Set.of(
            "em", "minh", "toi", "tui", "to", "ban", "thay", "co", "a", "ah", "oi", "qua", "lam", "gi", "j", "ca",
            "het", "nay", "do", "kia", "phan", "bai", "cho", "voi", "la", "thi", "ma", "nhung", "van", "con", "roi",
            "nhe", "nha", "vay", "sao", "the", "nao", "khong", "ko", "k", "hok", "hong", "chang", "chua", "hieu",
            "ro", "kho", "cai", "day", "duoc", "dc", "hic", "huhu", "that", "su", "luon", "nua", "lai", "giup",
            "giai", "thich", "ne", "di", "mo", "ho", "lu", "i", "m", "im", "dont", "don", "t", "not",
            "understand", "confused", "lost", "this", "it", "part", "at", "all", "please", "help", "me", "huong",
            "dan", "can", "muon", "biet", "doan", "chut", "xiu", "ve", "y");

    static boolean asksPractice(String folded) {
        return PRACTICE_REQUEST.matcher(folded).find();
    }

    static boolean asksExercise(String folded) {
        return EXERCISE_REQUEST.matcher(folded).find();
    }

    static boolean asksChapterStudy(String folded) {
        return CHAPTER_STUDY.matcher(folded).find();
    }

    static boolean looksLikeAttempt(String folded) {
        return ATTEMPT.matcher(folded).find();
    }

    /** True when the message names something beyond filler words, e.g. "em không hiểu JOIN". */
    static boolean namesAConcept(String folded) {
        for (String token : folded.split(" ")) {
            if (!token.isBlank() && !FILLER.contains(token)) {
                return true;
            }
        }
        return false;
    }

    static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip().replaceAll("\\s+", " ");
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max).strip();
    }
}
