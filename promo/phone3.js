// Retro stilizzato del telefono, usato da promo/1.0.
// Del Phone (3) segue solo la disposizione di fotocamere, flash, led rosso e Glyph Matrix: niente
// pannelli, viti o altri dettagli del prodotto vero. 870 unità di larghezza.
function phone3({ chiaro = false, stile = '' } = {}) {
  const c = chiaro ? { a: '#fff', b: '#e9e9e9', bordo: '#d6d6d6', anello: '#c9c9c9' } : { a: '#1e1e1e', b: '#121212', bordo: '#2c2c2c', anello: '#3a3a3a' };
  const id = chiaro ? 'p3c' : 'p3s';
  const lente = (x, y, r) => `<circle cx="${x}" cy="${y}" r="${r}" fill="url(#${id}l)" stroke="${c.anello}" stroke-width="7"/>`;
  // L'iniziale come la disegna app/Glyph.kt: lettera 5x7, ogni punto 2x2 LED, passo 3, su 25x25.
  const G = ['.###.', '#...#', '#....', '#.###', '#...#', '#...#', '.###.'], acceso = new Set();
  G.forEach((r, y) => [...r].forEach((s, x) => { if (s === '#') for (const a of [0, 1]) for (const b of [0, 1]) acceso.add((2 + y * 3 + a) * 25 + 5 + x * 3 + b); }));
  let led = '';
  for (let y = 0; y < 25; y++) for (let x = 0; x < 25; x++) if ((x - 12) ** 2 + (y - 12) ** 2 <= 158)
    led += `<rect x="${(697 + (x - 12) * 9.2 - 3.8).toFixed(1)}" y="${(174 + (y - 12) * 9.2 - 3.8).toFixed(1)}" width="7.6" height="7.6" rx="1.6" fill="${acceso.has(y * 25 + x) ? '#fff' : '#222'}"/>`;
  return `<svg viewBox="0 0 870 1848" style="${stile}" role="img" aria-label="Retro del telefono con una G sulla Glyph Matrix"><defs>
    <linearGradient id="${id}v" x1="0" y1="0" x2=".5" y2="1"><stop stop-color="${c.a}"/><stop offset=".7" stop-color="${c.b}"/></linearGradient>
    <radialGradient id="${id}l" cx=".4" cy=".38" r=".7"><stop offset=".1" stop-color="#3a3a3a"/><stop offset=".32" stop-color="#0d0d0d"/></radialGradient></defs>
    <rect x="1.5" y="1.5" width="867" height="1845" rx="110" fill="url(#${id}v)" stroke="${c.bordo}" stroke-width="3"/>
    ${lente(130, 196, 73)}${lente(172, 442, 86)}${lente(436, 442, 86)}
    <circle cx="435" cy="174" r="25" fill="#f3e6cf" stroke="${c.anello}" stroke-width="7"/><rect x="306" y="531" width="40" height="40" rx="5" fill="#d71921"/>
    <circle cx="697" cy="174" r="128" fill="#0b0b0b" stroke="${c.anello}" stroke-width="6"/>${led}</svg>`;
}
