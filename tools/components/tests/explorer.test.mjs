import { strict as assert } from 'node:assert'
import { readFileSync, readdirSync } from 'node:fs'
import { test } from 'node:test'
import { components } from '../catalog.mjs'
import { agentPrompt, componentIndex, findComponents, groups, snippet } from '../explorer.mjs'

const ids = query => findComponents(query).map(item => item.id)
const imports = item => snippet(item).split('\n').filter(line => !line.startsWith('//')).map(line => {
  assert.match(line, /^import [a-z][\w.]+\.\w+$/, item.id + ' ' + line)
  return line.slice('import '.length)
})

test('the index and search retain every route and group', () => {
  assert.equal(componentIndex.size, components.length)
  assert.deepEqual(groups, [...new Set(components.map(item => item.group))])
  for (const item of components) {
    assert.equal(componentIndex.get(item.id), item)
    assert.equal(ids(item.id)[0], item.id)
  }
  assert.deepEqual(findComponents('  '), components)
  assert.deepEqual(ids('NO_SUCH_COMPONENT'), [])
})

test('search prioritizes exact names and matches symbols, aliases and multiple words', () => {
  assert.equal(ids('Button')[0], 'button')
  assert.equal(ids('toggle')[0], 'switch')
  assert.equal(ids('SceneBuilder.actionSheet')[0], 'actions')
  assert.equal(ids('liquidcalendar')[0], 'calendar')
  assert.equal(ids('  DÁTE / time  ')[0], 'date-time')
  assert.deepEqual(ids('Slider  Volume'), ['volume-slider'])
  assert.deepEqual(ids('Slider  Calendar'), [])
})

test('agent prompts carry the exact example, imports and correct platform requirements', () => {
  for (const item of components) {
    const prompt = agentPrompt(item)
    assert.ok(prompt.includes(item.name) && prompt.includes(item.symbols[0]), item.id)
    assert.ok(prompt.includes(snippet(item)) && prompt.endsWith(item.code), item.id)
    assert.match(prompt, /iOS sources read-only/)
    if (item.id === 'portable') {
      assert.match(prompt, /Android 8\+.*library\/portable/)
      assert.doesNotMatch(prompt, /minSdk 31|arm64-v8a/)
    } else {
      assert.match(prompt, /minSdk 31.*compileSdk 37\.1.*arm64-v8a/)
    }
  }
})

function librarySymbols() {
  const names = new Map()
  for (const module of ['compose', 'liquid', 'portable']) {
    const dir = new URL('../../../library/' + module + '/src/main/kotlin/dev/liquiddroid/' + module + '/', import.meta.url)
    for (const file of readdirSync(dir).filter(name => name.endsWith('.kt'))) {
      const kotlin = readFileSync(new URL(file, dir), 'utf8')
      const topLevel = /^public\s+(?:(?:sealed|enum|data|inline)\s+)*(?:fun|class|typealias|interface)\s+(?:<[^>\n]+>\s+)?(?:Modifier\.)?(\w+)/gm
      for (const [, name] of kotlin.matchAll(topLevel)) names.set(name, 'dev.liquiddroid.' + module + '.' + name)
    }
  }
  return names
}

test('all examples import published symbols from their owning Kotlin packages', () => {
  const api = librarySymbols()
  for (const item of components) {
    const list = imports(item)
    assert.ok(list.length > 0, item.id)
    assert.deepEqual(list, [...new Set(list)].sort(), item.id)
    const code = item.code.replace(/"(?:\\.|[^"\\])*"|\/\/[^\n]*/g, '')
    const words = new Set(code.match(/\b\w+\b/g))
    const expected = [...words].filter(w => api.has(w)).map(w => api.get(w)).sort()
    assert.deepEqual(list.filter(path => path.startsWith('dev.')), expected, item.id)
    for (const path of list) {
      const name = path.split('.').at(-1)
      if (!['getValue', 'setValue'].includes(name)) assert.ok(words.has(name), item.id + ' unused ' + name)
    }
    for (const operator of ['getValue', 'setValue']) {
      assert.equal(list.includes('androidx.compose.runtime.' + operator), words.has('by'), item.id)
    }
    for (const type of ['Duration', 'LocalDate', 'LocalTime', 'YearMonth']) {
      assert.equal(list.includes('java.time.' + type), words.has(type), item.id)
    }
  }
})

test('Android resources stay app-specific and scope members need no bogus imports', () => {
  const get = id => snippet(componentIndex.get(id))
  assert.match(get('wallpaper'), /import androidx\.compose\.ui\.res\.imageResource/)
  assert.match(get('wallpaper'), /lagoon\.jpg.*R class/)
  assert.match(get('host'), /import androidx\.compose\.foundation\.background/)
  assert.match(get('pane'), /import androidx\.compose\.foundation\.layout\.size/)
  assert.match(get('portable'), /import androidx\.compose\.foundation\.shape\.RoundedCornerShape/)
  assert.match(get('refresh'), /import androidx\.compose\.runtime\.LaunchedEffect/)
  assert.doesNotMatch(get('native'), /\.background\b/)
  assert.doesNotMatch(get('menu') + '\n' + get('wheel'), /\.size\b/)
  assert.doesNotMatch(get('theme'), /LocalHapticFeedback/)
  assert.doesNotMatch(get('material'), /liquiddroid|\.Switch|\.Button/)
  for (const item of components) {
    assert.doesNotMatch(snippet(item), /^import .*\.(?:R|align|items|delay)$/m)
  }
})
