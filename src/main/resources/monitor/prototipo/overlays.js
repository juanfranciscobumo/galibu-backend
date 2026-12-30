/* ============================================================================
 * Bues App · Prototipo interactivo — Hojas, diálogos y alertas
 * Cada overlay se describe en S.overlay ({ type, ... }) y se dibuja en #overlay.
 * Textos tomados de ChatAndPaymentsScreen.kt, ClientDashboardScreen.kt,
 * ProfessionalDashboardScreen.kt, GalibuRatingSheet.kt y ProfileOverviewContent.kt.
 * ========================================================================== */
'use strict';

function sheetWrap(inner, cls) {
  return `<div class="backdrop sheet-backdrop" data-action="overlay-dismiss">
    <div class="sheet${cls ? ' ' + cls : ''}" role="dialog">
      <div class="sheet-handle"></div>
      ${inner}
    </div>
  </div>`;
}
function dialogWrap(inner) {
  return `<div class="backdrop dialog-backdrop" data-action="overlay-dismiss">
    <div class="dialog" role="alertdialog">${inner}</div>
  </div>`;
}

function alertDialog(o) {
  const iconInfo = o.type === 'WARNING'
    ? { ic: 'alert', bg: 'var(--amber-tint)', fg: 'var(--orange-dark)' }
    : (o.type === 'ERROR'
      ? { ic: 'trash', bg: 'var(--red-tint)', fg: 'var(--red)' }
      : { ic: 'info', bg: 'var(--blue-tint)', fg: 'var(--blue)' });
  return dialogWrap(`
    <div class="dialog-icon" style="background:${iconInfo.bg};color:${iconInfo.fg}">${icon(o.icon || iconInfo.ic, 22)}</div>
    <h2 class="dialog-title">${esc(o.title)}</h2>
    <p class="dialog-msg">${esc(o.message)}</p>
    <div class="dialog-actions">
      <button class="btn btn-outline-gray" data-action="overlay-close">${esc(o.dismissText || 'Cancelar')}</button>
      <button class="btn ${o.confirmClass || 'btn-blue'}" data-action="${o.confirmAction}">${esc(o.confirmText || 'Aceptar')}</button>
    </div>`);
}

