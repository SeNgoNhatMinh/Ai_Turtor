package com.ragapi.harness.context;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Token counters per model. gpt-oss and the other o200k models are counted with o200k_base
 * (gpt-oss's o200k_harmony is o200k_base plus special tokens, which prompt text never contains),
 * plus the chat template the provider wraps around one user message. Every other model gets
 * the character-ratio estimate, labelled as such.
 */
public final class ModelTokenCounters {

    /**
     * Harmony puts a system message (model identity, knowledge cutoff, date, reasoning level,
     * valid channels) and the user/assistant framing around one user message: about 70 tokens
     * in the published template. Kept above that because providers may add to it.
     */
    public static final int HARMONY_TEMPLATE_TOKENS = 96;

    /** OpenAI chat framing for one user message plus the assistant priming. */
    public static final int CHAT_TEMPLATE_TOKENS = 8;

    private static final Pattern O_SERIES = Pattern.compile("o[134](-[a-z0-9.-]+)?");

    private ModelTokenCounters() {
    }

    /**
     * @param charsPerToken characters per token for the estimate used by models without a
     *                      tokenizer here; see {@code llm.prompt-chars-per-token}
     */
    public static TokenCounter forModel(String model, double charsPerToken) {
        String name = baseName(model);
        if (name.startsWith("gpt-oss")) {
            return o200k(HARMONY_TEMPLATE_TOKENS);
        }
        if (usesO200k(name)) {
            return o200k(CHAT_TEMPLATE_TOKENS);
        }
        return TokenCounter.charRatio(charsPerToken);
    }

    /** True for models whose tokenizer is o200k_base. */
    public static boolean usesO200k(String model) {
        String name = baseName(model);
        return name.startsWith("gpt-oss")
                || name.startsWith("gpt-4o")
                || name.startsWith("chatgpt-4o")
                || name.startsWith("gpt-4.1")
                || name.startsWith("gpt-5")
                || O_SERIES.matcher(name).matches();
    }

    /** o200k_base count of the text plus a fixed template overhead per request. */
    public static TokenCounter o200k(int templateTokens) {
        int overhead = Math.max(0, templateTokens);
        return new TokenCounter() {
            @Override
            public int count(String text) {
                // Ordinary encoding: a student who types "<|end|>" gets it counted as text, not a crash.
                return (text == null || text.isEmpty() ? 0 : O200k.ENCODING.countTokensOrdinary(text)) + overhead;
            }

            @Override
            public String method() {
                return "o200k_base+template:" + overhead;
            }

            @Override
            public boolean exact() {
                return true;
            }
        };
    }

    /** "openai/gpt-oss-120b" and "gpt-oss:20b" both become "gpt-oss…": the part after the vendor prefix. */
    static String baseName(String model) {
        if (model == null) {
            return "";
        }
        String name = model.trim().toLowerCase(Locale.ROOT);
        int slash = name.lastIndexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    /** Loaded on first use: the o200k vocabulary is a few megabytes. */
    private static final class O200k {
        private static final Encoding ENCODING =
                Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.O200K_BASE);
    }
}
