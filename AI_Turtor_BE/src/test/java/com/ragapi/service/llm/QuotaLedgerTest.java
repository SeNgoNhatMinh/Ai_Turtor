package com.ragapi.service.llm;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class QuotaLedgerTest {

    static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-12-13T08:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static final QuotaLedger.Limit GROQ = new QuotaLedger.Limit(8000, 30);

    @Test
    void tokensFreeUpOneMinuteAfterTheyWereSent() {
        TestClock clock = new TestClock();
        QuotaLedger ledger = new QuotaLedger(clock);

        assertThat(ledger.tryReserve("g", GROQ, 5000, null)).isNotNull();
        clock.advance(Duration.ofSeconds(20));

        assertThat(ledger.waitFor("g", GROQ, 4000, 0, null)).isEqualTo(Duration.ofSeconds(40));
        assertThat(ledger.tryReserve("g", GROQ, 4000, null)).isNull();
        assertThat(ledger.tryReserve("g", GROQ, 3000, null)).isNotNull();

        clock.advance(Duration.ofSeconds(40));
        assertThat(ledger.tokensInWindow("g")).isEqualTo(3000);
        assertThat(ledger.tryReserve("g", GROQ, 4000, null)).isNotNull();
    }

    @Test
    void aRequestLargerThanTheMinutesTokensNeverFits() {
        QuotaLedger ledger = new QuotaLedger(new TestClock());

        assertThat(ledger.waitFor("g", GROQ, 9000, 0, null)).isNull();
        assertThat(ledger.tryReserve("g", GROQ, 9000, null)).isNull();
    }

    @Test
    void requestsPerMinuteAreLimitedToo() {
        TestClock clock = new TestClock();
        QuotaLedger ledger = new QuotaLedger(clock);
        QuotaLedger.Limit twoPerMinute = new QuotaLedger.Limit(0, 2);

        ledger.tryReserve("g", twoPerMinute, 10, null);
        clock.advance(Duration.ofSeconds(5));
        ledger.tryReserve("g", twoPerMinute, 10, null);

        assertThat(ledger.waitFor("g", twoPerMinute, 10, 0, null)).isEqualTo(Duration.ofSeconds(55));
    }

    @Test
    void tokensAboutToBeSentByTheSameTurnCountAsSentNow() {
        TestClock clock = new TestClock();
        QuotaLedger ledger = new QuotaLedger(clock);
        ledger.tryReserve("g", GROQ, 1000, null);

        assertThat(ledger.waitFor("g", GROQ, 4000, 0, null)).isZero();
        // With a 3500-token writer going out now, the 4000-token review waits for the first call to expire.
        assertThat(ledger.waitFor("g", GROQ, 4000, 3500, null)).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void aHoldKeepsRoomForItsOwnTurnOnly() {
        TestClock clock = new TestClock();
        QuotaLedger ledger = new QuotaLedger(clock);
        ledger.hold("turn-1", "g", 5000, clock.instant().plusSeconds(120));

        assertThat(ledger.tryReserve("g", GROQ, 4000, "turn-2")).isNull();
        QuotaLedger.Reservation review = ledger.tryReserve("g", GROQ, 4000, "turn-1");

        assertThat(review).isNotNull();
        assertThat(ledger.heldTokens("g")).isZero();
        assertThat(ledger.tokensInWindow("g")).isEqualTo(4000);
    }

    @Test
    void aHoldLapsesAtItsExpiry() {
        TestClock clock = new TestClock();
        QuotaLedger ledger = new QuotaLedger(clock);
        ledger.hold("turn-1", "g", 7000, clock.instant().plusSeconds(30));

        assertThat(ledger.waitFor("g", GROQ, 4000, 0, null)).isEqualTo(Duration.ofSeconds(30));
        clock.advance(Duration.ofSeconds(30));
        assertThat(ledger.heldTokens("g")).isZero();
    }

    @Test
    void settledAndReleasedReservationsCountWhatTheProviderCounted() {
        TestClock clock = new TestClock();
        QuotaLedger ledger = new QuotaLedger(clock);
        QuotaLedger.Reservation sent = ledger.tryReserve("g", GROQ, 7000, null);
        QuotaLedger.Reservation refused = ledger.tryReserve("g", GROQ, 1000, null);

        ledger.settle(sent, 2500);
        ledger.release(refused);

        assertThat(ledger.tokensInWindow("g")).isEqualTo(2500);
    }

    @Test
    void aGroupWithoutKnownLimitsIsTrackedButNeverRefused() {
        QuotaLedger ledger = new QuotaLedger(new TestClock());

        for (int i = 0; i < 5; i++) {
            assertThat(ledger.tryReserve("nvidia:x", QuotaLedger.Limit.UNKNOWN, 50_000, null)).isNotNull();
        }
        assertThat(ledger.tokensInWindow("nvidia:x")).isEqualTo(250_000);
    }

    @Test
    void aProvidersWaitBlocksTheWholeGroup() {
        TestClock clock = new TestClock();
        QuotaLedger ledger = new QuotaLedger(clock);

        ledger.blockUntil("g", clock.instant().plusSeconds(12));

        assertThat(ledger.waitFor("g", GROQ, 10, 0, null)).isEqualTo(Duration.ofSeconds(12));
    }
}
