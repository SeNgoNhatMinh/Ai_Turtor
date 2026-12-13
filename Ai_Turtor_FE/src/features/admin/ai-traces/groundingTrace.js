// Reads the grounding check out of the events the backend recorded for a trace: what the writer
// read, what the check read, each verdict and the final outcome. Nothing here is inferred: a part
// whose recorded output cannot be read is shown as unreadable.

const VERDICT_MARK = '\n\n--- verdict (evidence sha256 ';
const WRITER_MARK = '\n\n--- material the lesson was written from ---\n';
const UNREAD_ONLY_PREFIX = 'units supported only by passages the writer did not read: ';
const UNREAD_PREFIX = 'evidence passages the writer did not read: ';

const upper = (value) => String(value || '').toUpperCase();
const outputOf = (event) => String(event?.output || event?.outputPreview || '');

const SUPPORT = { S: 'SUPPORTED', U: 'UNSUPPORTED', N: 'NO_CLAIM' };

function parseJsonObject(text) {
  const start = text.indexOf('{');
  const end = text.lastIndexOf('}');
  if (start < 0 || end <= start) return null;
  try {
    return JSON.parse(text.slice(start, end + 1));
  } catch {
    return null;
  }
}

function parseUnitTexts(text) {
  const units = new Map();
  text.split('\n').forEach((line) => {
    const match = line.match(/^\[([A-Z]\d+)\]\s*(.*)$/);
    if (match) units.set(match[1], match[2]);
  });
  return units;
}

function parseWriterNote(text) {
  if (!text) return null;
  if (text.trim() === 'not recorded') return { recorded: false, unread: [], unreadOnly: [] };
  const lines = text.split('\n');
  const unreadLine = lines.find((line) => line.startsWith(UNREAD_PREFIX));
  const unreadOnlyLine = lines.find((line) => line.startsWith(UNREAD_ONLY_PREFIX));
  const unread = unreadLine ? unreadLine.slice(UNREAD_PREFIX.length).trim() : '';
  return {
    recorded: true,
    unread: !unread || unread === 'none' ? [] : unread.split(',').map((id) => id.trim()).filter(Boolean),
    unreadOnly: unreadOnlyLine
      ? unreadOnlyLine.slice(UNREAD_ONLY_PREFIX.length).split(/,\s*(?=[A-Z]\d+\s)/).map((item) => item.trim())
      : [],
  };
}

/** One recorded check part: its units with their verdict, or why it has none. */
export function parseVerdictOutput(output) {
  const text = String(output || '');
  const at = text.indexOf(VERDICT_MARK);
  if (at < 0) return { readable: false, units: [] };
  const unitTexts = parseUnitTexts(text.slice(0, at));
  const rest = text.slice(at + VERDICT_MARK.length);
  const fingerprint = rest.slice(0, rest.indexOf(')')).trim();
  const body = rest.slice(rest.indexOf('\n') + 1);
  const writerAt = body.indexOf(WRITER_MARK);
  const verdictText = writerAt < 0 ? body : body.slice(0, writerAt);
  const writer = writerAt < 0 ? null : parseWriterNote(body.slice(writerAt + WRITER_MARK.length));
  if (verdictText.startsWith('FAILED:')) {
    return {
      readable: true,
      failed: true,
      problem: verdictText.slice('FAILED:'.length).split('\n')[0].trim(),
      fingerprint,
      units: [...unitTexts].map(([id, unitText]) => ({ id, text: unitText, support: null, evidence: [] })),
      writer,
    };
  }
  const verdict = parseJsonObject(verdictText);
  if (!verdict || typeof verdict.units !== 'object' || verdict.units === null) {
    return { readable: false, fingerprint, units: [], writer };
  }
  const units = [...unitTexts].map(([id, unitText]) => {
    const [code, ...evidence] = String(verdict.units[id] || '').trim().split(/\s+/);
    return { id, text: unitText, support: SUPPORT[code] || null, evidence: evidence.filter(Boolean) };
  });
  return {
    readable: true,
    failed: false,
    covered: typeof verdict.covered === 'boolean' ? verdict.covered : null,
    fingerprint,
    units,
    writer,
  };
}

/** The recorded outcome: {part, outcome, units, removed}, or null when it cannot be read. */
export function parseOutcomeOutput(output) {
  const parsed = parseJsonObject(String(output || ''));
  if (!parsed || typeof parsed.outcome !== 'string') return null;
  return {
    part: parsed.part || 'lesson',
    outcome: parsed.outcome,
    units: Number.isFinite(parsed.units) ? parsed.units : null,
    removed: Array.isArray(parsed.removed) ? parsed.removed.map(String) : [],
  };
}

const byTime = (a, b) => new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();

/** The grounding check of a trace, or null when the trace recorded none. */
export function groundingSummary(events = []) {
  const recorded = (Array.isArray(events) ? events : [])
    .filter((event) => ['VERIFY_GROUNDING', 'GENERATION_EVIDENCE'].includes(upper(event?.stage)))
    .sort(byTime);
  if (recorded.length === 0) return null;
  const summary = { outcomes: [], checks: [], checkMaterial: [], writerMaterial: [] };
  recorded.forEach((event, index) => {
    const id = String(event.workerId || '');
    const key = event.id || `${id}-${index}`;
    if (upper(event.stage) === 'GENERATION_EVIDENCE') {
      summary.writerMaterial.push({ key, label: event.workerName || id });
    } else if (id === 'grounding-outcome') {
      const outcome = parseOutcomeOutput(outputOf(event));
      if (outcome) summary.outcomes.push({ key, ...outcome });
    } else if (id.endsWith('-material')) {
      summary.checkMaterial.push({ key, part: id.slice(0, -'-material'.length), label: event.workerName || id });
    } else if (id.startsWith('grounding-check')) {
      summary.checks.push({
        key,
        part: id,
        label: event.workerName || id,
        truncated: Boolean(event.outputTruncated),
        ...parseVerdictOutput(outputOf(event)),
      });
    }
  });
  return summary;
}
