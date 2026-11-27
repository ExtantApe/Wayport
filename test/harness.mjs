// Test harness: throwaway Paper servers in a temp folder on 127.0.0.1, driven from their consoles,
// with mineflayer bots as players. It never touches any folder it didn't create.
import { spawn, execSync } from 'node:child_process'
import { existsSync, readFileSync, readdirSync, writeFileSync, copyFileSync, mkdirSync, rmSync, mkdtempSync } from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import net from 'node:net'
import mineflayer from 'mineflayer'

export const sleep = ms => new Promise(r => setTimeout(r, ms))

const ROOT = new URL('../', import.meta.url).pathname
const LIBS = path.join(ROOT, 'build/libs/')
const built = existsSync(LIBS) ? readdirSync(LIBS).filter(f => /^Wayport-.*\.jar$/.test(f)) : []
if (built.length !== 1) throw new Error(`Run ./gradlew clean build first: expected one Wayport jar in build/libs, found ${built.length}`)
// WAYPORT_TEST_JAR runs the suites against another build, for example an older one to show a new check catches it.
export const JAR = process.env.WAYPORT_TEST_JAR ?? path.join(LIBS, built[0])

// test/fetch-jars.mjs puts paper-26.2.jar, paper-26.3.jar, ViaVersion.jar and ViaBackwards.jar here.
export const JARS = process.env.WAYPORT_TEST_JARS
if (!JARS || !existsSync(path.join(JARS, 'paper-26.3.jar'))) throw new Error('Set WAYPORT_TEST_JARS to the folder test/fetch-jars.mjs filled')
// Starting a server means accepting Mojang's EULA. That's the owner's call, so it has to be said out loud.
if (process.env.WAYPORT_TEST_EULA !== 'accept') throw new Error('Set WAYPORT_TEST_EULA=accept to accept the Minecraft EULA for these throwaway test servers')
export const JAVA = process.env.WAYPORT_TEST_JAVA ?? 'java'

export const BASE = process.env.WAYPORT_TEST_DIR ?? mkdtempSync(path.join(os.tmpdir(), 'wayport-test-'))
mkdirSync(BASE, { recursive: true })

// Cleanup (D226): when the run ends, pass, fail or interrupted, every server it started is killed and the temp folder
// it made is removed. A folder named in WAYPORT_TEST_DIR is the caller's, kept so its primed libraries can be reused.
const madeBase = !process.env.WAYPORT_TEST_DIR
const started = []
process.on('exit', () => {
  for (const p of started) if (p.exitCode === null) p.kill('SIGKILL') // never leave a server behind
  if (madeBase) rmSync(BASE, { recursive: true, force: true, maxRetries: 10, retryDelay: 300 })
  if (madeBase && existsSync(BASE)) console.log('LEFTOVER ' + BASE)
})
for (const sig of ['SIGINT', 'SIGTERM', 'SIGHUP']) process.on(sig, () => process.exit(130))
process.on('uncaughtException', e => { console.error(e); process.exit(1) })
process.on('unhandledRejection', e => { console.error(e); process.exit(1) })

/** A fresh server folder: flat world, 127.0.0.1 only, offline mode, with ViaVersion and ViaBackwards. */
export function freshServer(name, { version, port, transfers = true, plugins = [] }) {
  const dir = path.join(BASE, name)
  rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 500 })
  mkdirSync(path.join(dir, 'plugins'), { recursive: true })
  // Reuse the libraries Paper downloaded on an earlier run of the same version, if there was one.
  const primed = path.join(BASE, `.primed-${version}`)
  if (existsSync(primed)) for (const f of ['libraries', 'versions', 'cache']) if (existsSync(path.join(primed, f))) execSync(`cp -cR "${path.join(primed, f)}" "${path.join(dir, f)}"`)
  copyFileSync(path.join(JARS, `paper-${version}.jar`), path.join(dir, 'paper.jar'))
  for (const p of [path.join(JARS, 'ViaVersion.jar'), path.join(JARS, 'ViaBackwards.jar'), ...plugins]) copyFileSync(p, path.join(dir, 'plugins', path.basename(p)))
  writeFileSync(path.join(dir, 'eula.txt'), 'eula=true\n')
  writeFileSync(path.join(dir, 'server.properties'), [
    'server-ip=127.0.0.1', `server-port=${port}`, 'online-mode=false', `accepts-transfers=${transfers}`,
    'level-type=minecraft\\:flat', 'spawn-protection=0', 'spawn-monsters=false', 'difficulty=normal', 'pvp=true',
    'white-list=false', 'enforce-whitelist=false', 'enable-query=false', 'enable-rcon=false', 'view-distance=4', 'simulation-distance=4', 'max-players=20',
  ].join('\n') + '\n')
  return dir
}

