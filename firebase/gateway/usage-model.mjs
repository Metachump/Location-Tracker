// Planning arithmetic only. No provider connection or deployment.
export function estimate({movingHours,stillHours,viewerHours,stillSeconds=75,days=30}){
  for(const h of [movingHours,stillHours,viewerHours]) if(!Number.isFinite(h)||h<0||h>24)throw Error('Invalid hours');
  if(movingHours+stillHours>24||!Number.isFinite(stillSeconds)||stillSeconds<5||
    !Number.isInteger(days)||days<1||days>31)throw Error('Invalid scenario');
  const reports=2*(Math.ceil(movingHours*3600/5)+Math.ceil(stillHours*3600/stillSeconds));
  const polls=2*Math.ceil(viewerHours*3600/5);
  // Each operation uses challenge and execute. Poll is status, key-read, read.
  const requests=4*reports+6*polls;
  const monthly=requests*days;
  return {reports,polls,requests,monthly,cloudRunRequestOnlyUSD:Math.max(0,monthly-2_000_000)*0.40/1_000_000,
    workersFreeRequestLimitExceeded:requests>100000};
}
