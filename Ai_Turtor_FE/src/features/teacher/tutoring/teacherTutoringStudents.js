import { findPersonById, getNameInitials, getPersonDisplayName, getPersonEmail, getPersonId } from '../../../utils/displayNames.js';

const SUPPORT_LABELS = {
  HIGH_SUPPORT: 'Hướng dẫn kỹ',
  STANDARD: 'Cân bằng',
  CHALLENGE: 'Tăng thử thách',
};

export function supportLevelLabel(level) {
  const key = String(level || '').trim().toUpperCase();
  return SUPPORT_LABELS[key] || key || 'Cân bằng';
}

export function mergeRosterIdentity(record, roster = []) {
  if (!record || typeof record !== 'object') return record;
  const person = findPersonById(roster, record.studentId);
  if (!person) return record;
  return {
    ...record,
    studentName: record.studentName || person.studentName || person.fullName || person.name,
    studentCode: record.studentCode || person.studentCode,
    studentEmail: record.studentEmail || person.studentEmail || person.email,
    fullName: record.fullName || person.fullName || person.studentName || person.name,
  };
}

export function studentInitials(record) {
  const initials = getNameInitials(getPersonDisplayName(record, ''));
  if (initials) return initials;
  const code = String(record?.studentCode || '').trim();
  return code ? code.slice(0, 2).toUpperCase() : 'SV';
}

export function formatTeacherStudentLabel(record, fallback = 'Sinh viên') {
  const name = getPersonDisplayName(record, '');
  const code = String(record?.studentCode || '').trim();
  if (name && code) return `${name} · ${code}`;
  if (name) return name;
  if (code) return code;
  const email = getPersonEmail(record);
  if (email) return email;
  return fallback;
}

export function studentSearchText(record) {
  return [
    getPersonDisplayName(record, ''),
    record?.studentCode,
    getPersonEmail(record),
    record?.topic,
    record?.summaryText,
    ...(Array.isArray(record?.learnedTopics) ? record.learnedTopics : []),
    ...(Array.isArray(record?.weakTopics) ? record.weakTopics : []),
    ...(Array.isArray(record?.studiedTopics) ? record.studiedTopics : []),
    ...(Array.isArray(record?.recentQuestions) ? record.recentQuestions : []),
  ].filter(Boolean).join(' ').toLowerCase();
}

function asTextList(value) {
  return (Array.isArray(value) ? value : [])
    .map((item) => String(item || '').trim())
    .filter(Boolean);
}

function uniqueTexts(values) {
  const seen = new Set();
  const result = [];
  values.forEach((value) => {
    const key = value.toLowerCase();
    if (seen.has(key)) return;
    seen.add(key);
    result.push(value);
  });
  return result;
}

const META_TOPIC_RE = /tóm tắt các câu hỏi|câu hỏi gần đây|improve plan|learning improvement|^code mentor:/i;

function isMemoryMetaPhrase(text) {
  return META_TOPIC_RE.test(String(text || '').trim());
}

// "Hôm nay tôi muốn học bài cấu trúc điều kiện" is how a lesson was requested, not the topic.
const STUDY_REQUEST_PREFIX_RE = /^(?:hôm nay\s+)?(?:tôi|mình|em)\s+(?:muốn|cần)\s+(?:học|tìm hiểu|ôn)(?:\s+(?:bài|về|lại))*\s*[:-]?\s*/i;
const LESSON_PREFIX_RE = /^(?:đào sâu(?:\s+bài\s+\d+)?|bài\s+\d+)\s*[:.-]\s*/i;

/** The topic a study request names, e.g. "Hôm nay tôi muốn học về Files" -> "Files". */
export function toStudyTopic(text) {
  const original = String(text || '').replace(/\s+/g, ' ').trim();
  const topic = original.replace(LESSON_PREFIX_RE, '').replace(STUDY_REQUEST_PREFIX_RE, '').trim();
  if (!topic || topic === original) return topic;
  // Only re-capitalize what was mid-sentence; names like "jsp" stay as written.
  return topic.charAt(0).toLocaleUpperCase('vi') + topic.slice(1);
}

// Openings of messages the app sends for the student (quiz reviews, practice checks).
// Mirrors LearningMemoryText on the backend, which now keeps these out of new memory.
const SYSTEM_PROMPT_RE = /^(?:ôn lại sau câu|học sinh đã |mình điền bài tập có hướng dẫn|hãy chấm:|nhờ kiểm tra phần mình điền|em đã chọn:)/i;
const SYSTEM_PROMPT_MARKERS = /các lựa chọn:|em đã chọn:/i;
const MAX_QUESTION_LENGTH = 140;

/** A question the student actually typed, shortened for an overview; '' for app-generated prompts. */
export function toStudentQuestion(text) {
  const raw = String(text || '').trim();
  if (!raw || SYSTEM_PROMPT_MARKERS.test(raw)) return '';
  let question = raw.split(/\r?\n/)[0].replace(LESSON_PREFIX_RE, '').trim();
  if (!question || SYSTEM_PROMPT_RE.test(question)) return '';
  if (question.length > MAX_QUESTION_LENGTH) question = `${question.slice(0, MAX_QUESTION_LENGTH - 1).trim()}…`;
  return question;
}

