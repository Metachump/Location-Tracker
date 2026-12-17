// Local filesystem-backed synthetic gateway. Cloudflare imports the shared engine instead.
import {SyntheticDeviceEngine} from './device-engine.mjs';
import {SyntheticSnapshot} from './snapshot.mjs';
export {GATEWAY_AUDIENCE,CHALLENGE_TTL_MS,REAUTH_TTL_MS,CREDENTIAL_TTL_MS} from './device-engine.mjs';
export class SyntheticDeviceGateway extends SyntheticDeviceEngine {
  constructor({accounts,verifyCredential,clock,stateFile}) {
    super({accounts,verifyCredential,clock,store:stateFile?()=>new SyntheticSnapshot(stateFile):undefined});
  }
}
