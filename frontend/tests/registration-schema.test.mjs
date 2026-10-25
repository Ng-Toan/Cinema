import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createRegistrationSchema, normalizedEmail, vietnamToday, passwordConditions } from '../src/features/registration/registrationSchema.ts'
const schema = createRegistrationSchema(() => '2026-10-22')
const valid = { fullName: '  Đào   O’Neil-An  ', email: ' a.b+tag@Example.com ', phone: '0912345678', dateOfBirth: '2000-02-29', password: 'Mật khẩu mới 2026', confirmPassword: 'Mật khẩu mới 2026' }
function rejected(patch, field) {
  const result = schema.safeParse({ ...valid, ...patch })
  assert.equal(result.success, false)
  assert.ok(result.error.issues.some(issue => issue.path[0] === field))
}
test('Unicode normalization preserves phone leading zero, email plus tag and original password', () => {
  const parsed = schema.parse(valid)
  assert.equal(parsed.fullName, 'Đào O’Neil-An')
  assert.equal(schema.parse({ ...valid, fullName: '\u00a0Đào\u00a0  An\u00a0' }).fullName, 'Đào An')
  assert.equal(parsed.phone, '0912345678')
  assert.equal(normalizedEmail(parsed.email), 'A.B+TAG@EXAMPLE.COM')
  const spaces = '  Pass 123  '
  assert.equal(schema.parse({ ...valid, password: spaces, confirmPassword: spaces }).password, spaces)
})
test('every form field is required', () => {
  for (const field of Object.keys(valid)) rejected({ [field]: '' }, field)
})
test('phone requires ten ASCII digits and one accepted prefix', () => {
  for (const phone of ['0123456789', '091234567', '09123456789', '091234567８', '09abcdefgh', '+84912345678']) rejected({ phone }, 'phone')
  for (const phone of ['0312345678', '0512345678', '0712345678', '0812345678', '0912345678']) assert.equal(schema.parse({ ...valid, phone }).phone, phone)
})
test('names reject punctuation-only, numbers, emoji and controls', () => {
  for (const fullName of ['--', 'Name 1', 'Name 🌟', 'Name\n']) rejected({ fullName }, 'fullName')
})
test('exact age 13 uses full birthday and Vietnam day, including leap day', () => {
  for (const dateOfBirth of ['2026-10-21', '2026-10-23', '2013-10-23', '2000-02-31']) rejected({ dateOfBirth }, 'dateOfBirth')
  assert.ok(schema.safeParse({ ...valid, dateOfBirth: '2013-10-22' }).success)
  assert.equal(vietnamToday(new Date('2026-10-21T16:59:59Z')), '2026-10-21')
  assert.equal(vietnamToday(new Date('2026-10-21T17:00:00Z')), '2026-10-22')
  for (const [today, allowed] of [['2025-02-27', false], ['2025-02-28', true]]) assert.equal(createRegistrationSchema(() => today).safeParse({ ...valid, dateOfBirth: '2012-02-29' }).success, allowed)
})
test('password counts Unicode code points at 9/10/20/21 and keeps common-password check', () => {
  for (const [length, allowed] of [[9, false], [10, true], [20, true], [21, false]]) {
    const password = 'A1' + '🌟'.repeat(length - 2)
    assert.equal(schema.safeParse({ ...valid, password, confirmPassword: password }).success, allowed)
    assert.equal(passwordConditions(password).length, allowed)
  }
  for (const password of ['abcdefghij', '1234567890', 'password123456789']) rejected({ password, confirmPassword: password }, 'password')
  rejected({ confirmPassword: 'different' }, 'confirmPassword')
})
