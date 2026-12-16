import {day} from './usage-scenarios.mjs';

const mixed = {walkingMinutes: 60, drivingMinutes: 60};
console.log('Two phones per day. Illustrative reads and writes only. No cloud access.');
console.table({
  'Mixed / 1 min still': day({...mixed, stillSeconds: 60}),
  'Mixed / 75 sec still': day({...mixed, stillSeconds: 75}),
  'Mixed / 10 min still': day({...mixed, stillSeconds: 600}),
  'Mixed / 15 min still': day({...mixed, stillSeconds: 900}),
  'Mixed / 100 starts': day({...mixed, stillSeconds: 600, starts: 100}),
  'Continuous driving': day({walkingMinutes: 0, drivingMinutes: 1440, stillSeconds: 600})
});
