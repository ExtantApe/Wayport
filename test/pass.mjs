// Arrival pass tests for Wayport (D283), with bots and two throwaway Paper servers on 127.0.0.1.
//
// A runs Wayport (25740). B runs the released Waystation with its arrival guard on (25741), using the same made-up
// key. A bot is sent by Wayport, records the transfer packet and the cookie Wayport stored, then connects to B the
// way a client does after a transfer, answering B's cookie request with that cookie.
//
// WAYPORT_SOURCE=26.1.2|26.2|26.3 picks A's version (default 26.3). WAYPORT_DEST picks B's (default 26.3).
// WAYPORT_TEST_WAYSTATION_JAR=<Waystation jar>. Also needs the variables acceptance.mjs does:
// WAYPORT_TEST_JARS=<folder> WAYPORT_TEST_EULA=accept WAYPORT_TEST_JAVA=<java 25> node test/pass.mjs
import { JAR, freshServer, writeConfig, Server, bot, sleep, said, check, summary, BASE } from './harness.mjs'
import { copyFileSync, mkdirSync, writeFileSync, chmodSync, existsSync, unlinkSync, readFileSync } from 'node:fs'
import { randomBytes } from 'node:crypto'
import path from 'node:path'

const A_PORT = 25740, B_PORT = 25741
const A_V = process.env.WAYPORT_SOURCE ?? '26.3', B_V = process.env.WAYPORT_DEST ?? '26.3'
const WS_JAR = process.env.WAYPORT_TEST_WAYSTATION_JAR
if (!WS_JAR || !existsSync(WS_JAR)) throw new Error('Set WAYPORT_TEST_WAYSTATION_JAR to a Waystation jar')
const GUARD_NAME = 'arrival-test'
const physics = false // movement is never needed here, and bots stand still on 26.3 anyway

const KEY = randomBytes(48)
const aDir = freshServer('a', { version: A_V, port: A_PORT })
const bDir = freshServer('b', { version: B_V, port: B_PORT })
const keyA = path.join(aDir, 'plugins/Waystation/transfer.key')
const keyB = path.join(bDir, 'plugins/Waystation/transfer.key')
const putKey = (file, bytes, mode = 0o600) => { mkdirSync(path.dirname(file), { recursive: true }); writeFileSync(file, bytes); chmodSync(file, mode) }

const config = ({ pass = `  pass: {server: ${GUARD_NAME}, key-file: Waystation/transfer.key}`, server = GUARD_NAME } = {}) => `
destination:
  name: "<green>Test Destination</green>"
  host: "127.0.0.1"
  port: ${B_PORT}
${pass.replace(GUARD_NAME, server)}
countdown-seconds: 3
sounds: false
`
const noPass = `
destination:
  name: "<green>Test Destination</green>"
  host: "127.0.0.1"
  port: ${B_PORT}
countdown-seconds: 3
sounds: false
`

