import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { components } from '../../tools/components/catalog.mjs'
import { reactNames, reactInitialValues } from '../react/names.mjs'

const source = name => readFileSync(new URL('../react/' + name, import.meta.url), 'utf8')
const js = source('react.js')
const types = source('react.d.ts')

test('every app example has a distinct named React control and a typed declaration', () => {
  assert.equal(new Set(Object.values(reactNames)).size, 51)
  assert.deepEqual(Object.keys(reactNames), components.map(item => item.id))
  for (const [id, name] of Object.entries(reactNames)) {
    assert.ok(js.includes("export const " + name + " = /* @__PURE__ */ named('" + id + "', '" + name + "')"), id)
    assert.ok(types.includes("export const " + name + ": Control<'" + id + "'>"), id)
  }
})

test('only writable React examples generate controlled snippets', () => {
  const writable = types.split('export type ControlledComponent =')[1].split('export interface')[0]
  const ids = [...writable.matchAll(/'([a-z-]+)'/g)].map(match => match[1])
  assert.deepEqual(ids, Object.keys(reactInitialValues))
  for (const id of ids) assert.ok(id in reactNames, id)
})
