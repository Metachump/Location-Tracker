// Trusted personal computer only. No HTTP, provider calls, or background service.
import {readFileSync,writeFileSync,realpathSync,lstatSync} from 'node:fs';
import {resolve,relative,isAbsolute,sep,join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {Writable} from 'node:stream';
import {reviewedIdentity,createOperatorProfile,validateDeviceReview,issueInitialApproval} from './operator-approval.mjs';
const root=realpathSync(fileURLToPath(new URL('../',import.meta.url)));
const check=v=>{if(!v)throw Error('Local operator setup rejected');};
function privateDirectory(path){
  const dir=realpathSync(resolve(path)),r=relative(root,dir);
  check(isAbsolute(r)||r==='..'||r.startsWith('..'+sep));
  const s=lstatSync(dir);check(s.isDirectory());
  if(process.platform!=='win32')check((s.mode&0o077)===0&&s.uid===process.getuid());
  return dir;
}
function read(dir,name){
  const p=join(dir,name),s=lstatSync(p);
  check(s.isFile()&&!s.isSymbolicLink()&&s.size<=16384&&s.size>0);
  if(process.platform!=='win32')check((s.mode&0o077)===0&&s.uid===process.getuid());
  return JSON.parse(readFileSync(p,'utf8'));
}
function write(dir,name,value){
  writeFileSync(join(dir,name),value,{flag:'wx',mode:0o600});
}
async function ask(prompt,secret=false){
  check(process.stdin.isTTY&&process.stdout.isTTY);
  const output=secret?new Writable({write(_chunk,_encoding,done){done();}}):process.stdout;
  const rl=createInterface({input:process.stdin,output,terminal:true,historySize:0});
  const abort=new AbortController();
  rl.on('SIGINT',()=>abort.abort());
  try{
    if(secret)process.stdout.write(prompt);
    return await rl.question(secret?'':prompt,{signal:abort.signal});
  }finally{rl.close();if(secret)process.stdout.write('\n');}
}
async function main(){
  const [command,folder,role,...extra]=process.argv.slice(2);
  check(!process.env.CI&&!process.env.GITHUB_ACTIONS&&folder&&!extra.length);
  check((['check','init'].includes(command)&&role===undefined)||(command==='issue'&&['alice','bob'].includes(role)));
  const dir=privateDirectory(folder),alice=read(dir,'alice-subject.json'),bob=read(dir,'bob-subject.json');
  reviewedIdentity(alice,bob);
  console.log('Distinct accounts: PASS; same audience: PASS; role labels: PASS');
  if(command==='check')return;
  if(command==='init'){
    check(await ask('Both users independently reviewed their role/account mapping and consented to this setup. Type APPROVE REGISTRY: ')==='APPROVE REGISTRY');
    const pass=await ask('New strong operator passphrase (at least 24 characters; use a password manager): ',true);
    check(pass===await ask('Confirm operator passphrase: ',true));
    const profile=createOperatorProfile(alice,bob,pass);
    write(dir,'operator-profile.json',JSON.stringify(profile,null,2)+'\n');
    console.log('Encrypted operator profile created locally. No cloud access. Keep this file and passphrase private and separately protected.');
    return;
  }
  const request=read(dir,role+'-device-request.json');
  const fingerprint=await ask('Enter the full fingerprint independently verified on the consenting device (not copied from the request file): ');
  validateDeviceReview(request,role,fingerprint);
  check(await ask('Confirm this owner consented to INITIAL enrollment only for '+role+'. Type APPROVE INITIAL ENROLLMENT: ')==='APPROVE INITIAL ENROLLMENT');
  const pass=await ask('Operator passphrase: ',true);
  const profile=read(dir,'operator-profile.json');
  const {permit}=issueInitialApproval(profile,alice,bob,pass,request,role,fingerprint);
  write(dir,role+'-initial-enrollment.permit',permit+'\n');
  console.log('Initial enrollment permit created privately; expires within 120 seconds. Do not upload or paste into chat. No device has been enrolled.');
}
main().catch(()=>{console.error('Operator action rejected. Check private directory, file permissions, role, fingerprint, passphrase and existing output. No secret details printed.');process.exitCode=1;});
