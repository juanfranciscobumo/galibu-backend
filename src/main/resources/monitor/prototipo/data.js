/* ============================================================================
 * Bues App · Prototipo interactivo — Datos demo y utilidades
 * Réplica fiel del frontend Compose (Galibu-FE). Sin backend real:
 * todo el estado vive en memoria y se persiste en localStorage.
 * ========================================================================== */
'use strict';

const MIN = 60000;
const H = 3600000;
const D = 86400000;
const APP_VERSION = '1.0.264';
const MIN_SERVICE_BUDGET = 5417;
const SEED_TIME = Date.now();

const CATEGORIES = [
  'Plomería', 'Electricidad', 'Carpintería', 'Pintura',
  'Albañilería', 'Jardinería', 'Cerrajería', 'Fumigación'
];

const DEPARTMENTS = [
  { name: 'Antioquia', municipalities: ['Medellín', 'Envigado', 'Bello', 'Rionegro'] },
  { name: 'Bogotá D.C.', municipalities: ['Bogotá'] },
  { name: 'Valle del Cauca', municipalities: ['Cali', 'Palmira', 'Yumbo', 'Jamundí'] },
  { name: 'Atlántico', municipalities: ['Barranquilla', 'Soledad', 'Puerto Colombia'] },
  { name: 'Santander', municipalities: ['Bucaramanga', 'Floridablanca', 'Girón'] }
];

/* Paleta real (core/ui/theme/Color.kt) */
const C = {
  blue: '#0066FF',
  ice: '#E0E7FF',
  dark: '#0F172A',
  gray: '#64748B',
  bg: '#F8FAFC',
  card: '#FFFFFF',
  border: '#E2E8F0',
  green: '#16A34A',
  red: '#DC2626',
  amber: '#F59E0B',
  muted: '#F1F5F9',
  blueTint: '#EFF6FF',
  amberTint: '#FFFBEB',
  greenTint: '#DCFCE7',
  redTint: '#FEE2E2',
  orange: '#FF9800',
  orangeDark: '#D97706'
};

/* Colores y textos de estado compartidos (Entities.kt) */
const STATUS_COLORS = {
  OPEN: '#0066FF', ABIERTO: '#0066FF',
  NEGOTIATING: '#EAB308', NEGOCIANDO: '#EAB308',
  ASSIGNED: '#16A34A',
  ACCEPTED: '#16A34A', ACEPTADO: '#16A34A',
  IN_PROGRESS: '#16A34A', EN_PROGRESO: '#16A34A',
  COMPLETED: '#702080', COMPLETADO: '#702080',
  CANCELLED: '#BA1A1A', CANCELADO: '#BA1A1A',
  PENDING_RATING: '#F59E0B', PENDIENTE_CALIFICACION: '#F59E0B',
  PENDING: '#F59E0B', PENDIENTE: '#F59E0B'
};
const STATUS_TEXT = {
  OPEN: 'Abierto', ABIERTO: 'Abierto',
  NEGOTIATING: 'Negociando', NEGOCIANDO: 'Negociando',
  ACCEPTED: 'Aceptado', ACEPTADO: 'Aceptado',
  IN_PROGRESS: 'Aceptado', EN_PROGRESO: 'Aceptado',
  COMPLETED: 'Completado', COMPLETADO: 'Completado',
  CANCELLED: 'Cancelado', CANCELADO: 'Cancelado',
  PENDING_RATING: 'Por calificar', PENDIENTE_CALIFICACION: 'Por calificar',
  PENDING: 'Pendiente', PENDIENTE: 'Pendiente',
  ASSIGNED: 'Asignado'
};

function statusColor(status) {
  return STATUS_COLORS[String(status || '').toUpperCase()] || C.gray;
}
function statusText(status) {
  return STATUS_TEXT[String(status || '').toUpperCase()] || status || '';
}

/* Formateadores de precio: el front usa Locale.US (comas) en cliente/chat
 * y PriceUtils (es-CO, puntos) en las pantallas del profesional. */
function fmtUS(n) {
  return Math.round(Number(n) || 0).toLocaleString('en-US');
}
function fmtCO(n) {
  return Math.round(Number(n) || 0).toLocaleString('es-CO');
}
function fmtCOP_US(n) { return '$' + fmtUS(n) + ' COP'; }
function fmtCOP_CO(n) { return '$' + fmtCO(n) + ' COP'; }

