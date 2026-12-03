# Arquitectura — SyncPass Backend (modelado C4)

> **Estado del documento (02-12-2026):** describe el **código real** de `monolito_backend_syncpass`
> y su contrato con los repositorios móvil/web. El diagrama C2 muestra la topología definida por los
> scripts de `deploy/`. El despliegue (Supabase, EC2 + nginx/HTTPS, Cognito, Vercel) se registró como
> verificado el 20-11-2026 en [`PENDIENTES.md`](PENDIENTES.md) §1; **no se repitió en esta revisión**, y
> lo agregado después (historial V4, eventos con ubicación, validación de ubicación en el servidor,
> verificación del token con Cognito y cierre de sesión) solo está probado con tests H2. No existe AWS
> API Gateway (es opcional en la rúbrica y **no está desplegado**): el tráfico entra por **nginx en EC2**,
> que actúa como proxy inverso.

## 0. Leyenda de estado (usada en todo el documento)

| Etiqueta | Significado |
|---|---|
| **Código** | Implementado y presente en este repositorio. |
| **Tests H2** | Cubierto por pruebas automáticas con H2 + Cognito simulado; no prueba conectividad cloud. |
| **Nube (no verificada)** | Scripts/configuración listos; disponibilidad real NO comprobada en esta revisión. |
| **Nube (verificada 20-11-2026)** | Comprobado en vivo ese día según `PENDIENTES.md` §1; no repetido en esta revisión. |
| **Desplegado** | Solo se documenta el mecanismo de publicación; no se declara instancia activa verificada. |
| **E2E Android** | Prueba extremo a extremo con la app; solo se documenta lo históricamente verificado. |

---

## 1. C1 — Contexto del sistema

SyncPass reemplaza planillas de papel en actividades comunitarias: acreditación por QR, trabajo sin
conexión (offline-first), encuestas inmediatas y reportes. El sistema interactúa con cuatro perfiles de
usuario y varios sistemas externos.

```mermaid
flowchart LR
    subgraph Personas
        EST[Estudiante / BENEFICIARIO]
        DOC[Docente / COORDINADOR]
        VOL[Voluntario / VOLUNTARIO]
        ADM[Administrador / ADMINISTRADOR]
    end

    subgraph Canales
        ANDROID[App Android<br/>Kotlin + Compose]
        WEB[Panel Web<br/>React · Vercel]
    end

    subgraph Sistema
        API[SyncPass API<br/>Spring Boot · monolito modular]
    end

    subgraph Externos
        COGNITO[AWS Cognito<br/>identidad, grupos, JWT]
        DB[(Supabase / PostgreSQL<br/>perfil + dominio)]
        FCM[Firebase Cloud Messaging<br/>PUSH · parcial/backlog]
    end

    EST --> ANDROID
    DOC --> ANDROID
    VOL --> ANDROID
    ADM --> WEB
    DOC --> WEB
    ANDROID -->|HTTPS| API
    WEB -->|HTTPS| API
    API -->|valida JWT / admin API| COGNITO
    API -->|JDBC / JPA| DB
    API -->|envío PUSH · parcial| FCM
```

### 1.1 Perfiles y equivalencia de roles

Los perfiles de negocio de la rúbrica se implementan como **grupos de Cognito** (`cognito:groups`),
sin crear ni renombrar roles. La equivalencia documentada es:

| Perfil (rúbrica / producto) | Grupo Cognito (= `Rol`) | Permisos clave en la API |
|---|---|---|
| Administrador | `ADMINISTRADOR` | Usuarios, cursos y sus eventos (escritura), reportes, métricas, notificación manual/historial |
| Docente | `COORDINADOR` | Cursos y sus eventos (escritura), métricas y reportes; catálogo y sync |
| Voluntario | `VOLUNTARIO` | Catálogo y sync (usuario autenticado) |
| Estudiante | `BENEFICIARIO` | Catálogo y sync (usuario autenticado); es el rol del auto-registro |

**Precisión sobre «Estudiante» y `TipoParticipante`:**

