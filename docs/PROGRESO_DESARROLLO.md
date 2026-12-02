# Progreso de Desarrollo — SyncPass Backend

> **Repositorio:** `monolito_backend_syncpass` (Backend Spring Boot)
> **Fecha de creación:** 2026-11-13
> **Referencia:** EVA-3.md — Rúbrica de Evaluación Prueba 3
>
> **Estado de la documentación (02-12-2026):** se distinguen **código**, **tests H2**,
> **nube**, **despliegue** y **E2E Android**. Supabase, EC2 + nginx/HTTPS, Cognito y Vercel se
> registraron como verificados el 20-11-2026 en [`PENDIENTES.md`](PENDIENTES.md) §1; no se repitió en
> esta revisión y lo agregado después (TICKET-009 a TICKET-011) solo tiene tests H2. FCM sigue sin
> credenciales de producción verificadas. No existe AWS API Gateway desplegado (nginx en EC2 actúa como
> proxy inverso). Ver [`ARQUITECTURA.md`](ARQUITECTURA.md) y [`ALCANCE.md`](ALCANCE.md).

---

## 1. Resumen del Proyecto

SyncPass es una plataforma de gestión de eventos comunitarios con check-in por QR, modo offline, encuestas y reportes. El ecosistema consta de 3 repositorios:

| Repositorio | Tecnología | Estado |
|-------------|------------|--------|
| **monolito_backend_syncpass** (REPO-BE) | Spring Boot 4, Java 21, PostgreSQL (Supabase) | ✅ Backend completo |
| **fullstack2-proyecto-kt** (REPO-WEB) | Panel web, React + TypeScript + Vite | ✅ Integrado (desplegado en Vercel; ver §5) |
| **syncpass-movil** (REPO-MOB) | App Android, Kotlin | ✅ Integrado (login y sync E2E registrados el 20-11-2026; FCM pendiente, ver §5) |

---

## 2. Requerimientos de EVA-3 vs. Implementación Actual

### 2.1. Infraestructura Cloud y Backend (EVA-3 §1.1.A)

| Requisito EVA-3 | Estado | Evidencia |
|-----------------|--------|-----------|
| Base de datos en **Supabase** | ✅ Verificado 20-11-2026 | `application.properties` configurado con PostgreSQL/Supabase; Flyway V1 a V4. Conexión y V1–V3 verificadas el 20-11-2026 (`PENDIENTES.md` §1.1); V4 sin verificar en Supabase |
| API REST en **Spring Boot** | ✅ Código | 10 controladores REST (`@RestController`) + 1 `@RestControllerAdvice`; 29 endpoints (ver `ALCANCE.md` §3) |
| Despliegue en **AWS EC2** | ✅ Verificado 20-11-2026 | `deploy/` (nginx, systemd, HTTPS, Parameter Store); health `UP` y HTTPS comprobados el 20-11-2026 (`PENDIENTES.md` §1.2); no repetido en esta revisión |
| API Gateway (opcional) | ❌ No desplegado | No requerido; nginx en EC2 actúa como proxy inverso. No dibujar como desplegado |
| Autenticación con roles (Cognito) | ✅ Código + tests H2 | Grupos Cognito: ADMINISTRADOR, COORDINADOR, VOLUNTARIO, BENEFICIARIO (equivalencias en `ALCANCE.md` §7); login real verificado el 20-11-2026; la verificación `GetUser` y el logout no se han probado contra el pool real |

### 2.2. Aplicación Móvil Android (EVA-3 §1.1.B)

| Requisito EVA-3 | Estado | Notas |
|-----------------|--------|-------|
| App en **Kotlin** | 🛠️ Repo externo | `syncpass-movil`, no en este repositorio |
| Integración **2 APIs nativas** | 🛠️ Repo externo | Cámara (QR con CameraX + ML Kit), estado de red (`NetworkCallback`), notificaciones/foreground service, DataStore y geolocalización por GPS (`LocationManagerCompat`, cuya ubicación valida el backend) |
| Arquitectura **MVVM** | 🛠️ Repo externo | Documentada en `ARQUITECTURA.md` §3 (Screens → ViewModels → Repositorios → Room/DataStore/Retrofit) |
| Persistencia **offline-first** | 🛠️ Repo externo | Room + DataStore en el repo móvil; ver `ARQUITECTURA.md` §3 |
| Sincronización explícita | ✅ Código + tests H2 | `GET /api/sync/catalogo`, `POST /api/sync/asistencias` y `POST /api/sync/encuestas`. **No existe** `/api/sync/confirmar-registro` |

