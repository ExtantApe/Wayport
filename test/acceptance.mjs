// Acceptance tests for ReturnGate, with bots on one throwaway Paper 26.3 server on 127.0.0.1:25617.
// RETURNGATE_SOURCE=26.2 or 26.1.2 runs it on that version instead.
//
// One server: ReturnGate sends players back to the same server, and a fake status responder on
// 127.0.0.1:25628 stands in for the destination's server list ping, so it can be made to look up or down.
// RETURNGATE_TWO_SERVERS=1 runs a real destination as well, on 127.0.0.1:25618: 26.2, or 26.3 when
// ReturnGate runs on an older version. That proves a transfer between versions, but runs two servers at once.
//
// Servers run ViaVersion and ViaBackwards. Bots speak 1.21.11 and reach the servers through Via.
// A bot can't follow a transfer by itself, so it records the transfer packet and reconnects the way a
// client does after one (handshake intent 3).
//
// RETURNGATE_TEST_JARS=<folder> RETURNGATE_TEST_EULA=accept RETURNGATE_TEST_JAVA=<java 25> node test/acceptance.mjs
import { JAR, freshServer, writeConfig, setProperty, Server, FakeStatus, bot, settle, sleep, said, saidCount, check, summary, BASE } from './harness.mjs'
import path from 'node:path'

const SRC_PORT = 25617, DEST_PORT = 25618, FAKE_PORT = 25628
const TWO = process.env.RETURNGATE_TWO_SERVERS === '1'
const TRANSFER_PORT = TWO ? DEST_PORT : SRC_PORT
const SRC_V = process.env.RETURNGATE_SOURCE ?? '26.3', DEST_V = SRC_V === '26.3' ? '26.2' : '26.3'
if (!['26.1.2', '26.2', '26.3'].includes(SRC_V)) throw new Error('RETURNGATE_SOURCE must be 26.1.2, 26.2 or 26.3')
// See bot() in harness.mjs. On 26.3, behind ViaVersion 5.12.2, a 1.21.11 bot's movement packets are
// accepted but never applied, so there the bots stand still and movement comes from a piston instead.
const physicsOn = port => (port === SRC_PORT ? SRC_V : DEST_V) !== '26.3'
const PHYS = physicsOn(SRC_PORT)
/** Pushes the bot one block east with a piston: the server moves the player, not the client. */
const pistonPush = b => {
  const p = b.entity.position.floored()
  src.send(`setblock ${p.x - 1} ${p.y} ${p.z} minecraft:piston[facing=east]`)
  src.send(`setblock ${p.x - 2} ${p.y} ${p.z} minecraft:redstone_block`)
}
const NAME = '<green>Test Destination</green>'
const config = ({ host = '127.0.0.1', port = TRANSFER_PORT, name = 'returngate', aliases = [] } = {}) => `
destination:
  name: "${NAME}"
  host: "${host}"
  port: ${port}
${!TWO && host === '127.0.0.1' && port === TRANSFER_PORT ? `  check-port: ${FAKE_PORT}` : ''}
command:
  name: ${name}
  aliases: [${aliases.join(', ')}]
countdown-seconds: 5
`
const STARTED = /Returning to Test Destination in 5 seconds/
const OFFLINE = /Test Destination isn't reachable right now/
const transferredTo = (b, port) => b.transfers.length === 1 && b.transfers[0].host === '127.0.0.1' && b.transfers[0].port === port
const T = { countdown: 5000, check: 3000 }
const AFTER = T.countdown + T.check + 1500 // long enough for any countdown started now to have finished

