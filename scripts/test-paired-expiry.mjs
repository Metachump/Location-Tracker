// Two disposable Tracker35 AVDs, local demo services, lab + androidTest APKs.
import {execFileSync, spawn} from 'node:child_process'
import {createServer} from 'node:net'
import {once} from 'node:events'
import {setTimeout as wait} from 'node:timers/promises'
import {syntheticCredentials, signUp, createInvitation, setStatus} from '../firebase/client.mjs'

Object.assign(process.env, {FIREBASE_AUTH_EMULATOR_HOST:'127.0.0.1:9099', FIRESTORE_EMULATOR_HOST:'127.0.0.1:8080'})
const runner = 'family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation'
const connected = process.argv.includes('--connected')
const measure = process.argv.includes('--measure')
const short = process.argv.includes('--before-expiry')
if (short && !measure) throw Error('Use --before-expiry with --measure')
const cutoff = short ? 2 : 51
const recovery = cutoff + (short ? 3 : 10)
if (connected && !measure) throw Error('Use --connected with --measure for the control')
const until = async (label, test, seconds=60) => {
  const end = performance.now() + seconds*1000
  do {
    if (test()) return
    await wait(1500)
  } while (performance.now() < end)
  throw Error(label)
}

function device(serial) {
  function adb(...args) {
    try {
      return execFileSync('adb',['-s',serial,...args],{encoding:'utf8',stdio:['ignore','pipe','ignore'],timeout:20000})
    } catch { throw Error(serial+' ADB failed') }
  }
  const shell = s => adb('shell',s)
  const safe = () => {
    if (adb('emu','avd','name').split('\n')[0].trim() !== 'Tracker35' ||
        shell('cmd location is-location-enabled').trim() !== 'false') throw Error('Require Tracker35 with Location off')
  }
  const online = () => shell('ip route').includes('eth0')
  function totals() {
    const uid = shell('pm list packages -U family.tracker.lab').match(/^package:family\.tracker\.lab uid:(\d+)/m)?.[1]
    if (!uid) throw Error('Lab UID unavailable')
    const rows = shell('dumpsys netstats detail').split(/mAppUidStatsMap:\s*\r?\n/)[1]?.trim().split(/\r?\n/)
    if (!rows?.[0].trim().startsWith('uid rxBytes rxPackets txBytes txPackets')) throw Error('Unknown UID counter format')
    const row = rows.slice(1).map(s=>s.trim().split(/\s+/)).find(r=>r[0]===uid && r.length===5)
    if (!row || !row.slice(1).every(v=>/^\d+$/.test(v))) throw Error('Missing UID counters')
    return [row[2],row[1],row[4],row[3]].join(' ')
  }
  async function boundary(label, offline=false) {
    safe()
    const before = totals()
    if (!offline) {
      // The shell marker is separate from the lab UID and both Firebase ports.
      const marker = spawn('adb',['-s',serial,'shell','nc -n -w 3 -W 3 10.0.2.2 49321'],
        {stdio:['pipe','pipe','ignore'],timeout:10000})
      let reply = ''
      marker.stdout.on('data',chunk=>{reply+=chunk})
      const [code] = await once(marker,'close')
      if (code || reply.trim()!=='ok') throw Error('Missing capture boundary')
    }
    const after = totals()
    console.log(serial,label,'rx packets/bytes tx packets/bytes',before,
      before===after ? 'stable' : 'busy through '+after)
  }
  safe()
  if (!online()) throw Error('Require virtual Ethernet')
  // UI text, credentials and instrumentation output stay in memory.
  function tree() {
    for (let attempt=0; attempt<4; attempt++) {
      const text = adb('exec-out','uiautomator','dump','/dev/tty')
      if (text.includes('package="family.tracker.lab"') && text.includes('</hierarchy>')) return text
    }
    throw Error(serial+' lab UI unavailable')
  }
  async function tap(label,value) {
    const node = [...tree().matchAll(/text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/g)]
      .find(m=>m[1].toLowerCase().startsWith(label.toLowerCase()))
    if (!node) throw Error('Missing '+label)
    shell('input tap '+Math.round((+node[2]+ +node[4])/2)+' '+Math.round((+node[3]+ +node[5])/2))
    if (value) { shell('input text '+value); shell('input keyevent BACK') }
    await wait(700)
  }
  let output = ''
  function launch() {
    if (short) return shell('am start -W -n family.tracker.lab/.LabActivity')
    const observer = spawn('adb',['-s',serial,'shell','am','instrument','-w','-r','-e','phase','paired-expiry',runner],
      {stdio:['ignore','pipe','ignore']})
    observer.stdout.on('data',data=>{output+=data})
    observer.on('close',()=>{if(!output.includes('paired=PASS')) output+='paired=FAIL'})
  }
  function status(value) {
    if (output.includes('paired=FAIL')) throw Error(serial+' observer failed')
    return output.includes('paired='+value)
  }
  async function login(account,id) {
    await tap('Synthetic email',account.email)
    await tap('Synthetic password',account.password)
    await tap('Sign in to test')
    if (!short) await until(serial+' sign-in',()=>status('SIGNED_IN'))
    await tap('Invitation / group',id)
    await tap('Open group')
    await until(serial+' pairing',()=>tree().includes('Pairing: active'))
    await tap('Enable synthetic sharing')
    await tap('Show live synthetic street map')
  }
  function radio(enabled) {
    safe()
    shell('cmd connectivity airplane-mode '+(enabled?'disable':'enable'))
    shell('svc wifi disable')
    shell('svc data '+(enabled?'enable':'disable'))
  }
  const uptime = () => Number.parseFloat(shell('cat /proc/uptime'))
  return {launch,login,tap,status,tree,radio,online,boundary,safe,uptime,offline:()=>!shell('ip route').trim()}
}