### 2.3. Documentación, Diseño y Testing (EVA-3 §1.2)

| Requisito EVA-3 | Estado | Evidencia |
|-----------------|--------|-----------|
| **ARQUITECTURA.md** (Diagramas C4) | ✅ Documentado | C1, C2 real (sin API Gateway desplegado) y C3 MVVM; trazabilidad a clases reales |
| **ALCANCE.md** (Levantamiento funcional) | ✅ Documentado | RF/RNF numerados, casos de uso, flujos, matriz RF→endpoint→servicio→test y backlog |
| Mockups UI/UX | 🛠️ Parcial | `syncpass.html` existe en `/docs`; trazabilidad de implementado vs. backlog en `ALCANCE.md` |
| Unit Tests | ✅ Tests H2 | 12 clases de test concretas (+ `PruebaBase`), 99 pruebas, 0 fallos; Cognito simulado |
| 30% Code Coverage | ✅ Cumplido | JaCoCo 0.8.16: 72,8 % de líneas (1038/1425), 59,0 % de ramas; `prepare-agent` + `report` (test) + `check` (verify, mín. 0.50 de líneas) |

---

## 3. Historial de Implementación y Tickets

### [x] **[TICKET-001] [BE] Notificaciones Push — Modelo y Migración**

- **Descripción:** Crear entidad `DispositivoPush`, repositorio y migración Flyway V3 para almacenar tokens FCM.
- **Archivos afectados:**
  - `src/main/java/com/backendapp/demo/domain/DispositivoPush.java`
  - `src/main/java/com/backendapp/demo/repository/DispositivoPushRepository.java`
  - `src/main/resources/db/migration/V3__add_push_notifications.sql`
- **Contrato/Notas:** Tabla `dispositivo_push` con relación a `usuario`. Índices por `fcm_token` y `usuario_id`.
- **Impacto en Web/Móvil:** El móvil debe enviar el token FCM al backend; la web no se ve afectada aún.

---

### [x] **[TICKET-002] [BE] Notificaciones Push — Servicio FCM y Endpoints**

- **Descripción:** Implementar servicio de envío de notificaciones vía Firebase Admin SDK y endpoints REST de gestión.
- **Archivos afectados:**
  - `src/main/java/com/backendapp/demo/service/FcmClient.java`
  - `src/main/java/com/backendapp/demo/service/NotificationService.java`
  - `src/main/java/com/backendapp/demo/api/NotificationController.java`
  - `src/main/java/com/backendapp/demo/config/FcmConfiguration.java`
  - `src/main/java/com/backendapp/demo/config/FcmProperties.java`
  - `src/main/java/com/backendapp/demo/config/SecurityConfiguration.java` (reglas de seguridad)
  - `src/main/java/com/backendapp/demo/dto/TokenRequest.java`
  - `src/main/java/com/backendapp/demo/dto/ManualNotificationRequest.java`
  - `src/main/java/com/backendapp/demo/dto/NotificationResponse.java`
  - `pom.xml` (dependencia `firebase-admin 9.4.3`)
- **Contrato/Notas:**
  - `POST /api/notifications/token` — autenticado, registra token FCM del dispositivo.
  - `POST /api/notifications/manual` — ADMINISTRADOR, envía notificación por roles.
  - `GET /api/notifications/historial` — ADMINISTRADOR, historial (persistido desde TICKET-009).
- **Impacto en Web/Móvil:** El móvil consumirá el endpoint de token; la web consumirá el endpoint manual y historial.

---

