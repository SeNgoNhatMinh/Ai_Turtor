/** Form rules and completion count of the student profile. The backend checks the same rules. */
import { STUDENT_PROFILE_SECTIONS } from './studentProfileFields';

const PHONE = /^(0|\+84)[0-9]{9,10}$/;
const ID_NUMBER = /^([0-9]{9}|[0-9]{12})$/;

/** Phone and ID numbers are saved without spaces, dots, dashes or brackets. */
export const stripSeparators = (value) => String(value ?? '').replace(/[\s.()-]/g, '');
export const isSeparatedNumber = (field) => field.input === 'phone' || field.input === 'idNumber';

const check = (isValid, message) => ({
  validator: (_, value) => (!value || isValid(value) ? Promise.resolve() : Promise.reject(new Error(message))),
});

// Local calendar date, so "today" does not shift with the UTC offset.
const today = () => {
  const now = new Date();
  return [now.getFullYear(), now.getMonth() + 1, now.getDate()].map((part) => String(part).padStart(2, '0')).join('-');
};

export function getFieldRules(field) {
  const rules = [];
  if (field.input === 'email') rules.push({ type: 'email', message: 'Email không hợp lệ' });
  if (field.input === 'phone') {
    rules.push(check((value) => PHONE.test(stripSeparators(value)), 'Số điện thoại gồm 10 hoặc 11 chữ số, bắt đầu bằng 0 hoặc +84'));
  }
  if (field.input === 'idNumber') {
    rules.push(check((value) => ID_NUMBER.test(stripSeparators(value)), 'CMND có 9 chữ số, CCCD có 12 chữ số'));
  }
  if (field.key === 'dateOfBirth') rules.push(check((value) => value < today(), 'Ngày sinh phải trước hôm nay'));
  if (field.key === 'idIssuedDate') rules.push(check((value) => value <= today(), 'Ngày cấp không được sau hôm nay'));
  if (field.notBefore) {
    rules.push(({ getFieldValue }) => check(
      (value) => !getFieldValue(field.notBefore) || value >= getFieldValue(field.notBefore),
      field.notBeforeMessage,
    ));
  }
  return rules;
}

const isBlank = (value) => value === undefined || value === null || String(value).trim() === '';

/**
 * How much of the profile the student has filled. Only fields the student may edit are counted;
 * the yes/no consent is left out because "Không" is also an answer.
 */
export function getProfileCompletion(info) {
  const sections = STUDENT_PROFILE_SECTIONS
    .map((section) => ({
      title: section.title,
      fields: section.fields.filter((field) => (
        ['student', 'account'].includes(field.edit) && field.input !== 'yesNo' && !field.optional
      )),
    }))
    .filter((section) => section.fields.length > 0);
  const total = sections.reduce((sum, section) => sum + section.fields.length, 0);
  const missing = sections
    .map((section) => ({
      title: section.title,
      labels: section.fields.filter((field) => isBlank(info?.[field.key])).map((field) => field.label),
    }))
    .filter((section) => section.labels.length > 0);
  const missingCount = missing.reduce((sum, section) => sum + section.labels.length, 0);
  return { total, filled: total - missingCount, missing };
}
