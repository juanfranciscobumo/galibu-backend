/* ============================================================================
 * Bues App · Prototipo interactivo — Splash, login, registro y recuperación
 * Textos tomados de MainActivity.kt, AuthScreens.kt y PasswordRecoveryScreen.kt
 * ========================================================================== */
'use strict';

const GOOGLE_G = '<svg width="20" height="20" viewBox="0 0 48 48" aria-hidden="true"><path fill="#FFC107" d="M43.6 20.5H42V20H24v8h11.3C33.7 32.7 29.3 36 24 36c-6.6 0-12-5.4-12-12s5.4-12 12-12c3.1 0 5.9 1.2 8 3.1l5.7-5.7C34.1 6.1 29.3 4 24 4 12.9 4 4 12.9 4 24s8.9 20 20 20 20-8.9 20-20c0-1.2-.1-2.3-.4-3.5z"/><path fill="#FF3D00" d="m6.3 14.7 6.6 4.8C14.7 15.1 19 12 24 12c3.1 0 5.9 1.2 8 3.1l5.7-5.7C34.1 6.1 29.3 4 24 4 16.3 4 9.7 8.3 6.3 14.7z"/><path fill="#4CAF50" d="M24 44c5.2 0 9.9-2 13.4-5.2l-6.2-5.2C29.2 35.1 26.7 36 24 36c-5.3 0-9.7-3.3-11.3-8l-6.5 5C9.6 39.6 16.2 44 24 44z"/><path fill="#1976D2" d="M43.6 20.5H42V20H24v8h11.3c-.8 2.2-2.2 4.1-4.1 5.5l6.2 5.2C41 34.9 44 30 44 24c0-1.2-.1-2.3-.4-3.5z"/></svg>';

function renderSplash() {
  return `
  <div class="splash">
    <img class="splash-logo" src="assets/logo.png" alt="Logo Bues App">
    <div class="splash-title">Bues App</div>
    <div class="splash-tag">
      <div class="l1">Servicios que conectan,</div>
      <div class="l2">soluciones que llegan.</div>
    </div>
  </div>`;
}

/* ---------------------------------- Login --------------------------------- */
function renderLogin() {
  const L = S.login;
  return `
  <div class="view auth">
    <div class="view-body auth-body" style="padding-top:14px">
      <img class="auth-logo" src="assets/logo.png" alt="Bues App Logo">
      <div class="auth-tag">
        <div class="l1">Servicios que conectan,</div>
        <div class="l2">soluciones que llegan.</div>
      </div>
      <div style="height:24px"></div>
      <button class="google-btn" data-action="google-login" ${L.loading ? 'disabled' : ''}>
        ${GOOGLE_G}<span>Continuar con Google</span>
      </button>
      <div class="divider">o con tu correo</div>
      <div class="field">
        <label class="field-label" for="login-email">Correo electrónico</label>
        <input id="login-email" class="input" type="email" inputmode="email" autocomplete="off"
          placeholder="correo@ejemplo.com" data-bind="login.email" value="${esc(L.email)}">
      </div>
      <div class="field">
        <label class="field-label" for="login-pass">Contraseña</label>
        <div class="input-wrap">
          <input id="login-pass" class="input" type="${L.visible ? 'text' : 'password'}"
            placeholder="Ingresa tu contraseña" data-bind="login.password" value="${esc(L.password)}">
          <button class="input-eye" type="button" data-action="login-toggle-pass" aria-label="Mostrar u ocultar contraseña">
            ${icon(L.visible ? 'eyeOff' : 'eye', 20)}
          </button>
        </div>
      </div>
      <div class="row" style="justify-content:flex-end;margin:-4px 0 14px">
        <button class="btn-link" data-action="go-recovery">¿Olvidaste tu contraseña?</button>
      </div>
      ${L.error ? `<div class="form-error">${esc(L.error)}</div>` : ''}
      <button class="btn btn-blue" data-action="login-submit" ${L.loading ? 'disabled' : ''}>
        ${L.loading ? 'Verificando credenciales...' : 'Iniciar sesión'}
      </button>
      <div class="auth-alt">¿No tienes cuenta? <button class="btn-link" data-action="go-register">Regístrate gratis</button></div>
    </div>
  </div>`;
}

