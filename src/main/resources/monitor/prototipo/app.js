/* ============================================================================
 * Bues App · Prototipo interactivo — Estado, router y lógica de negocio
 * Réplica local del comportamiento del frontend Compose + backend Spring Boot.
 * Sin dependencias externas ni conexión real: todo vive en memoria y localStorage.
 * ========================================================================== */
'use strict';

/* ------------------------------ Estado inicial ---------------------------- */
function defaultLogin() {
  return { email: '', password: '', error: '', visible: false, loading: false };
}
function defaultReg() {
  return {
    step: 1, name: '', email: '', photo: null, role: '', specialties: [], customSpecs: [],
    customSpecDraft: '', customSpecError: '', hourlyRate: '', workPhotos: [],
    address: '', dept: '', muni: '', password: '', confirm: '', showPass: false,
    terms: false, error: '', google: false
  };
}
function defaultRec() {
  return {
    step: 1, email: '', code: '', newPass: '', confirm: '', showPass: false,
    error: '', sentCode: '', expectedCode: ''
  };
}
function defaultPost() {
  return {
    category: '', description: '', photos: [], address: '', department: '',
    municipality: '', budget: '', error: '', customCats: [], customCat: '', customCatError: ''
  };
}
function defaultEdit(user) {
  return {
    name: (user && user.name) || '', address: (user && user.address) || '',
    department: (user && user.department) || '', municipality: (user && user.municipality) || '',
    error: ''
  };
}
function defaultPwd() {
  return { current: '', next: '', confirm: '', visible: false, error: '', success: '' };
}

function loadSavedProto() {
  try {
    const raw = localStorage.getItem('bues_proto_v1');
    if (!raw) return null;
    const data = JSON.parse(raw);
    if (!data || !data.db || !data.db.users || !Array.isArray(data.db.jobs)) return null;
    return data;
  } catch (e) { return null; }
}

const SAVED = loadSavedProto();
const S = {
  db: (SAVED && SAVED.db) || seedDB(),
  session: (SAVED && SAVED.session) || null,
  route: 'splash',
  params: {},
  tab: (SAVED && SAVED.tab) || 'inicio',
  overlay: null,
  login: defaultLogin(),
  reg: defaultReg(),
  rec: defaultRec(),
  edit: defaultEdit(null),
  pwd: defaultPwd(),
  post: defaultPost(),
  offer: { proId: '', budget: '', error: '' },
  chatDraft: '',
  startCode: '',
  proCategory: '',
  supportTab: 0,
  manualOpen: -1,
  helpMessages: [],
  suggestionMessages: [],
  helpDraft: '',
  suggestionDraft: '',
  chatBack: null,
  backTab: 'inicio'
};
if (S.session && !S.db.users[S.session.userId]) S.session = null;

let _splashTimer = null;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const TERMINAL_STATUSES = ['COMPLETED', 'COMPLETADO', 'CANCELLED', 'CANCELADO', 'CLOSED', 'CERRADO'];

/* ------------------------------- Utilidades ------------------------------- */
function findUserByEmail(email) {
  const target = String(email || '').trim().toLowerCase();
  return Object.values(S.db.users).find(u => String(u.email || '').trim().toLowerCase() === target) || null;
}
function notify(userId, title, body, jobId) {
  if (!userId) return;
  S.db.notifications.push({
    id: uid('ntf'), userId: userId, title: title, body: body,
    jobId: jobId || null, read: false, createdAt: Date.now()
  });
}
function sysMsg(job, text) {
  job.messages.push(makeMessage('system', text));
}
function markReadForMe(job) {
  if (!job || !S.session) return;
  if (myRole() === 'client' && job.clientId === S.session.userId) job.unreadForClient = 0;
  if (myRole() === 'professional' && job.professionalId === S.session.userId) job.unreadForPro = 0;
}
function refresh() {
  saveState();
  render();
  renderOverlay();
}
function refreshOverlay() {
  saveState();
  renderOverlay();
}
function navigate(route, opts) {
  S.overlay = null;
  S.params = (opts && opts.params) || {};
  if (opts && opts.tab) S.tab = opts.tab;
  saveState();
  go(route);
  renderOverlay();
}
function setSessionFor(user) {
  S.session = {
    userId: user.id,
    role: user.role === 'PROFESSIONAL' ? 'professional' : 'client'
  };
  S.tab = 'inicio';
  S.route = 'main';
  S.params = {};
  S.overlay = null;
  S.backTab = 'inicio';
  S.chatDraft = '';
  S.post = defaultPost();
  S.edit = defaultEdit(null);
  S.pwd = defaultPwd();
}
function initPost() {
  const user = me();
  S.post = Object.assign(defaultPost(), {
    address: (user && user.address) || '',
    department: (user && user.department) || '',
    municipality: (user && user.municipality) || ''
  });
}

/* ---------------------------- Render raíz / router ------------------------ */
function render() {
  const box = document.getElementById('screen');
  if (!box) return;
  let html = '';
  if (S.route === 'splash') {
    html = renderSplash();
  } else if (S.route === 'login') {
    html = renderLogin();
  } else if (S.route === 'register') {
    html = renderRegister();
  } else if (S.route === 'recovery') {
    html = renderRecovery();
  } else if (!S.session) {
    html = renderLogin();
  } else {
    const role = myRole();
    switch (S.route) {
      case 'main': {
        if (role === 'professional') {
          if (S.tab === 'miPlan') html = renderMiPlan();
          else if (S.tab === 'mensajes') html = renderMensajesTab('professional');
          else if (S.tab === 'historial') html = renderHistorialTab('professional');
          else if (S.tab === 'perfil') html = renderPerfilTab('professional');
          else { S.tab = 'inicio'; html = renderProInicio(); }
        } else {
          if (S.tab === 'profesionales') html = renderProfesionalesTab();
          else if (S.tab === 'mensajes') html = renderMensajesTab('client');
          else if (S.tab === 'historial') html = renderHistorialTab('client');
          else if (S.tab === 'perfil') html = renderPerfilTab('client');
          else { S.tab = 'inicio'; html = renderClientInicio(); }
        }
        break;
      }
      case 'jobDetail': html = renderClientJobDetail(); break;
      case 'proDetail': html = renderProDetail(); break;
      case 'postJob': html = renderPostJob(); break;
      case 'notifications': html = renderNotificaciones(); break;
      case 'support': html = renderSupport(); break;
      case 'editProfile': html = renderEditProfile(); break;
      case 'changePassword': html = renderChangePassword(); break;
      case 'proJobDetail': html = renderProJobDetail(); break;
      case 'chat': html = renderChatScreen(); break;
      default: S.route = 'main'; html = role === 'professional' ? renderProInicio() : renderClientInicio();
    }
  }
  box.innerHTML = html;
  box.scrollTop = 0;
  if (S.route === 'chat') {
    const msgs = document.getElementById('chat-messages');
    if (msgs) msgs.scrollTop = msgs.scrollHeight;
  }
}
function renderOverlay() {
  const layer = document.getElementById('overlay');
  if (!layer) return;
  layer.innerHTML = renderOverlayHtml();
}

/* --------------------------------- Overlay -------------------------------- */
function overlayActionDone() {
  const layer = document.getElementById('overlay');
  if (layer) layer.innerHTML = renderOverlayHtml();
}

/* ---------------------------------- Login --------------------------------- */
function loginAsUser(user) {
  if (!user) return;
  if (user.active === false) user.active = true;
  setSessionFor(user);
  S.login = defaultLogin();
  saveState();
  go('main');
  renderOverlay();
}

/**
 * El backend incrementa tokenVersion en cada inicio de sesión: la sesión
 * anterior deja de ser válida y su app vuelve al login con este aviso
 * (SESSION_REPLACED). No equivale a un logout: no revoca la sesión nueva.
 */