### [x] **[TICKET-003] [BE] Notificaciones Push — Scheduler y Eventos**

- **Descripción:** Implementar scheduler para recordatorios automáticos y eventos Spring para notificaciones al cambiar estado de inscripción.
- **Archivos afectados:**
  - `src/main/java/com/backendapp/demo/scheduler/NotificationScheduler.java`
  - `src/main/java/com/backendapp/demo/event/InscripcionStateChangedEvent.java`
  - `src/main/java/com/backendapp/demo/event/NotificationEventListener.java`
  - `src/main/java/com/backendapp/demo/SyncPassApiApplication.java` (`@EnableScheduling`)
- **Contrato/Notas:**
  - Scheduler ejecuta cada 15 minutos buscando eventos que empiezan dentro de 1 hora o entre 1 hora y
    1 día; desde TICKET-009 cada tipo de recordatorio se envía una sola vez por evento.
  - `NotificationEventListener` escucha `InscripcionStateChangedEvent`, pero hoy ningún código publica
    ese evento (no hay cambio de estado de inscripción en la API), así que no se dispara.
- **Impacto en Web/Móvil:** Los usuarios recibirán notificaciones automáticas sin acción adicional.

---

### [ ] **[TICKET-004] [MOB] Integración FCM en App Android**

- **Descripción:** Integrar Firebase Messaging en la app Android y registrar tokens en el backend.
- **Repositorio:** `syncpass-movil` (externo)
- **Archivos esperados:**
  - `app/build.gradle.kts` (dependencia Firebase Messaging)
  - `SyncPassMessagingService.kt` (extiende `FirebaseMessagingService`)
  - `NotificationRepository.kt` (envío de token al backend)
  - `AndroidManifest.xml` (registro del servicio)
- **Contrato/Notas:**
  - `onNewToken()` → enviar token a `POST /api/notifications/token`.
  - `onMessageReceived()` → mostrar notificación y manejar datos (`tipo`, `evento_id`).
  - Al iniciar sesión → obtener token FCM y registrarlo.
- **Dependencia:** TICKET-002 completado (endpoint de token disponible).
- **Documento de referencia:** `docs/PROMPT_MOVIL_NOTIFICACIONES.md`

---

### [x] **[TICKET-005] [WEB] Panel de Notificaciones**

> Hecho en el repo web con otros nombres de archivo: `src/pages/notifications/Notifications.tsx` y
> `src/api/notifications.ts` (consume `/manual` e `/historial`).

- **Descripción:** Crear panel de gestión de notificaciones para administradores en la web.
- **Repositorio:** `fullstack2-proyecto-kt` (externo)
- **Archivos esperados:**
  - `NotificationPanel.tsx` (componente UI)
  - `notificationService.ts` (servicio de API)
  - Ruta de historial de notificaciones
- **Contrato/Notas:**
  - Formulario para enviar notificaciones manuales (título, cuerpo, selección de roles).
  - Vista de historial de notificaciones enviadas.
  - Integrar con `POST /api/notifications/manual` y `GET /api/notifications/historial`.
- **Dependencia:** TICKET-002 completado (endpoints disponibles).
- **Documento de referencia:** `docs/PROMPT_WEB_NOTIFICACIONES.md`

---

### [x] **[TICKET-006] [BE] CRUD de Cursos (Proyectos)**

- **Descripción:** Agregar CRUD completo de cursos (sinónimo de Proyecto) con permisos de ADMINISTRADOR (desde el commit `072bf20`, también COORDINADOR).
- **Archivos afectados:**
  - `src/main/java/com/backendapp/demo/dto/CursoResponse.java`
  - `src/main/java/com/backendapp/demo/dto/CursoCreateRequest.java`
  - `src/main/java/com/backendapp/demo/dto/CursoUpdateRequest.java`
  - `src/main/java/com/backendapp/demo/service/CursoService.java`
  - `src/main/java/com/backendapp/demo/api/CursoController.java`
  - `src/main/java/com/backendapp/demo/config/SecurityConfiguration.java` (reglas de seguridad)
  - `src/main/java/com/backendapp/demo/service/CatalogoService.java` (filtrado FINALIZADO)
  - `src/main/java/com/backendapp/demo/service/ReporteService.java` (filtrado FINALIZADO)
  - `src/main/java/com/backendapp/demo/repository/ProyectoRepository.java` (`findByEstadoNot`)
  - `src/main/java/com/backendapp/demo/domain/Proyecto.java` (`@Setter`)
  - `src/test/java/com/backendapp/demo/CursoTest.java` (22 pruebas)