console.log(`Test servers in ${BASE}: ReturnGate on ${SRC_V}, destination ${TWO ? DEST_V : 'the same server, with a fake status check'}, bot physics ${PHYS ? 'on' : 'off'}`)
let x = 0 // each bot gets its own spot, far enough from the others that nobody pushes anybody
async function player(name, { op = true, port = SRC_PORT, server = src } = {}) {
  const b = await bot(name, { port, physics: physicsOn(port) })
  if (op) server.send(`op ${name}`)
  x += 12
  server.send(`tp ${name} ${x}.5 ${Math.floor(b.entity.position.y)} 0.5 0 0`)
  await sleep(800)
  await settle(b)
  b.chat_log.length = 0
  return b
}
async function start(b, cmd = '/returngate') {
  b.chat(cmd)
  const end = Date.now() + 3000
  while (Date.now() < end && !said(b, STARTED)) await sleep(50)
  return said(b, STARTED)
}
async function waitFor(fn, ms) {
  const end = Date.now() + ms
  while (Date.now() < end) { if (fn()) return true; await sleep(50) }
  return fn()
}
const blockPos = b => b.entity.position.floored()

// --- Baseline: the commands an op sees with no ReturnGate installed --------------------------------
const srcDir = freshServer('source', { version: SRC_V, port: SRC_PORT })
const destDir = TWO ? freshServer('destination', { version: DEST_V, port: DEST_PORT }) : null
const startDest = () => (TWO ? new Server(destDir, DEST_V, DEST_PORT) : new FakeStatus(FAKE_PORT)).start()
let src = await new Server(srcDir, SRC_V, SRC_PORT).start()
let probe = await player('probe')
await sleep(1000)
const baseline = new Set(probe.commands)
probe.quit(); await sleep(500)
await src.stop()

// --- With ReturnGate ------------------------------------------------------------------------------
writeConfig(srcDir, config())
const { copyFileSync } = await import('node:fs')
copyFileSync(JAR, path.join(srcDir, 'plugins/ReturnGate.jar'))
src = await new Server(srcDir, SRC_V, SRC_PORT).start()
let dest = await startDest()
check('ReturnGate loads on Paper ' + SRC_V, src.log.some(l => new RegExp(`\\[ReturnGate\\] Command /returngate sends players to 127\\.0\\.0\\.1:${TRANSFER_PORT}`).test(l)))

probe = await player('probe')
await sleep(1000)
const added = [...probe.commands].filter(c => !baseline.has(c)).sort()
check('adds only its one command (and its namespaced form)', JSON.stringify(added) === JSON.stringify(['returngate', 'returngate:returngate']), added.join(', '))
probe.quit()

// Permission
{
  const b = await player('noperm', { op: false })
  check('a player without returngate.use doesn\'t see the command', !b.commands.has('returngate'))
  b.chat('/returngate')
  await sleep(AFTER)
  check('a player without the permission is refused', !said(b, STARTED) && b.transfers.length === 0, b.chat_log.join(' | '))
  b.quit()
}

// Success, with head turns along the way
{
  const b = await player('turner')
  const ok = await start(b)
  // With physics on, the head turns every 150 ms. On 26.3 the bot can't turn (see the top of this file).
  const turning = PHYS ? setInterval(() => b.look(Math.random() * Math.PI * 2, (Math.random() - 0.5) * 1.5, true), 150) : null
  await waitFor(() => b.transfers.length > 0, AFTER)
  clearInterval(turning)
  check('counts down and sends the transfer packet to the configured host and port', ok && transferredTo(b, TRANSFER_PORT), JSON.stringify(b.transfers))
  if (PHYS) check('repeated head turns don\'t cancel it', !said(b, /cancelled/))
  check('the countdown shows in the action bar', b.bar_log.some(m => /Returning to/.test(m) && /Test Destination/.test(m) && /\b3\b/.test(m)), b.bar_log.slice(-3).join(' | '))
  check('says where it\'s sending you', said(b, /Sending you to Test Destination/))
  const ticks = b.sounds.length
  check('plays a sound each second and when it sends you', ticks >= 6, `${ticks} sounds`)
  b.quit(); await sleep(500)
  let arrived = false, err = ''
  try { const h = await bot('turner', { port: TRANSFER_PORT, transferred: true, physics: physicsOn(TRANSFER_PORT) }); arrived = !!h.entity; h.quit() } catch (e) { err = e.message }
  check(TWO ? `the bot follows the transfer into the ${DEST_V} server` : 'the bot follows the transfer (back into the same server here)', arrived, err)
}

