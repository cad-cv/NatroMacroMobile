// Overview: the bar on top, and per clone its picture, what it is doing, planters, nectar and next trips.
// Entry points: addClone, drawClone, drawBand, drawBreeze (the countdown to the next snowflake, also shown in the settings).
'use strict';
const STEPS = ['Travel', 'Gather', 'Go home', 'Make honey']; // as in Overview.kt
const busy = i => !!i.macro || i.walking;
const gone = i => lost || !!i.offline; // i.offline: an account on another phone that does not answer, see Peers.kt
const upper = s => s.charAt(0).toUpperCase() + s.slice(1);
const span = s => { const m = Math.max(1, Math.round(s / 60)); return m < 60 ? `${m} min` : m % 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m / 60} h`; };
const clock = s => { const two = n => String(n).padStart(2, '0'), d = Math.floor(s / 86400); return `${d ? `${d} d ` : ''}${Math.floor(s / 3600) % 24}:${two(Math.floor(s / 60) % 60)}:${two(Math.floor(s) % 60)}`; };
const inTime = s => s <= 0 ? 'now' : `in ${span(s)}`;

function addClone(id) {
  const c = { id, seq: -1, fps: null, status: null, drawn: {} };
  const button = (text, onclick, className = '') => el('button', { textContent: text, onclick, className });
  c.img = el('img', { alt: `Live view of clone ${id}` });
  c.note = el('div', { className: 'note' });
  c.now = el('p', { className: 'state' }); c.detail = el('p', { className: 'dim' }); c.uptime = el('p', { className: 'dim uptime' });
  c.toggle = button('Start', async () => { c.toggle.disabled = true; await cmd(busy(c.status) ? `release ${id}` : `macro ${id} on`); c.toggle.disabled = gone(c.status); });
  c.health = el('p', { className: 'dim' });
  c.more = el('div', { className: 'row more', hidden: true },
    button('Join a server', () => { const link = prompt('Restart this clone and join this server:', 'roblox://placeId=1537690962'); if (link) cmd(`join ${id} ${link.trim()}`); }),
    c.walk = button('Walking test', () => cmd(`walk ${c.status.walking ? 'off' : 'on'} ${id}`)),
    c.panel = button('', () => cmd(`panel ${id} ${c.status.panel === 'off' ? 'on' : 'off'}`)),
    button('Restart the game', () => { if (confirm(`Close and restart clone ${id}? It leaves the game.`)) cmd(`restart ${id}`); }, 'warn'), c.health);
  const more = button('More', () => { c.more.hidden = !c.more.hidden; more.setAttribute('aria-expanded', !c.more.hidden); });
  more.setAttribute('aria-expanded', false);
  c.steps = STEPS.map(s => el('li', { textContent: s })); c.round = el('ol', { className: 'steps', 'aria-label': 'Steps of one round' }, ...c.steps);
  c.planters = el('div'); c.nectar = el('div'); c.trips = el('div', { className: 'trips' });
  c.take = button('Take control', () => show('control', id));
  const card = el('section', { className: 'clone', 'aria-label': `Clone ${id}`, onpointerenter: e => { if (e.pointerType === 'mouse') pointed = id; }, onpointerdown: () => { pointed = id; } },
    el('div', { className: 'top' }, el('h2', { textContent: `Clone ${id}` }), c.take), el('div', { className: 'view' }, c.img, c.note),
    el('div', { className: 'now' }, el('div', {}, c.now, c.detail, c.uptime), el('div', { className: 'row' }, c.toggle, button('Reports', () => show('reports', id)), button('Settings', () => show('settings', id)), more)),
    c.more, c.round, el('div', { className: 'two' }, c.planters, c.nectar), c.trips);
  $('overview').append(card);
  clones.set(id, c);
  stream(c); stream(c, true);
}

const frozen = i => i.frameAgeMs > 5000;
function saying(i) {
  const bag = i.bag === null ? null : Math.round(i.bag * 100), since = i.macroAgeS >= 60 ? `For ${span(i.macroAgeS)}.` : '';
  const sync = i.sync ? ` Tad sync: ${i.sync.field}, ${span(i.sync.left)} left.` : '';
  if (!i.macro) return i.walking ? ['Walking back and forth', 'The walking test runs until you stop it.'] : ['Stopped', i.planters.length ? 'Planters keep growing.' : ''];
  if (i.step === 1 && bag !== null) return [upper(i.macro), `Bag ${bag} % full.` + (i.leaveAt ? ` Goes home at ${i.leaveAt} %.` : '') + sync];
  if (i.step === 3 && bag !== null) return [upper(i.macro), `Bag ${bag} % left.` + sync];
  return [upper(i.macro), (since + sync).trim()];
}

function drawClone(c) {
  const i = c.status;
  if (!i) return;
  const [now, detail] = saying(i), active = busy(i), problem = /^problem /.test(i.macro);
  c.now.textContent = gone(i) && active ? `Was ${now.charAt(0).toLowerCase()}${now.slice(1)}` : now;
  c.now.className = problem ? 'state warn' : 'state';
  c.detail.textContent = i.offline && !lost ? `Its phone does not answer.${active ? ' It may still be running.' : ''}` : lost ? `Seen at ${seenAt.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}.${active ? ' It may still be running.' : ''}` : detail;
  c.uptime.hidden = !(i.uptimeS >= 0 && i.uptimeS !== null); // an account on a phone with an older version has none
  if (!c.uptime.hidden) c.uptime.textContent = `Macro uptime ${clock(i.uptimeS)}`;
  const old = lost ? performance.now() - lastAt : frozen(i) ? i.frameAgeMs : 0;
  c.note.textContent = old ? `Last picture, ${old < 90000 ? Math.round(old / 1000) + ' s' : span(old / 1000)} old` : upper(i.warnings.replaceAll('WARN:', '').replaceAll('-', ' ').trim());
  c.toggle.textContent = active ? 'Stop' : 'Start';
  c.toggle.className = active ? '' : 'go';
  c.walk.textContent = i.walking ? 'Stop the walking test' : 'Walking test';
  c.panel.textContent = i.panel === 'off' ? "Turn its phone's screen on" : "Turn its phone's screen off";
  c.panel.hidden = !i.panel || gone(i) || (i.panel === 'on' && !active); // none on a phone with an older version
  c.take.hidden = gone(i); c.toggle.disabled = gone(i);
  c.health.textContent = [i.package, c.fps === null || gone(i) ? '' : `${c.fps} fps`, i.ramMb < 0 ? '' : `${i.ramMb} MB RAM`, i.restarts ? `restarted ${i.restarts} times by itself` : 'no restarts', i.system ? `its phone: ${describe(i.system)}` : ''].filter(Boolean).join(', ');
  c.round.hidden = !i.macro;
  c.steps.forEach((li, n) => n === i.step ? li.setAttribute('aria-current', 'step') : li.removeAttribute('aria-current'));

  const line = (a, b) => el('div', { className: 'line' }, el('span', { textContent: a }), el('b', { textContent: b }));
  part(c, 'planters', i.planters.map(p => [p.name, p.field, p.left <= 0 ? 'ready' : span(p.left), p.grown]), rows => [el('h3', { textContent: 'Planters' }),
    rows.length ? el('div', { className: 'list' }, ...rows.map(([name, field, when, grown]) => { const bar = el('i'); bar.style.width = `${grown}%`;
      return el('div', { title: name }, line(field, when), el('div', { className: 'track' }, bar)); })) : el('p', { className: 'dim', textContent: 'None in the ground.' })]);
  part(c, 'nectar', i.nectar.map(n => [n.name, Math.round(n.level), n.least]), rows => [el('h3', { textContent: 'Nectar' }),
    rows.length ? el('div', { className: 'nectar' }, ...rows.map(([name, level, least]) => { // the mark on the bar is the level to keep
      const says = `${name} ${level}%${least === null ? '' : `, keep ${least}%`}`, fill = el('i'), bar = el('div', { className: 'track' }, fill);
      fill.style.width = `${level}%`; fill.style.background = COLORS[name];
      if (least !== null) { const mark = el('u'); mark.style.left = `${least}%`; bar.append(mark); }
      return el('div', { role: 'img', 'aria-label': says, title: says }, el('span', { textContent: name }), bar, el('b', { textContent: level })); }))
      : el('p', { className: 'dim', textContent: 'Shown once the game is on screen.' })]);
  part(c, 'trips', i.trips.map(t => [t.name, inTime(t.left)]), rows => rows.map(([name, when]) => el('span', {}, `${name} `, el('b', { textContent: when }))));
  c.trips.hidden = !i.trips.length;
}
/** Draws a list again only when it changed. */
function part(c, name, rows, draw) { const now = JSON.stringify(rows); if (c.drawn[name] !== now) { c.drawn[name] = now; c[name].replaceChildren(...draw(rows)); } }

let breeze = null, breezeAt = 0; // the newest state of the Cool Breeze timer, and when its next turn is on our clock
function breezeCame(b) { breeze = b ?? null; if (b) breezeAt = performance.now() + b.leftMs; }
function breezeSays() {
  if (!breeze) return '';
  if (!breeze.on) return breeze.stopped ? `Cool Breeze stopped: ${breeze.stopped}.` : 'Cool Breeze is off.';
  const s = Math.ceil((breezeAt - performance.now()) / 1000), when = s <= 0 ? 'now' : `in ${s} s`;
  return `Cool Breeze: ${breeze.next ? `Clone ${breeze.next} uses a snowflake ${when}` : `no clone can use a snowflake; next try ${when}`}.` + breeze.troubles.map(t => ` Clone ${t.id}: ${t.why}.`).join('');
}
function drawBreeze() {
  $('breeze').hidden = view !== 'overview' || lost || !$('login').hidden || !breeze || !breeze.on && !breeze.stopped;
  const text = lost ? '' : breezeSays();
  for (const e of [$('breeze'), $('breeze-says')]) if (e && e.textContent !== text) e.textContent = text;
}

function drawBand() {
  if (!$('login').hidden) return;
  const known = last ? last.instances : [], away = known.filter(i => i.offline), all = known.filter(i => !i.offline), on = all.filter(busy), off = all.filter(i => !busy(i)), stuck = all.filter(frozen);
  const group = known.length === 2 ? 'Both clones' : 'All clones', it = i => `Clone ${i.id}`;
  $('band').classList.toggle('lost', lost);
  $('title').textContent = lost ? 'No connection' : view === 'settings' ? 'Settings' : view === 'reports' ? 'Hourly reports' : !last ? 'Connecting…' : away.length ? `${away.map(it).join(' and ')} ${away.length > 1 ? 'are' : 'is'} offline` : stuck.length ? `${stuck.map(it).join(' and ')} shows no new pictures`
    : !off.length ? `${group} are running` : !on.length ? `${group} are stopped` : `${off.map(it).join(' and ')} is stopped`;
  const next = all.filter(i => i.macro).flatMap(i => [...i.trips.map(t => [t.left, `${it(i)} uses the ${t.name}`]), ...i.planters.map(p => [p.left, `${it(i)} harvests in ${p.field}`])]).sort((a, b) => a[0] - b[0])[0];
  $('sub').textContent = lost ? 'Trying again. Is Tailscale on, on both phones?' : view === 'overview' && next ? next[0] <= 0 ? `Due now: ${next[1]}` : `Next: ${next[1]} ${inTime(next[0])}` : '';
  $('phone').textContent = lost || !last || view !== 'overview' ? '' : describe(last.system);
  $('all').hidden = lost || !all.length || view !== 'overview';
  $('all').textContent = (on.length ? 'Stop ' : 'Start ') + (known.length === 2 ? 'both' : 'all');
  $('all').onclick = async () => { if (on.length) return cmd('release'); for (const i of all) await cmd(`macro ${i.id} on`); };
}
function describe(line) {
  const v = Object.fromEntries(line.split(' ').map(p => p.split('='))), out = [];
  if (v.cpu) out.push(`CPU ${Math.round(v.cpu)} °C`);
  if (v.battery) out.push(`battery ${Math.round(v.battery)} °C`);
  if (v.ramFreeMb) out.push(`${(v.ramFreeMb / 1024).toFixed(1)} GB free`);
  if (+v.throttle > 0) out.push(`slowing down from heat (level ${v.throttle} of 6)`);
  return out.join(', ');
}