- **Contrato/Notas:**
  - `GET /api/cursos` — listar cursos activos (autenticado).
  - `GET /api/cursos/{id}` — detalle de un curso (autenticado).
  - `POST /api/cursos` — crear un nuevo curso (ADMINISTRADOR, COORDINADOR).
  - `PUT /api/cursos/{id}` — editar un curso (ADMINISTRADOR, COORDINADOR).
  - `PATCH /api/cursos/{id}/desactivar` — desactivar un curso (ADMINISTRADOR, COORDINADOR).
  - Los cursos desactivados cambian estado a `FINALIZADO` y se excluyen del catálogo.
- **Impacto en Web/Móvil:** La app móvil ya consume `/api/sync/catalogo`, que filtra cursos FINALIZADO automáticamente.
- **Pruebas:** 22 casos de prueba en `CursoTest.java` (CRUD, validación, permisos 403, desactivación, recientes).

---

### [ ] **[TICKET-007] [MOB] Verificación de Cursos en Catálogo**

- **Descripción:** Verificar que la app móvil muestra los cursos creados desde el backend y que los desactivados no aparecen.
- **Repositorio:** `syncpass-movil` (externo)
- **Archivos afectados:** Ninguno obligatorio (el catálogo ya funciona).
- **Contrato/Notas:**
  - Verificar que `GET /api/sync/catalogo` muestra cursos creados dinámicamente.
  - Verificar que cursos `FINALIZADO` no aparecen en el catálogo.
  - Opcional: pantalla dedicada de cursos con CRUD para ADMINISTRADOR.
- **Dependencia:** TICKET-006 completado.
- **Documento de referencia:** `docs/PROMPT_MOVIL_CURSOS.md`

---

### [x] **[TICKET-008] [WEB] Panel de Gestión de Cursos**

> Hecho en el repo web con otros nombres de archivo: `src/pages/cursos/Cursos.tsx` y `src/api/cursos.ts`
> (crear, editar y desactivar).

- **Descripción:** Crear panel web para que ADMINISTRADOR gestione cursos (crear, editar, desactivar).
- **Repositorio:** `fullstack2-proyecto-kt` (externo)
- **Archivos esperados:**
  - `CursosPage.tsx` (página principal de cursos)
  - `CursoForm.tsx` (formulario crear/editar)
  - `cursoService.ts` (servicio de API)
  - `useCursos.ts` (hook de estado)
- **Contrato/Notas:**
  - Tabla de cursos con acciones: editar, desactivar.
  - Formulario con validación de campos obligatorios.
  - Confirmación antes de desactivar.
  - Integrar con `GET /api/cursos`, `POST /api/cursos`, `PUT /api/cursos/{id}`, `PATCH /api/cursos/{id}/desactivar`.
- **Dependencia:** TICKET-006 completado.
- **Documento de referencia:** `docs/PROMPT_WEB_CURSOS.md`

---

### [x] **[TICKET-009] [BE] Historial de notificaciones persistido**

- **Descripción:** Guardar cada envío (manual o recordatorio) y devolverlo en el historial; deduplicar los recordatorios del scheduler.
- **Archivos afectados:** `V4__notificacion_historial.sql`, `domain/NotificacionHistorial.java`, `repository/NotificacionHistorialRepository.java`, `service/NotificationService.java`, `api/NotificationController.java`, `scheduler/NotificationScheduler.java`.
- **Contrato/Notas:** `GET /api/notifications/historial` devuelve `{id, titulo, cuerpo, roles, enviadoEn, dispositivosEnviados}` del más reciente al más antiguo. Sin test dedicado.