function expireSessionLocally() {
  S.session = null;
  S.route = 'login';
  S.params = {};
  S.tab = 'inicio';
  S.login = defaultLogin();
  S.backTab = 'inicio';
  S.chatBack = null;
  S.overlay = {
    type: 'alert',
    kind: 'warning',
    title: 'Sesión cerrada',
    message: 'Tu sesión se cerró porque alguien inició sesión con tu cuenta en otro dispositivo o cambió el acceso a tu cuenta. Vuelve a iniciar sesión.',
    confirmText: 'Entendido'
  };
  saveState();
  render();
  renderOverlay();
}

/* ----------------------------- Chat helpers ------------------------------- */
function openChat(jobId, opts) {
  opts = opts || {};
  const back = opts.back || { route: S.route, tab: S.tab, params: Object.assign({}, S.params) };
  S.chatBack = back;
  S.params = { jobId: jobId };
  const real = getJob(jobId);
  if (real) markReadForMe(real);
  S.chatDraft = '';
  S.overlay = null;
  saveState();
  go('chat');
  renderOverlay();
}
function firstMessageDirect(draft, text) {
  const user = me();
  // Backend create(): bloquea una nueva consulta/contratación directa del
  // mismo par cliente-profesional si ya hay cualquier servicio activo,
  // sin importar la categoría.
  if (hasAnyActivePairJob(user.id, draft.professionalId, null)) {
    S.overlay = { type: 'alert', kind: 'warning', title: 'Aviso', message: MSG_CLIENT_ALREADY_HIRED_ANY_CATEGORY };
    renderOverlay();
    return;
  }
  const job = makeJob({
    id: 'chat_' + draft.professionalId + '_' + Date.now(),
    parentJobId: null,
    title: draft.title, category: draft.category, description: draft.description,
    address: draft.address, department: draft.department, municipality: draft.municipality,
    budget: draft.budget, suggestedPrice: draft.suggestedPrice,
    status: 'NEGOTIATING', source: 'PUBLISH',
    clientId: user.id, clientName: user.name,
    professionalId: draft.professionalId, professionalName: draft.professionalName,
    verificationCode: randomCode(), createdAt: Date.now(), photos: (draft.photos || []).slice(),
    messages: []
  });
  sysMsg(job, "🤝 " + user.name + " te ha contratado directamente para '" + job.title + "'. Pueden acordar el precio y los detalles por el chat.");
  job.messages.push(makeMessage('client', text));
  job.unreadForPro = (job.unreadForPro || 0) + 1;
  S.db.jobs.push(job);
  S.params.jobId = job.id;
  S.chatDraft = '';
  saveState();
  render();
}
function firstMessageApply(draft, text) {
  const user = me();
  const parent = getJob(draft.parentJobId);
  if (!parent || String(parent.status || '').toUpperCase() !== 'OPEN') {
    toast('La solicitud ya no está disponible');
    S.chatDraft = '';
    render();
    return;
  }
  // Backend apply(): el profesional no puede postularse a otra solicitud del
  // mismo cliente y categoría si ya tiene un servicio aceptado o en progreso.
  if (hasActivePairJob(parent.clientId, user.id, parent.category, null)) {
    S.overlay = { type: 'alert', kind: 'warning', title: 'Aviso', message: MSG_PRO_ALREADY_WORKING };
    renderOverlay();
    return;
  }
  const child = makeJob({
    id: 'app_' + Math.random().toString(36).slice(2, 10) + Date.now().toString(36),
    parentJobId: parent.id,
    title: parent.title, category: parent.category, description: parent.description,
    address: parent.address, department: parent.department, municipality: parent.municipality,
    budget: parent.budget, suggestedPrice: parent.suggestedPrice,
    status: 'NEGOTIATING', source: 'APPLICATION',
    clientId: parent.clientId, clientName: parent.clientName,
    professionalId: user.id, professionalName: user.name,
    verificationCode: parent.verificationCode || randomCode(), createdAt: Date.now(),
    photos: (parent.photos || []).slice(), messages: []
  });
  sysMsg(child, '📩 ' + user.name + ' envió su postulación. Pueden acordar el precio y los detalles por el chat.');
  child.messages.push(makeMessage('pro', text));
  child.unreadForClient = 1;
  S.db.jobs.push(child);
  notify(parent.clientId, 'Nuevo profesional postulado',
    user.name + " se postuló para '" + parent.title + "'. Revisa su mensaje en el chat.", child.id);
  S.params.jobId = child.id;
  if (S.chatBack && S.chatBack.route === 'proJobDetail') {
    S.chatBack.params = { jobId: child.id };
  }
  S.chatDraft = '';
  saveState();
  render();
}
function sendChatText(text) {
  const clean = String(text || '').trim();
  if (!clean) return;
  const job = resolveChatJob(S.params && S.params.jobId);
  if (!job) return;
  if (isDirectDraftId(job.id)) { firstMessageDirect(job, clean); return; }
  if (isApplyDraftId(job.id)) { firstMessageApply(job, clean); return; }
  const st = String(job.status || '').toUpperCase();
  if (TERMINAL_STATUSES.includes(st)) return;
  const from = myRole() === 'client' ? 'client' : 'pro';
  job.messages.push(makeMessage(from, clean));
  if (from === 'client') job.unreadForPro = (job.unreadForPro || 0) + 1;
  else job.unreadForClient = (job.unreadForClient || 0) + 1;
  S.chatDraft = '';
  saveState();
  render();
}

/* -------------------------- Cupo / plan profesional ----------------------- */
function consumeProQuota(proId) {
  if (!proId) return true;
  const sub = getSub(proId);
  if (!sub) return true;
  if (sub.planActive) return true;
  if ((sub.freeUsed || 0) >= (sub.freeTotal || 3)) return false;
  sub.freeUsed = (sub.freeUsed || 0) + 1;
  return true;
}

