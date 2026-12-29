/* Liest Ladungen (Datum und kWh) aus Screenshots, komplett auf dem Gerät: kein Bild und kein Text geht ins Netz.
   Texterkennung: Tesseract (WebAssembly) mit deutschem Modell, siehe LICENSE.txt. */
{
const DIR = new URL('.', document.currentScript.src).href;
const MON = {jan:1, feb:2, mär:3, mar:3, maer:3, mrz:3, apr:4, mai:5, may:5, jun:6, jul:7, aug:8, sep:9, okt:10, oct:10, nov:11, dez:12, dec:12};
const MW = '(jan|feb|mär|mar|maer|mrz|apr|mai|may|jun|jul|aug|sep|okt|oct|nov|dez|dec)[a-zäöü]*';
const pad = n => String(n).padStart(2, '0');
const local = d => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

/* ---------- Text auswerten (ohne Bild, dadurch einzeln testbar) ---------- */

/** Alle Tagesdaten in einer Zeile. ctx.year/ctx.month: Jahr und Monat aus einer Überschrift wie „Dezember 2026“. */
function dates(t, ctx, now) {
 const out = [], add = (y, m, d) => {
  let guess = false;
  if (y == null) { y = ctx.year || now.getFullYear(); guess = !ctx.year; }
  if (y < 100) y += 2000;
  let x = new Date(y, m - 1, d);
  if (guess && x > now) x = new Date(--y, m - 1, d); // ohne Jahr: letzter Tag, den es schon gab
  if (x.getMonth() === m - 1 && x.getDate() === d && y > 2009) out.push(local(x));
 };
 let r = t.toLowerCase();
 const eat = (re, f) => { r = r.replace(re, (...m) => { f(m); return ' '; }); };
 eat(/(20\d\d)-(\d\d?)-(\d\d?)/g, m => add(+m[1], +m[2], +m[3]));
 eat(/(\d\d?)\s?[.,/]\s?(\d\d?)\s?[.,/]\s?(20\d\d|\d\d)(?![\d.,]*\d)/g, m => add(+m[3], +m[2], +m[1]));
 eat(new RegExp(`(\\d\\d?)[.,]?\\s*${MW}\\.?,?(?:\\s*(20\\d\\d))?`, 'g'), m => add(m[3] ? +m[3] : null, MON[m[2]], +m[1]));
 eat(new RegExp(`${MW}\\.?\\s+(\\d\\d?)(?!\\d)(?:,?\\s*(20\\d\\d))?`, 'g'), m => add(m[3] ? +m[3] : null, MON[m[1]], +m[2]));
 eat(/(?:^|[^\d.,])(\d\d?)\.\s?(\d\d?)\.(?!\d)/g, m => { if (+m[2] <= 12) add(null, +m[2], +m[1]); });
 if (/(^|\s)heute\b/.test(r)) out.push(local(now));
 if (/(^|\s)gestern\b/.test(r)) out.push(local(new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1)));
 return {list:out, rest:r};
}
const KWH = /(\d{1,4}(?:\s?[.,]\s?\d{1,3})?)\s*[kK]\s?[wWvV]{1,2}\s?[hHnb]\b/;
const toNum = s => parseFloat(s.replace(/\s/g, '').replace(',', '.'));
const SUM = /gesamt|summe|total|insgesamt|monat|jahr|durchschnitt|ø/i;

/** „19“ und „kWh“ direkt nebeneinander gehören zusammen, auch wenn daneben etwas höher oder tiefer steht (z. B. der Preis). */
function joinUnit(words) {
 const used = new Set(), out = [];
 for (const u of words) {
  if (!/^k\s?[wWvV]{1,2}\s?[hHnb]\b/i.test(u.t)) continue;
  const h = u.y1 - u.y0;
  const n = words.filter(w => !used.has(w) && /\d$/.test(w.t) && w.x1 <= u.x0 + h / 2 && u.x0 - w.x1 < 1.5 * h && Math.min(w.y1, u.y1) - Math.max(w.y0, u.y0) > 0.5 * Math.min(h, w.y1 - w.y0)).sort((a, b) => b.x1 - a.x1)[0];
  if (!n) continue;
  used.add(n); used.add(u);
  out.push({t:n.t + ' ' + u.t, x0:n.x0, x1:u.x1, y0:Math.min(n.y0, u.y0), y1:Math.max(n.y1, u.y1)});
 }
 return words.filter(w => !used.has(w)).concat(out);
}

