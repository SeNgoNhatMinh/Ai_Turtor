package com.ragapi.harness.context;

/** Counts prompt tokens the way one provider's model does, or estimates them and says so. */
public interface TokenCounter {

    int count(String text);

    /** How the count is made, for telemetry: e.g. {@code o200k_base} or {@code estimate:chars/3.0}. */
    String method();

    /** False for an estimate: callers keep a safety margin on it. */
    boolean exact();

    /** Conservative estimate for models with no tokenizer available here. */
    static TokenCounter charRatio(double charsPerToken) {
        double ratio = charsPerToken > 0 ? charsPerToken : 3.0;
        return new TokenCounter() {
            @Override
            public int count(String text) {
                return text == null || text.isEmpty() ? 0 : (int) Math.ceil(text.length() / ratio);
            }

            @Override
            public String method() {
                return "estimate:chars/" + ratio;
            }

            @Override
            public boolean exact() {
                return false;
            }
        };
    }
}