/* -------------------------------- Registro -------------------------------- */
function regSubtitle() {
  const step = S.reg.step;
  switch (step) {
    case 1: return 'Foto y datos · Paso 1 de 4';
    case 2: return 'Datos de tu perfil · Paso 2 de 4';
    case 3: return 'Ubicación · Paso 3 de 4';
    case 4: return 'Contraseña · Paso 4 de 4';
    default: return 'Paso ' + step + ' de 4';
  }
}
function regHeader() {
  const step = S.reg.step;
  let bar = '';
  for (let i = 1; i <= 4; i++) bar += `<span class="${i <= step ? 'on' : ''}"></span>`;
  return `
    <div class="row" style="padding:10px 16px 0;gap:8px">
      <button class="btn-icon" data-action="reg-back" aria-label="Atrás">${icon('arrowLeft', 22)}</button>
      <div class="grow">
        <div style="font-size:20px;font-weight:800;color:var(--dark);line-height:1.2">Crear cuenta</div>
        <div style="font-size:12px;color:var(--gray);margin-top:1px">${regSubtitle()}</div>
      </div>
      <img src="assets/logo.png" alt="Logo Bues App" style="width:30px;height:30px;object-fit:contain">
    </div>
    <div class="step-bar" style="padding:0 16px 4px">${bar}</div>`;
}

