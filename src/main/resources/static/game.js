const $ = id => document.getElementById(id);
const canvas = $('map'), g = canvas.getContext('2d');
const base = document.createElement('canvas'), b = base.getContext('2d');  // streets, redrawn only when the view changes
const heat = document.createElement('canvas'), h = heat.getContext('2d');  // red haze over the infected parts, 25 m per pixel
const stains = document.createElement('canvas'), st = stains.getContext('2d');  // where people got bitten, 4 m per pixel
const CITY = { w: 9225, h: 8000 }, HEAT = 25, STAIN = 4;
heat.width = CITY.w / HEAT; heat.height = CITY.h / HEAT; stains.width = CITY.w / STAIN; stains.height = CITY.h / STAIN;
const calmMotion = matchMedia('(prefers-reduced-motion: reduce)').matches;

const roads = [0, 1, 2, 3].map(() => new Path2D()), water = new Path2D();
const ROAD = [['#a07f9e', 15], ['#8a6c90', 12], ['#5f4a70', 7], ['#43344f', 3]];
const view = { x: 4700, y: 4000, zoom: 0.16 };
const CHARACTERS_FROM = 1.1;  // from this zoom on people are characters instead of dots

// Same order as look() in GameView.java; later ones are drawn on top.
const LOOKS = [
  { name: 'calm', color: '#f6dba6', size: 1 }, { name: 'hiding', color: '#94809f', size: 1 }, { name: 'leaving', color: '#4fe08f', size: 1.6 },
  { name: 'frozen', color: '#d99bff', size: 2 }, { name: 'running', color: '#62c8ff', size: 1.7 }, { name: 'bitten', color: '#ff9d2e', size: 2 },
  { name: 'zombie', color: '#ff3048', size: 2.1 }];
const BITTEN = 5, ZOMBIE = 6;

// Radius is what the circle around the mouse shows, in metres.
const TOOLS = {
  POLICE: { name: 'Police', color: '#6ea8ff', radius: 50, hint: '10 officers shoot everything within 50 m. Gunfire attracts zombies from 450 m.' },
  SIREN: { name: 'Siren', color: '#ff7a7a', radius: 40, hint: 'Lures zombies here from far away for 15 minutes. Put it next to your police.' },
  BARRICADE: { name: 'Barricade', color: '#ffc83d', radius: 40, hint: 'Closes every street in the circle, for people too. Zombies tear it down in time.' },
  BLOW_BRIDGE: { name: 'Blow bridge', color: '#ff9440', radius: 90, hint: 'Destroys the nearest bridge and everyone on it. Very loud.' },
  EVACUATE: { name: 'Evacuate', color: '#62d693', radius: 600, hint: 'Most people in the circle walk out of the city. The crowd makes noise.' },
};
const TRAITS = { TOUGH: ['Tough', 'Police hit less'], WISE: ['Wise', 'Sirens reach less far'], STRONG: ['Strong', 'Barricades fall faster'],
  SWIMMING: ['Swimming', 'Crosses the river where bridges are gone'], FAST: ['Fast', 'Walks faster'] };

let changed = 0, drawn = null;           // when the view last changed, and the view the streets were drawn for
let data = null, previous = null, arrived = 0, game = null, tool = 'POLICE', mouse = null;
let facing = null, effects = [], shake = 0, newsKey = '';
let code = new URLSearchParams(location.search).get('game')?.toUpperCase();  // the game we are in, also after a refresh

