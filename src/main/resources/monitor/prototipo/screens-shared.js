/* ============================================================================
 * Bues App · Prototipo interactivo — Pantallas compartidas
 * Chat, mensajes, historial, notificaciones, soporte y perfil.
 * Textos tomados de ChatAndPaymentsScreen.kt, ProfileOverviewContent.kt,
 * NotificationsAndHistoryScreen.kt y SupportScreen.kt.
 * ========================================================================== */
'use strict';

/* --------------------------------- Utilidades ------------------------------ */
function isDirectMeta(job) {
  return (job.id || '').startsWith('chat_') || (job.source || 'PUBLISH') === 'DIRECTORY';
}
function isDirectDraftId(id) { return typeof id === 'string' && id.startsWith('draft_direct_'); }
function isApplyDraftId(id) { return typeof id === 'string' && id.startsWith('draft_apply_'); }
function directDraftJobId(proId) { return 'draft_direct_' + proId; }
function applyDraftJobId(jobId) { return 'draft_apply_' + jobId; }

/* Regla de negocio (backend JobService + FE): un cliente y un profesional solo
 * pueden tener un servicio ACCEPTED/IN_PROGRESS en la misma categoría a la vez.
 * Otra categoría sí puede convivir en ofertas indirectas; al cerrarse el
 * servicio se libera. Las ofertas/consultas directas se bloquean si ya existe
 * cualquier servicio activo del par, sin importar la categoría (la categoría
 * de la oferta directa la pone la app con la del profesional). */
const PAIR_BLOCKING_STATUSES = ['ACCEPTED', 'ACEPTADO', 'IN_PROGRESS', 'EN_PROGRESO'];
const MSG_CLIENT_ALREADY_HIRED = 'Ya tienes un servicio aceptado o en progreso con este profesional en esta categoría. Debes esperar a que finalice o se cancele para volver a contratarlo.';
const MSG_CLIENT_ALREADY_HIRED_ANY_CATEGORY = 'Ya tienes un servicio aceptado o en progreso con este profesional. Debes esperar a que finalice o se cancele para volver a contratarlo.';
const MSG_PRO_ALREADY_WORKING = 'Ya tienes un servicio aceptado o en progreso con este cliente en esta categoría. Debes esperar a que finalice o se cancele para volver a trabajar con este cliente.';
const MSG_PRO_ALREADY_WORKING_ANY_CATEGORY = 'Ya tienes un servicio aceptado o en progreso con este cliente. Debes esperar a que finalice o se cancele para volver a trabajar con este cliente.';
function normPairCategory(value) { return String(value || '').trim().toLowerCase(); }
function hasActivePairJob(clientId, professionalId, category, excludeJobId) {
  if (!clientId || !professionalId) return false;
  const wanted = normPairCategory(category);
  return (S.db.jobs || []).some(j => {
    if (excludeJobId && j.id === excludeJobId) return false;
    if (j.clientId !== clientId || j.professionalId !== professionalId) return false;
    if (!PAIR_BLOCKING_STATUSES.includes(String(j.status || '').toUpperCase())) return false;
    return normPairCategory(j.category) === wanted;
  });
}
function hasAnyActivePairJob(clientId, professionalId, excludeJobId) {
  if (!clientId || !professionalId) return false;
  return (S.db.jobs || []).some(j => {
    if (excludeJobId && j.id === excludeJobId) return false;
    if (j.clientId !== clientId || j.professionalId !== professionalId) return false;
    return PAIR_BLOCKING_STATUSES.includes(String(j.status || '').toUpperCase());
  });
}

function me() { return S.session ? getUser(S.session.userId) : null; }
function myRole() { return S.session ? S.session.role : 'client'; }

function jobTitle(job) {
  return (job.title && job.title.trim()) || ('Servicio de ' + (job.category || ''));
}
function jobPriceTextUS(job) {
  const amount = (job.budget && job.budget > 0) ? job.budget : null;
  return amount ? '$' + fmtUS(amount) : null;
}
function demoPhotoTile(i, cls) {
  const alt = i % 2 === 0;
  return `<div class="portfolio-item ${alt ? '' : 'alt'}${cls ? ' ' + cls : ''}">${icon(alt ? 'image' : 'wrench', 30)}</div>`;
}
function demoPhotosHtml(photos) {
  return (photos || []).map((p, i) => demoPhotoTile(i)).join('');
}
function peerOf(job) {
  if (myRole() === 'client') {
    return job.professionalId ? getUser(job.professionalId) : null;
  }
  return job.clientId ? getUser(job.clientId) : null;
}
function peerNameOf(job) {
  if (myRole() === 'client') {
    return (job.professionalName || '').trim() || (peerOf(job) && peerOf(job).name) || 'Profesional';
  }
  return (job.clientName || '').trim() || (peerOf(job) && peerOf(job).name) || 'Cliente';
}

