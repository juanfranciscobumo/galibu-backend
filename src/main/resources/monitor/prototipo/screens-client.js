/* ============================================================================
 * Bues App · Prototipo interactivo — Pantallas del cliente
 * Textos y reglas tomados de ClientDashboardScreen.kt y
 * core/ui/components/RequestSummaryCard.kt, PersonSummaryCard.kt.
 * ========================================================================== */
'use strict';

/* --------------------------- Visibilidad en Inicio ------------------------ */
function isVisibleOnClientHome(job) {
  const st = String(job.status || '').toUpperCase();
  if (job.parentJobId) {
    if (['ACCEPTED', 'ACEPTADO', 'IN_PROGRESS', 'EN_PROGRESO', 'PENDING_RATING', 'PENDIENTE_CALIFICACION'].includes(st)) return true;
    if (['COMPLETED', 'COMPLETADO'].includes(st)) return job.clientRatingOfPro == null || job.proRatingOfClient == null;
    return false;
  }
  if (['ASSIGNED', 'CLOSED', 'CANCELLED', 'CANCELADO'].includes(st)) return false;
  if (['COMPLETED', 'COMPLETADO'].includes(st)) return job.clientRatingOfPro == null || job.proRatingOfClient == null;
  return true;
}
function clientApplicationsByParent() {
  const map = {};
  S.db.jobs.forEach(j => {
    if (!j.parentJobId) return;
    if (!map[j.parentJobId]) map[j.parentJobId] = [];
    map[j.parentJobId].push(j);
  });
  return map;
}
function clientHomeJobIds() {
  const user = me();
  const visible = S.db.jobs.filter(j => j.clientId === user.id && isVisibleOnClientHome(j));
  return visible.sort((a, b) => b.createdAt - a.createdAt);
}

function homeCardStatus(job, appsCount) {
  const st = String(job.status || '').toUpperCase();
  if (['ACCEPTED', 'ACEPTADO'].includes(st)) return { label: 'Aceptado', bg: '#EFF6FF', fg: '#2563EB' };
  if (['IN_PROGRESS', 'EN_PROGRESO'].includes(st)) return { label: 'En progreso', bg: '#DCFCE7', fg: '#16A34A' };
  if (['PENDING_RATING', 'PENDIENTE_CALIFICACION', 'COMPLETED', 'COMPLETADO'].includes(st)) {
    return job.clientRatingOfPro == null
      ? { label: 'Por calificar', bg: '#FFFBEB', fg: '#D97706' }
      : { label: 'Esperando cierre', bg: '#EFF6FF', fg: '#2563EB' };
  }
  if (['CANCELLED', 'CANCELADO'].includes(st)) return { label: 'Cancelado', bg: '#F1F5F9', fg: '#64748B' };
  if (['NEGOTIATING', 'NEGOCIANDO'].includes(st)) {
    return { label: (job.professionalName || '').trim() ? 'Profesional interesado' : 'En espera', bg: '#FFFBEB', fg: '#D97706' };
  }
  if (['OPEN', 'ABIERTA'].includes(st)) {
    const label = appsCount > 1 ? appsCount + ' postulaciones' : (appsCount === 1 ? '1 postulación' : 'En espera');
    return { label: label, bg: '#FFFBEB', fg: '#D97706' };
  }
  return { label: 'En espera', bg: '#FFFBEB', fg: '#D97706' };
}

