# Alcance funcional — SyncPass

> **Estado (02-12-2026):** levantamiento del **comportamiento implementado** en
> `monolito_backend_syncpass` y su contrato con la app Android (`syncpass-movil`) y el panel web
> (`fullstack2-proyecto-kt`). Aquí se describe código, tests H2 y contratos. La verificación en la nube
> (Supabase, EC2 + nginx/HTTPS, Cognito, sync E2E, Vercel) quedó registrada el 20-11-2026 en
> [`PENDIENTES.md`](PENDIENTES.md) §1 y **no se repitió en esta revisión**; lo agregado después (historial
> de notificaciones V4, eventos con ubicación, validación de ubicación en el servidor, verificación del
> token con Cognito y cierre de sesión) solo está probado con tests H2. Las notificaciones push siguen
> **parciales** (sin credenciales FCM de producción verificadas). No existe AWS API Gateway desplegado;
> el ingreso es nginx en EC2.

---

## 1. Requerimientos Funcionales (RF)

| ID | Requerimiento | Estado |
|---|---|---|
| RF-01 | Inicio de sesión con usuario/contraseña contra Cognito; devuelve access token y perfil con rol. | Implementado |
| RF-02 | Auto-registro público (Cognito + perfil local, rol `BENEFICIARIO`), confirmación por código y reenvío de código. | Implementado |
| RF-03 | Consulta del perfil autenticado (`sub` de Cognito y roles) para la app. | Implementado |
| RF-04 | Descarga del catálogo completo (proyectos activos, eventos, participantes, inscripciones) para trabajo offline. | Implementado |
| RF-05 | Registro de asistencia offline y subida por lotes (≤500) con uuid, timestamp, coordenadas y estado de validación (el servidor recalcula distancia y estado, RF-23). | Implementado |
| RF-06 | Reintento seguro e idempotencia: uuid repetido y misma persona/evento con otro uuid → `duplicados`, conservando la marca más temprana. | Implementado |
| RF-07 | Inscripción en sitio (*walk-in*): participante desconocido (`W-…`) se crea con alias `Inscrito en sitio`. | Implementado |
| RF-08 | Encuesta offline y subida por lotes (≤500), con deduplicación por participante+evento. | Implementado |
| RF-09 | Métricas en vivo por evento (inscritos, asistentes, quorum, encuestas, promedios, última marcación). | Implementado |
| RF-10 | Reportes para cierre: resumen por proyecto y exportación CSV de asistencias. | Implementado |
| RF-11 | Gestión de usuarios (listar, obtener, crear, activar/desactivar) con compensación Cognito ↔ PostgreSQL. | Implementado (ADMINISTRADOR) |
| RF-12 | CRUD de cursos/proyectos (listar, detalle, crear, editar, desactivar), con validación fecha de término ≥ fecha de inicio y listado público de los más recientes. | Implementado (escritura: ADMINISTRADOR, COORDINADOR) |
| RF-13 | Health check público de la API y del actuator. | Implementado |
| RF-14 | Registro del token FCM del dispositivo del usuario autenticado. | Parcial (código; E2E pendiente) |
| RF-15 | Envío manual de notificaciones por roles. | Parcial (código; credenciales/E2E pendientes) |
| RF-16 | Historial de notificaciones (envíos manuales y recordatorios del scheduler). | Implementado (tabla `notificacion_historial`, Flyway V4; sin test dedicado) |
| RF-17 | Renovación de token (refresh). | **No existe** en el backend |
| RF-18 | CRUD general de eventos y participantes. | **Parcial**: los eventos de un curso se listan, crean y editan (RF-22); no hay eliminación de eventos ni CRUD de participantes |
| RF-19 | Confirmación de inscripción (`/api/sync/confirmar-registro`). | **No existe** (no confundir con RF-02) |
| RF-20 | Reporte CSV por proyecto (`/api/reportes/proyecto/{id}`). | **No existe** (RF-10 cubre `asistencias.csv`) |
| RF-21 | Enrutamiento/gestión con AWS API Gateway. | Opcional, **no desplegado** (nginx actúa como proxy) |
| RF-22 | Eventos (sesiones) de un curso con la ubicación del recinto: listar, crear y editar (nombre, fecha/hora, cupos, quórum, recinto, dirección, latitud, longitud, radio en metros). | Implementado (escritura: ADMINISTRADOR, COORDINADOR) |
| RF-23 | Validación de la ubicación de cada asistencia en el servidor: distancia Haversine al recinto del evento y `estadoValidacion` (`VALIDO`, `FUERA_DE_RADIO`, `SIN_UBICACION`). | Implementado |
| RF-24 | Cierre de sesión que revoca en Cognito todos los tokens del usuario (`GlobalSignOut`). | Implementado |

