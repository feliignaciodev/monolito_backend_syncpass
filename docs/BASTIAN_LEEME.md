# SyncPass — Estado del Proyecto y Lo Que Falta

> Documento para Bastian (y quien continúe el proyecto).  
> Repositorio: `monolito_backend_syncpass` (backend Spring Boot).  
> Última actualización: 2026-12-02.

---

## 1. ¿Qué es SyncPass?

Aplicación para gestionar **asistencia a eventos comunitarios** (clases, talleres, actividades). Flujo principal:

1. Un **docente** crea una clase/evento.
2. Un **estudiante** escanea un QR para registrarse.
3. Si no hay internet, la asistencia se guarda **offline** en el dispositivo.
4. Al recuperar conexión, se **sincroniza** con el backend (idempotente por UUID).
5. El docente ve métricas y exporta reportes (CSV).

Perfiles: **Estudiante**, **Docente**, **Voluntario**, **Administrador** (opcional).

---

## 2. Stack

- **Backend:** Spring Boot 4.1.1, Java 21, Maven.
- **BBDD:** PostgreSQL (Supabase, Session Pooler) + Flyway (4 migraciones: V1 roles/usuarios, V2 dominio, V3 notificaciones, V4 historial de notificaciones).
- **Auth:** AWS Cognito (Resource Server, JWT, grupos → roles; cada token se confirma con `GetUser` y el logout hace `GlobalSignOut`).
- **Despliegue:** AWS EC2 (scripts en `deploy/`), nginx como reverse proxy, Parameter Store para secretos.
- **Push:** Firebase Cloud Messaging (parcial) + ntfy (SSE).
- **Frontend:** React + TypeScript + Vite + Wouter + Tailwind (repo separado: `fullstack2-proyecto-kt`).
- **Móvil:** Android Kotlin + Jetpack Compose + Room + Hilt + Retrofit (repo separado: `syncpass-movil`).

---

## 3. Estado actual (lo que YA está hecho)

### Código
- ✅ 29 endpoints REST en 10 controladores (`/api/auth/*`, `/api/me`, `/api/sync/*`, `/api/cursos` y `/api/cursos/{cursoId}/eventos`, `/api/usuarios`, `/api/eventos`, `/api/reportes`, `/api/notifications`, `/api/health`).
- ✅ Autenticación Cognito real (login, registro, confirmación, reenvío de código) y cierre de sesión `POST /api/auth/logout` (`GlobalSignOut`).
- ✅ Cada token se confirma con Cognito (`GetUser`, caché de 60 s por defecto, falla cerrada): un token revocado o de usuario desactivado responde 401.
- ✅ Sincronización offline idempotente (`SyncService`: catálogo, asistencias y encuestas por lotes de hasta 500, UUID, duplicados, rechazos individuales).
- ✅ Eventos (sesiones) de cada curso con ubicación (latitud, longitud, radio 10..5000 m); los crean y editan ADMINISTRADOR y COORDINADOR.
- ✅ Validación de ubicación en el servidor: distancia Haversine al recinto → `VALIDO` / `FUERA_DE_RADIO` / `SIN_UBICACION`.
- ✅ Roles: `ADMINISTRADOR`, `COORDINADOR`, `VOLUNTARIO`, `BENEFICIARIO` (equivalencias documentadas; no roles literales `ESTUDIANTE`/`DOCENTE`).
- ✅ CORS configurable por env var `CORS_ALLOWED_ORIGINS` (para front en Vercel).
- ✅ Scripts de despliegue EC2 completos (`deploy/deploy.ps1`, `cognito-setup.ps1`, `parameter-store.ps1`, nginx, systemd, HTTPS).

### Tests
- ✅ **125 tests JVM** en 13 clases, 0 fallos (integración Spring + H2 + Cognito simulado).
- ✅ **JaCoCo 80,6 %** de cobertura de líneas (1148/1425); `mvn verify` exige 80 % y falla por debajo.
- ✅ Reporte en `target/site/jacoco/index.html`.

### Documentación
- ✅ `docs/ARQUITECTURA.md` — C1 (contexto), C2 (contenedores real: sin API Gateway), C3 (MVVM).
- ✅ `docs/ALCANCE.md` — RF-01…RF-24, RNF-01…RNF-13, casos de uso CU-01…CU-14, matriz RF→endpoint→servicio→test, equivalencia de roles, backlog.
- ✅ `docs/API_CONTRACT_NOTIFICACIONES.md` — contrato FCM.
- ✅ `docs/PROMPT_MOVIL_CURSOS.md`, `PROMPT_WEB_CURSOS.md`, `PROMPT_MOVIL_NOTIFICACIONES.md`, `PROMPT_WEB_NOTIFICACIONES.md` — guías de integración.
- ✅ `README.md`, `pasos.md`, `docs/PROGRESO_DESARROLLO.md` — estado y procedimiento operativo.

