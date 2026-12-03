import { API_BASE_URL } from '../../../services/apiClient';
import { getAuthToken } from '../../auth/services/tokenStorage';

// React re-renders the markdown on every update; ~20 a second already reads as
// continuous typing and leaves the main thread free for scrolling.
const UPDATE_INTERVAL_MS = 50;

/** Splits a server-sent-events buffer into complete events and the unfinished rest. */
export function parseSseEvents(buffer) {
  const events = [];
  const blocks = String(buffer || '').replace(/\r\n/g, '\n').split('\n\n');
  const rest = blocks.pop() ?? '';
  for (const block of blocks) {
    let name = 'message';
    const data = [];
    for (const line of block.split('\n')) {
      if (line.startsWith('event:')) name = line.slice(6).trim();
      else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''));
    }
    if (data.length) events.push({ name, data: data.join('\n') });
  }
  return { events, rest };
}

const RECONNECT_DELAYS_MS = [600, 1500, 3000];

const wait = (ms, signal) => new Promise((resolve) => {
  const timer = window.setTimeout(resolve, ms);
  signal?.addEventListener('abort', () => {
    window.clearTimeout(timer);
    resolve();
  }, { once: true });
});

/**
 * Follows the live draft of the answer being generated for `traceId` and calls
 * `onText(fullTextSoFar, { retrying })` as it changes. `retrying` is true when the
 * backend dropped a failed draft and started over with another model.
 *
 * A dropped connection reconnects a few times; each connection starts with the
 * whole draft so far, so nothing is lost. Any other failure just ends the
 * preview, and the normal reply still arrives through n8n.
 */
export async function followAnswerStream({ traceId, signal, onText }) {
  if (!traceId || typeof fetch !== 'function' || typeof TextDecoder === 'undefined') return '';
  let text = '';
  let retrying = false;
  let delivered = null;
  let timer = 0;
  const flush = () => {
    timer = 0;
    const key = `${retrying ? 1 : 0}:${text}`;
    if (key !== delivered && !signal?.aborted) {
      delivered = key;
      onText?.(text, { retrying });
    }
  };
  const schedule = (now = false) => {
    if (now) {
      if (timer) window.clearTimeout(timer);
      flush();
      return;
    }
    if (!timer) timer = window.setTimeout(flush, UPDATE_INTERVAL_MS);
  };

  // Returns 'done' when the backend finished, 'stop' when there is nothing to
  // follow, 'dropped' when the connection broke and is worth reopening.
  const connect = async () => {
    const token = getAuthToken();
    let response;
    try {
      response = await fetch(`${API_BASE_URL}/ai/answer-stream/${encodeURIComponent(traceId)}`, {
        headers: {
          Accept: 'text/event-stream',
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
        signal,
        cache: 'no-store',
      });
    } catch {
      return signal?.aborted ? 'stop' : 'dropped';
    }
    if (!response.ok || !response.body) return response.status >= 500 ? 'dropped' : 'stop';
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    try {
      for (;;) {
        const { value, done } = await reader.read();
        if (done) return 'dropped';
        buffer += decoder.decode(value, { stream: true });
        const parsed = parseSseEvents(buffer);
        buffer = parsed.rest;
        for (const event of parsed.events) {
          let payload = {};
          try {
            payload = JSON.parse(event.data);
          } catch {
            continue;
          }
          if (event.name === 'done') {
            reader.cancel().catch(() => {});
            return 'done';
          }
          if (event.name === 'retry') {
            text = '';
            retrying = true;
            schedule(true);
            continue;
          }
          if (event.name === 'snapshot') text = String(payload.text || '');
          else if (event.name === 'delta') text += String(payload.t || '');
          else continue;
          // Back to normal once the new model has written body text (a heading
          // alone is not shown yet).
          if (/\p{L}/u.test(text.replace(/^\s*#{1,6}\s.*$/gm, ''))) retrying = false;
          schedule();
        }
      }
    } catch {
      return signal?.aborted ? 'stop' : 'dropped';
    }
  };

  try {
    for (let attempt = 0; ; attempt += 1) {
      const outcome = await connect();
      if (outcome !== 'dropped' || signal?.aborted || attempt >= RECONNECT_DELAYS_MS.length) break;
      await wait(RECONNECT_DELAYS_MS[attempt], signal);
      if (signal?.aborted) break;
    }
  } finally {
    if (timer) window.clearTimeout(timer);
    flush();
  }
  return text;
}