## 2. Requerimientos No Funcionales (RNF)

| ID | Requerimiento |
|---|---|
| RNF-01 | API REST JSON bajo `/api`, **stateless**, CSRF desactivado; Java 21 y Spring Boot 4.1.1. |
| RNF-02 | Resource Server OAuth2/JWT: firma (claves JWKS del User Pool), issuer, expiración, `token_use=access` y `client_id` validados localmente (`SecurityConfiguration#jwtDecoder`); si pasan, se confirma con Cognito que el token sigue vigente (RNF-13). |
| RNF-03 | RBAC por grupos `cognito:groups` → autoridades `ROLE_*`; `hasRole(...)` por endpoint; sin grupo válido → 403. |
| RNF-04 | Formato de error único `{"error":"mensaje"}` (400/401/403/404/405/409/415/429/500/502/503 según caso). |
| RNF-05 | Persistencia PostgreSQL/Supabase vía JDBC/JPA, Flyway versionado y Hibernate `ddl-auto=validate`. No editar migraciones aplicadas. |
| RNF-06 | Idempotencia y atomicidad por lote (`@Transactional` en `SyncService`); un registro inválido no invalida el lote. |
| RNF-07 | Límites de validación: lotes ≤500; uuid ≤64; participanteId ≤40; dispositivoId ≤100; comentario ≤500; latitud [-90,90], longitud [-180,180] y ambas juntas o ninguna; distancia ≥0 y finita; satisfacción/utilidad 1..5. Eventos (`EventoRequest`): nombre y recinto ≤150, dirección ≤200, `fechaHora` >0 (ms epoch), cupos 1..10000, quórum 0..cupos, radio 10..5000 m. |
| RNF-08 | Seguridad de transporte y secretos: HTTPS terminado en nginx; secretos en Parameter Store o variables de entorno; **nunca** en Git (`.env.example` es solo plantilla). |
| RNF-09 | Cobertura mínima del 80 % de líneas, comprobada por JaCoCo en `mvn verify` (el build falla bajo ese umbral); reporte en `target/site/jacoco/index.html`. |
| RNF-10 | Logs sin contraseñas ni tokens; datos semilla 100 % ficticios y solo si la base está vacía de proyectos. |
| RNF-11 | Observabilidad: `/actuator/health` y `/api/health`; journald/systemd en EC2. |
| RNF-12 | Independencia de servicios externos en tests: H2 + Cognito simulado; las pruebas no contactan AWS ni Supabase. |
| RNF-13 | Revocación efectiva de tokens: tras la validación local, cada access token se confirma con Cognito (`GetUser`, `VerificacionTokenService`); un token que Cognito ya no acepta (revocado por cierre de sesión, expirado o de un usuario desactivado) responde 401. El resultado positivo se guarda en caché `syncpass.seguridad.cache-validacion-cognito-segundos` (60 s por defecto; 0 = preguntar siempre), nunca más allá de la expiración del token. Si Cognito no responde, el token se rechaza (falla cerrada). |

---

## 3. Endpoints reales (29)