// Moving
{
  const b = await player('walker')
  await start(b)
  await sleep(1200)
  if (PHYS) { b.setControlState('forward', true); await sleep(600); b.setControlState('forward', false) } else pistonPush(b)
  await sleep(AFTER)
  check(PHYS ? 'walking cancels it' : 'being moved a block by a piston cancels it', said(b, /cancelled: you moved/) && b.transfers.length === 0, b.chat_log.join(' | '))
  check('the cancel message says how to try again, with the configured command', said(b, /Stand still and run \/returngate again/))
  b.quit()
}
if (PHYS) {
  const b = await player('jumper')
  await start(b)
  await sleep(1000)
  b.setControlState('jump', true); await sleep(300); b.setControlState('jump', false)
  await sleep(AFTER)
  check('jumping cancels it', said(b, /cancelled: you moved/) && b.transfers.length === 0, b.chat_log.join(' | '))
  b.quit()
}

// Repeating the command
{
  const b = await player('repeater')
  b.chat('/returngate'); await sleep(300); b.chat('/returngate'); await sleep(1500); b.chat('/returngate')
  await sleep(AFTER)
  check('running it again gives one countdown and one transfer',
    saidCount(b, STARTED) === 1 && saidCount(b, /already on your way/) === 2 && b.transfers.length === 1, `${saidCount(b, STARTED)} started, ${b.transfers.length} transfers`)
  b.quit()
}

// Damage
async function damageCase(name, label, act, re = /cancelled: you took damage/) {
  const b = await player(name)
  await start(b)
  await sleep(800)
  await act(b)
  await sleep(AFTER)
  check(label, re.test(b.chat_log.join('\n')) && b.transfers.length === 0, b.chat_log.join(' | '))
  return b
}
{
  const b = await damageCase('mobbed', 'a mob hitting you cancels it', async b => {
    const p = b.entity.position
    src.send(`summon minecraft:zombie ${p.x + 1.2} ${p.y} ${p.z}`)
  })
  src.send('kill @e[type=minecraft:zombie]'); b.quit()
}
{
  const victim = await player('victim')
  const attacker = await player('attacker')
  src.send(`tp attacker ${victim.entity.position.x + 2} ${victim.entity.position.y} ${victim.entity.position.z}`)
  await sleep(1000); await settle(victim)
  victim.chat_log.length = 0
  await start(victim)
  await sleep(800)
  const target = attacker.nearestEntity(e => e.username === 'victim')
  await attacker.lookAt(target.position.offset(0, 1.5, 0), true)
  attacker.attack(target)
  await sleep(AFTER)
  check('another player hitting you cancels it', said(victim, /cancelled: you took damage/) && victim.transfers.length === 0, victim.chat_log.join(' | '))
  victim.quit(); attacker.quit()
}
;(await damageCase('faller', 'fall damage cancels it (applied with /damage: a real fall needs moving, which cancels first)',
  async () => src.send('damage faller 2 minecraft:fall'))).quit()
{
  const b = await damageCase('burner', 'standing in fire cancels it', async b => {
    const p = blockPos(b)
    src.send(`setblock ${p.x} ${p.y} ${p.z} minecraft:fire`)
  })
  const p = blockPos(b); src.send(`fill ${p.x - 2} ${p.y} ${p.z - 2} ${p.x + 2} ${p.y + 1} ${p.z + 2} minecraft:air replace minecraft:fire`); b.quit()
}
;(await damageCase('poisoned', 'a harmful potion effect (poison) cancels it',
  async () => src.send('effect give poisoned minecraft:poison 10 1'), /cancelled: you (were hit with a harmful effect|took damage)/)).quit()
;(await damageCase('harmed', 'an instant damage potion cancels it',
  async () => src.send('effect give harmed minecraft:instant_damage 1 0'), /cancelled: you (were hit with a harmful effect|took damage)/)).quit()
{
  const b = await player('sped')
  await start(b)
  await sleep(800)
  src.send('effect give sped minecraft:speed 30 1')
  await waitFor(() => b.transfers.length > 0, AFTER)
  check('a helpful effect (speed) doesn\'t cancel it', transferredTo(b, TRANSFER_PORT) && !said(b, /cancelled/), b.chat_log.join(' | '))
  b.quit()
}

