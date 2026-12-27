/** Checks for the "forgot password" request form; the backend checks the same rules again. */

const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const PHONE = /^\+?[0-9]{9,12}$/;

/** An email, or a phone number of 9 to 12 digits (spaces, dots, dashes and brackets allowed). */
export function isValidContact(value) {
  const text = String(value || '').trim();
  if (!text) return false;
  if (EMAIL.test(text)) return true;
  return PHONE.test(text.replace(/[\s.\-()]/g, ''));
}

/** Field errors for the request form; an empty object when it can be sent. */
export function validatePasswordResetRequest({ account, contact, note }) {
  const errors = {};
  if (!String(account || '').trim()) errors.account = 'Nhập email hoặc MSSV của tài khoản.';
  else if (String(account).trim().length > 254) errors.account = 'Tối đa 254 ký tự.';
  if (!String(contact || '').trim()) errors.contact = 'Nhập email hoặc số điện thoại để admin liên hệ.';
  else if (!isValidContact(contact)) errors.contact = 'Phải là email hoặc số điện thoại.';
  if (String(note || '').length > 500) errors.note = 'Ghi chú tối đa 500 ký tự.';
  return errors;
}