| # | Método | Ruta | Acceso | Servicio |
|---|---|---|---|---|
| 1 | POST | `/api/auth/login` | público | `UsuarioService` |
| 2 | POST | `/api/auth/registro` | público | `UsuarioService` |
| 3 | POST | `/api/auth/registro/confirmar` | público | `UsuarioService` |
| 4 | POST | `/api/auth/registro/reenviar-codigo` | público | `UsuarioService` |
| 5 | GET | `/api/me` | autenticado | `AuthenticatedUserController` |
| 6 | GET | `/api/health` (`/actuator/health` también público, vía Actuator) | público | `HealthController` |
| 7 | GET | `/api/sync/catalogo` | autenticado | `CatalogoService` |
| 8 | POST | `/api/sync/asistencias` | autenticado | `SyncService` |
| 9 | POST | `/api/sync/encuestas` | autenticado | `SyncService` |
| 10 | GET | `/api/eventos/{id}/metricas` | COORDINADOR, ADMINISTRADOR | `ReporteService` |
| 11 | GET | `/api/reportes/resumen` | COORDINADOR, ADMINISTRADOR | `ReporteService` |
| 12 | GET | `/api/reportes/asistencias.csv` | COORDINADOR, ADMINISTRADOR | `ReporteService` |
| 13 | GET | `/api/usuarios` | ADMINISTRADOR | `UsuarioService` |
| 14 | GET | `/api/usuarios/{id}` | ADMINISTRADOR | `UsuarioService` |
| 15 | POST | `/api/usuarios` | ADMINISTRADOR | `UsuarioService` |
| 16 | PATCH | `/api/usuarios/{id}/activo` | ADMINISTRADOR | `UsuarioService` |
| 17 | GET | `/api/cursos` | autenticado | `CursoService` |
| 18 | GET | `/api/cursos/{id}` | autenticado | `CursoService` |
| 19 | POST | `/api/cursos` | ADMINISTRADOR, COORDINADOR | `CursoService` |
| 20 | PUT | `/api/cursos/{id}` | ADMINISTRADOR, COORDINADOR | `CursoService` |
| 21 | PATCH | `/api/cursos/{id}/desactivar` | ADMINISTRADOR, COORDINADOR | `CursoService` |
| 22 | GET | `/api/cursos/recientes?limite=3` | público | `CursoService` (activos, del más nuevo al más antiguo; lo usa el inicio de la web) |
| 23 | POST | `/api/notifications/token` | autenticado | `NotificationService` |
| 24 | POST | `/api/notifications/manual` | ADMINISTRADOR | `NotificationService` |
| 25 | GET | `/api/notifications/historial` | ADMINISTRADOR | `NotificationService` (envíos persistidos, del más reciente al más antiguo) |
| 26 | POST | `/api/auth/logout` | autenticado | `SesionService` → `CognitoService.cerrarSesionGlobal` (204) |
| 27 | GET | `/api/cursos/{cursoId}/eventos` | autenticado | `EventoService` (ordenados por fecha) |
| 28 | POST | `/api/cursos/{cursoId}/eventos` | ADMINISTRADOR, COORDINADOR | `EventoService` (201) |
| 29 | PUT | `/api/cursos/{cursoId}/eventos/{eventoId}` | ADMINISTRADOR, COORDINADOR | `EventoService` |

> Nota: los 29 son los *handler methods* de los 10 controladores `@RestController` (`GlobalExceptionHandler`
> es `@RestControllerAdvice` y no expone rutas). `/actuator/health` es un endpoint adicional aportado por
> Actuator (no cuenta en los 29). Las filas 26–29 se agregaron al final para no renumerar las anteriores.

---

## 4. Casos de uso detallados

### CU-01 — Inicio de sesión (RF-01)
- **Actor:** cualquier perfil (Estudiante/Docente/Voluntario/Administrador).
- **Flujo principal:** la app envía `POST /api/auth/login` `{username,password}` → `CognitoService.login`
  → `Rol.principal(groups)` → se crea/actualiza el perfil local por `sub` → 200
  `{token, usuario:{id,username,nombre,rol}}`.
- **Flujos alternos:** sin grupo Cognito → 403; usuario desactivado → 403; credenciales inválidas →
  401/502 propagando el error de Cognito con formato `{"error":...}`.
- **Postcondición:** la app guarda el access token en DataStore (`TokenDataStore`) y lo envía como
  `Authorization: Bearer` en las siguientes peticiones, donde el backend lo valida localmente y con
  Cognito (RNF-02, RNF-13). El cierre de sesión es el CU-14.

### CU-02 — Auto-registro y confirmación (RF-02)
- **Flujo:** `POST /api/auth/registro` `{nombre,email,password,telefono}` (teléfono obligatorio, formato
  E.164, ej. `+56912345678`) → SignUp en Cognito, alta en
  grupo `BENEFICIARIO`, perfil local → 201. Luego `POST /api/auth/registro/confirmar`
  `{email,codigo}` → 204; si no llegó el código, `POST .../reenviar-codigo` `{email}` → 204.
- **Alternos:** email ya registrado → 409; fallo al asignar grupo o al guardar en base → se elimina la
  cuenta de Cognito (compensación) y se devuelve el error. El rol **nunca** viene del cliente.

