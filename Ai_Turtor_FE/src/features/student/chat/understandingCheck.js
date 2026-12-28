// Heading may be "## Quiz tự luyện" or a bare line when markdown gets stripped on deploy.
const CHECK_HEADING = /^(?:#{1,6}\s*)?(?:kiểm tra hiểu|understanding check|quiz tự luyện|câu(?:\s+hỏi)?\s+trắc nghiệm mới(?:\s*\((?:(?:được|đã)\s+)?paraphrase\))?|câu hỏi ôn tập)\s*$/im;
const OPTION_MARK = /(?:^|\s)(?:\(([A-Da-d])\)|([A-Da-d])\.)\s+/g;
// Models often emit "Đáp án đúng:* C" when bold markers are half-stripped.
const CANONICAL_ANSWER = /(?:^|\s)(?<!chọn\s)(?<!choose\s)(?<!pick\s)(?:đáp án|dap an|(?:the\s+)?(?:correct\s+)?answer)(?:\s+đúng)?\s*(?:là|is|:|：|-)?\s*\**\s*([A-Da-d])\b[^\n]*/i;
const REVEALED_ANSWER = /(?:^|\s)\s*[-*+]?\s*chọn đáp án đúng\s*[:：-]\s*\**\s*(?:\n\s*[-*+]?\s*)?([A-Da-d])\s*[.)]?\s*[^\n]*/i;
const ANSWER_PROMPT_MARKER = /(?:^|\s)\s*[-*+]?\s*chọn đáp án đúng\s*[:：-]\s*(?:[-*+]\s*)?/i;
const LEAKED_ANSWER = /nếu bạn chọn(?:\s+đáp án)?\s+([A-Da-d])\b/i;
const CHOOSE_ANSWER = /(?:chọn|choose|pick)\s+(?:đáp án\s+)?([A-Da-d])\b/i;
const LONE_KEY = /(?:^|\n)[\t ]*([A-Da-d])[\t ]*[.)]?[\t ]*(?:\n|$)/;
const EXPLAIN_MARKER = /(?:^|\s)(?:giải thích|giai thich|explanation|lý do|ly do)\s*[:：]\s*\**\s*/ig;
const QUESTION_PREFIX = /^(?:(?:\*{0,2}Q\d+\.?\*{0,2})|(?:câu hỏi(?:\s+trắc nghiệm)?|cau hoi(?:\s+trac nghiem)?|question))\s*[:：.*]?\s*/im;
// Q-prefix: **Q1.** / Q1. / Q1.* — the canonical Worker-2 format.
const QUIZ_ITEM_SPLIT_Q = /(?=^\s*\*{0,2}Q\d+\.?\*{0,2}(?:\s+|\s*$))/im;
// "Câu 1:" / "Câu 1." — Vietnamese drift used by some model variants.
const QUIZ_ITEM_SPLIT_CAU = /(?=^\s*(?:câu(?:\s+hỏi)?\s+)?\d+\s*[:.：])/im;
// Plain numbered list "1." / "2." — only split here when the block already
// has at least two such markers to avoid splitting a single numbered answer.
const QUIZ_ITEM_SPLIT_NUM = /(?=^\s*\d+\.\s)/im;

