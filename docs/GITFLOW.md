# GitFlow — SyncPass

Flujo de ramas formal. Se aplica igual en los 3 repositorios. **Commits semánticos y atómicos** (Conventional Commits: `feat`, `fix`, `docs`, `test`, `style`, `refactor`, `build`, `chore`, `perf`, `ci`). No se commitea directo a `main` ni a `develop`. **No se commitean secretos.**

## Ramas

| Rama | Origen | Destino | Uso |
|---|---|---|---|
| `main` | — | — | **Producción / entrega.** Al final, todo va aquí. Solo recibe merge de `release/*`, `hotfix/*` y, al cerrar, de `develop`. |
| `develop` | `main` | `main` (vía release o cierre) | Integración de features. Punto de partida de `feature/*`, `release/*`. |
| `feature/<alcance>` | `develop` | `develop` | Nueva funcionalidad. Ej.: `feature/ubicacion-alumno`, `feature/geolocalizacion`. |
| `release/<vX.Y.Z>` | `develop` | `main` + back-merge a `develop` | Estabilización, última QA y subida de versión antes de producción. |
| `hotfix/<descripcion>` | `main` | `main` + back-merge a `develop` | Arreglo urgente en producción. |

## Regla del usuario

**Al final siempre irá todo a `main`.** La entrega se cierra con `main` sincronizada:

```bash
git checkout main
git merge --no-ff develop        # o merge de release/hotfix
git push origin main
git checkout develop && git push origin develop   # develop al día
```

Criterio de cierre: **`main == develop == origin/main == origin/develop`**, working trees limpios, pruebas ≥ 80 % (hoy los 3 repos ya cumplen).

Nuestra práctica previa a formalizar GitFlow era `main == develop` + ramas de trabajo ad hoc (`1-geolocalizacion`, `2-geolocalizacion`, `3-geolocalizacion`, `feature/*`, `wip/*`, `clase-*`, `desarrollo`, …). De aquí en adelante, las features nuevas nacen como `feature/*`. **Las ramas ya mergeadas quedan como candidatas a borrado; no se borran sin confirmación.**

## Flujo habitual (feature)

```bash
git fetch origin
git checkout develop && git pull origin develop
git checkout -b feature/<alcance>
# ... commits semánticos ...
# PR contra develop (revisión + CI verde) o merge a develop:
git checkout develop && git merge --no-ff feature/<alcance>
git push origin develop
# al cerrar el release/entrega: todo a main (ver arriba)
```

## Release y hotfix

```bash
# release
git checkout -b release/<vX.Y.Z> develop
# QA; fixes; versión
git checkout main && git merge --no-ff release/<vX.Y.Z> && git push origin main
git checkout develop && git merge --no-ff release/<vX.Y.Z> && git push origin develop

# hotfix
git checkout -b hotfix/<descripcion> main
# fix; test
git checkout main && git merge --no-ff hotfix/<descripcion> && git push origin main
git checkout develop && git merge --no-ff hotfix/<descripcion> && git push origin develop
```

## Relación con la infraestructura

GitFlow no requiere nube. Si **EC2 está apagada**, **Supabase pausado** y **Vercel pausado**, los commits/merges funcionan igual; el redespliegue del backend se hace al levantar la instancia (ver `README`/`PENDIENTES`). No se afirma producción sin verificarla.

## Limpieza de ramas

Confirmado por el usuario. Se borraron en `origin` las ramas totalmente mergeadas en `main`. No se tocaron `main`, `develop`, `origin/HEAD`, ni ramas sin mergear.

Estado actual:
- Android: `origin/main`, `origin/develop`.
- Backend: `origin/main`, `origin/develop`, `origin/wip/api-gateway` (NO mergeada; conservada).
- Frontend: `origin/main`, `origin/develop`, `origin/clase-9-10` (NO mergeada; conservada).

`origin/wip/api-gateway` y `origin/clase-9-10` no se borran porque tienen commits no integrados en `main`.

## Nota de implementación

La extensión `git flow` **no está instalada**; esto se implementa como **convención documentada + estructura de ramas**, sin inventar comandos. `git flow init` podría añadirse si se instala la extensión, pero no es obligatorio.