---

### [x] **[TICKET-010] [BE] Eventos de un curso con ubicación y validación de asistencia en el servidor**

- **Descripción:** CRUD (sin eliminación) de las sesiones de un curso con la ubicación del recinto, y cálculo en el servidor de la distancia y el estado de cada asistencia.
- **Archivos afectados:** `api/CursoEventoController.java`, `service/EventoService.java`, `dto/EventoRequest.java`, `domain/Evento.java`, `domain/Geolocalizacion.java`, `service/SyncService.java`, `config/SecurityConfiguration.java`.
- **Contrato/Notas:**
  - `GET /api/cursos/{cursoId}/eventos` (autenticado), `POST` y `PUT /{eventoId}` (ADMINISTRADOR, COORDINADOR).
  - Límites: nombre y recinto ≤150, dirección ≤200, `fechaHora` >0, cupos 1..10000, quórum 0..cupos, latitud −90..90, longitud −180..180, radio 10..5000 m.
  - 409 al crear en un curso `FINALIZADO`; 404 "Evento no encontrado" si el evento es de otro curso.
  - En `POST /api/sync/asistencias`, con latitud y longitud el servidor calcula la distancia (Haversine) y fija `VALIDO` / `FUERA_DE_RADIO`; sin ellas, `SIN_UBICACION`; con solo una, rechazo.
  - Sin migración nueva: las columnas de ubicación ya estaban en V2.
- **Pruebas:** `EventoCursoTest` (8), `GeolocalizacionTest` (5) y 2 casos nuevos en `SyncTest`.

---

### [x] **[TICKET-011] [BE] Verificación del token con Cognito y cierre de sesión**

- **Descripción:** Rechazar tokens revocados o de usuarios desactivados y permitir cerrar sesión revocando los tokens en Cognito.
- **Archivos afectados:** `config/ValidadorTokenCognito.java`, `config/SecurityConfiguration.java`, `service/VerificacionTokenService.java`, `service/SesionService.java`, `service/CognitoService.java` (`tokenVigente`, `cerrarSesionGlobal`), `api/AuthController.java`.
- **Contrato/Notas:**
  - Tras la validación local, `GetUser` en Cognito; caché `syncpass.seguridad.cache-validacion-cognito-segundos` (60 s por defecto, 0 = siempre), nunca más allá de la expiración; falla cerrada si Cognito no responde.
  - `POST /api/auth/logout` (autenticado) → `GlobalSignOut` → 204; 502 si Cognito no responde.
- **Pruebas:** `ValidacionTokenCognitoTest` (4), `VerificacionTokenServiceTest` (8) y 3 casos de logout en `AuthTest`.
- **Impacto en Web/Móvil:** la app Android llama a `POST /api/auth/logout` al cerrar sesión; la web usa `signOut({ global: true })` de Amplify.

---

## 4. Endpoints del Backend (Resumen)

> Listado completo y verificado de los 29 endpoints en [`ALCANCE.md` §3](ALCANCE.md).
> **No existen** `/api/sync/confirmar-registro` ni `/api/reportes/proyecto/{id}`.

### Endpoints existentes (pre-existentes)

| Método | Ruta | Autenticación | Rol | Descripción |
|--------|------|---------------|-----|-------------|
| `POST` | `/api/auth/login` | — | Cualquier usuario | Login con Cognito |
| `POST` | `/api/auth/registro`, `/api/auth/registro/confirmar`, `/api/auth/registro/reenviar-codigo` | — | Cualquier usuario | Registro y confirmación de email |
| `POST` | `/api/auth/logout` | JWT | Autenticado | Cierre de sesión: `GlobalSignOut` en Cognito (TICKET-011) |
| `GET` | `/api/me` | JWT | Autenticado | Perfil (`sub`) y roles del token |
| `GET` | `/api/sync/catalogo` | JWT | Autenticado | Catálogo completo (proyectos + eventos) |
| `POST` | `/api/sync/asistencias`, `/api/sync/encuestas` | JWT | Autenticado | Subida idempotente por lotes |
| `GET` | `/api/eventos/{id}/metricas` | JWT | COORDINADOR, ADMINISTRADOR | Métricas en vivo del evento |
| `GET` | `/api/reportes/resumen`, `/api/reportes/asistencias.csv` | JWT | COORDINADOR, ADMINISTRADOR | Resumen y CSV global de asistencias |
| `GET` | `/api/usuarios`, `GET /{id}`, `POST`, `PATCH /{id}/activo` | JWT | ADMINISTRADOR | Gestión de usuarios |
| `GET` | `/api/health`, `/actuator/health` | — | — | Health check |