function clientHomeCard(job) {
  const apps = S.db.jobs.filter(j => j.parentJobId === job.id && ['NEGOTIATING', 'NEGOCIANDO'].includes(String(j.status).toUpperCase()));
  const st = homeCardStatus(job, apps.length);
  const cardPrice = (job.suggestedPrice && job.suggestedPrice > 0) ? job.suggestedPrice : (job.budget && job.budget > 0 ? job.budget : null);
  const isDirect = (job.source || 'PUBLISH') === 'DIRECTORY';
  const badgeCategory = (job.category || '').trim() && String(job.title || '').trim().toLowerCase() !== String(job.category || '').trim().toLowerCase();
  const priceText = cardPrice ? 'Presupuesto de referencia: $' + fmtUS(cardPrice) + ' COP' : 'Precio a convenir';
  const address = (job.address || '').trim() || [job.municipality, job.department].filter(Boolean).join(', ');
  const unread = (job.unreadForClient || 0) + apps.reduce((s, a) => s + (a.unreadForClient || 0), 0);
  // En una oferta publicada mostrar al profesional que se postuló (el más
  // reciente si hay varios); sin postulaciones se conserva la foto del cliente.
  const latestApp = apps.slice().sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0))[0] || null;
  const applicant = latestApp && latestApp.professionalId ? getUser(latestApp.professionalId) : null;
  const applicantFallback = latestApp && latestApp.professionalName
    ? { name: latestApp.professionalName, photo: null }
    : null;
  const peer = job.professionalId ? getUser(job.professionalId) : (applicant || applicantFallback);
  return `
    <button class="req-card" data-action="open-job" data-job="${esc(job.id)}">
      <div class="req-top">
        <div class="req-top-left">
          <span class="row" style="gap:4px;font-size:11.5px;color:var(--gray)">${icon('clock', 13)}${formatTimeAgo(job.createdAt)}</span>
          <span class="req-state" style="background:${st.bg};color:${st.fg}">${esc(st.label)}</span>
          ${isDirect ? '<span class="req-direct">Directa</span>' : ''}
          ${badgeCategory ? catBadge(job.category) : ''}
        </div>
        ${avatarHtml(peer || me(), 44, 'avatar-ring')}
        ${unread > 0 ? '' : ''}
      </div>
      <h3 class="req-title">${esc(job.title || job.category)}</h3>
      ${job.description ? `<p class="req-desc clamp-2">${esc(job.description)}</p>` : ''}
      <div class="row-between">
        <span class="req-price ${cardPrice ? '' : 'none'}" style="${cardPrice ? '' : 'font-size:13px;font-weight:700'}">${esc(priceText)}</span>
        ${unread > 0 ? `<span class="conv-unread">${unread > 9 ? '9+' : unread}</span>` : ''}
      </div>
      ${badgeCategory ? '' : ''}
      <div class="req-foot" style="border-top:none;padding-top:2px;margin-top:8px">
        <span class="req-loc">${icon('pin', 14)}<span class="ellipsis">${esc(address)}</span></span>
        <span class="arrow-circle">${icon('arrowRight', 16)}</span>
      </div>
    </button>`;
}

/* ------------------------------- Inicio cliente --------------------------- */
function renderClientInicio() {
  const user = me();
  const firstName = String(user.name || '').split(' ')[0] || 'Cliente';
  const visibleJobs = clientHomeJobIds();
  const hasAnyJobs = S.db.jobs.some(j => j.clientId === user.id);
  const unread = unreadNotifications(user.id);
  let list;
  if (!visibleJobs.length) {
    list = `
      <div class="empty-state" style="padding-top:44px">
        <div class="empty-icon" style="background:var(--muted);color:var(--gray);border-radius:12px">${icon('doc', 28)}</div>
        <p class="empty-title">No tienes solicitudes activas</p>
        <p class="empty-text">Cuando publiques una solicitud verás aquí las postulaciones de los profesionales</p>
        <button class="btn btn-blue" style="width:auto;margin-top:14px" data-action="open-post-job">${icon('plus', 18)} Solicitar servicio</button>
      </div>`;
  } else {
    list = `<div class="pad-x stack gap-12" style="padding-bottom:16px">${visibleJobs.map(clientHomeCard).join('')}</div>`;
  }
  return `
    <div class="view">
      <div class="header" style="padding-top:12px">
        <div class="row-top" style="gap:10px">
          <div class="grow">
            <div class="row" style="gap:8px;flex-wrap:nowrap;min-width:0">
              <span style="font-size:18px;font-weight:700;color:var(--dark);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;min-width:0">¡Hola, ${esc(firstName)}!</span>
              <span class="chip" style="padding:4px 10px;font-size:12.5px;font-weight:600;gap:5px;flex-shrink:0;background:rgba(0,102,255,.10);color:var(--blue)">${icon('person', 14, 2)}Cliente</span>
            </div>
            <h1 style="margin-top:6px;font-size:24px">Solicitudes</h1>
            <p class="sub">Gestiona tus solicitudes</p>
          </div>
          <button class="icon-bell" data-action="open-notifications" aria-label="Notificaciones">
            ${icon('bell', 20)}
            ${unread > 0 ? `<span class="bell-badge">${unread > 9 ? '9+' : unread}</span>` : ''}
          </button>
        </div>
        ${hasAnyJobs ? `<button class="btn btn-blue" style="margin-top:12px" data-action="open-post-job">${icon('plus', 18)} Solicitar servicio</button>` : ''}
      </div>
      <div class="view-body">
        ${visibleJobs.length ? `<div class="pad-x" style="padding-top:6px;padding-bottom:10px"><div style="font-size:18px;font-weight:800;color:var(--dark)">Mis solicitudes</div></div>` : ''}
        ${list}
      </div>
      ${bottomNav('client')}
    </div>`;
}

