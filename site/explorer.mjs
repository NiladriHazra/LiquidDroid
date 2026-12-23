import {components} from './catalog.mjs'
export const componentIndex = new Map(components.map(item=>[item.id,item]))
export const groups = [...new Set(components.map(item=>item.group))]
const clean = value => value.toLowerCase().normalize('NFKD').replace(/[^\p{L}\p{N}]+/gu,'')
const matchIndex = components.map(item=>({
  item, name:clean(item.name), key:clean(item.id),
  names:[item.name, item.id, item.group, ...item.symbols, ...item.keywords].map(clean),
}))
export function findComponents(query) {
  const terms = query.trim().toLowerCase().split(/\s+/).map(clean).filter(Boolean)
  if (!terms.length) return components
  return matchIndex.flatMap(({item, name, key, names})=>{
    let rank = 0
    for (const term of terms){
      if(term===key || term===name) continue
      if(name.startsWith(term)) rank += 1
      else if(names.some(s=>s===term)) rank += 2
      else if(names.some(s=>s.includes(term))) rank += 3
      else return []
    }
    return [{item,rank}]
  }).sort((a,b)=>a.rank-b.rank).map(entry=>entry.item)
}
// These are function bodies for an existing composable. Compose's align and
// items(count) are scope members. Delegated state also needs the two operators.
const packages = {
  'androidx.compose.foundation.layout': ['Box', 'Column', 'PaddingValues', 'Row'],
  'androidx.compose.foundation.shape': ['RoundedCornerShape'],
  'androidx.compose.material3': ['Text'],
  'androidx.compose.runtime': [
    'CompositionLocalProvider', 'LaunchedEffect', 'remember',
    'mutableFloatStateOf', 'mutableIntStateOf', 'mutableStateOf',
  ],
  'androidx.compose.ui': ['Alignment', 'Modifier'],
  'androidx.compose.ui.graphics': ['Brush', 'Color', 'ImageBitmap'],
  'androidx.compose.ui.res': ['imageResource'],
  'androidx.compose.ui.unit': ['dp'],
  'dev.liquiddroid.liquid': [
    'ButtonStyle', 'GlassAppearance', 'GlassBackground', 'GlassQuality', 'LiquidDroid',
    'ReorderItem', 'SwipeAction', 'TextRole', 'liquidScene', 'rememberSystemReducedTransparency',
  ],
  'dev.liquiddroid.portable': ['rememberRuneBackdrop', 'runeGlass', 'runeSource'],
  'java.time': ['Duration', 'LocalDate', 'LocalTime', 'YearMonth'],
}
const scope = new Map(Object.entries(packages).flatMap(([pkg, names]) => names.map(name => [name, pkg])))

export function snippet({code}) {
  const body = code.replace(/"(?:\\.|[^"\\])*"|\/\/[^\n]*/g, '')
  const words = new Set(body.match(/\b[A-Za-z_]\w*/g))
  const imports = []
  for (const name of words) {
    const pkg = scope.get(name) ?? (/^(Liquid|Glass|rememberLiquid)[A-Z]/.test(name) ? 'dev.liquiddroid.compose' : null)
    if (pkg) imports.push('import ' + pkg + '.' + name)
  }
  if (/\bvar\s+\w+\s+by\b/.test(body)) {
    imports.push('import androidx.compose.runtime.getValue', 'import androidx.compose.runtime.setValue')
  }
  // Exclude named arguments like background = … and collection properties like choices.size.
  for (const method of ['background', 'size', 'fillMaxSize', 'fillMaxWidth', 'padding']) {
    if (!new RegExp('\\.' + method + '\\s*\\(').test(body)) continue
    const pkg = method === 'background' ? 'androidx.compose.foundation' : 'androidx.compose.foundation.layout'
    imports.push('import ' + pkg + '.' + method)
  }
  imports.sort()
  if (/\bR\.drawable\.lagoon\b/.test(body)) {
    imports.push('// Add res/drawable/lagoon.jpg. Outside your module namespace, import its R class.')
  }
  return imports.join('\n')
}

export function agentPrompt(item) {
  const symbol = item.symbols[0]
  const portable = item.id === 'portable'
  return `Use LiquidDroid’s ${item.name} (${symbol}) in this Android app. Read the project's instructions and find the shared control and its callers first. Check ${portable?'the Android 8+ portable module in library/portable':'that the app supports Compose, minSdk 31+, compileSdk 37.1+ and arm64-v8a, and locate the extracted LiquidDroid starter'}. ${portable?'Keep this integration independent of the full Android 12 library.':'Use the existing integration if present. Preview any installer edits before applying them.'} Preserve state, navigation, semantics, haptics, localization, and the app’s existing business logic. Keep any iOS sources read-only. If incompatible, explain the exact gap. Build, verify the interaction and report what you tested. Add the required imports at file scope.\n\n${snippet(item)}\n\nUse this example inside a composable.\n\n${item.code}`
}