/* Borrador de consulta directa (cliente abre chat desde detalle del profesional) */
function buildDirectDraft(proId) {
  const pro = getUser(proId);
  const client = me();
  if (!pro || !client) return null;
  const specialty = (pro.workCategory || '').trim();
  return makeJob({
    id: directDraftJobId(proId),
    parentJobId: null,
    category: specialty,
    title: specialty ? 'Consulta sobre ' + specialty : 'Consulta directa',
    description: 'Chat de consulta directa con el profesional ' + pro.name + '.',
    status: '',
    source: 'PUBLISH',
    clientId: client.id,
    clientName: client.name,
    professionalId: pro.id,
    professionalName: pro.name,
    address: client.address || '',
    department: client.department || '',
    municipality: client.municipality || '',
    createdAt: Date.now()
  });
}
/* Borrador de postulación (profesional escribe al cliente de una solicitud abierta) */
function buildApplyDraft(jobId) {
  const parent = getJob(jobId);
  const pro = me();
  if (!parent || !pro) return null;
  return makeJob(Object.assign({}, parent, {
    id: applyDraftJobId(parent.id),
    parentJobId: parent.id,
    status: 'OPEN',
    source: 'APPLICATION',
    professionalId: pro.id,
    professionalName: pro.name,
    messages: [],
    unreadForClient: 0,
    unreadForPro: 0,
    clientRatingOfPro: null,
    clientReviewOfPro: null,
    proRatingOfClient: null,
    proReviewOfClient: null
  }));
}
function resolveChatJob(jobId) {
  if (!jobId) return null;
  if (isDirectDraftId(jobId)) return buildDirectDraft(jobId.slice('draft_direct_'.length));
  if (isApplyDraftId(jobId)) return buildApplyDraft(jobId.slice('draft_apply_'.length));
  return getJob(jobId);
}

/* ----------------------------- Conversaciones ----------------------------- */
function threadJobs(role) {
  const user = me();
  if (!user) return [];
  const jobs = S.db.jobs.filter(job => {
    const st = String(job.status || '').toUpperCase();
    if (st === 'COMPLETED' || st === 'COMPLETADO' || st === 'CANCELLED' || st === 'CANCELADO' ||
        st === 'CLOSED' || st === 'CERRADO') return false;
    const mine = role === 'client' ? job.clientId === user.id : job.professionalId === user.id;
    if (!mine) return false;
    const hasThread = (job.messages || []).length > 0;
    const assigned = !!job.professionalId && ['ACCEPTED', 'IN_PROGRESS', 'PENDING_RATING'].includes(st);
    return hasThread || assigned;
  });
  const lastAt = j => (j.messages && j.messages.length) ? j.messages[j.messages.length - 1].at : j.createdAt;
  return jobs.sort((a, b) => lastAt(b) - lastAt(a));
}
function unreadMsgCount(role) {
  const uidMe = S.session && S.session.userId;
  return threadJobs(role).reduce((sum, j) =>
    sum + ((role === 'client' ? j.unreadForClient : j.unreadForPro) || 0), 0);
}

/* ------------------------------- Navegación ------------------------------- */
function navItems(role) {
  if (role === 'professional') {
    return [
      { id: 'inicio', label: 'Inicio', icon: 'home' },
      { id: 'miPlan', label: 'Mi Plan', icon: 'star' },
      { id: 'mensajes', label: 'Mensajes', icon: 'chat' },
      { id: 'historial', label: 'Historial', icon: 'history' },
      { id: 'perfil', label: 'Perfil', icon: 'person' }
    ];
  }
  return [
    { id: 'inicio', label: 'Inicio', icon: 'home' },
    { id: 'profesionales', label: 'Profesionales', icon: 'search' },
    { id: 'mensajes', label: 'Mensajes', icon: 'chat' },
    { id: 'historial', label: 'Historial', icon: 'history' },
    { id: 'perfil', label: 'Perfil', icon: 'person' }
  ];
}
function bottomNav(role) {
  const unread = unreadMsgCount(role);
  const items = navItems(role).map(it => {
    let badge = '';
    if (it.id === 'mensajes' && unread > 0) {
      badge = `<span class="nav-badge">${unread > 9 ? '9+' : unread}</span>`;
    }
    return `<button class="nav-item ${S.tab === it.id ? 'active' : ''}" data-action="tab" data-tab="${it.id}">
      ${icon(it.icon, 22, S.tab === it.id ? 2.2 : 1.8)}<span>${it.label}</span>${badge}
    </button>`;
  }).join('');
  return `<nav class="bottom-nav">${items}</nav>`;
}

