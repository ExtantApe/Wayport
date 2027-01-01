// API tests for Wayport (D301): another plugin sends a player through Wayport with that player's own rights.
// One throwaway Paper server on 127.0.0.1:25745 runs Wayport and the test-only ApiCaller plugin (test/caller), which
// makes one API call per console command and logs the answer. The console holds every right, so each refusal below
// proves the answer came from the player. Wayport sends players back to the same server, and a fake status responder
// on 127.0.0.1:25746 stands in for the destination's server list ping.
//
// Bots stand still throughout (they can't move on 26.3, see harness.mjs), which is all these checks need.
// Build first with ./gradlew clean build callerJar, then:
// WAYPORT_SOURCE=26.1.2|26.2|26.3 (default 26.3) WAYPORT_TEST_JARS=<folder> WAYPORT_TEST_EULA=accept
// WAYPORT_TEST_JAVA=<java 25> node test/api.mjs
// WAYPORT_TEST_PORT=<port> moves the server to that port and the fake responder to the next one.
import { JAR, freshServer, writeConfig, Server, FakeStatus, bot, sleep, said, saidCount, check, summary, BASE } from './harness.mjs'
import { copyFileSync, existsSync } from 'node:fs'
import path from 'node:path'

// WAYPORT_TEST_PORT moves both: the server takes that port and the fake status responder the next one.
const PORT = Number(process.env.WAYPORT_TEST_PORT ?? 25745), FAKE_PORT = PORT + 1
if (!Number.isInteger(PORT) || PORT < 1024 || PORT > 65534) throw new Error('WAYPORT_TEST_PORT must be a port from 1024 to 65534')
const V = process.env.WAYPORT_SOURCE ?? '26.3'
if (!['26.1.2', '26.2', '26.3'].includes(V)) throw new Error('WAYPORT_SOURCE must be 26.1.2, 26.2 or 26.3')
const CALLER = new URL('../build/test-caller/ApiCaller.jar', import.meta.url).pathname
if (!existsSync(CALLER)) throw new Error('Run ./gradlew callerJar first')

const config = ({ host = '127.0.0.1', pass = '' } = {}) => `
destination:
  name: "<green>Test Destination</green>"
  host: "${host}"
  port: ${PORT}
  check-port: ${FAKE_PORT}
${pass}
countdown-seconds: 3
sounds: false
`
const TRAVEL = /Traveling to Test Destination in 3s/
const AFTER = 3000 + 3500 + 1500 // a countdown, the status check, and slack: any transfer started now has happened
const NAMES = ['opal', 'kid', 'guest', 'lapsed', 'midway', 'late', 'shut', 'early']

console.log(`Test server in ${BASE}: Wayport's API on Paper ${V}`)
const dir = freshServer('api', { version: V, port: PORT, plugins: [CALLER] })
copyFileSync(JAR, path.join(dir, 'plugins/Wayport.jar'))
const fake = await new FakeStatus(FAKE_PORT).start()
let s

async function boot(yaml) {
  if (s) await s.stop()
  writeConfig(dir, yaml)
  s = await new Server(dir, V, PORT).start()
}
/** One API call from the console. Returns the caller plugin's answer line, without its prefix. */
async function api(what, who = '') {
  const from = s.log.length
  s.send(`apitest ${what} ${who}`.trim())
  const end = Date.now() + 5000
  while (Date.now() < end) {
    const hit = s.since(from).find(l => l.includes(`APITEST ${what}`))
    if (hit) return hit.slice(hit.indexOf('APITEST') + 8)
    await sleep(50)
  }
  return 'no answer'
}
let seat = 0
async function player(name, { op = false } = {}) {
  const p = await bot(name, { port: PORT, physics: false })
  if (op) s.send(`op ${name}`)
  s.send(`tp ${name} ${0.5 + 3 * seat++} -60 0.5`)
  await sleep(1200)
  p.chat_log.length = 0; p.bar_log.length = 0
  return p
}
const quiet = p => p.chat_log.length === 0 && p.bar_log.length === 0
const sentHome = p => p.transfers.length === 1 && p.transfers[0].host === '127.0.0.1' && p.transfers[0].port === PORT
/** Wayport's own log lines must never name a player or give the destination's address. */
function checkLogPrivacy(where) {
  const lines = s.log.filter(l => /\[Wayport\]/.test(l))
  const named = lines.filter(l => NAMES.some(n => new RegExp(`\\b${n}\\b`).test(l)))
  const addressed = lines.filter(l => /127\.0\.0\.1|25745|25746/.test(l))
  check(`Wayport's log on ${where} names no player`, lines.length > 0 && named.length === 0, named.slice(0, 2).join(' | '))
  check(`and gives no destination address`, addressed.length === 0, addressed.slice(0, 2).join(' | '))
}
const waitFor = async (fn, ms) => { const end = Date.now() + ms; while (Date.now() < end) { if (fn()) return true; await sleep(100) } return fn() }

