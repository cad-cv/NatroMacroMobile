// Reports of one clone: a bar per kept hour, and below it the picture of the chosen hour as sent to Discord. Reports.kt keeps them.
// Entry point: openReports (called by show() in app.js).
'use strict';
const NOW = 'now';                 // the hour that is still running; its picture is drawn when asked for
const pictures = new Map();        // "clone/hour" -> object URL of a finished hour; those never change
let hours = [], hour = null, asked = 0;

async function openReports() {
  drawWhich(openReports);
  closeZoom();
  const id = chosen, mine = ++asked;
  $('hours').replaceChildren(el('p', { className: 'dim', textContent: 'Loading…' })); $('sheet').hidden = true;
  let kept;
  try { kept = await (await api(`/reports?id=${id}`)).json(); }
  catch (e) { if (mine === asked) $('hours').replaceChildren(el('p', { className: 'dim', textContent: e.message === 'not found' ? `Clone ${id}'s phone has an older version without this page.` : e.message })); return; }
  if (mine !== asked) return;
  hours = [...kept.list, ...kept.on ? [{ at: NOW, start: kept.since || Math.floor(Date.now() / 1000) }] : []];
  if (!hours.length) return $('hours').replaceChildren(el('p', { className: 'dim', textContent: 'No reports yet. One is kept after every 60 minutes in the game.' }));
  choose((hours.findLast(h => h.at !== NOW) ?? hours[0]).at);
  $('hours').querySelector('.bars').scrollLeft = 1e6; // the newest are on the right
}

const hourOf = s => new Date(s * 1000).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
const dayOf = (s, weekday = 'short') => new Date(s * 1000).toLocaleDateString('en-GB', { weekday, day: 'numeric', month: 'short' });
/** FormatNumber of Natro, as on the picture. */
function honeyOf(n) { const [name, unit] = [['T', 1e12], ['B', 1e9], ['M', 1e6]].find(u => n >= u[1]) ?? ['', 1], v = n / unit; return unit === 1 ? Math.round(v).toLocaleString('en-US') : `${v.toFixed(v >= 100 ? 1 : v >= 10 ? 2 : 3)} ${name}`; }

function drawHours() {
  const done = hours.filter(h => h.at !== NOW), most = Math.max(1, ...done.map(h => h.earned ?? 0)), today = done.filter(h => h.start * 1000 > Date.now() - 864e5);
  const old = $('hours').querySelector('.bars')?.scrollLeft;
  let day = '';
  const bars = hours.map(h => {
    const fill = el('i'), first = dayOf(h.start) !== day && (day = dayOf(h.start));
    fill.style.height = h.at === NOW ? '100%' : `${Math.max(3, (h.earned ?? 0) / most * 100)}%`;
    return el('button', { className: h.at === NOW ? 'bar now' : 'bar', 'aria-pressed': h.at === hour, 'aria-label': h.at === NOW ? 'The hour so far' : `${dayOf(h.start)} ${hourOf(h.start)}, ${h.text || 'honey not read'}`, onclick: () => choose(h.at) },
      el('u', { textContent: first || '' }), el('span', {}, fill), el('b', { textContent: h.at === NOW ? 'Now' : hourOf(h.start).slice(0, 2) }));
  });
  $('hours').replaceChildren(el('div', { className: 'head' }, el('h3', { textContent: 'Honey per hour' }), el('span', { className: 'dim', textContent: today.length ? `${honeyOf(today.reduce((sum, h) => sum + (h.earned ?? 0), 0))} in the last 24 hours` : '' })), el('div', { className: 'bars' }, ...bars));
  if (old !== undefined) $('hours').querySelector('.bars').scrollLeft = old;
}

async function choose(at) {
  hour = at; drawHours();
  const n = hours.findIndex(h => h.at === at), h = hours[n], id = chosen, name = `${id}/${at}`, img = $('report'), mine = ++asked;
  const step = (b, by) => { b.disabled = !hours[n + by]; b.onclick = () => choose(hours[n + by].at); };
  step($('earlier'), -1); step($('later'), 1);
  $('sheet').hidden = false;
  $('when').textContent = at === NOW ? 'This hour so far' : `${dayOf(h.start, 'long')}, ${hourOf(h.start)} to ${hourOf(Math.min(h.start + 3600, h.at))}`;
  const all = h.gather + h.convert + h.other, share = s => `${Math.round(s / all * 100)}%`;
  $('facts').textContent = at === NOW ? 'Drawn when you open it.' : [h.text ? `${h.text} honey` : 'Honey not read', all ? `gathering ${share(h.gather)}, making honey ${share(h.convert)}` : '', all < 3300 ? `macro on for ${span(all)}` : '', h.disconnects ? `${h.disconnects} disconnects` : ''].filter(Boolean).join(' · ');
  $('state').textContent = ''; img.classList.add('old');
  try {
    let url = pictures.get(name);
    if (!url) {
      $('state').textContent = 'Loading the picture…';
      url = URL.createObjectURL(await (await api(`/report?id=${id}&at=${at}`)).blob());
      if (at !== NOW) { pictures.set(name, url); if (pictures.size > 24) { const [oldest] = pictures.keys(); URL.revokeObjectURL(pictures.get(oldest)); pictures.delete(oldest); } }
    }
    if (mine !== asked) return;
    img.src = url; img.alt = `Report of clone ${id}, ${$('when').textContent}`;
    await img.decode().catch(() => {});
    if (mine === asked) { $('state').textContent = ''; img.classList.remove('old'); }
  } catch (e) { if (mine === asked) $('state').textContent = e.message; }
}

/** The picture in its own size, to scroll around in: its small print cannot be read at the width of a phone. */
function zoom() {
  if (!$('report').src || $('report').classList.contains('old')) return;
  history.pushState({ name: 'reports', zoom: true }, '', '/'); // so that Back closes it
  $('zoomed').src = $('report').src; $('zoom').hidden = false; $('zoom').focus();
}
const closeZoom = () => { $('zoom').hidden = true; };
$('enlarge').onclick = zoom;
$('zoom').onclick = () => history.back();
addEventListener('keydown', e => { if (e.key === 'Escape' && !$('zoom').hidden) history.back(); });