- **Estudiante ↔ `BENEFICIARIO`.** El perfil «Estudiante» de la rúbrica corresponde al grupo Cognito
  `BENEFICIARIO`, que es el de menor privilegio y el que se asigna automáticamente en
  `POST /api/auth/registro` (`UsuarioService.ROL_REGISTRO`). Es una **autoridad de seguridad**:
  determina qué endpoints puede invocar.
- **`TipoParticipante.ESTUDIANTE` / `TipoParticipante.DOCENTE` NO son roles Cognito.** Son valores del
  enum `com.backendapp.demo.domain.TipoParticipante` (`ESTUDIANTE`, `VECINO`, `DOCENTE`) que clasifican
  a una **persona marcada** en una asistencia o encuesta (quién asistió), y se persisten en
  `Asistencia.tipoParticipante` / `Participante.tipo`. No otorgan permisos, no aparecen en
  `cognito:groups` y no se usan en `hasRole(...)`. Un mismo `BENEFICIARIO` puede marcar asistencias de
  tipo `ESTUDIANTE`, `VECINO` o `DOCENTE` sin que cambie su rol.

*Fuente de verdad del rol:* el grupo de Cognito. `Rol.principal(...)` elige el de mayor privilegio
cuando un usuario tiene varios; `UsuarioService.login` sincroniza ese valor al perfil local.

### 1.2 Sistemas externos y alcance

| Sistema | Rol | Estado |
|---|---|---|
| **AWS Cognito** | User Pool: contraseñas, grupos y emisión de access tokens. El backend valida el JWT, confirma con `GetUser` que cada token sigue vigente, revoca tokens con `GlobalSignOut` (logout) y usa la API admin para alta, baja y cambio de estado. | Código + tests con mock. Login real verificado el 20-11-2026 (`PENDIENTES.md` §1.3); `GetUser`/`GlobalSignOut` sin verificar contra el pool real. |
| **Supabase / PostgreSQL** | Persistencia de perfil y dominio (proyectos, eventos, inscripciones, participantes, asistencias, encuestas, dispositivos push, historial de notificaciones). Flyway `ddl-auto=validate`. | Código + scripts + tests H2. Conexión y V1–V3 verificadas el 20-11-2026; V4 sin verificar en Supabase. |
| **Firebase Cloud Messaging** | Envío de push (manual y recordatorios del scheduler). | **Parcial**: historial persistido (V4), sin credenciales de producción verificadas; ver `ALCANCE.md` y `API_CONTRACT_NOTIFICACIONES.md`. |
| **nginx en EC2** | Proxy inverso HTTPS → `127.0.0.1:8080`. | Verificado el 20-11-2026 (Certbot, health `UP`); no repetido en esta revisión. |
| **AWS API Gateway** | Opcional según la rúbrica. | **No desplegado.** No se dibuja en el flujo real (C2). |

---

## 2. C2 — Contenedores (topología REAL)

```mermaid
flowchart TB
    ANDROID[App Android<br/>Kotlin/Compose] -->|HTTPS :443| NGINX
    WEB[Panel Web<br/>React · Vercel] -->|HTTPS :443| NGINX

    subgraph EC2[EC2 · Amazon Linux 2023 · systemd]
        NGINX[nginx<br/>proxy inverso + TLS]
        APP[SyncPass API<br/>JAR Spring Boot :8080<br/>solo 127.0.0.1]
        NGINX -->|proxy_pass 127.0.0.1:8080| APP
    end

    APP -->|JWT Bearer / API admin| COGNITO[AWS Cognito<br/>User Pool]
    APP -->|JDBC/JPA + Flyway| PG[(Supabase / PostgreSQL<br/>Session pooler)]
    APP -->|lee secretos al arrancar| SSM[AWS SSM<br/>Parameter Store /syncpass/prod/*]

    APP -.->|PUSH · parcial| FCM[Firebase Cloud Messaging]

    classDef optional stroke-dasharray: 5 5;
    class FCM optional;
```

**Puntos clave del C2 real:**

1. **No hay API Gateway desplegado.** El único punto de entrada es nginx en EC2
   (`deploy/server/nginx-syncpass.conf`): `listen 80` con redirección HTTPS vía `setup-https.sh`,
   `client_max_body_size 2m` (lotes de hasta 500 registros) y `proxy_pass http://127.0.0.1:8080`.
