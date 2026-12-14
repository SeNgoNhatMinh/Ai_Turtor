package com.ragapi.harness.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Labels generated code examples without pretending they occur verbatim in the textbook. */
public final class SourceExampleAttribution {
    private static final Pattern FENCE = Pattern.compile("(?m)^( {0,3})```[^\\r\\n]*\\R([\\s\\S]*?)\\R {0,3}```[ \\t]*$");
    private static final Pattern PROSE_EXAMPLE = Pattern.compile("(?im)^( {0,3})(?:ví dụ|example|giả sử|suppose)\\s*[:：]");
    private static final String LABEL = "**Ví dụ bổ sung do AI tạo (không trích nguyên văn tài liệu).**\n\n";

    private SourceExampleAttribution() {
    }

    public static String labelGeneratedCode(String answer, String source) {
        if (answer == null || answer.isBlank()) return answer;
        String normalizedSource = normalize(source);
        Matcher matcher = FENCE.matcher(answer);
        StringBuilder output = new StringBuilder();
        int previous = 0;
        while (matcher.find()) {
            output.append(answer, previous, matcher.start());
            String code = normalize(matcher.group(2));
            if (!code.isBlank() && !normalizedSource.contains(code)) {
                output.append(matcher.group(1)).append(LABEL);
            }
            output.append(matcher.group());
            previous = matcher.end();
        }
        String labelled = output.append(answer, previous, answer.length()).toString();
        Matcher prose = PROSE_EXAMPLE.matcher(labelled);
        output = new StringBuilder();
        previous = 0;
        while (prose.find()) {
            output.append(labelled, previous, prose.start());
            int lineEnd = labelled.indexOf('\n', prose.start());
            String exampleLine = labelled.substring(prose.start(), lineEnd < 0 ? labelled.length() : lineEnd);
            if (!normalizedSource.contains(normalize(exampleLine))) {
                output.append(prose.group(1)).append(LABEL);
            }
            previous = prose.start();
        }
        return output.append(labelled, previous, labelled.length()).toString();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").strip();
    }
}