### CU-03 — Descarga del catálogo (RF-04)
- **Flujo:** con conexión, `GET /api/sync/catalogo` → `CatalogoService` entrega `{serverTime,
  proyectos, eventos, participantes, inscripciones}`; la app los persiste en Room (`AppDatabase`).
- **Regla:** se excluyen proyectos `FINALIZADO`. Es la base para operar offline.

### CU-04 — Asistencia offline y subida por lotes (RF-05, RF-07)
- **Flujo principal:** sin conexión, el voluntario/docente escanea el QR y la app crea una `Asistencia`
  local con `uuid`, `eventoId`, `participanteId`, `tipoParticipante`, `timestamp`,
  coordenadas, `estadoValidacion`, `inscritoEnSitio` y `dispositivoId`. Al sincronizar,
  `POST /api/sync/asistencias` con `registros[]` (≤500).
- **Walk-in:** si el `participanteId` (prefijo `W-…`) no existe, `SyncService` crea un `Participante`
  con alias **`Inscrito en sitio`** y el `tipoParticipante` informado (obligatorio en ese caso).
- **Ubicación:** el servidor recalcula la distancia y el `estadoValidacion` de cada marca (CU-13); la
  distancia y el estado que calculó el teléfono no se guardan.
- **Resultado:** `ResultadoSyncResponse{aceptados, duplicados, rechazados, serverTime}`.

### CU-05 — Reintento y duplicados (RF-06)
- **Flujo alterno / reintento:** si la subida falla (red caída), la app vuelve a enviar el mismo lote.
  - `uuid` ya persistido → entra en `duplicados` (no se inserta de nuevo).
  - mismo `eventoId + participanteId` con otro `uuid` → `duplicados`; si la marca nueva es más
    temprana, se reemplaza la anterior por esa marca.
  - La app marca como sincronizados tanto `aceptados` como `duplicados` → no hay reenvío infinito.

### CU-06 — Encuesta offline (RF-08)
- **Flujo:** la app guarda la encuesta local (`uuid`, `eventoId`, `participanteId?`, `satisfaccion`,
  `utilidad`, `comentario?`, `fechaEnvio`) y la envía en `POST /api/sync/encuestas`.
- **Reglas:** satisfacción y utilidad 1..5; un `uuid` repetido o una encuesta previa del mismo
  participante+evento → `duplicados` (las anónimas no se deduplican); comentario ≤500 caracteres.

### CU-07 — Métricas en vivo (RF-09)
- **Actor:** COORDINADOR o ADMINISTRADOR.
- **Flujo:** `GET /api/eventos/{id}/metricas` (`MetricasEventoDto`) → inscritos, asistentes, cupos,
  quórum, `quorumAlcanzado`, encuestas respondidas, `tasaRespuesta`, promedios de satisfacción/utilidad
  y última marcación. Evento inexistente → 404.

### CU-08 — Reportes y CSV (RF-10)
- **Actor:** COORDINADOR o ADMINISTRADOR.
- **Flujo:** `GET /api/reportes/resumen` → fila por proyecto activo; `GET /api/reportes/asistencias.csv`
  → `text/csv; charset=UTF-8` con `Content-Disposition: attachment; filename="asistencias.csv"`.
  Encabezado exacto definido en `ReporteService.ENCABEZADO_CSV`, escape RFC 4180 y timestamps ISO-8601
  con desfase de `America/Santiago`.

### CU-09 — Gestión de usuarios (RF-11)
- **Actor:** ADMINISTRADOR.
- **Flujo:** listar/obtener/crear y `PATCH /{id}/activo`. El alta crea primero en Cognito y luego el
  perfil local; si falla la base, se compensa borrando en Cognito. El cambio de activo revierte la base
  si falla Cognito. Roles válidos: `ADMINISTRADOR`, `COORDINADOR`, `VOLUNTARIO`, `BENEFICIARIO`.

### CU-10 — Cursos / proyectos (RF-12)
- **Flujo:** `GET /api/cursos` y `GET /{id}` para cualquier autenticado; crear/editar/desactivar solo
  ADMINISTRADOR o COORDINADOR. Desactivar cambia el estado a `FINALIZADO`, por lo que el curso deja de aparecer en
  `GET /api/sync/catalogo` y en reportes.
