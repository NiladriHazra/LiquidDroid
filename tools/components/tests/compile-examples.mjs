// Keep each page's real imports in its own file so other examples can't mask errors.
import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { components } from '../catalog.mjs'
import { snippet } from '../explorer.mjs'

const base = fileURLToPath(new URL('../../../gallery/build/component-tests/', import.meta.url))
mkdirSync(base, {recursive:true})
const output = mkdtempSync(base+'examples-')
const names = new Set()
for (const item of components) {
  const { id, code } = item
  if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(id) || names.has(id) || !code?.trim()) {
    throw new Error(`Invalid, missing or duplicate example "${id}"`)
  }
  names.add(id)
  const name = 'Example_' + id.replaceAll('-', '_')
  const body = code.split('\n').map(line => line && '    ' + line).join('\n')
  const source = `// Generated from tools/components/catalog.mjs  #${id}
@file:Suppress("unused")

package dev.runedroid.gallery.catalog

import androidx.compose.runtime.Composable
${id === 'wallpaper' ? 'import dev.runedroid.gallery.R\n' : ''}${snippet(item)}

@Composable
private fun ${name}() {
${body}
}
`
  writeFileSync(`${output}/${name}.kt`, source, {flag:'wx'})
}
if (names.size === 0) throw new Error('The component catalog is empty')
console.log(output)