/* Tiempo relativo (formatTimeAgo / formatTimestamp del front) */
function formatTimeAgo(ts) {
  const diff = Math.max(0, Date.now() - ts);
  const min = Math.floor(diff / MIN);
  const hours = Math.floor(diff / H);
  const days = Math.floor(diff / D);
  if (min < 1) return 'Hace un momento';
  if (min < 60) return 'Hace ' + min + ' min';
  if (hours === 1) return 'Hace 1 hora';
  if (hours < 24) return 'Hace ' + hours + ' horas';
  if (days === 1) return 'Hace 1 día';
  return 'Hace ' + days + ' días';
}
function formatApplicationAge(ts) {
  const diff = Math.max(0, Date.now() - ts);
  const min = Math.floor(diff / MIN);
  const hours = Math.floor(diff / H);
  const days = Math.floor(diff / D);
  if (min < 1) return 'Se postuló hace un momento';
  if (min < 60) return 'Se postuló hace ' + min + ' min';
  if (hours === 1) return 'Se postuló hace 1 hora';
  if (hours < 24) return 'Se postuló hace ' + hours + ' horas';
  if (days === 1) return 'Se postuló hace 1 día';
  return 'Se postuló hace ' + days + ' días';
}

function uid(prefix) {
  return prefix + '_' + Math.random().toString(36).slice(2, 10) + Date.now().toString(36);
}
function randomCode() {
  return String(Math.floor(Math.random() * 1000000)).padStart(6, '0');
}
function esc(s) {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}
function initials(name) {
  const parts = String(name || '').trim().split(/\s+/).filter(Boolean);
  if (!parts.length) return 'US';
  return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase();
}
const AVATAR_COLORS = ['#0066FF', '#16A34A', '#F59E0B', '#7C3AED', '#DC2626', '#0891B2', '#DB2777', '#EA580C'];
function avatarColor(name) {
  let h = 0;
  const s = String(name || '');
  for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) >>> 0;
  return AVATAR_COLORS[h % AVATAR_COLORS.length];
}

/* Helpers de dominio */
function makeJob(partial) {
  return Object.assign({
    id: uid('job'),
    parentJobId: null,
    title: '',
    category: '',
    description: '',
    address: '',
    department: 'Antioquia',
    municipality: 'Medellín',
    budget: null,
    suggestedPrice: null,
    status: 'OPEN',
    source: 'PUBLISH',
    clientId: '',
    clientName: '',
    professionalId: null,
    professionalName: null,
    photos: [],
    verificationCode: null,
    createdAt: Date.now(),
    completionReview: null,
    clientRatingOfPro: null,
    clientReviewOfPro: null,
    proRatingOfClient: null,
    proReviewOfClient: null,
    messages: [],
    unreadForClient: 0,
    unreadForPro: 0
  }, partial);
}

function makeMessage(from, text, at) {
  return { id: uid('msg'), from: from, text: text, at: at || Date.now() };
}

function makeUser(partial) {
  return Object.assign({
    id: uid('u'),
    role: 'CLIENT',
    name: '',
    email: '',
    password: '123456',
    address: '',
    department: 'Antioquia',
    municipality: 'Medellín',
    hourlyRate: null,
    workCategory: null,
    workDescription: null,
    workPhotos: [],
    isOnline: false,
    photo: null,
    createdAt: Date.now()
  }, partial);
}

