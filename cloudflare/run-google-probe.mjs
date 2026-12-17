// Run only on your own trusted personal computer. No Cloudflare access.
import {createServer} from 'node:http';
import {readFileSync,realpathSync,writeFileSync} from 'node:fs';
import {resolve,relative,isAbsolute,dirname,basename} from 'node:path';
import {fileURLToPath} from 'node:url';
import {credentials,begin,callbackCode,exchange,inspectToken,REDIRECT} from './google-probe-core.mjs';
const root=realpathSync(fileURLToPath(new URL('../',import.meta.url)));
const privatePath=(path,existing)=>{
  const absolute=resolve(path),actual=existing?realpathSync(absolute):resolve(realpathSync(dirname(absolute)),basename(absolute));
  const r=relative(root,actual);
  if(r===''||(!isAbsolute(r)&&r!=='..'&&!r.startsWith('..'+(process.platform==='win32'?'\\':'/'))))throw Error('Private files must be outside repository');
  return actual;
};
async function main(){
  const [input,role,output,...extra]=process.argv.slice(2);
  if(!input||!['alice','bob'].includes(role)||!output||extra.length)throw Error('Usage');
  if(process.env.CI||process.env.GITHUB_ACTIONS)throw Error('Do not run live identity probe in CI');
  const c=credentials(JSON.parse(readFileSync(privatePath(input,true),'utf8')));
  const dest=privatePath(output,false),s=begin(c);
  const origin=new URL(REDIRECT).origin;
  let used=false,started=false,timer;
  const result=await new Promise((ok,fail)=>{
    const server=createServer(async(req,res)=>{
      const send=(status,body)=>{res.writeHead(status,{'Content-Type':'text/plain; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Content-Type-Options':'nosniff','Content-Security-Policy':"default-src 'none'"});res.end(body);};
      if(req.method!=='GET'||req.headers.host!=='127.0.0.1:8765'||!req.url?.startsWith('/'))return send(404,'Unavailable');
      let u;
      try{u=new URL(req.url,origin);}catch{return send(400,'Invalid request');}
      if(u.origin!==origin)return send(404,'Unavailable');
      if(u.pathname==='/start'&&!u.search&&!started&&!used){
        started=true;res.writeHead(302,{Location:s.url,'Cache-Control':'no-store','Referrer-Policy':'no-referrer'});return res.end();
      }
      if(u.pathname!=='/oauth/callback'||used||!started)return send(404,'Unavailable');
      let code;
      try{code=callbackCode(u.href,s.state);}catch{return send(403,'Sign-in rejected. Close this tab.');}
      used=true;
      try{
        const token=await exchange(c,s,code);
        const data=await inspectToken(token,c,s.nonce);
        // Write only a private role/subject/audience record, never tokens or email.
        writeFileSync(dest,JSON.stringify({role,subject:data.subject,audience:data.audience},null,2)+'\n',{flag:'wx',mode:0o600});
        send(200,'Identity verified. Close this tab. Review the redacted result in your local terminal.');
        clearTimeout(timer);server.close();ok(data.summary);
      }catch{send(403,'Identity verification or private file creation failed. Close this tab.');clearTimeout(timer);server.close();fail(Error('Probe failed'));}
    });
    server.once('error',fail);
    server.listen(8765,'127.0.0.1',()=>{console.log('Open http://127.0.0.1:8765/start in your own browser. Choose the consenting account for '+role+'.');
      timer=setTimeout(()=>{server.closeAllConnections();server.close();fail(Error('Probe timed out'));},300000);});
  });
  console.log(JSON.stringify(result,null,2));
  console.log('Private subject record created outside checkout. Do not upload or share it. Fresh-auth failure blocks current enrollment policy.');
}
main().catch(()=>{console.error('Google probe failed. Check local setup, account consent and a new output path. No token details printed.');process.exitCode=1;});
