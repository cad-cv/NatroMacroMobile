// Settings of one clone. The phone sends the list (Options.kt), so names, limits and defaults live in one place; this file only
// arranges it: groups into tabs, and special forms for planters, nectar priorities and fields. Entry point: openSettings.
'use strict';
const TABS = { Planters: () => true, Fields: g => /^(Field \d$|AI gather$|Gather interrupt$|Token priority)/.test(g), Collect: g => g === 'Collect', Boost: g => g === 'Boost', 'Tad sync': g => g === 'Tad sync' || g === 'Pattern in a boosted field', 'Cool Breeze': g => g === 'Cool Breeze', Hotbar: g => g === 'Field dice' || g.startsWith('Hotbar slot'), Discord: g => g === 'Discord', General: g => g === 'General' };
const tabOf = group => Object.keys(TABS).findLast(t => TABS[t](group)); // Planters takes whatever is left
const MODES = ['Leave planters alone', 'You pick planter and field for each slot', 'Plants for the nectar you need most'];
let tab = 'Planters', list = null, listOf = 0;

async function openSettings() {
  drawWhich(openSettings);
  const others = [...clones.keys()].filter(id => id !== chosen);
  $('copy').hidden = !others.length;
  $('copy').replaceChildren(...others.map(other => {
    const b = el('button', { className: 'link', textContent: `Copy to clone ${other}`, onclick: async () => {
      if (!confirm(`Give clone ${other} the settings of clone ${chosen}? Its own move speed, hive, server link and Discord link stay.`)) return;
      if (await cmd(`copy ${chosen} ${other}`)) b.textContent = `Copied to clone ${other}`;
    } });
    return b;
  }));
  if (listOf !== chosen) { list = null; $('options').replaceChildren(); $('tabs').replaceChildren(); }
  await load();
}
async function load() {
  const id = chosen;
  try { const s = await (await api(`/settings?id=${id}`)).json(); if (id === chosen) { list = s; listOf = id; } } catch (e) { return say(e.message); }
  drawSettings();
}
/** Sends the changes one after the other, then draws what the phone has now: a new field brings new defaults, and a refused value goes back. */
async function save(...changes) {
  $('options').classList.add('busy');
  for (const [name, value] of changes) if (!await cmd(value === '' ? `unset ${listOf} ${name}` : `set ${listOf} ${name} ${value}`)) break;
  await load();
  $('options').classList.remove('busy');
}

