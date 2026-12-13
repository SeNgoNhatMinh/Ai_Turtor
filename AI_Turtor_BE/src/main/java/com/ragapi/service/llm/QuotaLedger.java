package com.ragapi.service.llm;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tokens and requests sent per quota group over a sliding minute, so a call is not sent to a
 * group that would refuse it. A group with a known limit is enforced; one without is tracked
 * only. Holds keep room for a turn's mandatory review until it runs or the turn's deadline passes.
 */
public final class QuotaLedger {

    public static final Duration WINDOW = Duration.ofSeconds(60);

    /** Per-minute limits of a group; zero means unknown. */
    public record Limit(int tpm, int rpm) {
        public static final Limit UNKNOWN = new Limit(0, 0);

        public boolean known() {
            return tpm > 0 || rpm > 0;
        }
    }

    public record Reservation(String group, long entryId, int tokens) {
    }

    private static final class Entry {
        private final long id;
        private final Instant at;
        private int tokens;
        /** Set for a hold: the turn it belongs to, and when it lapses. */
        private final String holdTurnId;
        private final Instant holdExpiresAt;

        private Entry(long id, Instant at, int tokens, String holdTurnId, Instant holdExpiresAt) {
            this.id = id;
            this.at = at;
            this.tokens = tokens;
            this.holdTurnId = holdTurnId;
            this.holdExpiresAt = holdExpiresAt;
        }

        private boolean isHold() {
            return holdTurnId != null;
        }

        /** When this entry stops counting against the group. */
        private Instant releasedAt() {
            return isHold() ? holdExpiresAt : at.plus(WINDOW);
        }
    }

