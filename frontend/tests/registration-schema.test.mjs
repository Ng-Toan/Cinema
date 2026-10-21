import { test } from 'node:test'
import assert from 'node:assert/strict'
import { registrationSchema, normalizedEmail } from '../src/features/registration/registrationSchema.ts'
const valid = { fullName: '  Đào   O’Neil-An  ', email: ' a.b+tag@Example.com ', phone: '', dateOfBirth: '2000-02-29', password: 'Mật khẩu mới 2026', confirmPassword: 'Mật khẩu mới 2026' }
test('registration schema supports Unicode names, optional phone, dates and original passwords', () => {
  const parsed = registrationSchema.parse(valid)
  assert.equal(parsed.fullName, 'Đào O’Neil-An')
  assert.equal(normalizedEmail(parsed.email), 'A.B+TAG@EXAMPLE.COM')
  const long = 'A1' + '🌟'.repeat(62)
  assert.equal(registrationSchema.parse({ ...valid, password: long, confirmPassword: long }).password, long)
  const spaces = '  Password with spaces 1  '
  assert.equal(registrationSchema.parse({ ...valid, password: spaces, confirmPassword: spaces }).password, spaces)
})
test('registration schema rejects invalid profile, future dates, common passwords and mismatched confirmation', () => {
  for (const patch of [{ fullName: '--' }, { fullName: 'Name 1' }, { fullName: 'Name 🌟' }, { fullName: 'Name\n' }, { phone: '0123456789' }, { phone: '091234567８' }, { dateOfBirth: '2000-02-31' }, { dateOfBirth: '2999-01-01' }, { password: 'password123456789', confirmPassword: 'password123456789' }, { confirmPassword: 'different' }]) {
    assert.equal(registrationSchema.safeParse({ ...valid, ...patch }).success, false)
  }
})
