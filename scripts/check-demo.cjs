const assert = require('node:assert/strict');
const store = require('../docs/demo.js');
async function check() {
  let time = Date.parse('2026-04-04T12:30:00Z');
  let sequence = 0;
  const api = store(() => time, () => String(++sequence));
  const shows = await api('screenings');
  assert.equal(shows.length, 63);
  const hold = () => api('bookings', 'POST', {screeningId: 1, seats: ['C4', 'C5']});
  const available = async id => (await api('screenings/' + id + '/seats')).filter(s => s.available).length;
  const first = await hold();
  assert.equal(first.totalCents, 2200);
  assert.equal(await available(1), 58);
  assert.equal(await available(2), 60);
  await assert.rejects(hold(), {status: 409});
  await api('bookings/' + first.id, 'DELETE');
  assert.equal(await available(1), 60);
  const expired = await hold();
  time += 300001;
  await assert.rejects(api('bookings/' + expired.id + '/confirm', 'POST'), {status: 409});
  const confirmed = await hold();
  await api('bookings/' + confirmed.id + '/confirm', 'POST');
  time += 300001;
  assert.equal(await available(1), 58);
  console.log('Browser simulation checks passed');
}
check().catch(error => { console.error(error); process.exitCode = 1; });