### Endpoints de Notificaciones Push (TICKET-002)

| Método | Ruta | Autenticación | Rol | Descripción |
|--------|------|---------------|-----|-------------|
| `POST` | `/api/notifications/token` | JWT | Autenticado | Registrar token FCM |
| `POST` | `/api/notifications/manual` | JWT | ADMINISTRADOR | Enviar notificación manual |
| `GET` | `/api/notifications/historial` | JWT | ADMINISTRADOR | Historial de envíos persistido (TICKET-009) |

> Notificaciones: alcance **parcial** (token, envío manual, scheduler e historial con código; sin
> credenciales FCM de producción verificadas y sin tests dedicados). No rehacer notificaciones.

### Endpoints de Cursos (TICKET-006)

| Método | Ruta | Autenticación | Rol | Descripción |
|--------|------|---------------|-----|-------------|
| `GET` | `/api/cursos` | JWT | Autenticado | Listar cursos activos |
| `GET` | `/api/cursos/{id}` | JWT | Autenticado | Detalle de un curso |
| `GET` | `/api/cursos/recientes` | — | Público | Últimos cursos activos (portada web) |
| `POST` | `/api/cursos` | JWT | ADMINISTRADOR, COORDINADOR | Crear un curso |
| `PUT` | `/api/cursos/{id}` | JWT | ADMINISTRADOR, COORDINADOR | Editar un curso |
| `PATCH` | `/api/cursos/{id}/desactivar` | JWT | ADMINISTRADOR, COORDINADOR | Desactivar un curso |

### Endpoints de Eventos de un Curso (TICKET-010)

| Método | Ruta | Autenticación | Rol | Descripción |
|--------|------|---------------|-----|-------------|
| `GET` | `/api/cursos/{cursoId}/eventos` | JWT | Autenticado | Sesiones del curso con ubicación, ordenadas por fecha |
| `POST` | `/api/cursos/{cursoId}/eventos` | JWT | ADMINISTRADOR, COORDINADOR | Crear una sesión (409 si el curso está `FINALIZADO`) |
| `PUT` | `/api/cursos/{cursoId}/eventos/{eventoId}` | JWT | ADMINISTRADOR, COORDINADOR | Editar una sesión (404 si es de otro curso) |

---

## 5. Estado General por Repositorio

### REPO-BE (monolito_backend_syncpass) — Este repositorio

| Componente | Estado | Pruebas |
|------------|--------|---------|
| Autenticación Cognito | ✅ Completado | `AuthTest.java`, `RegistroTest.java`, `CognitoServiceRegistroTest.java` |
| Catálogo y Sync | ✅ Completado | `SyncTest.java` |
| Reportes CSV | ✅ Completado | `ReporteTest.java` |
| Usuarios CRUD | ✅ Completado | `UsuarioTest.java` |
| Seguridad (roles) | ✅ Completado | `SeguridadTest.java` |
| Notificaciones Push (FCM) | ⏳ Parcial | Token, envío manual, scheduler e historial persistido (V4); sin credenciales FCM de producción verificadas; sin tests dedicados |
| CRUD Cursos | ✅ Código + tests H2 | `CursoTest.java` (22 pruebas) |
| Eventos de curso con ubicación | ✅ Código + tests H2 | `EventoCursoTest.java` (8 pruebas) |
| Validación de ubicación en el servidor | ✅ Código + tests H2 | `GeolocalizacionTest.java` (5), `SyncTest.java` |
| Verificación del token con Cognito + logout | ✅ Código + tests H2 | `ValidacionTokenCognitoTest.java` (4), `VerificacionTokenServiceTest.java` (8), `AuthTest.java` |
| **Total pruebas** | **99 pruebas, 0 fallos (tests H2)** | `.\mvnw.cmd verify` (02-12-2026) → BUILD SUCCESS; JaCoCo 72,8 % líneas (mínimo 50 %) |

