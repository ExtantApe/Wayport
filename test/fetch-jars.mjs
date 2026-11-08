// Downloads the test servers' jars into a folder and checks each against the hash its publisher lists:
// the latest stable Paper 26.1.2, 26.2 and 26.3 builds, and the latest ViaVersion and ViaBackwards releases.
// Usage: node test/fetch-jars.mjs <folder>
import { createHash } from 'node:crypto'
import { mkdirSync, writeFileSync } from 'node:fs'
import path from 'node:path'

const dir = process.argv[2]
if (!dir) throw new Error('Usage: node test/fetch-jars.mjs <folder>')
mkdirSync(dir, { recursive: true })
const headers = { 'User-Agent': 'ReturnGate-tests (github.com/ExtantApe/ReturnGate)' }
const json = async url => { const r = await fetch(url, { headers }); if (!r.ok) throw new Error(`${url}: ${r.status}`); return r.json() }

async function save(url, name, algo, expected) {
  const r = await fetch(url, { headers })
  if (!r.ok) throw new Error(`${url}: ${r.status}`)
  const bytes = Buffer.from(await r.arrayBuffer())
  const got = createHash(algo).update(bytes).digest('hex')
  if (got !== expected) throw new Error(`${name}: ${algo} doesn't match what the publisher lists`)
  writeFileSync(path.join(dir, name), bytes)
  console.log(`${name}  ${url.split('/').pop()}`)
}

for (const v of ['26.1.2', '26.2', '26.3']) {
  const b = await json(`https://fill.papermc.io/v3/projects/paper/versions/${v}/builds/latest`)
  const d = b.downloads['server:default']
  await save(d.url, `paper-${v}.jar`, 'sha256', d.checksums.sha256)
}
for (const [project, name] of [['viaversion', 'ViaVersion.jar'], ['viabackwards', 'ViaBackwards.jar']]) {
  const versions = await json(`https://api.modrinth.com/v2/project/${project}/version?loaders=%5B%22paper%22%5D`)
  const v = versions.find(x => x.version_type === 'release' && x.game_versions.includes('26.3'))
  const f = v.files.find(x => x.primary) ?? v.files[0]
  await save(f.url, name, 'sha512', f.hashes.sha512)
}