// ---------- A set-up server ----------
await boot(config())
check('the API is registered as version 1', await api('version') === 'version 1', await api('version'))

// The safety rule first: a player without wayport.use gets nothing, whoever asks for them.
{
  const p = await player('kid')
  check('a player without wayport.use is NO_PERMISSION', await api('access', 'kid') === 'access kid NO_PERMISSION mayUse=false', await api('access', 'kid'))
  check('found by name, without linking against Wayport, the answer is the same', await api('reflect', 'kid') === 'reflect kid by Wayport version 1 mayUse=false', await api('reflect', 'kid'))
  check('sending them is refused, though the console asked', await api('send', 'kid') === 'send kid NO_PERMISSION', await api('send', 'kid'))
  await sleep(AFTER)
  check('they are told nothing at all: no chat, no action bar', quiet(p), [...p.chat_log, ...p.bar_log].join(' | '))
  check('and are not transferred', p.transfers.length === 0)
  p.quit()
}

// The positive control: an op holds wayport.use by default.
{
  const p = await player('opal', { op: true })
  check('a player with wayport.use is ALLOWED', await api('access', 'opal') === 'access opal ALLOWED mayUse=true', await api('access', 'opal'))
  check('found by name, mayUse is true', await api('reflect', 'opal') === 'reflect opal by Wayport version 1 mayUse=true')
  check('asking changes nothing and says nothing', quiet(p), [...p.chat_log, ...p.bar_log].join(' | '))
  check('sending them starts a countdown', await api('send', 'opal') === 'send opal STARTED')
  check('in the portal\'s wording', await waitFor(() => said(p, TRAVEL), 2000), p.chat_log.join(' | '))
  check('a second send while it runs is ALREADY_COUNTING', await api('send', 'opal') === 'send opal ALREADY_COUNTING')
  await waitFor(() => p.transfers.length > 0, AFTER)
  check('they are transferred once, to the configured destination', sentHome(p) && saidCount(p, TRAVEL) === 1, `${p.transfers.length} transfers`)
  check('no message names a command or another player', !p.chat_log.some(m => /\/wayport/.test(m) || NAMES.some(n => n !== 'opal' && m.includes(n))), p.chat_log.join(' | '))
  p.quit()
}

// wayport.use alone, no op and no wayport.admin: the kind of player a gate is for.
{
  const p = await player('guest')
  const g = await api('grant', 'guest')
  check('a player is given wayport.use and nothing else', g === 'grant guest use=true admin=false op=false', g)
  await sleep(800)
  check('they still can\'t see the admin command', !p.commands.has('wayport'))
  check('and are ALLOWED', await api('access', 'guest') === 'access guest ALLOWED mayUse=true')
  check('sending them starts a countdown', await api('send', 'guest') === 'send guest STARTED' && await waitFor(() => said(p, TRAVEL), 2000))
  await sleep(800)
  s.send('damage guest 1')
  check('damage cancels it, as at a portal', await waitFor(() => said(p, /Canceled: took damage/), 3000), p.chat_log.join(' | '))
  await sleep(AFTER)
  check('and it does not restart or transfer by itself', saidCount(p, TRAVEL) === 1 && p.transfers.length === 0)
  check('a new send starts it again', await api('send', 'guest') === 'send guest STARTED')
  await waitFor(() => p.transfers.length > 0, AFTER)
  check('and this time they are transferred', sentHome(p))
  p.quit()
}