/* -------------------------- Mensajes (lista de chats) --------------------- */
function renderMensajesTab(role) {
  const jobs = threadJobs(role);
  const count = jobs.length;
  const sub = count === 1 ? '1 conversación activa' : count + ' conversaciones activas';
  let body;
  if (!count) {
    body = `
      <div class="empty-state">
        <div class="empty-icon">${icon('chat', 30)}</div>
        <p class="empty-title">Sin conversaciones activas</p>
        <p class="empty-text">Aquí aparecerán tus chats presenciales con ${role === 'professional' ? 'clientes' : 'profesionales'}.</p>
      </div>`;
  } else {
    body = `<div class="pad-x stack gap-10" style="padding-bottom:16px">` + jobs.map(job => {
      const pName = peerNameOf(job);
      const peer = peerOf(job);
      const last = job.messages && job.messages.length ? job.messages[job.messages.length - 1] : null;
      const unread = (role === 'client' ? job.unreadForClient : job.unreadForPro) || 0;
      const preview = (last && last.text && last.text.trim()) ? last.text : (job.title || job.category || '');
      const direct = isDirectMeta(job);
      return `
        <button class="conv-card" data-action="open-chat" data-job="${esc(job.id)}">
          ${avatarHtml(peer || pName, 50)}
          <span class="grow" style="min-width:0;text-align:left">
            <span class="row-between">
              <span class="conv-name ellipsis">${esc(pName)}</span>
              ${unread > 0
                ? `<span class="conv-unread">${unread > 9 ? '9+' : unread}</span>`
                : `<span style="font-size:11px;font-weight:800;color:var(--green)">Activo</span>`}
            </span>
            <span class="row" style="gap:6px;margin:4px 0 3px">
              ${job.category ? `<span class="tag-soft" style="background:rgba(0,102,255,.1);color:var(--blue);font-size:10px;font-weight:700;padding:2px 7px">${esc(job.category)}</span>` : ''}
              <span class="tag-soft" style="background:${direct ? '#EDE9FE' : '#F1F5F9'};color:${direct ? '#7C3AED' : 'var(--gray)'};font-size:10px;font-weight:700;padding:2px 7px">${direct ? 'Directa' : 'Publicada'}</span>
            </span>
            <span class="conv-last ellipsis" style="display:block;color:${unread > 0 ? 'var(--dark)' : 'var(--gray)'};font-weight:${unread > 0 ? '700' : '400'}">${esc(preview)}</span>
          </span>
        </button>`;
    }).join('') + `</div>`;
  }
  return `
    <div class="view">
      <div class="header">
        <h1>Mensajes</h1>
        <p class="sub">${sub}</p>
      </div>
      <div class="view-body">${body}</div>
      ${bottomNav(role)}
    </div>`;
}

/* ------------------------------- Historial -------------------------------- */
function renderHistorialTab(role) {
  const user = me();
  const ratings = ratingsFor(user.id);
  const total = ratings.length;
  const avg = avgRating(user.id);
  let content;
  if (!total) {
    content = `
      <div class="empty-state" style="padding-top:56px">
        <div class="empty-icon" style="background:var(--amber-tint);color:var(--amber)">${icon('star', 30)}</div>
        <p class="empty-title">Aún no tienes calificaciones</p>
        <p class="empty-text">Tus calificaciones aparecerán aquí.</p>
      </div>`;
  } else {
    const last20 = ratings.slice(0, 20);
    const cards = last20.map(r => `
      <div class="rating-card">
        <div class="rating-head">
          ${avatarHtml(r.authorName, 38)}
          <div class="grow">
            <div style="font-size:13.5px;font-weight:800;color:var(--dark)">${esc(r.authorName)}</div>
            <div style="margin-top:2px">${starsHtml(r.stars, 13)}</div>
          </div>
          <span style="font-size:11px;color:var(--gray)">${formatDate(r.createdAt)}</span>
        </div>
        ${r.review ? `<p class="rating-text">“${esc(r.review)}”</p>` : ''}
        ${r.jobTitle ? `<div class="rating-job">${esc(r.jobTitle)}</div>` : ''}
      </div>`).join('');
    content = `
      <div class="pad-x">
        <div style="font-size:13.5px;color:var(--gray);margin-top:4px">${total} calificaciones recibidas</div>
        <div class="rating-row">
          <div class="rating-stat">
            <div class="rs-num">${avg.toFixed(1)}</div>
            <div class="rs-label">Promedio</div>
            <div style="margin-top:5px">${starsHtml(avg, 12)}</div>
          </div>
          <div class="rating-stat">
            <div class="rs-num">${total}</div>
            <div class="rs-label">Calificaciones</div>
            <div style="font-size:11px;color:var(--gray);margin-top:5px">comentarios</div>
          </div>
        </div>
        <div class="section-label gray" style="margin-top:18px">ÚLTIMAS CALIFICACIONES</div>
        ${cards}
      </div>`;
  }
  return `
    <div class="view">
      <div class="header"><h1>Historial</h1></div>
      <div class="view-body">${content}</div>
      ${bottomNav(role)}
    </div>`;
}

/* ------------------------------ Notificaciones ---------------------------- */
function renderNotificaciones() {
  const user = me();
  const rows = S.db.notifications.filter(n => n.userId === user.id)
    .sort((a, b) => b.createdAt - a.createdAt);
  const list = rows.length
    ? `<div class="pad">` + rows.map(n => `
        <button class="notif-item ${n.read ? '' : 'unread'}" data-action="open-notification" data-id="${esc(n.id)}">
          <span class="icon-circle ${n.read ? 'ic-gray' : 'ic-blue'}">${icon('bell', 18)}</span>
          <span class="grow" style="text-align:left">
            <span class="notif-title" style="display:block">${esc(n.title)}</span>
            <span class="notif-body" style="display:block">${esc(n.body)}</span>
            <span class="notif-time" style="display:block">${formatTimeAgo(n.createdAt)}</span>
          </span>
        </button>`).join('') + `</div>`
    : `<div class="empty-state" style="padding-top:56px">
        <div class="empty-icon">${icon('bell', 28)}</div>
        <p class="empty-title">No hay notificaciones</p>
      </div>`;
  return `
    <div class="view">
      <div class="topbar">
        <button class="btn-icon" data-action="back-home" aria-label="Atrás">${icon('arrowLeft', 22)}</button>
        <h1 class="topbar-title">Notificaciones</h1>
      </div>
      <div class="view-body">${list}</div>
    </div>`;
}

