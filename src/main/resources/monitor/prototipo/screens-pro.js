/* ============================================================================
 * Bues App · Prototipo interactivo — Pantallas del profesional
 * Textos y reglas tomados de ProfessionalDashboardScreen.kt.
 * ========================================================================== */
'use strict';

/* --------------------------------- Inicio pro ----------------------------- */
function proDirectJobs() {
  const user = me();
  return S.db.jobs.filter(job => {
    const st = String(job.status || '').toUpperCase();
    const active = ['OPEN', 'NEGOTIATING', 'NEGOCIANDO', 'ACCEPTED', 'ACEPTADO',
      'IN_PROGRESS', 'EN_PROGRESO', 'PENDING_RATING', 'PENDIENTE_CALIFICACION'].includes(st);
    const completedPendingMyRating = ['COMPLETED', 'COMPLETADO'].includes(st) && job.proRatingOfClient == null;
    return job.professionalId === user.id && (active || completedPendingMyRating);
  }).sort((a, b) => b.createdAt - a.createdAt);
}
function proPendingRatingBanners() {
  const user = me();
  return S.db.jobs.filter(job =>
    job.professionalId === user.id &&
    ['COMPLETED', 'COMPLETADO'].includes(String(job.status || '').toUpperCase()) &&
    job.proRatingOfClient != null && job.clientRatingOfPro == null);
}
function proAppliedParentIds() {
  const user = me();
  return new Set(S.db.jobs.filter(job =>
    !!job.parentJobId && job.professionalId === user.id &&
    !['CANCELLED', 'CANCELADO'].includes(String(job.status || '').toUpperCase())
  ).map(job => job.parentJobId));
}
function proMarketplaceJobs() {
  const user = me();
  const applied = proAppliedParentIds();
  return S.db.jobs.filter(job => {
    const st = String(job.status || '').toUpperCase();
    if (st !== 'OPEN' && st !== 'ABIERTA') return false;
    if (job.clientId === user.id) return false;
    if ((job.professionalId || '').trim()) return false;
    if (applied.has(job.id)) return false;
    return true;
  }).sort((a, b) => b.createdAt - a.createdAt);
}

function proCardPrice(job, isDirectHire) {
  const suggested = job.suggestedPrice && job.suggestedPrice > 0 ? job.suggestedPrice : null;
  if (suggested) return suggested;
  const isDirect = isDirectHire || (job.source || 'PUBLISH') === 'DIRECTORY';
  if (isDirect && job.budget && job.budget > 0) return job.budget;
  return null;
}

function proJobCard(job, isDirectHire) {
  const info = statusTextPro(job);
  const price = proCardPrice(job, isDirectHire);
  const isDirect = (job.source || 'PUBLISH') === 'DIRECTORY';
  const direct = isDirectHire || isDirect;
  const client = job.clientId ? getUser(job.clientId) : null;
  const clientName = (job.clientName || '').trim() || (client && client.name) || 'Cliente';
  const cAvg = client ? avgRating(client.id) : 0;
  const cCount = client ? ratingsFor(client.id).length : 0;
  const unread = job.unreadForPro || 0;
  const address = (job.address || '').trim() || 'Sin dirección';
  return `
    <button class="pro-job-card" data-action="open-pro-job" data-job="${esc(job.id)}">
      <div class="pro-job-head">
        <span class="job-chip" style="background:${info.color}">${esc(info.label)}</span>
        <span class="row" style="gap:4px;font-size:11px;color:var(--gray)">${icon('clock', 12)}${formatTimeAgo(job.createdAt)}</span>
      </div>
      <h3 class="pro-job-title">${esc(job.title || job.category || 'Solicitud')}</h3>
      ${job.description ? `<p class="pro-job-desc clamp-2">${esc(job.description)}</p>` : ''}
      <div class="pro-job-meta">
        ${job.category ? `<span class="tag-soft" style="background:var(--blue-tint);color:var(--blue)">${esc(job.category)}</span>` : ''}
        ${direct ? '<span class="tag-soft" style="background:#EDE9FE;color:#7C3AED">Directa</span>' : ''}
      </div>
      <div class="pro-client-row">
        ${avatarHtml(client || clientName, 32)}
        <span style="font-size:13px;color:var(--gray);display:inline-flex;align-items:center;gap:4px;min-width:0">
          ${client && cCount > 0 ? `<span style="color:#F59E0B;display:inline-flex">${starSvg(12, true)}</span><b style="color:var(--dark)">${cAvg.toFixed(1)}</b><span>•</span>` : ''}
          <span class="ellipsis">${esc(clientName)}</span>
        </span>
        <span class="grow"></span>
        ${unread > 0 ? `<span class="conv-unread" style="background:var(--red)">${unread > 9 ? '9+' : unread}</span>` : ''}
      </div>
      <div class="pro-price-row">
        <span class="pro-price ${price ? '' : 'none'}">${price ? esc(fmtCOP_CO(price)) : 'Precio a convenir'}</span>
        <span style="display:inline-flex;align-items:center;gap:5px;font-size:12px;color:var(--gray);min-width:0">
          ${icon('pin', 13)}<span class="ellipsis">${esc(address)}</span>
        </span>
      </div>
    </button>`;
}