function seedRatings() {
  const rows = [];
  let seq = 0;
  const add = (targetId, authorId, authorName, stars, review, jobTitle, daysAgo) => {
    rows.push({
      id: 'rat_' + (++seq),
      targetId: targetId,
      authorId: authorId,
      authorName: authorName,
      stars: stars,
      review: review,
      jobTitle: jobTitle,
      createdAt: SEED_TIME - daysAgo * D
    });
  };

  // Andrés Ramírez (profesional): 12 calificaciones → 4.8
  const andresReviews = [
    [5, 'Excelente trabajo, muy puntual y dejó todo limpio.', 'Reparación de tubería', 'u-camila', 'Camila Duarte', 3],
    [5, 'Muy profesional y claro con el precio. Lo recomiendo.', 'Cambio de llave de paso', 'u-marta', 'Marta Ríos', 6],
    [4, 'Buen trabajo, llegó un poco tarde pero solucionó la fuga.', 'Arreglo de fuga en el baño', 'u-jorge', 'Jorge Salazar', 9],
    [5, 'Impecable. Explicó todo y dejó el área limpia.', 'Instalación de lavamanos', 'u-laura', 'Laura Gómez', 14],
    [5, 'Rápido y confiable.', 'Destape de sifón', 'u-paola', 'Paola Cárdenas', 18],
    [4, 'Cumplió con lo acordado por el chat.', 'Reparación de grifería', 'u-diego', 'Diego Muñoz', 23],
    [5, 'El mejor plomero que he contratado en la app.', 'Cambio de tubería', 'u-marta', 'Marta Ríos', 30],
    [5, 'Muy amable y atento al detalle.', 'Revisión de filtraciones', 'u-camila', 'Camila Duarte', 38],
    [4, 'Todo bien, el servicio quedó funcionando.', 'Arreglo de fuga en la cocina', 'u-jorge', 'Jorge Salazar', 47],
    [5, 'Puntual y muy organizado.', 'Instalación de ducha', 'u-paola', 'Paola Cárdenas', 58],
    [5, 'Excelente disposición y buen precio.', 'Cambio de llave de paso', 'u-diego', 'Diego Muñoz', 72],
    [5, 'Volveré a contratarlo sin dudarlo.', 'Reparación de tubería', 'u-laura', 'Laura Gómez', 90]
  ];
  andresReviews.forEach(r => add('u-pro', r[3], r[4], r[0], r[1], r[2], r[5]));

  // Laura Gómez (clienta): 5 calificaciones → 4.8
  const lauraReviews = [
    [5, 'Muy clara con lo que necesitaba y excelente trato.', 'Instalación de lavamanos', 'u-pro', 'Andrés Ramírez', 12],
    [5, 'Puntual y muy amable al recibir el servicio.', 'Reparación eléctrica', 'u-diana', 'Diana Torres', 20],
    [5, 'Dejó todo listo para el trabajo.', 'Pintura de alcoba', 'u-sofia', 'Sofía Herrera', 33],
    [4, 'Buena comunicación y pago acordado sin problema.', 'Arreglo de mueble', 'u-mateo', 'Mateo Vargas', 44],
    [5, 'Una clienta muy atenta, recomiendo trabajar con ella.', 'Reparación de tubería', 'u-carlos', 'Carlos Pérez', 60]
  ];
  lauraReviews.forEach(r => add('u-client', r[3], r[4], r[0], r[1], r[2], r[5]));

  // Carlos Pérez (3) → 5.0
  [
    [5, 'Trabajo impecable en la madera.', 'Arreglo de mueble', 'u-laura', 'Laura Gómez', 22],
    [5, 'Muy cumplido y ordenado.', 'Closet a medida', 'u-marta', 'Marta Ríos', 40],
    [5, 'Excelente acabado.', 'Reparación de puerta', 'u-jorge', 'Jorge Salazar', 66]
  ].forEach(r => add('u-carlos', r[3], r[4], r[0], r[1], r[2], r[5]));

  // Diana Torres (8) → 4.6
  [
    [5, 'Muy profesional.', 'Reparación eléctrica', 'u-laura', 'Laura Gómez', 10],
    [5, 'Solucionó el corto rápido.', 'Revisión de tomacorrientes', 'u-marta', 'Marta Ríos', 16],
    [4, 'Buen trabajo.', 'Instalación de lámpara', 'u-jorge', 'Jorge Salazar', 25],
    [4, 'Cumplió con el horario.', 'Cambio de breaker', 'u-camila', 'Camila Duarte', 34],
    [5, 'Muy claro y cuidadoso.', 'Cableado de cocina', 'u-paola', 'Paola Cárdenas', 45],
    [4, 'Correcto y amable.', 'Reparación de interruptor', 'u-diego', 'Diego Muñoz', 52],
    [5, 'Excelente servicio.', 'Instalación de ventilador', 'u-laura', 'Laura Gómez', 70],
    [5, 'Lo recomiendo.', 'Revisión eléctrica', 'u-marta', 'Marta Ríos', 88]
  ].forEach(r => add('u-diana', r[3], r[4], r[0], r[1], r[2], r[5]));

  // Mateo Vargas (3) → 4.7
  [
    [5, 'Muy buen trabajo en madera.', 'Arreglo de mueble', 'u-laura', 'Laura Gómez', 28],
    [4, 'Quedó muy bien.', 'Ajuste de puerta', 'u-marta', 'Marta Ríos', 50],
    [5, 'Excelente.', 'Repisa a medida', 'u-jorge', 'Jorge Salazar', 75]
  ].forEach(r => add('u-mateo', r[3], r[4], r[0], r[1], r[2], r[5]));

  // Sofía Herrera (4) → 4.5
  [
    [5, 'Pintura pareja y limpia.', 'Pintura de alcoba', 'u-laura', 'Laura Gómez', 30],
    [5, 'Muy buen acabado.', 'Pintura de sala', 'u-marta', 'Marta Ríos', 42],
    [4, 'Buen trabajo.', 'Pintura de fachada', 'u-jorge', 'Jorge Salazar', 55],
    [4, 'Cumplió lo acordado.', 'Pintura de cocina', 'u-camila', 'Camila Duarte', 68]
  ].forEach(r => add('u-sofia', r[3], r[4], r[0], r[1], r[2], r[5]));

  return rows;
}

