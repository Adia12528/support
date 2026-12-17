// Sunport multiplayer server — one shared world.
// Serves public/index.html (the game) and a WebSocket at /ws that relays: player state, proximity chat,
// ride-along seats and WebRTC signalling (voice is peer-to-peer; the server never touches audio).
import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { WebSocketServer } from 'ws';

const PORT = +process.env.PORT || 3000, MAX = +process.env.MAX_PLAYERS || 16;
const ROOT = path.join(path.dirname(fileURLToPath(import.meta.url)), 'public');
const ICE = [{ urls: 'stun:stun.l.google.com:19302' }, { urls: 'stun:stun1.l.google.com:19302' }];
if (process.env.TURN_URL) ICE.push({ urls: process.env.TURN_URL, username: process.env.TURN_USER || '', credential: process.env.TURN_PASS || '' });
// seats per vehicle type (must match src/seats.js)
const SEATS = { sedan: 4, taxi: 4, cop: 4, sport: 2, super: 2, muscle: 4, hatch: 4, limo: 8, jeep: 4, suv: 4, pickup: 4, wagon: 4, minivan: 6, hotrod: 2, lambo: 2, ferrari: 2, bugatti: 2, rolls: 4, audi: 4, bullet: 2, apache: 2, ninja: 2, scooter: 2, ambulance: 4, truck: 2, bus: 24, monster: 2, tractor: 2, rickshaw: 3, motorbike: 2, bicycle: 1, speedboat: 4, jetski: 2, plane: 4, jet: 2, biplane: 2, heli: 4, airliner: 40, trainer: 2, bush: 2, racer: 2, aerobat: 2, tourer: 2 };
const CHAT_RANGE = 90, T0 = Date.now();
const hoursNow = () => (9.7 + (Date.now() - T0) / 1000 / 100) % 24; // 1 game hour = 100 s, same as the client

const MIME = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.png': 'image/png', '.ico': 'image/x-icon', '.woff2': 'font/woff2', '.apk': 'application/vnd.android.package-archive' };
const INDEX_PATH = path.join(ROOT, 'index.html');
let indexMeta = { v: '0', size: 0 };
try {
  const buf = fs.readFileSync(INDEX_PATH);
  indexMeta = { v: crypto.createHash('sha256').update(buf).digest('hex').slice(0, 16), size: buf.length };
} catch { /* ignore if missing */ }
const server = http.createServer((req, res) => {
  const u = (req.url || '/').split('?')[0];
  if (u === '/health') { res.writeHead(200, { 'content-type': 'application/json' }); res.end(JSON.stringify({ ok: true, players: players.size, rooms: roomCounts() })); return; }
  if (u === '/version.json') { res.writeHead(200, { 'content-type': 'application/json', 'cache-control': 'no-cache, no-store' }); res.end(JSON.stringify(indexMeta)); return; }
  const f = path.join(ROOT, u === '/' ? 'index.html' : path.normalize(u).replace(/^(\.\.[/\\])+/, ''));
  if (!f.startsWith(ROOT)) { res.writeHead(403); res.end(); return; }
  fs.readFile(f, (err, data) => {
    if (err) { res.writeHead(404, { 'content-type': 'text/plain' }); res.end('Not found. Put the built game at server/public/index.html'); return; }
    const ext = path.extname(f);
    const headers = { 'content-type': MIME[ext] || 'application/octet-stream', 'cache-control': 'no-cache' };
    if (ext === '.apk') headers['content-disposition'] = 'attachment; filename="sunport.apk"';
    res.writeHead(200, headers); res.end(data);
  });
});

const wss = new WebSocketServer({ server, path: '/ws', maxPayload: 64 * 1024 });
const players = new Map(); let nextId = 1;
// per-room world memory: vehicles left behind by players (u -> state) and parked cars already taken (index)
const worlds = new Map();
const world = (r) => { let w = worlds.get(r); if (!w) { w = { drops: new Map(), taken: new Set() }; worlds.set(r, w); } return w; };
const roomOf = (s) => clean(s, 12).toLowerCase().replace(/[^a-z0-9_-]/g, '') || 'public';
const roomCounts = () => { const o = {}; for (const p of players.values()) o[p.room] = (o[p.room] || 0) + 1; return o; };
const send = (p, o) => { if (p.ws.readyState === 1) p.ws.send(JSON.stringify(o)); };
const bcast = (o, except, room) => { const s = JSON.stringify(o); const r = room || (except && except.room); for (const p of players.values()) if (p !== except && (!r || p.room === r) && p.ws.readyState === 1) p.ws.send(s); };
const clean = (s, n) => String(s || '').replace(/[\u0000-\u001f<>]/g, '').trim().slice(0, n);
const num = (v, d = 0) => (Number.isFinite(+v) ? +v : d);

