import {execFileSync} from 'node:child_process'
import {setTimeout as wait} from 'node:timers/promises'
import {syntheticCredentials,signUp,createInvitation,setStatus} from '../firebase/client.mjs'
Object.assign(process.env,{FIREBASE_AUTH_EMULATOR_HOST:'127.0.0.1:9099',FIRESTORE_EMULATOR_HOST:'127.0.0.1:8080'})
const serial = process.env.ANDROID_SERIAL || 'emulator-5554'
if (!/^emulator-555[46]$/.test(serial)) throw Error('Select a disposable lab emulator')
function adb(...args) {
  try { return execFileSync('adb',['-s',serial,...args],{encoding:'utf8',stdio:['ignore','pipe','ignore'],timeout:15000}) }
  catch { throw Error('ADB command failed') }
}
const shell = s => adb('shell',s)
if (adb('emu','avd','name').split('\n')[0].trim() !== 'Tracker35' ||
    shell('cmd location is-location-enabled').trim() !== 'false') throw Error('Require Tracker35 with Location off')
const start = () => shell('am start -W -n family.tracker.lab/.LabActivity')
// Keep UI dumps in memory. Never print account fields or failed ADB arguments.
function xml() {
  const tree = adb('exec-out','uiautomator','dump','/dev/tty')
  if (!tree.includes('package="family.tracker.lab"')) throw Error('Lab must be in foreground')
  return tree
}
const button = (tree,label) => {
  const node = [...tree.matchAll(/text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/g)]
    .find(m => m[1].toLowerCase().startsWith(label.toLowerCase()))
  if (!node) throw Error('Missing control '+label)
  return 'input tap '+Math.round((+node[2]+ +node[4])/2)+' '+Math.round((+node[3]+ +node[5])/2)
}
async function tap(label,value) {
  shell(button(xml(),label))
  if (value) { shell('input text '+value); shell('input keyevent BACK') }
  await wait(600)
}
async function check(label, predicate) {
  for(let i=0;i<4;i++) if(predicate(xml())) {console.log('PASS',label);return}
  throw Error(label)
}
const receipt='Show Alexandria receipt map', live='Show live synthetic street map'
const closed = tree => [receipt,live].every(s=>tree.toLowerCase().includes(s.toLowerCase())) &&
  !tree.includes('Synthetic markers:') && !tree.includes(' · Point ')
const current = tree => tree.includes('Synthetic markers: A current')
const a=syntheticCredentials(), b=syntheticCredentials()
const owner=await signUp(a.email,a.password), guest=await signUp(b.email,b.password)
const id=await createInvitation(owner,guest.uid)
await setStatus(guest,id,'active')
start()
await wait(1000)
await check('signed out start',t=>t.toLowerCase().includes('signed out'))
await tap('Synthetic email',a.email)
await tap('Synthetic password',a.password)
await tap('Sign in to test')
await tap('Invitation / group',id)
await tap('Open group')
await check('active pairing',t=>t.includes('Pairing: active'))
async function send(){
  await tap('Queue synthetic report')
  await tap('Send or retry')
  await check('geographic receipt',t=>t.includes('A · Point '))
}
await tap('Start receipt')
await send()
await tap(receipt)
if(process.argv.includes('--missing')){
  await check('missing archive fallback',t=>t.includes('Install the verified Alexandria') && t.includes('A · Point '))
  await tap('Sign out')
  await check('signed out',t=>closed(t)&&t.includes('Account: signed out'))
} else {
  await check('receipt overlay',current)
  if(process.argv.includes('--reconnect')){
    const commits = tree => Number(tree.match(/commit attempts: (\d+)/)?.[1])
    const previous = commits(xml())
    if (!Number.isFinite(previous)) throw Error('Missing commit counter')
    const empty = t => t.includes('Synthetic markers: none') && !t.includes(' · Point ')
    try {
      shell('cmd connectivity airplane-mode enable')
      shell('svc wifi disable')
      shell('svc data disable')
      await wait(4000)
      if (shell('ip route').trim()) throw Error('Network route still present')
      await check('offline clears receipt',empty)
    } finally {
      shell('cmd connectivity airplane-mode disable')
      shell('svc wifi disable')
      shell('svc data enable')
    }
    await wait(10000)
    if (!shell('ip route get 10.0.2.2').includes('eth0')) throw Error('Demo route unavailable')
    await check('reconnected without replay',t=>empty(t) && commits(t)===previous)
    await send()
    await check('fresh receipt after reconnect',t=>current(t) && commits(t)>previous)
  }
  await tap(live)
  await check('live stream isolated',t=>t.includes('Synthetic markers: none') && t.includes('A · Point '))
  await tap(receipt)
  await check('receipt restored',current)
  shell('input keyevent HOME')
  await wait(1300)
  start()
  await check('background clears both',closed)
  await tap(receipt)
  await check('no replay',t=>t.includes('Synthetic markers: none') && !t.includes(' · Point '))
  await send()
  await check('fresh receipt',current)
  await tap('Close Alexandria')
  const tree=xml()
  shell(button(tree,receipt)+'; '+button(tree,'Sign out'))
  await check('rapid sign-out',t=>closed(t)&&t.includes('Account: signed out'))
  await wait(5500)
  await check('stays closed',closed)
}
