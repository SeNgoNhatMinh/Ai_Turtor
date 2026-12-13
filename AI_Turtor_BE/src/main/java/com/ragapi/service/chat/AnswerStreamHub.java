package com.ragapi.service.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live preview of the answer the LLM is writing, keyed by the chat trace id. A planned turn
 * (the turn pipeline) never shows its draft: subscribers get {@code progress} events while it is
 * written and checked, then the checked answer as one {@code snapshot} and {@code done}.
 *
 * The student's browser subscribes when it sends a question; the provider chain
 * pushes tokens here while it generates. The n8n response is still the answer of
 * record: this stream only lets the student read the draft as it is written.
 * In-memory, so it covers a single backend instance.
 */
@Slf4j
@Service
public class AnswerStreamHub {

    static final Duration EMITTER_TIMEOUT = Duration.ofMinutes(4);
    private static final Duration KEEP_FINISHED = Duration.ofSeconds(90);
    private static final Duration KEEP_IDLE = Duration.ofMinutes(5);
    private static final int MAX_STREAMS = 1000;
    private static final int MAX_CHARS = 120_000;
    private static final String THINK_OPEN = "<think>";
    private static final String THINK_CLOSE = "</think>";

    private final ConcurrentHashMap<String, Stream> streams = new ConcurrentHashMap<>();
    private final ObjectMapper json = new ObjectMapper();

