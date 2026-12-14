package com.ragapi.harness.answer.grounding.verification;

import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Coverage;
import com.ragapi.harness.answer.grounding.verification.UnitVerdict.Support;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroundingVerdictParserTest {

    /** Units C1 (sentence), C2 (sentence), C3 (code block); evidence E1, E2. */
    private static VerificationRequest request(boolean assessCoverage) {
        List<VerificationUnit> units = new ContentSegmenter().lesson("""
                Servlet chạy trong Tomcat. Servlet ghi đè doGet.

                ```java
                public class Hello extends HttpServlet { }
                ```""").units();
        EvidenceSnapshot evidence = new EvidenceSnapshot(List.of(
                new EvidenceSnapshot.Passage("E1", "Servlets run in Tomcat."),
                new EvidenceSnapshot.Passage("E2", "A servlet overrides doGet.")), "test");
        return new VerificationRequest("servlet là gì", evidence, units, assessCoverage);
    }

    private static UnitVerdict parse(String raw) {
        return GroundingVerdictParser.parse(raw, request(true));
    }

    @Test
    void aCompleteVerdictIsRead() {
        UnitVerdict verdict = parse("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E1 E2\", \"C3\": \"U\"}}");

        assertThat(verdict.valid()).isTrue();
        assertThat(verdict.coverage()).isEqualTo(Coverage.COVERED);
        assertThat(verdict.results().get("C2").evidenceIds()).containsExactly("E1", "E2");
        assertThat(verdict.results().get("C3").support()).isEqualTo(Support.UNSUPPORTED);
    }

    @Test
    void groundedButDisconnectedLessonIsNotPedagogicallyComplete() {
        VerificationRequest lesson = new VerificationRequest(
                request(true).question(), request(true).evidence(), request(true).units(), true, true);
        String units = "\"units\":{\"C1\":\"S E1\",\"C2\":\"S E2\",\"C3\":\"U\"}";

        assertThat(GroundingVerdictParser.parse(
                "{\"covered\":true,\"pedagogicallyComplete\":false," + units + "}", lesson)
                .pedagogicallyComplete()).isFalse();
        assertThat(GroundingVerdictParser.parse(
                "{\"covered\":true," + units + "}", lesson).valid()).isFalse();
    }

    @Test
    void aFalsePremiseIsReadOnlyWhenCovered() {
        assertThat(parse("{\"covered\": true, \"falsePremise\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"N\", \"C3\": \"U\"}}")
                .coverage()).isEqualTo(Coverage.COVERED_FALSE_PREMISE);
        assertThat(parse("{\"covered\": false, \"falsePremise\": true, \"units\": {\"C1\": \"N\", \"C2\": \"N\", \"C3\": \"U\"}}")
                .coverage()).isEqualTo(Coverage.NOT_COVERED);
        assertThat(parse("{\"covered\": true, \"falsePremise\": false, \"units\": {\"C1\": \"S E1\", \"C2\": \"N\", \"C3\": \"U\"}}")
                .coverage()).isEqualTo(Coverage.COVERED);
    }

    @Test
    void aVerdictInOneCodeFenceOrAfterAReasoningBlockIsRead() {
        String json = "{\"covered\": false, \"units\": {\"C1\": \"N\", \"C2\": \"U\", \"C3\": \"U\"}}";

        assertThat(parse("```json\n" + json + "\n```").valid()).isTrue();
        assertThat(parse("<think>checking units</think>\n" + json).coverage()).isEqualTo(Coverage.NOT_COVERED);
    }

    @Test
    void aLaterPartNeedsNoCoverage() {
        UnitVerdict verdict = GroundingVerdictParser.parse(
                "{\"units\": {\"C1\": \"S E1\", \"C2\": \"S E2\", \"C3\": \"S E1\"}}", request(false));

        assertThat(verdict.valid()).isTrue();
        assertThat(verdict.coverage()).isEqualTo(Coverage.NOT_ASSESSED);
    }

    @Test
    void incompleteJsonIsRejected() {
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": \"S E1\", ").problem()).startsWith("incomplete or malformed JSON");
        assertThat(parse("{\"covered\": true, \"unsupported\": [").valid()).isFalse();
    }

    @Test
    void textAroundTheObjectIsRejected() {
        String json = "{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"S E2\", \"C3\": \"S E1\"}}";

        assertThat(parse("Here is the verdict: " + json).valid()).isFalse();
        assertThat(parse(json + " Every unit is fine.").valid()).isFalse();
        assertThat(parse(json + json).valid()).isFalse();
    }

    @Test
    void emptyAndMissingRepliesAreRejected() {
        assertThat(parse(null).problem()).isEqualTo("empty reply");
        assertThat(parse("  ").problem()).isEqualTo("empty reply");
        assertThat(parse("no json").valid()).isFalse();
        assertThat(parse("[]").valid()).isFalse();
    }

    @Test
    void missingOrWrongTypedFieldsAreRejected() {
        assertThat(parse("{\"units\": {\"C1\": \"S E1\", \"C2\": \"S E2\", \"C3\": \"S E1\"}}").problem())
                .contains("covered");
        assertThat(parse("{\"covered\": \"true\", \"units\": {\"C1\": \"S E1\", \"C2\": \"S E2\", \"C3\": \"S E1\"}}").problem())
                .contains("covered");
        assertThat(parse("{\"covered\": true}").problem()).contains("units");
        assertThat(parse("{\"covered\": true, \"units\": [\"C1\"]}").problem()).contains("units");
        assertThat(parse("{\"covered\": true, \"units\": null}").problem()).contains("units");
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": [\"S\", \"E1\"], \"C2\": \"S E2\", \"C3\": \"S E1\"}}").problem())
                .contains("not a string");
    }

    @Test
    void malformedResultsAreRejected() {
        for (String result : new String[]{"supported", "S1", "S E", "X", "s E1", "S E1 extra", ""}) {
            UnitVerdict verdict = parse("{\"covered\": true, \"units\": {\"C1\": \"" + result + "\", \"C2\": \"U\", \"C3\": \"U\"}}");
            assertThat(verdict.valid()).as(result).isFalse();
        }
    }

    @Test
    void aSupportedUnitMustCiteEvidence() {
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": \"S\", \"C2\": \"U\", \"C3\": \"U\"}}").problem())
                .contains("cites no evidence");
    }

    @Test
    void everyUnitMustBeJudgedExactlyOnce() {
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U\"}}").problem())
                .isEqualTo("no result for C3");
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C1\": \"U\", \"C2\": \"U\", \"C3\": \"U\"}}").valid())
                .isFalse();
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U\", \"C3\": \"U\", \"C4\": \"U\"}}").problem())
                .isEqualTo("unknown unit id C4");
    }

    @Test
    void evidenceThatWasNotShownIsRejected() {
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": \"S E3\", \"C2\": \"U\", \"C3\": \"U\"}}").problem())
                .isEqualTo("unknown evidence id E3 cited for C1");
        assertThat(parse("{\"covered\": true, \"units\": {\"C1\": \"S E1\", \"C2\": \"U E9\", \"C3\": \"U\"}}").valid())
                .isFalse();
    }

    @Test
    void noClaimIsAcceptedOnlyWhereAUnitCanStateNothing() {
        UnitVerdict verdict = parse("{\"covered\": true, \"units\": {\"C1\": \"N\", \"C2\": \"S E2\", \"C3\": \"N\"}}");
        List<VerificationUnit> units = request(true).units();

        assertThat(verdict.accepts(units.get(0))).isTrue();
        assertThat(verdict.accepts(units.get(1))).isTrue();
        assertThat(verdict.accepts(units.get(2))).as("code block judged as stating nothing").isFalse();
    }

    @Test
    void anInvalidVerdictAcceptsNothing() {
        UnitVerdict verdict = parse("{\"covered\": true");

        assertThat(request(true).units()).noneMatch(verdict::accepts);
    }
}
