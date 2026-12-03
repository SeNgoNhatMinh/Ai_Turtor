import { cutAtUnderstandingCheck, extractUnderstandingCheck } from './understandingCheck.js';

const REVEAL_MIN_CHARS = 32;

// Pace is set in characters per second, not per frame, so it reads the same on
// 60 Hz and 120 Hz screens. Short replies still take long enough to feel typed;
// long ones are capped so nobody waits more than a few seconds.
const CHARS_PER_SECOND = 170;
const MIN_DURATION_MS = 900;
const MAX_DURATION_MS = 5500;
// How far past the pace target we may run to finish the current word.
const WORD_SNAP_LIMIT = 18;

export function revealSourceMarkdown(markdown) {
  const text = String(markdown || '');
  const extracted = extractUnderstandingCheck(text);
  return extracted.quiz ? String(extracted.before || '') : text;
}

export function shouldRevealAnswer({ enabled = false, markdown = '', reducedMotion = false } = {}) {
  if (!enabled || reducedMotion) return false;
  return revealSourceMarkdown(markdown).trim().length >= REVEAL_MIN_CHARS;
}

export function revealDurationMs(length) {
  const size = Math.max(0, Number(length) || 0);
  const natural = (size / CHARS_PER_SECOND) * 1000;
  return Math.round(Math.min(MAX_DURATION_MS, Math.max(MIN_DURATION_MS, natural)));
}

/** Where the reveal should be after `elapsedMs`, moved forward to the end of a word. */
export function revealIndexAt(full, elapsedMs, durationMs) {
  const text = String(full || '');
  if (!text.length) return 0;
  const duration = Math.max(1, Number(durationMs) || 1);
  const progress = Math.min(1, Math.max(0, (Number(elapsedMs) || 0) / duration));
  if (progress >= 1) return text.length;
  return snapToWordEnd(text, Math.ceil(text.length * progress));
}

function snapToWordEnd(text, target) {
  let index = Math.min(text.length, Math.max(0, target));
  const limit = index + WORD_SNAP_LIMIT;
  while (index < text.length && index < limit && !/\s/.test(text[index])) index += 1;
  return index;
}

/** Kept for callers that step by a fixed stride. */
export function nextRevealIndex(full, current, step) {
  const text = String(full || '');
  const from = Math.max(0, Number(current) || 0);
  if (from >= text.length) return text.length;
  const target = snapToWordEnd(text, from + Math.max(1, Number(step) || 1));
  return target < text.length && /\s/.test(text[target]) ? target + 1 : target;
}

const countOf = (text, token) => text.split(token).length - 1;

// Until its "|---|" row arrives, a table's header line renders as a paragraph of
// pipes. Hold the whole table back until header and separator are both there.
function holdUnfinishedTable(text) {
  const lines = text.split('\n');
  if (lines[lines.length - 1] === '') lines.pop();
  let start = lines.length;
  while (start > 0 && /^\s*\|/.test(lines[start - 1])) start -= 1;
  const tableLines = lines.slice(start);
  const ready = tableLines.length >= 2 && /^\s*\|?\s*:?-{3,}/.test(tableLines[1]);
  if (!tableLines.length || ready) return text;
  return lines.slice(0, start).join('\n') + (start > 0 ? '\n' : '');
}

/**
 * The first `index` characters, cut so the partial markdown still renders the way
 * the finished answer will: no raw table pipes, no runaway code block, no stray `**`.
 */
export function safeRevealMarkdown(source, index) {
  const full = String(source || '');
  const end = Math.min(full.length, Math.max(0, Number(index) || 0));
  if (end >= full.length) return full;
  return safePartialMarkdown(full.slice(0, end));
}

/**
 * The live draft of an answer still being generated, ready to render: nothing
 * from the understanding check on (its answer key must stay hidden until the
 * student answers), and no half-written markdown.
 */
export function streamDraftMarkdown(draft) {
  return safePartialMarkdown(cutAtUnderstandingCheck(String(draft || '')));
}

/** Text that is known to be cut mid-answer, trimmed so it still renders cleanly. */
export function safePartialMarkdown(partial) {
  let text = String(partial || '');

  // A display-math block renders only once closed.
  if (countOf(text, '$$') % 2 === 1) text = text.slice(0, text.lastIndexOf('$$'));

  // Inside a code fence: close it, so the code grows inside its box.
  const fences = text.match(/^[ \t]*(```|~~~)/gm) || [];
  if (fences.length % 2 === 1) return `${text.replace(/\s+$/, '')}\n${fences[fences.length - 1].trim()}`;

  const lineStart = text.lastIndexOf('\n') + 1;
  let line = text.slice(lineStart);

  // Tables appear row by row: a half-written row would show raw pipes.
  if (/^\s*\|/.test(line)) return holdUnfinishedTable(text.slice(0, lineStart));

  // Hold back an inline marker that is still open on the line being written.
  if (countOf(line, '**') % 2 === 1) line = line.slice(0, line.lastIndexOf('**'));
  if (countOf(line.replaceAll('**', ''), '`') % 2 === 1) line = line.slice(0, line.lastIndexOf('`'));
  // An unfinished link shows as "[text" until its "](url)" arrives. Brackets inside
  // code spans (`arr[i]`) are not links, so blank those spans before looking.
  const scan = line.replace(/`[^`]*`/g, (span) => ' '.repeat(span.length));
  const bracket = scan.lastIndexOf('[');
  if (bracket !== -1 && !/\]\([^)]*\)/.test(scan.slice(bracket))) line = line.slice(0, bracket);

  return text.slice(0, lineStart) + line;
}
