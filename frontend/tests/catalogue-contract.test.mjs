import { test } from 'node:test'
import assert from 'node:assert/strict'
import { decodeCatalogue, moviesContract } from '../src/features/movies/catalogueContract.ts'
import { demoMovies } from '../src/features/movies/mockCatalogue.ts'
test('API contract rejects HTML/invalid payloads and unsafe numeric bigint coercion', () => {
  assert.equal(decodeCatalogue(moviesContract, demoMovies)[0].id, '9007199254740993')
  for (const payload of ['<html></html>', {}, [{ ...demoMovies[0], id: Number(demoMovies[0].id) }]]) assert.throws(() => decodeCatalogue(moviesContract, payload), /contract frontend/)
})