function proYellowBanner(job) {
  const ref = (job.suggestedPrice && job.suggestedPrice > 0) ? job.suggestedPrice : (job.budget && job.budget > 0 ? job.budget : null);
  return `
    <div class="yellow-banner" style="margin-bottom:12px">
      <span style="flex-shrink:0">${icon('clock', 20)}</span>
      <div class="grow" style="min-width:0">
        <div class="row-between">
          <strong>${esc(job.title || job.category)}</strong>
          <span class="req-state" style="background:#FEF3C7;color:#B45309">Por calificar</span>
        </div>
        <span>${esc(job.category || '')} · ${formatTimeAgo(job.createdAt)}</span>
        ${ref ? `<div style="margin-top:8px;font-size:11.5px;font-weight:700;color:#92400E">Presupuesto de referencia</div>
          <div style="font-size:17px;font-weight:800;color:var(--dark)">$${fmtCO(ref)}</div>` : ''}
        <span style="margin-top:6px">${icon('clock', 14)} Esperando calificación de ${esc(job.clientName || 'el cliente')}</span>
      </div>
    </div>`;
}

function renderProInicio() {
  const user = me();
  const firstName = String(user.name || '').split(' ')[0] || 'Profesional';
  const direct = proDirectJobs();
  const pendingBanners = proPendingRatingBanners();
  const market = proMarketplaceJobs();
  const newCount = market.length;
  const unreadNotif = unreadNotifications(user.id);
  const sub = getSub(user.id);
  const planActive = !!(sub && sub.planActive);
  const remaining = sub ? Math.max(0, (sub.freeTotal || 3) - (sub.freeUsed || 0)) : null;
  const planPill = planActive ? 'Pro' : (remaining != null ? remaining + ' restantes' : 'Plan');
  const notifPill = newCount > 0 ? `${newCount} ${newCount === 1 ? 'nueva' : 'nuevas'}` : '';

  let content = '';
  if (direct.length) {
    content += `<div class="pro-section-title" style="padding:0 16px">MIS TRABAJOS ACTIVOS</div>
      <div class="pad-x stack gap-10">${direct.map(j => proJobCard(j, true)).join('')}</div>`;
  }
  if (pendingBanners.length) {
    content += `<div class="pad-x" style="margin-top:14px">${pendingBanners.map(proYellowBanner).join('')}</div>`;
  }
  if (market.length) {
    content += `
      <div class="pad-x" style="margin-top:14px">
        <div style="font-size:18px;font-weight:800;color:var(--dark)">Clientes que requieren tu servicio</div>
        <div style="font-size:13px;color:var(--gray);margin-top:2px">Nuevas solicitudes</div>
      </div>
      <div class="pad-x stack gap-10" style="margin-top:10px">${market.map(j => proJobCard(j, false)).join('')}</div>`;
  }
  if (!direct.length && !market.length && !pendingBanners.length) {
    const muni = user.municipality || 'Bogotá';
    const dept = user.department || 'Bogotá';
    const locLabel = (muni.toLowerCase() === dept.toLowerCase() || dept.toLowerCase().includes(muni.toLowerCase()))
      ? `Atendiendo ${muni} y alrededores.`
      : `Atendiendo ${muni}, ${dept} y alrededores.`;
    content += `
      <div class="empty-state" style="padding-top:56px">
        <div class="empty-icon" style="background:transparent;color:var(--gray)">${icon('clock', 50)}</div>
        <p class="empty-title" style="font-size:16px">Buscando requerimientos...</p>
        <p class="empty-text">${esc(locLabel)}</p>
      </div>`;
  }

  return `
    <div class="view">
      <div class="pro-hero">
        <div class="pro-greeting-row">
          <div class="grow">
            <div class="row" style="gap:8px;flex-wrap:nowrap;min-width:0">
              <span style="font-size:18px;font-weight:700;color:var(--dark);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;min-width:0">¡Hola, ${esc(firstName)}!</span>
              <span class="chip" style="padding:4px 10px;font-size:12.5px;font-weight:600;gap:5px;flex-shrink:0;background:rgba(22,163,74,.11);color:var(--green)">${icon('briefcase', 14, 2)}Profesional</span>
            </div>
            <h1 class="pro-greeting" style="margin-top:6px">Solicitudes</h1>
            <p class="pro-sub">Gestiona las solicitudes de servicio<br>de tus clientes.</p>
          </div>
          <button class="icon-bell" data-action="open-notifications" aria-label="Notificaciones" style="border-radius:12px;background:var(--muted)">
            ${icon('bell', 22)}
            ${unreadNotif > 0 ? `<span class="bell-badge" style="background:#E53935">${unreadNotif > 9 ? '9+' : unreadNotif}</span>` : ''}
          </button>
        </div>
        <div class="pro-pills">
          ${notifPill ? `<span class="chip chip-green" style="font-size:11.5px">${notifPill}</span>` : ''}
          <button class="chip" style="background:linear-gradient(90deg,#10B981,#059669);color:#fff;border:none;cursor:pointer;font-weight:800;padding:6px 12px" data-action="tab" data-tab="miPlan">
            ${icon('star', 13, 2.2)} ${esc(planPill)}
          </button>
        </div>
      </div>
      <div class="view-body" style="padding-bottom:18px">${content}</div>
      ${bottomNav('professional')}
    </div>`;
}

