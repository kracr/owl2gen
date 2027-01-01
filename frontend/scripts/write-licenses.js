// Collects the licence text of every library that ships in the production build.
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

const { packages } = JSON.parse(readFileSync('package-lock.json', 'utf8'))
const sections = []

for (const [path, info] of Object.entries(packages)) {
  if (!path || info.dev || !existsSync(path)) continue
  const name = path.slice(path.lastIndexOf('node_modules/') + 'node_modules/'.length)
  const file = readdirSync(path).find((entry) => /^licen[cs]e/i.test(entry))
  const text = file ? readFileSync(join(path, file), 'utf8').trim() : 'No licence file in the package.'
  sections.push(`${name} ${info.version} (${info.license ?? 'licence not stated'})\n\n${text}`)
}

writeFileSync('dist/third-party-licenses.txt', sections.join(`\n\n${'-'.repeat(80)}\n\n`) + '\n')