/* ----------------------------- Profesionales ------------------------------ */
function professionalsList() {
  return S.db.professionalIds.map(id => getUser(id)).filter(Boolean);
}
function renderProfesionalesTab() {
  const all = professionalsList();
  const selected = S.proCategory || null;
  const rows = all.filter(p => {
    if (!selected) return true;
    const cats = String(p.workCategory || '').split(',').map(s => s.trim().toLowerCase());
    return cats.includes(String(selected).toLowerCase());
  });
  const cards = rows.map(p => {
    const cats = String(p.workCategory || '').split(',').map(s => s.trim()).filter(Boolean);
    const count = ratingsFor(p.id).length;
    const avg = avgRating(p.id);
    const loc = [p.municipality, p.department].filter(Boolean).join(', ') || 'Ubicación no disponible';
    return `
      <button class="person-card" data-action="open-pro" data-pro="${esc(p.id)}">
        <div class="person-head">
          ${avatarHtml(p, 60, 'avatar-ring')}
          <div class="grow">
            <div class="person-name ellipsis">${esc(p.name)}</div>
            ${cats.length ? `<div class="row" style="gap:5px;flex-wrap:wrap;margin-top:4px">${cats.map(c => catBadge(c)).join('')}</div>` : ''}
            <div class="person-rating">${starSvg(14, true)}<span>${avg.toFixed(1)}</span>${count > 0 ? `<span class="muted"> (${count === 1 ? '1 reseña' : count + ' reseñas'})</span>` : ''}</div>
            <div class="row" style="gap:4px;margin-top:4px;font-size:12px;color:var(--gray)">${icon('pin', 13)}<span class="ellipsis">${esc(loc)}</span></div>
            <div class="row" style="gap:5px;margin-top:4px;font-size:11.5px;color:${p.isOnline ? 'var(--green)' : 'var(--gray)'};font-weight:600">
              <span class="presence-dot ${p.isOnline ? 'on' : ''}"></span>${p.isOnline ? 'Conectado' : 'Desconectado'}
            </div>
          </div>
          <span class="arrow-circle" style="background:var(--muted);color:var(--gray)">${icon('chevronRight', 16)}</span>
        </div>
      </button>`;
  }).join('');
  return `
    <div class="view">
      <div class="view-body" style="padding:8px 16px 0">
        <h1 style="font-size:24px;font-weight:800;color:var(--dark);margin:0 0 12px">Profesionales</h1>
        <button class="input" style="width:100%;display:flex;align-items:center;gap:8px;text-align:left;cursor:pointer;background:#FFFFFF;color:${selected ? 'var(--dark)' : 'var(--gray)'}" data-action="open-pro-filter">
          ${icon('filter', 18)}<span class="grow ellipsis">${esc(selected || 'Todas las categorías')}</span>${icon('chevronDown', 16)}
        </button>
        <div style="font-size:13px;color:var(--gray);margin:14px 0 8px">${rows.length} profesionales encontrados</div>
        ${rows.length ? `<div class="stack gap-12" style="padding-bottom:20px">${cards}</div>` : `
          <div class="empty-state" style="padding-top:50px">
            <div class="empty-icon" style="background:transparent;color:var(--gray)">${icon('search', 54)}</div>
            <p class="empty-title" style="font-weight:600;color:var(--gray)">No se encontraron profesionales</p>
            <p class="empty-text">Intenta con otra búsqueda o categoría</p>
          </div>`}
      </div>
      ${bottomNav('client')}
    </div>`;
}

