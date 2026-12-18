// Bind the role registry to the approved identity configuration across restarts.
import {createHash} from 'node:crypto';
export function identityScopeDigest(config){
  return createHash('sha256').update(JSON.stringify([
    'hosted-synthetic-google-v1',config.audience,[...new Set(config.authorizedPresenters)].sort(),
    config.subjects.alice,config.subjects.bob
  ])).digest('hex');
}
export function bindIdentityScope(storage,config){
  const scope=identityScopeDigest(config);
  storage.sql.exec('CREATE TABLE IF NOT EXISTS trial_identity_scope (id INTEGER PRIMARY KEY CHECK(id=1), digest TEXT NOT NULL)');
  storage.transactionSync(()=>{
    const row=storage.sql.exec('SELECT digest FROM trial_identity_scope WHERE id=1').toArray()[0];
    if(row&&row.digest!==scope)throw Error('Trial identity configuration changed; use a separately reviewed fresh registry');
    if(!row)storage.sql.exec('INSERT INTO trial_identity_scope VALUES(1,?)',scope);
  });
}
