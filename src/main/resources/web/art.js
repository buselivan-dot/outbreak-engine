// Everything that is only drawing: icons, characters, landmarks. No game logic in here.

const svg = (body, box = '0 0 24 24') => `<svg viewBox="${box}" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${body}</svg>`;
const solid = 'fill="currentColor" stroke="none"';

const ICONS = {
  POLICE: svg(`<path ${solid} d="M12 1.5l8.5 3.2v6.4c0 5.3-3.5 9.4-8.5 11.4-5-2-8.5-6.1-8.5-11.4V4.700z"/><path fill="#fff" stroke="none" d="M12 6l1.700 3.500 3.800.500-2.800 2.700.700 3.800-3.400-1.800-3.400 1.800.700-3.800L6.500 10l3.800-.500z"/>`),
  SIREN: svg(`<path ${solid} d="M6 18v-5a6 6 0 0112 0v5z"/><path d="M4 21h16"/><path d="M12 4V1.500M4.500 6.500L2.700 4.700M19.500 6.500l1.800-1.800"/><path stroke="#fff" d="M9.500 13.500a2.700 2.700 0 012.200-2.700"/>`),
  BARRICADE: svg(`<path d="M5 9v12M19 9v12"/><rect ${solid} x="1.500" y="5" width="21" height="6" rx="1"/><rect ${solid} x="1.500" y="13.500" width="21" height="4.500" rx="1"/><path stroke="#fff" stroke-linecap="butt" d="M6 11l3-6M12 11l3-6M18 11l3-6"/>`),
  BLOW_BRIDGE: svg(`<circle ${solid} cx="10" cy="14.500" r="8.500"/><path ${solid} d="M13 4.500l5 5-3 3-5-5z"/><path d="M16.500 6c1-2.500 3-3 4-1.500"/><path stroke="#fff" d="M5.500 14a4.500 4.500 0 013.500-4"/><path stroke="#fff" d="M21 1v2M23 5.500h-1.500"/>`),
  EVACUATE: svg(`<rect ${solid} x="1.500" y="5" width="21" height="13" rx="2.500"/><path stroke="#fff" stroke-width="3.500" stroke-linecap="butt" d="M4 9.500h4M10 9.500h4M16 9.500h4"/><circle cx="7" cy="18.500" r="2.200" fill="#fff"/><circle cx="17" cy="18.500" r="2.200" fill="#fff"/>`),
  TOUGH: svg(`<path ${solid} d="M3 14a9 9 0 0118 0v2H3z"/><path d="M2 19h20"/><path stroke="#3a1428" d="M12 5v6M8 8v3M16 8v3"/>`),
  WISE: svg(`<path d="M7 9a5 5 0 0110 0c0 4-4 4.500-4 8a3 3 0 01-5.500 1.500"/><path d="M10 9.500a2 2 0 014 0"/><path stroke="#e5283c" stroke-width="3" d="M3 3l18 18"/>`),
  STRONG: svg(`<path stroke-width="3" d="M5 3c0 7 1 12 4 18M11 2c0 7 1 13 3 19M17 3c1 6 1 11 3 16"/>`),
  SWIMMING: svg(`<path stroke-width="2.500" d="M2 14c2-2 4-2 6 0s4 2 6 0 4-2 6 0M2 20c2-2 4-2 6 0s4 2 6 0 4-2 6 0"/><circle ${solid} cx="12" cy="6" r="4"/>`),
  FAST: svg(`<path ${solid} d="M14 1L4 14h6l-2 9L20 9h-7z"/>`),
  COIN: svg('<circle cx="12" cy="12" r="10" fill="#ffc83d" stroke="#a86b00"/><path stroke="#a86b00" d="M15.500 8.500a4.500 4.500 0 100 7M7 11h6M7 13.500h5"/>'),
  NEWS: svg('<path d="M3 5h14v14H5a2 2 0 01-2-2zM17 9h4v8a2 2 0 01-4 0"/><path d="M6.500 9h7M6.500 12.500h7M6.500 16h4"/>'),
  BRAIN: svg(`<path ${solid} d="M11 3a4 4 0 00-5 3 4 4 0 00-2.500 6A4 4 0 006 18.500 3.500 3.500 0 0011 21zM13 3a4 4 0 015 3 4 4 0 012.500 6 4 4 0 01-2.500 6.500A3.500 3.500 0 0113 21z"/>`),
  PAUSE: svg(`<path ${solid} d="M5 4h5v16H5zM14 4h5v16h-5z"/>`),
  PLAY: svg(`<path ${solid} d="M6 3l15 9-15 9z"/>`),
  FAST_FORWARD: svg(`<path ${solid} d="M2 4l10 8-10 8zM12 4l10 8-10 8z"/>`),
};

