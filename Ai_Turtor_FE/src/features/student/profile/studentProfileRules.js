/** Form rules and completion count, shared with the staff profile. The backend checks the same rules. */
import { STUDENT_PROFILE_SECTIONS } from './studentProfileFields';

const PHONE = /^(0|\+84)[0-9]{9,10}$/;

/** Phone numbers are saved without spaces, dots, dashes or brackets. */
export const stripSeparators = (value) => String(value ?? '').replace(/[\s.()-]/g, '');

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
  if (field.input === 'years') {
    rules.push(check((value) => /^\d{1,2}$/.test(String(value).trim()) && Number(value) <= 60, 'Nhập số nguyên từ 0 đến 60'));
  }
  if (field.input === 'year') {
    const thisYear = new Date().getFullYear();
    rules.push(check(
      (value) => /^\d{4}$/.test(String(value).trim()) && Number(value) >= 1950 && Number(value) <= thisYear,
      `Nhập năm từ 1950 đến ${thisYear}`,
    ));
  }
  if (field.key === 'dateOfBirth') rules.push(check((value) => value < today(), 'Ngày sinh phải trước hôm nay'));
  return rules;
}

const isBlank = (value) => value === undefined || value === null || String(value).trim() === '';

/**
 * How much of the profile the owner has filled. Only fields the owner may edit are counted.
 */
export function getProfileCompletion(
  info,
  profileSections = STUDENT_PROFILE_SECTIONS,
  ownerEdits = ['student', 'account'],
) {
  const sections = profileSections
    .map((section) => ({
      title: section.title,
      fields: section.fields.filter((field) => ownerEdits.includes(field.edit)),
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