/* -------------------------- Acciones de negocio --------------------------- */
function acceptConsult(job) {
  const user = me();
  if (!job || job.professionalId !== user.id) return;
  if (String(job.status || '').toUpperCase() !== 'NEGOTIATING') return;
  // Consulta/contratación directa: se bloquea si ya hay cualquier servicio
  // activo con el cliente, sin importar la categoría.
  if (hasAnyActivePairJob(job.clientId, user.id, job.id)) {
    S.overlay = { type: 'alert', kind: 'error', title: 'Aviso', message: MSG_PRO_ALREADY_WORKING_ANY_CATEGORY };
    renderOverlay();
    return;
  }
  if (!consumeProQuota(user.id)) {
    S.overlay = { type: 'plan-sheet', selectedPlan: 'MONTHLY' };
    S.tab = 'miPlan';
    S.route = 'main';
    S.params = {};
    saveState(); render(); renderOverlay();
    toast('Ya usaste tus 3 servicios gratis. Activa Bues Pro para seguir tomando trabajos.');
    return;
  }
  job.status = 'ACCEPTED';
  sysMsg(job, 'El profesional aceptó la solicitud. Pueden iniciar el servicio cuando llegue.');
  notify(job.clientId, 'Solicitud aceptada',
    "El profesional aceptó tu solicitud para '" + job.title + "'.", job.id);
  refresh();
}
function rejectConsult(job) {
  const ok = cancelJob(job.id, 'El profesional rechazó la consulta');
  if (ok) toast('Trabajo cancelado');
}
function hireApplication(job) {
  if (!job || String(job.status || '').toUpperCase() !== 'NEGOTIATING') return;
  const proId = job.professionalId;
  if (hasActivePairJob(job.clientId, proId, job.category, job.id)) {
    closeOverlay();
    S.overlay = { type: 'alert', kind: 'error', title: 'Aviso', message: MSG_CLIENT_ALREADY_HIRED };
    renderOverlay();
    return;
  }
  if (!consumeProQuota(proId)) {
    closeOverlay();
    toast('El profesional no tiene cupo disponible en este momento.');
    return;
  }
  job.status = 'ACCEPTED';
  sysMsg(job, '✅ ' + job.clientName + ' aceptó la propuesta. El profesional puede iniciar el servicio.');
  notify(proId, 'Propuesta aceptada',
    "El cliente aceptó tu propuesta para '" + job.title + "'. Puedes iniciar el servicio.", job.id);
  const parent = job.parentJobId ? getJob(job.parentJobId) : null;
  if (parent) {
    parent.status = 'ASSIGNED';
    parent.professionalId = job.professionalId;
    parent.professionalName = job.professionalName;
    if (!parent.verificationCode) parent.verificationCode = job.verificationCode;
    S.db.jobs.filter(j => j.parentJobId === parent.id && j.id !== job.id).forEach(sib => {
      const sst = String(sib.status || '').toUpperCase();
      if (sst !== 'NEGOTIATING' && sst !== 'ACCEPTED') return;
      sib.status = 'CANCELLED';
      sib.completionReview = 'El cliente eligió a otro profesional';
      sysMsg(sib, 'El cliente eligió a otro profesional para esta solicitud. La postulación quedó cerrada.');
      if (sib.professionalId) {
        notify(sib.professionalId, 'Postulación no seleccionada',
          "El cliente eligió a otro profesional para '" + sib.title + "'.", sib.id);
      }
    });
    // Igual que la app: al contratar desde el detalle de la publicación, el
    // detalle pasa de inmediato a la postulación aceptada (profesional, código
    // y barra de chat) sin tener que salir y volver a entrar.
    if (S.route === 'jobDetail' && S.params && S.params.jobId === parent.id) {
      S.params = Object.assign({}, S.params, { jobId: job.id });
    }
  }
  closeOverlay();
  refresh();
}
function rejectApplication(job) {
  if (!job || String(job.status || '').toUpperCase() !== 'NEGOTIATING') return;
  job.status = 'CANCELLED';
  job.completionReview = 'El cliente rechazó la postulación';
  sysMsg(job, 'El cliente rechazó esta postulación. La conversación quedó cerrada.');
  if (job.professionalId) {
    notify(job.professionalId, 'Postulación rechazada',
      "El cliente rechazó tu postulación para '" + job.title + "'.", job.id);
  }
  closeOverlay();
  refresh();
}
function cancelJob(jobId, reason) {
  const job = getJob(jobId);
  if (!job) return false;
  const st = String(job.status || '').toUpperCase();
  if (['COMPLETED', 'COMPLETADO', 'CANCELLED', 'CANCELADO', 'IN_PROGRESS', 'EN_PROGRESO'].includes(st)) {
    toast('No se puede cancelar un servicio en progreso o ya cerrado');
    return false;
  }
  const actor = me();
  const previousStatus = job.status;
  job.status = 'CANCELLED';
  const suffix = reason && String(reason).trim() ? ': ' + String(reason).trim() : '';
  sysMsg(job, '⚠️ Este trabajo ha sido cancelado por ' + actor.name + suffix + '.');
  const otherId = actor.id === job.clientId ? job.professionalId : job.clientId;
  if (otherId) {
    notify(otherId, 'Servicio cancelado',
      "La solicitud '" + job.title + "' ha sido cancelada por " + actor.name + '.', job.id);
  }
  if (job.parentJobId) {
    const parent = getJob(job.parentJobId);
    if (parent && parent.status === 'ASSIGNED') {
      if (previousStatus === 'ACCEPTED') {
        parent.status = 'OPEN';
        parent.professionalId = null;
        parent.professionalName = null;
      } else {
        parent.status = 'CLOSED';
      }
    }
  } else {
    S.db.jobs.filter(j => j.parentJobId === job.id).forEach(child => {
      const cst = String(child.status || '').toUpperCase();
      if (!['NEGOTIATING', 'ACCEPTED', 'IN_PROGRESS'].includes(cst)) return;
      child.status = 'CANCELLED';
      child.completionReview = 'La solicitud fue cancelada';
      sysMsg(child, actor.name + ' canceló la solicitud. La postulación quedó cerrada.');
      if (child.professionalId) {
        notify(child.professionalId, 'Solicitud cancelada',
          "La solicitud '" + child.title + "' fue cancelada por " + actor.name + '.', child.id);
      }
    });
  }
  saveState();
  return true;
}
function beginService(job) {
  if (!job) return false;
  const st = String(job.status || '').toUpperCase();
  const isApplication = !!job.parentJobId;
  if (isApplication && st !== 'ACCEPTED') return false;
  if (st !== 'ACCEPTED' && st !== 'NEGOTIATING') return false;
  const pairBlocked = isApplication
    ? hasActivePairJob(job.clientId, job.professionalId, job.category, job.id)
    : hasAnyActivePairJob(job.clientId, job.professionalId, job.id);
  if (pairBlocked) {
    S.overlay = { type: 'alert', kind: 'error', title: 'Aviso', message: isApplication ? MSG_PRO_ALREADY_WORKING : MSG_PRO_ALREADY_WORKING_ANY_CATEGORY };
    renderOverlay();
    return false;
  }
  if (st === 'NEGOTIATING' && !consumeProQuota(job.professionalId)) {
    closeOverlay();
    S.tab = 'miPlan'; S.route = 'main'; S.params = {};
    S.overlay = { type: 'plan-sheet', selectedPlan: 'MONTHLY' };
    saveState(); render(); renderOverlay();
    toast('Ya usaste tus 3 servicios gratis. Activa Bues Pro para seguir tomando trabajos.');
    return false;
  }
  job.status = 'IN_PROGRESS';
  job.verificationCode = null;
  if (job.parentJobId) {
    const parent = getJob(job.parentJobId);
    if (parent) parent.verificationCode = null;
  }
  sysMsg(job, '¡El profesional inició el servicio! El trabajo está en progreso.');
  notify(job.clientId, 'Servicio iniciado',
    "El profesional ha comenzado el trabajo '" + job.title + "'.", job.id);
  return true;
}
function completeJob(job) {
  job.status = 'COMPLETED';
  sysMsg(job, '¡Servicio finalizado! Ya puedes calificar el trabajo realizado.');
  if (job.parentJobId) {
    const parent = getJob(job.parentJobId);
    if (parent && parent.status === 'ASSIGNED') parent.status = 'CLOSED';
  }
  notify(job.clientId, 'Servicio finalizado',
    "El trabajo '" + job.title + "' ha sido finalizado. Califica al profesional.", job.id);
  if (job.professionalId) {
    notify(job.professionalId, 'Servicio finalizado',
      "El trabajo '" + job.title + "' ha sido finalizado. Califica al cliente.", job.id);
  }
}
function submitRating() {
  const ov = S.overlay;
  if (!ov || ov.type !== 'rating') return;
  const job = getJob(ov.jobId);
  if (!job) { closeOverlay(); return; }
  const stars = Number(ov.stars) || 0;
  if (stars < 1 || stars > 5) {
    ov.error = 'Selecciona una calificación de 1 a 5 estrellas.';
    renderOverlay();
    return;
  }
  const isClient = ov.role === 'client';
  const targetId = isClient ? job.professionalId : job.clientId;
  const author = me();
  if (!targetId || !author) { closeOverlay(); return; }
  if (isClient && job.clientRatingOfPro != null) { closeOverlay(); return; }
  if (!isClient && job.proRatingOfClient != null) { closeOverlay(); return; }
  const review = String(ov.comment || '').trim();
  const now = Date.now();
  S.db.ratings.push({
    id: uid('rat'), jobId: job.id, targetId: targetId, authorId: author.id,
    authorName: author.name, stars: stars, review: review, jobTitle: job.title, createdAt: now
  });
  if (isClient) job.clientRatingOfPro = { stars: stars, review: review, at: now };
  else job.proRatingOfClient = { stars: stars, review: review, at: now };
  notify(targetId, 'Nueva calificación',
    "Te calificaron con " + stars + " estrella(s) por '" + job.title + "'.", job.id);
  S.overlay = null;
  S.params = {};
  saveState();
  S.tab = 'inicio';
  go('main');
  renderOverlay();
}