    /** Opens a subscription for {@code ownerId}; null when the trace belongs to someone else. */
    public SseEmitter subscribe(String traceId, String ownerId) {
        String key = safeKey(traceId);
        if (key == null || ownerId == null || ownerId.isBlank()) return null;
        if (streams.size() >= MAX_STREAMS && !streams.containsKey(key)) evict(Instant.now());
        Stream stream = streams.computeIfAbsent(key, ignored -> new Stream(ownerId.trim()));
        if (!stream.owner.equals(ownerId.trim())) return null;

        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT.toMillis());
        emitter.onCompletion(() -> stream.emitters.remove(emitter));
        emitter.onTimeout(() -> stream.emitters.remove(emitter));
        emitter.onError(ignored -> stream.emitters.remove(emitter));
        synchronized (stream) {
            stream.touched = Instant.now();
            if (!send(emitter, "snapshot", Map.of("text", stream.visible))) return emitter;
            if (stream.stage != null && !stream.finished
                    && !send(emitter, "progress", Map.of("stage", stream.stage))) return emitter;
            if (stream.finished) {
                send(emitter, "done", Map.of());
                emitter.complete();
                return emitter;
            }
            stream.emitters.add(emitter);
        }
        return emitter;
    }

    /** Starts (or restarts, after a provider failover) the draft for this trace. */
    public void begin(String traceId, String ownerId) {
        String key = safeKey(traceId);
        if (key == null || ownerId == null || ownerId.isBlank()) return;
        Stream stream = streams.computeIfAbsent(key, ignored -> new Stream(ownerId.trim()));
        if (!stream.owner.equals(ownerId.trim())) return;
        synchronized (stream) {
            // A planned turn shows only its checked answer: a provider attempt changes nothing on screen.
            if (stream.draftsHeld) return;
            boolean restart = stream.attempts > 0;
            stream.attempts++;
            stream.producing = true;
            stream.finished = false;
            stream.touched = Instant.now();
            stream.raw.setLength(0);
            stream.visible = "";
            // A second attempt means the previous provider failed: the student sees
            // the half-written draft disappear and a "retrying" note instead.
            if (restart) broadcast(stream, "retry", Map.of());
        }
    }

    /**
     * Every provider failed: take the half-written draft off the student's screen
     * so nobody reads an unfinished answer while the error reply is on its way.
     */
    public void discard(String traceId, String ownerId) {
        String key = safeKey(traceId);
        if (key == null) return;
        Stream stream = streams.get(key);
        if (stream == null || ownerId == null || !stream.owner.equals(ownerId.trim())) return;
        synchronized (stream) {
            if (stream.draftsHeld) return;
            stream.producing = false;
            stream.raw.setLength(0);
            stream.touched = Instant.now();
            if (!stream.visible.isEmpty()) {
                stream.visible = "";
                broadcast(stream, "snapshot", Map.of("text", ""));
            }
        }
    }

    public void append(String traceId, String token) {
        String key = safeKey(traceId);
        if (key == null || token == null || token.isEmpty()) return;
        Stream stream = streams.get(key);
        if (stream == null) return;
        synchronized (stream) {
            if (!stream.producing || stream.draftsHeld || stream.raw.length() >= MAX_CHARS) return;
            stream.raw.append(token);
            stream.touched = Instant.now();
            String next = visibleText(stream.raw);
            String previous = stream.visible;
            if (next.equals(previous)) return;
            stream.visible = next;
            if (next.startsWith(previous)) {
                broadcast(stream, "delta", Map.of("t", next.substring(previous.length())));
            } else {
                broadcast(stream, "snapshot", Map.of("text", next));
            }
        }
    }

    /**
     * A planned turn shows the student only an answer that passed its check: from now on, tokens the
     * provider layer pushes for this trace are ignored, and a provider restart clears or announces nothing.
     */
    public void holdDrafts(String traceId, String ownerId) {
        String key = safeKey(traceId);
        if (key == null || ownerId == null || ownerId.isBlank()) return;
        if (streams.size() >= MAX_STREAMS && !streams.containsKey(key)) evict(Instant.now());
        Stream stream = streams.computeIfAbsent(key, ignored -> new Stream(ownerId.trim()));
        if (!stream.owner.equals(ownerId.trim())) return;
        synchronized (stream) {
            stream.draftsHeld = true;
            stream.producing = false;
            stream.raw.setLength(0);
            stream.touched = Instant.now();
        }
    }

    /** Tells subscribers which step the turn is on (event {@code progress}); the text they see is unchanged. */
    public void progress(String traceId, String stage) {
        String key = safeKey(traceId);
        if (key == null || stage == null || stage.isBlank()) return;
        Stream stream = streams.get(key);
        if (stream == null) return;
        synchronized (stream) {
            if (stream.finished) return;
            stream.stage = stage;
            stream.touched = Instant.now();
            broadcast(stream, "progress", Map.of("stage", stage));
        }
    }

    /** Shows the checked answer as one {@code snapshot}, then ends the stream with {@code done}. */
    public void publishVerified(String traceId, String ownerId, String text) {
        String key = safeKey(traceId);
        if (key == null || ownerId == null) return;
        Stream stream = streams.get(key);
        if (stream == null || !stream.owner.equals(ownerId.trim())) return;
        synchronized (stream) {
            if (stream.finished) return;
            String visible = text == null ? "" : text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
            stream.producing = false;
            stream.raw.setLength(0);
            stream.visible = visible;
            stream.touched = Instant.now();
            broadcast(stream, "snapshot", Map.of("text", visible));
        }
        complete(traceId);
    }

    /** The request that owned this trace is over: close every subscriber. */
    public void complete(String traceId) {
        String key = safeKey(traceId);
        if (key == null) return;
        Stream stream = streams.get(key);
        if (stream == null) return;
        synchronized (stream) {
            stream.finished = true;
            stream.producing = false;
            stream.touched = Instant.now();
            broadcast(stream, "done", Map.of());
            for (SseEmitter emitter : List.copyOf(stream.emitters)) {
                try {
                    emitter.complete();
                } catch (RuntimeException ignored) {
                    // Already closed by the client.
                }
            }
            stream.emitters.clear();
        }
    }

    @Scheduled(fixedDelay = 60_000)
    void evictStale() {
        evict(Instant.now());
    }

    private void evict(Instant now) {
        streams.entrySet().removeIf(entry -> {
            Stream stream = entry.getValue();
            Duration keep = stream.finished ? KEEP_FINISHED : KEEP_IDLE;
            if (stream.touched.plus(keep).isAfter(now)) return false;
            for (SseEmitter emitter : List.copyOf(stream.emitters)) {
                try {
                    emitter.complete();
                } catch (RuntimeException ignored) {
                    // Already closed.
                }
            }
            return true;
        });
    }

    /**
     * What the student may see of the raw draft: reasoning inside think tags is
     * dropped, and a tag that is still being written is held back.
     */
    static String visibleText(CharSequence raw) {
        String text = raw.toString();
        StringBuilder out = new StringBuilder(text.length());
        int index = 0;
        while (index < text.length()) {
            int open = text.indexOf(THINK_OPEN, index);
            if (open < 0) {
                out.append(text, index, text.length());
                break;
            }
            out.append(text, index, open);
            int close = text.indexOf(THINK_CLOSE, open + THINK_OPEN.length());
            if (close < 0) return trimLeading(out);
            index = close + THINK_CLOSE.length();
        }
        int tagStart = out.lastIndexOf("<");
        if (tagStart >= 0) {
            String tail = out.substring(tagStart);
            if (THINK_OPEN.startsWith(tail) || THINK_CLOSE.startsWith(tail)) out.setLength(tagStart);
        }
        return trimLeading(out);
    }

    private static String trimLeading(StringBuilder value) {
        int start = 0;
        while (start < value.length() && Character.isWhitespace(value.charAt(start))) start++;
        return value.substring(start);
    }

    private void broadcast(Stream stream, String event, Map<String, ?> payload) {
        for (SseEmitter emitter : List.copyOf(stream.emitters)) {
            if (!send(emitter, event, payload)) stream.emitters.remove(emitter);
        }
    }

    private boolean send(SseEmitter emitter, String event, Map<String, ?> payload) {
        try {
            emitter.send(SseEmitter.event().name(event).data(json.writeValueAsString(payload)));
            return true;
        } catch (IOException | IllegalStateException closed) {
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // Already closed.
            }
            return false;
        }
    }

    private static String safeKey(String traceId) {
        if (traceId == null) return null;
        String trimmed = traceId.trim();
        return !trimmed.isEmpty() && trimmed.length() <= 128 && trimmed.matches("[A-Za-z0-9._:-]+") ? trimmed : null;
    }

    private static final class Stream {
        private final String owner;
        private final StringBuilder raw = new StringBuilder();
        private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
        private volatile String visible = "";
        private volatile boolean producing;
        private volatile boolean finished;
        /** Set for a planned turn: only its checked answer is shown. */
        private volatile boolean draftsHeld;
        /** The planned turn's current step, sent to a subscriber that joins late. */
        private volatile String stage;
        private int attempts;
        private volatile Instant touched = Instant.now();

        private Stream(String owner) {
            this.owner = owner;
        }
    }
}