// A permission taken away after the caller looked: send asks again.
{
  const p = await player('lapsed')
  await api('grant', 'lapsed')
  check('allowed while they hold the permission', await api('access', 'lapsed') === 'access lapsed ALLOWED mayUse=true')
  check('the permission is taken away', await api('revoke', 'lapsed') === 'revoke lapsed use=false')
  p.chat_log.length = 0; p.bar_log.length = 0
  check('send checks again and refuses', await api('send', 'lapsed') === 'send lapsed NO_PERMISSION')
  await sleep(AFTER)
  check('silently, with no transfer', quiet(p) && p.transfers.length === 0, [...p.chat_log, ...p.bar_log].join(' | '))
  check('off the main thread the API refuses to answer', await api('offthread', 'lapsed') === 'offthread lapsed refused')
  p.quit()
}

// A permission taken away while the countdown runs: at zero Wayport asks again, and the player stays.
{
  const p = await player('midway')
  await api('grant', 'midway')
  check('a countdown starts for a player who holds the permission', await api('send', 'midway') === 'send midway STARTED' && await waitFor(() => said(p, TRAVEL), 2000))
  await sleep(1000)
  check('the permission is taken away mid-countdown', await api('revoke', 'midway') === 'revoke midway use=false')
  await sleep(AFTER)
  check('at zero they are not transferred', p.transfers.length === 0, `${p.transfers.length} transfers`)
  check('and are told the way isn\'t open to them any more, with nothing changed', said(p, /is closed to you/) && said(p, /Nothing changed/), p.chat_log.join(' | '))
  check('given it back, a new send goes through (the control)', await api('grant', 'midway') === 'grant midway use=true admin=false op=false' && await api('send', 'midway') === 'send midway STARTED' && await waitFor(() => p.transfers.length === 1, AFTER))
  p.quit()
}

// The destination is down: the player stays and is told.
{
  await fake.stop()
  const p = await player('late', { op: true })
  check('with the destination down a send still starts', await api('send', 'late') === 'send late STARTED')
  check('then the player is told it isn\'t reachable', await waitFor(() => said(p, /is unreachable/), 6000) && said(p, /Nothing changed/), p.chat_log.join(' | '))
  await sleep(AFTER)
  check('and is not transferred', p.transfers.length === 0)
  p.quit()
  await fake.start()
}
check('no Wayport errors on the set-up server', s.errors().length === 0, s.errors().slice(0, 3).join(' | '))
check('Wayport logged each trip', s.log.filter(l => /\[Wayport\] Sending a player to the destination/.test(l)).length >= 3)
checkLogPrivacy('the set-up server')

// ---------- A destination that needs a pass, with no key ----------
await boot(config({ pass: '  pass: {server: arrival-test, key-file: Waystation/transfer.key}' }))
{
  const p = await player('shut', { op: true })
  check('with the pass key missing the player is still ALLOWED to ask', await api('access', 'shut') === 'access shut ALLOWED mayUse=true')
  check('but send answers CLOSED', await api('send', 'shut') === 'send shut CLOSED')
  await sleep(AFTER)
  check('the player is told the way is closed, with no countdown and no transfer', said(p, /is closed\. Nothing changed/) && !said(p, TRAVEL) && p.transfers.length === 0, p.chat_log.join(' | '))
  check('and the reason is logged for admins', s.log.some(l => /Refused to send a player: .*transfer\.key is missing/.test(l)))
  p.quit()
}
checkLogPrivacy('the server with the key missing')

// ---------- Not set up ----------
await boot(config({ host: '' }))
{
  const p = await player('early', { op: true })
  check('with no destination the API is still there', await api('version') === 'version 1')
  check('and even an op is NOT_SET_UP', await api('access', 'early') === 'access early NOT_SET_UP mayUse=false', await api('access', 'early'))
  check('send is refused', await api('send', 'early') === 'send early NOT_SET_UP')
  await sleep(AFTER)
  check('silently, with no transfer', quiet(p) && p.transfers.length === 0, [...p.chat_log, ...p.bar_log].join(' | '))
  p.quit()
}
const errs = s.errors().filter(l => !/Refused to send|The destination needs a pass/.test(l))
check('no unexpected Wayport errors', errs.length === 0, errs.slice(0, 3).join(' | '))
await s.stop(); await fake.stop()
summary()
process.exit()