---

## 4. Lo que FALTA (backlog priorizado)

> **Estado actualizado al 19-11-2026 (noche): ver [`PENDIENTES.md`](./PENDIENTES.md)**, con lo que falta para cerrar la entrega, los pasos y su responsable.

### 🔴 Alta prioridad (bloquea la nota o la defensa)
1. **Verificación real de Supabase + EC2 + Cognito + E2E** — ✅ hecha el 20-11-2026 (ver `PENDIENTES.md` §1). Falta repetirla con lo agregado después: V4, eventos con ubicación, validación por GPS, `GetUser` y logout (`PENDIENTES.md`, ítem 10).
2. **Commit/push del trabajo pendiente** — ✅ el trabajo de esa iteración ya está commiteado.

### 🟡 Media prioridad
3. **Notificaciones** - ✅ historial persiste y devuelve registros reales. Scheduler corregido (dedup por evento+tipo, ventanas no solapadas). FCM soporta credenciales via env var. Sin credenciales, log warning + retorna false.
4. **Refresh de token** — no hay endpoint `/api/auth/refresh`; `TokenAuthenticator` (móvil) borra tokens ante 401.
5. **Roles literales `ESTUDIANTE`/`DOCENTE`** — si el docente exige los nombres exactos, hay que agregarlos en Cognito + Flyway + seguridad (cambio amplio).
6. **Datos semilla** — `SYNCPASS_DATOS_SEMILLA=true` por defecto; desactivar en producción.

### 🟢 Baja prioridad / mejoras
7. **API Gateway** — opcional en la rúbrica; hoy nginx cumple el rol.
8. **Cursos finalizados vs catálogo** — `CatalogoService` filtra proyectos finalizados pero carga todos los eventos/inscripciones (pueden quedar huérfanos).
9. **Script Cognito setup** — ✅ resuelto: `cognito-setup.ps1` aplica `AllowAdminCreateUserOnly=false`, compatible con el autoregistro público.
10. **Renombrar paquete** `com.backendapp.demo` (cosmético, no necesario).

---

## 5. Cómo correr el backend localmente

### Requisitos
- Java 21+
- Maven (wrapper incluido: `mvnw.cmd`)
- PostgreSQL local o Supabase (Session Pooler)

### Pasos
```powershell
cd C:\Src\monolito_backend_syncpass

# 1. Configurar variables (copiar .env.example y rellenar)
cp .env.example .env

# 2. Compilar y correr tests
.\mvnw.cmd test

# 3. Levantar la app (usa PostgreSQL local por defecto)
.\mvnw.cmd spring-boot:run

# 4. Verificar
curl http://localhost:8080/api/health
```

Por defecto `application.properties` apunta a PostgreSQL local (`localhost:5432`). Para Supabase, setear `DB_URL`, `DB_USER`, `DB_PASSWORD` como variables de entorno.

### Variables de entorno necesarias

| Variable | Descripción |
|---|---|
| `DB_URL` | JDBC URL de PostgreSQL (Supabase Session Pooler) |
| `DB_USER` | Usuario de BD |
| `DB_PASSWORD` | Contraseña de BD |
| `AWS_REGION` | Región de Cognito (ej. `us-east-1`) |
| `COGNITO_USER_POOL_ID` | ID del User Pool |
| `COGNITO_CLIENT_ID` | ID del App Client |
| `COGNITO_ISSUER` | URL del issuer de Cognito |
| `SYNCPASS_DATOS_SEMILLA` | `true`/`false` (datos demo) |
| `CORS_ALLOWED_ORIGINS` | Orígenes permitidos (Vercel + localhost) |
| `FCM_CREDENTIALS_JSON` | (Opcional) Credenciales Firebase |

---

## 6. Endpoints REST (resumen)

### Auth (públicos, salvo logout)
- `POST /api/auth/login` — login contra Cognito, devuelve access token + perfil.
- `POST /api/auth/registro` — registro público (rol `BENEFICIARIO`).
- `POST /api/auth/registro/confirmar` — confirma código.
- `POST /api/auth/registro/reenviar-codigo` — reenvía código.
- `POST /api/auth/logout` — autenticado; revoca los tokens en Cognito (204; 502 si Cognito no responde).

### Sync (autenticado)
- `GET /api/sync/catalogo` — descarga catálogo para offline.
- `POST /api/sync/asistencias` — sube hasta 500 marcas (idempotente).
- `POST /api/sync/encuestas` — sube hasta 500 encuestas.

