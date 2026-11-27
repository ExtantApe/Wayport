// Walk-in portal tests for Wayport (D283 and the owner's "we don't want them to use commands in game"), with bots and
// two throwaway Paper servers on 127.0.0.1: A runs Wayport (25740), B runs the released Waystation with its arrival
// guard on (25741), with the same made-up key. See guarded.mjs.
//
// On Paper 26.1.2 and 26.2 a bot walks into the portal. On 26.3 a bot can't move by itself (see harness.mjs), so it is
// teleported into the portal's space with /tp instead, and it stands still there the same way.
//
// WAYPORT_SOURCE=26.1.2|26.2|26.3 (default 26.3), WAYPORT_DEST (default 26.3), WAYPORT_TEST_WAYSTATION_JAR=<jar>,
// WAYPORT_TEST_JARS, WAYPORT_TEST_EULA=accept, WAYPORT_TEST_JAVA=<java 25>:  node test/portal.mjs
// WAYPORT_TEST_PORT=<port> moves the two servers to that port and the next one.
import { bot, settle, sleep, said, saidCount, check, summary } from './harness.mjs'
import { guardedPair, A_PORT } from './guarded.mjs'
import { unlinkSync, readFileSync, existsSync } from 'node:fs'
import path from 'node:path'

const g = await guardedPair()
const { A_V, aDir, keyA, KEY, putKey, config, b } = g
const WALKS = A_V !== '26.3'
const GROUND = -60 // a flat world: feet height of someone standing on it
const TRAVEL = /Traveling to Test Destination in 3 seconds/
const NOT_OPEN = /This portal isn't open to you yet/
const T_AFTER = 3000 + 3500 + 2000 // countdown, then the status check, then slack

let a = await g.startA(config({ extra: 'portals: {particles: true}\n' }))
const NAMES = ['builder', 'visitor', 'walker', 'mid']

async function player(name, { op = false, x = 0.5, z = 0.5, yaw = 0, pitch = 0 } = {}) {
  const p = await bot(name, { port: A_PORT, physics: WALKS })
  if (op) a.send(`op ${name}`)
  a.send(`tp ${name} ${x} ${GROUND} ${z} ${yaw} ${pitch}`)
  await sleep(1000)
  await settle(p)
  p.chat_log.length = 0
  return p
}
const waitFor = async (fn, ms) => { const end = Date.now() + ms; while (Date.now() < end) { if (fn()) return true; await sleep(100) } return fn() }
/** Server-side yes or no: is there a portal entity standing? */
const standing = async () => (await a.ask('execute if entity @e[tag=wayport-portal]', 900)).some(l => /Test passed/.test(l))
/** The bot goes into the portal's space: walking where it can, a teleport where it can't. */
async function stepIn(p, x, z) {
  if (WALKS) {
    p.setControlState('forward', true)
    await waitFor(() => Math.abs(p.entity.position.z - z) < 0.6, 6000)
    p.setControlState('forward', false)
  } else {
    a.send(`tp ${p.username} ${x} ${GROUND} ${z}`)
  }
}
async function stepOut(p) {
  a.send(`tp ${p.username} 0.5 ${GROUND} -6.5 0 0`)
  await sleep(1200)
  if (WALKS) await settle(p)
}

// An admin places a portal by looking at the ground.
let spot
{
  const p = await player('builder', { op: true, pitch: 45 })
  check('the admin command isn\'t something the players see (op sees it)', p.commands.has('wayport'))
  p.chat('/wayport place')
  await waitFor(() => said(p, /Portal \d+ placed/), 3000)
  const m = p.chat_log.join(' ').match(/Portal (\d+) placed at (-?\d+) (-?\d+) (-?\d+), facing (\w+)/)
  check('/wayport place stands a portal where the admin looks, facing them', !!m && m[5] === 'north', p.chat_log.join(' | '))
  spot = m ? { x: Number(m[2]) + 0.5, y: Number(m[3]), z: Number(m[4]) + 0.5 } : { x: 0.5, y: GROUND, z: 2.5 }
  check('the portal is standing as display entities', await standing())
  const air = (await a.ask(`execute if block ${Math.floor(spot.x)} ${spot.y} ${Math.floor(spot.z)} minecraft:air`, 900)).some(l => /Test passed/.test(l))
  check('it changed no block: the space where it stands is still air', air)
  const label = (await a.ask('execute if entity @e[type=minecraft:text_display,tag=wayport-portal]', 900)).some(l => /Test passed/.test(l))
  check('it has a label above it', label)
  p.chat('/wayport list'); await sleep(800)
  check('/wayport list shows it', said(p, /Portal 1: -?\d+ -?\d+ -?\d+, facing north/), p.chat_log.join(' | '))
  check('portals.yml is saved', existsSync(path.join(aDir, 'plugins/Wayport/portals.yml')))
  p.quit()
}

