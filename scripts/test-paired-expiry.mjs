// Two disposable Tracker35 AVDs, local demo services, lab + androidTest APKs.
import {execFileSync, spawn} from 'node:child_process'
import {setTimeout as wait} from 'node:timers/promises'
import {syntheticCredentials, signUp, createInvitation, setStatus} from '../firebase/client.mjs'

Object.assign(process.env, {FIREBASE_AUTH_EMULATOR_HOST:'127.0.0.1:9099', FIRESTORE_EMULATOR_HOST:'127.0.0.1:8080'})
const runner = 'family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation'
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
    await until(serial+' sign-in',()=>status('SIGNED_IN'))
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
  return {launch,login,tap,status,tree,radio,online, safe,offline:()=>!shell('ip route').trim()}
}

const pair = ['emulator-5554','emulator-5556'].map(device)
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
const atMinute = m=>wait(Math.max(1,start+m*60000-performance.now()))
await both('live peer updates',markers,95)
await atMinute(51)
await both('live updates before outage',markers)
if (pair.some(p=>p.status('RENEWED'))) throw Error('Token already renewed before outage')
let counts
try {
  pair.forEach(p=>p.radio(false))
  await both('routes removed',p=>p.offline())
  await both('offline maps clear',p=>clear(p.tree()))
  counts = pair.map(p=>commits(p.tree()))
  if (!counts.every(Number.isFinite)) throw Error('Missing commit counters')
  await atMinute(61)
  await both('offline past expiry',(p,i)=>{
    const t=p.tree()
    return p.offline() && !p.status('RENEWED') && clear(t) && commits(t)===counts[i]
  })
} finally {
  pair.forEach(p=>p.radio(true))
}
await both('Ethernet restored',p=>p.online())
await both('same-account renewal',p=>p.status('RENEWED'),120)
await wait(12000)
await both('no automatic replay',(p,i)=>{
  const t=p.tree()
  return clear(t) && commits(t)===counts[i] && t.includes('Local test sharing: off')
})
await Promise.all(pair.map(p=>p.tap('Enable synthetic sharing')))
await both('fresh peer updates',markers,95)
await Promise.all(pair.map(p=>p.tap('Sign out')))
await both('observer and sign-out',p=>p.status('PASS'))
pair.forEach(p=>p.safe())
