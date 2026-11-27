// Two throwaway Paper servers for the arrival pass and portal tests: A runs Wayport (25740), B runs the released
// Waystation with its arrival guard on (25741) and the same made-up key. Used by pass.mjs and portal.mjs.
import { JAR, freshServer, writeConfig, Server, bot, sleep, said } from './harness.mjs'
import { copyFileSync, mkdirSync, writeFileSync, chmodSync, existsSync, readFileSync } from 'node:fs'
import { randomBytes } from 'node:crypto'
import path from 'node:path'

// WAYPORT_TEST_PORT moves the pair: A takes that port and B the next one.
export const A_PORT = Number(process.env.WAYPORT_TEST_PORT ?? 25740), B_PORT = A_PORT + 1
if (!Number.isInteger(A_PORT) || A_PORT < 1024 || A_PORT > 65534) throw new Error('WAYPORT_TEST_PORT must be a port from 1024 to 65534')
export const GUARD_NAME = 'arrival-test'

export async function guardedPair() {
  const A_V = process.env.WAYPORT_SOURCE ?? '26.3', B_V = process.env.WAYPORT_DEST ?? '26.3'
  const WS_JAR = process.env.WAYPORT_TEST_WAYSTATION_JAR
  if (!WS_JAR || !existsSync(WS_JAR)) throw new Error('Set WAYPORT_TEST_WAYSTATION_JAR to a Waystation jar')
  const physics = false // bots stand still on 26.3, and these tests never need them to walk
  const KEY = randomBytes(48)
  const aDir = freshServer('a', { version: A_V, port: A_PORT })
  const bDir = freshServer('b', { version: B_V, port: B_PORT })
  const keyA = path.join(aDir, 'plugins/Waystation/transfer.key')
  const keyB = path.join(bDir, 'plugins/Waystation/transfer.key')
  const putKey = (file, bytes, mode = 0o600) => { mkdirSync(path.dirname(file), { recursive: true }); writeFileSync(file, bytes); chmodSync(file, mode) }
  const destination = `
destination:
  name: "<green>Test Destination</green>"
  host: "127.0.0.1"
  port: ${B_PORT}
`
  const config = ({ pass = `  pass: {server: ${GUARD_NAME}, key-file: Waystation/transfer.key}`, server = GUARD_NAME, extra = '' } = {}) =>
    `${destination}${pass.replace(GUARD_NAME, server)}\ncountdown-seconds: 3\nsounds: false\n${extra}`
  const noPass = `${destination}countdown-seconds: 3\nsounds: false\n`

  putKey(keyB, KEY)
  putKey(keyA, KEY)
  copyFileSync(WS_JAR, path.join(bDir, 'plugins/Waystation.jar'))
  // Let Waystation write its own default config on a first start, then turn the guard on in it.
  const first = await new Server(bDir, B_V, B_PORT).start()
  await first.stop()
  const cfg = path.join(bDir, 'plugins/Waystation/config.yml')
  const text = readFileSync(cfg, 'utf8')
  const edited = text.replace(/^arrival-guard:\n  enabled: false\n  # [^\n]*\n  name: ""/m, `arrival-guard:\n  enabled: true\n  # test\n  name: "${GUARD_NAME}"`)
  if (edited === text) throw new Error("Waystation's default config no longer has the arrival-guard section this test edits")
  writeFileSync(cfg, edited)
  const b = await new Server(bDir, B_V, B_PORT).start()
  copyFileSync(JAR, path.join(aDir, 'plugins/Wayport.jar'))

  const g = {
    A_V, B_V, aDir, bDir, keyA, keyB, KEY, putKey, config, noPass, b, a: null, physics,
    async startA(yaml) {
      if (g.a) await g.a.stop()
      writeConfig(aDir, yaml)
      g.a = await new Server(aDir, A_V, A_PORT).start()
      return g.a
    },
    n: 0,
    /** A new bot on A runs /wayport. Resolves with the bot once it has been sent, or after the wait. */
    async sendFromA(waitMs = 9000) {
      const name = 'pass' + (++g.n)
      const p = await bot(name, { port: A_PORT, physics })
      g.a.send(`op ${name}`)
      await sleep(800)
      p.chat('/wayport')
      const end = Date.now() + waitMs
      while (Date.now() < end && p.transfers.length === 0 && !said(p, /closed right now/)) await sleep(100)
      return p
    },
    /** Connects to B as a transferred player carrying the sender's cookies. */
    async arriveAtB(p, cookies = p.cookies) {
      const from = b.log.length
      const name = p.username
      p.quit()
      await sleep(500)
      let arrived = false, err = ''
      try {
        const t = await bot(name, { port: B_PORT, transferred: true, physics, cookies })
        arrived = true
        t.quit()
      } catch (e) { err = e.message }
      await sleep(500)
      return { arrived, err, log: b.since(from).join(' | ') }
    },
    passCookie: p => p.cookies.get('waystation:pass'),
    noKeyInLog: server => !server.log.some(l => l.includes(KEY.toString('hex')) || l.includes(KEY.toString('base64'))),
  }
  return g
}