function drawSettings() {
  const all = list.options, get = name => all.find(o => o.name === name), text = o => o.shown[o.choices.indexOf(o.value)] ?? o.value;
  const collected = all.filter(o => o.group === 'Collect' && o.value === '1').length;
  const sums = { Planters: text(get('PlanterMode')) + (get('nPreset') ? `, ${get('nPreset').value}` : ''), Fields: [1, 2, 3].map(n => get(`FieldName${n}`)?.value).filter(v => v && v !== 'None').join(', '),
    Collect: collected ? `${collected} on` : 'All off', Boost: [1, 2, 3].map(n => get(`FieldBooster${n}`).value).filter(v => v !== 'None').join(', ') || 'None', 'Tad sync': { Lead: 'Leads', Follow: 'Follows' }[get('TadSync')?.value] ?? 'Off', 'Cool Breeze': breeze?.on ? `Every ${breeze.every} s` : 'Off', Hotbar: [get('DiceSlot')?.value > 1 ? 'Dice' : '', ...[2, 3, 4, 5, 6, 7].filter(n => (get(`HotbarWhile${n}`)?.value ?? 'Never') !== 'Never')].filter(Boolean).join(', ') || 'Off', Discord: get('WebhookLink')?.saved ? 'On' : 'Off', General: `Speed ${get('MoveSpeedNum').value}` };
  $('tabs').replaceChildren(...Object.keys(TABS).map(t => el('button', { 'aria-pressed': t === tab, onclick: () => { tab = t; drawSettings(); } }, t, el('span', { textContent: sums[t] }))));

  const groups = new Map();
  for (const o of all) if (o.works && tabOf(o.group) === tab && !(o.group === 'Cool Breeze' && listOf === 1)) groups.set(o.group, [...groups.get(o.group) ?? [], o]);
  const out = [], after = [], focus = document.activeElement?.id;
  for (const [group, options] of groups) {
    if (group === 'Cool Breeze') out.push(section(`Clone ${listOf}`, el('div', { className: 'options' }, ...options.map(row))));
    else if (group.startsWith('Hotbar slot')) { const user = all.find(o => /^(Dice|Glitter|Enzymes|Snowflake|CoolBreeze)Slot$/.test(o.name) && o.value === group.slice(-1)); out.push(section(group, el('div', { className: 'options' }, ...(user ? options.filter(o => o.value !== o.default) : options[0].value === 'Never' ? [options[0]] : options).map(row)), ...user ? [el('p', { className: 'dim', textContent: `Used by: ${user.label} (${tabOf(user.group)}).` })] : [])); }
    else if (group === 'Nectar priority') out.push(priorities(options));
    else if (group === 'Planters it may use') out.push(section(group, el('div', { className: 'chips' }, ...options.map(o => chip(o, o.label.replace(/ Planter$/, '')))),
      el('p', { className: 'dim', textContent: 'Paper and Ticket planters are used up when placed.' })));
    else if (group === 'Planter fields') out.push(plantFields(options));
    else {
      const [special, plain] = [options.filter(o => o.name === 'PlanterMode' || o.name === 'nPreset' || o.secret), options.filter(o => o.name !== 'PlanterMode' && o.name !== 'nPreset' && !o.secret)];
      for (const o of special) out.push(o.secret ? secret(o) : o.name === 'nPreset' ? section('Preset', el('div', { className: 'chips' }, ...o.choices.map(v => pick(o, v, v)))) : modes(o));
      const rows = () => el('div', { className: 'options' }, ...plain.map(row));
      if (group === 'Planters') { if (get('PlanterMode').value !== '0') after.push(section('Harvest', rows())); }
      else if (plain.length) out.push(section(group, rows()));
    }
  }
  if (tab === 'Tad sync') out.splice(1, 0, el('p', { className: 'dim', textContent: 'One account leads. After it uses its field booster (Boost tab), it farms the boosted field for the 15 minutes the boost lasts, and every account that follows goes there too. Then all go back to their own fields.' }));
  if (tab === 'Hotbar') out.splice(1, 0, el('p', { className: 'dim', textContent: 'A field die boosts a random field. While gathering, the macro rolls until its own field is boosted, and again when the boost is over. This can use up many dice; after the limit it waits until the 15 minutes are over. With "Any blue field" it rolls for Blue Flower, Bamboo or Pine Tree, then this clone and every clone that follows in Tad sync go to the boosted one.' }));
  if (tab === 'Cool Breeze') out.splice(0, 0, ...breezeForm());
  if (tab === 'Discord') {
    const test = el('button', { textContent: 'Send a report now', disabled: !get('WebhookLink')?.saved, onclick: async () => { test.disabled = true; if (await cmd(`report ${listOf} send`)) test.textContent = 'Sent'; test.disabled = false; } });
    out.push(el('p', { className: 'dim', textContent: 'In Discord: channel settings, Integrations, Webhooks, New webhook, Copy link. The report comes after every 60 minutes in the game; a restart or a disconnect starts the hour again. "Problems" sends only what goes wrong; "All" sends every step. Every report is also kept for 7 days on the Reports page.' }), test);
  }
  const off = all.filter(o => !o.works && tabOf(o.group) === tab).map(o => o.label);
  const later = [...new Set(off), ...tab === 'General' ? list.later : []];
  out.push(...after, el('p', { className: 'dim', textContent: 'Changes save right away.' + (tab === 'Cool Breeze' ? '' : ' A running macro uses them from the next field on.') + (later.length ? ` Not working yet: ${later.join(', ')}.` : '') }));
  $('options').replaceChildren(...out);
  if (focus) $(focus)?.focus({ preventScroll: true });
}

