const PERSON_NAME_FIELDS = [
  'fullName',
  'name',
  'studentName',
  'studentFullName',
  'teacherName',
  'mentorName',
  'userName',
  'displayName',
];

const PERSON_EMAIL_FIELDS = [
  'email',
  'studentEmail',
  'teacherEmail',
  'mentorEmail',
];

const PERSON_ID_FIELDS = [
  'studentId',
  'studentCode',
  'teacherId',
  'mentorId',
  'userId',
  'id',
  '_id',
];

const OPAQUE_ID_RE = /^(?:[a-f\d]{24}|[a-f\d]{8}-[a-f\d]{4}-[1-5][a-f\d]{3}-[89ab][a-f\d]{3}-[a-f\d]{12})$/i;
const NESTED_PERSON_FIELDS = ['student', 'user', 'account', 'profile'];

const getPersonRecords = (record) => {
  if (!record || typeof record !== 'object') return [];
  return [
    record,
    ...NESTED_PERSON_FIELDS
      .map((field) => record[field])
      .filter((value) => value && typeof value === 'object'),
  ];
};

const getFirstText = (record, fields) => {
  for (const candidate of getPersonRecords(record)) {
    for (const field of fields) {
      const value = String(candidate[field] || '').trim();
      if (value) return value;
    }
  }
  return '';
};

export const getPersonId = (record) => getFirstText(record, PERSON_ID_FIELDS);

export const getPersonEmail = (record) => getFirstText(record, PERSON_EMAIL_FIELDS);

export const getPersonDisplayName = (record, fallback = 'User') => {
  const decode = (value) => {
    if (!value) return value;
    const text = String(value);
    if (!/[+%]/.test(text)) return text;
    try {
      // '+' in query strings typically represents space.
      return decodeURIComponent(text.replace(/\+/g, ' '));
    } catch {
      return text;
    }
  };

  const nameRaw = getFirstText(record, PERSON_NAME_FIELDS);
  const name = decode(nameRaw);
  if (name && !OPAQUE_ID_RE.test(name)) return name;

  const emailRaw = getPersonEmail(record);
  const email = decode(emailRaw);
  return email || fallback;
};

export const findPersonById = (people = [], id = '') => {
  const target = String(id || '').trim().toLowerCase();
  if (!target) return null;
  return people.find((person) => (
    getPersonId(person).toLowerCase() === target
    || getPersonEmail(person).toLowerCase() === target
  )) || null;
};

const nameWords = (name) => String(name || '')
  .normalize('NFC')
  .trim()
  .split(/\s+/)
  .filter((word) => /\p{L}/u.test(word));

/** The given name. Vietnamese names put it last: "Ngô Nhật Minh" -> "Minh". */
export const getGivenName = (name) => {
  const words = nameWords(name);
  return words[words.length - 1] || '';
};

/** Avatar letters that end on the given name: "Ngô Nhật Minh" -> "NM", "Jo" -> "JO". */
export const getNameInitials = (name, fallback = '') => {
  const words = nameWords(name);
  if (!words.length) return fallback;
  const firstLetter = (word) => Array.from(word).find((char) => /\p{L}/u.test(char)) || '';
  if (words.length === 1) return Array.from(words[0]).slice(0, 2).join('').toUpperCase();
  return `${firstLetter(words[words.length - 2])}${firstLetter(words[words.length - 1])}`.toUpperCase();
};