**Leyenda de estado (REPO-BE):** ✅ código + tests H2 · 🛠️ código/scripts listos, nube no verificada ·
⏳ parcial/backlog. Las pruebas usan H2 y Cognito simulado: **no** prueban conectividad con AWS ni Supabase.
Login y sync (catálogo, asistencia, idempotencia) se registraron como E2E el 20-11-2026 (`PENDIENTES.md` §1);
lo agregado después no tiene prueba E2E.

### REPO-WEB (fullstack2-proyecto-kt) — Repositorio externo

| Componente | Estado | Documento de referencia |
|------------|--------|------------------------|
| Panel de Notificaciones | ✅ Hecho (`src/pages/notifications/Notifications.tsx`) | `docs/PROMPT_WEB_NOTIFICACIONES.md` |
| Panel de Cursos | ✅ Hecho (`src/pages/cursos/Cursos.tsx`) | `docs/PROMPT_WEB_CURSOS.md` |
| Sesiones del curso con mapa (OpenStreetMap) y cierre de sesión global | ✅ Código (`src/components/organisms/SesionesCurso.tsx`, `src/auth/cognito.ts`) | — |

### REPO-MOB (syncpass-movil) — Repositorio externo

| Componente | Estado | Documento de referencia |
|------------|--------|------------------------|
| Integración FCM | ⏳ Pendiente (la app no incluye Firebase Messaging) | `docs/PROMPT_MOVIL_NOTIFICACIONES.md` |
| Verificación Cursos | ⏳ Pendiente | `docs/PROMPT_MOVIL_CURSOS.md` |
| GPS real (`LocationManagerCompat`) y logout con `POST /api/auth/logout` | ✅ Código | — |

---

## 6. Documentos en `/docs`

| Archivo | Propósito |
|---------|-----------|
| `eva-3.md` | Rúbrica de evaluación EVA-3 (referencia) |
| `ARQUITECTURA.md` | Modelo C4 (C1, C2, C3) y trazabilidad a clases del backend |
| `ALCANCE.md` | RF, RNF, casos de uso, flujos, endpoints y matriz RF→endpoint→servicio→test |
| `PENDIENTES.md` | Verificación en la nube (20-11-2026) y lo que falta |
| `BASTIAN_LEEME.md` | Guía de estado para quien continúe el proyecto |
| `PROGRESO_DESARROLLO.md` | Este archivo — seguimiento de tickets y progreso |
| `API_CONTRACT_NOTIFICACIONES.md` | Especificación completa de API de notificaciones |
| `PROMPT_WEB_NOTIFICACIONES.md` | Prompt para integrar notificaciones en la web |
| `PROMPT_MOVIL_NOTIFICACIONES.md` | Prompt para integrar FCM en la app móvil |
| `PROMPT_WEB_CURSOS.md` | Prompt para integrar CRUD de cursos en la web |
| `PROMPT_MOVIL_CURSOS.md` | Prompt para verificar cursos en la app móvil |
| `syncpass.html` | Mockup visual de la aplicación |

---

## 7. Pendiente para EVA-3

### Documentos (EVA-3 §1.2.A) — completados en esta revisión

- [x] **`ARQUITECTURA.md`** — Diagramas C4:
  - [x] C1 (Contexto): usuarios/perfiles, Android, Web, Cognito, Supabase, FCM (parcial).
  - [x] C2 (Contenedores): Android/Web → HTTPS/nginx EC2 → Spring Boot → Cognito/Supabase/Parameter Store. **Sin API Gateway desplegado**.
  - [x] C3 (Componentes): MVVM de la app (`syncpass-movil`): Screens → ViewModels → Repositorios → Room/DataStore/Retrofit.
