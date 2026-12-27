import assert from 'node:assert/strict';
import test from 'node:test';
import { isValidContact, validatePasswordResetRequest } from '../src/features/auth/services/passwordResetForm.js';

test('forgot password: the contact is an email or a phone number', () => {
  assert.equal(isValidContact('an@gmail.com'), true);
  assert.equal(isValidContact('0912 345 678'), true);
  assert.equal(isValidContact('+84 912.345.678'), true);
  assert.equal(isValidContact('(091) 234-5678'), true);
  assert.equal(isValidContact('zalo của em'), false);
  assert.equal(isValidContact('12345'), false);
  assert.equal(isValidContact(''), false);
});

test('forgot password: account and contact are needed, the note stays short', () => {
  assert.deepEqual(validatePasswordResetRequest({ account: ' ', contact: '' }), {
    account: 'Nhập email hoặc MSSV của tài khoản.',
    contact: 'Nhập email hoặc số điện thoại để admin liên hệ.',
  });
  assert.deepEqual(
    validatePasswordResetRequest({ account: 'SE123456', contact: 'an@gmail.com', note: 'x'.repeat(501) }),
    { note: 'Ghi chú tối đa 500 ký tự.' },
  );
  assert.deepEqual(validatePasswordResetRequest({ account: 'SE123456', contact: 'an@gmail.com', note: '' }), {});
});