2. **El puerto 8080 no se expone** (`SERVER_ADDRESS=127.0.0.1` en `deploy/server/start.sh`); el
   Security Group abre solo 80/443 (y SSH restringido).
3. **Sin secretos en disco ni en Git.** `start.sh` obtiene `DB_URL`, `DB_USER`, `DB_PASSWORD`,
   `COGNITO_ISSUER`, `COGNITO_CLIENT_ID` y `COGNITO_USER_POOL_ID` desde
   `/syncpass/prod/*` (Parameter Store, SecureString) usando el rol IAM de la instancia
   (`deploy/parameter-store.ps1`, `deploy/iam-policy.json`).
4. **Cognito** es externo a la EC2: el backend valida localmente firma, issuer, expiración,
   `token_use=access` y `client_id` (`SecurityConfiguration#jwtDecoder`) y luego pregunta a Cognito
   (`GetUser`) si el token sigue vigente, con caché de 60 s por defecto (ver §4.1). `CognitoService`
   también llama a Cognito en login (`InitiateAuth`), auto-registro (`SignUp`, `ConfirmSignUp`,
   `ResendConfirmationCode`), cierre de sesión (`GlobalSignOut`) y en la API admin (alta, baja,
   activar/desactivar, lectura del perfil en el primer login).
5. **Supabase** se alcanza por el Session pooler con `sslmode=require`
   (`spring.datasource.url=${DB_URL:...}`). Flyway aplica V1 (roles/usuarios), V2 (dominio), V3
   (dispositivos push), V4 (historial de notificaciones) y V5 (ubicación del alumno); Hibernate queda en `validate`.
6. **FCM** se muestra en trazo discontinuo porque su integración es parcial.
7. **Clientes en producción:** la web y la app (build release) llaman a
   `https://fullstack2-proyecto-kt.vercel.app/api/*`; una función de Vercel del repo web (`api/proxy.ts`)
   reenvía esas peticiones a `https://syncpass.duckdns.org` (nginx).
8. **Sistema operativo:** los scripts de `deploy/server/` preparan Amazon Linux 2023 (`dnf`, usuario
   `ec2-user`), que es lo que muestra el diagrama; el registro del 20-11-2026 (README, `PENDIENTES.md`)
   indica que la instancia verificada corre Ubuntu 26.04. No se comprobó en esta revisión cuál es la
   vigente.

### 2.1 Estado real de despliegue y verificación

| Capacidad | Estado honesto |
|---|---|
| Código Spring Boot, contrato REST, reglas de seguridad | **Código** |
| 131 tests, 0 fallos, JaCoCo ≥ 80 % exigido (81,1 % líneas) | **Tests H2** (Cognito simulado; sin AWS/Supabase reales) |
| Scripts EC2 / nginx / HTTPS / Parameter Store / IAM | **Nube (verificada 20-11-2026)** |
| Login móvil con cuenta real | **E2E Android** (registrado el 20-11-2026; no reproducido en esta revisión) |
| Catálogo + sync desde la app | **E2E Android** (registrado el 20-11-2026 en el README y `PENDIENTES.md` §1.4; no reproducido) |
| Eventos con ubicación, verificación `GetUser` y logout (backend); GPS y logout en la app | **Código** (backend con tests H2); sin verificación en la nube ni E2E |
| Disponibilidad actual de `https://syncpass.duckdns.org/api/health` | **No verificada en esta revisión**; comprobarla antes de afirmar disponibilidad |

> No se declaran requisitos cloud como cumplidos. Para verificar: `Invoke-RestMethod
> 'https://<dominio>/api/health'` y revisar `systemctl status syncpass nginx` en la EC2.

---

## 3. C3 — Componentes: arquitectura MVVM de la app Android

C3 se enfoca en la app (repo `syncpass-movil`, paquete `com.example.syncpassapp`, Kotlin + Jetpack
Compose + Hilt). El backend expone REST/JSON; la app organiza sus capas así (detalle completo en
`docs/ARQUITECTURA.md` del repo móvil):