/* -------------------------- Detalle del profesional ----------------------- */
function renderProDetail() {
  const proId = S.params && S.params.proId;
  const pro = getUser(proId);
  if (!pro) return renderClientInicio();
  const cats = String(pro.workCategory || '').split(',').map(s => s.trim()).filter(Boolean);
  const rows = ratingsFor(pro.id);
  const avg = avgRating(pro.id);
  const count = rows.length;
  const loc = [pro.municipality, pro.department].filter(Boolean).join(', ');
  const photos = pro.workPhotos || [];
  const latest = rows[0];
  // Desde una solicitud abierta ▸ profesional postulado ya existe el chat de
  // la postulación: no mostrar "Profesional disponible" ni "Contactar profesional".
  const showContact = !(S.params && S.params.fromJobId);
  return `
    <div class="view">
      <div class="topbar">
        <button class="btn-icon" data-action="back-to-pros" aria-label="Atrás">${icon('arrowLeft', 22)}</button>
        <h1 class="topbar-title">Detalle del profesional</h1>
      </div>
      <div class="view-body">
        <div class="pro-detail-hero">
          <div style="display:inline-block">${avatarHtml(pro, 96, 'avatar-ring')}</div>
          <div class="pro-detail-name">${esc(pro.name)}</div>
          <button class="btn-icon" style="height:24px;width:auto;margin:0 auto;color:var(--blue)" data-action="open-pro-ratings" data-pro="${esc(pro.id)}" aria-label="Ver calificaciones">
            <span class="row" style="gap:2px;font-size:12px;font-weight:700">Ver calificaciones ${icon('chevronRight', 15)}</span>
          </button>
          <div class="row" style="justify-content:center;gap:5px;margin-top:4px">
            ${starsHtml(avg, 15)}
            <span style="font-size:13px;font-weight:800;color:var(--dark)">${avg.toFixed(1)}</span>
            <span style="font-size:12px;color:var(--gray)">(${count} reseñas)</span>
          </div>
          ${cats.length ? `<div class="row" style="justify-content:center;gap:6px;flex-wrap:wrap;margin-top:8px">${cats.map(c => catBadge(c)).join('')}</div>` : ''}
          ${loc ? `<div class="row" style="justify-content:center;gap:5px;margin-top:8px;font-size:12.5px;color:var(--gray)">${icon('pin', 14)}${esc(loc)}</div>` : ''}
          <div class="row" style="justify-content:center;gap:5px;margin-top:5px;font-size:11.5px;font-weight:600;color:${pro.isOnline ? 'var(--green)' : 'var(--gray)'}">
            <span class="presence-dot ${pro.isOnline ? 'on' : ''}"></span>${pro.isOnline ? 'Conectado' : 'Desconectado'}
          </div>
        </div>
        <div class="pad">
          ${pro.workDescription ? `<div style="font-size:16px;font-weight:800;color:var(--dark);margin-bottom:6px">Descripción del profesional</div>
            <p style="font-size:13px;color:var(--gray);line-height:1.5;margin:0 0 16px">${esc(pro.workDescription)}</p>` : ''}
          ${photos.length ? `<div style="font-size:16px;font-weight:800;color:var(--dark);margin-bottom:8px">Portafolio de trabajos</div>
            <div class="portfolio-grid" style="margin-bottom:16px">${demoPhotosHtml(photos)}</div>` : ''}
          ${pro.hourlyRate ? `
            <div class="card" style="padding:14px;margin-bottom:12px;text-align:center">
              <span style="font-size:22px;font-weight:800;color:var(--dark)">$${fmtUS(pro.hourlyRate)}</span>
              <span style="font-size:12px;color:var(--gray);font-weight:700;margin-left:5px">COP</span>
              <div style="font-size:12px;color:var(--gray);margin-top:3px">Tarifa de referencia del profesional</div>
            </div>` : ''}
          ${showContact ? `
          <div class="card-tint-green" style="display:flex;gap:10px;margin-bottom:12px">
            <span style="color:var(--green);flex-shrink:0">${icon('check', 20, 2.4)}</span>
            <div>
              <div style="font-size:15px;font-weight:800;color:var(--green)">Profesional disponible</div>
              <div style="font-size:12px;color:var(--gray);line-height:1.4;margin-top:2px">Contacta al profesional para conversar y acordar el precio por el chat.</div>
            </div>
          </div>
          <button class="btn btn-blue" style="min-height:50px" data-action="contact-pro" data-pro="${esc(pro.id)}">${icon('chat', 19)} Contactar profesional</button>` : ''}
          <button class="btn btn-green" style="min-height:46px;margin-top:10px" data-action="open-direct-offer" data-pro="${esc(pro.id)}">${icon('check', 18)} Solicitar servicio</button>
          <button class="card" style="width:100%;margin-top:14px;text-align:left;cursor:pointer;display:flex;align-items:center;gap:10px;padding:14px" data-action="open-pro-ratings" data-pro="${esc(pro.id)}">
            <span class="icon-circle ic-amber">${icon('star', 19)}</span>
            <span class="grow">
              <span style="display:block;font-size:14.5px;font-weight:800;color:var(--dark)">Calificaciones y reseñas</span>
              <span style="display:block;font-size:12px;color:var(--gray);margin-top:2px">${count ? count + (count === 1 ? ' calificación' : ' calificaciones') + ' · ' + avg.toFixed(1) + ' de promedio' : 'Aún no tiene reseñas.'}</span>
            </span>
            ${icon('chevronRight', 18)}
          </button>
          ${latest && latest.review ? `<div class="rating-card" style="margin-top:10px">
            <div class="rating-head">
              ${avatarHtml(latest.authorName, 34)}
              <div class="grow">
                <div style="font-size:13px;font-weight:800;color:var(--dark)">${esc(latest.authorName)}</div>
                <div style="margin-top:2px">${starsHtml(latest.stars, 12)}</div>
              </div>
              <span style="font-size:11px;color:var(--gray)">${formatDate(latest.createdAt)}</span>
            </div>
            <p class="rating-text">"${esc(latest.review)}"</p>
            ${latest.jobTitle ? `<div class="rating-job">${esc(latest.jobTitle)}</div>` : ''}
          </div>` : ''}
          <div style="height:10px"></div>
        </div>
      </div>
    </div>`;
}

