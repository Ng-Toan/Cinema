import { test } from 'node:test'
import assert from 'node:assert/strict'
import { safeReturnTo } from '../src/features/auth/returnTo.ts'
test('auth return URL keeps exact movie/showtime strings and rejects external or recursive destinations', () => {
  const path = '/movies/9007199254740993?date=2026-10-26&showtimeId=900719925474099310#showtimes'
  assert.equal(safeReturnTo(path), path)
  for (const path of [null, 'https://outside.example', '//outside.example', '/\\outside.example', '/%2foutside.example', '/login?returnTo=/', '/forgot-password', '/reset-password', '/bad%00path', '/bad%xy']) assert.equal(safeReturnTo(path), '/')
})
