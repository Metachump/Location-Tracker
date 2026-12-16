// Offline sensitivity analysis. No SDK, credentials or network.
import {estimateListenerUsage} from './cost-model.mjs';

export function day({walkingMinutes, drivingMinutes, stillSeconds, starts = 4}) {
  const stillMinutes = 1440 - walkingMinutes - drivingMinutes;
  if (![walkingMinutes, drivingMinutes, stillMinutes].every(x => Number.isInteger(x) && x >= 0)
      || ![60, 600, 900].includes(stillSeconds)) throw new RangeError('Invalid daily schedule');
  const reportsPerPhone = Math.ceil(stillMinutes * 60 / stillSeconds)
    + walkingMinutes * 2 + drivingMinutes * 4;
  return estimateListenerUsage({reportsPerPhone, peerEventsPerPhone: reportsPerPhone,
    listenerStartsPerPhone: starts});
}
