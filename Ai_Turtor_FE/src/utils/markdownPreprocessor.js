import React from 'react';
import { sanitizeLinkUrl } from './markdownSecurity.js';
import { extractSourceFileLabels, isMaterialSourceText } from './sourceLabels.js';
import { normalizeUnicodeText } from './textEncoding.js';
import { stripConcatenatedLessonTail } from '../features/student/learning/studySuggestionPrompt.js';

/**
 * =========================================================
 * AI MARKDOWN NORMALIZER ENGINE
 * Production-grade — React Chat UI / AI Tutor
 *
 * Pipeline order:
 *   1. Repair encoding and normalize Unicode/newlines/spacing
 *   2. Protect original code fences and math
 *   3. Normalize math delimiters and protect converted math
 *   4. Normalize known headings, lists, tables and blockquotes
 *   5. Sanitize links
 *   6. Restore protected blocks
 *   7. Final blank-line collapse
 * =========================================================
 */

/* =========================================================
 * 1. UTILITIES
 * ========================================================= */

/**
 * Normalize \r\n and stray \r to \n.
 */
function normalizeNewlines(text) {
  return String(text || '')
    .replace(/\r\n/g, '\n')
    .replace(/\r/g, '\n');
}

/**
 * Strip trailing spaces / tabs on every line.
 */
function trimTrailingWhitespace(text) {
  return text.replace(/[ \t]+$/gm, '');
}

/**
 * Collapse runs of 3+ blank lines into exactly 2 (\n\n).
 */
function collapseBlankLines(text) {
  return text.replace(/\n{3,}/g, '\n\n');
}

const VIETNAMESE_SECTION_REPLACEMENTS = [
  [/^tai lieu mon hoc$/i, 'Tài liệu môn học'],
  [/^theo tai lieu mon hoc$/i, 'Theo tài liệu môn học'],
  [/^vi du nho$/i, 'Ví dụ nhỏ'],
  [/^luu y de hoc tot hon$/i, 'Lưu ý để học tốt hơn'],
  [/^nguon tai lieu da dung$/i, 'Nguồn tài liệu đã dùng'],
  [/^mo ta\b/i, 'Mô tả'],
  [/^cau truc\b/i, 'Cấu trúc'],
  [/^gia tri\b/i, 'Giá trị'],
  [/^cac he thong\b/i, 'Các hệ thống'],
  [/^thuat toan\b/i, 'Thuật toán'],
  [/^cong thuc\b/i, 'Công thức'],
  [/^dinh nghia\b/i, 'Định nghĩa'],
  [/^khai niem\b/i, 'Khái niệm'],
  [/^chuyen doi\b/i, 'Chuyển đổi'],
  [/^co so\b/i, 'Cơ số'],
  [/^phan\b/i, 'Phần'],
  [/^tom tat\b/i, 'Tóm tắt'],
  [/^ket luan\b/i, 'Kết luận'],
  [/^ket qua\b/i, 'Kết quả'],
  [/^buoc\b/i, 'Bước'],
  [/^dac diem\b/i, 'Đặc điểm'],
  [/^tinh chat\b/i, 'Tính chất'],
  [/^so sanh\b/i, 'So sánh'],
  [/^ung dung\b/i, 'Ứng dụng'],
  [/^phuong phap\b/i, 'Phương pháp'],
];

