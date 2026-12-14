package com.ragapi.harness.context;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Renders a {@link ContextPack} for one budget. Optional units are left out whole, lowest
 * priority first (later units first among equals); protected units are always kept. When the
 * protected units alone do not fit, the compile fails instead of cutting anything.
 */
public final class ContextCompiler {

    private ContextCompiler() {
    }

    public static CompiledPrompt compile(ContextPack pack, PromptBudget budget) {
        if (pack == null || budget == null) {
            throw new IllegalArgumentException("compile needs a pack and a budget");
        }
        List<ContextUnit> units = pack.units();
        requireUniqueIds(pack.purpose(), units);
        Set<String> dropped = new LinkedHashSet<>();
        String text = render(pack, dropped);
        int tokens = budget.counter().count(text);
        if (tokens > budget.maxInputTokens()) {
            List<ContextUnit> candidates = dropOrder(units);
            Map<String, Integer> unitTokens = new HashMap<>();
            int estimate = tokens;
            int next = 0;
            // Drop by per-unit estimate first, then confirm with an exact count of the rendering.
            while (tokens > budget.maxInputTokens() && next < candidates.size()) {
                while (estimate > budget.maxInputTokens() && next < candidates.size()) {
                    ContextUnit unit = candidates.get(next++);
                    dropped.add(unit.id());
                    estimate -= unitTokens.computeIfAbsent(unit.id(), id -> budget.counter().count(unit.text()) + 1);
                }
                text = render(pack, dropped);
                tokens = budget.counter().count(text);
                estimate = tokens;
                if (tokens > budget.maxInputTokens() && next < candidates.size()) {
                    // The estimate undercounted: leave out one more unit and count again.
                    estimate = budget.maxInputTokens() + 1;
                }
            }
            if (tokens > budget.maxInputTokens()) {
                throw new ContextOverflowException(pack.purpose(), tokens, budget.maxInputTokens(),
                        units.stream().filter(ContextUnit::isProtected).map(ContextUnit::id).toList());
            }
        }
        List<String> included = new ArrayList<>();
        List<String> evidenceIds = new ArrayList<>();
        StringBuilder evidence = new StringBuilder();
        for (ContextUnit unit : units) {
            if (dropped.contains(unit.id())) {
                continue;
            }
            included.add(unit.id());
            if (unit.evidenceId() != null) {
                evidenceIds.add(unit.evidenceId());
                evidence.append(unit.evidenceId()).append('\u0000').append(unit.text()).append('\u0001');
            }
        }
        return new CompiledPrompt(pack.purpose(), text, tokens, budget.counter().method(),
                budget.maxInputTokens(), included, List.copyOf(dropped), evidenceIds,
                evidenceIds.isEmpty() ? null : shortHash(evidence.toString()));
    }

    static String render(ContextPack pack, Set<String> dropped) {
        StringBuilder out = new StringBuilder();
        for (ContextSection section : pack.sections()) {
            List<ContextUnit> kept = section.units().stream()
                    .filter(unit -> !dropped.contains(unit.id()))
                    .toList();
            if (kept.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append("\n\n");
            }
            out.append(section.title()).append(":\n");
            for (int i = 0; i < kept.size(); i++) {
                if (i > 0) {
                    out.append('\n');
                }
                out.append(kept.get(i).text());
            }
        }
        return out.toString();
    }

    /** Optional units, lowest priority first; among equal priorities the later unit goes first. */
    private static List<ContextUnit> dropOrder(List<ContextUnit> units) {
        List<Integer> positions = new ArrayList<>();
        List<ContextUnit> optional = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            if (!units.get(i).isProtected()) {
                optional.add(units.get(i));
                positions.add(i);
            }
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < optional.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.<Integer>comparingInt(i -> optional.get(i).priority())
                .thenComparing(i -> -positions.get(i)));
        return order.stream().map(optional::get).toList();
    }

    private static void requireUniqueIds(String purpose, List<ContextUnit> units) {
        Set<String> seen = new HashSet<>();
        for (ContextUnit unit : units) {
            if (!seen.add(unit.id())) {
                throw new IllegalArgumentException("duplicate context unit id " + unit.id() + " in " + purpose);
            }
        }
    }

    static String shortHash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
