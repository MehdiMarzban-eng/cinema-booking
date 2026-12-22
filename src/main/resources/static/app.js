const el = id => document.getElementById(id);
const money = cents => '$' + (cents / 100).toFixed(2);
const date = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'America/Edmonton', weekday: 'short', month: 'short', day: 'numeric',
  hour: 'numeric', minute: '2-digit'
});
let shows, show, seats = [], selection = new Set(), ticket, busy = false;

async function api(path, method = 'GET', body) {
  const response = await fetch('/api/' + path, {
    method, cache: 'no-store',
    headers: body ? {'Content-Type': 'application/json'} : {},
    body: JSON.stringify(body)
  });
  const result = await response.json();
  if (!response.ok) {
    const error = new Error(result.detail || 'Could not complete your request.');
    error.status = response.status;
    throw error;
  }
  return result;
}

function render() {
  const held = ticket?.state === 'HELD';
  const done = ticket?.state === 'CONFIRMED';
  const locked = busy || !!ticket;
  for (const button of el('films').children) {
    button.disabled = locked;
    button.setAttribute('aria-pressed', +button.value === show.filmId);
  }
  el('show').disabled = locked;
  el('title').textContent = show.title;
  el('hall').textContent = show.auditorium + ' · ' + money(show.priceCents) + ' each';
  el('chosen').textContent = [...selection].join(', ') || 'None';
  el('price').textContent = money(ticket?.totalCents ?? selection.size * show.priceCents);
  el('action').disabled = busy || (!selection.size && seats.length > 0);
  el('action').textContent = done ? 'Book another show' : held ? 'Confirm booking' :
    !seats.length ? 'Retry' : 'Hold seats';
  el('cancel').hidden = !held;
  el('cancel').disabled = busy;
  for (const b of el('map').querySelectorAll('button')) {
    const selected = selection.has(b.value);
    b.disabled = locked || b.classList.contains('taken') || (!selected && selection.size >= 8);
    b.setAttribute('aria-pressed', selected);
  }
}

async function loadSeats(message = '') {
  busy = true;
  ticket = null;
  selection.clear();
  seats = [];
  el('map').replaceChildren();
  el('message').textContent = 'Loading seats…';
  render();
  try {
    seats = await api('screenings/' + show.id + '/seats');
    for (const {seat, available} of seats) {
      const number = seat.slice(1);
      if (number === '1') {
        const row = document.createElement('span');
        row.textContent = seat[0];
        el('map').append(row);
      }
      const b = document.createElement('button');
      b.value = seat;
      b.textContent = available ? number : '×';
      b.setAttribute('aria-label', available ? seat : seat + ' taken');
      if (number === '6') b.dataset.aisle = '';
      if (!available) b.className = 'taken';
      b.onclick = () => {
        if (selection.has(seat)) selection.delete(seat);
        else selection.add(seat);
        el('message').textContent = 'Choose up to 8 seats. Holds last up to 5 minutes.';
        render();
      };
      el('map').append(b);
    }
    el('message').textContent = message || 'Choose up to 8 seats. Holds last up to 5 minutes.';
  } catch {
    el('message').textContent = 'Unable to load seats. Please retry.';
  } finally {
    busy = false;
    render();
  }
}

function chooseFilm(filmId) {
  const options = shows.filter(s => s.filmId === filmId);
  el('show').replaceChildren(...options.map(s => new Option(date.format(new Date(s.startsAt)), s.id)));
  show = options[0];
  return loadSeats();
}

async function change(cancel = false) {
  if (busy) return;
  if (ticket?.state === 'CONFIRMED' || !seats.length) return loadSeats();
  busy = true;
  render();
  try {
    if (!ticket) {
      ticket = await api('bookings', 'POST', {screeningId: show.id, seats: [...selection]});
      countdown();
    } else if (cancel) {
      await api('bookings/' + ticket.id, 'DELETE');
      return await loadSeats('Seats released.');
    } else {
      ticket = await api('bookings/' + ticket.id + '/confirm', 'POST');
      el('message').textContent = 'Confirmed · Ticket ' + ticket.id.slice(0, 8).toUpperCase();
    }
  } catch (error) {
    if ([404,409].includes(error.status)) return await loadSeats(error.message);
    el('message').textContent = 'Request failed. Retry or refresh to check availability.';
  } finally {
    busy = false;
    render();
  }
}

function countdown() {
  if (ticket?.state !== 'HELD') return;
  const seconds = Math.ceil((Date.parse(ticket.expiresAt) - Date.now()) / 1000);
  if (seconds <= 0) {
    if (!busy) loadSeats('Your hold expired. Choose seats again.');
    return;
  }
  el('message').textContent = 'Held for ' + Math.floor(seconds / 60) + ':' +
    String(seconds % 60).padStart(2, '0') + ' · Confirm before time runs out.';
}

async function start() {
  shows = await api('screenings');
  if (!shows.length) throw Error('No screenings');
  for (const film of new Map(shows.map(s => [s.filmId, s])).values()) {
    const button = document.createElement('button');
    button.value = film.filmId;
    const art = document.createElement('img');
    art.src = '/film-' + film.filmId + '.svg';
    art.alt = '';
    const label = document.createElement('div');
    const title = document.createElement('b');
    title.textContent = film.title;
    const info = document.createElement('small');
    info.textContent = film.genre + ' · ' + film.minutes + ' min';
    label.append(title, info);
    button.append(art, label);
    button.onclick = () => chooseFilm(film.filmId);
    el('films').append(button);
  }
  el('loading').hidden = true;
  el('booking').hidden = false;
  el('show').onchange = event => {
    show = shows.find(s => s.id === +event.target.value);
    loadSeats();
  };
  el('action').onclick = () => change();
  el('cancel').onclick = () => change(true);
  setInterval(() => { if (!busy) countdown(); }, 1000);
  await chooseFilm(shows[0].filmId);
}
start().catch(() => { el('loading').textContent = 'No screenings available. Refresh to try again.'; });
