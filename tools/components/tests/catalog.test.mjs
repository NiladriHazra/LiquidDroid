import { strict as assert } from 'node:assert'
import { readFileSync, readdirSync } from 'node:fs'
import { test } from 'node:test'
import { components } from '../catalog.mjs'
import { showcase } from '../../android-viewer/showcase.mjs'

const root = new URL('../../../', import.meta.url)
const read = file => readFileSync(new URL(file, root), 'utf8')
const src = module => `library/${module}/src/main/kotlin/dev/liquiddroid/${module}`
const symbols = new Set(components.flatMap(page => page.symbols))
const ids = new Set(components.map(page => page.id))

test('the Android viewer and examples expose the same component IDs exactly once', () => {
  assert.deepEqual(showcase.map(item => item.id).sort(), [...ids].sort())
})

function kotlinFiles(directory) {
  return readdirSync(new URL(directory, root), { withFileTypes: true }).flatMap(entry => {
    const name = `${directory}/${entry.name}`
    if (entry.isDirectory()) return kotlinFiles(name)
    return name.endsWith('.kt') ? [name] : []
  })
}

// Match explicit public functions, including generic controls and Modifier extensions.
function publicFunctions(text) {
  return [...text.matchAll(/^[ \t]*public\s+(?:inline\s+|suspend\s+)*fun\s+(?:<[^>\n]+>\s+)?(?:Modifier\.)?(\w+)\s*\(/gm)]
    .map(match => match[1])
}

function requireCoverage(names) {
  const missing = [...new Set(names)].filter(name => !symbols.has(name)).sort()
  assert.deepEqual(missing, [], 'Public APIs missing from the component catalog')
}

test('pages have unique URL-safe IDs, useful content and parameter rows', () => {
  assert.equal(ids.size, components.length)
  for (const page of components) {
    assert.match(page.id, /^[a-z0-9]+(?:-[a-z0-9]+)*$/)
    for (const field of ['name', 'group', 'summary', 'interaction', 'code', 'source']) {
      assert.equal(typeof page[field], 'string', `${page.id} ${field}`)
      assert.ok(page[field].trim(), `${page.id} missing ${field}`)
    }
    assert.ok(page.symbols.length && page.params.length, page.id)
    assert.equal(new Set(page.symbols).size, page.symbols.length, page.id)
    assert.equal(new Set(page.params.map(row => row.name)).size, page.params.length, page.id)
    for (const value of [...page.symbols, ...(page.keywords ?? [])]) {
      assert.ok(typeof value === 'string' && value.trim(), page.id)
    }
    for (const { name, type, description } of page.params) {
      assert.match(name, /^[a-z][a-zA-Z0-9]*$/, page.id)
      assert.ok(type.trim() && description.trim(), `${page.id}.${name}`)
    }
  }
})

test('related links resolve and no page is isolated', () => {
  const inbound = new Set()
  for (const { id, related } of components) {
    assert.ok(related.length > 0, id)
    assert.equal(related.length, new Set(related).size, id)
    for (const target of related) {
      assert.notEqual(target, id, `Self-link on ${id}`)
      assert.ok(ids.has(target), `Missing target ${target} on ${id}`)
      inbound.add(target)
    }
  }
  assert.deepEqual([...ids].filter(id => !inbound.has(id)), [])
})

test('source links point to the actual Kotlin function used by each snippet', () => {
  for (const { id, symbols, source, code } of components) {
    assert.match(source, /^library\/(compose|liquid|portable)\/src\/main\/kotlin\/dev\/liquiddroid\/\1\/(?:\w+\/)*\w+\.kt$/)
    const name = symbols[0].split('.').at(-1)
    assert.ok(publicFunctions(read(source)).includes(name), `${name} missing in ${source}`)
    assert.match(code, new RegExp(`\\b${name}\\s*[({]`), `${id} example should call ${name}`)
    assert.doesNotMatch(code, /\bTODO\(|\.\.\./, id)
  }
})

test('the catalog covers Compose controls, Material adapters and public helpers', () => {
  const files = ['compose', 'liquid', 'portable'].flatMap(name => kotlinFiles(src(name)))
  const declarations = files.map(read).join('\n')
  const api = files.flatMap(file => publicFunctions(read(file)).filter(name =>
    file.startsWith(src('compose')) || file.startsWith(src('portable')) ||
    name.startsWith('remember') || name === 'LiquidDroid' || name === 'liquidScene' || name === 'galleryScene',
  ))
  requireCoverage(api)
  for (const symbol of symbols) {
    const name = symbol.split('.').at(-1)
    assert.match(declarations, new RegExp(`\\b(?:fun|class|interface|typealias)\\s+(?:<[^>]+>\\s+)?(?:Modifier\\.)?${name}\\b`), symbol)
  }
})

test('native controls in the index match the public SceneBuilder methods', () => {
  const source = read(src('liquid') + '/LiquidScene.kt').split('public class SceneBuilder')[1]
  assert.ok(source, 'Missing SceneBuilder')
  const methods = new Set(publicFunctions(source).map(name => `SceneBuilder.${name}`))
  const documented = new Set([...symbols].filter(name => name.startsWith('SceneBuilder.')))
  assert.deepEqual(documented, methods)
})