const pair = ['emulator-5554','emulator-5556'].map(device)
const server = createServer(socket=>{socket.on('error',()=>{}); socket.end('ok\n')})
if (measure) {
  server.listen(49321,'127.0.0.1')
  await once(server,'listening')
  server.unref()
}
async function sample(label,offline=false) {
  if (measure) await Promise.all(pair.map(p=>p.boundary(label,offline)))
}
const accounts = [syntheticCredentials(),syntheticCredentials()]
const [owner,guest] = await Promise.all(accounts.map(a=>signUp(a.email,a.password)))
const id = await createInvitation(owner,guest.uid)
await setStatus(guest,id,'active')
const both = async (label,test,seconds) => {
  await until(label,()=>pair.every((p,i)=>test(p,i)),seconds)
  console.log('PASS both:',label)
}
const markers = p => {
  const t = p.tree()
  return t.includes('Synthetic markers: A current, B current') && t.includes('Local test sharing: enabled')
}
const clear = t => !t.includes(' · Point ') && t.includes('Synthetic markers: none')
const commits = t => Number(t.match(/commit attempts: (\d+)/)?.[1])
pair.forEach(p=>p.launch())
await wait(6000)
await Promise.all(pair.map((p,i)=>p.login(accounts[i],id)))
const start = performance.now()
const bootTimes = pair.map(p=>p.uptime())
const atMinute = async m=>{
  const target = start+m*60000
  do {
    await wait(Math.min(60000, Math.max(1,target-performance.now())))
    const elapsed = (performance.now()-start)/1000
    if (performance.now()-target > 90000 ||
        !pair.every((p,i)=>Math.abs(p.uptime()-bootTimes[i]-elapsed)<30)) {
      throw Error('Timing interrupted; discard trial')
    }
  } while (performance.now() < target)
}
await both('live peer updates',markers,95)
await sample('active')
if (measure && !short) {
  for (const minute of [10,20,30,40]) {
    await atMinute(minute)
    await sample('minute '+minute)
  }
}
await atMinute(cutoff)
await both('live updates before comparison',markers)
if (pair.some(p=>p.status('RENEWED'))) throw Error('Token already renewed before outage')
await sample('before')
if (connected) {
  await atMinute(recovery)
  await both('remained connected',p=>p.online() && markers(p))
  if (!short) await both('same-account renewal',p=>p.status('RENEWED'),120)
  await sample('after')
} else {
  let counts
  try {
    pair.forEach(p=>p.radio(false))
    await both('routes removed',p=>p.offline())
    await both('offline maps clear',p=>clear(p.tree()))
    await sample('offline',true)
    counts = pair.map(p=>commits(p.tree()))
    if (!counts.every(Number.isFinite)) throw Error('Missing commit counters')
    await atMinute(recovery)
    await sample('offline-end',true)
    await both('still offline',(p,i)=>{
      const t=p.tree()
      return p.offline() && !p.status('RENEWED') && clear(t) && commits(t)===counts[i]
    })
  } finally {
    pair.forEach(p=>p.radio(true))
  }
  await both('Ethernet restored',p=>p.online())
  await sample('restored')
  if (!short) await both('same-account renewal',p=>p.status('RENEWED'),120)
  await wait(12000)
  await both('no automatic replay',(p,i)=>{
    const t=p.tree()
    return clear(t) && commits(t)===counts[i] && t.includes('Local test sharing: off')
  })
  await sample('after')
  await Promise.all(pair.map(p=>p.tap('Enable synthetic sharing')))
  await both('fresh peer updates',markers,95)
}
if (measure) await atMinute(recovery+1)
await both('final live updates',markers)
await sample('final')
await Promise.all(pair.map(p=>p.tap('Sign out')))
if (short) await both('sign-out',p=>p.tree().includes('Account: signed out'))
else await both('observer and sign-out',p=>p.status('PASS'))
await sample('signed-out')
if (measure) server.close()
pair.forEach(p=>p.safe())
