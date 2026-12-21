// Trusted personal computer only. No HTTP, provider calls, or background service.
import {readFileSync,writeFileSync,realpathSync,lstatSync} from 'node:fs';
import {resolve,relative,isAbsolute,sep,join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {Writable} from 'node:stream';
import {reviewedIdentity,createOperatorProfile,createScopedOperatorProfile,validateDeviceReview,validateActionReview,issueInitialApproval,issueDeviceActionApproval} from './operator-approval.mjs';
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
  check((['check','init','init-replacement','init-retirement'].includes(command)&&role===undefined)||
    (['issue','issue-replacement','issue-retirement'].includes(command)&&['alice','bob'].includes(role)));
  const dir=privateDirectory(folder),alice=read(dir,'alice-subject.json'),bob=read(dir,'bob-subject.json');
  reviewedIdentity(alice,bob);
  console.log('Distinct accounts: PASS; same audience: PASS; role labels: PASS');
  if(command==='check')return;
  if(command.startsWith('init')){
    const policy=command==='init-replacement'?'replacement':command==='init-retirement'?'retirement':null;
    const confirmation=policy?'APPROVE NEW '+policy.toUpperCase()+' REGISTRY':'APPROVE REGISTRY';
    check(await ask('Both users reviewed their role/account mapping and consented to a NEW registry. No migration or repin. Type '+confirmation+': ')===confirmation);
    const pass=await ask('New strong operator passphrase (at least 24 characters; use a password manager): ',true);
    check(pass===await ask('Confirm operator passphrase: ',true));
    const profile=policy?createScopedOperatorProfile(alice,bob,pass,policy):createOperatorProfile(alice,bob,pass);
    write(dir,'operator-profile.json',JSON.stringify(profile,null,2)+'\n');
    console.log('Encrypted operator profile created locally. No cloud access. Keep this file and passphrase private and separately protected.');
    if(policy)console.log('Review and separately record the new pinned scope privately: '+profile.scope);
    return;
  }
  if(command!=='issue'){
    const replacing=command==='issue-replacement',purpose=replacing?'replace':'retire';
    const request=read(dir,role+(replacing?'-replacement-request.json':'-retirement-request.json'));
    const scope=await ask('Enter the independently verified pinned registry scope: ');
    const currentFingerprint=await ask('Enter the current key fingerprint from independently verified registry metadata: ');
    const generationText=await ask('Enter the independently verified current generation: ');
    const generation=Number(generationText);
    check(String(generation)===generationText);
    const review={role,purpose,scope,currentFingerprint,generation};
    if(replacing)review.newFingerprint=await ask('Enter the new fingerprint independently verified on the consenting replacement device: ');
    validateActionReview(request,review);
    const confirmation=(replacing?'APPROVE REPLACEMENT ':'PERMANENTLY RETIRE ')+role.toUpperCase();
    check(await ask((replacing?'Current and new device owners reviewed the action. Old-device proof still required.':'Retirement is permanent denial, not recovery. Confirm independent owner authorization.')+' Type '+confirmation+': ')===confirmation);
    const pass=await ask('Operator passphrase: ',true);
    const profile=read(dir,'operator-profile.json');
    const {permit}=issueDeviceActionApproval(profile,alice,bob,pass,request,review);
    write(dir,role+(replacing?'-replacement.permit':'-retirement.permit'),permit+'\n');
    console.log('Private '+purpose+' permit created; expires within 120 seconds. No registry change or cloud access. Do not upload.');
    return;
  }
  const request=read(dir,role+'-device-request.json');
  const fingerprint=await ask('Enter the full fingerprint independently verified on the consenting device (not copied from the request file): ');
  validateDeviceReview(request,role,fingerprint);
  check(await ask('Confirm this owner consented to INITIAL enrollment only for '+role+'. Type APPROVE INITIAL ENROLLMENT: ')==='APPROVE INITIAL ENROLLMENT');
  const profile=read(dir,'operator-profile.json');
  const scope=profile.version===2?await ask('Enter the independently verified pinned registry scope: '):undefined;
  const pass=await ask('Operator passphrase: ',true);
  const {permit}=issueInitialApproval(profile,alice,bob,pass,request,role,fingerprint,Date.now(),scope);
  write(dir,role+'-initial-enrollment.permit',permit+'\n');
  console.log('Initial enrollment permit created privately; expires within 120 seconds. Do not upload or paste into chat. No device has been enrolled.');
}
main().catch(()=>{console.error('Operator action rejected. Check private directory, file permissions, role, fingerprint, passphrase and existing output. No secret details printed.');process.exitCode=1;});