/* ---------------------------------- Perfil -------------------------------- */
function renderPerfilTab(role) {
  const user = me();
  const isPro = role === 'professional';
  const sub = getSub(user.id);
  let chips = '';
  if (isPro) {
    const cat = (user.workCategory || '').trim();
    const planActive = !!(sub && sub.planActive);
    chips = (cat ? `<span class="chip chip-ice">${esc(cat)}</span>` : '') +
      `<span class="chip ${planActive ? 'chip-green' : 'chip-gray'}">${planActive ? 'Bues Pro activo' : 'Plan gratuito · servicios gratis'}</span>`;
  }
  const item = (action, ic, icCls, title, extra) => `
    <button class="menu-item" data-action="${action}" ${extra || ''}>
      <span class="icon-circle ${icCls}">${icon(ic, 19)}</span>
      <span class="grow">${title}</span>
      ${icon('chevronRight', 18)}
    </button>`;
  const switchLabel = isPro ? 'Cambiar a modo cliente' : 'Cambiar a modo profesional';
  return `
    <div class="view">
      <div class="view-body">
        <div class="profile-hero">
          <div style="display:inline-block">${avatarHtml(user, 100, 'avatar-ring')}</div>
          <div class="profile-name">${esc(user.name || 'Usuario')}</div>
          <div class="profile-email">${esc(user.email || '')}</div>
          ${chips ? `<div class="chips">${chips}</div>` : ''}
        </div>
        <div class="pad" style="padding-bottom:24px">
          <div class="section-label">MI PERFIL</div>
          <div class="menu-card">
            ${item('go-edit-profile', 'edit', 'ic-blue', 'Editar perfil')}
            ${item('go-change-password', 'lock', 'ic-blue', 'Cambiar contraseña')}
          </div>

          <div class="section-label">CUENTA</div>
          <div class="menu-card">
            ${item('go-support', 'help', 'ic-blue', 'Ayuda y soporte')}
            ${item('ask-switch-role', 'swap', 'ic-blue', switchLabel)}
          </div>

          <div class="section-label">SESIÓN</div>
          <div class="menu-card">
            ${item('ask-logout', 'logout', 'ic-gray', 'Cerrar sesión')}
            <button class="menu-item danger" data-action="ask-delete-account">
              <span class="icon-circle ic-red">${icon('trash', 19)}</span>
              <span class="grow">Eliminar cuenta</span>
              ${icon('chevronRight', 18)}
            </button>
          </div>

          <div class="center" style="font-size:11.5px;color:#94A3B8;margin-top:20px">Bues App v${APP_VERSION}</div>
        </div>
      </div>
      ${bottomNav(role)}
    </div>`;
}

/* ------------------------------ Editar perfil ----------------------------- */
function renderEditProfile() {
  const E = S.edit;
  const dept = DEPARTMENTS.find(d => d.name === E.department);
  const munis = dept ? dept.municipalities : [];
  const deptOpts = `<option value="">Seleccionar</option>` + DEPARTMENTS.map(d =>
    `<option value="${esc(d.name)}" ${E.department === d.name ? 'selected' : ''}>${esc(d.name)}</option>`).join('');
  const muniOpts = `<option value="">Seleccionar</option>` + munis.map(m =>
    `<option value="${esc(m)}" ${E.municipality === m ? 'selected' : ''}>${esc(m)}</option>`).join('');
  return `
    <div class="view">
      <div class="topbar">
        <button class="btn-icon" data-action="back-profile" aria-label="Retroceder">${icon('arrowLeft', 22)}</button>
        <div class="grow">
          <h1 class="topbar-title">Editar perfil</h1>
        </div>
      </div>
      <div class="view-body pad">
        <p class="small muted" style="margin:0 0 14px">Completa tu perfil para continuar usando la app.</p>
        <div class="center" style="margin-bottom:16px">
          ${avatarHtml(me(), 96, 'avatar-ring')}
        </div>
        <div class="field">
          <label class="field-label" for="edit-name">Nombre completo</label>
          <input id="edit-name" class="input" data-bind="edit.name" value="${esc(E.name)}">
        </div>
        <div class="field">
          <label class="field-label" for="edit-email">Correo electrónico</label>
          <input id="edit-email" class="input" value="${esc(me().email)}" readonly style="background:var(--bg);color:var(--gray)">
        </div>
        <div class="section-label" style="margin-top:6px">Ubicación</div>
        <div class="field">
          <label class="field-label" for="edit-address">Dirección</label>
          <input id="edit-address" class="input" placeholder="Calle 45 # 23-10" data-bind="edit.address" value="${esc(E.address)}">
        </div>
        <div class="field">
          <label class="field-label" for="edit-dept">Departamento</label>
          <select id="edit-dept" class="input" data-bind="edit.department" data-reset-muni="1">${deptOpts}</select>
        </div>
        <div class="field">
          <label class="field-label" for="edit-muni">Municipio</label>
          <select id="edit-muni" class="input" data-bind="edit.municipality" ${dept ? '' : 'disabled'}>${muniOpts}</select>
          ${dept ? '' : '<div class="field-help">Primero selecciona un departamento</div>'}
        </div>
        ${E.error ? `<div class="form-error">${esc(E.error)}</div>` : ''}
        <button class="btn btn-blue" style="margin-top:8px" data-action="edit-save">Guardar cambios</button>
      </div>
    </div>`;
}