/* --------------------------- Notificaciones ------------------------------- */
function openNotification(n) {
  if (!n) return;
  n.read = true;
  const job = n.jobId ? getJob(n.jobId) : null;
  if (!job) {
    saveState();
    navigate('main', { tab: 'inicio' });
    return;
  }
  const role = myRole();
  const mine = role === 'client' ? job.clientId === (me() && me().id) : job.professionalId === (me() && me().id);
  if (mine && job.messages && job.messages.length) {
    openChat(job.id, { back: { route: 'main', tab: 'inicio', params: {} } });
    return;
  }
  if (role === 'professional') navigate('proJobDetail', { params: { jobId: job.id } });
  else navigate('jobDetail', { params: { jobId: job.id } });
}

/* -------------------------- Solicitar servicio directo -------------------- */
function submitDirectOffer(proId) {
  const OF = S.offer || { budget: '', error: '' };
  const pro = getUser(proId);
  const user = me();
  if (!pro || !user) return;
  const digits = String(OF.budget || '').replace(/\D/g, '');
  const offered = digits ? Number(digits) : 0;
  if (digits && offered < MIN_SERVICE_BUDGET) {
    OF.error = 'El presupuesto debe ser de al menos $5.417 COP o déjalo vacío.';
    renderOverlay();
    return;
  }
  const cat = (pro.workCategory || 'General').trim() || 'General';
  const title = 'Servicio de ' + cat;
  // Backend create(): la contratación directa se bloquea si ya hay cualquier
  // servicio activo del mismo cliente con el profesional, sin importar la
  // categoría (la categoría de la directa la pone la app con la del profesional).
  if (hasAnyActivePairJob(user.id, pro.id, null)) {
    S.overlay = { type: 'alert', kind: 'error', title: 'No se pudo enviar la solicitud', message: MSG_CLIENT_ALREADY_HIRED_ANY_CATEGORY };
    renderOverlay();
    return;
  }
  const now = Date.now();
  const job = makeJob({
    id: uid('job'), parentJobId: null, title: title, category: cat,
    description: 'Solicitud de servicio para ' + cat,
    budget: offered > 0 ? offered : null, suggestedPrice: offered > 0 ? offered : null,
    address: user.address || '', department: user.department || '', municipality: user.municipality || '',
    status: 'NEGOTIATING', source: 'DIRECTORY',
    clientId: user.id, clientName: user.name,
    professionalId: pro.id, professionalName: pro.name,
    verificationCode: randomCode(), createdAt: now, photos: [],
    messages: []
  });
  sysMsg(job, "🤝 " + user.name + " te ha contratado directamente para '" + title + "'. Pueden acordar el precio y los detalles por el chat.");
  S.db.jobs.push(job);
  notify(pro.id, 'Nueva contratación directa',
    "Te han contratado directamente para '" + title + "'. Revisa la solicitud.", job.id);
  S.overlay = null;
  saveState();
  S.tab = 'inicio';
  S.params = {};
  go('main');
  renderOverlay();
  toast('Solicitud enviada');
}