/* ----------------------------- Detalle solicitud -------------------------- */
function canChatClientDetail(job) {
  const st = String(job.status || '').toUpperCase();
  return (job.id || '').startsWith('chat_') || !!job.parentJobId || [
    'ACCEPTED', 'ACEPTADO', 'IN_PROGRESS', 'EN_PROGRESO',
    'PENDING_RATING', 'PENDIENTE_CALIFICACION', 'COMPLETED', 'COMPLETADO'
  ].includes(st);
}
function showProfessionalCard(job) {
  const st = String(job.status || '').toUpperCase();
  return (job.id || '').startsWith('chat_') || (!!(job.professionalId || '').trim() && !['OPEN', 'ABIERTA'].includes(st));
}

function renderClientJobDetail() {
  const jobId = S.params && S.params.jobId;
  const job = getJob(jobId);
  if (!job) return renderClientInicio();
  const st = String(job.status || '').toUpperCase();
  const proCard = showProfessionalCard(job);
  const pro = job.professionalId ? getUser(job.professionalId) : null;
  const proName = (job.professionalName || '').trim() || (pro && pro.name) || 'Profesional';
  const proRatings = pro ? ratingsFor(pro.id) : [];
  const proAvg = pro ? avgRating(pro.id) : 0;
  const proLoc = pro ? [pro.municipality, pro.department].filter(Boolean).join(', ') : '';
  const photos = job.photos || [];
  const portfolio = (job.id || '').startsWith('chat_') && pro ? (pro.workPhotos || []) : [];
  const applications = !job.parentJobId
    ? S.db.jobs.filter(j => j.parentJobId === job.id && ['NEGOTIATING', 'NEGOCIANDO'].includes(String(j.status).toUpperCase()))
    : [];
  const showCode = ['ACCEPTED', 'ACEPTADO', 'ASSIGNED'].includes(st) && job.verificationCode;
  const canRate = ['PENDING_RATING', 'PENDIENTE_CALIFICACION', 'COMPLETED', 'COMPLETADO'].includes(st) && job.clientRatingOfPro == null;
  const canCancel = !['COMPLETED', 'COMPLETADO', 'CANCELLED', 'CANCELADO', 'CLOSED', 'CERRADO', 'IN_PROGRESS', 'EN_PROGRESO'].includes(st);
  const canChat = canChatClientDetail(job);
  const sc = statusColor(st);
  const budget = job.budget && job.budget > 0 ? job.budget : null;
  const address = (job.address || '').trim();
  const locText = [address, [job.municipality, job.department].filter(Boolean).join(', ')].filter(Boolean).join(' · ');

  let appsHtml = '';
  // Solo solicitudes publicadas aún sin profesional asignado (Compose:
  // !isDirectChat && parentJobId == null && professionalId.isNullOrBlank()).
  if (!job.parentJobId && !isDirectMeta(job) && !String(job.professionalId || '').trim()) {
    appsHtml = `
      <div style="font-size:16px;font-weight:800;color:var(--dark);margin:16px 0 8px">Profesionales postulados (${applications.length})</div>
      ${applications.length ? applications.map(app => {
        const aPro = getUser(app.professionalId);
        const aName = (app.professionalName || '').trim() || (aPro && aPro.name) || 'Profesional';
        const aRatings = aPro ? ratingsFor(aPro.id) : [];
        const aAvg = aPro ? avgRating(aPro.id) : 0;
        const aLoc = aPro ? [aPro.municipality, aPro.department].filter(Boolean).join(', ') : '';
        const unread = app.unreadForClient || 0;
        const appStatus = String(app.status || '').toUpperCase();
        const canHireReject = appStatus === 'NEGOTIATING' || appStatus === 'NEGOCIANDO';
        const applicantProId = (aPro && aPro.id) || String(app.professionalId || '').trim();
        const openAttr = applicantProId
          ? `data-action="open-pro-from-job" data-pro="${esc(applicantProId)}" data-job="${esc(job.id)}" style="cursor:pointer;margin-bottom:12px" role="button" tabindex="0"`
          : 'style="cursor:default;margin-bottom:12px"';
        return `
          <div class="person-card" ${openAttr}>
            <div style="display:inline-flex;align-items:center;gap:4px;padding:4px 10px;border-radius:10px;background:rgba(22,163,74,.14);color:var(--green);font-size:11px;font-weight:800;margin-bottom:10px">${icon('check', 12, 2.6)} Postulado</div>
            <div class="person-head">
              ${avatarHtml(aPro || aName, 48, 'avatar-ring')}
              <div class="grow">
                <div class="person-name">${esc(aName)}</div>
                <div class="person-rating">${starSvg(13, true)}<span>${aAvg.toFixed(1)}</span><span class="muted"> (${aRatings.length} reseñas)</span></div>
                ${aLoc ? `<div class="row" style="gap:4px;margin-top:4px;font-size:12px;color:var(--gray)">${icon('pin', 13)}${esc(aLoc)}</div>` : ''}
              </div>
            </div>
            <div style="font-size:12px;color:var(--gray);margin-top:8px">${formatApplicationAge(app.createdAt)}</div>
            <div class="divider-line"></div>
            ${canHireReject ? `
            <div style="display:flex; gap:6px; margin-top:8px;">
              <button class="btn btn-blue" style="flex:1;min-width:0;min-height:42px;padding:0 4px;font-size:12px;gap:4px;white-space:nowrap" data-action="open-chat" data-job="${esc(app.id)}">
                ${icon('chat', 15)} Chat
                ${unread > 0 ? `<span class="conv-unread" style="background:var(--red);border:1.5px solid #fff;min-width:16px;height:16px;font-size:8px">${unread > 9 ? '9+' : unread}</span>` : ''}
              </button>
              <button class="btn btn-green" style="flex:1;min-width:0;min-height:42px;padding:0 4px;font-size:12px;gap:4px;white-space:nowrap" data-action="ask-hire" data-job="${esc(app.id)}">${icon('check', 15)} Contratar</button>
              <button class="btn btn-danger-outline" style="flex:1;min-width:0;min-height:42px;padding:0 4px;font-size:12px;gap:4px;white-space:nowrap" data-action="ask-reject-pro" data-job="${esc(app.id)}">${icon('close', 15)} Rechazar</button>
            </div>` : `
            <button class="btn btn-blue" data-action="open-chat" data-job="${esc(app.id)}">
              ${icon('chat', 17)} Chat con el profesional
              ${unread > 0 ? `<span class="conv-unread" style="background:var(--red);border:1.5px solid #fff;min-width:18px;height:18px;font-size:9px">${unread > 9 ? '9+' : unread}</span>` : ''}
            </button>`}
          </div>`;
      }).join('') : `
        <div class="card" style="padding:18px;text-align:center">
          <p style="margin:0 0 4px;font-size:14px;font-weight:800;color:var(--dark)">Aún no hay profesionales postulados</p>
          <p style="margin:0;font-size:12px;color:var(--gray);line-height:1.4">Cuando alguien se postule para este trabajo, verás su información aquí.</p>
        </div>`}`;
  }

  let miniChat = '';
  if (canChat) {
    const msgs = job.messages || [];
    const last = msgs.length ? msgs[msgs.length - 1] : null;
    const unread = job.unreadForClient || 0;
    const preview = last ? last.text : (job.title || '');
    miniChat = `
      <div class="detail-sticky" style="padding:8px 12px 10px;background:transparent">
        <button class="btn btn-blue" style="justify-content:space-between;text-align:left;padding:10px 14px" data-action="open-chat" data-job="${esc(job.id)}">
          <span class="icon-circle" style="width:34px;height:34px;border-radius:50%;background:rgba(255,255,255,.2);color:#fff">${icon('chat', 17)}</span>
          <span class="grow" style="min-width:0">
            <span style="display:block;font-size:13.5px;font-weight:800">Chat con ${esc(proName)}</span>
            <span style="display:block;font-size:11px;font-weight:400;opacity:.9" class="ellipsis">${esc(preview)}</span>
          </span>
          ${unread > 0 ? `<span class="conv-unread" style="background:#fff;color:var(--blue)">${unread > 9 ? '9+' : unread}</span>` : icon('chevronRight', 18)}
        </button>
      </div>`;
  }

  return `
    <div class="view" style="${canChat ? 'padding-bottom:0' : ''}">
      <div class="row" style="gap:6px;padding:14px 16px 12px;flex-shrink:0;background:var(--bg)">
        <button class="btn-icon" data-action="back-to-inicio" aria-label="Volver">${icon('arrowLeft', 22)}</button>
        <h1 style="font-size:20px;font-weight:800;color:var(--dark);margin:0">Detalle de la solicitud</h1>
      </div>
      <div class="view-body" style="padding:0 16px 24px">
        ${proCard && pro ? `
          <button class="person-card" style="width:100%;margin-bottom:12px;text-align:left" data-action="open-pro-ratings" data-pro="${esc(pro.id)}">
            <div class="person-head">
              ${avatarHtml(pro, 50)}
              <div class="grow">
                <div class="person-name">${esc(proName)}</div>
                <div class="person-rating">${starSvg(13, true)}<span>${proAvg.toFixed(1)}</span><span class="muted"> (${proRatings.length} reseñas)</span></div>
                ${proLoc ? `<div class="row" style="gap:4px;margin-top:4px;font-size:12px;color:var(--gray)">${icon('pin', 13)}${esc(proLoc)}</div>` : ''}
              </div>
              ${icon('chevronRight', 18)}
            </div>
          </button>` : ''}
        <div class="card" style="padding:14px;margin-bottom:12px">
          <div style="font-size:18px;font-weight:800;color:var(--dark)">${esc(job.title || job.category)}</div>
          ${job.description ? `<p style="font-size:13.5px;color:var(--gray);line-height:1.5;margin:6px 0 0">${esc(job.description)}</p>` : ''}
          ${budget ? `<div style="font-size:15px;font-weight:800;color:var(--green);margin-top:10px">Presupuesto de referencia: $${fmtUS(budget)}</div>` : `<div style="font-size:13.5px;font-weight:700;color:var(--gray);margin-top:10px">Precio a convenir</div>`}
          ${locText ? `<div class="info-row">${icon('pin', 15)}<span>${esc(locText)}</span></div>` : ''}
          <div class="row" style="gap:8px;flex-wrap:wrap;margin-top:10px">
            ${statePill(statusText(st), sc, true)}
            ${job.category ? catBadge(job.category) : ''}
          </div>
          ${showCode ? `<div class="code-box" style="margin-top:12px">
            <div class="code-label">Código de verificación</div>
            <div class="code-val">${esc(job.verificationCode)}</div>
          </div>` : ''}
        </div>
        ${photos.length ? `<div style="font-size:16px;font-weight:800;color:var(--dark);margin-bottom:8px">Fotos de la solicitud</div>
          <div class="portfolio-grid" style="margin-bottom:12px">${demoPhotosHtml(photos)}</div>` : ''}
        ${portfolio.length ? `<div style="font-size:16px;font-weight:800;color:var(--dark);margin-bottom:8px">Portafolio del profesional</div>
          <div class="portfolio-grid" style="margin-bottom:12px">${demoPhotosHtml(portfolio)}</div>` : ''}
        ${appsHtml}
        ${canRate ? `<button class="btn btn-orange" style="margin-top:16px" data-action="open-rating" data-job="${esc(job.id)}">${icon('star', 18)} Calificar profesional</button>` : ''}
        ${canCancel ? `<button class="btn btn-danger-outline" style="margin-top:${canRate ? '12px' : '16px'}" data-action="ask-cancel-job" data-job="${esc(job.id)}">${icon('close', 18)} Cancelar solicitud</button>` : ''}
      </div>
      ${miniChat}
    </div>`;
}