/* ---------------------------- Cambiar contraseña -------------------------- */
function renderChangePassword() {
  const P = S.pwd;
  const field = (label, key, placeholder) => `
    <div class="field">
      <label class="field-label" for="pwd-${key}">${label}</label>
      <div class="input-wrap">
        <input id="pwd-${key}" class="input" type="${P.visible ? 'text' : 'password'}" placeholder="${placeholder}"
          data-bind="pwd.${key}" value="${esc(P[key])}">
        <button class="input-eye" type="button" data-action="pwd-toggle" aria-label="Mostrar u ocultar contraseña">${icon(P.visible ? 'eyeOff' : 'eye', 20)}</button>
      </div>
    </div>`;
  return `
    <div class="view">
      <div class="topbar" style="background:#FFFFFF;border-bottom:1px solid #EFF2F5">
        <button class="btn-icon" data-action="back-profile" aria-label="Retroceder">${icon('arrowLeft', 22)}</button>
        <h1 class="topbar-title">Cambiar contraseña</h1>
      </div>
      <div class="view-body" style="background:#FFFFFF;padding:16px 20px 24px">
        ${field('Contraseña actual', 'current', 'Ingresa tu contraseña actual')}
        ${field('Nueva contraseña', 'next', 'Mínimo 8 caracteres')}
        ${field('Confirmar contraseña', 'confirm', 'Repite la nueva contraseña')}
        ${P.error ? `<div class="form-error">${esc(P.error)}</div>` : ''}
        ${P.success ? `<div class="form-success">${esc(P.success)}</div>` : ''}
        <button class="btn btn-blue" style="margin-top:8px" data-action="pwd-save">Cambiar contraseña</button>
      </div>
    </div>`;
}

/* --------------------------------- Soporte -------------------------------- */
const MANUAL_SECTIONS = [
  {
    title: 'Primeros pasos', icon: 'home',
    intro: 'Bues App conecta clientes con profesionales de servicios del hogar y del día a día. Todo se gestiona desde una sola cuenta.',
    bullets: [
      'Regístrate con tu correo o con Google y verifica tu cuenta.',
      'Elige el modo Cliente o Profesional desde el perfil. Si usas ambos, la cuenta queda como BOTH.',
      'Completa tu nombre, teléfono, ubicación y foto para generar confianza.',
      'Activa las notificaciones para enterarte de mensajes, postulaciones y cambios de estado.'
    ]
  },
  {
    title: 'Para clientes', icon: 'person',
    intro: 'Publica lo que necesitas y elige al profesional que mejor se ajuste.',
    bullets: [
      'Crea una solicitud con categoría, descripción, fotos y dirección.',
      'Recibe varias postulaciones y revisa el perfil, las calificaciones y el portafolio de cada profesional.',
      'Usa el chat para acordar el precio y los detalles. Bues App no fija ni cobra el precio del servicio.',
      'Cuando elijas, toca "Contratar profesional". Las demás postulaciones se cierran automáticamente.',
      'El día del servicio comparte el código de 6 dígitos que aparece en el detalle para que el profesional inicie.',
      'Al terminar, califica el servicio para ayudar a otros clientes.'
    ]
  },
  {
    title: 'Para profesionales', icon: 'briefcase',
    intro: 'Muestra tu experiencia, postúlate a solicitudes y gestiona tus servicios.',
    bullets: [
      'Completa categoría, descripción, tarifa y hasta 6 fotos de tu portafolio.',
      'Postúlate a solicitudes abiertas o atiende consultas directas de clientes.',
      'En una consulta directa, "Contactar cliente" abre el chat; la postulación se crea con tu primer mensaje.',
      'Al llegar al servicio, pide el código de 6 dígitos al cliente y escríbelo en "Iniciar servicio".',
      'Finaliza el servicio cuando termines; el cliente podrá calificarte.',
      'Los 3 primeros servicios son gratis. Después necesitas el plan Bues Pro.'
    ]
  },
  {
    title: 'Chat, códigos y notificaciones', icon: 'bell',
    intro: 'Así funcionan la mensajería y la verificación de los servicios.',
    bullets: [
      'Los mensajes sin leer muestran un número en Inicio y en el menú Mensajes.',
      'Dentro del detalle de una solicitud el chat se abre como hoja inferior; desde Mensajes se abre a pantalla completa.',
      'El código de verificación solo lo ve el cliente. El profesional lo solicita al iniciar el servicio.',
      'Si no recibes notificaciones, revisa los permisos de la app en los ajustes del teléfono.',
      'Puedes tocar una notificación para abrir directamente la solicitud relacionada.'
    ]
  },
  {
    title: 'Pagos y suscripción', icon: 'star',
    intro: 'Bues App no interviene en el pago del servicio: el acuerdo es entre cliente y profesional.',
    bullets: [
      'El precio y la forma de pago se acuerdan por el chat.',
      'Bues App no cobra comisión ni retiene el dinero del servicio.',
      'El plan Pro se paga fuera de la app y se activa en tu cuenta.',
      'Puedes consultar el estado de tu plan en Perfil.'
    ]
  },
  {
    title: 'Seguridad y privacidad', icon: 'lock',
    intro: 'Protege tu cuenta y reporta cualquier situación extraña.',
    bullets: [
      'No compartas tu contraseña ni tus códigos de verificación con nadie.',
      'Cambia tu contraseña desde Perfil → Cambiar contraseña.',
      'Para eliminar tu cuenta: Perfil → Eliminar cuenta. La cuenta se desactiva 30 días y puedes reactivarla iniciando sesión; después se eliminan tus datos personales y fotos.',
      'Si alguien incumple las normas, repórtalo por el chat de ayuda.'
    ]
  },
  {
    title: 'Preguntas frecuentes', icon: 'help',
    intro: 'Respuestas rápidas a las dudas más comunes.',
    bullets: [
      '¿Puedo ser cliente y profesional? Sí, con una cuenta BOTH y un perfil completo en cada modo.',
      '¿Bues App cobra comisión? No. El precio se acuerda directamente en el chat.',
      '¿Qué pasa si nadie se postula? Puedes editar la solicitud o publicar una nueva.',
      '¿Qué pasa si el código de verificación falla? Pídele al cliente que revise el código en el detalle; si persiste, escribe a soporte.',
      '¿Cómo sé si un profesional es confiable? Revisa sus calificaciones, portafolio y verificación.'
    ]
  }
];