/** Wörter mit Rahmen {t,x0,y0,x1,y1} zu optischen Zeilen ordnen. */
function lines(words) {
 const out = [];
 for (const w of [...words].sort((a, b) => (a.y0 + a.y1) - (b.y0 + b.y1))) {
  const c = (w.y0 + w.y1) / 2, h = w.y1 - w.y0;
  const l = out.find(l => Math.abs(l.c - c) < 0.5 * Math.min(l.h, h) || (c > l.y0 && c < l.y1 && l.c > w.y0 && l.c < w.y1));
  if (l) { l.w.push(w); l.y0 = Math.min(l.y0, w.y0); l.y1 = Math.max(l.y1, w.y1); }
  else out.push({w:[w], c, h, y0:w.y0, y1:w.y1});
 }
 for (const l of out) { l.w.sort((a, b) => a.x0 - b.x0); l.t = l.w.map(w => w.t).join(' '); }
 return out.sort((a, b) => a.c - b.c);
}

/** Aus erkannten Wörtern Ladungen machen: [{date, kwh, y0, y1}]. miss sammelt Tage, bei denen der Wert nicht lesbar war. */
function rowsFrom(words, now = new Date(), miss = []) {
 const got = pick(words, now, miss), have = new Set(got.map(r => r.date));
 for (let i = miss.length; i--;) if (have.has(miss[i])) miss.splice(i, 1);
 return got;
}
function pick(words, now, miss) {
 const ls = lines(joinUnit(words)), ctx = {year:null, month:null}, head = new RegExp(`(?:^|[^\\d.,\\s])\\s*${MW}\\s+(20\\d\\d)`);
 for (const l of ls) {
  const m = l.t.toLowerCase().match(head); // Überschrift wie „Dezember 2026“ gilt für alles darunter
  if (m) { ctx.month = MON[m[1]]; ctx.year = +m[2]; }
  const d = dates(l.t, ctx, now);
  l.range = d.list.length > 1; l.date = d.list.length === 1 ? d.list[0] : null;
  const k = d.rest.match(KWH); l.kwh = k ? toNum(k[1]) : null;
  const n = ctx.month && !d.list.length && d.rest.match(/^\W*(?:(?:mo|di|mi|do|fr|sa|so)[a-z]*[.,]?\s*)?(\d\d?)\.?(?:\s|$)/); // nur Tageszahl unter der Überschrift
  if (n) { const x = new Date(ctx.year, ctx.month - 1, +n[1]); if (x.getMonth() === ctx.month - 1) l.day = local(x); }
  l.sum = SUM.test(d.rest) && !l.date; l.rest = d.rest;
 }
 const row = (d, k) => ({date:d.date, kwh:k.kwh, y0:Math.min(d.y0, k.y0), y1:Math.max(d.y1, k.y1)});
 const D = ls.filter(l => l.date), K = ls.filter(l => l.kwh && !l.sum && !l.range);
 miss.push(...(D.length ? D.map(l => l.date) : ls.filter(l => l.day).map(l => l.day)));
 if (!D.length) return ls.filter(l => l.day && l.kwh && !l.sum).map(l => row({...l, date:l.day}, l));
 // 1. Datum und kWh in derselben Zeile
 const same = D.filter(l => l.kwh);
 if (same.length && same.length * 2 >= D.length) return same.map(l => row(l, l));
 // 2. Datum und kWh in getrennten Zeilen: herausfinden, ob das Datum darüber oder darunter steht
 if (K.length) {
  const med = a => a.sort((x, y) => x - y)[a.length >> 1];
  const down = [], up = []; // Abstand jeder kWh-Angabe zum Datum davor und danach
  for (const k of K) {
   const v = D.filter(d => d.c <= k.c).pop(), n = D.find(d => d.c > k.c);
   if (v) down.push(k.c - v.c); if (n) up.push(n.c - k.c);
  }
  const above = !up.length || (down.length && med(down) <= med(up));
  const out = [];
  for (const k of K) {
   const d = above ? D.filter(d => d.c <= k.c).pop() : D.find(d => d.c >= k.c);
   if (d) out.push(row(d, k));
  }
  return out;
 }
 // 3. Einheit steht nur in der Spaltenüberschrift: erste Zahl neben dem Datum, die weder Uhrzeit noch Preis ist
 if (!ls.some(l => /k\s?wh/i.test(l.t))) return [];
 return D.map(l => { const m = l.rest.replace(/\d+[.,]?\d*\s*(€|eur|%|min|km|kw\b)/g, ' ').replace(/\d+:\d+(:\d+)?/g, ' ').match(/\d{1,3}(?:[.,]\d{1,3})?/); return m ? row(l, {...l, kwh:toNum(m[0])}) : null; }).filter(Boolean);
}

