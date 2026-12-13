package com.ragapi.harness.context;

import java.util.List;

/** One titled part of a compiled context. A section whose units were all dropped is not rendered. */
public record ContextSection(ContextSectionKind kind, String title, List<ContextUnit> units) {

    public ContextSection {
        if (kind == null) {
            throw new IllegalArgumentException("context section needs a kind");
        }
        title = title == null || title.isBlank() ? kind.name().replace('_', ' ') : title.strip();
        units = units == null ? List.of()
                : units.stream().filter(unit -> unit != null && !unit.isEmpty()).toList();
    }
}
