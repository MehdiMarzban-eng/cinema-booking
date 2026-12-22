// Local to this page. Production-style transactions live in BoxOffice.java.
function demoStore(now, uuid) {
  const films = [['After Orbit', 'Science fiction', 114], ['Low Tide', 'Drama', 98],
                 ['Night Shift', 'Mystery', 106]];
  const shows = [];
  const bookings = new Map();
  const clock = new Intl.DateTimeFormat('en-CA', {
    hour: '2-digit', hourCycle: 'h23', timeZone: 'America/Edmonton'
  });
  const hour = 3600000;
  const start = Math.floor(now() / hour) * hour;
  for (let time = start + hour; time <= start + 168 * hour; time += hour) {
    const local = Number(clock.format(time));
    if (![15, 18, 21].includes(local)) continue;
    films.forEach(([title, genre, minutes], i) => shows.push({
      id: shows.length + 1, filmId: i + 1, title, genre, minutes,
      auditorium: 'Screen ' + (i + 1), startsAt: new Date(time).toISOString(),
      priceCents: local === 15 ? 1100 : 1500
    }));
  }

  function conflict() {
    throw Object.assign(Error('Hold expired or seats unavailable. Choose again.'), {status: 409});
  }

  return async function request(path, method = 'GET', body) {
    for (const [id, item] of bookings) {
      if (item.state === 'HELD' && Date.parse(item.expiresAt) <= now()) bookings.delete(id);
    }
    if (path === 'screenings') return shows.filter(s => Date.parse(s.startsAt) > now());
    const [resource, id, action] = path.split('/');
    if (resource === 'screenings' || path === 'bookings') {
      const show = shows.find(s => s.id === (body?.screeningId ?? Number(id)));
      if (!show || Date.parse(show.startsAt) <= now()) conflict();
      const taken = new Set([...bookings.values()].filter(b => b.screeningId === show.id)
        .flatMap(b => b.seats));
      const map = Array.from({length: 60}, (_, i) => {
        const seat = 'ABCDEF'[Math.floor(i / 10)] + (i % 10 + 1);
        return {seat, available: !taken.has(seat)};
      });
      if (resource === 'screenings') return map;
      const seats = body.seats;
      if (!seats.length || seats.length > 8 || new Set(seats).size !== seats.length ||
          seats.some(s => !map.some(m => m.seat === s && m.available))) conflict();
      const item = {id: uuid(), screeningId: show.id, seats: [...seats], state: 'HELD',
        expiresAt: new Date(Math.min(now() + 300000, Date.parse(show.startsAt))).toISOString(),
        totalCents: seats.length * show.priceCents};
      bookings.set(item.id, item);
      return item;
    }
    const item = bookings.get(id);
    if (!item) conflict();
    if (method === 'DELETE') {
      if (item.state !== 'HELD') conflict();
      bookings.delete(id);
      return {...item, state: 'CANCELLED'};
    }
    if (action === 'confirm') item.state = 'CONFIRMED';
    return item;
  };
}

const demoApi = demoStore(Date.now, () => crypto.randomUUID());
if (typeof module !== 'undefined') module.exports = demoStore;