- **Alternos:** fecha de término anterior a la de inicio → 400 con mensaje (al crear y al editar);
  desactivar un curso ya `FINALIZADO` → 409; un usuario sin rol ADMINISTRADOR ni COORDINADOR que
  intenta escribir → 403 "Acceso restringido: se requiere rol COORDINADOR".
  `GET /api/cursos/recientes?limite=3` es público (inicio de la web).

### CU-11 — Notificaciones (RF-14 a RF-16, **parcial**)
- **Código presente:** `POST /api/notifications/token` (registra FCM token),
  `POST /api/notifications/manual` (envío por roles) y scheduler de recordatorios (cada 15 min, para
  eventos que empiezan dentro de 1 hora o entre 1 hora y 1 día; cada tipo se envía una sola vez por
  evento). Cada envío manual o recordatorio se guarda en `notificacion_historial` (V4) y
  `GET /api/notifications/historial` lo devuelve.
- **Pendiente:** credenciales FCM de producción verificadas (sin credenciales, `FcmClient` registra un
  aviso y no envía), integración FCM en la app Android y tests dedicados. Existe un listener de
  `InscripcionStateChangedEvent`, pero ningún código publica ese evento. Ver
  `API_CONTRACT_NOTIFICACIONES.md` y la sección 8.

### CU-12 — Sesiones de un curso con ubicación (RF-22)
- **Actor:** COORDINADOR o ADMINISTRADOR para escribir; cualquier usuario autenticado para leer.
- **Flujo principal:** `GET /api/cursos/{cursoId}/eventos` lista las sesiones del curso ordenadas por
  fecha. `POST` crea una (201) y `PUT /{eventoId}` reemplaza todos sus datos; ambos usan el mismo
  `EventoRequest`: `nombre`, `fechaHora` (ms epoch), `cuposMaximos`, `quorumMinimo`, `recinto`,
  `direccion`, `latitud`, `longitud` y `radioMetros`. El panel web fija la ubicación sobre un mapa de
  OpenStreetMap. Las sesiones nuevas o editadas llegan a la app por `GET /api/sync/catalogo`.
- **Alternos:** curso inexistente → 404 "Curso no encontrado"; crear en un curso `FINALIZADO` → 409
  (la edición no lo verifica); evento que pertenece a otro curso → 404 "Evento no encontrado";
  quórum mayor que los cupos → 400; campo fuera de los límites de RNF-07 → 400 con el mensaje del campo;
  VOLUNTARIO o BENEFICIARIO que intenta escribir → 403 "Acceso restringido: se requiere rol COORDINADOR".

### CU-13 — Validación de ubicación de la asistencia (RF-23)
- **Actor:** la app, al sincronizar asistencias (CU-04).
- **Flujo principal:** para cada marca con `latitud` y `longitud`, `SyncService` calcula con
  `Geolocalizacion.distanciaMetros` (Haversine, radio terrestre 6 371 000 m) la distancia al recinto del
  evento y fija `estadoValidacion`: `VALIDO` si es ≤ `radioMetros` del evento y `FUERA_DE_RADIO` si es
  mayor. Se guardan esa distancia y ese estado, que salen en `asistencias.csv`. **El área del evento es
  requisito para acreditar: una marca `FUERA_DE_RADIO` se rechaza** (`rechazados` con motivo). El docente
  define dónde está el rango; el dispositivo del alumno solo aporta su coordenada.
