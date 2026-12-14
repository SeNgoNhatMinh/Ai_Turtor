package com.ragapi.harness.answer.grounding.verification;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Coverage;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Support;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.UnitResult;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a grounding check reply strictly. A verdict is valid only when the reply is one complete
 * JSON object with a well-formed result for every unit asked about, no other unit, and only
 * evidence ids that were shown. Nothing is salvaged from an incomplete reply: a reply cut off by
 * the provider's output limit is incomplete JSON or lacks later units, and is rejected.
 */
public final class GroundingVerdictParser {

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    /** "S E1 E3", "U" or "N", optionally citing passages. */
    private static final Pattern RESULT = Pattern.compile("([SUN])((?:[ ,]+E\\d{1,4})*)");
    private static final Pattern EVIDENCE_ID = Pattern.compile("E\\d{1,4}");
    private static final Pattern FENCED = Pattern.compile("(?s)^```[a-zA-Z]*\\s*\\n(.*)\\n\\s*```$");
    private static final Pattern REASONING = Pattern.compile("(?s)^<think>.*?</think>\\s*");

    private GroundingVerdictParser() {
    }

    /** parseCompleteGroundingVerdict: a valid verdict, or an invalid one naming what was wrong. */
    public static UnitVerdict parse(String raw, VerificationRequest request) {
        if (raw == null || raw.isBlank()) {
            return UnitVerdict.invalid("empty reply", raw);
        }
        String body = unwrap(raw.strip());
        if (!body.startsWith("{")) {
            return UnitVerdict.invalid("reply is not one JSON object", raw);
        }
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (Exception error) {
            return UnitVerdict.invalid("incomplete or malformed JSON: " + firstLine(error.getMessage()), raw);
        }
        if (root == null || !root.isObject()) {
            return UnitVerdict.invalid("reply is not one JSON object", raw);
        }
        Coverage coverage = Coverage.NOT_ASSESSED;
        if (request.assessCoverage()) {
            JsonNode covered = root.get("covered");
            if (covered == null || !covered.isBoolean()) {
                return UnitVerdict.invalid("\"covered\" is missing or not true/false", raw);
            }
            coverage = !covered.booleanValue() ? Coverage.NOT_COVERED
                    : root.path("falsePremise").asBoolean(false) ? Coverage.COVERED_FALSE_PREMISE
                    : Coverage.COVERED;
        }
        boolean pedagogicallyComplete = true;
        if (request.assessPedagogy()) {
            JsonNode pedagogy = root.get("pedagogicallyComplete");
            if (pedagogy == null || !pedagogy.isBoolean()) {
                return UnitVerdict.invalid("\"pedagogicallyComplete\" is missing or not true/false", raw);
            }
            pedagogicallyComplete = pedagogy.booleanValue();
        }
        JsonNode units = root.get("units");
        if (units == null || !units.isObject()) {
            return UnitVerdict.invalid("\"units\" is missing or not an object", raw);
        }
        return readResults(units, request, coverage, raw, pedagogicallyComplete);
    }

    private static UnitVerdict readResults(JsonNode units, VerificationRequest request, Coverage coverage,
                                           String raw, boolean pedagogicallyComplete) {
        Set<String> expected = request.unitIds();
        Set<String> evidence = request.evidence().ids();
        Map<String, UnitResult> results = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = units.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String id = field.getKey();
            if (!expected.contains(id)) {
                return UnitVerdict.invalid("unknown unit id " + id, raw);
            }
            JsonNode value = field.getValue();
            if (!value.isTextual()) {
                return UnitVerdict.invalid("result of " + id + " is not a string", raw);
            }
            Matcher matcher = RESULT.matcher(value.textValue().strip());
            if (!matcher.matches()) {
                return UnitVerdict.invalid("malformed result of " + id + ": " + value.textValue(), raw);
            }
            List<String> cited = citedEvidence(matcher.group(2));
            for (String evidenceId : cited) {
                if (!evidence.contains(evidenceId)) {
                    return UnitVerdict.invalid("unknown evidence id " + evidenceId + " cited for " + id, raw);
                }
            }
            Support support = support(matcher.group(1));
            if (support == Support.SUPPORTED && cited.isEmpty()) {
                return UnitVerdict.invalid("supported unit " + id + " cites no evidence", raw);
            }
            results.put(id, new UnitResult(support, cited));
        }
        Set<String> missing = new LinkedHashSet<>(expected);
        missing.removeAll(results.keySet());
        if (!missing.isEmpty()) {
            return UnitVerdict.invalid("no result for " + String.join(", ", missing), raw);
        }
        return UnitVerdict.valid(coverage, results, raw, pedagogicallyComplete);
    }

    /** A reply wrapped in one code fence, or after a reasoning block, is read without the wrapping. */
    private static String unwrap(String reply) {
        String body = REASONING.matcher(reply).replaceFirst("").strip();
        Matcher fenced = FENCED.matcher(body);
        return fenced.matches() ? fenced.group(1).strip() : body;
    }

    private static List<String> citedEvidence(String citations) {
        List<String> ids = new ArrayList<>();
        Matcher matcher = EVIDENCE_ID.matcher(citations);
        while (matcher.find()) {
            ids.add(matcher.group());
        }
        return ids;
    }

    private static Support support(String code) {
        return switch (code) {
            case "S" -> Support.SUPPORTED;
            case "U" -> Support.UNSUPPORTED;
            default -> Support.NO_CLAIM;
        };
    }

    private static String firstLine(String message) {
        if (message == null) {
            return "unreadable";
        }
        int end = message.indexOf('\n');
        return end < 0 ? message : message.substring(0, end);
    }
}