/* ---------------------------- Acciones UI -------------------------------- */
function handleAction(action, el) {
  const ds = el.dataset || {};
  switch (action) {
    /* ---- Navegación base ---- */
    case 'overlay-dismiss':
    case 'overlay-close':
      S.overlay = null;
      renderOverlay();
      return;
    case 'tab': {
      const tab = ds.tab;
      S.params = {};
      S.tab = tab;
      saveState();
      go('main');
      return;
    }
    case 'back-home': {
      const tab = S.backTab || 'inicio';
      S.backTab = 'inicio';
      navigate('main', { tab: tab });
      return;
    }
    case 'back-profile':
      navigate('main', { tab: 'perfil' });
      return;
    case 'back-to-pros':
      // Si el detalle se abrió desde un profesional postulado en una
      // solicitud, volver regresa a esa solicitud.
      if (S.params && S.params.fromJobId) {
        navigate('jobDetail', { params: { jobId: S.params.fromJobId } });
        return;
      }
      navigate('main', { tab: 'profesionales' });
      return;
    case 'back-to-inicio':
    case 'back-pro-home':
      navigate('main', { tab: 'inicio' });
      return;

    /* ---- Cliente ---- */
    case 'open-job':
      navigate('jobDetail', { params: { jobId: ds.job } });
      return;
    case 'open-post-job':
      initPost();
      S.backTab = 'inicio';
      navigate('postJob');
      return;
    case 'open-pro':
      navigate('proDetail', { params: { proId: ds.pro } });
      return;
    case 'open-pro-from-job':
      navigate('proDetail', { params: { proId: ds.pro, fromJobId: ds.job } });
      return;
    case 'open-pro-filter':
      openOverlay({ type: 'pro-filter' });
      return;
    case 'overlay-pick-filter':
      S.proCategory = ds.cat || '';
      closeOverlay();
      render();
      return;
    case 'open-pro-ratings':
      openOverlay({ type: 'ratings-sheet', proId: ds.pro });
      return;
    case 'open-client-ratings':
      openOverlay({ type: 'ratings-sheet', jobId: ds.job, forClient: true });
      return;
    case 'contact-pro': {
      const user = me();
      const existing = S.db.jobs.find(j =>
        String(j.id || '').startsWith('chat_') && j.clientId === user.id &&
        j.professionalId === ds.pro && !['COMPLETED', 'CANCELLED'].includes(String(j.status || '').toUpperCase()));
      const target = existing ? existing.id : directDraftJobId(ds.pro);
      const backParams = Object.assign({ proId: ds.pro }, (S.params && S.params.fromJobId) ? { fromJobId: S.params.fromJobId } : {});
      openChat(target, { back: { route: 'proDetail', tab: 'profesionales', params: backParams } });
      return;
    }
    case 'open-direct-offer':
      S.offer = { proId: ds.pro, budget: '', error: '' };
      openOverlay({ type: 'direct-offer', proId: ds.pro });
      return;
    case 'offer-submit':
      submitDirectOffer(ds.pro || S.overlay.proId);
      return;
    case 'open-post-category':
      S.post.customCat = ''; S.post.customCatError = '';
      openOverlay({ type: 'post-category' });
      return;
    case 'overlay-pick-cat':
      S.post.category = ds.cat || '';
      S.post.error = '';
      closeOverlay();
      render();
      return;
    case 'open-new-category':
      S.post.customCat = ''; S.post.customCatError = '';
      openOverlay({ type: 'new-category' });
      return;
    case 'post-cat-add': {
      const val = String(S.post.customCat || '').trim();
      if (!val) {
        S.post.customCatError = 'Escribe el nombre de la categoría.';
        renderOverlay();
        return;
      }
      if (!S.post.customCats.includes(val)) S.post.customCats.push(val);
      S.post.category = val;
      S.post.error = '';
      closeOverlay();
      render();
      return;
    }
    case 'post-add-photo':
      if ((S.post.photos || []).length >= 6) { toast('Puedes agregar hasta 6 fotos.'); return; }
      openOverlay({ type: 'photo-source', for: 'post' });
      return;
    case 'photo-pick': {
      const ctx = ds.for || 'post';
      if (ctx === 'post') {
        S.post.photos.push('demo:' + (S.post.photos.length + 1));
      } else if (ctx === 'reg-profile') {
        S.reg.photo = 'demo:profile';
      } else if (ctx === 'reg-work') {
        S.reg.workPhotos.push('demo:work' + (S.reg.workPhotos.length + 1));
      }
      closeOverlay();
      render();
      return;
    }
    case 'post-rm-photo':
      S.post.photos.splice(Number(ds.idx), 1);
      render();
      return;
    case 'post-gps': {
      const user = me();
      S.post.address = (user && user.address) || 'Calle 24 # 15-40';
      S.post.department = (user && user.department) || 'Antioquia';
      S.post.municipality = (user && user.municipality) || 'Rionegro';
      S.post.error = '';
      render();
      toast('Ubicación actualizada');
      return;
    }
    case 'post-submit': {
      const P = S.post;
      const user = me();
      const desc = String(P.description || '').trim();
      const address = String(P.address || '').trim();
      if (!P.category) { P.error = 'Selecciona una categoría.'; render(); return; }
      if (!desc) { P.error = 'Describe el problema o servicio que necesitas.'; render(); return; }
      if (!address || !P.department || !P.municipality) {
        P.error = 'Por favor complete todos los campos obligatorios.'; render(); return;
      }
      const budgetDigits = String(P.budget || '').replace(/\D/g, '');
      const budgetNum = budgetDigits ? Number(budgetDigits) : 0;
      if (budgetDigits && budgetNum < MIN_SERVICE_BUDGET) {
        P.error = 'El presupuesto debe ser de al menos $5.417 COP o déjalo vacío.'; render(); return;
      }
      const now = Date.now();
      const job = makeJob({
        id: uid('job'), parentJobId: null, title: P.category, category: P.category,
        description: desc, budget: budgetNum > 0 ? budgetNum : null,
        suggestedPrice: budgetNum > 0 ? budgetNum : null,
        address: address, department: P.department, municipality: P.municipality,
        status: 'OPEN', source: 'PUBLISH',
        clientId: user.id, clientName: user.name,
        photos: (P.photos || []).slice(), verificationCode: randomCode(), createdAt: now, messages: []
      });
      S.db.jobs.push(job);
      const catLower = String(P.category || '').toLowerCase();
      S.db.professionalIds.forEach(pid => {
        if (pid === user.id) return;
        const pro = getUser(pid);
        if (!pro) return;
        const cats = String(pro.workCategory || '').toLowerCase();
        if (cats.includes(catLower) || catLower.includes(cats.trim()) && cats.trim()) {
          notify(pid, 'Nueva solicitud disponible',
            "Nueva solicitud: '" + job.title + "' en " + job.municipality + '.', job.id);
        }
      });
      S.post = defaultPost();
      S.tab = 'inicio';
      S.params = {};
      saveState();
      go('main');
      toast('Solicitud enviada');
      return;
    }

    /* ---- Profesional ---- */
    case 'open-pro-job': {
      let targetJobId = ds.job;
      const targetJob = getJob(targetJobId);
      const user = me();
      if (targetJob && !targetJob.parentJobId && user) {
        const existingApp = S.db.jobs.find(x => x.parentJobId === targetJob.id && x.professionalId === user.id &&
          !['CANCELLED', 'CANCELADO'].includes(String(x.status || '').toUpperCase()));
        if (existingApp) targetJobId = existingApp.id;
      }
      navigate('proJobDetail', { params: { jobId: targetJobId } });
      return;
    }
    case 'open-pro-chat': {
      const target = ds.target || ds.job;
      openChat(target, { back: { route: S.route, tab: S.tab, params: Object.assign({}, S.params) } });
      return;
    }
    case 'open-plan-sheet':
      openOverlay({ type: 'plan-sheet', selectedPlan: 'MONTHLY' });
      return;
    case 'plan-select':
      if (S.overlay) S.overlay.selectedPlan = ds.plan || 'MONTHLY';
      renderOverlay();
      return;
    case 'plan-checkout': {
      const ov = S.overlay || {};
      const sub = getSub(me().id);
      if (!sub) return;
      sub.planActive = true;
      sub.renew = true;
      sub.plan = ov.selectedPlan || 'MONTHLY';
      sub.activatedAt = Date.now();
      S.overlay = null;
      saveState();
      render();
      renderOverlay();
      toast('Suscripción activada');
      return;
    }
    case 'toggle-plan-renew': {
      const sub = getSub(me().id);
      if (!sub || !sub.planActive) return;
      sub.renew = sub.renew === false;
      saveState();
      render();
      return;
    }

    /* ---- Chat---- */
    case 'open-chat':
      openChat(ds.job);
      return;
    case 'chat-back': {
      const back = S.chatBack || { route: 'main', tab: 'mensajes', params: {} };
      S.chatBack = null;
      S.params = back.params || {};
      if (back.tab) S.tab = back.tab;
      saveState();
      go(back.route || 'main');
      return;
    }
    case 'chat-send':
      sendChatText(S.chatDraft);
      return;
    case 'chat-quick':
      sendChatText(ds.text);
      return;
    case 'ask-hire':
      openOverlay({ type: 'hire-confirm', jobId: ds.job });
      return;
    case 'hire-confirm-yes': {
      const job = S.overlay ? getJob(S.overlay.jobId) : null;
      if (job) hireApplication(job);
      return;
    }
    case 'ask-reject-pro':
      openOverlay({ type: 'reject-pro-confirm', jobId: ds.job });
      return;
    case 'reject-pro-yes': {
      const job = S.overlay ? getJob(S.overlay.jobId) : null;
      if (job) rejectApplication(job);
      return;
    }
    case 'ask-accept-consult': {
      const job = getJob(ds.job);
      if (job) acceptConsult(job);
      return;
    }
    case 'ask-reject-consult':
      openOverlay({ type: 'reject-consult-confirm', jobId: ds.job });
      return;
    case 'reject-consult-yes': {
      const job = S.overlay ? getJob(S.overlay.jobId) : null;
      if (job) {
        const ok = cancelJob(job.id, 'El profesional rechazó la consulta');
        closeOverlay();
        saveState();
        render();
        if (ok) toast('Trabajo cancelado');
      }
      return;
    }
    case 'ask-cancel-job':
      openOverlay({ type: 'cancel-job-confirm', jobId: ds.job });
      return;
    case 'cancel-job-yes': {
      const jobId = S.overlay ? S.overlay.jobId : null;
      closeOverlay();
      if (jobId && cancelJob(jobId, 'Cancelada por el cliente')) {
        refresh();
        toast('Trabajo cancelado');
      } else {
        render();
      }
      return;
    }
    case 'ask-start-service':
      S.startCode = '';
      openOverlay({ type: 'start-service', jobId: ds.job, error: '' });
      return;
    case 'start-service-confirm': {
      const ov = S.overlay;
      if (!ov || ov.type !== 'start-service') return;
      const job = getJob(ov.jobId);
      if (!job) { closeOverlay(); return; }
      const code = String(S.startCode || '').trim();
      if (!job.verificationCode || code !== job.verificationCode) {
        ov.error = 'Código de verificación inválido';
        renderOverlay();
        return;
      }
      if (!beginService(job)) return;
      S.overlay = null;
      S.startCode = '';
      saveState();
      render();
      renderOverlay();
      return;
    }
    case 'ask-finish-pro':
      openOverlay({ type: 'finish-pro', jobId: ds.job });
      return;
    case 'finish-pro-confirm': {
      const job = S.overlay ? getJob(S.overlay.jobId) : null;
      if (!job || String(job.status || '').toUpperCase() !== 'IN_PROGRESS') { closeOverlay(); return; }
      completeJob(job);
      saveState();
      render();
      openOverlay({ type: 'rating', jobId: job.id, role: 'professional', stars: 0, comment: '', error: '' });
      return;
    }
    case 'open-rating': {
      const job = getJob(ds.job);
      if (!job) return;
      const role = myRole();
      if (role === 'client' && job.clientRatingOfPro != null) return;
      if (role === 'professional' && job.proRatingOfClient != null) return;
      openOverlay({ type: 'rating', jobId: job.id, role: role, stars: 0, comment: '', error: '' });
      return;
    }
    case 'rate-star':
      if (S.overlay) {
        S.overlay.stars = Number(ds.n) || 0;
        S.overlay.error = '';
        renderOverlay();
      }
      return;
    case 'rate-submit':
      submitRating();
      return;

    /* ---- Notificaciones / soporte ---- */
    case 'open-notifications':
      S.backTab = S.tab;
      navigate('notifications');
      return;
    case 'open-notification': {
      const n = S.db.notifications.find(x => x.id === ds.id);
      openNotification(n);
      return;
    }
    case 'go-support':
      S.backTab = 'perfil';
      S.supportTab = 0;
      S.manualOpen = -1;
      navigate('support');
      return;
    case 'support-tab':
      S.supportTab = Number(ds.tab) || 0;
      render();
      return;
    case 'manual-toggle': {
      const idx = Number(ds.idx);
      S.manualOpen = S.manualOpen === idx ? -1 : idx;
      render();
      return;
    }
    case 'support-quick': {
      const kind = S.supportTab === 2 ? 2 : 1;
      if (kind === 2) S.suggestionDraft = ds.text || '';
      else S.helpDraft = ds.text || '';
      render();
      return;
    }
    case 'support-send': {
      const kind = Number(ds.kind) === 2 ? 2 : 1;
      const text = String(kind === 2 ? S.suggestionDraft : S.helpDraft).trim();
      if (!text) return;
      if (kind === 2) { S.suggestionMessages.push({ from: 'me', text: text, at: Date.now() }); S.suggestionDraft = ''; }
      else { S.helpMessages.push({ from: 'me', text: text, at: Date.now() }); S.helpDraft = ''; }
      render();
      return;
    }

    /* ---- Perfil ---- */
    case 'go-edit-profile':
      S.edit = defaultEdit(me());
      navigate('editProfile');
      return;
    case 'edit-save': {
      const E = S.edit;
      const name = String(E.name || '').trim();
      const address = String(E.address || '').trim();
      if (!name || !address || !E.department || !E.municipality) {
        E.error = 'Por favor complete todos los campos obligatorios.';
        render();
        return;
      }
      const user = me();
      user.name = name;
      user.address = address;
      user.department = E.department;
      user.municipality = E.municipality;
      // Mantener sincronizado el nombre en los trabajos y calificaciones propios.
      S.db.jobs.forEach(j => {
        if (j.clientId === user.id) j.clientName = name;
        if (j.professionalId === user.id) j.professionalName = name;
      });
      S.db.ratings.forEach(r => { if (r.authorId === user.id) r.authorName = name; });
      S.tab = 'perfil';
      saveState();
      navigate('main', { tab: 'perfil' });
      toast('Perfil actualizado');
      return;
    }
    case 'go-change-password':
      S.pwd = defaultPwd();
      navigate('changePassword');
      return;
    case 'pwd-toggle':
      S.pwd.visible = !S.pwd.visible;
      render();
      return;
    case 'pwd-save': {
      const P = S.pwd;
      const user = me();
      P.success = '';
      if (!P.current || !P.next || !P.confirm) { P.error = 'Por favor complete todos los campos'; render(); return; }
      if (P.next !== P.confirm) { P.error = 'La nueva contraseña y su confirmación no coinciden'; render(); return; }
      if (P.next.length < 8) { P.error = 'La nueva contraseña debe tener al menos 8 caracteres.'; render(); return; }
      if (P.next.length > 72) { P.error = 'La nueva contraseña no puede superar los 72 caracteres.'; render(); return; }
      if (P.current !== user.password) { P.error = 'La contraseña actual es incorrecta'; render(); return; }
      user.password = P.next;
      P.current = ''; P.next = ''; P.confirm = ''; P.visible = false; P.error = '';
      P.success = 'La contraseña ha sido cambiada exitosamente';
      saveState();
      render();
      return;
    }
    case 'ask-switch-role': {
      const role = myRole();
      openOverlay({ type: 'switch-role-confirm', target: role === 'professional' ? 'client' : 'professional' });
      return;
    }
    case 'switch-role-yes': {
      const target = S.overlay && S.overlay.target === 'client' ? 'client' : 'professional';
      if (!S.session) return;
      S.session.role = target;
      const user = me();
      if (user) {
        if (target === 'professional' && user.role === 'CLIENT') user.role = 'BOTH';
        else if (target === 'client' && user.role === 'PROFESSIONAL') user.role = 'BOTH';
      }
      S.tab = 'inicio';
      S.params = {};
      S.overlay = null;
      saveState();
      go('main');
      renderOverlay();
      if (target === 'professional') toast('¡Ya eres profesional! Completa tu perfil para recibir solicitudes.');
      return;
    }
    case 'ask-logout':
      openOverlay({ type: 'logout-confirm' });
      return;
    case 'logout-yes': {
      S.session = null;
      S.overlay = null;
      S.params = {};
      S.tab = 'inicio';
      S.login = defaultLogin();
      saveState();
      go('login');
      renderOverlay();
      return;
    }
    case 'ask-delete-account':
      openOverlay({ type: 'delete-account-confirm' });
      return;
    case 'delete-account-yes': {
      const user = me();
      if (!user) return;
      // Backend: 409 si el usuario tiene solicitudes activas (UserService.deleteAccount).
      const ACTIVE = ['OPEN', 'NEGOTIATING', 'NEGOCIANDO', 'ACCEPTED', 'ACEPTADO', 'IN_PROGRESS', 'EN_PROGRESO'];
      const hasActive = S.db.jobs.some(j =>
        (j.clientId === user.id || j.professionalId === user.id) &&
        ACTIVE.includes(String(j.status || '').toUpperCase()));
      if (hasActive) {
        S.overlay = {
          type: 'alert', kind: 'error', title: 'No se pudo eliminar la cuenta',
          message: 'No puedes eliminar tu cuenta mientras tengas solicitudes activas.'
        };
        renderOverlay();
        return;
      }
      user.active = false;
      S.session = null;
      S.overlay = null;
      S.params = {};
      S.tab = 'inicio';
      S.login = defaultLogin();
      saveState();
      go('login');
      renderOverlay();
      return;
    }

    /* ---- Autenticación ---- */
    case 'go-register':
      S.reg = defaultReg();
      S.overlay = null;
      go('register');
      renderOverlay();
      return;
    case 'go-recovery':
      S.rec = defaultRec();
      S.overlay = null;
      go('recovery');
      renderOverlay();
      return;
    case 'login-toggle-pass':
      S.login.visible = !S.login.visible;
      render();
      return;
    case 'login-submit':
      submitLogin();
      return;
    case 'google-login':
    case 'reg-google':
      openOverlay({ type: 'google-picker', mode: action === 'google-login' ? 'login' : 'register' });
      return;
    case 'google-pick': {
      const user = getUser(ds.user);
      if (!user) return;
      if (ds.mode === 'register' && !findUserByEmail(user.email)) {
        S.reg.name = user.name || '';
        S.reg.email = user.email || '';
        S.reg.photo = 'demo:google';
        S.reg.google = true;
        S.reg.role = S.reg.role || '';
        S.reg.step = 2;
        S.reg.error = '';
        S.overlay = null;
        go('register');
        renderOverlay();
      } else {
        // Cuenta existente (o login): se inicia sesión directamente.
        S.overlay = null;
        loginAsUser(user);
      }
      return;
    }
    case 'go-register-from-login':
      return;
    case 'reg-back':
      if (S.reg.step > 1) { S.reg.step -= 1; S.reg.error = ''; render(); }
      else { S.reg.error = ''; go('login'); }
      return;
    case 'reg-prev':
      if (S.reg.step > 1) S.reg.step -= 1;
      S.reg.error = '';
      render();
      return;
    case 'reg-next':
      regNext();
      return;
    case 'reg-role':
      S.reg.role = ds.role || '';
      S.reg.error = '';
      render();
      return;
    case 'reg-toggle-cat': {
      const cat = ds.cat || '';
      const idx = S.reg.specialties.indexOf(cat);
      if (idx >= 0) S.reg.specialties.splice(idx, 1);
      else S.reg.specialties.push(cat);
      S.reg.error = '';
      render();
      return;
    }
    case 'reg-custom-cat':
      S.reg.customSpecDraft = '';
      S.reg.customSpecError = '';
      openOverlay({ type: 'new-specialty' });
      return;
    case 'reg-spec-add': {
      const val = String(S.reg.customSpecDraft || '').trim();
      if (!val) { S.reg.customSpecError = 'Escribe el nombre de la especialidad.'; renderOverlay(); return; }
      // Como en Compose: si ya existe en el catálogo base solo se selecciona (no se duplica el chip).
      const existsInBase = CATEGORIES.some(c => c.toLowerCase() === val.toLowerCase());
      if (!existsInBase && !S.reg.customSpecs.includes(val)) S.reg.customSpecs.push(val);
      if (!S.reg.specialties.includes(val)) S.reg.specialties.push(val);
      S.reg.error = '';
      closeOverlay();
      render();
      return;
    }
    case 'reg-preset':
      S.reg.hourlyRate = ds.amount || '';
      S.reg.error = '';
      render();
      return;
    case 'reg-pick-photo':
      openOverlay({ type: 'photo-source', for: 'reg-profile' });
      return;
    case 'reg-pick-work-photo':
      openOverlay({ type: 'photo-source', for: 'reg-work' });
      return;
    case 'reg-rm-work-photo':
      S.reg.workPhotos.splice(Number(ds.idx), 1);
      render();
      return;
    case 'reg-gps':
      S.reg.address = 'Calle 24 # 15-40';
      S.reg.dept = 'Antioquia';
      S.reg.muni = 'Rionegro';
      S.reg.error = '';
      render();
      toast('Ubicación detectada');
      return;
    case 'reg-toggle-pass':
      S.reg.showPass = !S.reg.showPass;
      render();
      return;
    case 'reg-submit':
      submitRegister();
      return;
    case 'open-terms':
      openOverlay({ type: 'terms' });
      return;
    case 'rec-send': {
      const A = S.rec;
      const email = String(A.email || '').trim();
      if (!email) { A.error = 'Por favor, ingresa tu correo electrónico.'; render(); return; }
      if (!EMAIL_RE.test(email)) { A.error = 'Por favor, ingresa un correo electrónico válido.'; render(); return; }
      const user = findUserByEmail(email);
      if (!user) { A.error = 'No existe una cuenta con ese correo electrónico.'; render(); return; }
      const code = randomCode();
      A.email = user.email;
      A.expectedCode = code;
      A.sentCode = code;
      A.step = 2;
      A.error = '';
      render();
      return;
    }
    case 'rec-reset': {
      const A = S.rec;
      const code = String(A.code || '').trim();
      if (!code) { A.error = 'Ingresa el código de 6 dígitos enviado a tu correo.'; render(); return; }
      if (code !== A.expectedCode) { A.error = 'El código no es correcto o ya venció.'; render(); return; }
      if (!A.newPass) { A.error = 'La nueva contraseña debe tener al menos 8 caracteres.'; render(); return; }
      if (A.newPass.length < 8) { A.error = 'La nueva contraseña debe tener al menos 8 caracteres.'; render(); return; }
      if (A.newPass !== A.confirm) { A.error = 'Las contraseñas no coinciden.'; render(); return; }
      const user = findUserByEmail(A.email);
      if (!user) { A.error = 'No existe una cuenta con ese correo electrónico.'; render(); return; }
      user.password = A.newPass;
      A.step = 3;
      A.error = '';
      A.code = ''; A.newPass = ''; A.confirm = ''; A.showPass = false;
      saveState();
      render();
      return;
    }
    case 'rec-toggle-pass':
      S.rec.showPass = !S.rec.showPass;
      render();
      return;
    case 'rec-back-login':
      S.rec = defaultRec();
      S.overlay = null;
      go('login');
      renderOverlay();
      return;
    default:
      return;
  }
}