/* ---------- Bild vorbereiten und lesen ---------- */

/** Graustufen, dunkle Bildteile umdrehen (dunkles Design, farbige Karten), passende Größe. */
async function prepare(file) {
 const bmp = await createImageBitmap(file);
 const z = Math.min(2, Math.max(0.5, 1300 / bmp.width));
 const w = Math.round(bmp.width * z), h = Math.min(12000, Math.round(bmp.height * z));
 const c = document.createElement('canvas'); c.width = w; c.height = h;
 const g = c.getContext('2d', {willReadFrequently:true});
 g.imageSmoothingQuality = 'high'; g.fillStyle = '#fff'; g.fillRect(0, 0, w, h); g.drawImage(bmp, 0, 0, w, h); bmp.close();
 const im = g.getImageData(0, 0, w, h), p = im.data, n = w * h, L = new Uint8Array(n);
 for (let i = 0; i < n; i++) L[i] = (p[i * 4] * 77 + p[i * 4 + 1] * 150 + p[i * 4 + 2] * 29) >> 8;
 // Hintergrund je Kachel = häufigster Grauwert; danach Abstand zum Hintergrund als Schwärze
 const T = 32, tw = Math.ceil(w / T), th = Math.ceil(h / T), B = new Uint8Array(tw * th), hist = new Uint16Array(32);
 for (let ty = 0; ty < th; ty++) for (let tx = 0; tx < tw; tx++) {
  hist.fill(0);
  const x0 = Math.max(0, tx * T - T), x1 = Math.min(w, tx * T + 2 * T), y0 = Math.max(0, ty * T - 8), y1 = Math.min(h, ty * T + T + 8);
  for (let y = y0; y < y1; y += 2) for (let x = x0; x < x1; x += 2) hist[L[y * w + x] >> 3]++;
  let b = 0; for (let k = 1; k < 32; k++) if (hist[k] > hist[b]) b = k;
  B[ty * tw + tx] = b * 8 + 4;
 }
 for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
  const i = y * w + x, d = Math.abs(L[i] - B[(y / T | 0) * tw + (x / T | 0)]);
  p[i * 4] = p[i * 4 + 1] = p[i * 4 + 2] = d < 14 ? 255 : Math.max(0, 255 - d * 2); p[i * 4 + 3] = 255;
 }
 const o = document.createElement('canvas'); o.width = w; o.height = h; o.getContext('2d').putImageData(im, 0, 0);
 return {clean:o, view:c};
}