// ---- characters ----
const CLOTHES = ['#4f8fe8', '#f2b632', '#d95f8c', '#43a88a', '#a978de', '#ef7d4b', '#e8e0d0'];
const SKIN = ['#f3c9a2', '#d9a074', '#9a6544', '#f7d7b8'], HAIR = ['#3a2418', '#7a4a22', '#1d1a20', '#c98f3c', '#a33d20'];

/** Draws one character with the feet at (0, 0), about 30 units tall, looking right. phase 0..1 is the walk cycle. */
function drawCharacter(c, kind, look, phase) {
  const swing = Math.sin(phase * Math.PI * 2), zombie = kind === 'zombie', police = kind === 'police';
  const still = kind === 'frozen' || police, step = still ? 0 : swing * (kind === 'running' ? 6 : 3.5);
  const skin = zombie ? '#9fce4a' : kind === 'bitten' ? '#d8cf8a' : SKIN[look % SKIN.length];
  const shirt = police ? '#2456c8' : zombie ? ['#6b5470', '#7a3b46', '#4d6076'][look % 3] : CLOTHES[look % CLOTHES.length];
  const line = (x1, y1, x2, y2, color, width) => { c.strokeStyle = color; c.lineWidth = width; c.beginPath(); c.moveTo(x1, y1); c.lineTo(x2, y2); c.stroke(); };
  c.lineCap = 'round';
  c.fillStyle = '#0006'; c.beginPath(); c.ellipse(0, 0, 8, 2.5, 0, 0, 7); c.fill();
  c.save();
  if (zombie) c.rotate(0.09 + swing * 0.05);
  if (kind === 'running') c.rotate(0.16);
  c.translate(0, -Math.abs(step) * 0.2);
  line(-1.5, -10, -1.5 - step, -1, '#2b2436', 3.6);
  line(1.5, -10, 1.5 + step, -1, '#3d3350', 3.6);
  if (kind === 'leaving') { c.fillStyle = '#8a4b22'; c.fillRect(-11, -10, 7, 6); line(-9.5, -10.5, -5.5, -10.5, '#5c2f12', 1.2); }
  c.fillStyle = shirt; c.beginPath(); c.roundRect(-5, -21, 10, 12, 3.5); c.fill();
  c.fillStyle = '#0002'; c.fillRect(-5, -19, 3, 9);
  if (zombie) { line(1, -18, 11, -18 + swing * 1.5, skin, 3); line(1, -15, 11, -14.500 - swing * 1.5, skin, 3); c.fillStyle = '#b3001e'; c.beginPath(); c.arc(-1, -14, 2.4, 0, 7); c.fill(); }
  else if (kind === 'running') { line(-3, -18, -7, -26 - swing * 2, skin, 2.800); line(3, -18, 8, -26 + swing * 2, skin, 2.800); }
  else if (police) { line(2, -17, 11, -17, skin, 3); line(9, -17.500, 15, -17.500, '#16121c', 2.600); c.fillStyle = '#ffd34d'; c.fillRect(1, -19, 2.500, 2.500); }
  else { line(-4, -18, -5 + step * 0.6, -11, skin, 2.800); line(4, -18, 5 - step * 0.6, -11, skin, 2.800); }
  c.fillStyle = skin; c.beginPath(); c.arc(0.500, -26, 5.600, 0, 7); c.fill();
  c.fillStyle = police ? '#16336f' : zombie ? '#3c4a22' : HAIR[look % HAIR.length];
  c.beginPath(); c.arc(0, -27.500, 5.800, Math.PI * 0.95, Math.PI * 1.95); c.fill();
  if (police) c.fillRect(1, -28.500, 8, 1.800);
  c.fillStyle = zombie ? '#fff' : '#1d1622';
  c.beginPath(); c.arc(3, -25.800, zombie ? 1.700 : 0.950, 0, 7); c.fill();
  if (zombie) { c.fillStyle = '#e5283c'; c.beginPath(); c.arc(3.300, -25.800, 0.800, 0, 7); c.fill(); line(1.500, -22.500, 5, -22.500, '#5a0b16', 1.300); }
  if (kind === 'bitten') { c.fillStyle = '#e5283c'; c.beginPath(); c.arc(-3, -20, 1.900, 0, 7); c.fill(); }
  c.restore();
  if (kind === 'frozen') { c.fillStyle = '#fff'; c.font = '800 13px "Barlow Condensed", sans-serif'; c.textAlign = 'center'; c.fillText('!', 0, -35); }
}