function supportChatHtml(kind) {
  const isHelp = kind === 1;
  const msgs = isHelp ? S.helpMessages : S.suggestionMessages;
  const emptyTitle = isHelp ? '¿En qué podemos ayudarte?' : 'Cuéntanos tu idea';
  const emptyMessage = isHelp
    ? 'Cuéntanos tu problema y el equipo de Bues App te responderá por aquí. También puedes empezar con un tema:'
    : 'Publica tu sugerencia y el equipo de Bues App te responderá por aquí. También puedes empezar con un tema:';
  const suggestions = isHelp
    ? ['Tengo un problema con un servicio', 'Tengo una duda con mi pago o suscripción', 'No puedo entrar a mi cuenta']
    : ['Me gustaría que la app tuviera…', 'Sería útil poder…', 'Mi idea para mejorar Bues App es…'];
  const note = isHelp
    ? 'Este chat lo atiende el equipo de soporte de Bues App. No compartas contraseñas ni códigos.'
    : 'Este buzón lo atiende el equipo de Bues App. Gracias por ayudar a mejorar la app.';
  const placeholder = isHelp ? 'Escribe tu mensaje…' : 'Escribe tu sugerencia…';
  const chips = suggestions.map(s =>
    `<button class="chip chip-ice chip-filter" data-action="support-quick" data-text="${esc(s)}">${esc(s)}</button>`).join('');
  let content;
  if (!msgs.length) {
    content = `
      <div class="pad-x" style="padding-top:8px">
        <div class="card" style="padding:20px;text-align:center">
          <div class="empty-icon" style="margin:0 auto 10px">${icon(isHelp ? 'help' : 'sparkle', 28)}</div>
          <p class="empty-title" style="margin-bottom:6px">${emptyTitle}</p>
          <p class="empty-text" style="max-width:300px;margin:0 auto">${emptyMessage}</p>
        </div>
        <div class="row" style="flex-wrap:wrap;gap:6px;margin-top:10px">${chips}</div>
      </div>`;
  } else {
    content = `
      <div class="help-chat">
        ${msgs.map(m => `<div class="help-msg ${m.from === 'me' ? 'me' : 'them'}">${esc(m.text)}</div>`).join('')}
      </div>
      <div class="help-suggestions">${chips}</div>`;
  }
  return `
    <div class="grow" style="min-height:0;display:flex;flex-direction:column">
      <div class="pad-x" style="padding-top:2px;padding-bottom:8px">
        <div class="field-help" style="background:var(--blue-tint);border:1px solid #BFDBFE;border-radius:12px;padding:9px 12px;color:#1D4ED8">${note}</div>
      </div>
      <div class="view-body" style="flex:1">${content}</div>
      <div class="chat-inputbar">
        <input placeholder="${placeholder}" data-bind="${isHelp ? 'helpDraft' : 'suggestionDraft'}" value="${esc(isHelp ? S.helpDraft : S.suggestionDraft)}">
        <button class="chat-send" data-action="support-send" data-kind="${kind}" aria-label="Enviar">${icon('send', 19)}</button>
      </div>
    </div>`;
}