let libs = null;
function load() {
 return libs || (libs = (async () => {
  const get = async f => { const r = await fetch(DIR + f); if (!r.ok) throw new Error(f + ' fehlt'); return r; };
  const [core, work, lang] = await Promise.all([
   get('tesseract-core.js').then(r => r.text()), get('worker.min.js').then(r => r.text()), get('deu.traineddata').then(r => r.blob()),
   window.Tesseract ? 0 : new Promise((ok, no) => { const s = document.createElement('script'); s.src = DIR + 'tesseract.min.js'; s.onload = ok; s.onerror = () => no(new Error('tesseract.min.js fehlt')); document.head.append(s); })]);
  // Kern, Modell und Worker in einem Stück. fetch liefert im Worker nur das Modell: Er kann nichts aus dem Netz laden oder dorthin schicken
  const b64 = await new Promise((ok, no) => { const f = new FileReader(); f.onload = () => ok(f.result.split(',')[1]); f.onerror = no; f.readAsDataURL(lang); });
  const own = `{const m="${b64}";self.fetch=async u=>{if(!/deu\\.traineddata$/.test(u))throw new Error('gesperrt');return new Response(Uint8Array.from(atob(m),c=>c.charCodeAt(0)))}}\n`;
  return URL.createObjectURL(new Blob([own, core, '\n;\n', work], {type:'text/javascript'}));
 })().catch(e => { libs = null; throw e; }));
}

/** Screenshots lesen. onStep(nr, anteil 0..1), signal bricht ab. Liefert {rows:[{date, kwh, img}], missing:[Tage ohne lesbaren Wert]} */
async function read(files, {onStep = () => {}, signal} = {}) {
 const stop = () => { if (signal && signal.aborted) throw Object.assign(new Error('Abgebrochen'), {code:'cancelled'}); };
 onStep(0, 0);
 const l = await load(); stop();
 let cur = 0, w = null, no = null;
 const gone = new Promise((_, r) => { no = r; }); gone.catch(() => {});
 const abort = () => { if (w) w.terminate(); no(Object.assign(new Error('Abgebrochen'), {code:'cancelled'})); };
 if (signal) signal.addEventListener('abort', abort, {once:true});
 const run = async () => {
  w = await Tesseract.createWorker('deu', 1, {workerPath:l, langPath:DIR, workerBlobURL:false, cacheMethod:'none', gzip:false,
   logger:m => { if (m.status === 'recognizing text') onStep(cur, m.progress); }, errorHandler:e => no(new Error(String(e && e.message || e)))});
  stop();
  await w.setParameters({tessedit_pageseg_mode:'11', preserve_interword_spaces:'1', user_defined_dpi:'300'});
  const out = [], miss = [];
  for (cur = 0; cur < files.length; cur++) {
   onStep(cur, 0);
   const {clean, view} = await prepare(files[cur]);
   const {data} = await w.recognize(clean, {}, {text:false, blocks:true}); stop();
   const words = [];
   for (const b of data.blocks || []) for (const p of b.paragraphs) for (const li of p.lines) for (const x of li.words)
    if (x.text.trim() && x.confidence > 20) words.push({t:x.text.trim(), ...x.bbox});
   const m0 = [];
   for (const r of rowsFrom(words, new Date(), m0)) {
    const m = 14, y = Math.max(0, r.y0 - m), h = Math.min(view.height, r.y1 + m) - y, c = document.createElement('canvas');
    const s = Math.min(1, 700 / view.width); c.width = view.width * s; c.height = Math.max(1, h * s);
    c.getContext('2d').drawImage(view, 0, y, view.width, h, 0, 0, c.width, c.height);
    out.push({date:r.date, kwh:r.kwh, img:c.toDataURL('image/jpeg', 0.8)});
   }
   miss.push(...m0);
  }
  const have = new Set(out.map(r => r.date));
  return {rows:out, missing:[...new Set(miss)].filter(d => !have.has(d)).sort()};
 };
 try { return await Promise.race([run(), gone]); }
 finally { if (signal) signal.removeEventListener('abort', abort); if (w) w.terminate(); }
}
window.LadeOcr = {read, rowsFrom, lines};
}