function drawHouse(c) {  // someone is hiding in there
  c.fillStyle = '#0006'; c.beginPath(); c.ellipse(0, 0, 12, 3, 0, 0, 7); c.fill();
  c.fillStyle = '#7a6390'; c.fillRect(-9, -14, 18, 14);
  c.fillStyle = '#b3536b'; c.beginPath(); c.moveTo(-12, -13); c.lineTo(0, -24); c.lineTo(12, -13); c.fill();
  c.fillStyle = '#ffd97a'; c.fillRect(-6, -10, 5, 5);
  c.fillStyle = '#3a2a48'; c.fillRect(2, -9, 5, 9);
}

// Drawing characters from shapes thousands of times per frame would be slow, so each one is drawn once and reused as a picture.
const FRAMES = 6, SPRITE = 96, sprites = new Map();
function sprite(kind, look, frame) {
  const key = kind + look + '/' + frame;
  if (!sprites.has(key)) {
    const s = document.createElement('canvas'), c = s.getContext('2d');
    s.width = s.height = SPRITE;
    c.translate(SPRITE / 2, SPRITE - 8);
    c.scale(2, 2);
    kind === 'hiding' ? drawHouse(c) : drawCharacter(c, kind, look, frame / FRAMES);
    sprites.set(key, s);
  }
  return sprites.get(key);
}

const inSvg = (kind, look, phase = 0) => {  // the same characters for the panels, as an image
  const s = document.createElement('canvas'), c = s.getContext('2d');
  s.width = 66; s.height = 78; c.translate(kind === 'zombie' || kind === 'police' ? 26 : 33, 74); c.scale(2, 2);
  kind === 'hiding' ? drawHouse(c) : drawCharacter(c, kind, look, phase);
  return s.toDataURL();
};
const face = (kind, look, phase) => `<svg viewBox="0 0 66 78"><image href="${inSvg(kind, look, phase)}" width="66" height="78"/></svg>`;