/* ----------------------------- Validación auth ---------------------------- */
function submitLogin() {
  const L = S.login;
  const email = String(L.email || '').trim();
  const password = String(L.password || '');
  if (!email || !password) {
    L.error = 'Por favor ingresa tu correo y contraseña';
    render();
    return;
  }
  const user = findUserByEmail(email);
  if (!user || String(user.password || '') !== password) {
    L.error = 'Correo o contraseña incorrectos. Por favor, verifica tus datos de ingreso.';
    render();
    return;
  }
  loginAsUser(user);
}

function regNext() {
  const R = S.reg;
  R.error = '';
  if (R.step === 1) {
    if (!R.photo) { R.error = 'La foto de perfil es obligatoria. Tómate o elige una foto para continuar.'; render(); return; }
    if (!String(R.name || '').trim() || !String(R.email || '').trim()) {
      R.error = 'Por favor completa tu nombre y correo electrónico'; render(); return;
    }
    if (!EMAIL_RE.test(String(R.email).trim())) {
      R.error = 'Por favor ingresa un correo electrónico válido'; render(); return;
    }
    if (findUserByEmail(R.email)) {
      R.error = 'Este correo ya está registrado. Por favor, inicia sesión.'; render(); return;
    }
    R.email = String(R.email).trim();
    R.name = String(R.name).trim();
    R.step = 2;
    render();
    return;
  }
  if (R.step === 2) {
    if (!R.role) { R.error = 'Selecciona cómo vas a usar Bues App.'; render(); return; }
    if (R.role !== 'CLIENT') {
      if (!R.specialties.length) { R.error = 'Por favor selecciona al menos una especialidad'; render(); return; }
      if (!R.workPhotos.length) { R.error = 'Agrega al menos una foto de tus trabajos para continuar.'; render(); return; }
      const rateDigits = String(R.hourlyRate || '').replace(/\D/g, '');
      if (rateDigits && Number(rateDigits) < MIN_SERVICE_BUDGET) {
        R.error = 'Si vas a poner una tarifa por hora, debe ser de al menos $5.417 COP. Puedes dejarla vacía y definirla después en tu perfil.';
        render(); return;
      }
    }
    R.step = 3;
    render();
    return;
  }
  if (R.step === 3) {
    if (!String(R.address || '').trim() || !R.dept || !R.muni) {
      R.error = 'Por favor selecciona un Departamento, un Municipio y escribe una dirección de residencia.';
      render(); return;
    }
    R.step = 4;
    render();
    return;
  }
  submitRegister();
}

