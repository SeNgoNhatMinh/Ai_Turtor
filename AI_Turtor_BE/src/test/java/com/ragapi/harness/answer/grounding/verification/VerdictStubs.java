package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Coverage;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Support;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.UnitResult;
import com.ragapi.harness.util.GroundingPromptRules;
import org.mockito.stubbing.Answer;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Grounding check verdicts for tests that stub the checker. Each answer tolerates a null request:
 * Mockito calls the previous stub with null while a test stubs the method again.
 */
public final class VerdictStubs {

    private static final Pattern UNIT_IDS = Pattern.compile("(?m)^Unit ids: (.+)$");
    private static final Pattern LABEL = Pattern.compile("(?m)^\\[([EC]\\d+)\\] ");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}_]{4,}");

    private VerdictStubs() {
    }

    /**
     * Covered; every unit supported, except units containing one of the fragments. Like a checker,
     * a supported unit cites the passage sharing the most words with it (E1 when none does).
     */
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

    /**
     * The reply of a checker that supports every unit the prompt lists, each citing the passage
     * sharing the most words with it (E1 when none does).
     */
    public static String allSupportedJson(String prompt) {
        Matcher ids = UNIT_IDS.matcher(prompt);
        if (!ids.find()) {
            throw new IllegalArgumentException("not a grounding check prompt");
        }
        Map<String, String> passages = labelled(section(prompt, "course_material"));
        Map<String, String> units = labelled(section(prompt, "tutor_content"));
        StringBuilder json = new StringBuilder("{");
        if (prompt.contains(GroundingPromptRules.COVERAGE_INSTRUCTION)) {
            json.append("\"covered\":true,");
        }
        if (prompt.contains(GroundingPromptRules.PEDAGOGY_INSTRUCTION)) {
            json.append("\"pedagogicallyComplete\":true,");
        }
        json.append("\"units\":{");
        List<String> unitIds = List.of(ids.group(1).split(",\\s*"));
        for (int index = 0; index < unitIds.size(); index++) {
            String unitId = unitIds.get(index);
            json.append(index == 0 ? "" : ",").append('"').append(unitId).append("\":\"S ")
                    .append(closest(units.getOrDefault(unitId, ""), passages)).append('"');
        }
        return json.append("}}").toString();
    }

    private static String section(String prompt, String tag) {
        int start = prompt.indexOf("<" + tag + ">\n");
        int end = prompt.indexOf("\n</" + tag + ">");
        return start < 0 || end < start ? "" : prompt.substring(start + tag.length() + 3, end);
    }

    /** "[E1] text" (or "[C1] ...") blocks by label. */
    private static Map<String, String> labelled(String text) {
        Map<String, String> blocks = new LinkedHashMap<>();
        Matcher label = LABEL.matcher(text);
        String id = null;
        int from = 0;
        while (label.find()) {
            if (id != null) {
                blocks.put(id, text.substring(from, label.start()));
            }
            id = label.group(1);
            from = label.end();
        }
        if (id != null) {
            blocks.put(id, text.substring(from));
        }
        return blocks;
    }

    /** The passage sharing the most words with the text; the first one on a tie or when none does. */
    private static String closest(String text, Map<String, String> passages) {
        Set<String> wanted = words(text);
        String best = passages.isEmpty() ? "E1" : passages.keySet().iterator().next();
        long bestScore = 0;
        for (Map.Entry<String, String> passage : passages.entrySet()) {
            long score = words(passage.getValue()).stream().filter(wanted::contains).count();
            if (score > bestScore) {
                best = passage.getKey();
                bestScore = score;
            }
        }
        return best;
    }

    private static Set<String> words(String text) {
        Set<String> words = new HashSet<>();
        Matcher word = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (word.find()) {
            words.add(word.group());
        }
        return words;
    }

    private static UnitVerdict judge(VerificationRequest request, String... unsupportedFragments) {
        Map<String, UnitResult> results = new LinkedHashMap<>();
        Map<String, String> passages = new LinkedHashMap<>();
        request.evidence().passages().forEach(passage -> passages.put(passage.id(), passage.text()));
        for (VerificationUnit unit : request.units()) {
            boolean unsupported = false;
            for (String fragment : unsupportedFragments) {
                unsupported |= unit.text().contains(fragment);
            }
            results.put(unit.id(), unsupported
                    ? new UnitResult(Support.UNSUPPORTED, List.of())
                    : new UnitResult(Support.SUPPORTED, List.of(closest(unit.text(), passages))));
        }
        return UnitVerdict.valid(request.assessCoverage() ? Coverage.COVERED : Coverage.NOT_ASSESSED, results, "{}");
    }

    private static Map<String, UnitResult> results(VerificationRequest request) {
        Map<String, UnitResult> results = new LinkedHashMap<>();
        request.units().forEach(unit -> results.put(unit.id(), new UnitResult(Support.UNSUPPORTED, List.of())));
        return results;
    }
}
