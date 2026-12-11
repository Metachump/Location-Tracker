/** Planning only: no cloud access or billing API. Counts include modeled rule reads. */
export function estimateUsage({phones=2, visibleMinutes=30, fastFraction=0.2, reportsPerPhone=694}={}) {
  if(!Number.isInteger(phones)||phones<1||phones>2 || !Number.isFinite(visibleMinutes)||visibleMinutes<0||visibleMinutes>1440 || !Number.isFinite(fastFraction)||fastFraction<0||fastFraction>1 || !Number.isInteger(reportsPerPhone)||reportsPerPhone<0) throw new Error('Invalid planning inputs');
  const polls = phones * (Math.ceil(visibleMinutes*60*fastFraction/5)+Math.ceil(visibleMinutes*60*(1-fastFraction)/15));
  const reports = phones * reportsPerPhone;
  // Each poll: group GET, peer GET, one estimated dependent group read.
  // Each report: own GET + estimated dependent read, commit + estimated dependent read.
  // Conservative independence: a publication may coincide with a poll, so this is not measured usage.
  const estimatedReads = polls*3 + reports*3;
  const estimatedWrites = reports;
  return {polls,reports,estimatedReads,estimatedWrites,withinModeledFreeQuota:estimatedReads<=50_000&&estimatedWrites<=20_000};
}

/** Illustrative event-driven model. Explicitly count delivered events and subscription starts/retries. */
export function estimateListenerUsage({phones=2, reportsPerPhone=694, peerEventsPerPhone=50, listenerStartsPerPhone=4}={}) {
  for(const x of [phones,reportsPerPhone,peerEventsPerPhone,listenerStartsPerPhone]) if(!Number.isSafeInteger(x)||x<0) throw new Error('Invalid listener planning input');
  if(phones<1||phones>2 || reportsPerPhone>17280 || peerEventsPerPhone>17280 || listenerStartsPerPhone>10000) throw new Error('Out of planning range');
  const reports=phones*reportsPerPhone;
  const deliveries=phones*(peerEventsPerPhone+listenerStartsPerPhone);
  // Two estimated reads per delivery/start; three reads per publication, including rules.
  // No historical writes, group mutations, authentication or denied request charges modeled.
  const estimatedReads=reports*3+deliveries*2;
  return {reports,deliveries,estimatedReads,estimatedWrites:reports,withinModeledFreeQuota:estimatedReads<=50000&&reports<=20000};
}