// ---- landmarks, drawn with the base in the middle at (0, 0) ----
const LANDMARKS = [
  { name: 'Castle', x: 3893, y: 3714, draw(c) {
    c.fillStyle = '#f4e6cf'; c.fillRect(-17, -20, 34, 20);
    for (const x of [-20, 13]) { c.fillStyle = '#fff6e6'; c.fillRect(x, -27, 7, 27); c.fillStyle = '#d2492a'; c.beginPath(); c.moveTo(x - 1.500, -27); c.lineTo(x + 3.500, -37); c.lineTo(x + 8.500, -27); c.fill(); }
    c.fillStyle = '#d2492a'; c.beginPath(); c.moveTo(-13, -20); c.lineTo(-9, -27); c.lineTo(9, -27); c.lineTo(13, -20); c.fill();
    c.fillStyle = '#6b5470'; for (const x of [-10, -3, 4]) { c.fillRect(x, -16, 4, 5); c.fillRect(x, -7, 4, 5); } } },
  { name: 'UFO', x: 4175, y: 4370, draw(c) {
    c.strokeStyle = '#b9a9c9'; c.lineWidth = 3; c.beginPath(); c.moveTo(-8, 0); c.lineTo(-2, -30); c.moveTo(8, 0); c.lineTo(2, -30); c.stroke();
    c.fillStyle = '#e8def2'; c.beginPath(); c.ellipse(0, -33, 17, 5, 0, 0, 7); c.fill();
    c.fillStyle = '#ffd97a'; c.beginPath(); c.ellipse(0, -35, 11, 3, 0, 0, 7); c.fill(); } },
  { name: 'Slavín', x: 3826, y: 2446, draw(c) {
    c.fillStyle = '#d9cde3'; c.fillRect(-13, -6, 26, 6); c.fillRect(-9, -13, 18, 7);
    c.beginPath(); c.moveTo(-3, -13); c.lineTo(-1.500, -40); c.lineTo(1.500, -40); c.lineTo(3, -13); c.fill();
    c.fillStyle = '#ffc83d'; c.beginPath(); c.arc(0, -42, 3, 0, 7); c.fill(); } },
  { name: 'Main station', x: 4346, y: 1935, draw(c) {
    c.fillStyle = '#e3a857'; c.fillRect(-20, -15, 40, 15); c.fillStyle = '#c77f35'; c.fillRect(-8, -23, 16, 23);
    c.fillStyle = '#fff'; c.beginPath(); c.arc(0, -16, 5, 0, 7); c.fill(); c.strokeStyle = '#1a1022'; c.lineWidth = 1.300; c.beginPath(); c.moveTo(0, -19); c.lineTo(0, -16); c.lineTo(2.500, -15); c.stroke();
    c.fillStyle = '#5c3a18'; for (const x of [-17, -12, 9, 14]) c.fillRect(x, -10, 3, 6); } },
  { name: 'FEI STU', x: 1880, y: 2680, draw(c) {
    c.fillStyle = '#8fb8c9'; c.fillRect(-9, -36, 18, 36); c.fillStyle = '#5e8798'; c.fillRect(-22, -10, 44, 10);
    for (let y = -33; y < -10; y += 5) for (let x = -7; x < 7; x += 5) { c.fillStyle = (x + y) % 3 ? '#ffd97a' : '#3b5866'; c.fillRect(x, y, 3.500, 3); } } },
  { name: 'Eurovea', x: 5423, y: 3930, draw(c) {
    c.fillStyle = '#7d9ad1'; c.beginPath(); c.moveTo(-7, 0); c.lineTo(-7, -42); c.lineTo(7, -46); c.lineTo(7, 0); c.fill(); c.fillStyle = '#4d679b'; c.fillRect(-20, -11, 40, 11);
    c.fillStyle = '#ffe9b0'; for (let y = -39; y < -12; y += 6) c.fillRect(-5, y, 10, 2.500); } },
];

// ---- the infection's portrait: each trait adds something to it ----
const PORTRAIT = `<svg viewBox="0 0 200 150" aria-hidden="true">
  <g class="extra" data-trait="FAST" stroke="#ffc83d" stroke-width="5" stroke-linecap="round"><path d="M4 48h34M0 74h28M8 100h30M12 122h20"/></g>
  <path d="M48 150c2-24 20-34 52-34s50 10 52 34z" fill="#6b5470"/><path d="M84 118l10 16 8-12 8 14 8-18z" fill="#8f1230"/>
  <ellipse cx="54" cy="74" rx="9" ry="13" fill="#7fae36"/><ellipse cx="146" cy="74" rx="9" ry="13" fill="#7fae36"/>
  <path d="M56 62c0-32 18-48 44-48s44 16 44 48c0 38-16 62-44 62S56 100 56 62z" fill="#9fce4a"/>
  <path d="M104 14c26 2 40 18 40 48 0 38-16 62-44 62 24-14 30-34 28-60-1-22-8-40-24-50z" fill="#7fae36"/>
  <path d="M62 40c8-18 20-26 38-26 6 0 12 1 17 3l-9 9-7-6-8 10-8-7-10 14z" fill="#3c4a22"/>
  <circle cx="82" cy="66" r="14" fill="#fff"/><circle cx="121" cy="68" r="10" fill="#fff"/><circle cx="85" cy="68" r="5" fill="#e5283c"/><circle cx="121" cy="70" r="4" fill="#e5283c"/>
  <path d="M66 50l24 4M112 56l20-6" stroke="#3c4a22" stroke-width="5" stroke-linecap="round"/>
  <path d="M76 98q24-14 50 0-2 14-25 14T76 98z" fill="#4a0a17"/><path d="M84 95l3 8 4-9zM98 92l3 9 4-9zM113 94l3 8 4-6z" fill="#fff6d8"/>
  <path d="M132 84l8 14M128 92l14-3" stroke="#4e6e1d" stroke-width="3" stroke-linecap="round"/>
  <g class="extra" data-trait="WISE"><path d="M44 60q14 14 0 30M156 60q-14 14 0 30" stroke="#fff4e0" stroke-width="9" stroke-linecap="round" fill="none"/><path d="M44 66l9 3M46 78h9M156 66l-9 3M154 78h-9" stroke="#e5283c" stroke-width="3"/></g>
  <g class="extra" data-trait="TOUGH"><path d="M52 50c2-28 20-42 48-42s46 14 48 42l-10-4H62z" fill="#6d7f95"/><path d="M52 50l10-4h76l10 4v8H52z" fill="#48566a"/><path d="M96 8h8v38h-8z" fill="#8fa3bb"/><circle cx="66" cy="38" r="3" fill="#d7e2ee"/><circle cx="134" cy="38" r="3" fill="#d7e2ee"/></g>
  <g class="extra" data-trait="STRONG"><path d="M150 150c-6-20 0-36 16-40 16-2 26 10 26 40z" fill="#9fce4a"/><path d="M156 114l-4-20 10 14zM170 108l0-22 9 20zM184 114l7-18 3 22z" fill="#fff6d8"/></g>
  <g class="extra" data-trait="SWIMMING"><path d="M100 8l-10-8h26z" fill="#2f9aa8"/><path d="M0 134q12-10 25 0t25 0 25 0 25 0 25 0 25 0 25 0 25 0v16H0z" fill="#2f9aa8d0"/><g fill="none" stroke="#bfeef2" stroke-width="2.500"><circle cx="30" cy="112" r="5"/><circle cx="20" cy="96" r="3"/><circle cx="172" cy="100" r="4"/></g></g>
</svg>`;