/* --------------------------------- Mi Plan -------------------------------- */
function renderMiPlan() {
  const user = me();
  const mine = getSub(user.id) || { planActive: false, freeUsed: 0, freeTotal: 3, monthlyPrice: 29900, yearlyPrice: 299000, renew: true };
  const totalFree = mine.freeTotal || 3;
  const usedFree = Math.min(totalFree, mine.freeUsed || 0);
  const remaining = Math.max(0, totalFree - usedFree);
  const planActive = !!mine.planActive;
  const cancelled = planActive && mine.renew === false;

  const myCompleted = S.db.jobs.filter(j => j.professionalId === user.id && String(j.status).toUpperCase() === 'COMPLETED');
  const monthStart = new Date(new Date().getFullYear(), new Date().getMonth(), 1).getTime();
  const amountOf = j => (j.suggestedPrice && j.suggestedPrice > 0) ? j.suggestedPrice : (j.budget || 0);
  const lastActivity = j => (j.messages && j.messages.length) ? j.messages[j.messages.length - 1].at : j.createdAt;
  const monthEarnings = myCompleted.filter(j => lastActivity(j) >= monthStart).reduce((s, j) => s + amountOf(j), 0);
  const totalEarnings = myCompleted.reduce((s, j) => s + amountOf(j), 0);

  const headerSub = planActive ? 'Bues Pro activo'
    : (remaining === 0 ? `Ya usaste tus ${totalFree} servicios gratis` : `${totalFree} servicios gratis, luego Bues Pro`);
  const statusLine = planActive ? 'Bues Pro activo' : (remaining === 0 ? `Ya usaste tus ${totalFree} servicios gratis` : `${usedFree} de ${totalFree} servicios gratis usados`);
  const descLine = planActive
    ? (cancelled ? 'Tu suscripción está activa.' : (mine.renew === false ? 'Tu suscripción está activa.' : 'Tu suscripción está activa.'))
    : (remaining === 0
      ? `Ya usaste tus ${totalFree} servicios gratis. Activa Bues Pro para seguir tomando trabajos.`
      : 'El cliente nunca paga. Tú solo pagas cuando superas los 3 servicios.');

  return `
    <div class="view">
      <div class="view-body pad">
        <h1 style="font-size:24px;font-weight:800;color:var(--dark);margin:0">Mi Plan</h1>
        <p style="font-size:13px;color:var(--gray);margin:3px 0 14px">${esc(headerSub)}</p>

        <div class="plan-card-hero ${planActive ? 'green' : ''}">
          <div class="row-between">
            <span class="chip" style="background:rgba(255,255,255,.22);color:#fff;font-weight:800">${planActive ? 'Bues Pro activo' : 'Plan gratuito'}</span>
            <span style="opacity:.9">${icon(planActive ? 'refresh' : 'star', 20)}</span>
          </div>
          <h2 style="margin-top:12px">${planActive ? 'Acceso ilimitado a trabajos' : esc(statusLine)}</h2>
          <p>${esc(descLine)}</p>
          <div class="stat-grid">
            <div class="stat-box">
              <div class="sv">$${fmtCO(monthEarnings)}</div>
              <div class="sl">Presupuesto del mes</div>
            </div>
            <div class="stat-box">
              <div class="sv">$${fmtCO(totalEarnings)}</div>
              <div class="sl">Presupuesto total</div>
            </div>
            <div class="stat-box">
              <div class="sv">${usedFree}</div>
              <div class="sl">Servicios usados</div>
            </div>
          </div>
          <button class="plan-cta" data-action="open-plan-sheet">${planActive ? 'Renovar o cambiar plan' : 'Activar Bues Pro'}</button>
        </div>

        <div class="section-label" style="margin-top:20px">Detalle del plan</div>
        <div class="card" style="padding:4px 16px">
          <div class="plan-detail-row"><span class="k">Servicios gratis usados</span><span class="v">${usedFree} de ${totalFree}</span></div>
          <div class="plan-detail-row"><span class="k">Servicios gratis restantes</span><span class="v">${remaining} disponibles</span></div>
          <div class="plan-detail-row"><span class="k">Plan mensual</span><span class="v">$${fmtCO(mine.monthlyPrice)} COP</span></div>
          <div class="plan-detail-row"><span class="k">Plan anual</span><span class="v">$${fmtCO(mine.yearlyPrice)} COP</span></div>
          <div class="plan-detail-row"><span class="k">Estado</span><span class="v">${cancelled ? 'Cancelada · acceso hasta el vencimiento' : (planActive ? 'Activa' : 'Gratuito')}</span></div>
        </div>
        ${planActive ? `
          <button class="btn-link" style="display:block;margin:14px auto 4px" data-action="toggle-plan-renew">
            ${cancelled ? 'Reactivar Bues Pro' : 'Cancelar renovación'}
          </button>` : ''}
        <p class="small muted center" style="margin:14px 0 0;line-height:1.45">Los pagos entre cliente y profesional se acuerdan por fuera de la app (efectivo, Nequi o transferencia). Bues App solo cobra la suscripción del profesional.</p>
      </div>
      ${bottomNav('professional')}
    </div>`;
}