// ---- panels ----
const faces = [face('calm', 0), face('hiding'), face('leaving', 3), face('frozen', 4), face('running', 1, 0.2), face('bitten', 5), face('zombie', 0), svg('<path d="M10 4H4v16h6M9 12h12M16 6l6 6-6 6" stroke="#4fe08f" stroke-width="3"/>')];
$('counts').innerHTML = [...LOOKS.map(l => l.name === 'zombie' ? 'zombies' : l.name), 'escaped'].map((name, i) => `<div>${faces[i]}<b id="n${i}">0</b><span>${name}</span></div>`).join('');
$('ratio').innerHTML = ['#f6dba6', '#4fe08f', '#ff9d2e', '#ff3048', '#4a3a55'].map(c => `<i style="background:${c}"></i>`).join('');
$('speed').innerHTML = [['PAUSE', 'Pause'], ['PLAY', 'Normal speed'], ['FAST_FORWARD', 'Fast']].map(([icon, label], i) => `<button data-i="${i}" aria-label="${label}" title="${label}">${ICONS[icon]}</button>`).join('');
$('coin').innerHTML = ICONS.COIN;
$('tools').innerHTML = Object.entries(TOOLS).map(([id, t], i) => `<button class="tool" data-tool="${id}" style="--c:${t.color}" title="${t.hint}"><kbd>${i + 1}</kbd>${ICONS[id].replace('<svg', '<svg class="big"')}<span>${t.name}</span><span class="cost">${ICONS.COIN}<span></span></span></button>`).join('');
$('portrait').innerHTML = PORTRAIT;
$('traits').innerHTML = Object.entries(TRAITS).map(([id, [name, effect]]) => `<div class="trait" id="t${id}" title="${effect}">${ICONS[id]}<b>${name}</b><span class="pips">${'<i></i>'.repeat(4)}</span></div>`).join('');

let socket = null;
function send(type, details) {
  if (socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type, ...details }));
}
function pick(id) {
  tool = id;
  for (const button of $('tools').children) button.setAttribute('aria-pressed', button.dataset.tool === id);
  $('hint').textContent = TOOLS[id].hint;
}
function showCard(mood, title, text, joining = false) {
  $('scene').innerHTML = scene(mood);
  $('title').textContent = title;
  $('text').textContent = text;
  $('buttons').hidden = false;
  $('join').hidden = !joining;
  $('overlay').hidden = false;
}
function showStart(title = 'Bratislava outbreak', text = 'You run the crisis team. Save at least half of the city.\nEverything you do makes noise, and noise attracts zombies. Repeat a trick and the infection learns to beat it.') {
  showCard('start', title, text, true);
}
function showEnd() {
  const won = game.result === 'WON';
  showCard(won ? 'won' : 'lost', won ? 'You saved Bratislava' : 'Bratislava has fallen',
    `You saved ${game.saved.toLocaleString('en')} people in ${clock(game.seconds)} hours. ${game.escaped.toLocaleString('en')} of them left the city.${won ? '' : '\nYou need at least half of the city to win.'}`);
}

async function load() {
  $('scene').innerHTML = scene('start');
  const [streets, rings] = await Promise.all(['/streets.json', '/water.json'].map(u => fetch(u).then(r => r.json())));
  for (const s of streets) {
    const path = roads[s[2]];
    let px = s[6], py = s[7];
    path.moveTo(px, py);
    for (let i = 8; i < s.length; i += 2) path.lineTo(px += s[i], py += s[i + 1]);
  }
  for (const r of rings) {
    for (let i = 0; i < r.length; i += 2) i ? water.lineTo(r[i], r[i + 1]) : water.moveTo(r[0], r[1]);
    water.closePath();
  }
  pick('POLICE');
  code ? connect() : showStart();
  requestAnimationFrame(draw);
}

async function openGame(difficulty) {
  try {
    const answer = await fetch('/games', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ difficulty }) });
    if (answer.status === 503) return showStart('The server is full', 'Too many games are running right now. Try again in a few minutes.');
    enter((await answer.json()).code);
  } catch {
    showStart('No connection', 'The server is not answering. Is Main running?');
  }
}

function enter(newCode) {
  code = newCode;
  history.pushState(null, '', '/?game=' + code);  // the code is in the address, so a refresh brings you back
  connect();
}

function leaveGame() {
  code = socket = data = previous = game = null;
  $('invite').hidden = true;
  history.replaceState(null, '', '/');
}

