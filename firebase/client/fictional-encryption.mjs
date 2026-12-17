// Client-side synthetic crypto only. Never import this module into the gateway.
import {createCipheriv,createDecipheriv,createHash,diffieHellman,generateKeyPairSync,hkdfSync,randomBytes,timingSafeEqual} from 'node:crypto';
import {aad,decode,E2E_VERSION,fingerprint,MOTIONS,publicKey,transcript,validateEnvelope} from '../gateway/encrypted-protocol.mjs';
export class FictionalEncryption {
  #key=generateKeyPairSync('x25519'); #account; #generation; #pair; #peer; #id; #send; #receive;
  #lastSent=null; #lastReceived=null; #closed=false;
  constructor(account,generation){this.#account=account;this.#generation=generation;}
  get publicKey(){
    if(this.#closed)throw Error('Key retired');
    return this.#key.publicKey.export({format:'der',type:'spki'}).toString('base64url');
  }
  // Compare the full fingerprint against an independently verified partner display.
  // A gateway-provided string is NOT an independent verification source.
  verifyPeer(pair,members,independentlyComparedFingerprint){
    if(this.#closed||this.#id)throw Error('Key already bound or retired');
    const id=fingerprint(pair,members);
    if(typeof independentlyComparedFingerprint!=='string'||!(/^[a-f0-9]{64}$/).test(independentlyComparedFingerprint)||
       !timingSafeEqual(Buffer.from(id,'hex'),Buffer.from(independentlyComparedFingerprint,'hex')))throw Error('Peer verification failed');
    const own=members.find(m=>m.account===this.#account), peer=members.find(m=>m.account!==this.#account);
    if(!own||!peer||own.generation!==this.#generation||own.key!==this.publicKey)throw Error('Local key mismatch');
    const secret=diffieHellman({privateKey:this.#key.privateKey,publicKey:publicKey(peer.key)});
    try {
      const salt=createHash('sha256').update(transcript(pair,members)).digest();
      const derive=sender=>Buffer.from(hkdfSync('sha256',secret,salt,Buffer.from(JSON.stringify([E2E_VERSION,'sender',sender])),32));
      this.#send=derive(this.#account);this.#receive=derive(peer.account);
      this.#pair=pair;this.#peer={account:peer.account,generation:peer.generation};this.#id=id;
    } finally {secret.fill(0);}
    return id;
  }
  #scope(scope,own){
    if(this.#closed||!this.#id||scope.pair!==this.#pair||scope.keyId!==this.#id||
      scope.sender!==(own?this.#account:this.#peer.account)||
      scope.deviceGeneration!==(own?this.#generation:this.#peer.generation))throw Error('Wrong encryption scope');
    return aad(scope);
  }
  #newer(scope,previous){
    return !previous||scope.session>previous.session||
      scope.session===previous.session&&scope.sequence>previous.sequence;
  }
  seal(scope,slot,motion){
    const associated=this.#scope(scope,true);
    if(!Number.isInteger(slot)||slot<0||slot>3||!MOTIONS.includes(motion)||!this.#newer(scope,this.#lastSent))throw Error('Invalid or repeated report');
    const nonce=randomBytes(12),cipher=createCipheriv('aes-256-gcm',this.#send,nonce);
    cipher.setAAD(associated);
    const ciphertext=Buffer.concat([cipher.update(Buffer.from([slot,MOTIONS.indexOf(motion)])),cipher.final()]);
    this.#lastSent={session:scope.session,sequence:scope.sequence};
    // Store/retry the exact returned envelope; never re-encrypt the same report identity.
    return Object.freeze({nonce:nonce.toString('base64url'),ciphertext:ciphertext.toString('base64url'),tag:cipher.getAuthTag().toString('base64url')});
  }
  open(report,expected){
    // Caller obtains expected current pair/session/capture/sequence from authorized transport.
    // Server timing/authorization are not cryptographically authenticated by the payload.
    const associated=this.#scope(report,false);
    for(const k of ['pair','sender','deviceGeneration','session','sequence','capture','keyId'])
      if(report[k]!==expected[k])throw Error('Unexpected report scope');
    if(!this.#newer(report,this.#lastReceived))throw Error('Replay');
    validateEnvelope(report.nonce,report.ciphertext,report.tag);
    const cipher=createDecipheriv('aes-256-gcm',this.#receive,decode(report.nonce,12));
    cipher.setAAD(associated);cipher.setAuthTag(decode(report.tag,16));
    const plain=Buffer.concat([cipher.update(decode(report.ciphertext,2)),cipher.final()]);
    if(plain.length!==2||plain[0]>3||plain[1]>=MOTIONS.length)throw Error('Invalid fictional payload');
    this.#lastReceived={session:report.session,sequence:report.sequence};
    return {slot:plain[0],motion:MOTIONS[plain[1]]};
  }
  close(){
    this.#closed=true;this.#send?.fill(0);this.#receive?.fill(0);
    this.#key=null;this.#send=null;this.#receive=null;
  }
}