// B: Waystation with the guard on, and the shared key.
putKey(keyB, KEY)
putKey(keyA, KEY)
copyFileSync(WS_JAR, path.join(bDir, 'plugins/Waystation.jar'))
// Let Waystation write its own default config on a first start, then turn the guard on in it.
{
  const first = await new Server(bDir, B_V, B_PORT).start()
  await first.stop()
  const cfg = path.join(bDir, 'plugins/Waystation/config.yml')
  const text = readFileSync(cfg, 'utf8')
  const edited = text.replace(/^arrival-guard:\n  enabled: false\n  # [^\n]*\n  name: ""/m, `arrival-guard:\n  enabled: true\n  # test\n  name: "${GUARD_NAME}"`)
  if (edited === text) throw new Error('Waystation\'s default config no longer has the arrival-guard section this test edits')
  writeFileSync(cfg, edited)
}
const b = await new Server(bDir, B_V, B_PORT).start()
if (process.env.PASS_DEBUG) console.log(b.log.filter(l => /Waystation/.test(l)).join('\n'))
check('B starts with the arrival guard on', b.log.some(l => /Arrival guard on: only players coming through a fargate to "arrival-test"/.test(l)), b.log.filter(l => /Waystation/.test(l)).slice(0, 4).join(' | '))

copyFileSync(JAR, path.join(aDir, 'plugins/Wayport.jar'))
let a = null
async function startA(yaml) {
  if (a) await a.stop()
  writeConfig(aDir, yaml)
  a = await new Server(aDir, A_V, A_PORT).start()
}

if (process.env.PASS_DEBUG) process.on('exit', () => console.log((a?.log ?? []).filter(l => /Wayport|ERROR|WARN/.test(l)).join('\n')))
let n = 0
/** A new bot on A runs /wayport. Resolves with the bot once it has been sent, or after the wait. */
async function sendFromA(waitMs = 9000) {
  const name = 'pass' + (++n)
  const p = await bot(name, { port: A_PORT, physics })
  a.send(`op ${name}`)
  await sleep(800)
  p.chat('/wayport')
  const end = Date.now() + waitMs
  while (Date.now() < end && p.transfers.length === 0 && !said(p, /closed right now/)) await sleep(100)
  return p
}
/** Connects to B as a transferred player carrying the sender's cookies. */
async function arriveAtB(p, cookies = p.cookies) {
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
}
const passCookie = p => p.cookies.get('waystation:pass')
const noKeyInLog = server => !server.log.some(l => l.includes(KEY.toString('hex')) || l.includes(KEY.toString('base64')))

// 1. A pass section and a good key: the bot arrives.
await startA(config())
check('A says it sends players with a pass', a.log.some(l => /\[Wayport\] Players are sent with a pass for "arrival-test"/.test(l)))
{
  const p = await sendFromA()
  const c = passCookie(p)
  check('Wayport stores a pass cookie, then transfers', p.transfers.length === 1 && c && c.length === 1 + 16 + 2 + GUARD_NAME.length + 8 + 8 + 16 + 32, `${p.transfers.length} transfer, cookie ${c?.length} bytes`)
  const copy = new Map([['waystation:pass', Buffer.from(c)]])
  const r = await arriveAtB(p)
  check('with the pass the bot arrives on B', r.arrived && !/Refused/.test(r.log), r.err + ' ' + r.log)
  const again = await arriveAtB({ username: 'pass1', quit() {} }, copy)
  check('the same pass used a second time is refused by B', !again.arrived && /pass already used/.test(again.log), again.err + ' ' + again.log)
}
// 2. Keys that can't be used close the way, with no countdown and no transfer.
const closedBehaviors = async (label, setup, undo, logRe) => {
  setup()
  const from = a.log.length
  const p = await sendFromA(4000)
  await sleep(500)
  check(`${label}: the player is told the way is closed, with no countdown`, said(p, /The way to Test Destination is closed right now/) && !said(p, /Returning to/) && p.transfers.length === 0, p.chat_log.join(' | '))
  check(`${label}: the reason is logged for admins`, a.since(from).some(l => logRe.test(l)), a.since(from).filter(l => /Wayport/.test(l)).join(' | '))
  p.quit(); await sleep(300)
  undo()
}
await closedBehaviors('missing key', () => unlinkSync(keyA), () => putKey(keyA, KEY), /Refused to send .*transfer\.key is missing/)
await closedBehaviors('short key', () => putKey(keyA, randomBytes(31)), () => putKey(keyA, KEY), /transfer\.key holds 31 bytes/)
await closedBehaviors('key readable by others', () => putKey(keyA, KEY, 0o644), () => putKey(keyA, KEY), /transfer\.key can be read or run by others/)
// 3. The key goes away during the countdown: nothing is sent.
{
  const p = await bot('pass-mid', { port: A_PORT, physics })
  a.send('op pass-mid'); await sleep(800)
  p.chat('/wayport'); await sleep(1200)
  unlinkSync(keyA)
  await sleep(4500)
  check('a key removed mid-countdown stops the transfer and tells the player', p.transfers.length === 0 && said(p, /is closed right now/), p.chat_log.join(' | '))
  p.quit(); putKey(keyA, KEY); await sleep(300)
}
// 4. A key that doesn't match B's: B refuses it.
{
  putKey(keyA, randomBytes(48))
  const p = await sendFromA()
  const r = await arriveAtB(p)
  check('a pass signed with a different key is refused by B', p.transfers.length === 1 && !r.arrived && /pass bad signature/.test(r.log), r.err + ' ' + r.log)
  putKey(keyA, KEY)
}
check('the key never appears in A\'s log', noKeyInLog(a))

// 5. A pass for another server name is refused by B.
await startA(config({ server: 'some-other-server' }))
{
  const p = await sendFromA()
  const r = await arriveAtB(p)
  check('a pass made for another server name is refused by B', p.transfers.length === 1 && !r.arrived && /pass wrong server/.test(r.log), r.err + ' ' + r.log)
}
// 6. No pass section: today's behavior, and B refuses the bot.
await startA(noPass)
check('with no pass section A starts without mentioning a pass', !a.log.some(l => /pass/i.test(l) && /Wayport/.test(l)))
{
  const p = await sendFromA()
  check('with no pass section nothing is stored and the transfer still happens', p.transfers.length === 1 && !passCookie(p))
  const r = await arriveAtB(p)
  check('with no pass section B refuses the bot', !r.arrived && /Refused .* at arrival/.test(r.log), r.err + ' ' + r.log)
}
// 7. A pass section with the key missing at startup.
unlinkSync(keyA)
await startA(config())
check('a missing key at startup is logged as severe', a.log.some(l => /SEVERE|\[Wayport\].*The destination needs a pass, but transfer\.key is missing/.test(l)), a.log.filter(l => /Wayport/.test(l)).join(' | '))
{
  const p = await sendFromA(4000)
  check('and A refuses to start a countdown', said(p, /closed right now/) && p.transfers.length === 0, p.chat_log.join(' | '))
  p.quit()
}
check('the key never appears in either log', noKeyInLog(a) && noKeyInLog(b))
const errs = a.errors().filter(l => !/Refused to send|The destination needs a pass/.test(l))
check('no unexpected Wayport errors', errs.length === 0, errs.slice(0, 3).join(' | '))
await a.stop(); await b.stop()
summary()
process.exit()