// The server pushes two messages per update: first where everyone is (bytes), then everything else (JSON).
const NO_SUCH_GAME = 4404;  // the same number as in GameSocket.java
function connect() {
  let bytes = null;
  const mine = socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/game?code=${encodeURIComponent(code)}`);
  mine.binaryType = 'arraybuffer';
  mine.onmessage = e => {
    if (typeof e.data !== 'string') bytes = e.data;
    else if (bytes) update(unpack(bytes), JSON.parse(e.data));
  };
  mine.onclose = e => {  // also called when connecting failed
    if (mine !== socket) return;
    if (e.code === NO_SUCH_GAME) {
      const gone = code;
      leaveGame();
      return showStart('Game not found', `There is no game with the code ${gone}. Games are deleted when nobody has them open for half an hour.`);
    }
    $('clock').textContent = 'Offline';
    if (!game) $('text').textContent = 'The server is not answering. This page keeps trying.';
    setTimeout(() => { if (mine === socket) connect(); }, 1000);  // the same game continues where it stopped
  };
}

// The other half of people() in GameView.java. We draw from one array: the time, then x, y and look of every person.
function unpack(bytes) {
  const n = (bytes.byteLength - 4) / 5, out = new Float32Array(1 + 3 * n);
  const x = new Uint16Array(bytes, 4, n), y = new Uint16Array(bytes, 4 + 2 * n, n), look = new Int8Array(bytes, 4 + 4 * n, n);
  out[0] = new Uint32Array(bytes, 0, 1)[0];
  for (let i = 0; i < n; i++) { out[1 + 3 * i] = x[i] / 7; out[2 + 3 * i] = y[i] / 7; out[3 + 3 * i] = look[i]; }
  return out;
}

function update(fresh, status) {
  const newGame = !data || fresh[0] < data[0] || fresh.length !== data.length;
  if (newGame) {  // nobody should glide across the city
    previous = data = fresh;
    facing = new Int8Array(fresh.length / 3).fill(1);
    effects = [];
    st.clearRect(0, 0, stains.width, stains.height);
    game = null;
  } else if (fresh[0] !== data[0]) {
    previous = data;
    data = fresh;
    arrived = performance.now();
    noticeChanges();
  }
  const before = game?.result;
  if (game) noticeEvents(game, status);
  game = status;
  if (newGame) game.result === 'RUNNING' ? $('overlay').hidden = true : showEnd();
  if (before === 'RUNNING' && game.result !== 'RUNNING') showEnd();
  drawHeat();
  panel();
}

const clock = s => `${String(Math.floor(s / 3600)).padStart(2, '0')}:${String(Math.floor(s / 60) % 60).padStart(2, '0')}`;
const NEWS_ICONS = [[/^The infection/, 'BRAIN'], [/olice/, 'POLICE'], [/^Siren/, 'SIREN'], [/arricade/, 'BARRICADE'], [/ is gone/, 'BLOW_BRIDGE'], [/leaving/, 'EVACUATE'], [/./, 'NEWS']];
function panel() {
  const count = LOOKS.map(() => 0);
  let dead = 0;
  for (let i = 3; i < data.length; i += 3) data[i] >= 0 ? count[data[i]]++ : dead++;
  dead -= game.escaped;
  [...count, game.escaped].forEach((n, i) => $('n' + i).textContent = n.toLocaleString('en'));
  const total = (data.length - 1) / 3, healthy = count.slice(0, BITTEN).reduce((a, n) => a + n);
  [healthy, game.escaped, count[BITTEN], count[ZOMBIE], dead].forEach((n, i) => $('ratio').children[i].style.width = 100 * n / total + '%');
  $('vignette').style.opacity = Math.min(0.75, count[ZOMBIE] / total * 1.5);
  $('clock').textContent = clock(game.seconds);
  $('clock').title = game.msPerTick.toFixed(1) + ' ms per tick';
  [...$('speed').children].forEach((button, i) => button.setAttribute('aria-pressed', i === game.speed));
  $('money').textContent = game.budget;
  $('invite').hidden = false;
  if (!copied) $('invite').innerHTML = `<span>Game <b></b></span><span>${game.players} playing</span>`;
  if (!copied) $('invite').querySelector('b').textContent = code;
  $('purse').firstChild.style.width = game.budget / 2 + '%';
  for (const button of $('tools').children) {
    const cost = game.costs[button.dataset.tool];
    button.querySelector('.cost span').textContent = cost;
    button.classList.toggle('poor', cost > game.budget);
  }
  for (const id in TRAITS) {
    const level = game.levels[id];
    $('t' + id).classList.toggle('on', level > 0);
    [...$('t' + id).querySelectorAll('.pips i')].forEach((pip, i) => pip.classList.toggle('on', i < level));
    $('portrait').querySelector(`[data-trait=${id}]`).classList.toggle('on', level > 0);
  }
  const key = game.news.map(n => n.seconds + n.text).join();
  if (key !== newsKey) {  // rebuilding it every time would restart the animations
    const known = newsKey;
    newsKey = key;
    $('news').replaceChildren(...game.news.slice(-5).map(n => {
      const li = document.createElement('li');
      li.innerHTML = ICONS[NEWS_ICONS.find(([pattern]) => pattern.test(n.text))[1]];
      li.append(clock(n.seconds) + '  ' + n.text);
      if (/^The infection|fallen$|^Lost/.test(n.text)) li.className = 'bad';
      if (known.includes(n.seconds + n.text)) li.style.animation = 'none';
      return li;
    }));
  }
}

// ---- noticing what happened since the last update, to show an effect for it ----
function noticeChanges() {
  let puffs = 0;
  for (let i = 1; i < data.length; i += 3) {
    const was = previous[i + 2], is = data[i + 2], dx = data[i] - previous[i];
    if (Math.abs(dx) > 0.3) facing[(i - 1) / 3] = dx > 0 ? 1 : -1;
    if (was === is) continue;
    if (is === BITTEN) {
      st.fillStyle = '#7d0f2299';
      for (let k = 0; k < 4; k++) { st.beginPath(); st.arc((data[i] + Math.random() * 16 - 8) / STAIN, (data[i + 1] + Math.random() * 16 - 8) / STAIN, 0.8 + Math.random() * 2, 0, 7); st.fill(); }
      if (puffs++ < 40) effects.push({ type: 'ring', x: data[i], y: data[i + 1], color: '#ff3048', size: 16, life: 500 });
    } else if (was === ZOMBIE && is < 0 && puffs++ < 40) {
      effects.push({ type: 'smoke', x: previous[i], y: previous[i + 1], color: '#9fce4a', life: 700, parts: burst(5, 14) });
    }
  }
}

const burst = (n, speed) => Array.from({ length: n }, () => { const a = Math.random() * 7, v = speed * (0.3 + Math.random()); return [Math.cos(a) * v, Math.sin(a) * v, 0.5 + Math.random()]; });

function noticeEvents(old, now) {
  now.squads.forEach(s => {
    const before = old.squads.find(o => o.x === s.x && o.y === s.y && o.ammo >= s.ammo);
    if (!before || before.ammo === s.ammo) return;
    const targets = [];
    for (let i = 1; i < data.length && targets.length < 40; i += 3) if (previous[i + 2] === ZOMBIE && Math.hypot(data[i] - s.x, data[i + 1] - s.y) < 55) targets.push(i);
    for (let k = 0; k < Math.min(6, before.ammo - s.ammo) && targets.length; k++) {
      const i = targets[Math.floor(Math.random() * targets.length)];
      effects.push({ type: 'shot', x: s.x + Math.random() * 8 - 4, y: s.y + Math.random() * 8 - 4, tx: data[i], ty: data[i + 1], life: 130, delay: Math.random() * 90 });
    }
  });
  now.bridges.forEach((bridge, i) => {
    if (!bridge.gone || old.bridges[i].gone) return;
    shake = calmMotion ? 0 : 900;
    for (let k = 0; k < 7; k++) effects.push({ type: 'boom', x: bridge.x + Math.random() * 60 - 30, y: bridge.y + Math.random() * 260 - 130, life: 900, delay: k * 90, parts: burst(16, 60) });
  });
  for (const id in TRAITS) if (now.levels[id] > old.levels[id]) {
    $('t' + id).classList.remove('new');
    void $('t' + id).offsetWidth;  // makes the browser start the animation again
    $('t' + id).classList.add('new');
  }
}

// ---- the map ----
function touch() { changed = performance.now(); }
function setView(c, k) { c.setTransform(k, 0, 0, k, canvas.width / 2 - view.x * k, canvas.height / 2 - view.y * k); }

function drawStreets(k) {
  for (const c of [canvas, base]) { c.width = innerWidth * devicePixelRatio; c.height = innerHeight * devicePixelRatio; }
  b.fillStyle = '#1f1729';
  b.fillRect(0, 0, base.width, base.height);
  setView(b, k);
  b.lineCap = b.lineJoin = 'round';
  const river = b.createLinearGradient(0, 3000, CITY.w, 8000);
  river.addColorStop(0, '#1c6f86'); river.addColorStop(1, '#14485f');
  b.strokeStyle = '#3fa3b5'; b.lineWidth = Math.max(14, 2.5 / view.zoom); b.stroke(water);
  b.fillStyle = river; b.fill(water, 'evenodd');
  for (let c = 3; c >= 0; c--) { b.strokeStyle = ROAD[c][0]; b.lineWidth = Math.max(ROAD[c][1], (c < 2 ? 1.6 : 0.6) / view.zoom); b.stroke(roads[c]); }
  if (view.zoom > 0.6) { b.setLineDash([9, 9]); b.strokeStyle = '#e8cfa0'; b.lineWidth = 0.7; b.stroke(roads[1]); b.stroke(roads[0]); b.setLineDash([]); }
  drawn = { ...view };
  changed = 0;
}

const glow = (() => {
  const s = document.createElement('canvas'), c = s.getContext('2d'), r = c.createRadialGradient(8, 8, 0, 8, 8, 8);
  s.width = s.height = 16;
  r.addColorStop(0, '#ff203855'); r.addColorStop(1, '#ff203800');
  c.fillStyle = r; c.fillRect(0, 0, 16, 16);
  return s;
})();
function drawHeat() {
  h.clearRect(0, 0, heat.width, heat.height);
  h.globalAlpha = 0.45;
  for (let i = 1; i < data.length; i += 3) if (data[i + 2] === ZOMBIE) h.drawImage(glow, data[i] / HEAT - 8, data[i + 1] / HEAT - 8);
}

function circle(x, y, r) { g.beginPath(); g.arc(x, y, r, 0, 7); }
function label(text, x, y, px, size = 15) {
  g.font = `700 ${size * px}px "Barlow Condensed", "Arial Narrow", sans-serif`;
  g.textAlign = 'center'; g.lineJoin = 'round'; g.lineWidth = 4 * px;
  g.strokeStyle = '#1a1022'; g.strokeText(text, x, y);
  g.fillStyle = '#fff4e0'; g.fillText(text, x, y);
}

const iconImages = {};
for (const id in TOOLS) { iconImages[id] = new Image(); iconImages[id].src = 'data:image/svg+xml,' + encodeURIComponent(ICONS[id].replace('<svg', '<svg xmlns="http://www.w3.org/2000/svg" width="96" height="96" color="#1a1022"')); }
function badge(id, x, y, size, px) {  // a tool icon in a coloured circle, always the same size on the screen
  g.fillStyle = '#1a1022'; circle(x, y, (size + 3) * px); g.fill();
  g.fillStyle = TOOLS[id].color; circle(x, y, size * px); g.fill();
  const s = size * 1.35 * px;
  if (iconImages[id].complete) g.drawImage(iconImages[id], x - s / 2, y - s / 2, s, s);
}

function draw(now) {
  requestAnimationFrame(draw);
  const k = view.zoom * devicePixelRatio, px = 1 / view.zoom;  // px: one screen pixel in metres
  // Drawing 64,000 streets is slow, so while you drag we only slide the finished picture around.
  if (!drawn || (changed && performance.now() - changed > 150)) drawStreets(k);
  g.setTransform(1, 0, 0, 1, 0, 0);
  g.fillStyle = '#1f1729';
  g.fillRect(0, 0, canvas.width, canvas.height);
  let jx = 0, jy = 0;
  if (shake > 0) { shake -= 16; const f = shake / 900 * 14; jx = (Math.random() - 0.5) * f; jy = (Math.random() - 0.5) * f; }
  const scale = view.zoom / drawn.zoom;
  g.drawImage(base, canvas.width / 2 * (1 - scale) + (drawn.x - view.x) * k + jx, canvas.height / 2 * (1 - scale) + (drawn.y - view.y) * k + jy,
    base.width * scale, base.height * scale);
  if (!data || !game) return;
  setView(g, k);
  g.translate(jx / k, jy / k);
  g.globalAlpha = view.zoom < CHARACTERS_FROM ? 0.9 : 0.6;
  g.drawImage(stains, 0, 0, CITY.w, CITY.h);
  g.globalAlpha = Math.max(0.22, Math.min(1, 1.15 - view.zoom * 0.6));  // fades when you zoom in, there you see the zombies themselves
  g.drawImage(heat, 0, 0, CITY.w, CITY.h);
  g.globalAlpha = 1;

  const screen = { l: view.x - innerWidth / 2 * px - 30, r: view.x + innerWidth / 2 * px + 30, t: view.y - innerHeight / 2 * px - 30, b: view.y + innerHeight / 2 * px + 60 };
  drawBridges(now, px);
  drawSirens(now, px);
  drawBarricades(px);
  if (view.zoom < CHARACTERS_FROM) drawLandmarks(px);
  drawPeople(now, px, screen);
  drawSquads(now, px);
  drawEffects(now, px);
  drawAim(now, px);
}

function drawLandmarks(px) {
  const s = Math.min(1.5, 0.55 + view.zoom * 1.3) * px;
  for (const l of LANDMARKS) {
    g.save(); g.translate(l.x, l.y); g.scale(s, s); l.draw(g); g.restore();
    if (view.zoom > 0.13) label(l.name, l.x, l.y + 15 * px, px, 14);
  }
}

function drawPeople(now, px, screen) {
  const glide = Math.min(1, (performance.now() - arrived) / 110);  // move smoothly from the last position to the new one
  const at = i => [previous[i] + (data[i] - previous[i]) * glide, previous[i + 1] + (data[i + 1] - previous[i + 1]) * glide];
  const visible = [];
  if (view.zoom >= CHARACTERS_FROM) {
    for (let i = 1; i < data.length; i += 3) {
      if (data[i + 2] < 0 || data[i] < screen.l || data[i] > screen.r || data[i + 1] < screen.t || data[i + 1] > screen.b) continue;
      const [x, y] = at(i);
      visible.push([y, x, i]);
    }
  }
  if (view.zoom >= CHARACTERS_FROM && visible.length < 2500) {
    visible.sort((p, q) => p[0] - q[0]);  // the ones further down are in front
    const size = Math.min(74, 30 + view.zoom * 12) * px;
    for (const [y, x, i] of visible) {
      const id = (i - 1) / 3, kind = LOOKS[data[i + 2]].name;
      const pace = kind === 'running' ? 380 : kind === 'zombie' ? 1300 : 800;
      const frame = game.speed ? Math.floor((now / pace + id * 0.37) % 1 * FRAMES) : id % FRAMES;
      g.save();
      g.translate(x, y);
      if (kind !== 'hiding') g.scale(facing[id], 1);
      g.drawImage(sprite(kind, kind === 'hiding' ? 0 : id % 35, frame), -size / 2, -size * 0.92, size, size);
      g.restore();
    }
    return;
  }
  const size = Math.max(2 * px, 3);
  LOOKS.forEach(({ color, size: times }, look) => {
    g.fillStyle = color;
    const s = size * times;
    for (let i = 1; i < data.length; i += 3) {
      if (data[i + 2] !== look || data[i] < screen.l || data[i] > screen.r || data[i + 1] < screen.t || data[i + 1] > screen.b) continue;
      const [x, y] = at(i);
      g.fillRect(x - s / 2, y - s / 2, s, s);
    }
  });
}

function drawSquads(now, px) {
  for (const s of game.squads) {
    g.fillStyle = '#5aa2ff22'; g.strokeStyle = '#5aa2ff'; g.lineWidth = 1.5 * px;
    circle(s.x, s.y, 50); g.fill(); g.stroke();
    let top = s.y;
    if (view.zoom >= CHARACTERS_FROM) {
      const size = Math.min(74, 30 + view.zoom * 12) * px;
      for (let i = 0; i < s.officers; i++) {
        const a = i / s.officers * Math.PI * 2, x = s.x + Math.cos(a) * 32, y = s.y + Math.sin(a) * 22;
        g.save(); g.translate(x, y); g.scale(Math.cos(a) < 0 ? -1 : 1, 1); g.drawImage(sprite('police', 0, 0), -size / 2, -size * 0.92, size, size); g.restore();
      }
      top = s.y - 22 - 84 * px;
    }
    badge('POLICE', s.x, top, 13, px);
    label(s.officers, s.x + 21 * px, top + 5 * px, px, 17);
    g.fillStyle = '#1a1022'; g.fillRect(s.x - 16 * px, top + 18 * px, 32 * px, 6 * px);
    g.fillStyle = s.ammo < 100 ? '#ff3048' : '#ffc83d'; g.fillRect(s.x - 15 * px, top + 19 * px, 30 * px * s.ammo / 400, 4 * px);
  }
}

function drawSirens(now, px) {
  for (const [x, y] of game.sirens) {
    for (const phase of [0, 0.33, 0.66]) {
      const f = (now / 1800 + phase) % 1;
      g.globalAlpha = 1 - f; g.strokeStyle = '#ff7a7a'; g.lineWidth = 3 * px;
      circle(x, y, f * 90 * px); g.stroke();
    }
    const a = now / 260;
    for (const [turn, color] of [[0, '#ff3048'], [Math.PI, '#5aa2ff']]) {  // rotating light
      g.globalAlpha = 0.35; g.fillStyle = color;
      g.beginPath(); g.moveTo(x, y); g.arc(x, y, 60 * px, a + turn - 0.4, a + turn + 0.4); g.fill();
    }
    g.globalAlpha = 1;
    badge('SIREN', x, y, 13, px);
  }
}

function drawBarricades(px) {
  for (const [x, y] of game.barricades) {
    g.strokeStyle = '#1a1022'; g.lineWidth = Math.max(7, 4 * px); circle(x, y, 40); g.stroke();
    g.setLineDash([12, 12]); g.strokeStyle = '#ffc83d'; g.lineWidth = Math.max(5, 2.5 * px); circle(x, y, 40); g.stroke(); g.setLineDash([]);
    badge('BARRICADE', x, y, 12, px);
  }
}

function drawBridges(now, px) {
  for (const bridge of game.bridges) {
    if (bridge.gone) {
      g.fillStyle = '#195a70'; circle(bridge.x, bridge.y, 75); g.fill();  // a hole in the bridge
      for (let i = 0; i < 6; i++) {  // it keeps smoking
        const f = (now / 4000 + i / 6) % 1;
        g.globalAlpha = 0.3 * (1 - f); g.fillStyle = '#c9b4d6';
        circle(bridge.x + Math.sin(i * 9 + f * 3) * 20 * px * f, bridge.y - f * 60 * px, (4 + f * 14) * px); g.fill();
      }
      g.globalAlpha = 1;
      badge('BLOW_BRIDGE', bridge.x, bridge.y, 12, px);
    } else if (tool === 'BLOW_BRIDGE') {
      g.strokeStyle = '#ff9440'; g.lineWidth = 3 * px; circle(bridge.x, bridge.y, (16 + Math.sin(now / 200) * 3) * px); g.stroke();
      label(bridge.name, bridge.x, bridge.y - 24 * px, px, 17);
    }
  }
}

function drawEffects(now, px) {
  effects = effects.filter(e => { e.born ??= now + (e.delay ?? 0); return now - e.born < e.life; });
  for (const e of effects) {
    const f = (now - e.born) / e.life;
    if (f < 0) continue;
    g.globalAlpha = 1 - f;
    if (e.type === 'ring') { g.strokeStyle = e.color; g.lineWidth = 2 * px; circle(e.x, e.y, f * e.size * Math.max(1, px)); g.stroke(); }
    if (e.type === 'shot') {
      g.strokeStyle = '#ffe9a0'; g.lineWidth = Math.max(0.8, 1.3 * px); g.beginPath(); g.moveTo(e.x, e.y); g.lineTo(e.tx, e.ty); g.stroke();
      g.fillStyle = '#fff'; circle(e.x, e.y, Math.max(2, 2.5 * px)); g.fill();
    }
    if (e.type === 'smoke') { g.fillStyle = e.color; for (const [x, y, r] of e.parts) { circle(e.x + x * f, e.y + y * f, r * Math.max(3, 2 * px)); g.fill(); } }
    if (e.type === 'boom') {
      const out = 1 - (1 - f) ** 3;
      g.fillStyle = f < 0.25 ? '#fff6d8' : '#ff9440'; circle(e.x, e.y, out * Math.max(45, 26 * px)); g.fill();
      for (const [x, y, r] of e.parts) { g.fillStyle = r > 1 ? '#ffc83d' : '#ff3048'; circle(e.x + x * out * Math.max(1.5, px), e.y + y * out * Math.max(1.5, px), r * 4 * Math.max(1, px * 0.8)); g.fill(); }
    }
    if (e.type === 'text') label(e.text, e.x, e.y - (20 + f * 40) * px, px, 24);
  }
  g.globalAlpha = 1;
}

function drawAim(now, px) {
  if (!mouse || !$('overlay').hidden) return;
  const [x, y] = toCity(...mouse), poor = game.costs[tool] > game.budget, r = Math.max(TOOLS[tool].radius, 12 * px);
  g.fillStyle = poor ? '#94809f' : TOOLS[tool].color;
  g.strokeStyle = g.fillStyle;
  g.globalAlpha = 0.18; circle(x, y, r); g.fill();
  g.globalAlpha = 1; g.lineWidth = 2.5 * px; g.setLineDash([10 * px, 7 * px]); g.lineDashOffset = -now / 40 * px;
  circle(x, y, r); g.stroke(); g.setLineDash([]);
}

// ---- mouse and keyboard ----
const toCity = (sx, sy) => [view.x + (sx - innerWidth / 2) / view.zoom, view.y + (sy - innerHeight / 2) / view.zoom];
function use(x, y) {
  if (!game || game.result !== 'RUNNING') return;
  const cost = game.costs[tool], say = text => effects.push({ type: 'text', text, x, y, life: 1100 });
  if (cost > game.budget) {
    say('Not enough money');
    $('budget').classList.remove('no'); void $('budget').offsetWidth; $('budget').classList.add('no');
    return;
  }
  if (tool === 'BLOW_BRIDGE' && !game.bridges.some(v => !v.gone && Math.hypot(v.x - x, v.y - y) <= 500)) return say('No bridge here');
  say('-' + cost);
  effects.push({ type: 'ring', x, y, color: TOOLS[tool].color, size: Math.max(60, TOOLS[tool].radius * view.zoom), life: 600 });
  send('use', { tool, x, y });
}

let copied = 0;
$('invite').onclick = async () => {
  try { await navigator.clipboard.writeText(location.href); $('invite').textContent = 'Link copied, send it to a friend'; }
  catch { $('invite').textContent = location.href; }  // the browser said no, so at least show it
  clearTimeout(copied);
  copied = setTimeout(() => copied = 0, 2500);
};

let dragged = 0;
addEventListener('resize', () => drawn = null);
canvas.addEventListener('pointerdown', e => { canvas.setPointerCapture(e.pointerId); dragged = 0; });
canvas.addEventListener('pointerup', e => { if (dragged <= 5) use(...toCity(e.clientX, e.clientY)); });  // more than that was a drag
canvas.addEventListener('pointerleave', () => mouse = null);
canvas.addEventListener('pointermove', e => {
  mouse = [e.clientX, e.clientY];
  if (!e.buttons) return;
  dragged += Math.abs(e.movementX) + Math.abs(e.movementY);
  view.x -= e.movementX / view.zoom;
  view.y -= e.movementY / view.zoom;
  touch();
});
canvas.addEventListener('wheel', e => {
  e.preventDefault();
  const dx = e.clientX - innerWidth / 2, dy = e.clientY - innerHeight / 2, before = view.zoom;
  view.zoom = Math.max(0.08, Math.min(5, before * Math.exp(-e.deltaY * 0.0015)));
  view.x += dx / before - dx / view.zoom;  // keep the spot under the mouse in place
  view.y += dy / before - dy / view.zoom;
  touch();
}, { passive: false });
$('tools').onclick = e => { const button = e.target.closest('button'); if (button) pick(button.dataset.tool); };
$('speed').onclick = e => { const button = e.target.closest('button'); if (button) send('speed', { index: +button.dataset.i }); };
$('buttons').onclick = e => {
  const button = e.target.closest('button');
  if (!button) return;
  const difficulty = button.dataset.new;
  code ? send('new', { difficulty }) : openGame(difficulty);  // inside a game everybody stays together
};
$('join').onsubmit = e => {
  e.preventDefault();
  const typed = $('code').value.trim().toUpperCase();
  if (typed) enter(typed);
};
addEventListener('popstate', () => location.reload());  // the Back button
addEventListener('keydown', e => {
  if (!game || game.result !== 'RUNNING') return;  // nothing to control yet, or any more
  const open = !$('overlay').hidden;
  if (e.key === 'Escape') {
    send('speed', { index: open ? 1 : 0 });
    if (open) $('overlay').hidden = true;
    else showCard('start', 'Start over?', 'Pick a new game, or press Escape again to go back to this one.');
  }
  if (open) return;
  const id = Object.keys(TOOLS)[e.key - 1];
  if (id) pick(id);
  if (e.key === ' ') { e.preventDefault(); send('speed', { index: game.speed ? 0 : 1 }); }
});
load();
