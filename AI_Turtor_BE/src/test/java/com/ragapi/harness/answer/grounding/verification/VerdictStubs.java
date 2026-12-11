package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Coverage;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Support;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.UnitResult;
import com.ragapi.harness.util.GroundingPromptRules;
import org.mockito.stubbing.Answer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Grounding check verdicts for tests that stub the checker. Each answer tolerates a null request:
 * Mockito calls the previous stub with null while a test stubs the method again.
 */
public final class VerdictStubs {

    private static final Pattern UNIT_IDS = Pattern.compile("(?m)^Unit ids: (.+)$");

    private VerdictStubs() {
    }

    /** Covered; every unit supported by the first passage, except units containing one of the fragments. */
    public static Answer<UnitVerdict> supportedExcept(String... unsupportedFragments) {
        return invocation -> {
            VerificationRequest request = invocation.getArgument(0);
            return request == null ? failed("no request") : judge(request, unsupportedFragments);
        };
    }

    /** The material does not teach what was asked. */
    public static Answer<UnitVerdict> notCovered() {
        return invocation -> {
            VerificationRequest request = invocation.getArgument(0);
            if (request == null) {
                return failed("no request");
            }
            return UnitVerdict.valid(request.assessCoverage() ? Coverage.NOT_COVERED : Coverage.NOT_ASSESSED,
                    results(request), "{\"covered\":false}");
        };
    }

    /** No valid verdict for a check whose units contain the fragment; every other check passes. */
    public static Answer<UnitVerdict> failingWhen(String fragment) {
        return invocation -> {
            VerificationRequest request = invocation.getArgument(0);
            if (request == null) {
                return failed("no request");
            }
            boolean hit = request.units().stream().anyMatch(unit -> unit.text().contains(fragment));
            return hit ? failed("unreadable") : judge(request);
        };
    }

    public static UnitVerdict failed(String problem) {
        return UnitVerdict.invalid(problem, null);
    }

    /** The reply of a checker that supports every unit the prompt lists, citing E1. */
    public static String allSupportedJson(String prompt) {
        Matcher ids = UNIT_IDS.matcher(prompt);
        if (!ids.find()) {
            throw new IllegalArgumentException("not a grounding check prompt");
        }
        StringBuilder json = new StringBuilder("{");
        if (prompt.contains(GroundingPromptRules.COVERAGE_INSTRUCTION)) {
            json.append("\"covered\":true,");
        }
        json.append("\"units\":{");
        List<String> unitIds = List.of(ids.group(1).split(",\\s*"));
        for (int index = 0; index < unitIds.size(); index++) {
            json.append(index == 0 ? "" : ",").append('"').append(unitIds.get(index)).append("\":\"S E1\"");
        }
        return json.append("}}").toString();
    }

    private static UnitVerdict judge(VerificationRequest request, String... unsupportedFragments) {
        Map<String, UnitResult> results = new LinkedHashMap<>();
        String firstPassage = request.evidence().passages().get(0).id();
        for (VerificationUnit unit : request.units()) {
            boolean unsupported = false;
            for (String fragment : unsupportedFragments) {
                unsupported |= unit.text().contains(fragment);
            }
            results.put(unit.id(), unsupported
                    ? new UnitResult(Support.UNSUPPORTED, List.of())
                    : new UnitResult(Support.SUPPORTED, List.of(firstPassage)));
        }
        return UnitVerdict.valid(request.assessCoverage() ? Coverage.COVERED : Coverage.NOT_ASSESSED, results, "{}");
    }

    private static Map<String, UnitResult> results(VerificationRequest request) {
        Map<String, UnitResult> results = new LinkedHashMap<>();
        request.units().forEach(unit -> results.put(unit.id(), new UnitResult(Support.UNSUPPORTED, List.of())));
        return results;
    }
}
