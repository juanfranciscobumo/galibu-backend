/* ============================================================================
 * Bues App · Prototipo interactivo — Iconos y componentes compartidos
 * ========================================================================== */
'use strict';

const ICON_PATHS = {
  home: '<path d="M3 10.5 12 3l9 7.5V21a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.6-3.6"/>',
  chat: '<path d="M21 12a8 8 0 0 1-8 8H4l2-3.2A8 8 0 1 1 21 12z"/>',
  history: '<path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/><path d="M12 7v5l4 2"/>',
  person: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
  bell: '<path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9"/><path d="M10.3 21a2 2 0 0 0 3.4 0"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  pin: '<path d="M12 21s7-5.7 7-11a7 7 0 1 0-14 0c0 5.3 7 11 7 11z"/><circle cx="12" cy="10" r="2.5"/>',
  chevronRight: '<path d="m9 6 6 6-6 6"/>',
  chevronDown: '<path d="m6 9 6 6 6-6"/>',
  arrowLeft: '<path d="M19 12H5m7 7-7-7 7-7"/>',
  arrowRight: '<path d="M5 12h14m-7-7 7 7-7 7"/>',
  filter: '<path d="M4 5h16l-6 7.2V19l-4 1.8v-8.6z"/>',
  star: '<path d="M12 2.6l2.9 5.9 6.5.9-4.7 4.6 1.1 6.5L12 17.4 6.2 20.5l1.1-6.5L2.6 9.4l6.5-.9z"/>',
  camera: '<path d="M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z"/><circle cx="12" cy="13.5" r="4"/>',
  close: '<path d="M6 6l12 12M18 6 6 18"/>',
  check: '<path d="m5 12 4.5 4.5L19 7"/>',
  edit: '<path d="M4 20h4L19 9l-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
  lock: '<rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>',
  help: '<circle cx="12" cy="12" r="9"/><path d="M9.5 9a2.6 2.6 0 1 1 3.8 2.3c-.8.4-1.3 1-1.3 1.9"/><circle cx="12" cy="17" r=".8" fill="currentColor" stroke="none"/>',
  logout: '<path d="M15 4h3a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-3"/><path d="M10 17l-5-5 5-5"/><path d="M5 12h11"/>',
  trash: '<path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v6M14 11v6"/>',
  swap: '<path d="M7 7h11l-3-3M17 17H6l3 3"/>',
  send: '<path d="M22 2 11 13M22 2l-7 20-4-9-9-4z"/>',
  gps: '<circle cx="12" cy="12" r="7"/><circle cx="12" cy="12" r="2" fill="currentColor" stroke="none"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3"/>',
  image: '<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="9" cy="10" r="2"/><path d="m21 16-4.5-4.5L7 20"/>',
  briefcase: '<rect x="3" y="7" width="18" height="13" rx="2"/><path d="M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M3 13h18"/>',
  calendar: '<rect x="4" y="5" width="16" height="16" rx="2"/><path d="M8 3v4M16 3v4M4 10h16"/>',
  eye: '<path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
  eyeOff: '<path d="M3 3l18 18"/><path d="M10.6 5.2A9.9 9.9 0 0 1 12 5c6.4 0 10 7 10 7a17 17 0 0 1-3.2 4.1M6.4 6.5A16.8 16.8 0 0 0 2 12s3.6 7 10 7c1.3 0 2.5-.2 3.6-.6"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
  shield: '<path d="M12 3 4.5 6v5.5c0 4.3 3.2 8.1 7.5 9.5 4.3-1.4 7.5-5.2 7.5-9.5V6z"/>',
  alert: '<path d="M12 3 2.5 20h19zM12 9v5M12 17.2v.3"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 7.5v.3"/>',
  bolt: '<path d="M13 2 4 14h6l-1 8 9-12h-6z"/>',
  droplet: '<path d="M12 3s6 6.3 6 10.5a6 6 0 0 1-12 0C6 9.3 12 3 12 3z"/>',
  wrench: '<path d="M14.5 6.5a4 4 0 0 0-5 5L3 18l3 3 6.5-6.5a4 4 0 0 0 5-5L15 12l-3-3z"/>',
  brush: '<path d="M18 3l3 3-9 9-3-3zM8 14c-2 0-3 1.5-3 3 0 1.2-.8 2.2-2 2.5 1 .8 2.2 1.5 4 1.5 2.8 0 4-1.7 4-4z"/>',
  leaf: '<path d="M20 4C9 4 4 9 4 16c0 2 .7 3.5 2 4.5C8 13 12 10 16 8.5 11 12 8 15 6.5 20.5 16 21 20 14 20 4z"/>',
  key: '<circle cx="8" cy="15" r="4"/><path d="m11 12 9-9M17 6l2 2M14 9l2 2"/>',
  bug: '<rect x="7" y="8" width="10" height="12" rx="5"/><path d="M9 8V6a3 3 0 0 1 6 0v2M3 11h4M17 11h4M3 17h4M17 17h4M12 8v12"/>',
  wallet: '<rect x="3" y="6" width="18" height="14" rx="2"/><path d="M3 10h18M16 14h3"/>',
  refresh: '<path d="M20 11a8 8 0 0 0-14.5-4M4 4v4h4M4 13a8 8 0 0 0 14.5 4M20 20v-4h-4"/>',
  doc: '<path d="M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"/>',
  card: '<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M3 10h18M7 15h4"/>',
  tag: '<path d="M3 12V4h8l9 9-8 8z"/><circle cx="8" cy="9" r="1.4"/>',
  users: '<circle cx="9" cy="8" r="3.5"/><path d="M2 20a7 7 0 0 1 14 0"/><path d="M16 4.5a3.5 3.5 0 0 1 0 7M18 14a6 6 0 0 1 4 6"/>',
  radar: '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="4"/><circle cx="12" cy="12" r="1" fill="currentColor" stroke="none"/>',
  sparkle: '<path d="M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z"/>',
  moon: '<path d="M20 14.5A8.5 8.5 0 0 1 9.5 4 8.5 8.5 0 1 0 20 14.5z"/>',
  flame: '<path d="M12 3s5 4.5 5 9a5 5 0 0 1-10 0c0-1.8.8-3.3 1.7-4.3.3 1.2 1 1.9 1.8 2.1C11 7.6 11.5 5 12 3z"/>'
};