// Someone without wayport.use sees it and is told, kindly, that it isn't open to them.
{
  const p = await player('visitor')
  check('a player without permission doesn\'t see the admin command', !p.commands.has('wayport'))
  p.chat('/wayport place'); await sleep(800)
  check('and can\'t place a portal', !said(p, /placed/) && await standing())
  await stepIn(p, spot.x, spot.z)
  await sleep(T_AFTER)
  check('stepping in gives them a plain line that it isn\'t open to them', saidCount(p, NOT_OPEN) === 1, p.chat_log.join(' | '))
  check('and nothing else happens: no countdown, no transfer', !said(p, TRAVEL) && p.transfers.length === 0, p.chat_log.join(' | '))
  check('no message names another player', !p.chat_log.some(m => NAMES.some(n => n !== 'visitor' && m.includes(n))))
  p.quit()
}

// Walking in and standing still: a countdown in the portal's own words. Damage cancels it, and it doesn't start again until they step out.
{
  const p = await player('walker', { op: true })
  await stepIn(p, spot.x, spot.z)
  check('standing still in the portal starts the countdown', await waitFor(() => said(p, TRAVEL), 4000), p.chat_log.join(' | '))
  check('no command is mentioned', !p.chat_log.some(m => /\/wayport/.test(m)))
  await sleep(1000)
  a.send('damage walker 1')
  await waitFor(() => said(p, /Canceled: you took damage/), 3000)
  check('damage cancels it, and says to step out and back in', said(p, /Step out of the portal, then back in/), p.chat_log.join(' | '))
  await sleep(T_AFTER)
  check('it does not start again while they stay in', saidCount(p, TRAVEL) === 1 && p.transfers.length === 0, `${saidCount(p, TRAVEL)} starts`)
  await stepOut(p)
  await stepIn(p, spot.x, spot.z)
  check('after stepping out and back in it starts again', await waitFor(() => saidCount(p, TRAVEL) === 2, 4000))
  await waitFor(() => p.transfers.length > 0, T_AFTER)
  const c = g.passCookie(p)
  check('then Wayport stores the pass and transfers', p.transfers.length === 1 && !!c && c.length === 1 + 16 + 2 + 'arrival-test'.length + 8 + 8 + 16 + 32, `${p.transfers.length} transfers`)
  const r = await g.arriveAtB(p)
  check('with the pass the bot arrives on B through the portal', r.arrived && !/Refused/.test(r.log), r.err + ' ' + r.log)
}

// A portal survives a restart.
{
  a = await g.startA(config())
  check('after a restart the portal is loaded', a.log.some(l => /\[Wayport\] 1 portal loaded/.test(l)))
  const p = await player('walker', { op: true }) // the portal is rebuilt when its chunk loads, so someone has to be near
  await sleep(1500)
  check('and standing again once its chunk is loaded', await standing())
  await stepIn(p, spot.x, spot.z)
  await waitFor(() => p.transfers.length > 0, T_AFTER + 2000)
  check('and still sends a player, pass and all', p.transfers.length === 1 && !!g.passCookie(p), p.chat_log.join(' | '))
  const r = await g.arriveAtB(p)
  check('who arrives on B', r.arrived, r.err + ' ' + r.log)
}

// Fail closed through a portal: the key goes missing.
{
  unlinkSync(keyA)
  const p = await player('mid', { op: true })
  await stepIn(p, spot.x, spot.z)
  await sleep(T_AFTER)
  check('with the key missing the portal is closed: told so, no countdown, no transfer', said(p, /is closed right now/) && !said(p, TRAVEL) && p.transfers.length === 0, p.chat_log.join(' | '))
  check('and the reason is logged for admins', a.log.some(l => /Refused to send a player: .*transfer\.key is missing/.test(l)))
  p.quit()
  putKey(keyA, KEY)
}

// An admin removes it.
{
  const p = await player('builder', { op: true, x: spot.x, z: spot.z - 2 })
  p.chat('/wayport remove'); await sleep(1000)
  check('/wayport remove takes the nearest one away', said(p, /Portal 1 at .* removed/), p.chat_log.join(' | '))
  check('its entities are gone', !(await standing()))
  check('and it is gone from portals.yml', !/id: '?1'?/.test(readFileSync(path.join(aDir, 'plugins/Wayport/portals.yml'), 'utf8')))
  await stepIn(p, spot.x, spot.z)
  await sleep(T_AFTER)
  check('standing where it was does nothing', !said(p, TRAVEL) && p.transfers.length === 0)
  p.chat('/wayport remove'); await sleep(800)
  check('removing again says there is none near', said(p, /No portal within 8 blocks/))
  p.quit()
}
check('nothing is left standing at the end', !(await standing()))
const errs = a.errors().filter(l => !/Refused to send|The destination needs a pass/.test(l))
check('no unexpected Wayport errors', errs.length === 0, errs.slice(0, 3).join(' | '))
check('the key never appears in either log', g.noKeyInLog(a) && g.noKeyInLog(b))
await a.stop(); await b.stop()
summary()
process.exit()