function hostKey(h) { const s = h.s; if (!s) return ''; if (s.m === 'c' && s.vt) return s.vt; if (s.m === 'a' && s.at) return s.at; return ''; }
function unseat(p, notify = true) {
  if (!p.ride) return; const host = players.get(p.ride.host); p.ride = null;
  if (notify) bcast({ t: 'seat', id: p.id, host: 0, seat: 0 }, null, p.room);
}
function ejectPassengers(h) { for (const q of players.values()) if (q.ride && q.ride.host === h.id) unseat(q); }

// live leaderboard: richest players per room, pushed every 8 s (in-memory; resets when the server restarts)
setInterval(() => {
  const rooms = new Map();
  for (const q of players.values()) if (q.joined && q.money != null) { let l = rooms.get(q.room); if (!l) rooms.set(q.room, (l = [])); l.push(q); }
  for (const [room, l] of rooms) {
    l.sort((x, y) => y.money - x.money);
    bcast({ t: 'lb', a: l.slice(0, 8).map((q) => [q.id, q.name, q.money]) }, null, room);
  }
}, 8000);

wss.on('connection', (ws) => {
  if (players.size >= MAX) { ws.send(JSON.stringify({ t: 'err', m: 'Server is full (' + MAX + ' players). Try again in a moment.' })); ws.close(); return; }
  const p = { id: nextId++, ws, room: 'public', name: 'Player', look: null, s: null, ride: null, joined: false, lastChat: 0, alive: true, hostVeh: '' };
  ws.on('pong', () => { p.alive = true; }); try { ws._socket.setNoDelay(true); } catch { /* ignore */ }
  ws.on('message', (raw) => {
    let m; try { m = JSON.parse(raw); } catch { return; }
    switch (m.t) {
      case 'join': {
        if (p.joined) return; p.joined = true; p.room = roomOf(m.room); p.name = clean(m.name, 16) || 'Player' + p.id; p.look = m.look && typeof m.look === 'object' ? m.look : null; players.set(p.id, p);
        send(p, { t: 'welcome', id: p.id, ice: ICE, time: hoursNow(), room: p.room, rooms: roomCounts(), drops: [...world(p.room).drops.values()], taken: [...world(p.room).taken], players: [...players.values()].filter((q) => q !== p && q.room === p.room).map((q) => ({ id: q.id, name: q.name, look: q.look, s: q.s, host: q.ride ? q.ride.host : 0, seat: q.ride ? q.ride.seat : 0 })) });
        bcast({ t: 'join', id: p.id, name: p.name, look: p.look }, p); break;
      }
      case 's': { // state: x,y,z,yaw,m(ode),sp, sw(im), g(round), vy, ch(ute), vt(vehicle type), vc(colour), pi(tch), ro(ll), st(eer), vf(wheel speed), lk(look yaw)
        if (!p.joined || !m.s) return; const s = m.s; p.s = { x: num(s.x), y: num(s.y), z: num(s.z), yaw: num(s.yaw), m: clean(s.m, 4), sp: num(s.sp), sw: s.sw ? 1 : 0, g: s.g ? 1 : 0, vy: num(s.vy), ch: s.ch ? 1 : 0, vt: clean(s.vt, 12), at: clean(s.at, 12), q: Array.isArray(s.q) ? s.q.slice(0, 4).map(num) : null, vc: num(s.vc), pi: num(s.pi), ro: num(s.ro), st: num(s.st), vf: num(s.vf), lk: num(s.lk), ins: clean(s.ins, 12), ho: s.ho ? 1 : 0, au: num(s.au), gn: Math.max(0, Math.min(4, num(s.gn, 0) | 0)), hr: num(s.hr, 1), bn: s.bn ? 1 : 0, dd: s.dd ? 1 : 0, bs: s.bs ? 1 : 0, br: s.br ? 1 : 0, hb: s.hb ? 1 : 0, sr: s.sr ? 1 : 0, th: num(s.th), ab: s.ab ? 1 : 0 };
        if (p.ride) { const h = players.get(p.ride.host); if (!h || !h.s || !hostKey(h)) unseat(p); }
        if (!hostKey(p)) ejectPassengers(p); else if (p.hostVeh && p.hostVeh !== hostKey(p)) ejectPassengers(p);
        p.hostVeh = hostKey(p) || '';
        bcast({ t: 's', id: p.id, s: p.s }, p); break;
      }
      case 'look': { if (!p.joined) return; p.look = m.look && typeof m.look === 'object' ? m.look : p.look; bcast({ t: 'look', id: p.id, look: p.look }, p); break; }
      case 'chat': {
        if (!p.joined) return; const now = Date.now(); if (now - p.lastChat < 700) return; p.lastChat = now; const txt = clean(m.m, 140); if (!txt) return;
        const o = { t: 'chat', id: p.id, name: p.name, m: txt, g: m.g ? 1 : 0 };
        for (const q of players.values()) { if (q === p || q.room !== p.room) continue; if (m.g || (p.s && q.s && Math.hypot(p.s.x - q.s.x, p.s.z - q.s.z) < CHAT_RANGE)) send(q, o); }
        send(p, { ...o, echo: 1 }); break;
      }
      case 'emote': { if (!p.joined) return; bcast({ t: 'emote', id: p.id, e: clean(m.e, 12) }, p); break; }
      case 'board': {
        if (!p.joined) return; const h = players.get(+m.host); if (!h || h === p || h.room !== p.room || !h.s || !hostKey(h)) { send(p, { t: 'denied', m: 'That vehicle is not available.' }); return; }
        if (p.s && h.s && Math.hypot(p.s.x - h.s.x, p.s.z - h.s.z) > 14) { send(p, { t: 'denied', m: 'Too far from the vehicle.' }); return; }
        const cap = SEATS[hostKey(h)] || 2, seatTaken = new Set([...players.values()].filter((q) => q.ride && q.ride.host === h.id).map((q) => q.ride.seat)); unseat(p, false);
        let seat = -1; const want = +m.seat; if (want > 0 && want < cap && !seatTaken.has(want)) seat = want; else for (let i = 1; i < cap; i++) if (!seatTaken.has(i)) { seat = i; break; }
        if (seat < 0) { send(p, { t: 'denied', m: 'No free seats.' }); return; }
        p.ride = { host: h.id, seat }; bcast({ t: 'seat', id: p.id, host: h.id, seat }, null, p.room); break;
      }
      case 'unboard': { if (p.joined) unseat(p); break; }
      case 'w': { // ambient world (traffic + pedestrians) streamed by the nearest player to those who depend on them
        if (!p.joined || !Array.isArray(m.to)) return; const o = JSON.stringify({ t: 'w', from: p.id, v: m.v, p: m.p });
        for (const id of m.to.slice(0, 16)) { const q = players.get(+id); if (q && q !== p && q.room === p.room && q.ws.readyState === 1) q.ws.send(o); } break;
      }
      case 'tr': { if (p.joined) bcast({ t: 'tr', d: m.d }, p); break; }
      case 'drop': { // a player left a vehicle behind: everyone keeps seeing it
        if (!p.joined) return; const u = clean(m.u, 24), d = { t: 'drop', u, vt: clean(m.vt, 12), x: num(m.x), y: num(m.y), z: num(m.z), yaw: num(m.yaw), vc: num(m.vc), hp: num(m.hp), dd: m.dd ? 1 : 0 };
        if (!u || !d.vt) return; const dr = world(p.room).drops; dr.set(u, d); while (dr.size > 60) { const k = dr.keys().next().value; dr.delete(k); bcast({ t: 'pick', u: k }, null, p.room); } bcast(d, p); break;
      }
      case 'pick': { if (!p.joined) return; const u = clean(m.u, 24); world(p.room).drops.delete(u); bcast({ t: 'pick', u }, p); break; }
      case 'sh': { if (!p.joined || !Array.isArray(m.a)) return; bcast({ t: 'sh', a: m.a.slice(0, 6).map(num) }, p); break; }
      case 'boom': { if (!p.joined) return; bcast({ t: 'boom', x: num(m.x), y: num(m.y), z: num(m.z), vt: clean(m.vt, 12) }, p); break; }
      case 'park': { if (!p.joined) return; const k = Math.floor(num(m.k, -1)); if (k >= 0 && k < 5000) { world(p.room).taken.add(k); bcast({ t: 'park', k }, p); } break; }
      case 'sig': { const q = players.get(+m.to); if (q && p.joined && q.room === p.room) send(q, { t: 'sig', from: p.id, d: m.d }); break; }
      case 'ping': send(p, { t: 'pong', c: m.c, ts: num(m.ts) }); break;
      case 'score': { if (!p.joined) return; p.money = Math.max(0, Math.min(1e9, Math.round(num(m.money)))); p.best = Math.max(p.best || 0, p.money); break; }
    }
  });
  const gone = () => { if (!players.has(p.id)) return; ejectPassengers(p); unseat(p, false); players.delete(p.id); bcast({ t: 'leave', id: p.id }, null, p.room); if (!players.size) worlds.clear(); else if (![...players.values()].some((q) => q.room === p.room)) worlds.delete(p.room); };
  ws.on('close', gone); ws.on('error', gone);
});
setInterval(() => bcast({ t: 'time', h: hoursNow() }), 30000);
// drop dead sockets
setInterval(() => { for (const p of players.values()) { if (!p.alive) { p.ws.terminate(); continue; } p.alive = false; try { p.ws.ping(); } catch { /* ignore */ } } }, 20000);
server.listen(PORT, () => console.log(`Sunport server on :${PORT}  (max ${MAX} players)`));
