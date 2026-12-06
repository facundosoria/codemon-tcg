# Arquitectura, datos e infraestructura

[← README](../README.md)

![Diagrama de arquitectura](media/arquitectura.svg)

## Componentes

| Componente | Tecnología | Qué hace |
|---|---|---|
| `front` | Nginx 1.27 con el build de Angular 21 | Sirve la SPA y es el único punto de entrada (`:8088` en local) |
| `api` | Spring Boot 3.3, Java 21 | REST, WebSocket STOMP, motor de juego, bots, matchmaking, tienda |
| `postgres` | PostgreSQL 16 | Datos persistentes y snapshots de partidas |
| `redis` | Redis 7 (AOF, `volatile-lru`) | Estado efímero y coordinación |
| `minio` | MinIO | Imágenes de cartas |
| `prometheus`, `grafana`, `tempo` | 2.54, 11.2, 2.6 | Métricas, tableros y trazas |
| `postgres_exporter`, `redis_exporter`, `cadvisor` | | Métricas de la base, de Redis y de los contenedores |

El backend está separado por dominios (`auth`, `cards`, `decks`, `booster`, `shop`, `lobby`, `game`, `friends`, `users`, `shared`). Dentro de `game`, el paquete `engine` declara puertos ([`EventPublisherPort`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/port/EventPublisherPort.java), [`SnapshotRepositoryPort`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/port/SnapshotRepositoryPort.java), [`MatchClosurePort`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/port/MatchClosurePort.java), [`RandomizerPort`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/game/engine/port/RandomizerPort.java)). Las implementaciones, con STOMP y JPA, están en otros paquetes. El front está organizado por *features* (`auth`, `game`, `lobby`, `shop`, `decks`, `collection`, `friends`, `leaderboard`, `profile`, `wallet`, `pokedex`, `home`).

## Nginx

Configuración: [`FE/nginx.conf`](../FE/nginx.conf) (base) y [`FE/nginx.server.conf`](../FE/nginx.server.conf) (demo y servidor).

| Ruta | Destino |
|---|---|
| `/` | SPA (`try_files` → [`index.html`](../FE/src/index.html), que se sirve con `no-cache`) |
| `/api/` | `api:8080` |
| `/ws/` | `api:8080`, con upgrade a WebSocket y timeout de 24 h |
| `/oauth2/`, `/login/oauth2/` | `api:8080`, con `X-Forwarded-Host` y `X-Forwarded-Port` tomados del `Host` |
| `/actuator/health`, `/swagger-ui`, `/v3/api-docs` | `api:8080` |
| `/minio/` | `minio:9000`, con caché de un año |

Los bundles compilados llevan hash en el nombre y se cachean un año. En `nginx.server.conf`, las imágenes y el audio (sin hash) se cachean 30 días. Las rutas de Swagger usan `^~` para que esa regla de caché por extensión no capture sus `.js` y `.css`. El `charset utf-8` está forzado porque sin él se rompían los caracteres multibyte de los bundles.

## PostgreSQL

- El esquema lo maneja **Flyway**, con 61 migraciones ([`BE/src/main/resources/db/migration`](../BE/src/main/resources/db/migration)) y Hibernate en `ddl-auto: validate`.
- La tabla de posiciones es una **vista materializada** (`leaderboard`) que se refresca con `CONCURRENTLY` después del commit de cada partida clasificatoria. Si el refresh falla, se registra y la partida queda cerrada igual.
- El estado de cada partida se guarda como **snapshot JSON** después de cada acción. Al terminar se podan y quedan los últimos 3.
- Los movimientos de la moneda del juego quedan en `wallet_transactions`, con motivo, referencia y saldo resultante.

## Redis

| Uso | Clave / mecanismo | Vida |
|---|---|---|
| Lista negra de access tokens | `blacklist:jwt:{jti}` | lo que le quede al token |
| Cola clasificatoria | sorted set `matchmaking:queue` (puntaje = rating) | |
| Hora de entrada a la cola | `matchmaking:timestamp:{userId}` | 10 min |
| Locks distribuidos | `RedisLockRegistry`: por partida, por sala, tick de matchmaking y de timeouts | 30 s |
| Presencia para los amigos | `presence:{userId}` | 90 s |
| Estado para las métricas (activo, ausente, en partida) | `hbstate:{userId}` con prefijo de entorno | |
| Sesiones WebSocket abiertas | `ws_sessions:{userId}` | 1 h |
| Eventos sociales | canal pub/sub `social:events` | |
| Límite de peticiones | `ratelimit:{endpoint}:{ip}` | la ventana |
| Espera del sobre diario | `booster:cooldown:{userId}` | 24 h |

Todas las claves pasan por [`RedisKeyBuilder`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/redis/RedisKeyBuilder.java).

## MinIO y el seed de cartas

[`CardSeedRunner`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/seed/CardSeedRunner.java) lee `seed/cards.json` (146 cartas del set XY1), descarga las imágenes de pokemontcg.io con 20 hilos y hasta 3 intentos, y las sube al bucket. Es idempotente. Si las cartas ya están completas, no hace nada. [`CardCatalogFlywayCallback`](../BE/src/main/java/ar/edu/utn/frc/tup/piii/shared/seed/CardCatalogFlywayCallback.java) precarga filas mínimas antes de las migraciones que tienen claves foráneas contra el catálogo. Después corren los seeds de mazos iniciales, sobres, efectos de ataque y el mazo del bot difícil.

## Docker Compose

| Archivo | Para qué |
|---|---|
| `docker-compose.yml` | Base: API, front y monitoreo. La base de datos, Redis y MinIO se consumían de un servidor remoto del equipo por túnel |
| `docker-compose.demo.yml` | Agrega PostgreSQL, Redis y MinIO locales (`start-demo.sh`) |
| `docker-compose.server.yml` | Deploy en el servidor: infraestructura propia y front en el puerto 80 (HTTP; HTTPS quedó pendiente) |
| `docker-compose.e2e.yml` | Activa el perfil `e2e` para las pruebas con Playwright |

Las imágenes de la API y del front se construyen en dos etapas (Maven → JRE 21 con usuario sin privilegios; Node 20 → Nginx). La API tiene un tope de 1 GB de memoria y 1,5 CPU. El front, de 192 MB.

Sobre la imagen de MinIO y el resto del arranque, ver la [guía para levantarlo en local](levantar-local.md#minio).

## API

![Swagger UI de la API](media/swagger.png)

La documentación OpenAPI la genera springdoc (`/v3/api-docs`). Hoy solo escanea los paquetes `controllers`, `cards`, `auth` y `friends`. Con el stack levantado, Swagger UI se abre en <http://localhost:8088/swagger-ui/index.html>.

## Documentación del equipo relacionada

[Diagramas](05-referencia-tecnica/DIAGRAMAS.md) · [Patrones de diseño](05-referencia-tecnica/PATRONES_DISENO.md) · [Base de datos](05-referencia-tecnica/BD_Y_TABLAS.md) · [Despliegue](07-infraestructura/MANUAL_DESPLIEGUE.md)

Es la documentación de la entrega, así que en algunos puntos puede estar desactualizada respecto del código.