function renderRegister() {
  const R = S.reg;
  let body = '';
  if (R.step === 1) {
    const photo = R.photo
      ? `<div class="row gap-12"><div class="avatar avatar-ring" style="width:84px;height:84px;font-size:28px">${avatarHtml(R.name || 'Tú', 84).replace(/^<span[^>]*>|<\/span>$/g, '')}</div>
           <button class="btn btn-outline-gray btn-sm" data-action="reg-pick-photo">Cambiar foto</button></div>`
      : `<div class="upload-box" data-action="reg-pick-photo">${icon('camera', 26)}<span>Toca para agregar tu foto de perfil</span></div>`;
    body = `
      <h2 class="step-title">Foto y datos básicos</h2>
      <p class="step-sub">Sube una foto y completa tus datos básicos</p>
      <button class="google-btn" style="height:48px;border-radius:16px;margin-bottom:10px" data-action="reg-google">
        ${GOOGLE_G}<span>Continuar con Google</span>
      </button>
      <div class="center small muted" style="margin-bottom:16px">o completa tus datos manualmente</div>
      <div class="field">
        <span class="field-label">Foto de perfil <span class="req">*</span></span>
        ${photo}
      </div>
      <div class="field">
        <label class="field-label" for="reg-name">Nombre completo <span class="req">*</span></label>
        <input id="reg-name" class="input" placeholder="Tu nombre completo" data-bind="reg.name" value="${esc(R.name)}">
      </div>
      <div class="field">
        <label class="field-label" for="reg-email">Correo electrónico <span class="req">*</span></label>
        <input id="reg-email" class="input" type="email" placeholder="correo@ejemplo.com" data-bind="reg.email" value="${esc(R.email)}">
      </div>
      ${R.error ? `<div class="form-error">${esc(R.error)}</div>` : ''}
      <button class="btn btn-blue" style="margin-top:10px" data-action="reg-next">Continuar ${icon('chevronRight', 18)}</button>`;
  } else if (R.step === 2) {
    const roleCard = (value, ic, title, sub) => `
      <button class="role-card ${R.role === value ? 'selected' : ''}" data-action="reg-role" data-role="${value}">
        <span class="icon-circle ${R.role === value ? 'ic-blue' : 'ic-gray'}">${icon(ic, 20)}</span>
        <span class="grow"><span class="rc-title" style="display:block">${title}</span><span class="rc-sub" style="display:block">${sub}</span></span>
      </button>`;
    let proFields = '';
    if (R.role !== 'CLIENT') {
      const opts = CATEGORIES.concat(R.customSpecs, ['Otro +']);
      const chips = opts.map(c => {
        if (c === 'Otro +') return `<button class="chip chip-ice chip-filter" data-action="reg-custom-cat">+ Otro +</button>`;
        const on = R.specialties.includes(c);
        return `<button class="chip chip-filter ${on ? 'selected' : 'off'}" data-action="reg-toggle-cat" data-cat="${esc(c)}">${on ? icon('check', 11, 2.6) : ''}${esc(c)}</button>`;
      }).join('');
      const presets = ['20000', '30000', '40000', '50000', '60000'];
      const presetChips = presets.map(p => {
        const label = '$' + Number(p).toLocaleString('en-US');
        const sel = String(R.hourlyRate).replace(/\D/g, '') === p;
        return `<button class="chip chip-filter ${sel ? 'selected' : 'off'}" data-action="reg-preset" data-amount="${p}">${label}</button>`;
      }).join('');
      const workPhotos = R.workPhotos.map((p, i) => `
        <div class="photo-thumb">${icon('image', 24)}<button class="rm" data-action="reg-rm-work-photo" data-idx="${i}" aria-label="Quitar">✕</button></div>`).join('');
      proFields = `
        <div class="field" style="margin-top:16px">
          <span class="field-label">Categoría <span class="req">*</span></span>
          <div class="row" style="flex-wrap:wrap;gap:8px">${chips}</div>
        </div>
        <div class="field" style="margin-top:14px">
          <label class="field-label" for="reg-rate">Tarifa aproximada por hora (opcional)</label>
          <div class="input-prefix">
            <span>$</span>
            <input id="reg-rate" inputmode="numeric" placeholder="Ej: 35000" data-bind="reg.hourlyRate" value="${esc(R.hourlyRate)}">
            <span style="color:var(--gray);font-weight:500">/hora</span>
          </div>
          <div class="row" style="gap:6px;flex-wrap:wrap;margin-top:4px">${presetChips}</div>
          <div class="field-help">Esta tarifa es referencial. Puedes negociar en cada servicio. Es opcional: si la dejas vacía, no bloquea tu registro.</div>
        </div>
        <div class="field">
          <span class="field-label">Fotos de tus trabajos <span class="req">*</span>. Puedes elegir varias fotos.</span>
          <div class="row" style="gap:10px;flex-wrap:wrap;align-items:center">
            <button class="upload-box" style="width:84px;height:84px;padding:6px" data-action="reg-pick-work-photo">${icon('plus', 24)}<span>Foto</span></button>
            ${workPhotos}
          </div>
        </div>`;
    }
    body = `
      <h2 class="step-title">Datos de tu perfil</h2>
      <p class="step-sub">Elige cómo usarás Bues App y completa tus datos</p>
      <span class="field-label" style="display:block;margin-bottom:8px">¿Cómo vas a usar Bues App?</span>
      <div class="stack gap-8">
        ${roleCard('CLIENT', 'search', 'Buscar un profesional', 'Quiero contratar servicios')}
        ${roleCard('PROFESSIONAL', 'wrench', 'Ofrecer mis servicios', 'Quiero recibir solicitudes de trabajo')}
        ${roleCard('BOTH', 'swap', 'Ambas cosas', 'Contratar y ofrecer servicios')}
      </div>
      ${proFields}
      ${R.error ? `<div class="form-error" style="margin-top:14px">${esc(R.error)}</div>` : ''}
      <div class="row gap-8" style="margin-top:20px">
        <button class="btn btn-outline-gray" style="flex:0 0 38%" data-action="reg-prev">Atrás</button>
        <button class="btn btn-blue grow" data-action="reg-next">Continuar ${icon('chevronRight', 18)}</button>
      </div>`;
  } else if (R.step === 3) {
    const dept = DEPARTMENTS.find(d => d.name === R.dept);
    const munis = dept ? dept.municipalities : [];
    const deptOpts = `<option value="">Seleccionar</option>` + DEPARTMENTS.map(d =>
      `<option value="${esc(d.name)}" ${R.dept === d.name ? 'selected' : ''}>${esc(d.name)}</option>`).join('');
    const muniOpts = `<option value="">Seleccionar</option>` + munis.map(m =>
      `<option value="${esc(m)}" ${R.muni === m ? 'selected' : ''}>${esc(m)}</option>`).join('');
    body = `
      <h2 class="step-title">Ubícanos en el mapa</h2>
      <p class="step-sub">Detecta o escribe tu dirección, y selecciona departamento y municipio</p>
      <button class="btn btn-outline btn-sm" style="width:100%;margin-bottom:14px" data-action="reg-gps">${icon('gps', 17)} Usar mi ubicación actual</button>
      <div class="field">
        <label class="field-label" for="reg-address">Dirección de domicilio <span class="req">*</span></label>
        <input id="reg-address" class="input" placeholder="Calle 45 # 23-10" data-bind="reg.address" value="${esc(R.address)}">
      </div>
      <div class="field">
        <label class="field-label" for="reg-dept">Departamento <span class="req">*</span></label>
        <select id="reg-dept" class="input" data-bind="reg.dept" data-reset-muni="1">${deptOpts}</select>
      </div>
      <div class="field">
        <label class="field-label" for="reg-muni">Municipio <span class="req">*</span></label>
        <select id="reg-muni" class="input" data-bind="reg.muni" ${dept ? '' : 'disabled'}>${muniOpts}</select>
        ${dept ? '' : '<div class="field-help">Primero selecciona un departamento</div>'}
      </div>
      ${R.error ? `<div class="form-error">${esc(R.error)}</div>` : ''}
      <div class="row gap-8" style="margin-top:18px">
        <button class="btn btn-outline-gray" style="flex:0 0 38%" data-action="reg-prev">Atrás</button>
        <button class="btn btn-blue grow" data-action="reg-next">Continuar ${icon('chevronRight', 18)}</button>
      </div>`;
  } else {
    body = `
      <h2 class="step-title">Crea tus credenciales</h2>
      <p class="step-sub">Ingresa tu contraseña de acceso</p>
      <div class="field">
        <span class="field-label">Tu correo electrónico</span>
        <div class="input-prefix" style="background:var(--bg)">
          <span style="color:var(--gray)">${icon('doc', 18)}</span>
          <input value="${esc(R.email)}" readonly>
        </div>
      </div>
      <div class="field" style="margin-top:14px">
        <label class="field-label" for="reg-pass">Contraseña (mínimo 8 caracteres) <span class="req">*</span></label>
        <div class="input-wrap">
          <input id="reg-pass" class="input" type="${R.showPass ? 'text' : 'password'}" placeholder="Mínimo 8 caracteres"
            data-bind="reg.password" value="${esc(R.password)}">
          <button class="input-eye" type="button" data-action="reg-toggle-pass">${icon(R.showPass ? 'eyeOff' : 'eye', 20)}</button>
        </div>
      </div>
      <div class="field" style="margin-top:14px">
        <label class="field-label" for="reg-confirm">Confirmar contraseña <span class="req">*</span></label>
        <div class="input-wrap">
          <input id="reg-confirm" class="input" type="${R.showPass ? 'text' : 'password'}" placeholder="Repite tu contraseña"
            data-bind="reg.confirm" value="${esc(R.confirm || '')}">
          <button class="input-eye" type="button" data-action="reg-toggle-pass">${icon(R.showPass ? 'eyeOff' : 'eye', 20)}</button>
        </div>
      </div>
      <label class="terms-row">
        <input type="checkbox" data-bind="reg.terms" ${R.terms ? 'checked' : ''}>
        <span>Acepto los <button type="button" class="btn-link" data-action="open-terms">Términos y Condiciones</button></span>
      </label>
      ${R.error ? `<div class="form-error">${esc(R.error)}</div>` : ''}
      <button class="btn btn-blue" style="margin-top:8px" data-action="reg-submit">Registrarme</button>
      <div style="height:10px"></div>
      <button class="btn-link" style="display:block;margin:0 auto" data-action="reg-back">Atrás</button>`;
  }
  return `
  <div class="view auth">
    ${regHeader()}
    <div class="view-body auth-body" style="padding-top:8px">${body}</div>
  </div>`;
}

