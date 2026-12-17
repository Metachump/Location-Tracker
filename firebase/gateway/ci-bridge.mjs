// Disposable CI bridge only. Binds to host loopback, never a public interface.
// Synthetic credentials are generated per run and delivered privately to the test runner.
import {createServer} from 'node:http';
import {randomBytes} from 'node:crypto';
import {writeFileSync,existsSync} from 'node:fs';
import {join} from 'node:path';
import {performance} from 'node:perf_hooks';
import {SyntheticDeviceGateway,GATEWAY_AUDIENCE} from './device-gateway.mjs';

const directory=process.argv[2];
if(!directory||process.argv.length!==3)throw Error('Disposable test directory required');
const clock=()=>Math.floor(performance.now());
const credentials=new Map();
for(const role of ['alice','bob']){
  const token=randomBytes(32).toString('base64url'),now=clock();
  credentials.set(token,{account:'lab-'+role,audience:GATEWAY_AUDIENCE,authAt:now,issuedAt:now,expiresAt:now+300000});
  writeFileSync(join(directory,role),token,{mode:0o600,flag:'wx'});
}
const gateway=new SyntheticDeviceGateway({accounts:['lab-alice','lab-bob'],
  verifyCredential:c=>credentials.get(c),clock,stateFile:join(directory,'gateway')});
const metrics={purgedReports:0,purgedTickets:0,requests:0,requestBodyBytes:0,responseBodyBytes:0,successfulExecutions:0,unavailable:0,maxHandlerMs:0};
const server=createServer({requestTimeout:10000,headersTimeout:5000},async(req,res)=>{
  const started=clock();metrics.requests++;
  const reply=(status,value)=>{
    const body=JSON.stringify(value);
    metrics.responseBodyBytes+=Buffer.byteLength(body);
    metrics.maxHandlerMs=Math.max(metrics.maxHandlerMs,clock()-started);
    res.writeHead(status,{'content-type':'application/json','cache-control':'no-store'});res.end(body);
  };
  try{
    if(req.method!=='POST'||!['/challenge','/execute'].includes(req.url)||
       req.headers['content-type']!=='application/json')return reply(404,{error:'denied'});
    let size=0;const chunks=[];
    for await(const chunk of req){size+=chunk.length;metrics.requestBodyBytes+=chunk.length;if(size>8192){reply(413,{error:'denied'});return;}chunks.push(chunk);}
    const body=JSON.parse(Buffer.concat(chunks).toString('utf8'));
    const credential=(req.headers.authorization??'').replace(/^Bearer /,'');
    if(!credentials.has(credential))return reply(403,{error:'denied'});
    // Host-controlled fault injection; not a real radio disconnect.
    if(credentials.get(credential).account==='lab-alice'&&existsSync(join(directory,'offline-alice'))){
      metrics.unavailable++;return reply(503,{error:'unavailable'});
    }
    const result=req.url==='/challenge'?gateway.issueChallenge(credential,body.request):
      gateway.execute(credential,body.request,body.nonce,body.signature);
    if(req.url==='/execute')metrics.successfulExecutions++;
    reply(200,result);
  }catch{reply(403,{error:'denied'});}
});
server.maxConnections=8;
server.listen(8787,'127.0.0.1',()=>writeFileSync(join(directory,'ready'),'ready',{flag:'wx'}));
// Local disposable service only. No client-triggered cleanup endpoint.
const sweep=setInterval(()=>{
  try { const result=gateway.sweepExpired();metrics.purgedReports+=result.reports;metrics.purgedTickets+=result.tickets; }
  catch { clearInterval(sweep);server.closeAllConnections();server.close(()=>{gateway.close();process.exit(1);}); }
},30_000);
function stop(){clearInterval(sweep);server.close(()=>{gateway.close();writeFileSync(join(directory,'metrics.json'),JSON.stringify(metrics),{mode:0o600});process.exit(0);});server.closeAllConnections();}
process.on('SIGTERM',stop);process.on('SIGINT',stop);