// ---- the picture on the start and end screen ----
function scene(mood) {
  const sky = { start: ['#5a2a5e', '#f0713a'], won: ['#4a7fb0', '#ffd08a'], lost: ['#2a0a1a', '#a3122c'] }[mood];
  const people = { start: [['running', 1], ['running', 4], ['zombie', 0], ['zombie', 1], ['zombie', 2]], won: [['calm', 0], ['calm', 1], ['police', 0], ['calm', 3], ['calm', 4]], lost: [0, 1, 2, 0, 1].map(i => ['zombie', i]) }[mood];
  const windows = [30, 48, 440, 458, 476].flatMap((x, i) => [88, 104, 120].map((y, j) => (i + j) % 3 ? `<rect x="${x}" y="${y}" width="8" height="9" fill="${mood === 'lost' ? '#5a1a2a' : '#ffd97a'}"/>` : '')).join('');
  return `<svg viewBox="0 0 560 220" aria-hidden="true"><defs><linearGradient id="sky" x2="0" y2="1"><stop stop-color="${sky[0]}"/><stop offset="1" stop-color="${sky[1]}"/></linearGradient></defs>
    <rect width="560" height="220" fill="url(#sky)"/><circle cx="${mood === 'won' ? 420 : 400}" cy="62" r="34" fill="${mood === 'lost' ? '#ff5a4a' : '#fff0c8'}"/>
    <path d="M0 130l60-22 70 14 60-40h140l70 36 80-16 80 24v94H0z" fill="#46284f"/>
    <g fill="#f4e6cf"><rect x="205" y="48" width="110" height="46"/><rect x="196" y="32" width="20" height="62"/><rect x="304" y="32" width="20" height="62"/></g>
    <g fill="#d2492a"><path d="M193 32l13-22 13 22zM301 32l13-22 13 22zM218 48l10-14h64l10 14z"/></g><g fill="#5a3a5e"><path d="M224 58h12v14h-12zM254 58h12v14h-12zM284 58h12v14h-12z"/></g>
    <g fill="#2f1b3a"><path d="M20 78h48v90H20zM430 76h66v92h-66zM76 104h50v64H76zM380 110h44v58h-44zM502 100h50v68h-50z"/></g>${windows}
    <path d="M0 160h560v60H0z" fill="#1f1729"/><path d="M0 192h560" stroke="#ffc83d" stroke-width="4" stroke-dasharray="26 20"/>
    ${people.map(([kind, look], i) => `<image href="${inSvg(kind, look, 0.200 + i * 0.300)}" x="${(mood === 'start' ? [400, 330, 60, 130, 200] : [90, 170, 250, 330, 410])[i]}" y="${116 + i % 2 * 8}" width="66" height="78"/>`).join('')}</svg>`;
}