const section = (title, ...rest) => el('section', {}, el('h3', { textContent: title }), ...rest);
const pick = (o, value, label) => el('button', { id: `o-${o.name}-${value}`, textContent: label, 'aria-pressed': o.value === value, onclick: () => save([o.name, value]) });
const chip = (o, label) => el('button', { id: `o-${o.name}`, textContent: label, 'aria-pressed': o.value === '1', onclick: () => save([o.name, o.value === '1' ? '0' : '1']) });

function modes(o) {
  return el('section', {}, el('h2', { textContent: o.label }), el('div', { className: 'modes', role: 'group', 'aria-label': o.label },
    ...o.choices.map((v, n) => { const b = pick(o, v, o.shown[n]); b.append(el('span', { textContent: MODES[n] ?? '' })); return b; })));
}

/** The timer belongs to this dashboard, not to one clone; only the hotbar slot is set per clone. */
function breezeForm() {
  if (!breeze) return [];
  const send = async line => {
    $('options').classList.add('busy');
    try { breezeCame(await (await api('/cmd', { method: 'POST', body: `breeze ${line}` })).json()); } catch (e) { say(e.message); }
    $('options').classList.remove('busy');
    if (tab === 'Cool Breeze') { drawSettings(); drawBreeze(); }
  };
  const on = el('input', { id: 'breeze-on', type: 'checkbox', role: 'switch', checked: breeze.on, onchange: () => send(on.checked ? 'on' : 'off') });
  const every = el('input', { id: 'breeze-every', type: 'number', min: 5, max: 60, step: 1, value: breeze.every, onchange: () => send(`every ${every.value.trim()}`) });
  const option = (input, text, control = input) => el('div', { className: 'option' }, el('label', { htmlFor: input.id, textContent: text }), control);
  const pressed = id => breeze.clones.includes(id);
  const chips = [...new Set([...clones.keys(), ...breeze.clones])].filter(id => id !== 1).sort((a, b) => a - b).map(id => el('button', { id: `breeze-${id}`, textContent: `Clone ${id}`, 'aria-pressed': pressed(id),
    disabled: pressed(id) && breeze.clones.length === 1, onclick: () => send(`clones ${(pressed(id) ? breeze.clones.filter(c => c !== id) : [...breeze.clones, id]).join()}`) }));
  return [section('All clones', el('div', { className: 'options' }, option(on, 'Auto maintain Cool Breeze', el('span', { className: 'switch' }, on, el('i'))), option(every, 'Seconds between snowflakes')),
    el('div', { className: 'chips lined', role: 'group', 'aria-label': 'Clones that take turns' }, el('span', { textContent: 'Take turns' }), ...chips)),
    el('p', { id: 'breeze-says', role: 'timer', textContent: breezeSays() }),
    el('p', { className: 'dim', textContent: 'The chosen clones use one snowflake in turn while their macros run. If one cannot, the others take its turns. It stops when all of them are out of snowflakes; switch it on again after a refill. Clone 1 never takes part. Choose the hotbar slot for each clone.' })];
}

/** One setting: a switch, a menu or a number, with a way back to the default. */
function row(o) {
  const yesNo = o.choices.length === 2 && o.choices[0] === '0', id = `o-${o.name}`;
  let input;
  if (yesNo) input = el('input', { type: 'checkbox', role: 'switch', checked: o.value === '1', onchange: () => save([o.name, input.checked ? '1' : '0']) });
  else if (o.choices.length) { input = el('select', { onchange: () => save([o.name, input.value]) }, ...o.choices.map((v, n) => el('option', { value: v, textContent: o.shown[n] ?? v }))); input.value = o.value; }
  else input = el('input', { type: 'number', min: o.min, max: o.max, step: 'any', value: o.value, onchange: () => save([o.name, input.value.trim()]) });
  input.id = id;
  const label = el('div', {}, el('label', { htmlFor: id, textContent: o.label }));
  if (!yesNo && o.saved && o.value !== o.default) label.append(el('button', { className: 'link', textContent: `Reset to ${o.shown[o.choices.indexOf(o.default)] ?? o.default}`, onclick: () => save([o.name, '']) }));
  return el('div', { className: 'option' }, label, yesNo ? el('span', { className: 'switch' }, input, el('i')) : input);
}