function stripMarkdownWrappers(value) {
  return String(value || '')
    .replace(/(`+)([^\n]*?)\1/g, '$2')
    .replace(/(\*\*|__)(?=\S)(.*?\S?)\1/g, '$2')
    .replace(/(?<!\*)\*(?=\S)([^*\n]*?\S)\*(?!\*)/g, '$1')
    .replace(/(?<!_)_(?=\S)([^_\n]*?\S)_(?!_)/g, '$1');
}

function stripDecorations(value) {
  return stripMarkdownWrappers(value)
    .replace(/^\s*[-*+]\s+/gm, '')
    .replace(/\s+-{2,}\s*$/g, '')
    .replace(/^\s*-{3,}\s*$/gm, '')
    .replace(/\s+/g, ' ')
    .trim();
}

function parseLineOptions(value) {
  const lines = String(value || '').split(/\r?\n/);
  const options = [];
  const questionLines = [];
  let currentOption = null;

  lines.forEach((line) => {
    const optionMatch = line.match(/^\s*(?:[-*+]\s+)?(?:\(([A-Da-d])\)|([A-Da-d])[.)])\s+(.+?)\s*$/);
    if (optionMatch) {
      currentOption = {
        key: (optionMatch[1] || optionMatch[2]).toUpperCase(),
        text: optionMatch[3],
      };
      options.push(currentOption);
      return;
    }

    if (currentOption) {
      if (line.trim()) currentOption.text += `\n${line.trim()}`;
      return;
    }
    questionLines.push(line);
  });

  if (options.length < 2) return null;
  return { questionText: questionLines.join('\n'), options };
}

function nextSectionBreak(text) {
  const heading = text.search(/(?:^|\n)#{1,6}\s+\S/);
  return heading >= 0 ? heading : -1;
}

function javaStringHash(value) {
  let hash = 0;
  const text = String(value || '');
  for (let index = 0; index < text.length; index += 1) {
    hash = ((hash * 31) + text.charCodeAt(index)) | 0;
  }
  return hash;
}

function shuffleCorrectAnswerPosition(question, options, correctKey) {
  if (!correctKey || options.length < 2) return { options, correctKey };
  const correctOption = options.find((option) => option.key === correctKey);
  if (!correctOption) return { options, correctKey: '' };

  const seedInput = `${question}\u001f${options
    .map((option) => `${option.key}\u001e${option.text}`)
    .join('\u001f')}`;
  const targetIndex = ((javaStringHash(seedInput) % options.length) + options.length) % options.length;
  const reordered = options.filter((option) => option.key !== correctKey);
  reordered.splice(targetIndex, 0, correctOption);

  let shuffledCorrectKey = '';
  const relabeled = reordered.map((option, index) => {
    const key = String.fromCharCode(65 + index);
    if (option.key === correctKey) shuffledCorrectKey = key;
    return { key, text: option.text };
  });
  return { options: relabeled, correctKey: shuffledCorrectKey };
}

export function normalizeStructuredUnderstandingQuiz(value) {
  if (!value || typeof value !== 'object') return null;
  const question = String(value.question || '').trim();
  const seenKeys = new Set();
  const options = (Array.isArray(value.options) ? value.options : [])
    .map((option) => ({
      key: String(option?.key || '').trim().toUpperCase(),
      text: String(option?.text || '').trim(),
    }))
    .filter((option) => {
      if (!/^[A-D]$/.test(option.key) || !option.text || seenKeys.has(option.key)) return false;
      seenKeys.add(option.key);
      return true;
    });
  if (!question || options.length < 2) return null;

  const requestedKey = String(value.correctKey || '').trim().toUpperCase();
  const correctKey = options.some((option) => option.key === requestedKey) ? requestedKey : '';
  return {
    question,
    options,
    correctKey,
    explanation: String(value.explanation || '').trim(),
  };
}

function splitQuizItems(sectionBody) {
  const text = String(sectionBody || '')
    .replace(/^\s*câu hỏi trắc nghiệm\s*[*:.：-]?\s*/i, '')
    .trim();
  if (!text) return [];

  // 1. Canonical Worker-2 format: **Q1.** / Q1. / Q1.* on its own line.
  if (/\*{0,2}Q\d+\.?\*{0,2}/i.test(text)) {
    return text
      .split(QUIZ_ITEM_SPLIT_Q)
      .map((chunk) => chunk.trim())
      .filter(Boolean);
  }

  // 2. Vietnamese drift: "Câu 1:" / "Câu hỏi 1:" / "Câu 1."
  if (/(?:^|\n)\s*(?:câu(?:\s+hỏi)?\s+)?\d+\s*[:.：]/i.test(text)) {
    const chunks = text
      .split(QUIZ_ITEM_SPLIT_CAU)
      .map((chunk) => chunk.trim())
      .filter(Boolean);
    if (chunks.length > 1) return chunks;
  }

  // 3. Plain numbered list: "1." / "2." — only when 2+ markers exist so a
  //    single-question body with a numbered option list is not fragmented.
  const numMarkers = text.match(/(?:^|\n)\s*\d+\.\s/g);
  if (numMarkers && numMarkers.length >= 2) {
    const chunks = text
      .split(QUIZ_ITEM_SPLIT_NUM)
      .map((chunk) => chunk.trim())
      .filter(Boolean);
    if (chunks.length > 1) return chunks;
  }

  return [text];
}

// Prompt placeholders a model copied literally, e.g. "<question>".
const PLACEHOLDER_TAG = /<\/?[ \t]*(?:question|câu hỏi|choice|option|answer|đáp án)[ \t]*\/?>/gi;

/**
 * Index where the trailing run of labels reads A, B, C, D in order, or -1.
 * Labels before it belong to the question ("...tài nguyên B. P2 ..."). Mirrors
 * UnderstandingCheckExtractor.sequentialTail on the server.
 */
function sequentialTailStart(keys) {
  for (let start = keys.length - 2; start >= 0; start -= 1) {
    if (keys[start] !== 'A') continue;
    if (keys.slice(start).every((key, offset) => key === String.fromCharCode(65 + offset))) return start;
  }
  return -1;
}

export function parseUnderstandingQuiz(sectionBody) {
  const raw = stripMarkdownWrappers(sectionBody).replace(PLACEHOLDER_TAG, '').trim();
  if (!raw) return null;

  const canonicalMatch = raw.match(CANONICAL_ANSWER);
  const revealedAnswerMatch = raw.match(REVEALED_ANSWER);
  const leakedMatch = raw.match(LEAKED_ANSWER);
  const chooseMatch = raw.match(CHOOSE_ANSWER);
  const loneMatch = raw.match(LONE_KEY);
  const answerMatch = canonicalMatch || revealedAnswerMatch || leakedMatch || chooseMatch || loneMatch;
  const answerPromptMatch = raw.match(ANSWER_PROMPT_MARKER);
  let answerPromptIndex;
  if (Number.isInteger(answerPromptMatch?.index)) {
    const optionMarkersBeforePrompt = [...raw.slice(0, answerPromptMatch.index).matchAll(OPTION_MARK)];
    if (optionMarkersBeforePrompt.length >= 2) answerPromptIndex = answerPromptMatch.index;
  }
  const explainMarkers = [...raw.matchAll(EXPLAIN_MARKER)];
  const firstExplain = explainMarkers[0];
  const explanationEndCandidates = [
    ...explainMarkers.slice(1).map((item) => item.index),
    canonicalMatch?.index,
    revealedAnswerMatch?.index,
    raw.length,
  ].filter((index) => Number.isInteger(index) && index > (firstExplain?.index ?? -1));
  const explanationEnd = explanationEndCandidates.length
    ? Math.min(...explanationEndCandidates)
    : raw.length;
  const parsedExplanation = firstExplain
    ? raw.slice(firstExplain.index + firstExplain[0].length, explanationEnd)
    : '';
  const metadataIndexes = [
    canonicalMatch?.index,
    revealedAnswerMatch?.index,
    answerPromptIndex,
    ...explainMarkers.map((item) => item.index),
  ].filter(Number.isInteger);
  let working = raw;
  if (metadataIndexes.length) {
    working = working
      .slice(0, Math.min(...metadataIndexes))
      .replace(/(?:^|\n)\s*[-+]\s*$/, '');
  }
  else if (!leakedMatch && !chooseMatch && loneMatch) {
    working = `${working.slice(0, loneMatch.index)}\n${working.slice(loneMatch.index + loneMatch[0].length)}`;
  }
  working = working.replace(QUESTION_PREFIX, '').trim();

  let lineParsed = parseLineOptions(working);
  if (lineParsed) {
    const tail = sequentialTailStart(lineParsed.options.map((option) => option.key));
    if (tail < 0) {
      lineParsed = null;
    } else if (tail > 0) {
      lineParsed = {
        questionText: [
          lineParsed.questionText,
          ...lineParsed.options.slice(0, tail).map((option) => `${option.key}. ${option.text}`),
        ].join('\n'),
        options: lineParsed.options.slice(tail),
      };
    }
  }
  let marks = [];
  if (!lineParsed) {
    OPTION_MARK.lastIndex = 0;
    let match = OPTION_MARK.exec(working);
    while (match) {
      marks.push({
        key: (match[1] || match[2]).toUpperCase(),
        start: match.index,
        textStart: match.index + match[0].length,
      });
      match = OPTION_MARK.exec(working);
    }
    const tail = sequentialTailStart(marks.map((mark) => mark.key));
    if (tail < 0) return null;
    marks = marks.slice(tail);
  }

  const question = stripDecorations(
    lineParsed ? lineParsed.questionText : working.slice(0, marks[0].start),
  ).replace(/[?\s]+$/, '');
  if (!question) return null;

  const rawOptions = lineParsed?.options || marks.map((item, index) => {
    const end = index + 1 < marks.length ? marks[index + 1].start : working.length;
    return { key: item.key, text: working.slice(item.textStart, end) };
  });
  const options = rawOptions.map((item) => ({
    key: item.key,
    text: stripDecorations(item.text).replace(/[;|]+$/, ''),
  })).filter((item) => item.text);

  if (options.length < 2) return null;

  let correctKey = answerMatch ? answerMatch[1].toUpperCase() : '';
  let explanation = stripDecorations(
    parsedExplanation
      .replace(CANONICAL_ANSWER, ' ')
      .replace(REVEALED_ANSWER, ' ')
      .replace(EXPLAIN_MARKER, ' '),
  );
  const last = options[options.length - 1];
  const leaked = last?.text?.match(
    /^(.{12,}?[.!?])\s+(Nếu bạn chọn(?:\s+đáp án)?\s+[A-D]\b[\s\S]+)$/i,
  );
  if (leaked) {
    last.text = stripDecorations(leaked[1]);
    const leakedKey = leaked[2].match(LEAKED_ANSWER);
    if (!correctKey && leakedKey) correctKey = leakedKey[1].toUpperCase();
    if (!explanation) explanation = stripDecorations(leaked[2]);
  }

  const shuffled = shuffleCorrectAnswerPosition(question, options, correctKey);
  return {
    question: `${question}?`,
    options: shuffled.options,
    correctKey: shuffled.correctKey,
    explanation,
  };
}

/** Repair JSON that stored literal "\\n" instead of real newlines. */
function normalizeQuizNewlines(markdown) {
  const raw = String(markdown || '');
  if (!raw.includes('\\n')) return raw;
  // Only rewrite when real newlines are missing around quiz markers.
  if (/\n\s*#{1,6}\s*(?:kiểm tra hiểu|quiz tự luyện)/i.test(raw)
      || /\n\s*Q\d+\./i.test(raw)) {
    return raw;
  }
  return raw
    .replace(/\\r\\n/g, '\n')
    .replace(/\\n/g, '\n')
    .replace(/\\t/g, '\t');
}

export function answerWaitsForQuiz(markdown, understandingCheck) {
  if (understandingCheck?.question && Array.isArray(understandingCheck.options) && understandingCheck.options.length >= 2) {
    return true;
  }
  return Boolean(extractUnderstandingCheck(markdown)?.quiz);
}

// Lines that would reveal an answer key while a quiz is still being written.
const DRAFT_ANSWER_KEY = /^[\t ]*[-*+]?[\t ]*\**[\t ]*(?:đáp án|dap an|correct answer|answer key)\b/im;

/** A draft answer up to (not including) its understanding check or any answer key. */
export function cutAtUnderstandingCheck(markdown) {
  const text = normalizeQuizNewlines(markdown);
  let end = text.length;
  const heading = CHECK_HEADING.exec(text);
  if (heading) end = Math.min(end, heading.index);
  const key = DRAFT_ANSWER_KEY.exec(text);
  if (key) end = Math.min(end, key.index);
  return text.slice(0, end).trimEnd();
}

export function extractUnderstandingCheck(markdown) {
  const text = normalizeQuizNewlines(markdown);
  const heading = CHECK_HEADING.exec(text);
  if (!heading) {
    return { before: text, after: '', quiz: null, quizzes: [] };
  }

  const afterHeading = heading.index + heading[0].length;
  const rest = text.slice(afterHeading).replace(/^\s*\n/, '');
  const breakAt = nextSectionBreak(rest);
  const sectionBody = (breakAt < 0 ? rest : rest.slice(0, breakAt)).trim();
  const quizzes = splitQuizItems(sectionBody)
    .map((item) => parseUnderstandingQuiz(item))
    .filter(Boolean);
  const quiz = quizzes[0] || parseUnderstandingQuiz(sectionBody);
  if (!quiz) {
    return { before: text, after: '', quiz: null, quizzes: [] };
  }

  const after = breakAt < 0 ? '' : rest.slice(breakAt).replace(/^\s*-{3,}\s*/, '').trim();
  return {
    before: text.slice(0, heading.index).trimEnd(),
    after,
    quiz,
    quizzes: quizzes.length ? quizzes : [quiz],
  };
}

export function buildUnderstandingCheckPrompt(quiz, selected) {
  const question = String(quiz?.question || '').trim();
  const choice = String(selected?.key || '').trim();
  const choiceText = String(selected?.text || '').trim();
  if (!question || !choice) return '';
  const options = (Array.isArray(quiz.options) ? quiz.options : [])
    .map((item) => `${item.key}. ${item.text}`)
    .join('\n');
  return [
    'Đây là câu kiểm tra hiểu trong bài đang học, không phải chủ đề mới.',
    `Câu hỏi: ${question}`,
    'Lựa chọn:',
    options,
    `Học sinh chọn: ${choice}. ${choiceText}`,
    'Hãy chấm: nói rõ Đúng hay Chưa đúng, nêu đáp án đúng, và giải thích ngắn theo tài liệu. Không mở lộ trình bài mới.',
  ].filter(Boolean).join('\n');
}

function buildIncorrectAnswerRemediationPrompt(quiz, selected) {
  const question = String(quiz?.question || '').trim();
  const selectedKey = String(selected?.key || '').trim().toUpperCase();
  const selectedText = String(selected?.text || '').trim();
  const correctKey = String(quiz?.correctKey || '').trim().toUpperCase();
  const correctOption = (Array.isArray(quiz?.options) ? quiz.options : [])
    .find((option) => option.key === correctKey);
  if (!question || !selectedKey || !correctKey || selectedKey === correctKey) return '';

  return [
    'Ôn lại sau câu trả lời chưa đúng.',
    `Câu vừa làm: ${question}`,
    `Em đã chọn: ${selectedKey}. ${selectedText}`,
    `Đáp án đúng: ${correctKey}. ${String(correctOption?.text || '').trim()}`,
    quiz?.explanation ? `Lý do trong bài: ${String(quiz.explanation).trim()}` : '',
    'Hãy chẩn đoán rõ vì sao lựa chọn của em sai và em đang hiểu nhầm gì, rồi giảng lại cùng kiến thức một lần bằng Giải thích khái niệm và Minh họa trực quan.',
    'Không lặp lại cùng một ý ở phần giảng và phần quiz. Không chuyển sang chủ đề mới.',
    'Phần câu trắc nghiệm kiểm tra lại sẽ do worker quiz tạo riêng: một câu dễ hơn, paraphrase hoàn toàn, để em tự chọn trước khi hiện đáp án.',
  ].filter(Boolean).join('\n');
}

function buildIncorrectAnswersRemediationPrompt(attempts) {
  const incorrectAttempts = (Array.isArray(attempts) ? attempts : [])
    .filter((attempt) => attempt?.quiz?.question && attempt?.selected?.key)
    .sort((left, right) => Number(left.quizIndex || 0) - Number(right.quizIndex || 0));
  if (!incorrectAttempts.length) return '';

  const questionSections = incorrectAttempts.map((attempt) => {
    const { quiz, selected, quizIndex } = attempt;
    const correctKey = String(quiz.correctKey || '').trim().toUpperCase();
    const correctOption = (Array.isArray(quiz.options) ? quiz.options : [])
      .find((option) => option.key === correctKey);
    const options = (Array.isArray(quiz.options) ? quiz.options : [])
      .map((option) => `${option.key}. ${option.text}`)
      .join('\n');

    return [
      `Câu ${Number(quizIndex || 0) + 1}: ${String(quiz.question).trim()}`,
      options ? `Các lựa chọn:\n${options}` : '',
      `Em đã chọn: ${selected.key}. ${String(selected.text || '').trim()}`,
      correctKey
        ? `Đáp án đúng: ${correctKey}. ${String(correctOption?.text || '').trim()}`
        : 'Đáp án đúng chưa được xác định; hãy xác định từ tài liệu trước khi giảng.',
      quiz.explanation ? `Lý do trong bài: ${String(quiz.explanation).trim()}` : '',
    ].filter(Boolean).join('\n');
  });

  return [
    'Ôn lại sau câu trả lời chưa đúng.',
    `Học sinh đã hoàn thành quiz và có ${incorrectAttempts.length} câu trả lời chưa đúng:`,
    ...questionSections,
    'Với từng câu, hãy chẩn đoán vì sao lựa chọn sai và học sinh đang hiểu nhầm gì, rồi giảng lại kiến thức bằng Giải thích khái niệm và Minh họa trực quan.',
    'Không chuyển sang chủ đề mới và không lặp lại cùng một ý giữa các phần giảng.',
    'Phần câu trắc nghiệm kiểm tra lại sẽ do worker quiz tạo riêng: một câu dễ hơn, paraphrase hoàn toàn, để học sinh tự chọn trước khi hiện đáp án.',
  ].join('\n');
}

/**
 * The served answer never carries quiz keys. An answered item gets its key and
 * explanation from the graded attempt, so a reload still shows right and wrong.
 */
export function withAttemptAnswer(quiz, attempt) {
  const correctKey = String(attempt?.check?.correctKey || '').trim().toUpperCase();
  if (!quiz || quiz.correctKey || !correctKey) return quiz;
  if (!(quiz.options || []).some((option) => option.key === correctKey)) return quiz;
  return { ...quiz, correctKey, explanation: quiz.explanation || attempt.check.explanation || '' };
}

const sameText = (left, right) => String(left || '').replace(/\s+/g, ' ').replace(/[\s.;|]+$/, '').trim().toLowerCase()
  === String(right || '').replace(/\s+/g, ' ').replace(/[\s.;|]+$/, '').trim().toLowerCase();

/**
 * The server grades by the clicked option's text and answers with its own keys.
 * Map the correct answer back onto the options this client shows, by text.
 */
export function inClientKeys(result, quiz, clickedKey) {
  if (!result || typeof result !== 'object') return result;
  const options = Array.isArray(quiz?.options) ? quiz.options : [];
  const correctText = String(result.correctOptionText || '').trim();
  const shown = correctText ? options.find((option) => sameText(option.text, correctText)) : null;
  return {
    ...result,
    selectedKey: clickedKey,
    correctKey: shown?.key || String(result.correctKey || '').trim().toUpperCase(),
  };
}

export const FINISHED_WORK_REVIEW_LABEL = 'Ôn tập lại';

export function isFinishedWorkReviewQuestion(text) {
  // Older replies were stored behind a mode label such as "Code Mentor: "; still hide them.
  return /^(?:Code Mentor[^:]{0,30}:\s*)?Học sinh đã nộp (?:cả bài tập có hướng dẫn và quiz|bài tập có hướng dẫn)\./i.test(String(text || '').trim());
}

/** Show the course roadmap only after the server has confirmed the whole review. */
export function isCompletedWorkReview(message) {
  if (!isFinishedWorkReviewQuestion(message?.question)
    || message?.pending || message?.canceled || message?.aiServiceError
    || message?.escalated || message?.questionEscalationId) return false;
  const question = String(message.question || '');
  if (/Quiz bắt buộc chưa tạo được đủ số câu/i.test(question)) return false;
  const answer = String(message.answer || '');
  return /Bạn đã làm đúng toàn bộ bài tập có hướng dẫn(?: và các câu trắc nghiệm)?\. Phần này bạn đã nắm vững\./u.test(answer);
}

function finishedQuizMistakes(incorrectAnswers) {
  return (Array.isArray(incorrectAnswers) ? incorrectAnswers : [])
    .filter((attempt) => attempt?.quiz?.question && attempt?.selected?.key)
    .sort((left, right) => Number(left.quizIndex || 0) - Number(right.quizIndex || 0))
    .map((attempt) => {
      const { quiz, selected, quizIndex } = attempt;
      const correctKey = String(quiz.correctKey || '').trim().toUpperCase();
      const correctOption = (Array.isArray(quiz.options) ? quiz.options : [])
        .find((option) => option.key === correctKey);
      return [
        `- Câu ${Number(quizIndex || 0) + 1}: ${String(quiz.question).trim()}`,
        `  Đã chọn: ${selected.key}. ${String(selected.text || '').trim()}`,
        correctKey ? `  Đáp án đúng: ${correctKey}. ${String(correctOption?.text || '').trim()}` : '',
      ].filter(Boolean).join('\n');
    });
}

/**
 * Hidden turn sent only after BOTH the guided practice and the quiz are finished.
 * The review is anchored to the concept the student originally asked about: it grades,
 * says where the mistake is, and re-explains only that misunderstanding — it must not
 * re-teach the quiz topics from the course material.
 */
export function buildFinishedWorkReviewPrompt({ draftText = '', incorrectAnswers = [], originalQuestion = '', quizPresent = true, quizRequiredButMissing = false, blankCount = 0, practiceSection = '', blankValues = [] } = {}) {
  const draft = String(draftText || '').trim();
  if (!draft) return '';
  // A follow-up review keeps the concept of the review it came from.
  const source = String(originalQuestion || '').trim();
  const conceptLine = source.match(/^\s*Concept học sinh đã hỏi:\s*(.+)$/im);
  const concept = conceptLine ? conceptLine[1].trim() : source.split(/\r?\n/)[0].trim();
  const mistakes = finishedQuizMistakes(incorrectAnswers);
  return [
    quizPresent
      ? 'Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.'
      : 'Học sinh đã nộp bài tập có hướng dẫn. Hãy sửa bài.',
    concept ? `Concept học sinh đã hỏi: ${concept}` : '',
    Number(blankCount) > 0 ? `Số chỗ cần chấm: ${Math.floor(Number(blankCount))}` : '',
    practiceSection ? `Đề bài tập gốc:\n${String(practiceSection).slice(0, 2500)}` : '',
    Array.isArray(blankValues) && blankValues.length
      ? ['Giá trị từng chỗ đã điền:', ...blankValues.map((value, index) => `- Chỗ ${index + 1}: ${String(value || '').slice(0, 300)}`)].join('\n')
      : '',
    'Bài tập có hướng dẫn đã điền:',
    draft,
    quizRequiredButMissing ? 'Quiz bắt buộc chưa tạo được đủ số câu ở bài trước; chưa được xác nhận hoàn thành. Hãy tạo thêm quiz đã kiểm chứng, bám bài giảng và tài liệu trước khi chuyển bài.'
      : !quizPresent ? 'Lượt này không có quiz để chấm.' : mistakes.length
      ? ['Câu trắc nghiệm chưa đúng:', ...mistakes].join('\n')
      : 'Các câu trắc nghiệm đều đúng.',
    'Chấm từng chỗ đã điền: Đúng hoặc Chưa đúng. Chỗ sai thì viết lại đúng đoạn đó.',
    'Chỗ để trống hoặc điền chữ vô nghĩa (như "aaa", "abc", "...") là Chưa điền: chỉ gợi ý, không đưa đáp án.',
    'Với mỗi chỗ sai (bài tập và quiz), chỉ rõ sai ở đâu và hiểu nhầm gì so với concept học sinh đã hỏi.',
    'Sau đó giảng lại ngắn gọn đúng phần bị hiểu nhầm của concept đó. Không giảng lại nội dung các câu quiz, không tóm tắt lại chương trong tài liệu.',
    'Nếu tất cả đều đúng, chỉ xác nhận ngắn, không giảng lại.',
    'Nếu đoạn tài liệu không có một phương thức, vẫn chấm chỗ điền theo yêu cầu của bài và nói một câu là đoạn trích chưa nêu phương thức đó.',
    'Không từ chối cả bài. Không chép lại cả bài code. Không nhắc lại đề quiz hay các lựa chọn.',
    'Bắt đầu bằng phần chấm từng chỗ điền. Không mở chủ đề mới; bài tập và quiz vòng sau do hệ thống thêm theo định dạng.',
  ].filter(Boolean).join('\n\n');
}

export function composeFinishedQuizPrompt({ incorrectAnswers = [], draftText = '' } = {}) {
  const draft = String(draftText || '').trim();
  const incorrect = (Array.isArray(incorrectAnswers) ? incorrectAnswers : [])
    .filter((attempt) => attempt?.quiz?.question && attempt?.selected?.key);
  let quizPrompt = '';
  if (incorrect.length === 1) {
    quizPrompt = incorrect[0].quiz.correctKey
      ? buildIncorrectAnswerRemediationPrompt(incorrect[0].quiz, incorrect[0].selected)
      : buildMissingAnswerKeyRemediationPrompt(incorrect[0].quiz, incorrect[0].selected);
  } else if (incorrect.length > 1) {
    quizPrompt = buildIncorrectAnswersRemediationPrompt(incorrect);
  }
  if (!draft) return quizPrompt;
  if (!quizPrompt) {
    return [
      draft,
      'Học sinh đã làm xong cả quiz và các câu trắc nghiệm đều đúng.',
      'Hãy kiểm tra từng chỗ đã điền trong bản nháp bài tập có hướng dẫn.',
      'Nếu chỗ nào sai, giảng lại đúng phần đó và chưa đưa lời giải hoàn chỉnh.',
      'Nếu đúng, xác nhận ngắn. Không chuyển sang chủ đề mới.',
    ].join('\n');
  }
  return [
    draft,
    'Học sinh đã làm xong cả quiz. Chỉ giảng lại các câu sai và chỗ điền chưa đúng trong bản nháp ở trên.',
    'Không chuyển sang chủ đề mới.',
    quizPrompt,
  ].join('\n\n');
}

function buildMissingAnswerKeyRemediationPrompt(quiz, selected) {
  const question = String(quiz?.question || '').trim();
  const selectedKey = String(selected?.key || '').trim().toUpperCase();
  const selectedText = String(selected?.text || '').trim();
  const options = (Array.isArray(quiz?.options) ? quiz.options : [])
    .map((option) => `${option.key}. ${String(option.text || '').trim()}`)
    .filter((option) => option.length > 3)
    .join('\n');
  if (!question || !selectedKey || !options) return '';

  return [
    'Ôn lại sau câu kiểm tra chưa có đáp án.',
    `Câu vừa làm: ${question}`,
    'Các lựa chọn:',
    options,
    `Em đã chọn: ${selectedKey}. ${selectedText}`,
    'Hãy dựa vào tài liệu để chấm lựa chọn của em, chẩn đoán hiểu nhầm nếu sai, rồi giảng lại một lần bằng Giải thích khái niệm và Minh họa trực quan.',
    'Không đưa quiz vào phần giảng. Câu kiểm tra lại paraphrase sẽ được tạo riêng để em tự chọn trước khi hiện đáp án.',
  ].join('\n');
}
