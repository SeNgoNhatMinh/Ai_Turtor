package com.ragapi.harness.answer.grounding.verification;

import java.util.List;
import java.util.Map;

/**
 * A grounding check's verdict. A valid verdict has a result for every unit it was asked about,
 * and nothing else; an invalid one (provider failure, incomplete or malformed reply) carries the
 * reason, and nothing it covers is delivered.
 */
public record UnitVerdict(boolean valid, Coverage coverage, Map<String, UnitResult> results, String problem,
                          String raw, boolean pedagogicallyComplete) {

    public enum Coverage {
        COVERED,
        /**
         * Covered, but the question takes for granted something the material does not state
         * ("vì sao tài liệu khuyên không bao giờ dùng session?"): the answer must say so first.
         */
        COVERED_FALSE_PREMISE,
        NOT_COVERED,
        /** The check was not asked about coverage (a later part of a lesson, a quiz or exercise). */
        NOT_ASSESSED
    }

    public enum Support {
        /** Stated in, or directly following from, the cited passages. */
        SUPPORTED,
        /** States something the material does not state, or depends on such a unit. */
        UNSUPPORTED,
        /** States no fact: a transition, a question to the student, an exercise instruction. */
        NO_CLAIM
    }

    public record UnitResult(Support support, List<String> evidenceIds) {

        public UnitResult {
            evidenceIds = List.copyOf(evidenceIds);
        }

        /**
         * True when the unit may be delivered. "No claim" is accepted only for a unit that can
         * state nothing and names no number or code-like identifier ("Servlet ra đời năm 1997"
         * judged "no claim" is not delivered).
         */
        public boolean accepts(VerificationUnit unit) {
            return support == Support.SUPPORTED
                    || (support == Support.NO_CLAIM && unit.kind().mayStateNoFact() && !unit.namesSpecificValue());
        }
    }

    public UnitVerdict {
        results = results == null ? Map.of() : Map.copyOf(results);
    }

    public static UnitVerdict valid(Coverage coverage, Map<String, UnitResult> results, String raw) {
        return valid(coverage, results, raw, true);
    }

    public static UnitVerdict valid(Coverage coverage, Map<String, UnitResult> results, String raw,
                                    boolean pedagogicallyComplete) {
        return new UnitVerdict(true, coverage, results, null, raw, pedagogicallyComplete);
    }

    public static UnitVerdict invalid(String problem, String raw) {
        return new UnitVerdict(false, Coverage.NOT_ASSESSED, Map.of(), problem, raw, false);
    }

    /** True when the unit was judged and may be delivered. */
    public boolean accepts(VerificationUnit unit) {
        UnitResult result = results.get(unit.id());
        return valid && result != null && result.accepts(unit);
    }
}