function renderSupport() {
  const tab = S.supportTab || 0;
  let content;
  if (tab === 0) {
    const sections = MANUAL_SECTIONS.map((sec, i) => {
      const open = S.manualOpen === i;
      return `
        <div class="manual-section">
          <button class="manual-head" data-action="manual-toggle" data-idx="${i}">
            <span class="icon-circle ic-blue" style="width:34px;height:34px;border-radius:50%">${icon(sec.icon, 17)}</span>
            <span class="grow">${esc(sec.title)}</span>
            <span style="transform:rotate(${open ? '90' : '0'}deg);transition:transform .15s;display:flex">${icon('chevronRight', 18)}</span>
          </button>
          ${open ? `<div class="manual-body"><p style="margin:0">${esc(sec.intro)}</p><ul>${sec.bullets.map(b => `<li>${esc(b)}</li>`).join('')}</ul></div>` : ''}
        </div>`;
    }).join('');
    content = `
      <div class="grow view-body" style="padding:0 16px 24px">
        <div style="background:var(--blue);color:#FFFFFF;border-radius:18px;padding:18px;margin-bottom:10px">
          <div style="font-size:18px;font-weight:800">¿Cómo podemos ayudarte?</div>
          <p style="margin:6px 0 0;font-size:13px;line-height:1.45;opacity:.92">Este manual resume cómo usar Bues App. Si tu duda no está aquí, abre la pestaña "Chat de ayuda" y escríbenos.</p>
        </div>
        ${sections}
      </div>`;
  } else {
    content = supportChatHtml(tab);
  }
  return `
    <div class="view">
      <div class="topbar" style="padding-bottom:4px">
        <button class="btn-icon" data-action="back-home" aria-label="Atrás">${icon('arrowLeft', 22)}</button>
        <div class="grow">
          <h1 class="topbar-title">Ayuda y soporte</h1>
          <p class="topbar-sub">Manual de la app y chat con el equipo de Bues App</p>
        </div>
      </div>
      <div class="support-tabs">
        <button class="support-tab ${tab === 0 ? 'active' : ''}" data-action="support-tab" data-tab="0">Manual</button>
        <button class="support-tab ${tab === 1 ? 'active' : ''}" data-action="support-tab" data-tab="1">Chat de ayuda</button>
        <button class="support-tab ${tab === 2 ? 'active' : ''}" data-action="support-tab" data-tab="2">Sugerencias</button>
      </div>
      ${content}
    </div>`;
}

/* ================================== CHAT ================================== */
function chatStatusInfo(job) {
  if (!job) return { label: '', color: '#64748B' };
  if (isDirectDraftId(job.id) || isApplyDraftId(job.id)) return { label: 'Sin solicitud', color: '#64748B' };
  const st = String(job.status || '').toUpperCase();
  switch (st) {
    case 'ACCEPTED': case 'ACEPTADO': return { label: 'Servicio activo', color: '#16A34A' };
    case 'IN_PROGRESS': case 'EN_PROGRESO': return { label: 'En progreso', color: '#16A34A' };
    case 'PENDING_RATING': case 'PENDIENTE_CALIFICACION': return { label: 'Por calificar', color: '#D97706' };
    case 'COMPLETED': case 'COMPLETADO': return { label: 'Finalizado', color: '#64748B' };
    case 'OPEN': case 'ABIERTA': case 'NEGOTIATING': case 'NEGOCIANDO':
    case 'PENDING': case 'ASSIGNED': return { label: 'En negociación', color: '#3B82F6' };
    case 'CANCELLED': case 'CANCELADO': return { label: 'Cancelado', color: '#DC2626' };
    case 'CLOSED': case 'CERRADO': return { label: 'Cerrado', color: '#64748B' };
    default: return { label: job.status || 'Desconocido', color: '#64748B' };
  }
}

const QUICK_REPLIES = [
  'Estoy en camino 🚗', 'Llego en 10 minutos 🕒', 'Estoy afuera del domicilio 🏠',
  'Trabajo terminado con éxito 🛠️', 'Por favor califícame en la app! ✅'
];