### Cursos (autenticado; escritura ADMINISTRADOR o COORDINADOR)
- `GET /api/cursos`, `GET /api/cursos/{id}`, `POST`, `PUT`, `PATCH /desactivar`; `GET /api/cursos/recientes` es público.
- Eventos del curso: `GET /api/cursos/{cursoId}/eventos`, `POST /api/cursos/{cursoId}/eventos`, `PUT /api/cursos/{cursoId}/eventos/{eventoId}`.

### Usuarios (solo admin)
- `GET /api/usuarios`, `GET /api/usuarios/{id}`, `POST`, `PATCH /{id}/activo`.

### Reportes (coordinador/admin)
- `GET /api/eventos/{id}/metricas`, `GET /api/reportes/resumen`, `GET /api/reportes/asistencias.csv`.

### Notificaciones (historial implementado, FCM pendiente de credenciales)
- `POST /api/notifications/token`, `POST /api/notifications/manual`, `GET /api/notifications/historial` (envíos guardados en `notificacion_historial`).

### Health
- `GET /api/health` (público), `GET /actuator/health`.

---

## 7. Roles y equivalencias

| Rol Cognito (backend) | Significado | Rol en rúbrica |
|---|---|---|
| `ADMINISTRADOR` | Admin del sistema | Administrador |
| `COORDINADOR` | Docente/coordinador | Docente |
| `VOLUNTARIO` | Voluntario/monitor | Voluntario |
| `BENEFICIARIO` | Estudiante/asistente | Estudiante |

> **Nota:** `TipoParticipante.ESTUDIANTE` y `TipoParticipante.DOCENTE` clasifican asistentes en la tabla `participante`, **no son roles de autorización Cognito**. Si el docente exige roles literales `ESTUDIANTE`/`DOCENTE` en Cognito, hay que agregarlos (cambio amplio).

---

## 8. Migraciones de BD (Flyway)

- `V1__create_roles_and_users.sql` — roles y usuarios.
- `V2__dominio_syncpass.sql` — dominio completo (proyecto, evento, participante, inscripción, asistencia, encuesta).
- `V3__add_push_notifications.sql` - dispositivos push (notificaciones).
- `V4__notificacion_historial.sql` - historial de notificaciones enviadas.

> **Importante:** no editar V1 a V4 si ya se aplicaron en producción. Usar V5+ para cambios nuevos. El rollback del JAR no revierte Flyway. Los eventos con ubicación no necesitaron migración: `latitud`, `longitud` y `radio_metros` ya estaban en V2.

---

## 9. Repositorios relacionados

- **Backend:** `https://github.com/feliignaciodev/monolito_backend_syncpass` (este repo).
- **Frontend (React):** `https://github.com/BastianGomez-Dc/fullstack2-proyecto-kt` — desplegado en Vercel.
- **Móvil (Android):** `https://github.com/feliignaciodev/syncpass-movil` — Kotlin + Compose.

---

## 10. Próximos pasos sugeridos para Bastian

1. **Clonar y correr localmente** (sección 5).
2. **Verificar Supabase:** confirmar que V1 a V4 están aplicadas (V4 no está verificada).
3. **Desplegar en EC2** con `deploy/deploy.ps1` y capturar evidencia (health, login, sync).
4. **Configurar `CORS_ALLOWED_ORIGINS`** con el dominio de Vercel.
5. **Probar el flujo completo** desde el front en Vercel → backend EC2 → Supabase.
6. **(Opcional)** Completar notificaciones: historial y deduplicación ya están; faltan credenciales FCM de producción, tests e integración FCM en la app.
7. **(Opcional)** Agregar refresh de token.

---

## 11. Notas importantes

- **Secretos:** nunca commitear `.env` ni credenciales. El `.gitignore` ya protege `.env`, `*.pem`, `*.key`, etc. El `.env.example` es la plantilla.
- **Cobertura:** 125 tests, 80,6 % de líneas (JaCoCo; mínimo exigido 80 %). Reporte en `target/site/jacoco/index.html`.
- **No hay API Gateway desplegado:** nginx actúa como reverse proxy. API Gateway es opcional en la rúbrica.
- **Geolocalización:** la app móvil toma la ubicación del GPS (`LocationManagerCompat`) y el backend recalcula la distancia al recinto del evento; el recinto se fija en el panel web sobre un mapa de OpenStreetMap.
- **Datos semilla:** `SYNCPASS_DATOS_SEMILLA=true` por defecto; desactivar en producción.

---

## 12. Contacto

- Repositorio mantenido por: `feliignaciodev`.
- Para dudas sobre arquitectura, revisar `docs/ARQUITECTURA.md` y `docs/ALCANCE.md`.
- Para el procedimiento de despliegue, revisar `pasos.md` y `deploy/`.
