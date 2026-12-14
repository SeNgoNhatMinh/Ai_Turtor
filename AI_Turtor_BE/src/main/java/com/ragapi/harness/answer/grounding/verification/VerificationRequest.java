package com.ragapi.harness.answer.grounding.verification;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One grounding check: these units against this evidence. {@code assessCoverage} asks the checker
 * whether the material teaches what the student asked; only the first check of a lesson asks it,
 * every check judges each of its units.
 */
public record VerificationRequest(String question, EvidenceSnapshot evidence, List<VerificationUnit> units,
                                  boolean assessCoverage, boolean assessPedagogy) {

    public VerificationRequest(String question, EvidenceSnapshot evidence, List<VerificationUnit> units,
                               boolean assessCoverage) {
        this(question, evidence, units, assessCoverage, false);
    }

    public VerificationRequest {
        units = List.copyOf(units);
    }

    public Set<String> unitIds() {
        Set<String> ids = new LinkedHashSet<>();
        units.forEach(unit -> ids.add(unit.id()));
        return ids;
    }

    /** The units as the checker reads them, one after another. */
    public String renderUnits() {
        return render(units);
    }

    public static String render(List<VerificationUnit> units) {
        StringBuilder rendered = new StringBuilder();
        for (VerificationUnit unit : units) {
            if (!rendered.isEmpty()) {
                rendered.append('\n');
            }
            rendered.append(unit.render());
        }
        return rendered.toString();
    }
}