```mermaid
flowchart TB
    subgraph View["VIEW · Screens (Compose)"]
        S1[LoginScreen / RegisterScreen]
        S2[StudentHomeScreen / StudentQuestionnaireScreen]
        S3[TeacherHomeScreen / SessionScreen / SessionDetailScreen]
        S4[ProfileScreen + DialogRegistrarAsistenciaOffline]
    end

    subgraph VM["VIEWMODEL · StateFlow / UiState (Hilt)"]
        VM1[LoginViewModel / RegisterViewModel / SesionViewModel]
        VM2[StudentHomeViewModel / StudentQuestionnaireViewModel]
        VM3[TeacherHomeViewModel / SessionViewModel / SessionDetailViewModel]
        VM4[ProfileViewModel / SyncViewModel]
    end

    subgraph REPO["MODEL · Repositorios"]
        R1[AuthRepository]
        R2[SyncRepository]
        R3[UniversidadRepository]
        R4[NotificacionesRepository]
    end

    subgraph DSRC["MODEL · DataSources"]
        D1[AuthRemoteDataSource · SesionLocalDataSource]
        D2[SyncRemoteDataSource · SyncLocalDataSource]
        D3[UniversidadLocalDataSource]
    end

    subgraph LOCAL["MODEL · Local (offline)"]
        ROOM[(Room · AppDatabase<br/>SyncPassDao / UniversidadDao)]
        DS[(DataStore<br/>TokenDataStore)]
    end

    subgraph REMOTE["MODEL · Remote (Retrofit)"]
        API[AuthApi · SyncApi · EventoApi · UsuarioApi]
        INT[TokenInterceptor / TokenAuthenticator]
    end

    S1 --> VM1 --> R1
    S2 --> VM2 --> R3
    S3 --> VM3 --> R3
    S4 --> VM4 --> R2
    VM1 --> R4
    R1 --> D1
    R2 --> D2
    R3 --> D3
    D1 --> DS
    D1 --> API
    D2 --> ROOM
    D2 --> API
    D3 --> ROOM
    API --> INT
```

**Capas y responsabilidades:**

| Capa | Clases reales (repo móvil) | Responsabilidad |
|---|---|---|
| View (Screens) | `feature/*/ui/*Screen.kt`, `core/designsystem/components/*` | Componer UI, observar `StateFlow`, disparar eventos del ViewModel. |
| ViewModel | `*ViewModel.kt` (`@HiltViewModel`), `uiState: StateFlow<*UiState>` | Lógica de presentación; expone estado inmutable; **solo** depende de repositorios (ninguno recibe DAO, API ni `Context`). |
| Repositorios | `core/database/repository/SyncRepository.kt`, `UniversidadRepository.kt`, `feature/auth/data/AuthRepository.kt`, `feature/notificaciones/data/NotificacionesRepository.kt` | Reglas de negocio y coordinación local/remoto (offline-first); trabajan contra los datasources. |
| DataSources | `core/datasource/local/{SyncLocalDataSource,UniversidadLocalDataSource,SesionLocalDataSource}.kt`, `core/datasource/remote/{SyncRemoteDataSource,AuthRemoteDataSource}.kt` | Únicas clases que usan DAOs, APIs de Retrofit y DataStore. |
| Local | `core/database/local/database/AppDatabase.kt` (Room v4, `SyncPassDao`, `UniversidadDao`), `core/datastore/TokenDataStore.kt` | Caché del catálogo, cola de asistencias/encuestas pendientes, token de sesión. |
| Remote | `core/network/remote/{AuthApi,SyncApi,EventoApi,UsuarioApi}.kt`, `TokenInterceptor`, `TokenAuthenticator` | Llamadas HTTP al backend; interceptor inyecta `Authorization: Bearer`. |

> Las rutas de esta tabla y del diagrama corresponden a `main` del repo móvil. En la rama que agrega el
> GPS y el logout (`1-geolocalizacion`) los repositorios (incluidos `AuthRepository`,
> `NotificacionesRepository` y el nuevo `UbicacionRepository`) quedan en `core/database/repository/`,
> `TokenDataStore` pasa a `core/datasource/local/` y la capa remota queda en `AuthApi`, `SyncApi` y
> `CursoApi`.