function submitRegister() {
  const R = S.reg;
  R.error = '';
  if (R.step !== 4) return;
  if (!String(R.password || '') || !String(R.confirm || '')) {
    R.error = 'Por favor completa todos los campos'; render(); return;
  }
  if (String(R.password).length < 8) {
    R.error = 'La contraseña debe tener mínimo 8 caracteres.'; render(); return;
  }
  if (R.password !== R.confirm) {
    R.error = 'Las contraseñas no coinciden'; render(); return;
  }
  if (!R.terms) {
    R.error = 'Debes aceptar los Términos y Condiciones de Bues App para continuar.'; render(); return;
  }
  if (findUserByEmail(R.email)) {
    R.error = 'Este correo ya está registrado. Por favor, inicia sesión.'; render(); return;
  }
  const isPro = R.role === 'PROFESSIONAL' || R.role === 'BOTH';
  const rateDigits = String(R.hourlyRate || '').replace(/\D/g, '');
  const now = Date.now();
  const user = makeUser({
    id: uid('u'), role: R.role || 'CLIENT', name: String(R.name).trim(),
    email: String(R.email).trim(), password: R.password,
    address: String(R.address).trim(), department: R.dept, municipality: R.muni,
    hourlyRate: isPro && rateDigits ? Number(rateDigits) : null,
    workCategory: isPro ? R.specialties.join(', ') : null,
    workDescription: isPro ? '' : null,
    workPhotos: isPro ? R.workPhotos.slice() : [],
    isOnline: true, photo: null, createdAt: now
  });
  S.db.users[user.id] = user;
  if (isPro && !S.db.professionalIds.includes(user.id)) S.db.professionalIds.push(user.id);
  setSessionFor(user);
  S.reg = defaultReg();
  S.login = defaultLogin();
  saveState();
  go('main');
  renderOverlay();
}