function icon(name, size, sw) {
  const p = ICON_PATHS[name];
  if (!p) return '';
  const s = size || 20;
  const w = sw || 2;
  return `<svg width="${s}" height="${s}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${p}</svg>`;
}
function starSvg(size, filled) {
  const s = size || 14;
  return `<svg width="${s}" height="${s}" viewBox="0 0 24 24" fill="${filled ? 'currentColor' : 'none'}" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true">${ICON_PATHS.star}</svg>`;
}
function starsHtml(rating, size) {
  const r = Math.round(Number(rating) || 0);
  let out = '<span class="stars">';
  for (let i = 1; i <= 5; i++) out += `<span class="${i <= r ? '' : 'star-empty'}">${starSvg(size || 13, i <= r)}</span>`;
  return out + '</span>';
}

function hexA(hex, a) {
  const h = hex.replace('#', '');
  const n = parseInt(h.length === 3 ? h.split('').map(c => c + c).join('') : h, 16);
  return `rgba(${(n >> 16) & 255}, ${(n >> 8) & 255}, ${n & 255}, ${a})`;
}
function tintText(hex) {
  const map = {
    '#EAB308': '#A16207', '#F59E0B': '#B45309', '#16A34A': '#15803D',
    '#0066FF': '#0052CC', '#702080': '#702080', '#BA1A1A': '#B91C1C',
    '#D97706': '#B45309', '#DC2626': '#B91C1C', '#64748B': '#475569'
  };
  return map[String(hex).toUpperCase()] || hex;
}
function statePill(label, color, solid) {
  if (solid) return `<span class="req-state" style="background:${color};color:#FFFFFF">${esc(label)}</span>`;
  const c = color || '#64748B';
  return `<span class="req-state" style="background:${hexA(c, .13)};color:${tintText(c)}">${esc(label)}</span>`;
}

/* ------------------------------ Datos / helpers --------------------------- */
function getUser(id) { return S.db.users[id] || null; }
function getJob(id) { return S.db.jobs.find(j => j.id === id) || null; }
function ratingsFor(userId) {
  return S.db.ratings.filter(r => r.targetId === userId)
    .sort((a, b) => b.createdAt - a.createdAt);
}
function avgRating(userId) {
  const rows = ratingsFor(userId);
  if (!rows.length) return 0;
  return rows.reduce((s, r) => s + r.stars, 0) / rows.length;
}
function ratingText(userId) {
  return avgRating(userId).toFixed(1);
}
function formatDate(ts) {
  const d = new Date(ts);
  const p = n => String(n).padStart(2, '0');
  return `${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()}`;
}
function unreadNotifications(userId) {
  return S.db.notifications.filter(n => n.userId === userId && !n.read).length;
}