    private static final class Window {
        private final List<Entry> entries = new ArrayList<>();
        private Instant blockedUntil = Instant.MIN;
    }

    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    public QuotaLedger(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * How long until {@code tokens} fit the group: zero when they fit now, null when they never
     * can (more than the group's tokens per minute).
     *
     * @param extraTokensNow tokens about to be sent to this group now, by the same turn
     * @param holdOwner      a turn whose own holds are room for this call, or null
     */
    public Duration waitFor(String group, Limit limit, int tokens, int extraTokensNow, String holdOwner) {
        if (limit == null || !limit.known()) {
            return Duration.ZERO;
        }
        if (limit.tpm() > 0 && tokens > limit.tpm()) {
            return null;
        }
        Window window = window(group);
        synchronized (window) {
            Instant now = clock.instant();
            prune(window, now);
            Instant earliest = window.blockedUntil.isAfter(now) ? window.blockedUntil : now;
            if (limit.tpm() > 0) {
                List<Entry> counted = new ArrayList<>();
                int used = Math.max(0, extraTokensNow);
                for (Entry entry : window.entries) {
                    if (entry.isHold() && entry.holdTurnId.equals(holdOwner)) {
                        continue;
                    }
                    counted.add(entry);
                    used += entry.tokens;
                }
                int excess = used + tokens - limit.tpm();
                if (excess > 0) {
                    if (extraTokensNow > 0) {
                        counted.add(new Entry(-1, now, extraTokensNow, null, null));
                    }
                    counted.sort(Comparator.comparing(Entry::releasedAt));
                    Instant fitsAt = null;
                    for (Entry entry : counted) {
                        excess -= entry.tokens;
                        if (excess <= 0) {
                            fitsAt = entry.releasedAt();
                            break;
                        }
                    }
                    if (fitsAt == null) {
                        return null;
                    }
                    earliest = later(earliest, fitsAt);
                }
            }
            if (limit.rpm() > 0) {
                List<Instant> requests = new ArrayList<>();
                for (Entry entry : window.entries) {
                    if (!entry.isHold()) {
                        requests.add(entry.at);
                    }
                }
                if (extraTokensNow > 0) {
                    requests.add(now);
                }
                requests.sort(Comparator.naturalOrder());
                int over = requests.size() + 1 - limit.rpm();
                if (over > 0) {
                    earliest = later(earliest, requests.get(Math.min(over, requests.size()) - 1).plus(WINDOW));
                }
            }
            return Duration.between(now, earliest);
        }
    }

    /**
     * Records {@code tokens} as sent now when they fit; null when they do not. A group without a
     * known limit always records. A reservation by a hold's owner uses up that turn's holds.
     */
    public Reservation tryReserve(String group, Limit limit, int tokens, String holdOwner) {
        Window window = window(group);
        Reservation reservation;
        synchronized (window) {
            Duration wait = waitFor(group, limit, tokens, 0, holdOwner);
            if (wait == null || !wait.isZero()) {
                return null;
            }
            Entry entry = new Entry(ids.incrementAndGet(), clock.instant(), Math.max(0, tokens), null, null);
            window.entries.add(entry);
            reservation = new Reservation(group, entry.id, entry.tokens);
        }
        // Outside the group's lock: releasing takes every group's lock in turn.
        if (holdOwner != null) {
            releaseHolds(holdOwner);
        }
        return reservation;
    }

    /** Replaces a reservation's estimate with what the provider reported. */
    public void settle(Reservation reservation, int actualTokens) {
        if (reservation == null || actualTokens <= 0) {
            return;
        }
        Window window = window(reservation.group());
        synchronized (window) {
            for (Entry entry : window.entries) {
                if (entry.id == reservation.entryId()) {
                    entry.tokens = actualTokens;
                    return;
                }
            }
        }
    }

    /** Forgets a reservation the provider never counted (a refused request). */
    public void release(Reservation reservation) {
        if (reservation == null) {
            return;
        }
        Window window = window(reservation.group());
        synchronized (window) {
            window.entries.removeIf(entry -> entry.id == reservation.entryId());
        }
    }

    /** Keeps {@code tokens} of the group for the turn's review until it runs or {@code expiresAt}. */
    public void hold(String turnId, String group, int tokens, Instant expiresAt) {
        if (turnId == null || turnId.isBlank() || tokens <= 0 || expiresAt == null) {
            return;
        }
        Window window = window(group);
        synchronized (window) {
            window.entries.add(new Entry(ids.incrementAndGet(), clock.instant(), tokens, turnId, expiresAt));
        }
    }

    public void releaseHolds(String turnId) {
        if (turnId == null) {
            return;
        }
        for (Window window : windows.values()) {
            synchronized (window) {
                window.entries.removeIf(entry -> entry.isHold() && entry.holdTurnId.equals(turnId));
            }
        }
    }

    /** The provider said to wait: nothing more goes to this group before {@code until}. */
    public void blockUntil(String group, Instant until) {
        if (until == null) {
            return;
        }
        Window window = window(group);
        synchronized (window) {
            window.blockedUntil = later(window.blockedUntil, until);
        }
    }

    /** Tokens counted against the group now, holds included. */
    public int tokensInWindow(String group) {
        Window window = window(group);
        synchronized (window) {
            prune(window, clock.instant());
            return window.entries.stream().mapToInt(entry -> entry.tokens).sum();
        }
    }

    public int heldTokens(String group) {
        Window window = window(group);
        synchronized (window) {
            prune(window, clock.instant());
            return window.entries.stream().filter(Entry::isHold).mapToInt(entry -> entry.tokens).sum();
        }
    }

    private Window window(String group) {
        return windows.computeIfAbsent(group == null ? "unknown" : group, ignored -> new Window());
    }

    private static void prune(Window window, Instant now) {
        Iterator<Entry> iterator = window.entries.iterator();
        while (iterator.hasNext()) {
            if (!iterator.next().releasedAt().isAfter(now)) {
                iterator.remove();
            }
        }
    }

    private static Instant later(Instant first, Instant second) {
        return second.isAfter(first) ? second : first;
    }
}
