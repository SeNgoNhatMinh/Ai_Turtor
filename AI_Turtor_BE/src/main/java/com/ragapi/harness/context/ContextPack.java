package com.ragapi.harness.context;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The immutable source of one model prompt. Every provider attempt renders it again for that
 * provider's budget, so a shrink forced by one provider never carries over to the next.
 *
 * @param purpose short label for telemetry, e.g. {@code writer:EXPLAIN}
 */
public record ContextPack(String purpose, List<ContextSection> sections) {

    public ContextPack {
        purpose = purpose == null || purpose.isBlank() ? "unlabelled" : purpose;
        sections = sections == null ? List.of() : sections.stream()
                .sorted(Comparator.comparingInt(section -> section.kind().ordinal()))
                .toList();
    }

    public static Builder builder(String purpose) {
        return new Builder(purpose);
    }

    public List<ContextUnit> units() {
        return sections.stream().flatMap(section -> section.units().stream()).toList();
    }

    public static final class Builder {
        private final String purpose;
        private final List<ContextSection> sections = new ArrayList<>();

        private Builder(String purpose) {
            this.purpose = purpose;
        }

        public Builder section(ContextSectionKind kind, String title, List<ContextUnit> units) {
            sections.add(new ContextSection(kind, title, units));
            return this;
        }

        public Builder section(ContextSectionKind kind, String title, ContextUnit... units) {
            return section(kind, title, List.of(units));
        }

        public ContextPack build() {
            return new ContextPack(purpose, sections);
        }
    }
}