- **Doble lado (flujo QR):** cuando `requiereUbicacionAlumno=true`, además de que la marca (docente) esté
  dentro del área, el backend exige que el **alumno haya reportado su ubicación** para el mismo evento y
  participante (`POST /api/sync/ubicaciones`, `ReporteUbicacionAlumno`, migración V5) con **menos de 5
  minutos** de antigüedad y dentro del `radioMetros`. Si no → rechazado ("El alumno no ha reportado su
  ubicación…" / "La ubicación del alumno tiene más de 5 minutos" / "La ubicación del alumno está fuera
  del área configurada del evento").
- **Alternos:** sin coordenadas en la marca → `SIN_UBICACION` y distancia vacía (se acepta si el resto es
  válido); solo una de las dos → rechazado "La latitud y la longitud deben enviarse juntas"; coordenadas
  fuera de rango → rechazado. El JSON debe seguir trayendo un `estadoValidacion` válido, aunque el servidor
  lo reemplaza.

### CU-14 — Cierre de sesión (RF-24)
- **Actor:** cualquier usuario autenticado.
- **Flujo principal:** `POST /api/auth/logout` con `Authorization: Bearer` → `SesionService` →
  `CognitoService.cerrarSesionGlobal` (`GlobalSignOut`: revoca todos los tokens del usuario) y se borra
  el token de la caché de verificación → 204. Desde la petición siguiente ese token responde 401
  (RNF-13).
- **Alternos:** sin token → 401; Cognito no responde al cerrar sesión → 502 "No se pudo cerrar la sesión
  en Cognito".
- **Clientes:** la app Android llama a este endpoint al cerrar sesión; la web cierra con
  `signOut({ global: true })` de Amplify, que también ejecuta `GlobalSignOut`.

---

## 5. Flujos principal y alternos

```mermaid
flowchart TD
    A[Login · CU-01] --> B[Descargar catálogo · CU-03]
    B --> C[Operar offline: QR / encuesta · CU-04, CU-06]
    C --> D{¿Hay conexión?}
    D -- No --> C
    D -- Sí --> E[Sincronizar lotes]
    E --> F{Resultado por registro}
    F -- aceptados --> G[Marcar sincronizado]
    F -- duplicados --> G
    F -- rechazados --> H[Corregir / descartar registro]
    H --> C
    G --> I[Métricas y reportes · CU-07, CU-08]
    I --> J[Cierre: CSV + resumen]
    A -. Credenciales inválidas / sin rol / inactivo .-> X[401 / 403 → {"error":...}]
    E -. Falla de red .-> C
```

**Flujo alterno de autorización:** un token inválido, expirado o que Cognito ya no acepta (cierre de
sesión, usuario desactivado; RNF-13) produce 401 y la app limpia la sesión (`TokenAuthenticator`); un
rol sin permiso produce 403 con `{"error":...}`. No hay refresh en el backend: se solicita un nuevo
login.

**Flujo de cierre de sesión:** la app o la web revoca los tokens en Cognito (CU-14) y borra la sesión
local; el token revocado ya no sirve en ningún dispositivo.

---

## 6. Matriz RF → endpoint → servicio → test

| RF | Endpoint(s) | Servicio / clase | Test (src/test/java/com/backendapp/demo) |
|---|---|---|---|
| RF-01 | `POST /api/auth/login` | `UsuarioService`, `CognitoService` | `AuthTest` |
| RF-02 | `POST /api/auth/registro` y `/confirmar`, `/reenviar-codigo` | `UsuarioService`, `CognitoService` | `RegistroTest`, `CognitoServiceRegistroTest` |
| RF-03 | `GET /api/me` | `AuthenticatedUserController`, `SecurityConfiguration` | `SeguridadTest` |
| RF-04 | `GET /api/sync/catalogo` | `CatalogoService` | `SyncTest` |
| RF-05 | `POST /api/sync/asistencias` | `SyncService` | `SyncTest` |
| RF-06 | `POST /api/sync/asistencias` (reintentos) | `SyncService` | `SyncTest` |
| RF-07 | `POST /api/sync/asistencias` (`W-…`) | `SyncService` | `SyncTest` |
| RF-08 | `POST /api/sync/encuestas` | `SyncService` | `SyncTest` |
| RF-09 | `GET /api/eventos/{id}/metricas` | `ReporteService` | `ReporteTest` |
| RF-10 | `GET /api/reportes/resumen`, `/asistencias.csv` | `ReporteService` | `ReporteTest` |
| RF-11 | `/api/usuarios*` | `UsuarioService` | `UsuarioTest` |
| RF-12 | `/api/cursos*` | `CursoService` | `CursoTest` |
| RF-13 | `GET /api/health`, `/actuator/health` | `HealthController`, Actuator | `SeguridadTest` |
| RF-14 | `POST /api/notifications/token` | `NotificationService` | **Sin test dedicado** (parcial) |
| RF-15 | `POST /api/notifications/manual` | `NotificationService`, `FcmClient` | **Sin test dedicado** (parcial) |
| RF-16 | `GET /api/notifications/historial` | `NotificationService`, `NotificacionHistorialRepository` | **Sin test dedicado** |
| RF-17 | No existe | — | — |
| RF-18 | Parcial: ver RF-22 | `EventoService` | `EventoCursoTest` |
| RF-19 a RF-21 | No existen / fuera de alcance | — | — |
| RF-22 | `GET`/`POST /api/cursos/{cursoId}/eventos`, `PUT /api/cursos/{cursoId}/eventos/{eventoId}` | `EventoService` | `EventoCursoTest` |
| RF-23 | `POST /api/sync/asistencias` (coordenadas) | `SyncService`, `Geolocalizacion` | `GeolocalizacionTest`, `SyncTest` |
| RF-24 | `POST /api/auth/logout` | `SesionService`, `CognitoService` | `AuthTest`, `ValidacionTokenCognitoTest`, `VerificacionTokenServiceTest` |

RNF-13 (verificación del token con Cognito) se implementa en `ValidadorTokenCognito` y
`VerificacionTokenService` y se prueba en `ValidacionTokenCognitoTest` y `VerificacionTokenServiceTest`
(cliente de Cognito simulado).

**Cobertura (03-12-2026):** 131 tests en 14 clases, 0 fallos; JaCoCo 81,1 % de líneas (1186/1463) y
64,2 % de ramas; `mvn verify` exige ≥ 80 % de líneas. Reporte en `target/site/jacoco/index.html` y
`target/site/jacoco/jacoco.xml`.

---

## 7. Equivalencia de roles (decisión documental)

| Perfil de negocio / rúbrica | Grupo Cognito | Uso en la API |
|---|---|---|
| Administrador | `ADMINISTRADOR` | Usuarios, cursos y sus eventos (escritura), reportes, métricas, notificaciones admin |
| Docente | `COORDINADOR` | Cursos y sus eventos (escritura), métricas y reportes |
| Voluntario | `VOLUNTARIO` | Catálogo y sincronización |
| Estudiante | `BENEFICIARIO` | Catálogo y sincronización; rol del auto-registro |

**No se crean ni renombran roles.** «Estudiante» equivale al grupo `BENEFICIARIO`. Los valores
`TipoParticipante.ESTUDIANTE` y `TipoParticipante.DOCENTE` son **tipos de participante** de una marca
de asistencia/encuesta, **no roles Cognito** y no intervienen en `hasRole(...)` (ver
[`ARQUITECTURA.md`, §1.1](ARQUITECTURA.md)).

---

## 8. Backlog explícito (fuera del alcance principal)

| Ítem | Situación real |
|---|---|
| Tests de notificaciones | El historial ya se persiste (V4), pero `NotificationService` y `NotificationController` no tienen test dedicado. |
| Recordatorios / eventos de inscripción (FCM) | Scheduler presente; el listener de `InscripcionStateChangedEvent` existe pero nada publica ese evento. Sin credenciales de producción ni validación E2E; tratar como parcial. |
| Integración FCM en Android | Pendiente: la app no incluye Firebase Messaging (`docs/PROMPT_MOVIL_NOTIFICACIONES.md`). La web ya consume `/api/notifications/manual` e `/historial`. |
| Refresh de token | No existe endpoint en el backend; la app limpia la sesión y pide nuevo login (`TokenAuthenticator`). |
| `POST /api/sync/confirmar-registro` | No existe. La confirmación que sí existe es la de **código de email** del registro (`/api/auth/registro/confirmar`). |
| `GET /api/reportes/proyecto/{id}` | No existe. El reporte disponible es `/api/reportes/asistencias.csv` y `/api/reportes/resumen`. |
| Eliminar eventos / CRUD de participantes | Los eventos se listan, crean y editan (RF-22), pero no se eliminan. Los participantes no tienen CRUD: solo se crean como inscritos en sitio (RF-07) o con los datos semilla. |
| API Gateway | Opcional y no desplegado; nginx en EC2 hace de proxy inverso. |
| E2E Android completo | Login y sync (catálogo, asistencia, idempotencia) registrados como verificados el 20-11-2026 (`PENDIENTES.md` §1); el GPS real y el cierre de sesión desde la app no tienen prueba E2E documentada. |
| Cloud (Supabase / EC2 / Cognito / Parameter Store) | Verificado el 20-11-2026 según `PENDIENTES.md` §1; no repetido en esta revisión. V4 y los cambios posteriores (eventos, ubicación, `GetUser`, logout) no están verificados en la nube. |
| OpenAPI/Swagger | Opcional; el contrato vive en Markdown. |

> **No cambiar sin confirmación:** autenticación, roles, contratos REST, entidades, migraciones,
> lógica de notificaciones, configuración de despliegue ni datos semilla.