// Teleported, killed, logging out
{
  const b = await player('ported')
  await start(b); await sleep(800)
  src.send(`tp ported ${x + 100} ${Math.floor(b.entity.position.y)} 50`)
  await sleep(AFTER)
  check('being teleported cancels it', said(b, /cancelled: you were teleported/) && b.transfers.length === 0, b.chat_log.join(' | '))
  b.quit()
}
{
  const b = await player('killed')
  await start(b); await sleep(800)
  src.send('kill killed')
  await sleep(AFTER)
  check('being killed cancels it, with no later transfer', said(b, /cancelled/) && b.transfers.length === 0, b.chat_log.join(' | '))
  b.quit()
}
{
  const b = await player('leaver')
  await start(b); await sleep(1000)
  b.quit()
  await sleep(AFTER)
  const back = await bot('leaver', { port: SRC_PORT, physics: PHYS })
  await sleep(AFTER)
  check('logging out cancels it: no transfer on rejoining', back.transfers.length === 0 && !src.log.some(l => /Transferring leaver/.test(l)))
  check('and nothing is left stuck: a new countdown starts', await start(back), back.chat_log.join(' | '))
  back.quit()
}

// Console
{
  const out = await src.ask('returngate')
  check('the console is told it\'s for players only', out.some(l => /Only players can use this/.test(l)), out.join(' | '))
}

// Destination down mid-countdown
{
  const b = await player('midway')
  await start(b)
  await sleep(1500) // the first check has passed by now
  await dest.kill9()
  await sleep(AFTER)
  check('the destination going down mid-countdown: says so, no transfer', said(b, OFFLINE) && b.transfers.length === 0, b.chat_log.join(' | '))
  b.quit()
}

// Destination offline, with the player's state compared before and after
const snapshot = b => JSON.stringify({
  pos: b.entity.position.toArray().map(n => n.toFixed(3)),
  health: b.health, food: b.food,
  items: b.inventory.items().map(i => `${i.name}x${i.count}@${i.slot}`).sort(),
  effects: Object.keys(b.entity.effects).sort(),
})
{
  const b = await player('keeper')
  src.send('give keeper minecraft:diamond 5'); src.send('give keeper minecraft:oak_log 12')
  src.send('effect give keeper minecraft:speed 600 0'); src.send('damage keeper 3 minecraft:generic')
  await sleep(2500); await settle(b)
  b.chat_log.length = 0
  const before = snapshot(b)
  const ok = await start(b)
  const fast = await waitFor(() => said(b, OFFLINE), 4000)
  await sleep(AFTER)
  check('destination offline: says so, no transfer', ok && fast && b.transfers.length === 0, b.chat_log.join(' | '))
  check('it says so once', saidCount(b, OFFLINE) === 1)
  check('inventory, position, health and effects are unchanged after a failed attempt', snapshot(b) === before, `${before} -> ${snapshot(b)}`)
  b.quit()
}