// Labels the backend assigned by default, not from evidence of a weakness.
const GENERIC_WEAK_TOPIC_RE = /^code debugging$/i;

export function isShortStudyTopic(text) {
  const topic = String(text || '').trim();
  if (!topic || topic.length > 56 || isMemoryMetaPhrase(topic)) return false;
  return true;
}

function isGenericSessionTopic(text) {
  const topic = String(text || '').trim();
  return !topic || /^học tự do$/i.test(topic) || isMemoryMetaPhrase(topic);
}

function recordTime(record) {
  // The last real message first: updatedAt moves whenever a summary run touches the session.
  const value = record?.lastMessageAt || record?.completedAt || record?.startedAt
    || record?.createdAt || record?.sharedWithTeacherAt || record?.updatedAt;
  if (!value) return 0;
  const date = Array.isArray(value)
    ? new Date(value[0], (value[1] || 1) - 1, value[2] || 1, value[3] || 0, value[4] || 0)
    : new Date(value);
  const time = date.getTime();
  return Number.isNaN(time) ? 0 : time;
}

function sortByRecency(items = []) {
  return [...items].sort((left, right) => recordTime(right) - recordTime(left));
}

export function sessionStatusLabel(status) {
  const key = String(status || '').trim().toUpperCase();
  if (key === 'ACTIVE') return 'Đang học';
  if (key === 'COMPLETED') return 'Đã tổng kết';
  if (key === 'ABANDONED') return 'Dừng giữa chừng';
  if (key === 'CONVERSATION') return 'Hội thoại';
  return 'Buổi học';
}

export function formatTutorWhen(value) {
  if (!value) return '';
  const date = Array.isArray(value)
    ? new Date(value[0], (value[1] || 1) - 1, value[2] || 1, value[3] || 0, value[4] || 0)
    : new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  return date.toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' });
}

export function sessionHeadline(session, fallbackTopics = []) {
  const topic = toStudyTopic(session?.topic);
  if (!isGenericSessionTopic(topic)) return topic;
  const suggested = Array.isArray(session?.suggestedTopics)
    ? toStudyTopic(session.suggestedTopics[0])
    : '';
  if (suggested && !isGenericSessionTopic(suggested)) return suggested;
  const fallback = fallbackTopics.find((item) => isShortStudyTopic(item));
  if (fallback) return fallback;
  const when = formatTutorWhen(session?.lastMessageAt || session?.startedAt || session?.createdAt);
  return when ? `Học tự do · ${when}` : 'Học tự do';
}

function classScopeKey(courseId, classId) {
  return `${String(courseId || '').trim().toUpperCase()}::${String(classId || '').trim().toUpperCase()}`;
}

function formatClassScopeLabel({ courseId, classId, className } = {}) {
  const course = String(courseId || '').trim();
  const klass = String(classId || className || '').trim();
  if (course && klass && klass.toUpperCase() !== course.toUpperCase()) return `${course} · ${klass}`;
  if (klass) return `Lớp ${klass}`;
  if (course) return course;
  return 'Lớp chưa chọn';
}

function mapAssignedClass(section = {}, fallback = {}) {
  const nestedCourseId = section.course?.courseId || section.course?.id;
  const courseId = section.courseId
    || section.courseCode
    || nestedCourseId
    || (typeof section.course === 'string' ? section.course : '')
    || fallback.courseId
    || '';
  const classId = section.classId
    || section.classCode
    || section.classSection?.classId
    || section.sectionId
    || fallback.classId
    || '';
  const mapped = {
    courseId: String(courseId).trim(),
    classId: String(classId).trim(),
    className: String(section.name || section.className || classId).trim(),
  };
  return {
    ...mapped,
    key: classScopeKey(mapped.courseId, mapped.classId),
    label: formatClassScopeLabel(mapped),
  };
}

export function uniqueClassScopes(sections = [], fallback = {}) {
  const result = [];
  const seen = new Set();
  const extras = fallback?.courseId && fallback?.classId ? [fallback] : [];
  [...sections, ...extras].forEach((section) => {
    const mapped = mapAssignedClass(section);
    if (!mapped.courseId || !mapped.classId || seen.has(mapped.key)) return;
    seen.add(mapped.key);
    result.push(mapped);
  });
  return result.sort((left, right) => left.label.localeCompare(right.label, 'vi'));
}

export function groupRowsByClass(rows = []) {
  const groups = [];
  const index = new Map();
  rows.forEach((row) => {
    const key = row.classKey || classScopeKey(row.courseId, row.classId);
    if (!index.has(key)) {
      const group = {
        key,
        courseId: row.courseId,
        classId: row.classId,
        label: row.classLabel || formatClassScopeLabel(row),
        students: [],
      };
      index.set(key, group);
      groups.push(group);
    }
    index.get(key).students.push(row);
  });
  return groups.sort((left, right) => left.label.localeCompare(right.label, 'vi'));
}

