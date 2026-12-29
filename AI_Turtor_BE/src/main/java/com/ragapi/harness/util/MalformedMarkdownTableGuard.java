package com.ragapi.harness.util;

import java.util.ArrayList;
import java.util.List;

/** Rejects generated tables whose cells cannot be aligned with their header. */
public final class MalformedMarkdownTableGuard {
    private MalformedMarkdownTableGuard() {
    }

    public static boolean hasMalformedTable(String markdown) {
        if (markdown == null || markdown.isBlank()) return false;
        List<Integer> widths = new ArrayList<>();
        boolean inFence = false;
        for (String line : markdown.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                if (inconsistent(widths)) return true;
                widths.clear();
                inFence = !inFence;
                continue;
            }
            if (!inFence && tableRow(trimmed)) {
                widths.add(cellCount(trimmed));
            } else {
                if (inconsistent(widths)) return true;
                widths.clear();
            }
        }
        return inconsistent(widths);
    }

    private static boolean tableRow(String line) {
        return line.startsWith("|") && line.endsWith("|") && cellCount(line) >= 2;
    }

    private static int cellCount(String line) {
        int pipes = 0;
        boolean inCode = false;
        for (int i = 0; i < line.length(); i++) {
            char current = line.charAt(i);
            if (current == '`' && (i == 0 || line.charAt(i - 1) != '\\')) inCode = !inCode;
            if (current == '|' && !inCode && (i == 0 || line.charAt(i - 1) != '\\')) pipes++;
        }
        return Math.max(0, pipes - 1);
    }

    private static boolean inconsistent(List<Integer> widths) {
        if (widths.size() < 2) return false;
        int expected = widths.get(0);
        return widths.stream().anyMatch(width -> width != expected);
    }
}