// Wrong port, wrong host, and no host at all
async function restartSource(yaml) {
  await src.stop()
  writeConfig(srcDir, yaml)
  src = await new Server(srcDir, SRC_V, SRC_PORT).start()
}
dest = await startDest()
await restartSource(config({ port: 25619 }))
{
  const b = await player('wrongport')
  await start(b); await sleep(AFTER)
  check('a wrong port: says so, no transfer', said(b, OFFLINE) && b.transfers.length === 0, b.chat_log.join(' | '))
  b.quit()
}
await restartSource(config({ host: 'no-such-host.invalid' }))
{
  const b = await player('wronghost')
  await start(b); await sleep(AFTER)
  check('a wrong host: says so, no transfer', said(b, OFFLINE) && b.transfers.length === 0, b.chat_log.join(' | '))
  b.quit()
}
await restartSource(config({ host: '' }))
{
  check('an empty host is logged at startup', src.log.some(l => /\[ReturnGate\] Not set up: destination.host is empty/.test(l)))
  const b = await player('unset')
  b.chat('/returngate'); await sleep(2000)
  check('an empty host: an op is told exactly what to fix', said(b, /ReturnGate isn't set up: destination\.host is empty\. Fix plugins\/ReturnGate\/config\.yml/) && !said(b, STARTED), b.chat_log.join(' | '))
  b.quit()
}

// Other names
await restartSource(config({ name: 'hop', aliases: ['hopback'] }))
{
  const b = await player('renamed')
  await sleep(1000)
  const added = [...b.commands].filter(c => !baseline.has(c)).sort()
  check('the command name and aliases come from config', JSON.stringify(added) === JSON.stringify(['hop', 'hopback', 'returngate:hop', 'returngate:hopback']), added.join(', '))
  const ok = await start(b, '/hopback')
  await waitFor(() => b.transfers.length > 0, AFTER)
  check('an alias works', ok && transferredTo(b, TRANSFER_PORT))
  b.quit()
}
await restartSource(config())

// Reload and restart during a countdown
{
  const b = await player('reloader')
  await start(b); await sleep(1000)
  const out = await src.ask('bukkit:reload confirm', 8000)
  const reloaded = out.some(l => /Reload complete/i.test(l))
  await sleep(AFTER)
  if (reloaded) {
    check('a plugin reload during a countdown cancels it and says so', said(b, /cancelled: this server is restarting/) && b.transfers.length === 0, b.chat_log.join(' | '))
    // ViaVersion warns it doesn't survive a reload, and on 26.2 it drops connections made before one,
    // so check what's left of ReturnGate with a fresh connection.
    b.quit(); await sleep(1000)
    const again = await bot('reloader', { port: SRC_PORT, physics: PHYS })
    check('after the reload a new countdown starts', await start(again), again.chat_log.join(' | '))
    await waitFor(() => again.transfers.length > 0, AFTER)
    check('and transfers once', again.transfers.length === 1)
    again.quit()
  } else {
    console.log(`NOTE  Bukkit's plugin reload isn't available on ${SRC_V}: ${out.slice(0, 2).join(' | ')}`)
  }
  b.quit()
}
{
  const b = await player('datapacks')
  await start(b); await sleep(1000)
  await src.ask('minecraft:reload', 4000)
  await waitFor(() => b.transfers.length > 0, AFTER)
  check('a data pack /reload during a countdown leaves it running: one transfer', b.transfers.length === 1 && !said(b, /cancelled/), b.chat_log.join(' | '))
  b.quit()
}
{
  const b = await player('restarter')
  await start(b); await sleep(1000)
  await src.stop()
  await b.ended
  check('a server stop during a countdown sends no transfer', b.transfers.length === 0, b.kick ?? '')
  src = await new Server(srcDir, SRC_V, SRC_PORT).start()
  const back = await bot('restarter', { port: SRC_PORT, physics: PHYS })
  src.send('op restarter')
  await sleep(AFTER)
  check('after a restart: no transfer on rejoining', back.transfers.length === 0)
  check('after a restart: a new countdown starts', await start(back))
  back.quit()
}

// Control: a destination with accepts-transfers=false refuses. ReturnGate can't see that setting.
if (TWO) {
  await dest.stop()
  setProperty(destDir, 'accepts-transfers', 'false')
  dest = await new Server(destDir, DEST_V, DEST_PORT).start()
  let refused = ''
  try { (await bot('refused', { port: DEST_PORT, transferred: true, physics: physicsOn(DEST_PORT) })).quit() } catch (e) { refused = e.message }
  check('control: a destination with accepts-transfers=false refuses a transferred player', /disconnected before spawning/.test(refused), refused)
}

const errs = [...src.errors(), ...dest.errors()]
check('no ReturnGate errors in either log', errs.length === 0, errs.slice(0, 3).join(' | '))
await src.stop(); await dest.stop()
summary()
process.exit()