**Roles en la app:** `core/common/auth/Rol` traduce los grupos de Cognito a los perfiles de la rúbrica
(BENEFICIARIO → Estudiante, COORDINADOR → Docente, VOLUNTARIO → Voluntario, ADMINISTRADOR →
Administrador); Docente, Voluntario y Administrador entran al inicio docente.

**Coherencia con el backend:**

- `SyncApi` declara exactamente `GET api/sync/catalogo`, `POST api/sync/asistencias` y
  `POST api/sync/encuestas` (ver `SyncController`). No existe `POST /api/sync/confirmar-registro` en
  el backend.
- `SyncRepository.descargarYGuardarCatalogo()` persiste proyectos/eventos/participantes/inscripciones
  en Room; `sincronizarAsistenciasPendientes()` / `sincronizarEncuestasPendientes()` envían la cola y
  marcan como sincronizados tanto `aceptados` **como** `duplicados` (reintento seguro).
- `AuthApi` contiene login, registro, confirmar, reenviar-código y logout (`POST api/auth/logout`, que
  la app llama al cerrar sesión). **No hay endpoint de refresh en el backend**: `TokenAuthenticator`
  limpia los tokens ante un 401 y la app debe pedir un nuevo login. `TokenDataStore.getRefreshToken()`
  existe en la app pero no tiene contrato en la API (ver backlog en `ALCANCE.md`).
- La app obtiene la ubicación del GPS con `LocationManagerCompat` (`UbicacionLocalDataSource`, sin
  Google Play Services) y la envía en cada marca; el backend recalcula distancia y estado (§4.2).

---

## 4. Trazabilidad a clases reales del backend

| Responsabilidad | Clase(s) real | Archivo |
|---|---|---|
| Arranque / composición | `SyncPassApiApplication` (`@SpringBootApplication`, `@EnableScheduling`) | `src/main/java/com/backendapp/demo/SyncPassApiApplication.java` |
| Seguridad y JWT | `SecurityConfiguration` (`securityFilterChain`, `jwtAuthenticationConverter`, `jwtDecoder`), `ValidadorTokenCognito` (validación local + remota) | `config/` |
| Vigencia del token y cierre de sesión | `VerificacionTokenService` (`GetUser` con caché), `SesionService` (logout) | `service/` |
| Propiedades Cognito | `CognitoProperties` | `config/CognitoProperties.java` |
| Cliente/admin Cognito | `CognitoService` (`login`, `tokenVigente`, `cerrarSesionGlobal`, registro y API admin) | `service/CognitoService.java` |
| Login, logout, registro, usuarios | `UsuarioService`, `AuthController`, `UsuarioController` | `service/`, `api/` |
| Sync offline | `SyncController`, `SyncService`, `CatalogoService` | `api/`, `service/` |
| Ubicación de la asistencia | `Geolocalizacion` (Haversine, radio terrestre 6 371 000 m), usado por `SyncService` | `domain/Geolocalizacion.java` |
| Eventos de un curso | `CursoEventoController`, `EventoService`, `EventoRequest` | `api/`, `service/`, `dto/` |
| DTOs del contrato | `AsistenciaLoteRequest`, `EncuestaLoteRequest`, `ResultadoSyncResponse`, `EventoRequest`, `ErrorResponse`, … | `dto/` |
| Dominio | `Asistencia`, `Encuesta`, `Participante`, `Evento`, `Proyecto`, `Inscripcion`, `Usuario`, `Rol`, `TipoParticipante`, `EstadoValidacion`, `DispositivoPush`, `NotificacionHistorial` | `domain/` |
| Repositorios | `AsistenciaRepository`, `EncuestaRepository`, `EventoRepository`, `ParticipanteRepository`, `ProyectoRepository`, `InscripcionRepository`, `UsuarioRepository`, `RolRepository`, `DispositivoPushRepository`, `NotificacionHistorialRepository` | `repository/` |
| Reportes | `ReporteController`, `EventoController`, `ReporteService` | `api/`, `service/` |
| Cursos (proyectos) | `CursoController`, `CursoService` | `api/`, `service/` |
| Notificaciones (parcial) | `NotificationController`, `NotificationService`, `FcmClient`, `NotificationScheduler`, `NotificationEventListener` (nada publica su evento) | `api/`, `service/`, `scheduler/`, `event/` |
| Errores uniformes | `GlobalExceptionHandler` → `{"error":"..."}` | `api/GlobalExceptionHandler.java` |
| Esquema | Flyway `V1__create_roles_and_users.sql`, `V2__dominio_syncpass.sql`, `V3__add_push_notifications.sql`, `V4__notificacion_historial.sql` y `V5__reporte_ubicacion_alumno.sql` | `src/main/resources/db/migration/` |
| Datos de ejemplo | `DatosSemilla` (ficticios, solo si no hay proyectos) | `config/DatosSemilla.java` |

