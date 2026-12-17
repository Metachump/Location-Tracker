// Small private synthetic trial limits, not an account-wide Cloudflare quota guarantee.
import {timingSafeEqual} from 'node:crypto';
export const NORMAL_DAILY=5000, RETIRE_DAILY=500, LOGIN_MINUTE=12;
export function hostedConfig(env){
  if(env.HOSTED_SYNTHETIC_ENABLED!=='1'||['LOCAL_SYNTHETIC_ONLY','LOCAL_IDENTITY_MODE','MOCK_JWKS','LAB_ALICE_TOKEN','LAB_BOB_TOKEN','LAB_ISSUED_AT'].some(k=>env[k]!==undefined))return null;
  const secret=env.TRIAL_ACCESS_KEY,until=Number(env.TRIAL_EXPIRES_AT);
  if(typeof secret!=='string'||!/^[A-Za-z0-9_-]{43}$/.test(secret)||!Number.isSafeInteger(until)||until<=0)return null;
  let presenters,subjects;
  try{presenters=JSON.parse(env.GOOGLE_PRESENTERS);subjects=JSON.parse(env.GOOGLE_SUBJECTS);}catch{return null;}
  if(!Array.isArray(presenters)||!subjects)return null;
  return {secret,until,audience:env.GOOGLE_AUDIENCE,authorizedPresenters:presenters,subjects};
}
export function admitted(config,request,now){
  const supplied=request.headers.get('x-family-trial-access');
  return Boolean(config&&Number.isSafeInteger(now)&&now<config.until&&config.until-now<=86400000&&
    typeof supplied==='string'&&/^[A-Za-z0-9_-]{43}$/.test(supplied)&&timingSafeEqual(Buffer.from(supplied),Buffer.from(config.secret)));
}
/** Persist small counters transactionally across object eviction. No account IDs or request bodies. */
export class TrialBudget {
  #storage;
  constructor(storage){
    this.#storage=storage;
    storage.sql.exec('CREATE TABLE IF NOT EXISTS trial_budget (id INTEGER PRIMARY KEY CHECK(id=1), day INTEGER NOT NULL, normal INTEGER NOT NULL, retire INTEGER NOT NULL, minute INTEGER NOT NULL, login INTEGER NOT NULL, last INTEGER NOT NULL)');
  }
  take(kind,now){
    if(!['normal','retire','login'].includes(kind)||!Number.isSafeInteger(now)||now<0)throw Error('Invalid budget input');
    return this.#storage.transactionSync(()=>{
      const day=Math.floor(now/86400000),minute=Math.floor(now/60000);
      const old=this.#storage.sql.exec('SELECT day,normal,retire,minute,login,last FROM trial_budget WHERE id=1').toArray()[0];
      if(old&&now<old.last)throw Error('Budget clock rollback');
      const b={day,normal:old?.day===day?old.normal:0,retire:old?.day===day?old.retire:0,minute,login:old?.minute===minute?old.login:0,last:now};
      if(kind==='retire'){if(b.retire>=RETIRE_DAILY)return false;b.retire++;}
      else {
        if(b.normal>=NORMAL_DAILY||kind==='login'&&b.login>=LOGIN_MINUTE)return false;
        b.normal++;if(kind==='login')b.login++;
      }
      this.#storage.sql.exec('INSERT INTO trial_budget VALUES(1,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET day=excluded.day,normal=excluded.normal,retire=excluded.retire,minute=excluded.minute,login=excluded.login,last=excluded.last',
        b.day,b.normal,b.retire,b.minute,b.login,b.last);
      return true;
    });
  }
}