function renderChatScreen() {
  const role = myRole();
  const user = me();
  const jobId = S.params && S.params.jobId;
  const job = resolveChatJob(jobId);
  if (!job) {
    return `<div class="view"><div class="topbar"><button class="btn-icon" data-action="chat-back">${icon('arrowLeft', 22)}</button><h1 class="topbar-title">Chat no disponible</h1></div></div>`;
  }
  const st = String(job.status || '').toUpperCase();
  const isClient = role === 'client';
  const isDirectDraft = isDirectDraftId(job.id);
  const isApplyDraft = isApplyDraftId(job.id);
  const peer = peerOf(job);
  const peerName = peerNameOf(job);
  const peerOnline = !!(peer && peer.isOnline);
  const status = chatStatusInfo(job);
  const isLocked = ['COMPLETED', 'COMPLETADO', 'CANCELLED', 'CANCELADO', 'CLOSED', 'CERRADO'].includes(st);
  const isDirectConsult = !!S.params.directConsult || isDirectDraft || isApplyDraft ||
    (job.id.startsWith('chat_')) || (job.source === 'DIRECTORY' && job.parentJobId == null);
  const showReference = !isDirectConsult && !isDirectDraft && !isApplyDraft && !isLocked && !!job.professionalId &&
    ['OPEN', 'NEGOTIATING', 'ACCEPTED'].includes(st);

  let notices = '';
  if (isApplyDraft) {
    notices += `<div class="row" style="gap:8px;background:var(--blue-tint);padding:9px 16px;font-size:11.5px;color:var(--blue);line-height:1.4">${icon('info', 17)}<span>Tu solicitud se envía al escribir el primer mensaje. Así solo contactas a los clientes que te interesan.</span></div>`;
  }
  if (isDirectDraft) {
    notices += `<div class="row" style="gap:8px;background:var(--blue-tint);padding:9px 16px;font-size:11.5px;color:var(--blue);line-height:1.4">${icon('info', 17)}<span>Tu consulta se envía al escribir el primer mensaje. Aún no se ha creado ninguna solicitud.</span></div>`;
  }
  let banner = '';
  if (showReference) {
    const ref = job.budget && job.budget > 0 ? job.budget : null;
    banner = `<div class="chat-banner">
      <strong>Presupuesto de referencia</strong>
      <span>${ref ? '$' + fmtUS(ref) + ' COP · Es solo una base; acuerden el precio real por el chat.' : 'Precio a convenir · Acuerden el precio y los detalles por el chat.'}</span>
    </div>`;
  }

  const msgs = (job.messages || []).map(m => {
    if (m.from === 'system') {
      return `<div class="msg system">${esc(m.text)}</div>`;
    }
    const mine = (isClient && m.from === 'client') || (!isClient && m.from === 'pro');
    const t = new Date(m.at);
    const hh = String(t.getHours()).padStart(2, '0');
    const mm = String(t.getMinutes()).padStart(2, '0');
    return `<div class="msg ${mine ? 'me' : 'them'}">${esc(m.text)}<span class="msg-time">${hh}:${mm}</span></div>`;
  }).join('');

  /* Acciones según rol y estado */
  let actions = '';
  const isApplication = !!job.parentJobId && !isApplyDraft;
  if (!isLocked) {
    // Cliente: contratar / rechazar postulación
    if (isClient && isApplication && st === 'NEGOTIATING') {
      actions += `
        <button class="btn btn-green" data-action="ask-hire" data-job="${esc(job.id)}">${icon('check', 18)} Contratar profesional</button>
        <button class="btn btn-danger-outline" data-action="ask-reject-pro" data-job="${esc(job.id)}">Rechazar profesional</button>`;
    }
    // Profesional: aceptar / rechazar consulta directa
    if (!isClient && job.professionalId === user.id && job.parentJobId == null && st === 'NEGOTIATING' &&
        (job.id.startsWith('chat_') || job.source === 'DIRECTORY')) {
      actions += `
        <button class="btn btn-green" data-action="ask-accept-consult" data-job="${esc(job.id)}">Aceptar solicitud</button>
        <button class="btn btn-danger-outline" data-action="ask-reject-consult" data-job="${esc(job.id)}">Rechazar solicitud</button>`;
    }
    // Profesional: iniciar servicio
    if (!isClient && job.professionalId === user.id && st === 'ACCEPTED') {
      actions += `<button class="btn btn-green" data-action="ask-start-service" data-job="${esc(job.id)}">Iniciar servicio</button>`;
    }
    // Profesional: finalizar servicio
    if (!isClient && job.professionalId === user.id && st === 'IN_PROGRESS') {
      actions += `<button class="btn btn-red" data-action="ask-finish-pro" data-job="${esc(job.id)}">Finalizar servicio</button>`;
    }
    // Cliente: cancelar solicitud
    const clientCanCancel = isClient && !job.parentJobId && !isDirectDraft &&
      !['COMPLETED', 'COMPLETADO', 'CANCELLED', 'CANCELADO', 'CLOSED', 'CERRADO', 'IN_PROGRESS', 'EN_PROGRESO'].includes(st);
    if (clientCanCancel) {
      actions += `<button class="btn btn-danger-outline" data-action="ask-cancel-job" data-job="${esc(job.id)}">Cancelar solicitud</button>`;
    }
  }
  actions = actions ? `<div class="chat-actions">${actions}</div>` : '';

  const quick = st === 'ACCEPTED' && !isDirectDraft && !isApplyDraft
    ? `<div class="quick-replies">${QUICK_REPLIES.map(q => `<button class="quick-chip" data-action="chat-quick" data-text="${esc(q)}">${esc(q)}</button>`).join('')}</div>`
    : '';

  let bottom;
  if (isLocked) {
    const jobCompleted = ['COMPLETED', 'COMPLETADO'].includes(st);
    let stillRate = false;
    if (jobCompleted) {
      stillRate = isClient ? (job.clientRatingOfPro == null) : (job.proRatingOfClient == null);
    }
    bottom = `<div class="chat-closed-note">
      ${stillRate ? `<button class="btn btn-blue" data-action="open-rating" data-job="${esc(job.id)}">${isClient ? 'Calificar al profesional' : 'Calificar al cliente'}</button>` : ''}
      <p>Chat finalizado. Puedes ver el historial, pero ya no se pueden enviar mensajes.</p>
    </div>`;
  } else {
    bottom = `<div class="chat-inputbar">
      <input id="chat-input" placeholder="Escribe un mensaje..." data-bind="chatDraft" value="${esc(S.chatDraft)}" autocomplete="off">
      <button class="chat-send" data-action="chat-send" data-job="${esc(job.id)}" aria-label="Enviar">${icon('send', 19)}</button>
    </div>`;
  }

  return `
    <div class="view chat-view">
      <div class="chat-header">
        <button class="btn-icon" data-action="chat-back" aria-label="Atrás">${icon('arrowLeft', 22)}</button>
        ${avatarHtml(peer || peerName, 42)}
        <div class="grow" style="min-width:0">
          <div class="chat-peer-name ellipsis">${esc(peerName)}</div>
          <div class="row" style="gap:0">
            <span class="chat-status" style="color:${status.color}">${esc(status.label)}</span>
            <span class="chat-presence"><span class="presence-dot ${peerOnline ? 'on' : ''}"></span>${peerOnline ? 'Conectado' : 'Desconectado'}</span>
          </div>
        </div>
      </div>
      ${notices}
      ${banner}
      <div class="chat-messages" id="chat-messages">${msgs || `<div class="msg system">${isDirectDraft || isApplyDraft ? 'Envía el primer mensaje para iniciar la conversación.' : 'Aún no hay mensajes.'}</div>`}</div>
      ${actions}
      ${quick}
      ${bottom}
    </div>`;
}
