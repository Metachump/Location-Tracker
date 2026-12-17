// Trusted host-only retention sweep. Never extend an authorization or erase replay fences.
import {SAMPLE_MS} from './sharing-state.mjs';
export function purgeExpiredReports(state,now) {
  if(!Number.isSafeInteger(now)||now<0)throw Error('Invalid retention clock');
  let reports=0,tickets=0,sessions=0;
  for(const s of state.pair?.sessions??[]) {
    const expired=!s.enabled||now>=s.leaseUntil||state.pair.status!=='active';
    if(s.report&&(expired||now>=s.report.capturedFrom+SAMPLE_MS)) {
      s.report=null;reports++;
    }
    if(s.ticket&&(expired||now>=s.ticket.issuedAt+SAMPLE_MS)) {
      s.ticket=null;tickets++;
    }
    if(s.enabled&&expired) {s.enabled=false;s.leaseUntil=0;sessions++;}
  }
  return {reports,tickets,sessions};
}