### 4.1 Flujo de autenticación (real)

1. La app envía `POST /api/auth/login` con `{username, password}` (público).
2. `UsuarioService.login` llama a Cognito (`CognitoService.login`) fuera de la transacción; obtiene
   `accessToken`, `cognitoSub`, `username` y grupos.
3. `Rol.principal(groups)` define el rol (fuente de verdad = Cognito). Sin grupo válido → `403`.
4. Se crea/actualiza el perfil local por `cognitoSub` (con compensación por `username`); usuario
   desactivado → `403`. La respuesta es `{token, usuario:{id, username, nombre, rol}}`.
5. En cada petición posterior se valida el JWT Bearer (`SecurityConfiguration#jwtDecoder`):
   `NimbusJwtDecoder` verifica la firma con el JWKS del User Pool y `ValidadorTokenCognito` aplica dos
   pasos: **(a) local**: issuer, vigencia temporal, `token_use=access` y `client_id`; **(b) remoto**,
   solo si (a) pasa: `VerificacionTokenService` pregunta a Cognito con `GetUser`
   (`CognitoService.tokenVigente`) si el token sigue vigente. La respuesta positiva se guarda en caché
   por `jti` durante `syncpass.seguridad.cache-validacion-cognito-segundos` (60 s por defecto; 0 =
   preguntar siempre), nunca más allá de la expiración del token. Si Cognito responde `NotAuthorized`
   (token revocado, expirado o usuario desactivado) o no responde, la petición recibe 401 (falla
   cerrada). Los grupos `cognito:groups` se convierten en autoridades `ROLE_<GRUPO>`.
6. `hasRole(...)` aplica el RBAC (ej. `/api/usuarios/**`, `/api/notifications/manual` e `/historial` →
   `ADMINISTRADOR`; escritura en `/api/cursos/**`, incluidos sus eventos, `/api/reportes/**` y métricas →
   `COORDINADOR` o `ADMINISTRADOR`).
7. Errores 401/403 se serializan como `{"error":"..."}` (`entradaNoAutenticada`,
   `accesoDenegado`); el 403 dice "Acceso restringido: se requiere rol ADMINISTRADOR" en
   `/api/usuarios` y `/api/notifications`, y "…rol COORDINADOR" en el resto. La sesión es `STATELESS`,
   CSRF desactivado.
8. **Cierre de sesión:** `POST /api/auth/logout` (autenticado) → `SesionService` →
   `CognitoService.cerrarSesionGlobal` (`GlobalSignOut`, revoca todos los tokens del usuario) y se borra
   ese token de la caché → 204; desde la petición siguiente el token responde 401. Si Cognito no
   responde → 502. La app Android llama a este endpoint; la web usa `signOut({ global: true })` de
   Amplify, que también hace `GlobalSignOut`.

### 4.2 Flujo offline e idempotencia (real)

1. Con conexión, la app descarga `GET /api/sync/catalogo` (`CatalogoService.obtenerCatalogo`):
   proyectos no `FINALIZADO`, eventos, participantes e inscripciones. Lo guarda en Room.
2. Sin conexión, la app registra asistencias/encuestas localmente con un `uuid` generado en el
   dispositivo (cola de pendientes).
3. Al recuperar conexión (sincronización explícita), envía lotes a
   `POST /api/sync/asistencias` / `POST /api/sync/encuestas` (`SyncService`, `@Transactional`).