/* --------------------------- Detalle solicitud (pro) ---------------------- */
function proDetailStatus(job) {
  const st = String(job.status || '').toUpperCase();
  if (['COMPLETED', 'COMPLETADO'].includes(st)) return 'COMPLETED';
  if (['CANCELLED', 'CANCELADO'].includes(st)) return 'CANCELLED';
  if (st === 'PENDING_RATING' || st === 'PENDIENTE_CALIFICACION') return 'COMPLETED';
  return st;
}

function renderProJobDetail() {
  const user = me();
  const jobId = S.params && S.params.jobId;
  const job = getJob(jobId);
  if (!job) return renderProInicio();
  const st = proDetailStatus(job);
  const assignedToMe = job.professionalId === user.id;
  const isApplication = !!job.parentJobId;
  const client = job.clientId ? getUser(job.clientId) : null;
  const clientName = (job.clientName || '').trim() || (client && client.name) || 'Cliente';
  const clientRatings = client ? ratingsFor(client.id) : [];
  const clientAvg = client ? avgRating(client.id) : 0;
  const clientLoc = client ? [client.municipality, client.department].filter(Boolean).join(', ') : '';
  const clientOnline = !!(client && client.isOnline);
  const photos = job.photos || [];

  const offered = (job.suggestedPrice && job.suggestedPrice > 0) ? job.suggestedPrice : ((job.budget && job.budget > 0) ? job.budget : null);

  /* Caja de estado */
  let box = '';
  if (st === 'NEGOTIATING' && assignedToMe && isApplication) {
    box = `<div class="pro-detail-box amber">
      <div class="db-title" style="color:#92400E">Postulación enviada</div>
      <p class="db-text">Acuerda el precio y los detalles por el chat. El cliente elegirá al profesional y podrás iniciar el servicio cuando te acepte.</p>
    </div>`;
  } else if ((st === 'ACCEPTED' || st === 'NEGOTIATING') && assignedToMe) {
    const title = st === 'NEGOTIATING' ? 'Consulta directa' : 'Servicio aceptado';
    const cls = st === 'NEGOTIATING' ? 'blue' : 'green';
    const tcol = st === 'NEGOTIATING' ? '#1D4ED8' : '#15803D';
    const text = st === 'NEGOTIATING'
      ? 'Acepta la solicitud para poder iniciar el servicio.'
      : (isApplication
        ? 'El cliente aceptó tu postulación. Inicia el servicio cuando llegues.'
        : 'Aceptaste la solicitud. Inicia el servicio cuando llegues.');
    const btn = (st === 'NEGOTIATING' && !isApplication)
      ? `<div style="display:flex; gap:8px; margin-top:12px;">
           <button class="btn btn-green" style="flex:1;min-height:44px;font-size:14px" data-action="ask-accept-consult" data-job="${esc(job.id)}">${icon('check', 17)} Aceptar</button>
           <button class="btn btn-danger-outline" style="flex:1;min-height:44px;font-size:14px" data-action="ask-reject-consult" data-job="${esc(job.id)}">${icon('close', 17)} Rechazar</button>
         </div>`
      : `<button class="btn btn-blue" style="margin-top:12px" data-action="ask-start-service" data-job="${esc(job.id)}">Iniciar servicio</button>`;
    box = `<div class="pro-detail-box ${cls}">
      <div class="db-title" style="color:${tcol}">${title}</div>
      <p class="db-text">${text}</p>
      ${btn}
    </div>`;
  } else if (st === 'IN_PROGRESS' && assignedToMe) {
    box = `<div class="pro-detail-box green">
      <div class="db-title" style="color:#15803D">Servicio en progreso</div>
      <p class="db-text">Finaliza el servicio cuando termines el trabajo.</p>
      <button class="btn btn-red" style="margin-top:12px" data-action="ask-finish-pro" data-job="${esc(job.id)}">Finalizar servicio</button>
    </div>`;
  } else if (st === 'COMPLETED' || st === 'CANCELLED') {
    const isComp = st === 'COMPLETED';
    box = `<div class="pro-detail-box ${isComp ? 'green' : 'red'}">
      <div class="db-title" style="color:${isComp ? '#15803D' : '#B91C1C'}">${isComp ? 'Servicio finalizado' : 'Servicio cancelado'}</div>
      <p class="db-text">Gracias por usar Bues App.</p>
      ${isComp && job.proRatingOfClient == null
        ? `<button class="btn btn-blue" style="margin-top:12px" data-action="open-rating" data-job="${esc(job.id)}">Calificar al cliente</button>` : ''}
    </div>`;
  } else if (!assignedToMe) {
    box = `<div class="pro-detail-box green">
      <div class="row" style="gap:10px;align-items:flex-start">
        <span class="icon-circle" style="background:#D9F0DF;color:#15803D">${icon('chat', 18)}</span>
        <div>
          <div class="db-title" style="color:#15803D">Solicitud disponible</div>
          <p class="db-text">Conversa con el cliente y acuerda el precio por el chat. Tu solicitud se envía al escribir el primer mensaje.</p>
        </div>
      </div>
    </div>`;
  }

  const showPendingYellow = st === 'COMPLETED' && job.proRatingOfClient != null && job.clientRatingOfPro == null;
  const yellow = showPendingYellow ? `
    <div class="yellow-banner" style="margin-bottom:12px">
      <span style="flex-shrink:0">${icon('clock', 20)}</span>
      <div class="grow">
        <strong>Por calificar</strong>
        <span>${icon('clock', 14)} Esperando calificación de ${esc(clientName)}</span>
      </div>
    </div>` : '';

  /* Barra de chat: si ya tengo una postulación activa para esta solicitud, abro ese hilo. */
  const myExistingApp = (st === 'OPEN' && !assignedToMe)
    ? S.db.jobs.find(x => x.parentJobId === job.id && x.professionalId === user.id &&
        !['CANCELLED', 'CANCELADO'].includes(String(x.status || '').toUpperCase()))
    : null;
  const chatTarget = myExistingApp ? myExistingApp.id : ((st === 'OPEN' && !assignedToMe) ? applyDraftJobId(job.id) : job.id);
  const msgs = job.messages || [];
  const last = msgs.length ? msgs[msgs.length - 1] : null;
  const preview = last ? last.text : 'Toca para abrir la conversación';
  const unread = (st === 'OPEN' && !assignedToMe) ? 0 : (job.unreadForPro || 0);

  return `
    <div class="view">
      <div class="topbar" style="padding-bottom:6px">
        <button class="btn-icon bg-white" data-action="back-pro-home" aria-label="Volver" style="border:1px solid var(--border)">${icon('arrowLeft', 22)}</button>
        <div class="grow" style="min-width:0">
          <h1 class="topbar-title">Solicitud de servicio</h1>
          <div class="topbar-sub">${esc(job.category || '')}</div>
          <div class="row" style="gap:5px;margin-top:2px;font-size:11px;font-weight:600;color:${clientOnline ? 'var(--green)' : 'var(--gray)'}">
            <span class="presence-dot ${clientOnline ? 'on' : ''}"></span>${clientOnline ? 'Conectado' : 'Desconectado'}
          </div>
        </div>
      </div>
      <div class="view-body" style="padding:4px 16px 120px">
        <button class="person-card" style="width:100%;text-align:left;margin-bottom:12px" data-action="open-client-ratings" data-job="${esc(job.id)}">
          <div class="person-head">
            ${avatarHtml(client || clientName, 52)}
            <div class="grow">
              <div class="person-name">${esc(clientName)}</div>
              <div class="person-rating">${starSvg(13, true)}<span>${clientAvg.toFixed(1)}</span><span class="muted"> (${clientRatings.length} reseñas)</span></div>
              ${clientLoc ? `<div class="row" style="gap:4px;margin-top:4px;font-size:12px;color:var(--gray)">${icon('pin', 13)}${esc(clientLoc)}</div>` : ''}
            </div>
            ${icon('chevronRight', 18)}
          </div>
        </button>

        <div style="background:#F0F7FF;border:1px solid #DBEAFE;border-radius:16px;padding:16px;margin-bottom:12px">
          <div style="font-size:18px;font-weight:800;color:var(--dark)">${esc(job.category || 'Servicio')}</div>
          <div style="font-size:13.5px;color:var(--gray);line-height:1.45;margin-top:2px">${esc(job.description || job.title || job.category || '')}</div>
          <div class="info-row" style="margin-top:10px">${icon('calendar', 15)}<span>${formatTimeAgo(job.createdAt)}</span></div>
          <div class="info-row" style="margin-top:6px">${icon('pin', 15)}<span>${esc((job.address || '').trim() || 'Sin dirección')}</span></div>
          <div style="margin-top:12px;padding-top:12px;border-top:1px dashed #BFDBFE">
            ${offered
              ? `<div style="font-size:20px;font-weight:800;color:var(--dark)">$ ${fmtCO(offered)} COP</div>
                 <div style="font-size:11.5px;color:var(--gray);margin-top:2px">Presupuesto de referencia</div>`
              : `<div style="font-size:15px;font-weight:700;color:var(--gray)">Precio a convenir</div>`}
          </div>
        </div>

        ${photos.length ? `<div style="font-size:16px;font-weight:800;color:var(--dark);margin:4px 0 8px">Fotos de la solicitud</div>
          <div class="portfolio-grid" style="margin-bottom:12px">${demoPhotosHtml(photos)}</div>` : ''}

        ${yellow}
        ${box}
      </div>
      <div class="detail-sticky" style="padding:8px 12px 10px;background:transparent">
        <button class="btn btn-blue" style="justify-content:space-between;text-align:left;padding:10px 14px;background:var(--blue)" data-action="open-pro-chat" data-job="${esc(job.id)}" data-target="${esc(chatTarget)}">
          <span class="icon-circle" style="width:40px;height:40px;border-radius:50%;background:rgba(255,255,255,.2);color:#fff">${esc(initials(clientName))}</span>
          <span class="grow" style="min-width:0">
            <span style="display:flex;align-items:center;gap:5px;font-size:14px;font-weight:800">${icon('chat', 15)} Chat con ${esc(clientName)}</span>
            <span style="display:block;font-size:12px;font-weight:400;opacity:.88" class="ellipsis">${esc(preview)}</span>
          </span>
          ${unread > 0 ? `<span class="conv-unread" style="background:#fff;color:var(--blue)">${unread > 9 ? '9+' : unread}</span>` : ''}
        </button>
      </div>
    </div>`;
}
