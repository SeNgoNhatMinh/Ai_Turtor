package com.ragapi.administration.common;

import java.util.Locale;

/** Small input helpers shared by the admin management services. */
public final class Text {

    private Text() {
    }

    public static String trim(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String required(String value, String label, int maxLength) {
        String trimmed = trim(value);
        if (trimmed == null) {
            throw new IllegalArgumentException(label + " không được để trống.");
        }
        return maxLength(trimmed, label, maxLength);
    }

    public static String maxLength(String value, String label, int maxLength) {
        if (value != null && value.length() > maxLength) {
            throw new IllegalArgumentException(label + " tối đa " + maxLength + " ký tự.");
        }
        return value;
    }

    public static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }

    /** Lower case without Vietnamese accents, for search that ignores both. */
    public static String fold(String value) {
        if (value == null) return "";
        String decomposed = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
        return decomposed.toLowerCase(Locale.ROOT).strip();
    }
}