function renderOverlayHtml() {
  const ov = S.overlay;
  if (!ov) return '';
  const user = me();
  const role = myRole();

  switch (ov.type) {
    /* ----------------------------- Fuente de foto ------------------------- */
    case 'photo-source': {
      const forCtx = ov.for || 'post';
      const photoTitle = forCtx === 'post' ? 'Agregar foto de la solicitud' : 'Adjuntar foto';
      return sheetWrap(`
        <h2 class="sheet-title">${photoTitle}</h2>
        <p class="sheet-sub">Elige de dónde deseas obtener la foto:</p>
        <div class="stack gap-8">
          <button class="option-row" data-action="photo-pick" data-source="gallery" data-for="${esc(forCtx)}">
            <span class="icon-circle ic-blue">${icon('image', 20)}</span>
            <span class="grow"><b style="display:block;font-size:14px;color:var(--dark)">Galería</b><span class="opt-sub">Selecciona una foto de tus archivos</span></span>
          </button>
          <button class="option-row" data-action="photo-pick" data-source="camera" data-for="${esc(forCtx)}">
            <span class="icon-circle ic-blue">${icon('camera', 20)}</span>
            <span class="grow"><b style="display:block;font-size:14px;color:var(--dark)">Cámara</b><span class="opt-sub">Captura una nueva foto con tu cámara</span></span>
          </button>
        </div>
        <div style="height:10px"></div>`);
    }
    /* --------------------------- Categoría solicitud ---------------------- */
    case 'post-category': {
      const opts = CATEGORIES.concat(S.post.customCats || []);
      return sheetWrap(`
        <h2 class="sheet-title">Categoría</h2>
        <p class="sheet-sub">Selecciona la categoría de tu solicitud</p>
        <div class="stack gap-8">
          ${opts.map(c => `
            <button class="option-row ${S.post.category === c ? 'selected' : ''}" data-action="overlay-pick-cat" data-cat="${esc(c)}">
              <span class="grow" style="font-weight:700;color:var(--dark);font-size:14px">${esc(c)}</span>
              ${S.post.category === c ? icon('check', 18) : ''}
            </button>`).join('')}
          <button class="option-row" data-action="open-new-category" style="border-style:dashed">
            <span class="icon-circle ic-blue">${icon('plus', 20)}</span>
            <span class="grow"><b style="display:block;font-size:14px;color:var(--dark)">Otro +</b><span class="opt-sub">Agregar una categoría diferente</span></span>
          </button>
        </div>
        <div style="height:10px"></div>`);
    }
    case 'new-category': {
      return sheetWrap(`
        <h2 class="sheet-title">Agregar categoría</h2>
        <p class="sheet-sub">Escribe la categoría que necesitas para esta solicitud.</p>
        <div class="field">
          <label class="field-label" for="new-cat">Nueva categoría</label>
          <input id="new-cat" class="input" placeholder="Ej: Reparación de electrodomésticos" data-bind="post.customCat" value="${esc(S.post.customCat)}">
        </div>
        ${S.post.customCatError ? `<div class="form-error">${esc(S.post.customCatError)}</div>` : ''}
        <div class="row gap-8" style="margin-top:6px">
          <button class="btn btn-outline-gray grow" data-action="open-post-category">Cancelar</button>
          <button class="btn btn-blue grow" data-action="post-cat-add">Agregar</button>
        </div>
        <div style="height:8px"></div>`);
    }
    case 'new-specialty': {
      return sheetWrap(`
        <h2 class="sheet-title">Nueva Especialidad</h2>
        <p class="sheet-sub">Escribe el nombre de la especialidad que quieres agregar a tu perfil.</p>
        <div class="field">
          <label class="field-label" for="new-spec">Especialidad</label>
          <input id="new-spec" class="input" placeholder="Ej: Reparación de electrodomésticos" data-bind="reg.customSpecDraft" value="${esc(S.reg.customSpecDraft || '')}">
        </div>
        ${S.reg.customSpecError ? `<div class="form-error">${esc(S.reg.customSpecError)}</div>` : ''}
        <div class="row gap-8" style="margin-top:6px">
          <button class="btn btn-outline-gray grow" data-action="overlay-close">Cancelar</button>
          <button class="btn btn-blue grow" data-action="reg-spec-add">Agregar</button>
        </div>
        <div style="height:8px"></div>`);
    }
    /* ---------------------- Solicitar servicio directo -------------------- */
    case 'direct-offer': {
      const pro = getUser(ov.proId);
      if (!pro) return '';
      const OF = S.offer || { budget: '', error: '' };
      return sheetWrap(`
        <h2 class="sheet-title" style="font-size:20px">Solicitar servicio</h2>
        <p class="sheet-sub">Solicitud para ${esc(pro.name)}</p>
        <div class="field">
          <label class="field-label" for="offer-budget">Presupuesto de referencia (opcional)</label>
          <div class="input-prefix">
            <span>$ </span>
            <input id="offer-budget" inputmode="numeric" placeholder="Ej: 80000 por el servicio" data-bind="offer.budget" value="${esc(OF.budget)}">
          </div>
          ${OF.error
            ? `<div class="field-error">${esc(OF.error)}</div>`
            : `<div class="field-help">Es solo una base; el precio real se acuerda por el chat.</div>`}
        </div>
        <button class="btn btn-green" style="min-height:50px" data-action="offer-submit" data-pro="${esc(pro.id)}">Solicitar servicio</button>
        <div style="height:10px"></div>`);
    }
    /* ------------------------- Filtro de profesionales -------------------- */
    case 'pro-filter': {
      const on = S.proCategory || '';
      return sheetWrap(`
        <h2 class="sheet-title">Categoría</h2>
        <p class="sheet-sub">Filtra los profesionales por especialidad</p>
        <div class="stack gap-8">
          <button class="option-row ${on === '' ? 'selected' : ''}" data-action="overlay-pick-filter" data-cat="">
            <span class="grow" style="font-weight:700;color:var(--dark);font-size:14px">Todas las categorías</span>
            ${on === '' ? icon('check', 18) : ''}
          </button>
          ${CATEGORIES.map(c => `
            <button class="option-row ${on === c ? 'selected' : ''}" data-action="overlay-pick-filter" data-cat="${esc(c)}">
              <span class="grow" style="font-weight:700;color:var(--dark);font-size:14px">${esc(c)}</span>
              ${on === c ? icon('check', 18) : ''}
            </button>`).join('')}
        </div>
        <div style="height:10px"></div>`);
    }
    /* ----------------------- Calificaciones y reseñas --------------------- */
    case 'ratings-sheet': {
      let targetId = ov.proId || null;
      let targetName = '';
      if (!targetId && ov.jobId) {
        const j = getJob(ov.jobId);
        if (j) {
          const isMeClient = j.clientId === (user && user.id);
          if (ov.forClient) {
            targetId = j.clientId;
            targetName = j.clientName || '';
          } else if (!isMeClient && j.clientId) {
            targetId = j.clientId;
            targetName = j.clientName || '';
          } else {
            targetId = j.professionalId;
            targetName = j.professionalName || '';
          }
        }
      }
      const person = targetId ? getUser(targetId) : null;
      targetName = targetName || (person && person.name) || 'Usuario';
      const rows = targetId ? ratingsFor(targetId) : [];
      return sheetWrap(`
        <div class="row" style="gap:10px;margin-bottom:12px">
          <button class="btn-icon bg-white" data-action="overlay-close" style="border:1px solid var(--border)" aria-label="Volver">${icon('arrowLeft', 22)}</button>
          <div class="grow">
            <div style="font-size:18px;font-weight:800;color:var(--dark)">Calificaciones y reseñas</div>
            <div style="font-size:13px;color:var(--gray)">${esc(targetName)}</div>
          </div>
        </div>
        ${rows.length ? rows.map(r => `
          <div class="card" style="background:var(--bg);padding:12px;margin-bottom:10px">
            <div class="row-between">
              <span class="stars">${'★'.repeat(Math.max(0, Math.min(5, Math.round(r.stars))))}<span style="color:#CBD5E1">${'★'.repeat(5 - Math.max(0, Math.min(5, Math.round(r.stars))))}</span></span>
              <span style="font-size:11px;color:var(--gray)">${formatDate(r.createdAt)}</span>
            </div>
            ${r.review ? `<div style="font-size:13px;color:var(--dark);margin-top:6px;line-height:1.4">"${esc(r.review)}"</div>` : ''}
            <div class="rating-job" style="margin-top:4px">${esc(r.authorName)}${r.jobTitle ? ' · ' + esc(r.jobTitle) : ''}</div>
          </div>`).join('') : `<p style="font-size:14px;color:var(--gray);margin:4px 0 18px">Aún no tiene reseñas.</p>`}
        <div style="height:6px"></div>`);
    }
    /* --------------------------- Calificar servicio ----------------------- */
    case 'rating': {
      const job = getJob(ov.jobId);
      if (!job) return '';
      const isClient = ov.role === 'client';
      const targetName = isClient ? (job.professionalName || 'Profesional') : (job.clientName || 'Cliente');
      const title = isClient ? 'Calificar al profesional' : 'Calificar al cliente';
      const targetText = isClient ? `el profesional ${targetName}` : `el cliente ${targetName}`;
      const stars = ov.stars || 0;
      return sheetWrap(`
        <h2 class="sheet-title">${title}</h2>
        <p class="sheet-sub">Comparte tu experiencia con ${esc(targetText)}.</p>
        <div class="star-picker">
          ${[1, 2, 3, 4, 5].map(n => `<button class="${n <= stars ? 'on' : ''}" data-action="rate-star" data-n="${n}" aria-label="Estrella ${n}">${starSvg(34, n <= stars)}</button>`).join('')}
        </div>
        ${ov.error ? `<div class="form-error" style="margin-bottom:10px">${esc(ov.error)}</div>` : ''}
        <div class="field">
          <label class="field-label" for="rate-comment">Comentario (opcional)</label>
          <textarea id="rate-comment" class="input" data-bind="rating.comment" style="min-height:84px">${esc(ov.comment || '')}</textarea>
        </div>
        <button class="btn btn-blue" style="min-height:46px" data-action="rate-submit">Finalizar y calificar servicio</button>
        <div style="height:6px"></div>`);
    }
    /* ---------------------------- Iniciar servicio ------------------------ */
    case 'start-service': {
      const job = getJob(ov.jobId);
      if (!job) return '';
      return dialogWrap(`
        <div class="dialog-icon" style="background:var(--blue-tint);color:var(--blue)">${icon('shield', 22)}</div>
        <h2 class="dialog-title">Iniciar servicio</h2>
        <p class="dialog-msg">Ingresa el código de verificación de 6 dígitos que el cliente te compartió.</p>
        <input class="input" inputmode="numeric" maxlength="6" placeholder="000000" data-bind="startCode" value="${esc(S.startCode || '')}"
          style="text-align:center;font-size:22px;letter-spacing:6px;font-weight:800;margin-bottom:${ov.error ? '8px' : '16px'};${ov.error ? 'border-color:var(--red)' : ''}">
        ${ov.error ? `<div class="form-error" style="margin-bottom:12px">${esc(ov.error)}</div>` : ''}
        <div class="dialog-actions">
          <button class="btn btn-outline-gray" data-action="overlay-close">Cancelar</button>
          <button class="btn btn-green" data-action="start-service-confirm">Iniciar servicio</button>
        </div>`);
    }
    /* --------------------- Finalizar servicio (profesional) --------------- */
    case 'finish-pro': {
      const job = getJob(ov.jobId);
      if (!job) return '';
      return sheetWrap(`
        <h2 class="sheet-title" style="font-size:19px">Finalizar Servicio</h2>
        <p class="sheet-sub" style="color:var(--dark);font-size:13.5px">¿Estás seguro de que has completado el servicio de ${esc(job.title || job.category || 'labor técnica')}?</p>
        <p class="sheet-sub">Al finalizar, el trabajo quedará como completado y podrás calificar al cliente. Recuerda que el pago se acuerda directamente con el cliente (efectivo, Nequi o transferencia).</p>
        <div class="row gap-8" style="margin-top:8px">
          <button class="btn btn-outline-gray grow" data-action="overlay-close">Cancelar</button>
          <button class="btn btn-green grow" data-action="finish-pro-confirm">Confirmar y Terminar</button>
        </div>
        <div style="height:8px"></div>`);
    }
    /* ------------------------------- Alertas ------------------------------ */
    case 'hire-confirm': {
      const job = getJob(ov.jobId);
      const proName = (job && job.professionalName) || 'este profesional';
      return alertDialog({
        title: 'Contratar profesional', type: 'INFO', icon: 'check',
        message: `¿Deseas contratar a ${proName}? Se cerrarán las demás postulaciones de esta solicitud.`,
        confirmText: 'Contratar profesional', confirmClass: 'btn-blue', confirmAction: 'hire-confirm-yes',
        dismissText: 'Cancelar'
      });
    }
    case 'cancel-job-confirm':
      return alertDialog({
        title: 'Cancelar solicitud', type: 'WARNING',
        message: '¿Deseas cancelar esta solicitud? Se cerrará la conversación y, si tiene postulaciones activas, también se cancelarán y se notificará a los profesionales.',
        confirmText: 'Sí, cancelar', confirmClass: 'btn-red', confirmAction: 'cancel-job-yes',
        dismissText: 'No, mantener'
      });
    case 'reject-pro-confirm': {
      const job = getJob(ov.jobId);
      const proName = (job && job.professionalName) || 'este profesional';
      return alertDialog({
        title: 'Rechazar profesional', type: 'WARNING', icon: 'close',
        message: `¿Deseas rechazar la postulación de ${proName}? Su conversación se cerrará (el historial queda visible) y tu solicitud seguirá abierta para otros profesionales.`,
        confirmText: 'Rechazar', confirmClass: 'btn-red', confirmAction: 'reject-pro-yes',
        dismissText: 'Cancelar'
      });
    }
    case 'reject-consult-confirm':
      return alertDialog({
        title: 'Rechazar solicitud', type: 'WARNING', icon: 'close',
        message: '¿Deseas rechazar esta consulta? La conversación se cerrará y el cliente será notificado.',
        confirmText: 'Rechazar', confirmClass: 'btn-red', confirmAction: 'reject-consult-yes',
        dismissText: 'Cancelar'
      });
    case 'logout-confirm':
      return alertDialog({
        title: '¿Cerrar Sesión?', type: 'WARNING', icon: 'logout',
        message: '¿Estás seguro de que deseas cerrar tu sesión en Bues App?',
        confirmText: 'Cerrar sesión', confirmClass: 'btn-red', confirmAction: 'logout-yes',
        dismissText: 'Cancelar'
      });
    case 'delete-account-confirm': {
      const isPro = role === 'professional';
      const msg = isPro
        ? 'Tu cuenta se desactivará durante 30 días. Si vuelves a iniciar sesión con tu correo y contraseña dentro de ese plazo, se reactivará y conservarás tu historial, calificaciones, saldo y plan. Si no lo haces, eliminaremos tus datos personales y fotos; el historial de servicios compartido se conservará de forma anónima para la otra persona. ¿Deseas continuar?'
        : 'Tu cuenta se desactivará durante 30 días. Si vuelves a iniciar sesión con tu correo y contraseña dentro de ese plazo, se reactivará y conservarás tu historial, calificaciones y saldo. Si no lo haces, eliminaremos tus datos personales y fotos; el historial de servicios compartido se conservará de forma anónima para la otra persona. ¿Deseas continuar?';
      return alertDialog({
        title: '¿Eliminar tu Cuenta de Bues App?', type: 'ERROR',
        message: msg,
        confirmText: 'Eliminar', confirmClass: 'btn-red', confirmAction: 'delete-account-yes',
        dismissText: 'Cancelar'
      });
    }
    case 'switch-role-confirm': {
      const toClient = ov.target === 'client';
      return alertDialog({
        title: 'Cambiar de modo', type: 'INFO', icon: 'swap',
        message: toClient
          ? 'Al cambiar a modo cliente, dejarás de ver las solicitudes de profesionales y no podrás postularte a servicios. ¿Deseas continuar?'
          : 'Al cambiar a modo profesional, dejarás de ver las solicitudes de clientes y no podrás contratar servicios. ¿Deseas continuar?',
        confirmText: 'Confirmar', confirmClass: 'btn-blue', confirmAction: 'switch-role-yes',
        dismissText: 'Cancelar'
      });
    }
    /* -------------------------- Hoja Bues Pro / Bold ---------------------- */
    case 'plan-sheet': {
      const sub = getSub(user.id);
      const planActive = !!(sub && sub.planActive);
      const selected = ov.selectedPlan || 'MONTHLY';
      const monthly = (sub && sub.monthlyPrice) || 29900;
      const yearly = (sub && sub.yearlyPrice) || 299000;
      return sheetWrap(`
        <div class="row" style="gap:12px;margin-bottom:14px">
          <span class="icon-circle ic-blue" style="width:42px;height:42px">${icon('star', 22)}</span>
          <div class="grow">
            <div style="font-size:20px;font-weight:800;color:var(--dark)">Bues Pro</div>
            <div style="font-size:12px;color:var(--gray)">${planActive ? 'Tu plan está activo' : 'Suscripción del profesional'}</div>
          </div>
          <button class="btn-icon" data-action="overlay-close" aria-label="Cerrar">${icon('close', 22)}</button>
        </div>
        <p style="font-size:12px;color:var(--gray);line-height:1.45;margin:0 0 16px">Tus primeros 3 servicios son gratis. Después, activa Bues Pro para seguir tomando trabajos. El cliente nunca paga por usar la app.</p>
        <div style="font-size:14px;font-weight:800;color:var(--dark);margin-bottom:8px">Elige tu plan</div>
        <div class="stack gap-8" style="margin-bottom:14px">
          <button class="option-row ${selected === 'MONTHLY' ? 'selected' : ''}" data-action="plan-select" data-plan="MONTHLY">
            <span class="grow">
              <b style="display:block;font-size:14px;color:var(--dark)">Mensual</b>
              <span class="opt-sub">Renueva cada mes</span>
              <span style="display:block;font-size:15px;font-weight:800;color:var(--blue);margin-top:4px">$${fmtCO(monthly)} COP</span>
            </span>
            ${selected === 'MONTHLY' ? icon('check', 20) : ''}
          </button>
          <button class="option-row ${selected === 'YEARLY' ? 'selected' : ''}" data-action="plan-select" data-plan="YEARLY">
            <span class="grow">
              <b style="display:block;font-size:14px;color:var(--dark)">Anual</b>
              <span class="opt-sub">Ahorra 2 meses</span>
              <span style="display:block;font-size:15px;font-weight:800;color:var(--blue);margin-top:4px">$${fmtCO(yearly)} COP</span>
            </span>
            ${selected === 'YEARLY' ? icon('check', 20) : ''}
          </button>
        </div>
        <button class="btn btn-blue" style="min-height:46px" data-action="plan-checkout">${planActive ? 'Renovar con Bold' : 'Activar con Bold'}</button>
        <p class="center" style="font-size:11.5px;color:var(--gray);line-height:1.4;margin:10px 0 12px">El pago se procesa en la pasarela segura de Bold (tarjeta, PSE, Nequi o Botón Bancolombia).</p>
        <button class="btn btn-ghost" data-action="overlay-close">Volver</button>
        <div style="height:6px"></div>`);
    }
    /* ------------------------- Selector cuenta Google --------------------- */
    case 'google-picker': {
      const list = Object.values(S.db.users).filter(u => u.email && (u.role === 'CLIENT' || u.role === 'PROFESSIONAL' || u.role === 'BOTH'));
      return sheetWrap(`
        <div class="row" style="gap:10px;margin-bottom:6px">
          <span class="icon-circle ic-blue">${icon('person', 20)}</span>
          <div>
            <h2 class="sheet-title" style="margin:0">Elige una cuenta</h2>
            <p style="font-size:12px;color:var(--gray);margin:2px 0 0">para continuar en Bues App</p>
          </div>
        </div>
        <p class="sheet-sub" style="margin-top:8px">Simulación local de Google Sign-In: elige una cuenta demo.</p>
        <div class="stack gap-8">
          ${list.map(u => `
            <button class="option-row" data-action="google-pick" data-user="${esc(u.id)}" data-mode="${esc(ov.mode || 'login')}">
              ${avatarHtml(u, 38)}
              <span class="grow" style="text-align:left">
                <b style="display:block;font-size:14px;color:var(--dark)">${esc(u.name)}</b>
                <span class="opt-sub">${esc(u.email)}</span>
              </span>
            </button>`).join('')}
        </div>
        <div style="height:10px"></div>`);
    }
    case 'terms': {
      return alertDialog({
        title: 'Términos y Condiciones', type: 'INFO', icon: 'doc',
        message: 'Al continuar aceptas los Términos y Condiciones y la Política de Privacidad de Bues App. En la app real este enlace abre el documento en el navegador.',
        confirmText: 'Entendido', confirmClass: 'btn-blue', confirmAction: 'overlay-close',
        dismissText: 'Cerrar'
      });
    }
    /* Aviso informativo de una sola acción (equivalente a GalibuAlertDialog). */
    case 'alert': {
      const t = ov.kind === 'error' ? 'ERROR' : (ov.kind === 'warning' ? 'WARNING' : 'INFO');
      const iconInfo = t === 'WARNING'
        ? { ic: 'alert', bg: 'var(--amber-tint)', fg: 'var(--orange-dark)' }
        : (t === 'ERROR'
          ? { ic: 'alert', bg: 'var(--red-tint)', fg: 'var(--red)' }
          : { ic: 'info', bg: 'var(--blue-tint)', fg: 'var(--blue)' });
      return dialogWrap(`
        <div class="dialog-icon" style="background:${iconInfo.bg};color:${iconInfo.fg}">${icon(iconInfo.ic, 22)}</div>
        <h2 class="dialog-title">${esc(ov.title || 'Aviso')}</h2>
        <p class="dialog-msg">${esc(ov.message || '')}</p>
        <div class="dialog-actions" style="justify-content:center">
          <button class="btn btn-blue" style="min-width:140px" data-action="overlay-close">${esc(ov.confirmText || 'Aceptar')}</button>
        </div>`);
    }
    default:
      return '';
  }
}