- [x] **`ALCANCE.md`** — Levantamiento funcional:
  - [x] RF/RNF numerados, casos de uso detallados, flujos principal/alternos.
  - [x] Matriz RF→endpoint→servicio→test, equivalencia de roles y backlog explícito.

### Testing y cobertura (EVA-3 §1.2.C)

- [x] **Reporte JaCoCo** — `jacoco-maven-plugin` 0.8.16 en `pom.xml`: `prepare-agent`, `report` en `test` y `check` en `verify` (mínimo 0.50 de líneas; el build falla por debajo). Resultado real (02-12-2026): **72,8 %** (1038 cubiertas / 1425) y 59,0 % de ramas. Reporte: `target/site/jacoco/index.html` y `target/site/jacoco/jacoco.xml`.
- [ ] **Pruebas de notificaciones** — Backlog (alcance parcial; no rehacer notificaciones).

### Despliegue (EVA-3 §1.1.A)

- [x] **AWS EC2** — Instancia activa y accesible verificada el 20-11-2026 (`PENDIENTES.md` §1.2); no repetido en esta revisión.
- [ ] **Desplegar lo nuevo** — V4, eventos con ubicación, `GetUser` y logout no están verificados en EC2/Supabase.
- [ ] **Configuración FCM** — Credenciales de producción y E2E pendientes (fuera del alcance principal).

### Entidades pendientes de mantenimiento

Las siguientes entidades podrían necesitar mantenedores CRUD similares al de cursos en futuras entregas:

- [ ] **Eventos/Talleres** — Listar, crear y editar ya existen con permisos de COORDINADOR/ADMINISTRADOR (TICKET-010); falta eliminar.
- [ ] **Participantes** — Gestión de participantes registrados.
- [ ] **Encuestas** — Creación y edición de encuestas de satisfacción.
- [ ] **Inscripciones** — Panel de aprobación/rechazo de inscripciones.

> **Nota:** No implementar sin confirmación explícita del usuario.

---

## 8. Comandos de Verificación

```powershell
# Compilar el proyecto
.\mvnw.cmd clean compile -DskipTests

# Ejecutar todas las pruebas (99) y generar el reporte JaCoCo
.\mvnw.cmd clean test

# Ejecutar pruebas + verificar cobertura mínima del 50 % de líneas
.\mvnw.cmd verify

# Ejecutar pruebas específicas
.\mvnw.cmd test -Dtest=CursoTest
.\mvnw.cmd test -Dtest=SyncTest
```

Reporte HTML: `target/site/jacoco/index.html` · XML: `target/site/jacoco/jacoco.xml` · datos: `target/jacoco.exec`.

---

## 9. Configuración para Producción

### Variables de entorno requeridas

```properties
# Cognito (Autenticación) — nombres reales de application.properties
AWS_REGION=us-east-1
COGNITO_USER_POOL_ID=us-east-1_xxxxx
COGNITO_CLIENT_ID=xxxxx
COGNITO_ISSUER=https://cognito-idp.us-east-1.amazonaws.com/us-east-1_xxxxx

# Base de datos (Supabase)
DB_URL=jdbc:postgresql://...
DB_USER=postgres.<project-ref>
DB_PASSWORD=...
```

En EC2 estos seis valores se leen de `/syncpass/prod/*` (Parameter Store) mediante
`deploy/server/start.sh`. FCM se configura con `FCM_CREDENTIALS_JSON` (JSON o base64) o con la propiedad
`fcm.credentials-path`; sin credenciales, `FcmClient` registra un aviso y no envía. **No hay credenciales
de producción verificadas**. La caché de la verificación del token se ajusta con
`syncpass.seguridad.cache-validacion-cognito-segundos` (opcional; 60 por defecto).

---

*Última actualización: 2026-12-02 (eventos con ubicación, validación de asistencia en el servidor, verificación del token con Cognito, logout; 99 pruebas, JaCoCo 72,8 %).*