function seedDB() {
  const users = {
    'u-client': makeUser({
      id: 'u-client', role: 'CLIENT', name: 'Laura Gómez', email: 'laura@bues.app', password: '123456',
      address: 'Calle 24 # 15-40', department: 'Antioquia', municipality: 'Rionegro',
      isOnline: true
    }),
    'u-pro': makeUser({
      id: 'u-pro', role: 'PROFESSIONAL', name: 'Andrés Ramírez', email: 'andres@bues.app', password: '123456',
      address: 'Carrera 48 # 25-30', department: 'Antioquia', municipality: 'Envigado',
      hourlyRate: 60000, workCategory: 'Plomería',
      workDescription: 'Plomero con más de 8 años de experiencia en instalación y reparación de tuberías, grifería y filtraciones. Trabajo puntual, limpio y con garantía.',
      workPhotos: ['demo:1', 'demo:2', 'demo:3'], isOnline: true
    }),
    'u-carlos': makeUser({
      id: 'u-carlos', role: 'PROFESSIONAL', name: 'Carlos Pérez', email: 'carlos@bues.app',
      address: 'Carrera 43 # 52-10', department: 'Antioquia', municipality: 'Medellín',
      hourlyRate: 50000, workCategory: 'Plomería',
      workDescription: 'Especialista en reparación de fugas, cambio de tubería y mantenimiento de baños y cocinas.',
      workPhotos: ['demo:4', 'demo:5'], isOnline: false
    }),
    'u-diana': makeUser({
      id: 'u-diana', role: 'PROFESSIONAL', name: 'Diana Torres', email: 'diana@bues.app',
      address: 'Calle 45 # 20-15', department: 'Antioquia', municipality: 'Medellín',
      hourlyRate: 70000, workCategory: 'Electricidad',
      workDescription: 'Electricista certificada. Instalaciones residenciales, revisión de tableros y solución de cortos.',
      workPhotos: ['demo:6', 'demo:7'], isOnline: true
    }),
    'u-mateo': makeUser({
      id: 'u-mateo', role: 'PROFESSIONAL', name: 'Mateo Vargas', email: 'mateo@bues.app',
      address: 'Carrera 50 # 30-22', department: 'Antioquia', municipality: 'Bello',
      hourlyRate: 55000, workCategory: 'Carpintería',
      workDescription: 'Carpintero de muebles, closets y reparaciones en madera a medida.',
      workPhotos: ['demo:8', 'demo:1'], isOnline: false
    }),
    'u-sofia': makeUser({
      id: 'u-sofia', role: 'PROFESSIONAL', name: 'Sofía Herrera', email: 'sofia@bues.app',
      address: 'Calle 30 # 40-05', department: 'Antioquia', municipality: 'Medellín',
      hourlyRate: 45000, workCategory: 'Pintura',
      workDescription: 'Pintora de interiores y fachadas. Acabados parejos y protección de muebles y pisos.',
      workPhotos: ['demo:2', 'demo:6'], isOnline: true
    }),
    'u-marta': makeUser({
      id: 'u-marta', role: 'CLIENT', name: 'Marta Ríos', email: 'marta@bues.app',
      address: 'Carrera 43 # 52-10', department: 'Antioquia', municipality: 'Envigado', isOnline: false
    }),
    'u-jorge': makeUser({
      id: 'u-jorge', role: 'CLIENT', name: 'Jorge Salazar', email: 'jorge@bues.app',
      address: 'Calle 50 # 30-15', department: 'Antioquia', municipality: 'Bello', isOnline: false
    }),
    'u-camila': makeUser({
      id: 'u-camila', role: 'CLIENT', name: 'Camila Duarte', email: 'camila@bues.app',
      address: 'Calle 10 # 35-20', department: 'Antioquia', municipality: 'Medellín', isOnline: false
    }),
    'u-paola': makeUser({
      id: 'u-paola', role: 'CLIENT', name: 'Paola Cárdenas', email: 'paola@bues.app',
      address: 'Carrera 70 # 44-12', department: 'Antioquia', municipality: 'Medellín', isOnline: false
    }),
    'u-diego': makeUser({
      id: 'u-diego', role: 'CLIENT', name: 'Diego Muñoz', email: 'diego@bues.app',
      address: 'Calle 20 # 25-30', department: 'Antioquia', municipality: 'Rionegro', isOnline: false
    })
  };

  const jobs = [
    /* Solicitud publicada de Laura con una postulación activa de Carlos */
    makeJob({
      id: 'job_fuga', title: 'Arreglo de fuga en la cocina', category: 'Plomería',
      description: 'Fuga en el tubo bajo el lavaplatos, sale agua al abrir la llave.',
      address: 'Calle 24 # 15-40', department: 'Antioquia', municipality: 'Rionegro',
      budget: 150000, status: 'OPEN', source: 'PUBLISH',
      clientId: 'u-client', clientName: 'Laura Gómez',
      verificationCode: '482913', createdAt: SEED_TIME - 2 * H,
      photos: ['demo:1', 'demo:4']
    }),
    makeJob({
      id: 'app_carlos_fuga', parentJobId: 'job_fuga',
      title: 'Arreglo de fuga en la cocina', category: 'Plomería',
      description: 'Fuga en el tubo bajo el lavaplatos, sale agua al abrir la llave.',
      address: 'Calle 24 # 15-40', department: 'Antioquia', municipality: 'Rionegro',
      budget: 150000, status: 'NEGOTIATING', source: 'APPLICATION',
      clientId: 'u-client', clientName: 'Laura Gómez',
      professionalId: 'u-carlos', professionalName: 'Carlos Pérez',
      verificationCode: '482913', createdAt: SEED_TIME - 75 * MIN,
      photos: ['demo:1', 'demo:4'],
      messages: [
        makeMessage('system', '📩 Carlos Pérez envió su postulación. Pueden acordar el precio y los detalles por el chat.', SEED_TIME - 75 * MIN),
        makeMessage('pro', 'Hola Laura, vi tu solicitud. Puedo pasar mañana en la mañana y revisar la fuga. ¿Te sirve?', SEED_TIME - 70 * MIN)
      ],
      unreadForClient: 1
    }),
    /* Solicitud directa (tipo job_*) de Laura a Andrés creada desde "Solicitar servicio" */
    makeJob({
      id: 'job_direct_griferia', title: 'Servicio de Plomería', category: 'Plomería',
      description: 'Solicitud de servicio para Plomería',
      address: 'Calle 24 # 15-40', department: 'Antioquia', municipality: 'Rionegro',
      budget: 80000, status: 'NEGOTIATING', source: 'DIRECTORY',
      clientId: 'u-client', clientName: 'Laura Gómez',
      professionalId: 'u-pro', professionalName: 'Andrés Ramírez',
      verificationCode: '731204', createdAt: SEED_TIME - 4 * H,
      messages: [
        makeMessage('system', "🤝 Laura Gómez te ha contratado directamente para 'Servicio de Plomería'. Pueden acordar el precio y los detalles por el chat.", SEED_TIME - 4 * H),
        makeMessage('client', 'Hola Andrés, necesito revisar la grifería nueva de la cocina. Presenta una pequeña fuga. ¿Podrías ayudarme?', SEED_TIME - 3.9 * H)
      ],
      unreadForPro: 1
    }),
    /* Marketplace para el profesional: solicitudes abiertas de otros clientes */
    makeJob({
      id: 'job_marta_tuberia', title: 'Cambio de tubería en el baño', category: 'Plomería',
      description: 'La tubería del lavamanos está deteriorada y presenta filtraciones.',
      address: 'Carrera 43 # 52-10', department: 'Antioquia', municipality: 'Envigado',
      budget: 220000, status: 'OPEN', source: 'PUBLISH',
      clientId: 'u-marta', clientName: 'Marta Ríos',
      createdAt: SEED_TIME - 3 * H, verificationCode: '190345',
      photos: ['demo:5', 'demo:2']
    }),
    makeJob({
      id: 'job_jorge_ducha', title: 'Reparación de fuga en la ducha', category: 'Plomería',
      description: 'La ducha tiene una fuga constante cuando está cerrada.',
      address: 'Calle 50 # 30-15', department: 'Antioquia', municipality: 'Bello',
      budget: null, status: 'OPEN', source: 'PUBLISH',
      clientId: 'u-jorge', clientName: 'Jorge Salazar',
      createdAt: SEED_TIME - 5 * H, verificationCode: '602817'
    }),
    /* Trabajo completado de Andrés pendiente de calificar al cliente */
    makeJob({
      id: 'job_hist_camila', title: 'Destape de sifón en el baño', category: 'Plomería',
      description: 'El sifón del lavamanos está tapado y se devuelve el agua.',
      address: 'Calle 10 # 35-20', department: 'Antioquia', municipality: 'Medellín',
      budget: 90000, status: 'COMPLETED', source: 'DIRECTORY',
      clientId: 'u-camila', clientName: 'Camila Duarte',
      professionalId: 'u-pro', professionalName: 'Andrés Ramírez',
      verificationCode: null, createdAt: SEED_TIME - 2 * D,
      clientRatingOfPro: { stars: 5, review: 'Rápido y confiable.', at: SEED_TIME - 1.8 * D },
      messages: [
        makeMessage('system', "🤝 Camila Duarte te ha contratado directamente para 'Destape de sifón en el baño'. Pueden acordar el precio y los detalles por el chat.", SEED_TIME - 2 * D),
        makeMessage('client', 'Hola Andrés, el sifón del lavamanos está tapado. ¿Puedes venir hoy?', SEED_TIME - 2 * D + 5 * MIN),
        makeMessage('pro', 'Hola Camila, sí. Paso en la tarde y lo reviso.', SEED_TIME - 2 * D + 10 * MIN),
        makeMessage('system', '¡Servicio finalizado! Ya puedes calificar el trabajo realizado.', SEED_TIME - 1.9 * D)
      ]
    }),
    /* Postulación aceptada de Andrés para mostrar las acciones del chat */
    makeJob({
      id: 'job_paola_toma', title: 'Instalación de tomacorrientes', category: 'Electricidad',
      description: 'Necesito instalar dos tomacorrientes nuevos en la sala.',
      address: 'Carrera 70 # 44-12', department: 'Antioquia', municipality: 'Medellín',
      budget: 120000, status: 'OPEN', source: 'PUBLISH',
      clientId: 'u-paola', clientName: 'Paola Cárdenas',
      createdAt: SEED_TIME - 7 * H, verificationCode: '884512'
    })
  ];

  const notifications = [
    {
      id: 'ntf_1', userId: 'u-client', title: 'Nuevo profesional postulado',
      body: "Carlos Pérez se postuló para 'Arreglo de fuga en la cocina'. Revisa su mensaje en el chat.",
      jobId: 'app_carlos_fuga', read: false, createdAt: SEED_TIME - 75 * MIN
    },
    {
      id: 'ntf_2', userId: 'u-pro', title: 'Nueva contratación directa',
      body: "Te han contratado directamente para 'Servicio de Plomería'. Revisa la solicitud.",
      jobId: 'job_direct_griferia', read: false, createdAt: SEED_TIME - 4 * H
    },
    {
      id: 'ntf_3', userId: 'u-pro', title: 'Nueva solicitud disponible',
      body: "Nueva solicitud: 'Cambio de tubería en el baño' en Envigado.",
      jobId: 'job_marta_tuberia', read: false, createdAt: SEED_TIME - 3 * H
    },
    {
      id: 'ntf_4', userId: 'u-pro', title: 'Servicio finalizado',
      body: "El trabajo 'Destape de sifón en el baño' ha sido finalizado. Califica al cliente.",
      jobId: 'job_hist_camila', read: true, createdAt: SEED_TIME - 1.9 * D
    }
  ];

  return {
    users: users,
    professionalIds: ['u-pro', 'u-carlos', 'u-diana', 'u-mateo', 'u-sofia'],
    jobs: jobs,
    ratings: seedRatings(),
    notifications: notifications,
    subscription: {
      userId: 'u-pro', planActive: false, freeUsed: 1, freeTotal: 3,
      monthlyPrice: 29900, yearlyPrice: 299000, renew: true
    }
  };
}
