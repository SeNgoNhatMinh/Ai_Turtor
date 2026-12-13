package com.ragapi.service.llm;

import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads how long a provider asked us to wait from its rate-limit error text. */
final class RateLimitHints {

    /** Groq: "Please try again in 13.032s", "in 1m2.5s", "in 450ms", "in 2h3m". */
    private static final Pattern TRY_AGAIN = Pattern.compile(
            "try again in\\s+(?:(\\d+)h)?\\s*(?:(\\d+)m(?!s))?\\s*(?:(\\d+(?:\\.\\d+)?)(ms|s))?");
    /** "Retry-After: 12", "retry after 12 seconds". */
    private static final Pattern RETRY_AFTER = Pattern.compile("retry[- _]?after\\D{0,4}(\\d+(?:\\.\\d+)?)");

    private RateLimitHints() {
    }

    /** The wait the provider asked for, or null when the error names none. */
    static Duration retryAfter(String errorText) {
        if (errorText == null || errorText.isBlank()) {
            return null;
        }
        String text = errorText.toLowerCase(Locale.ROOT);
        Matcher tryAgain = TRY_AGAIN.matcher(text);
        while (tryAgain.find()) {
            long millis = 0;
            boolean any = false;
            if (tryAgain.group(1) != null) {
                millis += Long.parseLong(tryAgain.group(1)) * 3_600_000L;
                any = true;
            }
            if (tryAgain.group(2) != null) {
                millis += Long.parseLong(tryAgain.group(2)) * 60_000L;
                any = true;
            }
            if (tryAgain.group(3) != null) {
                double value = Double.parseDouble(tryAgain.group(3));
                millis += "ms".equals(tryAgain.group(4)) ? Math.round(value) : Math.round(value * 1000d);
                any = true;
            }
            if (any) {
                return Duration.ofMillis(millis);
            }
        }
        Matcher retryAfter = RETRY_AFTER.matcher(text);
        if (retryAfter.find()) {
            return Duration.ofMillis(Math.round(Double.parseDouble(retryAfter.group(1)) * 1000d));
        }
        return null;
    }
}