/* --------------------------- Persistencia de campos ----------------------- */
function setByBinding(binding, rawValue, el) {
  const direct = { chatDraft: 1, startCode: 1, helpDraft: 1, suggestionDraft: 1 };
  if (direct[binding]) {
    let v = String(rawValue == null ? '' : rawValue);
    if (binding === 'startCode') v = v.replace(/\D/g, '').slice(0, 6);
    S[binding] = v;
    return;
  }
  const parts = String(binding || '').split('.');
  if (parts.length !== 2) return;
  const group = parts[0];
  const key = parts[1];
  let value = rawValue;
  if (group === 'post' || (group === 'reg' && key === 'hourlyRate') || (group === 'offer' && key === 'budget')) {
    if (key === 'budget' || key === 'hourlyRate') {
      value = String(value == null ? '' : value).replace(/\D/g, '').slice(0, 9);
      if (el && el.value !== value) el.value = value;
    }
  }
  if (group === 'rec' && key === 'code') {
    value = String(value == null ? '' : value).replace(/\D/g, '').slice(0, 6);
    if (el && el.value !== value) el.value = value;
  }
  if (group === 'rating') {
    if (S.overlay) S.overlay[key] = value;
    return;
  }
  if (group === 'offer') {
    S.offer[key] = value;
    if (key === 'budget') S.offer.error = '';
    return;
  }
  if (group === 'post') {
    S.post[key] = value;
    if (key !== 'customCat') S.post.error = '';
    if (key === 'customCat') S.post.customCatError = '';
    return;
  }
  const target = S[group];
  if (!target || typeof target !== 'object') return;
  target[key] = value;
  if (group === 'login') target.error = '';
  if (group === 'reg') {
    target.error = '';
    if (key === 'customSpecDraft') target.customSpecError = '';
  }
  if (group === 'rec') target.error = '';
  if (group === 'edit') target.error = '';
  if (group === 'pwd') { target.error = ''; target.success = ''; }
}

function onInput(e) {
  const el = e.target.closest ? e.target.closest('[data-bind]') : null;
  if (!el) return;
  const value = el.type === 'checkbox' ? el.checked : el.value;
  setByBinding(el.dataset.bind, value, el);
}
function onChange(e) {
  const el = e.target.closest ? e.target.closest('[data-bind]') : null;
  if (!el) return;
  const value = el.type === 'checkbox' ? el.checked : el.value;
  setByBinding(el.dataset.bind, value, el);
  const binding = el.dataset.bind;
  if (el.dataset.resetMuni) {
    if (binding === 'post.department') { S.post.municipality = ''; S.post.error = ''; }
    else if (binding === 'edit.department') { S.edit.municipality = ''; S.edit.error = ''; }
    else if (binding === 'reg.dept') { S.reg.muni = ''; S.reg.error = ''; }
    render();
    return;
  }
  if (el.tagName === 'SELECT') render();
}
function onKeyDown(e) {
  if (e.key !== 'Enter') return;
  const el = e.target;
  if (!el || !el.dataset) return;
  const binding = el.dataset.bind || '';
  if (el.id === 'chat-input') {
    e.preventDefault();
    sendChatText(S.chatDraft);
  } else if (binding === 'helpDraft' || binding === 'suggestionDraft') {
    e.preventDefault();
    const kind = binding === 'suggestionDraft' ? 2 : 1;
    const text = String(kind === 2 ? S.suggestionDraft : S.helpDraft).trim();
    if (!text) return;
    if (kind === 2) { S.suggestionMessages.push({ from: 'me', text: text, at: Date.now() }); S.suggestionDraft = ''; }
    else { S.helpMessages.push({ from: 'me', text: text, at: Date.now() }); S.helpDraft = ''; }
    render();
  } else if (binding === 'startCode') {
    e.preventDefault();
    handleAction('start-service-confirm', el);
  } else if (binding === 'login.password') {
    e.preventDefault();
    submitLogin();
  }
}

function onClick(e) {
  const demoBtn = e.target.closest ? e.target.closest('[data-demo-action]') : null;
  if (demoBtn) {
    handleDemo(demoBtn.dataset.demoAction);
    return;
  }
  const el = e.target.closest ? e.target.closest('[data-action]') : null;
  if (!el) return;
  const action = el.dataset.action;
  if (action === 'overlay-dismiss' && e.target !== el) return;
  handleAction(action, el);
}

/* --------------------------------- DEMO ----------------------------------- */
function handleDemo(actionName) {
  if (actionName === 'login-client' || actionName === 'login-pro') {
    if (_splashTimer) { clearTimeout(_splashTimer); _splashTimer = null; }
    const id = actionName === 'login-client' ? 'u-client' : 'u-pro';
    const user = S.db.users[id];
    if (!user) return;
    loginAsUser(user);
    return;
  }
  if (actionName === 'session-replaced') {
    if (!S.session) {
      toast('Inicia sesión primero');
      return;
    }
    if (_splashTimer) { clearTimeout(_splashTimer); _splashTimer = null; }
    expireSessionLocally();
    return;
  }
  if (actionName === 'reset') {
    if (_splashTimer) { clearTimeout(_splashTimer); _splashTimer = null; }
    try { localStorage.removeItem('bues_proto_v1'); } catch (err) { /* sin almacenamiento */ }
    S.db = seedDB();
    S.session = null;
    S.route = 'login';
    S.params = {};
    S.tab = 'inicio';
    S.overlay = null;
    S.login = defaultLogin();
    S.reg = defaultReg();
    S.rec = defaultRec();
    S.edit = defaultEdit(null);
    S.pwd = defaultPwd();
    S.post = defaultPost();
    S.offer = { proId: '', budget: '', error: '' };
    S.chatDraft = '';
    S.startCode = '';
    S.helpMessages = [];
    S.suggestionMessages = [];
    S.helpDraft = '';
    S.suggestionDraft = '';
    S.supportTab = 0;
    S.manualOpen = -1;
    S.backTab = 'inicio';
    S.chatBack = null;
    S.proCategory = '';
    saveState();
    render();
    renderOverlay();
    toast('Demo reiniciada');
  }
}

window.DEMO = {
  useAccount: function (userId) {
    const user = S.db.users[userId];
    if (!user) return false;
    if (_splashTimer) { clearTimeout(_splashTimer); _splashTimer = null; }
    loginAsUser(user);
    return true;
  },
  reset: function () { handleDemo('reset'); },
  expelSession: function () {
    if (!S.session) return false;
    expireSessionLocally();
    return true;
  },
  state: function () { return S; }
};

/* ---------------------------------- Init ---------------------------------- */
function initApp() {
  S.route = 'splash';
  render();
  renderOverlay();
  document.addEventListener('click', onClick);
  document.addEventListener('input', onInput);
  document.addEventListener('change', onChange);
  document.addEventListener('keydown', onKeyDown);
  _splashTimer = setTimeout(function () {
    _splashTimer = null;
    if (S.route !== 'splash') return;
    if (S.session) {
      S.tab = 'inicio';
      S.route = 'main';
    } else {
      S.route = 'login';
    }
    render();
  }, 1500);
}

initApp();