export function buildClassStudentRows({
  roster = [],
  memories = [],
  sessions = [],
  summaries = [],
  courseId = '',
  classId = '',
  classLabel = '',
} = {}) {
  const memoryByStudent = new Map();
  memories.forEach((memory) => {
    const id = getPersonId(memory);
    if (id) memoryByStudent.set(id, memory);
  });
  const sessionsByStudent = new Map();
  sessions.forEach((session) => {
    const id = String(session?.studentId || getPersonId(session) || '').trim();
    if (!id) return;
    if (!sessionsByStudent.has(id)) sessionsByStudent.set(id, []);
    sessionsByStudent.get(id).push(session);
  });
  const summariesByStudent = new Map();
  summaries.forEach((summary) => {
    const id = String(summary?.studentId || getPersonId(summary) || '').trim();
    if (!id) return;
    if (!summariesByStudent.has(id)) summariesByStudent.set(id, []);
    summariesByStudent.get(id).push(summary);
  });

  return [...roster]
    .map((student) => {
      const studentId = getPersonId(student);
      const memory = memoryByStudent.get(studentId) || {};
      const studentSessions = sortByRecency(sessionsByStudent.get(studentId) || []);
      const studentSummaries = sortByRecency(summariesByStudent.get(studentId) || []);
      const learnedTopics = asTextList(memory.learnedTopics).map(toStudyTopic).filter(isShortStudyTopic);
      const sessionTopics = studentSessions
        .map((session) => toStudyTopic(session?.topic))
        .filter(isShortStudyTopic);
      const studiedTopics = uniqueTexts([...learnedTopics, ...sessionTopics]);
      const recentQuestions = uniqueTexts(asTextList(memory.recentQuestions).map(toStudentQuestion).filter(Boolean));
      const weakTopics = uniqueTexts(asTextList(memory.weakTopics || memory.weakAreas))
        .filter((item) => !isMemoryMetaPhrase(item) && !GENERIC_WEAK_TOPIC_RE.test(item.trim()));
      const latestSession = studentSessions[0] || null;
      const hasActivity = studiedTopics.length > 0
        || recentQuestions.length > 0
        || studentSessions.length > 0
        || studentSummaries.length > 0;
      const scopedCourseId = student.courseId || courseId;
      const scopedClassId = student.classId || classId;
      const scopedLabel = classLabel || formatClassScopeLabel({
        courseId: scopedCourseId,
        classId: scopedClassId,
      });
      return mergeRosterIdentity({
        ...student,
        studentId: student.studentId || studentId,
        courseId: scopedCourseId,
        classId: scopedClassId,
        classKey: classScopeKey(scopedCourseId, scopedClassId),
        classLabel: scopedLabel,
        memory,
        sessions: studentSessions,
        summaries: studentSummaries,
        learnedTopics,
        studiedTopics,
        recentQuestions,
        weakTopics,
        latestSession,
        hasActivity,
        activityLabel: hasActivity
          ? (latestSession
            ? `${sessionStatusLabel(latestSession.status)}: ${sessionHeadline(latestSession, studiedTopics)}`
            : `${studiedTopics.length || recentQuestions.length} nội dung đã học`)
          : 'Chưa học với AI Tutor',
      }, roster);
    })
    .sort((left, right) => (
      formatTeacherStudentLabel(left).localeCompare(formatTeacherStudentLabel(right), 'vi')
    ));
}

function isStudentTranscriptRole(role) {
  return String(role || '').trim().toUpperCase() === 'STUDENT';
}

export function transcriptMessageText(message) {
  return String(message?.content || message?.answer || message?.question || '').trim();
}

export function groupTranscriptTurns(messages = []) {
  const turns = [];
  (Array.isArray(messages) ? messages : []).forEach((message, index) => {
    const item = { ...message, id: message?.id || `msg-${index}` };
    if (isStudentTranscriptRole(item.role)) {
      turns.push({ id: item.id, student: item, tutor: null });
      return;
    }
    const last = turns[turns.length - 1];
    if (last && !last.tutor) {
      last.tutor = item;
      last.id = `${last.id}-${item.id}`;
      return;
    }
    turns.push({ id: item.id, student: null, tutor: item });
  });
  return turns;
}

export function groupTutorSummariesByStudent(summaries = []) {
  const groups = [];
  const index = new Map();
  summaries.forEach((summary) => {
    const key = String(summary?.studentId || getPersonId(summary) || summary?.id || '').trim();
    if (!key) return;
    if (!index.has(key)) {
      const group = { studentId: key, student: summary, sessions: [] };
      index.set(key, group);
      groups.push(group);
    }
    index.get(key).sessions.push(summary);
  });
  return groups;
}