function secret(o) {
  const webhook = o.name === 'WebhookLink';
  const input = el('input', { id: `o-${o.name}`, type: 'password', autocomplete: 'off', placeholder: o.saved ? 'Saved (hidden)' : webhook ? 'Not set: nothing is sent' : 'Not set: joins a public server', onchange: () => { if (input.value.trim()) save([o.name, input.value.trim()]); } });
  return section(o.label, el('label', { htmlFor: input.id, className: 'dim', textContent: 'Stays on the worker phone and is never shown again.' }), input, ...o.saved ? [el('button', { textContent: 'Forget link', onclick: () => save([o.name, '']) })] : []);
}

/** Nectars in order of importance. Two places trade their values when one moves or when a nectar is chosen that is in the list already. */
function priorities(options) {
  const rows = options.filter(o => o.name.endsWith('priority')).map((o, i) => ({ nectar: o, least: options.find(x => x.name === `n${i + 1}minPercent`) }));
  const trade = (a, b) => save([rows[a].nectar.name, rows[b].nectar.value], [rows[a].least.name, rows[b].least.value], [rows[b].nectar.name, rows[a].nectar.value], [rows[b].least.name, rows[a].least.value]);
  return section('Which nectar comes first', el('ol', {}, ...rows.map(({ nectar, least }, i) => {
    const name = nectar.value, dot = el('i'), pct = el('b', { textContent: `${least.value}%` });
    dot.style.background = COLORS[name] ?? 'var(--fill)';
    const which = el('select', { id: `o-${nectar.name}`, 'aria-label': `Nectar ${i + 1}`, onchange: () => { const j = rows.findIndex(r => r.nectar.value === which.value); j >= 0 && which.value !== 'None' && (name !== 'None' || j > 0) ? trade(i, j) : save([nectar.name, which.value]); } },
      ...nectar.choices.map(v => el('option', { value: v, textContent: v })));
    which.value = name;
    const range = el('input', { id: `o-${least.name}`, type: 'range', min: 10, max: 90, step: 10, value: least.value, 'aria-label': `Keep ${name} above`, oninput: () => pct.textContent = `${range.value}%`, onchange: () => save([least.name, range.value]) });
    const move = (by, path, word) => el('button', { id: `o-${nectar.name}-${word}`, 'aria-label': `Move ${name} ${word}`, disabled: !rows[i + by] || [name, rows[i + by].nectar.value].includes('None'), onclick: () => trade(i, i + by) }, icon(path));
    return el('li', { className: 'priority' }, dot, which, el('label', {}, el('span', { className: 'dim', textContent: 'Keep above' }), range, pct), el('span', { className: 'row' }, move(-1, 'M3 10 L8 5 L13 10', 'up'), move(1, 'M3 6 L8 11 L13 6', 'down')));
  })));
}

/** "Rose (Motivating)" and so on, one line per nectar. */
function plantFields(options) {
  const lines = new Map();
  for (const o of options) { const [, field, nectar] = o.label.match(/^(.*) \((.*)\)$/) ?? [, o.label, 'Other']; lines.set(nectar, [...lines.get(nectar) ?? [], chip(o, field)]); }
  return section('Fields it may plant in', ...[...lines].map(([nectar, chips]) => el('div', { className: 'chips lined' }, el('span', { textContent: nectar }), ...chips)));
}