function toVietnameseSectionKey(value) {
  return String(value || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .replace(/\s+/g, ' ')
    .trim()
    .toLowerCase();
}

function unwrapSimpleMarkdownDecoration(value) {
  let text = String(value || '').trim();
  const wrappers = [
    [/^\*\*([\s\S]+)\*\*$/, '$1'],
    [/^__([\s\S]+)__$/, '$1'],
    [/^`([\s\S]+)`$/, '$1'],
  ];

  wrappers.forEach(([pattern, replacement]) => {
    text = text.replace(pattern, replacement).trim();
  });

  return text.replace(/\s*[:：]\s*$/, '').trim();
}

const VIETNAMESE_EXACT_SECTION_LABELS = {
  'tai lieu mon hoc': 'Tài liệu môn học',
  'theo tai lieu mon hoc': 'Theo tài liệu môn học',
  'vi du nho': 'Ví dụ nhỏ',
  'vi du nho neu can': 'Ví dụ nhỏ nếu cần',
  'luu y de hoc tot hon': 'Lưu ý để học tốt hơn',
  'nguon tai lieu da dung': 'Nguồn tài liệu đã dùng',
  'chan doan van de': 'Chẩn đoán vấn đề',
  'nguyen nhan co the': 'Nguyên nhân có thể',
  'cach debug tung buoc': 'Cách debug từng bước',
  'goi y sua': 'Gợi ý sửa',
  'chu de nen on lai': 'Chủ đề nên ôn lại',
  'bai tiep theo': 'Bài tiếp theo',
  'kiem tra hieu': 'Kiểm tra hiểu',
  'hoc chuyen sau': 'Học chuyên sâu',
  'hoc tiep phan nay': 'Học tiếp phần này',
};

function normalizeVietnameseSectionLine(line) {
  const prefix = line.match(/^(\s*#{0,6}\s*)/)?.[1] || '';
  const body = line.slice(prefix.length).trim();
  if (!body || body.length > 90) return line;

  const unwrappedBody = unwrapSimpleMarkdownDecoration(body).replace(/^\d+\.\s+/, '');
  const exactLabel = VIETNAMESE_EXACT_SECTION_LABELS[toVietnameseSectionKey(unwrappedBody)];
  if (exactLabel) {
    return `${prefix}${exactLabel}`;
  }

  for (const [pattern, replacement] of VIETNAMESE_SECTION_REPLACEMENTS) {
    if (pattern.test(body)) {
      return `${prefix}${body.replace(pattern, replacement)}`;
    }
  }

  return line;
}

function normalizeVietnameseSectionLabels(text) {
  return text
    .split('\n')
    .map(normalizeVietnameseSectionLine)
    .join('\n');
}

/* =========================================================
 * 2. LINE DETECTORS
 * ========================================================= */

function isPromptLeakLine(line) {
  const text = String(line || '').trim();
  if (!text) return false;
  if (/^\s*[-*+]?\s*["'`“”]+#{1,6}\s*/.test(text)) return true;
  return /the prompt says|as per instruction|as instructed|i'?ll omit|i will omit|numbered path provided|omit as per|wait,?\s+the prompt|otherwise omit|name the next bài|leave it blank as instructed|include the heading|actually,?\s+the prompt|numbered lesson path/i.test(text);
}

function isValidNextLessonBullet(line) {
  return /^\s*[-*+]?\s*(?:bài|bai)\s+\d+\s*[:：.\-\u2013\u2014]/i.test(String(line || '').trim());
}

function stripPromptLeak(text) {
  const withoutParens = String(text || '').replace(
    /\(\s*(?:Omit as per|Wait,?\s+the prompt|The prompt says|as per instruction|Actually,?\s+the prompt)[\s\S]*?\)/gi,
    '',
  );
  const lines = withoutParens.split('\n').filter((line) => !isPromptLeakLine(line));
  const output = [];
  for (let index = 0; index < lines.length; index += 1) {
    const line = lines[index];
    if (!/^#{1,6}\s*bài tiếp theo\s*$/i.test(line.trim())) {
      output.push(line);
      continue;
    }
    const body = [];
    let cursor = index + 1;
    while (cursor < lines.length && !isHeadingLine(lines[cursor])) {
      body.push(lines[cursor]);
      cursor += 1;
    }
    if (body.some(isValidNextLessonBullet)) {
      output.push(line, ...body);
    }
    index = cursor - 1;
  }
  return output.join('\n').replace(/\n{3,}/g, '\n\n').trim();
}

function dropHeadingSection(text, headingPattern) {
  const lines = String(text || '').split('\n');
  const output = [];
  for (let index = 0; index < lines.length; index += 1) {
    const line = lines[index];
    if (!headingPattern.test(line.trim())) {
      output.push(line);
      continue;
    }
    let cursor = index + 1;
    while (cursor < lines.length && !isHeadingLine(lines[cursor])) {
      cursor += 1;
    }
    index = cursor - 1;
  }
  return output.join('\n').replace(/\n{3,}/g, '\n\n').trim();
}

function stripNumberedCurriculumFromNormalAnswer(text) {
  const source = String(text || '');
  const isNormalQa = /^#{1,6}\s*theo tài liệu môn học\s*$/im.test(source);
  if (!isNormalQa) {
    return source;
  }
  let result = dropHeadingSection(source, /^#{1,6}\s*lộ trình học\s*$/i);
  result = dropHeadingSection(result, /^#{1,6}\s*bắt đầu thế nào\s*$/i);
  result = dropHeadingSection(result, /^#{1,6}\s*bài tiếp theo\s*$/i);
  return result;
}

function isFenceLine(line) {
  return /^\s*(```|~~~)/.test(line);
}

function isListLine(line) {
  return /^\s*(?:[-*+]\s+|\d+[.)]\s+)/.test(line);
}

function isTableLine(line) {
  const t = line.trim();
  if (!t.includes('|')) return false;
  const cells = t.replace(/^\|/, '').replace(/\|$/, '').split('|').map((c) => c.trim());
  return cells.length >= 2;
}

function looksLikeFakeHeader(cells) {
  const joined = cells.map((c) => String(c || '').trim()).join('');
  if (!joined || /^table$/i.test(joined)) return true;
  return cells.every((c) => !String(c || '').trim() || /^:?-{2,}:?$/.test(String(c).trim()));
}

function looksLikeCodeRow(cells) {
  return cells.some((c) => /[<>]|<%|%>|jsp:|@\w+/.test(String(c || '')));
}

function isHeadingLine(line) {
  return /^#{1,6}\s+/.test(line.trim());
}

/* =========================================================
 * 3. INLINE TABLE HARD-FIX
 * =========================================================
 * AI sometimes smashes an entire table into one line:
 *   "Text: | A | B | |---|---| |1|2|"
 *
 * Strategy: detect consecutive pipe-groups and split them
 * onto separate lines.
 * ========================================================= */

function hardFixInlineTables(text) {
  return text.split('\n').map((line) => {
    // A row containing empty cells also has "| |". Only split when an inline
    // separator proves that multiple complete rows were joined on this line.
    if (!/\|\s*\|/.test(line) || !/\|\s*:?-{3,}/.test(line)) return line;
    const firstPipe = line.indexOf('|');
    const prefix = line.slice(0, firstPipe).trimEnd();
    const rows = line.slice(firstPipe)
      .replace(/\|[ \t]+\|/g, '|\n|')
      .replace(/\|\|/g, '|\n|')
      .split('\n')
      .map((row) => row.trim())
      .filter(Boolean);
    return prefix ? `${prefix}\n\n${rows.join('\n')}` : rows.join('\n');
  }).join('\n');
}

/* =========================================================
 * 4. MATH NORMALIZATION
 * =========================================================
 * Handles:
 *   \[...\]  → $$ ... $$  (block)
 *   \(...\)  → $ ... $    (inline)
 *   Lone $ on a line → $$ (block delimiter)
 *   Blank lines INSIDE $$ blocks → removed
 *   Missing blank lines AROUND $$ → injected
 * ========================================================= */

function normalizeMath(text) {
  // A) Convert LaTeX display/inline delimiters
  let result = text
    .replace(/\\\[/g, '\n$$\n')
    .replace(/\\\]/g, '\n$$\n')
    .replace(/\\\(/g, '$')
    .replace(/\\\)/g, '$');

  // B) Convert isolated single-$ lines into $$ block delimiters
  let lines = result.split('\n').map((line) => {
    if (/^\s*\$\s*$/.test(line)) return '$$';
    return line;
  });

  // C) Remove blank lines inside $$ blocks (remark-math chokes on them)
  let inBlock = false;
  let cleaned = [];

  for (const line of lines) {
    if (/^\s*\$\$\s*$/.test(line)) {
      inBlock = !inBlock;
      cleaned.push('$$');
      continue;
    }
    if (inBlock && line.trim() === '') continue;
    cleaned.push(line);
  }

  // D) Ensure blank lines surround every $$ delimiter
  //    so remark-math treats them as paragraph-level blocks
  const spaced = [];
  for (let i = 0; i < cleaned.length; i++) {
    const cur = cleaned[i];
    const prev = spaced[spaced.length - 1];

    if (cur === '$$') {
      if (prev !== undefined && prev.trim() !== '') spaced.push('');
      spaced.push(cur);
      const next = cleaned[i + 1];
      if (next !== undefined && next.trim() !== '') spaced.push('');
    } else {
      spaced.push(cur);
    }
  }

  return spaced.join('\n');
}

/* =========================================================
 * 5. PROTECT / RESTORE BLOCKS
 * =========================================================
 * Code fences (```…```) and math blocks ($$…$$) must be
 * invisible to the normalizer steps that follow.
 *
 * We swap them with NUL-delimited placeholders, run the
 * pipeline, then swap them back.
 *
 * Uses a line-based state machine (not regex) to precisely
 * capture block boundaries without eating surrounding blanks.
 * ========================================================= */

const PLACEHOLDER_PREFIX = '\x00BLK';
const PLACEHOLDER_SUFFIX = '\x00';

function protectBlocks(text) {
  const vault = [];
  let id = 0;

  const store = (content) => {
    const key = `${PLACEHOLDER_PREFIX}${id++}${PLACEHOLDER_SUFFIX}`;
    vault.push({ key, content });
    return key;
  };

  // --- Pass 1: line-based scan for code fences and $$ blocks ---
  const lines = text.split('\n');
  const output = [];
  let blockLines = [];
  let blockType = null; // 'fence' | 'math'

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];

    if (blockType === null) {
      // Not inside a block — check for openers
      if (isFenceLine(line)) {
        blockType = 'fence';
        blockLines = [line];
      } else if (/^\s*\$\$\s*$/.test(line)) {
        blockType = 'math';
        blockLines = [line];
      } else {
        output.push(line);
      }
    } else if (blockType === 'fence') {
      blockLines.push(line);
      if (isFenceLine(line) && blockLines.length > 1) {
        // Closing fence found
        output.push(store(blockLines.join('\n')));
        blockLines = [];
        blockType = null;
      }
    } else if (blockType === 'math') {
      blockLines.push(line);
      if (/^\s*\$\$\s*$/.test(line) && blockLines.length > 1) {
        // Closing $$ found — strip any blank lines inside the block
        // (normalizeMath already removed them, but spacing lines from
        //  step D may have been absorbed by the state machine)
        const cleanedBlock = blockLines
          .filter((l) => l.trim() !== '' || /^\s*\$\$\s*$/.test(l))
          .join('\n');
        output.push(store(cleanedBlock));
        blockLines = [];
        blockType = null;
      }
    }
  }

  // Protect partial blocks too so streaming output is never rewritten.
  if (blockLines.length > 0) {
    output.push(store(blockLines.join('\n')));
  }

  let result = output.join('\n');

  // --- Pass 2: protect inline code before list repair sees shortcut '+' keys ---
  result = result.replace(
    /(`+)([^`\n]+?)\1/g,
    (match) => store(match),
  );

  // --- Pass 3: protect inline math ($…$) on single lines ---
  result = result.replace(
    /\$([^$\n]+)\$/g,
    (match) => store(match),
  );

  return { text: result, vault };
}

function restoreBlocks(text, vault) {
  // IMPORTANT: Do NOT use .replace() or .replaceAll() here!
  // JavaScript treats $$ in replacement strings as "insert literal $",
  // which silently destroys math block delimiters ($$).
  // Using split().join() avoids all replacement-pattern pitfalls.
  for (let i = vault.length - 1; i >= 0; i--) {
    text = text.split(vault[i].key).join(vault[i].content);
  }
  return text;
}

/* =========================================================
 * 6. LIST NORMALIZATION
 * =========================================================
 * Fixes:
 *   "-item"       → "- item"
 *   "1.item"      → "1. item"
 *
 * Only repair markers at the beginning of a line. Treating inline
 * `+`, `-` or numbered expressions as list markers corrupts equations.
 * ========================================================= */
function normalizeLists(text) {
  return text
    .replace(/^(\s*)[-*+](\S)/gm, '$1- $2')
    .replace(/^(\s*)(\d+)[.)](\S)/gm, '$1$2. $3');
}
/* =========================================================
 * 7. TABLE ENGINE (GFM)
 * =========================================================
 * Groups consecutive table-like lines and infers a missing separator row.
 * A table with conflicting column counts cannot be repaired safely: padding
 * would make unrelated cells appear to belong under the same heading.
 * ========================================================= */

function splitCells(line) {
  const trimmed = line.trim();
  const cells = [];
  let current = '';
  let inCode = false;
  for (let i = 0; i < trimmed.length; i += 1) {
    const char = trimmed[i];
    if (char === '`' && trimmed[i - 1] !== '\\') inCode = !inCode;
    if (char === '|' && !inCode && trimmed[i - 1] !== '\\') {
      cells.push(current.trim());
      current = '';
    } else {
      current += char;
    }
  }
  cells.push(current.trim());
  if (trimmed.startsWith('|')) cells.shift();
  if (trimmed.endsWith('|')) cells.pop();
  return cells;
}

function isSeparatorRow(cells) {
  return cells.length > 0 && cells.every((c) => /^:?-{3,}:?$/.test(c));
}

function wrapCodeishCell(cell) {
  const value = String(cell || '').trim();
  if (!value || value.includes('`')) return cell;
  if (/[<>]|<%|%>|jsp:|@WebServlet|doGet|doPost/.test(value)) {
    return `\`${value.replaceAll('`', '')}\``;
  }
  return cell;
}

function showMalformedTable(rows) {
  // The original answer remains in chat storage. Do not surface its broken
  // symbol-to-meaning mapping as a code block in a student lesson.
  if (!rows.length) return [];
  return [
    '> **Bảng ký hiệu bị lỗi nên đã được ẩn.** Phần này chưa đủ tin cậy để học; hãy xem nguồn tham khảo của bài hoặc hỏi lại để được giải thích bằng lời.',
  ];
}

function buildGfmTable(rows) {
  if (!rows.length) return [];

  const parsed = rows.map(splitCells);
  let header = parsed[0];
  let body = parsed.slice(1);

  if (looksLikeFakeHeader(header) && parsed.length > 1) {
    header = parsed[1];
    body = parsed.slice(2);
  }

  if (body.length && isSeparatorRow(body[0])) {
    body = body.slice(1);
  }
  if (looksLikeFakeHeader(header) && body.length) {
    header = body[0];
    body = body.slice(1);
  }
  if (body.length && isSeparatorRow(body[0])) {
    body = body.slice(1);
  }
  if (looksLikeCodeRow(header)) {
    const cols = Math.max(header.length, 2);
    body = [header, ...body];
    header = cols === 2 ? ['Cột 1', 'Cột 2'] : Array.from({ length: cols }, (_, i) => `Cột ${i + 1}`);
  }

  if (body.some((r) => r.length !== header.length)) {
    return showMalformedTable(rows);
  }

  const sep = Array(header.length).fill('---');

  return [
    `| ${header.map(wrapCodeishCell).join(' | ')} |`,
    `| ${sep.join(' | ')} |`,
    ...body.map((r) => `| ${r.map(wrapCodeishCell).join(' | ')} |`),
  ];
}

function repairTables(text) {
  const cleaned = String(text || '')
    .split('\n')
    .map((line) => {
      if (/^\s*TABLE\s*$/i.test(line)) return '';
      if (!isTableLine(line)) {
        const caption = line.trim().match(/^\|\s*([^|]+)\s*\|\s*$/);
        if (caption && !/^:?-{2,}:?$/.test(caption[1].trim())) {
          return caption[1].trim();
        }
      }
      return line;
    })
    .join('\n');
  const lines = cleaned.split('\n');
  const out = [];
  let buf = [];

  const flush = () => {
    if (buf.length) {
      out.push(...buildGfmTable(buf));
      buf = [];
    }
  };

  for (const line of lines) {
    if (isTableLine(line)) {
      buf.push(line);
    } else {
      flush();
      out.push(line);
    }
  }
  flush();
  return out.join('\n');
}

/* =========================================================
 * 8. HEADING INFERENCE
 * =========================================================
 * Vietnamese AI answers frequently emit section titles as
 * plain text (no # prefix). We detect them by pattern and
 * promote to ### headings.
 * ========================================================= */

// JavaScript's `\b` is ASCII-oriented and fails after Vietnamese characters
// such as "ý", "ụ" and "ị". Use an explicit Unicode-safe suffix instead.
const SECTION_BOUNDARY = '(?=\\s|:|$)';
const sectionPattern = (label) => new RegExp(`^${label}${SECTION_BOUNDARY}`, 'iu');

const HEADING_PATTERNS = [
  /^tài liệu môn học$/i,
  /^theo tài liệu môn học$/i,
  sectionPattern('mô tả'),
  sectionPattern('cấu trúc'),
  sectionPattern('giá trị'),
  /^các .+ được đề cập$/i,
  sectionPattern('thuật toán'),
  sectionPattern('ví dụ'),
  sectionPattern('lưu ý'),
  sectionPattern('nguồn tài liệu'),
  sectionPattern('công thức'),
  sectionPattern('định nghĩa'),
  sectionPattern('khái niệm'),
  sectionPattern('chuyển đổi'),
  sectionPattern('cơ số'),
  sectionPattern('phần'),
  sectionPattern('tóm tắt'),
  sectionPattern('kết luận'),
  sectionPattern('kết quả'),
  sectionPattern('bước'),
  sectionPattern('đặc điểm'),
  sectionPattern('tính chất'),
  sectionPattern('so sánh'),
  sectionPattern('ứng dụng'),
  sectionPattern('phương pháp'),
  sectionPattern('chẩn đoán'),
  sectionPattern('nguyên nhân'),
  sectionPattern('cách debug'),
  sectionPattern('gợi ý sửa'),
  sectionPattern('chủ đề nên ôn'),
];

function inferHeadings(text) {
  return text
    .split('\n')
    .map((line) => {
      const t = line.trim();
      if (
        t.length > 0 &&
        t.length < 90 &&
        !isHeadingLine(t) &&
        !isListLine(t) &&
        !isTableLine(t) &&
        !isFenceLine(t) &&
        HEADING_PATTERNS.some((p) => p.test(t))
      ) {
        return `### ${t}`;
      }
      return line;
    })
    .join('\n');
}

/* =========================================================
 * 8B. STUDY TIP ACTION LINKS
 * =========================================================
 * Backend/LLM often emits a "Lưu ý để học tốt hơn" section
 * as normal bullets or plain lines. The chat UI can analyze
 * those study tips, so we convert only that section into safe
 * internal markdown links. React markdown renders those links
 * as buttons through LinkRenderer.
 * ========================================================= */

function escapeMarkdownLabel(text) {
  return String(text || '').replace(/([\\[\]])/g, '\\$1');
}

function isStudyTipHeading(line) {
  const body = String(line || '').trim().replace(/^#{1,6}\s*/, '');
  const key = toVietnameseSectionKey(unwrapSimpleMarkdownDecoration(body));
  return key.startsWith('luu y')
    || key === 'bai tiep theo'
    || key === 'bai ke tiep'
    || key === 'hoc chuyen sau'
    || key === 'hoc tiep phan nay'
    || isCurriculumHeading(line);
}

/**
 * The numbered lesson path ("## Lộ trình học": 1. Bài 1: ..., 2. Bài 2: ...)
 * is a curriculum the student picks from, so its items must be clickable
 * exactly like the "Học chuyên sâu" bullets — clicking one starts that
 * lesson with the AI Tutor.
 */
function isCurriculumHeading(line) {
  const body = String(line || '').trim().replace(/^#{1,6}\s*/, '');
  const key = toVietnameseSectionKey(unwrapSimpleMarkdownDecoration(body));
  return key.startsWith('lo trinh')
    || key === 'chuong trinh hoc'
    || key === 'danh sach bai hoc'
    || key === 'cac bai hoc'
    || key === 'ke hoach hoc tap'
    || key === 'curriculum';
}

function isSourceHeading(line) {
  const body = String(line || '').trim().replace(/^#{1,6}\s*/, '');
  return /^nguồn tài liệu(?: đã dùng)?$/i.test(unwrapSimpleMarkdownDecoration(body));
}

function isSectionHeading(line) {
  return /^#{1,6}\s+\S/.test(line.trim());
}

function stripSourceListPrefix(line) {
  return String(line || '')
    .replace(/^\s*(?:[-*+]\s+|\d+[.)]\s+)/, '')
    .trim();
}

function hasMarkdownLink(text) {
  return /\[[^\]]+\]\([^)]+\)/.test(text);
}

function makeStudyTipLink(text, index) {
  return `[${escapeMarkdownLabel(text)}](#ai-study-tip-${index})`;
}

function isNextLessonStudyHeading(line) {
  const body = String(line || '').trim().replace(/^#{1,6}\s*/, '');
  const key = toVietnameseSectionKey(unwrapSimpleMarkdownDecoration(body));
  return key === 'bai tiep theo' || key === 'bai ke tiep';
}

function sanitizeStudyTipLabel(text, nextLessonSection) {
  const raw = unwrapSimpleMarkdownDecoration(String(text || '').trim());
  if (!nextLessonSection) return raw;
  const cleaned = stripConcatenatedLessonTail(raw);
  return /^(?:bắt đầu|bat dau)(?:\s+(?:bài|bai))?\s*$/i.test(cleaned) ? '' : cleaned;
}

function isEmptyStudyTipPlaceholder(text) {
  const plain = unwrapSimpleMarkdownDecoration(String(text || '').trim());
  return !plain || /^[\s–—_*+.·•…-]+$/u.test(plain);
}

function enhanceStudyTips(text) {
  const lines = text.split('\n');
  const output = [];
  let inStudyTips = false;
  let inNextLesson = false;
  let tipIndex = 1;

  for (const line of lines) {
    const trimmed = line.trim();

    if (isStudyTipHeading(line)) {
      inStudyTips = true;
      // Next-lesson and curriculum (Lộ trình học) items are numbered lessons:
      // their labels get the same concatenated-tail cleanup before linking.
      inNextLesson = isNextLessonStudyHeading(line) || isCurriculumHeading(line);
      output.push(line);
      continue;
    }

    if (inStudyTips && isSectionHeading(line)) {
      inStudyTips = false;
      inNextLesson = false;
      output.push(line);
      continue;
    }

    if (
      !inStudyTips ||
      !trimmed ||
      isTableLine(line) ||
      isFenceLine(line) ||
      isMaterialSourceText(trimmed) ||
      hasMarkdownLink(trimmed)
    ) {
      output.push(line);
      continue;
    }

    const bullet = line.match(/^(\s*[-*+]\s+)(.+)$/);
    if (bullet) {
      const label = sanitizeStudyTipLabel(bullet[2], inNextLesson);
      if (!label || isEmptyStudyTipPlaceholder(label)) continue;
      output.push(`${bullet[1]}${makeStudyTipLink(label, tipIndex++)}`);
      continue;
    }

    const ordered = line.match(/^(\s*\d+[.)]\s+)(.+)$/);
    if (ordered) {
      const label = sanitizeStudyTipLabel(ordered[2], inNextLesson);
      if (!label || isEmptyStudyTipPlaceholder(label)) continue;
      output.push(`${ordered[1]}${makeStudyTipLink(label, tipIndex++)}`);
      continue;
    }

    const plain = sanitizeStudyTipLabel(trimmed, inNextLesson);
    if (!plain || isEmptyStudyTipPlaceholder(plain)) continue;
    output.push(`- ${makeStudyTipLink(plain, tipIndex++)}`);
  }

  return output.join('\n');
}

/* =========================================================
 * 8C. LONG PROSE FORMATTING
 * =========================================================
 * Course-RAG answers sometimes arrive as one huge paragraph
 * even when the content is explanatory prose. Markdown renders
 * that faithfully, but the chat UI becomes a wall of text.
 *
 * We split only plain prose blocks. Markdown structures that are
 * sensitive to line breaks (code, tables, headings, lists, quotes,
 * links and source sections) are left untouched.
 * ========================================================= */

const LONG_PROSE_MIN_CHARS = 520;
const LONG_PROSE_MIN_SENTENCES = 4;
const LONG_PROSE_TARGET_CHARS = 430;

function splitSentences(text) {
  const matches = String(text || '')
    .replace(/\s+/g, ' ')
    .trim()
    .match(/[^.!?。！？]+[.!?。！？]+(?:["”')\]]+)?|[^.!?。！？]+$/gu);

  return (matches || [])
    .map((sentence) => sentence.trim())
    .filter(Boolean);
}

function isPlainProseBlock(block) {
  const lines = String(block || '').split('\n');
  const trimmed = block.trim();
  if (trimmed.length < LONG_PROSE_MIN_CHARS) return false;
  if (hasMarkdownLink(trimmed)) return false;

  return lines.every((line) => {
    const value = line.trim();
    return value
      && !isHeadingLine(value)
      && !isListLine(value)
      && !isTableLine(value)
      && !isFenceLine(value)
      && !value.startsWith('>')
      && !isSourceHeading(value);
  });
}

function splitLongProseParagraphs(text) {
  return String(text || '')
    .split(/\n{2,}/)
    .map((block) => {
      if (!isPlainProseBlock(block)) return block;

      const sentences = splitSentences(block);
      if (sentences.length < LONG_PROSE_MIN_SENTENCES) return block;

      const paragraphs = [];
      let current = '';

      sentences.forEach((sentence) => {
        const next = current ? `${current} ${sentence}` : sentence;
        if (current && next.length > LONG_PROSE_TARGET_CHARS) {
          paragraphs.push(current);
          current = sentence;
        } else {
          current = next;
        }
      });

      if (current) paragraphs.push(current);
      return paragraphs.length > 1 ? paragraphs.join('\n\n') : block;
    })
    .join('\n\n');
}

function normalizeSourceSection(text) {
  const lines = text.split('\n');
  const output = [];
  let inSources = false;
  let emittedSourceHeading = false;
  let pendingSources = [];
  const seenSources = new Set();

  const addSource = (value) => {
    const source = stripSourceListPrefix(value);
    if (!isMaterialSourceText(source)) return false;
    const sourceItems = extractSourceFileLabels(source);
    const normalizedSources = sourceItems.length ? sourceItems : [source];
    normalizedSources.forEach((item) => {
      const key = item.toLowerCase();
      if (!seenSources.has(key)) {
        seenSources.add(key);
        pendingSources.push(item);
      }
    });
    return true;
  };

  const flushSources = () => {
    if (!pendingSources.length) return;
    if (!emittedSourceHeading) {
      output.push('### Nguồn tài liệu đã dùng');
      emittedSourceHeading = true;
    }
    pendingSources.forEach((source) => output.push(`- ${source}`));
    pendingSources = [];
  };

  for (const line of lines) {
    const trimmed = line.trim();

    if (isSourceHeading(line)) {
      inSources = true;
      if (!emittedSourceHeading) {
        output.push(line);
        emittedSourceHeading = true;
      }
      continue;
    }

    if (inSources && isSectionHeading(line)) {
      flushSources();
      inSources = false;
      output.push(line);
      continue;
    }

    if (isMaterialSourceText(stripSourceListPrefix(trimmed))) {
      addSource(trimmed);
      continue;
    }

    output.push(line);
  }

  flushSources();

  return output.join('\n');
}

/* =========================================================
 * 9. BLOCKQUOTE CLEANUP
 * ========================================================= */

function normalizeBlockquotes(text) {
  return text.replace(/^>\s*/gm, '> ');
}

/* =========================================================
 * 10. LINK SANITIZATION
 * ========================================================= */

function sanitizeLinks(text) {
  return text.replace(/\[(.*?)\]\((.*?)\)/g, (match, label, url) => {
    const safe = sanitizeLinkUrl(url);
    if (!safe) return label;
    return `[${label}](${safe})`;
  });
}

/* =========================================================
 * 11. PIPELINE
 * ========================================================= */

/**
 * Normalize messy AI-generated markdown into clean GFM that
 * renders correctly with react-markdown + remark-gfm +
 * remark-math + rehype-katex.
 *
 * Safe to call on every render — idempotent by design.
 *
 * @param {string} input  Raw AI markdown
 * @param {{ headingStart?: number }} [options]
 * @returns {string}      Cleaned GFM markdown
 */
export function normalizeAiMarkdown(input = '', options = {}) {
  let text = normalizeUnicodeText(input);
  if (!text.trim()) return '';

  /* 1 */ text = normalizeNewlines(text);
  /* 2 */ text = trimTrailingWhitespace(text);
  /* 3 */ text = collapseBlankLines(text);
  text = stripPromptLeak(text);
  text = stripNumberedCurriculumFromNormalAnswer(text);
  // Protect original code/math before any structural repair can touch it.
  const originalBlocks = protectBlocks(text);
  text = originalBlocks.text;

  /* 5 */ text = normalizeMath(text);

  // Protect math blocks created from \[...\] before list/table normalization.
  const normalizedMathBlocks = protectBlocks(text);
  text = normalizedMathBlocks.text;

  /* 6 */  text = normalizeVietnameseSectionLabels(text);
  /* 7 */  text = hardFixInlineTables(text);
  /* 8 */  text = normalizeLists(text);
  /* 9 */  text = repairTables(text);
  /* 10 */ text = inferHeadings(text);
  /* 11 */ text = normalizeSourceSection(text);
  /* 12 */ text = enhanceStudyTips(text);
  /* 13 */ text = splitLongProseParagraphs(text);
  /* 14 */ text = normalizeBlockquotes(text);
  /* 15 */ text = sanitizeLinks(text);

  /* 16 Restore protected blocks in reverse nesting order. */
  text = restoreBlocks(text, normalizedMathBlocks.vault);
  text = restoreBlocks(text, originalBlocks.vault);

  /* 17 */ text = collapseBlankLines(text);
  text = dropEmptyHeadingsAndCloseNumbers(text, options.headingStart);

  return text;
}

const NUMBERED_HEADING = /^(#{2,3})[ \t]+(\d+)\.\s+(.+?)\s*$/;
const ANY_SECTION_HEADING = /^(#{2,3})[ \t]+(?:\d+\.\s+)?(.+?)\s*$/;
const STRUCTURAL_HEADING_KEYS = new Set([
  'kiem tra hieu',
  'understanding check',
  'quiz tu luyen',
  'hoc chuyen sau',
  'hoc tiep phan nay',
  'bai tiep theo',
  'nguon tai lieu da dung',
  'lo trinh hoc',
  'bat dau the nao',
]);

function sectionKey(title) {
  return toVietnameseSectionKey(String(title || '').replace(/^\d+\.\s+/, ''));
}

/**
 * Drops a numbered section title that has no paragraph, list, or table under it,
 * then closes the gap so the next title is 2 instead of 3.
 */
function dropEmptyHeadingsAndCloseNumbers(text, headingStart = 1) {
  const lines = String(text || '').split('\n');
  const insideFence = [];
  let inFence = false;
  for (let index = 0; index < lines.length; index += 1) {
    insideFence[index] = inFence;
    if (isFenceLine(lines[index])) inFence = !inFence;
  }

  const kept = [];
  for (let index = 0; index < lines.length; index += 1) {
    const heading = lines[index].match(NUMBERED_HEADING);
    if (
      heading
      && !insideFence[index]
      && !STRUCTURAL_HEADING_KEYS.has(sectionKey(heading[3]))
      && !headingHasBody(lines, insideFence, index)
    ) {
      continue;
    }
    kept.push(lines[index]);
  }

  let number = Math.max(1, Number(headingStart) || 1) - 1;
  inFence = false;
  return kept.map((line) => {
    if (isFenceLine(line)) {
      inFence = !inFence;
      return line;
    }
    if (inFence) return line;
    const heading = line.match(NUMBERED_HEADING);
    if (!heading || STRUCTURAL_HEADING_KEYS.has(sectionKey(heading[3]))) return line;
    number += 1;
    return `${heading[1]} ${number}. ${heading[3]}`;
  }).join('\n');
}

function headingHasBody(lines, insideFence, headingIndex) {
  for (let index = headingIndex + 1; index < lines.length; index += 1) {
    if (isFenceLine(lines[index])) return true;
    if (insideFence[index] || !lines[index].trim()) continue;
    return !ANY_SECTION_HEADING.test(lines[index]);
  }
  return false;
}

export function stripSourceSection(input = '') {
  const lines = String(input || '').split('\n');
  const output = [];
  let inSources = false;

  for (const line of lines) {
    if (isSourceHeading(line)) {
      inSources = true;
      continue;
    }

    if (inSources && isSectionHeading(line)) {
      inSources = false;
      output.push(line);
      continue;
    }

    if (!inSources) {
      output.push(line);
    }
  }

  return output.join('\n').trim();
}

/* =========================================================
 * 12. REACT HELPERS
 * ========================================================= */

/**
 * Recursively extract plain text from a React node tree.
 * Used by renderers (CodeBlock, CopyButton, etc.) to get
 * the raw text value of `children`.
 */
export function getNodeText(node) {
  if (node == null || typeof node === 'boolean') return '';
  if (typeof node === 'string' || typeof node === 'number') return String(node);
  if (Array.isArray(node)) return node.map(getNodeText).join('');
  if (React.isValidElement(node)) return getNodeText(node.props.children);
  return '';
}