/* -------------------------- Publicar solicitud ---------------------------- */
function renderPostJob() {
  const P = S.post;
  const dept = DEPARTMENTS.find(d => d.name === P.department);
  const munis = dept ? dept.municipalities : [];
  const deptOpts = `<option value="">Seleccionar</option>` + DEPARTMENTS.map(d =>
    `<option value="${esc(d.name)}" ${P.department === d.name ? 'selected' : ''}>${esc(d.name)}</option>`).join('');
  const muniOpts = `<option value="">Seleccionar</option>` + munis.map(m =>
    `<option value="${esc(m)}" ${P.municipality === m ? 'selected' : ''}>${esc(m)}</option>`).join('');
  const photos = (P.photos || []).map((p, i) => `
    <div class="photo-thumb">${icon('image', 24)}<button class="rm" data-action="post-rm-photo" data-idx="${i}" aria-label="Quitar foto">✕</button></div>`).join('');
  const preview = P.budget !== '' && P.budget != null && Number(P.budget) > 0
    ? '$ ' + fmtCO(P.budget) : '';
  const budgetNum = P.budget !== '' && P.budget != null ? Number(String(P.budget).replace(/\D/g, '')) : 0;
  const budgetError = budgetNum > 0 && budgetNum < MIN_SERVICE_BUDGET;
  return `
    <div class="view">
      <div class="topbar">
        <button class="btn-icon" data-action="back-home" aria-label="Cerrar">${icon('close', 22)}</button>
        <h1 class="topbar-title">Solicitar servicio</h1>
      </div>
      <div class="view-body pad" style="padding-top:6px">
        <div class="field">
          <span class="field-label">Categoría <span class="req">*</span></span>
          <button class="input" style="display:flex;align-items:center;gap:8px;text-align:left;cursor:pointer;background:#FFFFFF;color:${P.category ? 'var(--dark)' : '#94A3B8'}" data-action="open-post-category">
            <span class="grow ellipsis">${esc(P.category || 'Seleccionar categoría')}</span>${icon('chevronDown', 16)}
          </button>
        </div>
        <div class="field">
          <label class="field-label" for="post-desc">Descripción <span class="req">*</span></label>
          <textarea id="post-desc" class="input" placeholder="Describe el problema o servicio que necesitas..." data-bind="post.description">${esc(P.description)}</textarea>
        </div>
        <div class="field">
          <span class="field-label">Fotos (opcional)</span>
          <div style="font-size:12.5px;color:var(--gray);margin:-4px 0 8px">Agrega hasta 6 fotos del problema o del área a intervenir.</div>
          <div class="photo-grid">
            <button class="upload-box" style="width:84px;height:84px;padding:6px" data-action="post-add-photo">${icon('camera', 22)}<span>Agregar</span></button>
            ${photos}
          </div>
        </div>
        <div class="field">
          <label class="field-label" for="post-address">Dirección <span class="req">*</span></label>
          <div class="input-prefix">
            <input id="post-address" placeholder="Calle 45 # 23-10" data-bind="post.address" value="${esc(P.address)}">
            <button class="btn-icon" type="button" style="color:var(--blue);width:34px;height:34px" data-action="post-gps" aria-label="Usar mi ubicación">${icon('gps', 19)}</button>
          </div>
        </div>
        <div class="field">
          <label class="field-label" for="post-dept">Departamento <span class="req">*</span></label>
          <select id="post-dept" class="input" data-bind="post.department" data-reset-muni="1">${deptOpts}</select>
        </div>
        <div class="field">
          <label class="field-label" for="post-muni">Municipio <span class="req">*</span></label>
          <select id="post-muni" class="input" data-bind="post.municipality" ${dept ? '' : 'disabled'}>${muniOpts}</select>
          ${dept ? '' : '<div class="field-help">Primero selecciona un departamento</div>'}
        </div>
        <div class="field" style="margin-top:4px">
          <label class="field-label" for="post-budget">Presupuesto de referencia (opcional)</label>
          <div class="input-prefix">
            <span>$</span>
            <input id="post-budget" inputmode="numeric" placeholder="Ej: 80000" data-bind="post.budget" value="${esc(P.budget)}">
          </div>
          ${budgetError
            ? `<div class="field-error">El presupuesto debe ser de al menos $5.417 COP o déjalo vacío.</div>`
            : `<div class="field-help">Es solo una base; el precio real se acuerda por el chat con el profesional.</div>`}
        </div>
        ${P.error ? `<div class="form-error">${esc(P.error)}</div>` : ''}
      </div>
      <div style="flex-shrink:0;background:#FFFFFF;padding:12px 20px;border-top:1px solid var(--border)">
        <button class="btn btn-blue" data-action="post-submit">Solicitar servicio</button>
      </div>
    </div>`;
}