export function setProperty(dir, key, value) {
  const p = path.join(dir, 'server.properties')
  writeFileSync(p, readFileSync(p, 'utf8').replace(new RegExp(`^${key}=.*$`, 'm'), `${key}=${value}`))
}

export function writeConfig(dir, yaml) {
  mkdirSync(path.join(dir, 'plugins/Wayport'), { recursive: true })
  writeFileSync(path.join(dir, 'plugins/Wayport/config.yml'), yaml)
}

export class Server {
  log = []
  constructor(dir, version, port) { Object.assign(this, { dir, version, port }) }
  async start() {
    const from = this.log.length
    this.proc = spawn(JAVA, ['-Xms1G', '-Xmx1536M', '-Dterminal.jline=false', '-Dterminal.ansi=false', '-jar', 'paper.jar', 'nogui'],
      { cwd: this.dir, stdio: ['pipe', 'pipe', 'pipe'] })
    this.exited = new Promise(r => this.proc.on('exit', r))
    started.push(this.proc)
    const add = d => { for (const l of d.toString().split('\n')) if (l.trim()) this.log.push(l) }
    this.proc.stdout.on('data', add)
    this.proc.stderr.on('data', add)
    await this.waitFor(/Done \(\d/, 300000, from)
    // Keep the libraries Paper downloaded, so the next fresh folder of this version doesn't fetch them again.
    const primed = path.join(BASE, `.primed-${this.version}`)
    if (!existsSync(primed)) {
      mkdirSync(primed)
      for (const f of ['libraries', 'versions', 'cache']) if (existsSync(path.join(this.dir, f))) execSync(`cp -cR "${path.join(this.dir, f)}" "${path.join(primed, f)}"`)
    }
    for (const c of ['time set day', 'weather clear', 'gamerule advance_time false', 'gamerule doDaylightCycle false',
      'gamerule spawn_mobs false', 'gamerule doMobSpawning false', 'gamerule advance_weather false', 'gamerule doWeatherCycle false',
      'gamerule natural_health_regeneration false', 'gamerule naturalRegeneration false']) this.send(c)
    await sleep(1500)
    return this
  }
  async waitFor(re, ms = 15000, from = 0) {
    const end = Date.now() + ms
    while (Date.now() < end) {
      const hit = this.log.slice(from).find(l => re.test(l))
      if (hit) return hit
      if (this.proc.exitCode !== null) throw new Error(`Server ${this.port} exited while waiting for ${re}`)
      await sleep(100)
    }
    throw new Error('Timed out waiting for ' + re)
  }
  send(cmd) { this.proc.stdin.write(cmd + '\n') }
  async ask(cmd, ms = 700) {
    const from = this.log.length
    this.send(cmd)
    await sleep(ms)
    return this.log.slice(from).map(l => l.replace(/^\[[\d:]+ \w+\]: /, ''))
  }
  errors() {
    return this.log.filter(l => /(ERROR|SEVERE|Exception)/.test(l) && /Wayport|wayport/.test(l))
  }
  since(from) { return this.log.slice(from) }
  async stop() {
    if (this.proc.exitCode !== null) return
    this.send('stop')
    const done = await Promise.race([this.exited.then(() => true), sleep(90000).then(() => false)])
    if (!done) { console.log('  server stuck on stop: killing it'); await this.kill9() }
  }
  kill9() { this.proc.kill('SIGKILL'); return this.exited }
}

/**
 * A bot that keeps chat, action bar and the commands it was sent, and records any transfer packet
 * instead of following it. transferred: connect the way a client does after a transfer (handshake intent 3).
 *
 * physics: false stops the bot sending movement packets of its own. On Paper 26.3 behind ViaVersion 5.12.2,
 * a 1.21.11 or 26.1 bot is kicked for "Invalid move player packet" after its second movement packet, and
 * a single one is accepted but never applied. So on 26.3 the bots stand still.
 */
export async function bot(username, { port, transferred = false, physics = true, cookies = null } = {}) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port, username, version: '1.21.11', auth: 'offline', viewDistance: 'tiny', physicsEnabled: physics })
  b.physicsOn = physics
  // Raw packet writer for the tests' own movement packets.
  b.send = b._client.write.bind(b._client)
  if (!physics) { // mineflayer still answers each teleport with a position packet: drop it, the teleport confirm is enough
    b._client.write = (name, data) => (/^(position|position_look|look|flying)$/.test(name) ? undefined : b.send(name, data))
  }
  if (transferred) {
    const write = b._client.write.bind(b._client)
    b._client.write = (name, data) => write(name, name === 'set_protocol' ? { ...data, nextState: 3 } : data)
  }
  // Cookies the way a client keeps them: the server stores one (store_cookie), and a later server may ask for it
  // (cookie_request) after a transfer. Pass the earlier bot's b.cookies as `cookies` to carry them across.
  b.cookies = cookies ?? new Map()
  b._client.on('store_cookie', d => b.cookies.set(d.key, Buffer.from(d.value)))
  b._client.on('cookie_request', d => b._client.write('cookie_response', { key: d.cookie, value: b.cookies.has(d.cookie) ? b.cookies.get(d.cookie) : undefined }))
  b.chat_log = []
  b.bar_log = []
  b.transfers = []
  b.sounds = []
  b.commands = new Set()
  b.on('messagestr', (m, position) => (position === 'game_info' ? b.bar_log : b.chat_log).push(m))
  b.on('actionBar', m => b.bar_log.push(m.toString()))
  // Raw packets too, in case mineflayer doesn't turn them into events: the text is somewhere in the JSON.
  b._client.on('action_bar', d => b.bar_log.push(JSON.stringify(d)))
  b._client.on('system_chat', d => { if (d.isActionBar) b.bar_log.push(JSON.stringify(d)) })
  b._client.on('transfer', d => b.transfers.push(d))
  for (const name of ['sound_effect', 'entity_sound_effect']) b._client.on(name, d => b.sounds.push(d))
  b._client.on('declare_commands', p => {
    const root = p.nodes[p.rootIndex]
    b.commands = new Set(root.children.map(i => p.nodes[i]?.extraNodeData?.name).filter(Boolean))
  })
  b.ended = new Promise(r => b.once('end', r))
  b.on('error', e => console.log(`  [${username}] error: ${e.message}`))
  b.on('kicked', r => { b.kick = typeof r === 'string' ? r : JSON.stringify(r) })
  await new Promise((resolve, reject) => {
    b.once('spawn', resolve)
    b.once('end', () => reject(new Error(username + ' disconnected before spawning')))
    setTimeout(() => reject(new Error(username + ' spawn timeout')), 60000)
  })
  await settle(b)
  return b
}