/* Visual de categoría (CategoryComponents.kt) */
const CAT_VISUALS = [
  { re: /plomer|hidr|tuber|gas/i, color: '#0066FF', bg: '#E0E7FF', icon: 'droplet' },
  { re: /electric/i, color: '#CA8A04', bg: '#FEF9C3', icon: 'bolt' },
  { re: /carpinter|madera|mueble/i, color: '#92400E', bg: '#FEF3C7', icon: 'wrench' },
  { re: /pintur/i, color: '#DB2777', bg: '#FCE7F3', icon: 'brush' },
  { re: /albañil|albanil|mampost|construc/i, color: '#B45309', bg: '#FFEDD5', icon: 'home' },
  { re: /jardin/i, color: '#16A34A', bg: '#DCFCE7', icon: 'leaf' },
  { re: /cerraj/i, color: '#475569', bg: '#F1F5F9', icon: 'key' },
  { re: /fumig/i, color: '#7C3AED', bg: '#EDE9FE', icon: 'bug' },
  { re: /limpieza/i, color: '#0D9488', bg: '#CCFBF1', icon: 'sparkle' },
  { re: /soldad/i, color: '#B45309', bg: '#FEF3C7', icon: 'bolt' },
  { re: /aire|a\/?c/i, color: '#0891B2', bg: '#CFFAFE', icon: 'refresh' }
];
function catInfo(category) {
  const c = String(category || '');
  for (const v of CAT_VISUALS) if (v.re.test(c)) return v;
  return { color: '#64748B', bg: '#F1F5F9', icon: 'tag' };
}
function catBadge(category) {
  if (!category) return '';
  const v = catInfo(category);
  return `<span class="cat-badge" style="background:${v.bg};color:${v.color}">${icon(v.icon, 12, 2.2)}${esc(category)}</span>`;
}

function avatarHtml(userOrName, size, cls) {
  const isObj = userOrName && typeof userOrName === 'object';
  const name = isObj ? (userOrName.name || '') : String(userOrName || '');
  const photo = isObj ? userOrName.photo : null;
  const s = size || 44;
  const fs = Math.round(s * 0.36);
  const extra = cls ? ' ' + cls : '';
  if (photo && (photo.startsWith('data:') || photo.startsWith('http') || photo.startsWith('assets/'))) {
    return `<span class="avatar${extra}" style="width:${s}px;height:${s}px"><img src="${esc(photo)}" alt="${esc(name)}"></span>`;
  }
  return `<span class="avatar${extra}" style="width:${s}px;height:${s}px;font-size:${fs}px">${esc(initials(name))}</span>`;
}

function statusTextPro(job) {
  const st = String(job.status || '').toUpperCase();
  const pendingMyRating = ['COMPLETED', 'COMPLETADO', 'PENDING_RATING', 'PENDIENTE_CALIFICACION'].includes(st) && job.proRatingOfClient == null;
  if (pendingMyRating) return { label: 'Por calificar', color: '#D97706' };
  return { label: statusText(st), color: statusColor(st) };
}

/* Router helpers */
function go(route, opts) {
  S.route = route;
  if (opts) Object.assign(S, opts);
  render();
  const b = document.getElementById('screen');
  if (b) b.scrollTop = 0;
}
function openOverlay(ov) { S.overlay = ov; renderOverlay(); }
function closeOverlay() { S.overlay = null; renderOverlay(); }
let _toastTimer = null;
function toast(msg) {
  const el = document.getElementById('toast');
  if (!el) return;
  el.innerHTML = `<div class="toast">${esc(msg)}</div>`;
  clearTimeout(_toastTimer);
  _toastTimer = setTimeout(() => { el.innerHTML = ''; }, 2800);
}

function saveState() {
  try {
    localStorage.setItem('bues_proto_v1', JSON.stringify({
      db: S.db, session: S.session, route: S.route, tab: S.tab
    }));
  } catch (e) { /* almacenamiento no disponible */ }
}

/* Suscripción por usuario. El seed trae `db.subscription` para Andrés; el
 * resto de usuarios (nuevos profesionales o clientes que cambian de modo)
 * reciben su propio plan gratuito de 3 servicios al consultarlo. */
function getSub(userId) {
  if (!userId) return null;
  if (!S.db.subscriptions) S.db.subscriptions = {};
  const map = S.db.subscriptions;
  if (!map[userId]) {
    const seed = S.db.subscription;
    if (seed && seed.userId === userId) {
      map[userId] = seed;
    } else {
      map[userId] = {
        userId: userId, planActive: false, freeUsed: 0, freeTotal: 3,
        monthlyPrice: 29900, yearlyPrice: 299000, renew: true
      };
    }
  }
  return map[userId];
}
