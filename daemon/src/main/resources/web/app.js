// Dashboard core: the key, requests to the phone, which view is open, the status loop and the live pictures.
// overview.js, settings.js, reports.js and control.js add their parts; index.html calls start() when all are loaded.
'use strict';
const $ = id => document.getElementById(id);
// The key arrives after #, which browsers never send to a server; keep it here and take it out of the address bar.
if (location.hash.length > 20) { localStorage.bssKey = location.hash.slice(1); history.replaceState(null, '', '/'); }
let key = localStorage.bssKey || '';
let view = 'overview', chosen = 1;      // chosen: the clone in the settings and control views
let last = null, lastAt = 0, lost = false; // the newest /status and when it came
const clones = new Map();               // id -> { id, status, seq, frames, fps, ...card } , see overview.js

async function api(path, options = {}) {
  const r = await fetch(path, { ...options, headers: { 'X-Token': key } });
  if (r.status === 401) { showLogin(true); throw new Error('Wrong or missing key'); }
  if (!r.ok) throw new Error(await r.text());
  return r;
}
let messageTimer;
function say(text) { $('message').textContent = text; clearTimeout(messageTimer); messageTimer = setTimeout(() => $('message').textContent = '', 6000); }
/** Sends a daemon command; true if it worked. */
const cmd = line => api('/cmd', { method: 'POST', body: line }).then(() => true, e => { say(e.message); return false; });
const sleep = ms => new Promise(r => setTimeout(r, ms));
function el(tag, props = {}, ...children) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) if (k.includes('-') || k === 'role') e.setAttribute(k, v); else e[k] = v;
  e.append(...children);
  return e;
}
/** A small line drawing, such as an arrow. */
function icon(path, size = 16, box = 16) {
  const NS = 'http://www.w3.org/2000/svg', s = document.createElementNS(NS, 'svg'), p = document.createElementNS(NS, 'path');
  for (const [k, v] of Object.entries({ width: size, height: size, viewBox: `0 0 ${box} ${box}`, fill: 'none', stroke: 'currentColor', 'stroke-width': 2.4, 'stroke-linecap': 'round', 'stroke-linejoin': 'round', 'aria-hidden': 'true' })) s.setAttribute(k, v);
  p.setAttribute('d', path); s.append(p);
  return s;
}
const COLORS = { Comforting: '#7e9eb3', Motivating: '#937db3', Satisfying: '#b398a7', Refreshing: '#78b375', Invigorating: '#b35951' }; // the game's own

function showLogin(on) { $('login').hidden = !on; for (const id of ['overview', 'settings', 'reports', 'control']) $(id).hidden = on || view !== id; if (on) $('title').textContent = 'BSS dashboard'; }
/** Opens a view. The browser's Back button returns to the overview. */
function show(name, id = chosen, remember = true) {
  if (view === 'control' && name !== 'control') endControl();
  if (remember && name !== view) name === 'overview' ? history.replaceState(null, '', '/') : history.pushState({ name, id }, '', '/');
  view = name; chosen = id;
  for (const c of clones.values()) c.seq = -1; // fetch a picture at once, also if the game stands still
  showLogin(!key);
  $('back').hidden = $('which').hidden = name !== 'settings' && name !== 'reports';
  $('copy').hidden = name !== 'settings';
  scrollTo(0, 0);
  if (name === 'settings') openSettings();
  if (name === 'reports') openReports();
  if (name === 'control') beginControl();
  drawBand();
}
/** The buttons that switch to another clone's settings or reports. */
function drawWhich(open) { $('which').replaceChildren(...[...clones.keys()].map(id => el('button', { textContent: `Clone ${id}`, 'aria-pressed': id === chosen, onclick: () => { chosen = id; open(); } }))); }
addEventListener('popstate', () => $('zoom').hidden ? show('overview', chosen, false) : closeZoom());

async function statusLoop() {
  while (true) {
    if (!document.hidden && $('login').hidden) {
      try {
        const s = await (await api('/status')).json(), now = performance.now();
        for (const i of s.instances) {
          if (!clones.has(i.id)) addClone(i.id);
          const c = clones.get(i.id);
          if (c.status && !lost && i.frames >= c.status.frames) c.fps = Math.round((i.frames - c.status.frames) * 1000 / (now - lastAt));
          c.status = i;
        }
        last = s; lastAt = now; lost = false; seenAt = new Date();
      } catch { lost = true; } // an old picture must never look live; the overview says so
      if ($('login').hidden) { drawBand(); for (const c of clones.values()) drawClone(c); }
    }
    await sleep(1500);
  }
}
let seenAt = null;

/** Live pictures: ask for the next one only after the last one arrived, so a slow link just means fewer pictures. */
async function stream(c) {
  while (true) {
    const big = view === 'control' && chosen === c.id;
    if (document.hidden || !$('login').hidden || !(big || view === 'overview')) { await sleep(200); continue; }
    const began = performance.now(), img = big ? $('big') : c.img;
    try {
      const width = big ? 960 : c.img.clientWidth * Math.min(devicePixelRatio, 2) > 700 ? 720 : 480;
      const r = await api(`/frame?id=${c.id}&w=${width}&after=${c.seq}`);
      if (r.status === 200 && (!big || view === 'control' && chosen === c.id)) {
        c.seq = +r.headers.get('X-Frame');
        const url = URL.createObjectURL(await r.blob()), old = img.src;
        img.src = url; await img.decode().catch(() => {});
        if (old) URL.revokeObjectURL(old);
      }
    } catch { await sleep(1500); c.seq = -1; }
    await sleep(Math.max(0, (big ? 100 : 400) - (performance.now() - began)));
  }
}

function start() {
  $('back').prepend(icon('M10 3 L5 8 L10 13')); $('earlier').append(icon('M10 3 L5 8 L10 13')); $('later').append(icon('M6 3 L11 8 L6 13'));
  $('back').onclick = () => history.state ? history.back() : show('overview');
  $('login').onsubmit = e => { e.preventDefault(); key = localStorage.bssKey = $('key').value.trim().split('#').pop(); show('overview', chosen, false); };
  showLogin(!key);
  statusLoop();
}