/** Waits until the bot stands on the ground and has stopped moving. */
export async function settle(b, ms = 8000) {
  if (!b.physicsOn) return sleep(500)
  const end = Date.now() + ms
  let last = b.entity.position.clone()
  await sleep(500)
  while (Date.now() < end) {
    const p = b.entity.position
    if (b.entity.onGround && p.distanceTo(last) < 0.001) return
    last = p.clone()
    await sleep(250)
  }
}

export const said = (b, re) => b.chat_log.some(m => re.test(m))
export const saidCount = (b, re) => b.chat_log.filter(m => re.test(m)).length

export const results = []
export function check(name, ok, detail = '') {
  results.push({ name, ok, detail })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? '  (' + detail + ')' : ''}`)
  return ok
}
export function summary() {
  const failed = results.filter(r => !r.ok)
  console.log(`\n${results.length - failed.length}/${results.length} passed`)
  for (const f of failed) console.log('  FAILED: ' + f.name + (f.detail ? ' (' + f.detail + ')' : ''))
  if (failed.length) process.exitCode = 1
  return failed.length === 0
}

const varInt = n => { const out = []; do { let b = n & 0x7f; n >>>= 7; if (n) b |= 0x80; out.push(b) } while (n); return Buffer.from(out) }

/**
 * Stands in for the destination server's status check: answers a server list ping the way a Minecraft
 * server does, so one real server is enough. stop() makes the destination look offline.
 */
export class FakeStatus {
  sockets = new Set()
  constructor(port) { this.port = port }
  async start() {
    const json = Buffer.from(JSON.stringify({ version: { name: 'fake', protocol: 775 }, players: { max: 1, online: 0 }, description: { text: 'fake' } }))
    const body = Buffer.concat([varInt(0), varInt(json.length), json])
    this.server = net.createServer(s => {
      this.sockets.add(s); s.on('close', () => this.sockets.delete(s)); s.on('error', () => {})
      s.once('data', () => s.end(Buffer.concat([varInt(body.length), body])))
    })
    await new Promise((resolve, reject) => { this.server.once('error', reject); this.server.listen(this.port, '127.0.0.1', resolve) })
    return this
  }
  async stop() {
    if (!this.server?.listening) return
    for (const s of this.sockets) s.destroy()
    await new Promise(r => this.server.close(r))
  }
  kill9() { return this.stop() }
  errors() { return [] }
}