/* ---------------------------- Recuperar contraseña ------------------------- */
function renderRecovery() {
  const A = S.rec;
  const title = A.step === 3 ? 'Contraseña actualizada' : 'Recuperar contraseña';
  let body = '';
  if (A.step === 1) {
    body = `
      <p class="step-sub" style="margin-bottom:18px">Ingresa tu correo electrónico y te enviaremos un código de 6 dígitos para restablecer tu contraseña.</p>
      <div class="field">
        <input class="input" type="email" placeholder="Correo electrónico" data-bind="rec.email" value="${esc(A.email)}">
      </div>
      ${A.error ? `<div class="form-error">${esc(A.error)}</div>` : ''}
      <button class="btn btn-blue" data-action="rec-send">Enviar código</button>
      <p class="field-help" style="margin-top:14px">Si tu cuenta fue creada con Google, inicia sesión con el botón de Google: esas cuentas no reciben código por correo. La recuperación por correo aplica para cuentas con contraseña.</p>`;
  } else if (A.step === 2) {
    body = `
      <p class="step-sub" style="margin-bottom:16px">Enviamos un código de 6 dígitos a ${esc(A.email)}. Vence en 15 minutos. Ingrésalo y escribe tu nueva contraseña.</p>
      <div class="field">
        <input class="input" inputmode="numeric" maxlength="6" placeholder="Código de 6 dígitos" data-bind="rec.code" value="${esc(A.code)}">
      </div>
      ${A.sentCode ? `<div class="field-help" style="margin:-6px 0 12px;background:var(--blue-tint);border:1px solid #BFDBFE;color:#1D4ED8;border-radius:10px;padding:9px 11px">Sin correo real en el prototipo, este es tu código de demostración: <b style="letter-spacing:2px">${esc(A.sentCode)}</b></div>` : ''}
      <div class="field">
        <div class="input-wrap">
          <input class="input" type="${A.showPass ? 'text' : 'password'}" placeholder="Nueva contraseña (mínimo 8 caracteres)"
            data-bind="rec.newPass" value="${esc(A.newPass)}">
          <button class="input-eye" type="button" data-action="rec-toggle-pass">${icon(A.showPass ? 'eyeOff' : 'eye', 20)}</button>
        </div>
      </div>
      <div class="field">
        <input class="input" type="${A.showPass ? 'text' : 'password'}" placeholder="Confirmar nueva contraseña"
          data-bind="rec.confirm" value="${esc(A.confirm)}">
      </div>
      ${A.error ? `<div class="form-error">${esc(A.error)}</div>` : ''}
      <button class="btn btn-blue" data-action="rec-reset">Restablecer contraseña</button>
      <p class="field-help" style="margin-top:12px">¿No te llegó el código? Revisa tu carpeta de spam. Si tu cuenta es de Google, inicia sesión con Google: esas cuentas no reciben código por correo.</p>
      <div style="height:12px"></div>
      <button class="btn-link" style="display:block;margin:0 auto" data-action="rec-back-login">Volver a iniciar sesión</button>`;
  } else {
    body = `
      <div class="empty-state" style="padding-top:24px">
        <div class="empty-icon" style="background:var(--green-tint);color:var(--green)">${icon('check', 30, 2.6)}</div>
        <p class="empty-text" style="max-width:300px;font-size:13.5px;color:var(--dark)">Tu contraseña se actualizó correctamente. Ya puedes iniciar sesión con tu nueva contraseña.</p>
      </div>
      <button class="btn btn-blue" data-action="rec-back-login">Volver a iniciar sesión</button>`;
  }
  return `
  <div class="view auth">
    <div class="row" style="padding:10px 16px 0;gap:8px">
      <button class="btn-icon" data-action="rec-back-login" aria-label="Volver">${icon('arrowLeft', 22)}</button>
      <h1 class="topbar-title" style="font-size:21px">${title}</h1>
    </div>
    <div class="view-body auth-body" style="padding-top:14px">${body}</div>
  </div>`;
}