4. Reglas de `SyncService` (evaluadas **por registro**, un registro malo no invalida el lote):

   | Situación | Resultado |
   |---|---|
   | `uuid` ya recibido | `duplicados` → reintento seguro |
   | Mismo evento + participante con otro `uuid` | `duplicados`; se conserva la marca **más temprana** |
   | Evento inexistente / campos inválidos / enum inválido / coordenadas fuera de rango / solo latitud o solo longitud | `rechazados` con motivo |
   | Participante desconocido (inscripción en sitio `W-…`) | se crea con alias `Inscrito en sitio` |
   | Registro válido | `aceptados` |

5. `RegistradoPor` se toma del usuario autenticado (`usuarioService.idLocal(sub)`) cuando el lote no
   lo especifica. **Ubicación:** con latitud y longitud, el servidor calcula la distancia al recinto
   del evento (`Geolocalizacion.distanciaMetros`, Haversine) y fija `estadoValidacion`: `VALIDO` si es
   ≤ `radioMetros`, `FUERA_DE_RADIO` si es mayor; sin coordenadas queda `SIN_UBICACION` y sin distancia.
   **`FUERA_DE_RADIO` se rechaza** (`rechazados`); `SIN_UBICACION` se acepta. En el flujo QR
   (`requiereUbicacionAlumno=true`) también se exige un `ReporteUbicacionAlumno` del alumno (< 5 min,
   dentro del área) vía `POST /api/sync/ubicaciones`. La distancia y el estado enviados por el teléfono
   solo se validan (distancia ≥ 0 y finita, enum válido) y luego se reemplazan.
6. La respuesta `ResultadoSyncResponse` devuelve `aceptados`, `duplicados`, `rechazados` y `serverTime`.
   La app marca como sincronizados tanto `aceptados` como `duplicados`, evitando reenvíos infinitos.

---

## 5. Decisiones de diseño

- **Monolito modular:** una sola aplicación Spring Boot; organización por funcionalidad (api, domain,
  dto, repository, service, config), sin separar microservicios.
- **Cognito como fuente de identidad y roles:** no se crean/renombran roles; las equivalencias de la
  sección 1.1 son documentales.
- **Idempotencia por `uuid` + deduplicación por evento/participante:** base de la sincronización
  offline segura ante reintentos.
- **El servidor decide la validez de la ubicación:** de la marca solo se usan las coordenadas; la
  distancia y el estado se recalculan contra el recinto guardado en el evento, así el cliente no puede
  declarar `VALIDO` una marca cuyas coordenadas quedan fuera del radio (las coordenadas siguen siendo
  las que informa el teléfono). **Una marca fuera del área se rechaza.** En el flujo QR la validación es
  de doble lado: el docente escanea y el servidor exige además que el dispositivo del alumno haya
  reportado su ubicación (< 5 min) dentro del mismo área.
- **Cada token se confirma con Cognito:** la validación local de firma y expiración no detecta un
  token revocado ni un usuario desactivado; `GetUser` sí. Para no llamar a Cognito en cada petición, el
  resultado positivo se guarda en caché (60 s por defecto), lo que deja una ventana de hasta ese tiempo
  para un usuario desactivado; tras un logout la caché se borra al instante. Si Cognito no responde se
  rechaza el token (se prefiere disponibilidad menor a aceptar tokens revocados).
- **Logout global:** `GlobalSignOut` revoca todos los tokens del usuario, no solo el del dispositivo
  que cierra sesión.
- **Secretos fuera del repositorio:** Parameter Store en EC2; variables de entorno en local
  (`.env.example` es solo referencia y no lo carga Spring).
- **Notificaciones parciales:** token, envío manual, scheduler e historial persistido (V4) están en el
  código; FCM sin credenciales de producción verificadas y E2E pendiente; ver `ALCANCE.md`.
- **Verificación:** cobertura JaCoCo configurada en `pom.xml` (`prepare-agent` → `report` en `test` →
  `check` en `verify`, mínimo 50 % de líneas; el build falla por debajo). Reporte:
  `target/site/jacoco/index.html` y `target/site/jacoco/jacoco.xml`.

> Documentos relacionados: [`ALCANCE.md`](ALCANCE.md),
> [`PROGRESO_DESARROLLO.md`](PROGRESO_DESARROLLO.md),
> [`API_CONTRACT_NOTIFICACIONES.md`](API_CONTRACT_NOTIFICACIONES.md) y el mockup
> [`syncpass.html`](syncpass.html).
