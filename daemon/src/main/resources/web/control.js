// Control: one clone full screen, with taps, drags, wheel and keys. Taking control stops its macro; leaving asks what to do with it.
// Entry points: beginControl, endControl (both called by show() in app.js).
'use strict';
let controlled = null; // the clone that gets keys and taps, or null

function beginControl() {
  controlled = chosen;
  const wasOn = !!clones.get(controlled).status.macro;
  cmd(`release ${controlled}`);
  document.activeElement?.blur();
  $('controlled').textContent = `Clone ${controlled}`;
  $('again').textContent = wasOn ? 'Start macro again' : 'Done';
  $('leave').hidden = !wasOn;
  $('again').onclick = () => { const id = controlled; leave(); if (wasOn) keyQueue = keyQueue.then(() => cmd(`macro ${id} on`)); }; // after the last "up"
  $('leave').onclick = leave;
}
const leave = () => { endControl(); history.back(); };
function endControl() {
  if (controlled === null) return;
  liftAll();
  const id = controlled;
  controlled = null;
  keyQueue = keyQueue.then(() => cmd(`release ${id}`));
  URL.revokeObjectURL($('big').src); $('big').removeAttribute('src'); // the next clone must not start with this one's picture
}

// --- fingers and mouse on the picture. Left clicks go as touches: a mouse click switches Roblox to its other camera mode. ---
{
  const stage = document.querySelector('.stage'), W = 960, H = 540;
  /** Game coordinates, or null beside the picture. */
  const at = (e, clamp) => {
    const r = $('big').getBoundingClientRect(), k = Math.min(r.width / W, r.height / H);
    const x = (e.clientX - r.left - (r.width - W * k) / 2) / k, y = (e.clientY - r.top - (r.height - H * k) / 2) / k;
    if (!clamp && (x < 0 || y < 0 || x >= W || y >= H)) return null;
    return [Math.round(Math.min(Math.max(x, 0), W - 1)), Math.round(Math.min(Math.max(y, 0), H - 1))];
  };
  let from = null, wheel = 0, wheelAt, wheelTimer = null;
  stage.onpointerdown = e => { const p = at(e); if (!p || from) return; e.preventDefault(); stage.setPointerCapture(e.pointerId); from = { p, t: performance.now(), right: e.button === 2, id: e.pointerId }; };
  stage.onpointercancel = () => from = null;
  stage.onpointerup = e => {
    if (!from || e.pointerId !== from.id || controlled === null) return;
    const [x, y] = from.p, [x2, y2] = at(e, true), ms = Math.round(Math.min(Math.max(performance.now() - from.t, 100), 5000));
    cmd(Math.hypot(x2 - x, y2 - y) < 6 ? `click ${controlled} ${x} ${y} ${from.right ? 'right' : 'touch'}` : `drag ${controlled} ${x} ${y} ${x2} ${y2} ${ms} touch`);
    from = null;
  };
  stage.oncontextmenu = e => e.preventDefault();
  stage.addEventListener('wheel', e => {
    const p = at(e);
    if (!p) return;
    e.preventDefault(); wheel += e.deltaY < 0 ? 1 : -1; wheelAt = p;
    wheelTimer ??= setTimeout(() => { if (wheel && controlled !== null) cmd(`wheel ${controlled} ${wheelAt[0]} ${wheelAt[1]} ${Math.max(-10, Math.min(10, wheel))}`); wheel = 0; wheelTimer = null; }, 120);
  }, { passive: false });
}

// --- keys: repeated "hold" while pressed; the phone lets go by itself if we stop repeating ---
const pressed = new Map();
let keyQueue = Promise.resolve(), keysWaiting = 0; // one at a time, so a late "hold" can never overtake its "up"
const keyCmd = line => { keysWaiting++; keyQueue = keyQueue.then(() => cmd(line)).finally(() => keysWaiting--); };
const NAMES = { ' ':'SPACE', ',':'COMMA', '.':'PERIOD', '/':'SLASH', Shift:'SHIFT', Enter:'ENTER', Escape:'ESC', PageUp:'PGUP', PageDown:'PGDN', ArrowUp:'UP', ArrowDown:'DOWN', ArrowLeft:'LEFT', ArrowRight:'RIGHT' };
const keyName = e => NAMES[e.key] || (/^[a-z0-9]$/i.test(e.key) ? e.key.toUpperCase() : null);
const padButtons = new Map();
function press(k) {
  if (pressed.has(k) || controlled === null) return;
  const id = controlled, hold = () => keyCmd(`hold ${id} ${k}`);
  hold();
  pressed.set(k, { id, timer: setInterval(() => { if (keysWaiting < 2) hold(); }, 300) });
  drawKeys();
}
function lift(k) { const p = pressed.get(k); if (!p) return; clearInterval(p.timer); pressed.delete(k); keyCmd(`key ${p.id} ${k} up`); drawKeys(); }
const liftAll = () => [...pressed.keys()].forEach(lift);
function drawKeys() { $('held').textContent = pressed.size ? `Holding ${[...pressed.keys()].join(' + ')}` : 'No key held'; for (const [k, b] of padButtons) b.classList.toggle('down', pressed.has(k)); }
addEventListener('keydown', e => { if (controlled === null || e.ctrlKey || e.metaKey || e.altKey || e.target.tagName === 'BUTTON' && [' ', 'Enter'].includes(e.key)) return; const k = keyName(e); if (k) { e.preventDefault(); if (!e.repeat) press(k); } });
addEventListener('keyup', e => { const k = keyName(e); if (k) lift(k); });
addEventListener('blur', liftAll);

function pad(where, k, label, col, row, path) {
  const b = el('button', { tabIndex: -1, 'aria-label': label }, path ? icon(path, 24, 24) : label);
  b.style.gridColumn = col; b.style.gridRow = row;
  b.onpointerdown = e => { e.preventDefault(); b.setPointerCapture(e.pointerId); press(k); };
  b.onpointerup = b.onpointercancel = () => lift(k);
  b.oncontextmenu = e => e.preventDefault();
  padButtons.set(k, b);
  $(where).append(b);
}
pad('moves', 'W', 'Forward', 2, 1, 'M5 15 L12 8 L19 15'); pad('moves', 'A', 'Left', 1, 2, 'M15 5 L8 12 L15 19');
pad('moves', 'S', 'Back', 2, 2, 'M5 9 L12 16 L19 9'); pad('moves', 'D', 'Right', 3, 2, 'M9 5 L16 12 L9 19');
pad('actions', 'I', 'Zoom in', 2, 1); pad('actions', 'O', 'Zoom out', 3, 1); pad('actions', 'COMMA', 'Turn left', 2, 2); pad('actions', 'PERIOD', 'Turn right', 3, 2);
pad('actions', 'E', 'Use (E)', 1, 3); pad('actions', 'SPACE', 'Jump', '2 / span 2', 3);
drawKeys();
