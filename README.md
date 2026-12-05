# Codemon TCG

> **In short:** Codemon TCG is a real-time online trading card game built as a team project for a university programming course (UTN FRC, Argentina, 2026).
> Spring Boot 3 / Java 21 API with a server-side rules engine, STOMP over WebSocket, ELO matchmaking and PvE bots; Angular 21 front end.
> JWT auth with single active session and e-mail 2FA, Google login, Mercado Pago sandbox payments, PostgreSQL, Redis, MinIO.
> Runs with Docker Compose, including Prometheus, Grafana and Tempo. The rest of this document is in Spanish.

Juego de cartas coleccionables online: partidas en tiempo real contra otra persona o contra un bot, con las reglas validadas en el servidor.

![Java 21](https://img.shields.io/badge/Java-21-437291)
![Spring Boot 3.3](https://img.shields.io/badge/Spring%20Boot-3.3-6DB33F)
![Angular 21](https://img.shields.io/badge/Angular-21-DD0031)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1)
![Redis 7](https://img.shields.io/badge/Redis-7-DC382D)
![Docker Compose](https://img.shields.io/badge/Docker-Compose-2496ED)

![Turno de una partida contra el bot: asignar energía, terminar el turno y ver la jugada del rival](docs/media/partida-turno.gif)

<!-- GIF: portada-jugabilidad.gif — turno completo con ataque: asignar energía, atacar, daño aplicado y respuesta del rival, en plano de tablero -->
*GIF de portada provisorio: falta la versión con un ataque.*

## Aviso

Proyecto académico hecho por fans para **Programación III, UTN Facultad Regional Córdoba, 2026**. No tiene fines comerciales ni relación con Nintendo, Game Freak o The Pokémon Company; las marcas, nombres e ilustraciones de cartas pertenecen a sus dueños. Los pagos funcionan contra el sandbox de Mercado Pago. Es un **proyecto de equipo**.

El README que entregó el equipo se conserva en [docs/README-equipo.md](docs/README-equipo.md).

## Qué se puede hacer

### Tres modos de juego
Contra un bot (tres dificultades), sala privada con un código de 6 caracteres, o cola clasificatoria.

<!-- GIF: modos-y-sala-privada.gif — selector de modo, crear sala, el segundo navegador entra con el código y ambos marcan "listo" -->
*GIF pendiente.*

### Partida en tiempo real
El motor de reglas corre en el servidor. Cada jugada se envía por REST y el resultado llega a los dos jugadores por WebSocket. → [Juego y bots](docs/juego-y-bots.md)

<!-- GIF: pvp-dos-ventanas.gif — dos navegadores lado a lado; la jugada de uno aparece en la pantalla del otro y se manda un mensaje por el chat -->
*GIF pendiente (el de arriba es contra el bot).*

### Clasificatoria con ELO y ranking
La cola empareja por rating, y al cerrar la partida se recalculan ELO, liga y experiencia.

![Cola clasificatoria: búsqueda, rival encontrado y cuenta regresiva](docs/media/clasificatoria.gif)

![Resultado con el ELO nuevo, tabla de posiciones y perfil](docs/media/ranking.gif)

### Colección y mazos
Constructor con las reglas del mazo (60 cartas, 4 copias por nombre) validadas en el front y otra vez en la API, autocompletado y tres mazos iniciales. → [Tienda, colección y pagos](docs/pagos.md#colección-y-mazos)

![Armado de un mazo en el constructor](docs/media/mazos.gif)

### Tienda y apertura de sobres
Sobres que se compran con la moneda del juego, con descuento de saldo y registro del movimiento en la misma transacción.

![Compra de un sobre y pantalla de apertura](docs/media/sobres.gif)

<!-- GIF: sobres-revelado.gif — revelado carta por carta y resumen del sobre, por debajo de 10 MB -->
*Falta el GIF del revelado.*

### Monedas con Mercado Pago
Tres paquetes en pesos; el checkout se abre en otra pestaña y las monedas se acreditan cuando la API verifica el pago con Mercado Pago.

![Paquetes de monedas](docs/media/monedas.gif)

<!-- GIF: mercadopago-checkout.gif — pago en sandbox, vuelta a la tienda con el saldo actualizado e historial, sin mostrar el mail del comprador ni la tarjeta -->
*Falta el tramo del checkout.*

### Login con 2FA y Google
Si la IP es nueva, pide un código de 6 dígitos por correo. Iniciar sesión en otro dispositivo cierra la sesión anterior. → [Autenticación](docs/autenticacion.md)

<img src="docs/media/2fa-codigo.png" alt="Pantalla del segundo factor con el código de 6 dígitos" width="640">

<!-- GIF: login-2fa-google.gif — usuario y contraseña, pantalla del código, entrada al juego; botón de Google sin mostrar la selección de cuentas -->
*GIF pendiente.*

## Arquitectura

![Diagrama de arquitectura](docs/media/arquitectura.svg)

- Un solo punto de entrada: Nginx sirve la SPA de Angular y hace de proxy para `/api`, `/ws`, `/oauth2` y `/minio`. La API no publica puerto.
- Las acciones de juego entran por `POST /api/games/{id}/action`. Lo que cambia sale por STOMP: un canal público por partida y colas privadas por jugador.
- PostgreSQL guarda usuarios, mazos, partidas y un snapshot JSON del estado después de cada acción; el esquema lo maneja Flyway (60 migraciones).
- Redis tiene la cola de matchmaking, la lista negra de JWT, los locks distribuidos por partida, la presencia y los límites de peticiones.
- MinIO sirve las imágenes de las cartas, que la API descarga de pokemontcg.io en el primer arranque.
- Prometheus, Grafana y Tempo vienen en el mismo Compose, con tableros y fuentes de datos versionados en el repositorio.

Versión PNG del diagrama: [docs/media/arquitectura.png](docs/media/arquitectura.png). Detalle, datos e infraestructura: [docs/arquitectura.md](docs/arquitectura.md).

## Cómo está hecho

| Tema | En una línea | Detalle |
|---|---|---|
| Tiempo real | STOMP sobre SockJS; el JWT se valida en el `CONNECT` y cada suscripción a una partida o sala se autoriza | [juego-y-bots.md](docs/juego-y-bots.md#tiempo-real) |
| Motor de juego | Máquina de estados, cadena de handlers para el ataque, lock por partida en Redis, temporizador y reconexión | [juego-y-bots.md](docs/juego-y-bots.md#motor-de-juego) |
| Bots | EASY sigue un orden fijo y ataca al azar; MEDIUM no desperdicia energía y busca el knockout; HARD juega entrenadores y puntúa cada acción | [juego-y-bots.md](docs/juego-y-bots.md#bots) |
| Matchmaking y ELO | Sorted set en Redis, ventana de ±100 que crece hasta ±300, K = 32, seis ligas | [juego-y-bots.md](docs/juego-y-bots.md#modalidades-matchmaking-y-progresión) |
| Autenticación | JWT de 15 min + refresh guardado como hash, una sesión activa, IPs de confianza por 7 días, 2FA, OAuth2 | [autenticacion.md](docs/autenticacion.md) |
| Pagos y tienda | Preferencia de Mercado Pago, verificación contra su API y libro de movimientos de monedas | [pagos.md](docs/pagos.md) |
| Observabilidad | Métricas propias con Micrometer, 5 tableros de Grafana y trazas en Tempo | [más abajo](#observabilidad) |
| Calidad | 2.581 tests de backend, specs de Angular y E2E con Playwright | [más abajo](#calidad) |

## Observabilidad

![Recorrido del tablero Sistema en Grafana](docs/media/grafana.gif)

| Negocio | Contenedores |
|---|---|
| ![Tablero de negocio](docs/media/grafana-negocio.png) | ![Tablero de contenedores](docs/media/grafana-contenedores.png) |

- Prometheus consulta cada 15 s la API (`/actuator/prometheus`), `postgres_exporter`, `redis_exporter`, cAdvisor y a sí mismo.
- `CodemonMetrics` agrega métricas del juego: usuarios online, ausentes y en partida, sesiones WebSocket, partidas iniciadas, terminadas y canceladas, duración, cola de matchmaking, sobres, monedas compradas e ingresos en pesos.
- Cinco tableros provisionados desde `infra/monitoring/grafana`: Sistema, Contenedores, Negocio, PostgreSQL y Redis.
- Las trazas salen por OTLP hacia Tempo con muestreo del 100 % (`TRACING_SAMPLING`). Guía y consultas TraceQL: [infra/monitoring/TRACING.md](infra/monitoring/TRACING.md).

<!-- GIF: tempo-traza.gif — Grafana Explore con Tempo: abrir la traza de un request y ver la cascada de spans -->
*Falta la captura de trazas.*

![Targets de Prometheus en UP](docs/media/prometheus-targets.png)

## Calidad

Backend, corrida completa del **5 de diciembre de 2026** sobre esta rama: **2.581 tests, 0 fallos**.

| Cobertura JaCoCo (backend) | |
|---|---|
| Líneas | 96,3 % |
| Instrucciones | 96,0 % |
| Ramas | 86,6 % |

La medición excluye DTOs, entidades, configuración, seeds, métricas, jobs, excepciones y el handler de OAuth2 (ver `BE/pom.xml`). El reporte entregado está en [docs/jacoco-report](docs/jacoco-report).

- JUnit 5 y Mockito; el motor tiene casos de integración nombrados por regla (mulligan, evolución, knockout, victoria por premios y por quedarse sin Pokémon).
- Front: specs de Angular con Karma/Jasmine. No los corrí completos en este corte, así que no doy cifra de cobertura.
- E2E con Playwright en [FE/e2e](FE/e2e): login hasta el lobby, y crear mazo → partida PvE → un turno. El perfil `e2e` desactiva el 2FA por IP nueva solo para esas corridas.
- No hay integración continua que compile o corra tests: el único workflow de GitHub Actions automatiza issues y pull requests.

## Mi rol

<!-- TODO Facundo: una o dos frases sobre tu rol dentro del equipo (cómo se repartieron los tres equipos, de qué te encargabas). -->

**Commits** (`git shortlog -sne` sobre las ramas del repositorio del equipo, corte al **27 de junio de 2026**, fin de la entrega): **228** a mi nombre, **190** sin contar merges, bajo dos identidades de Git. Sin merges es la cifra más alta del equipo (la siguiente es 184). Cerca de la mitad de esos 190 son de un mundo 3D experimental que se sacó antes de la entrega.

<!-- TODO Facundo: hay además 145 commits sin merges (146 en total) firmados con tu correo pero con el nombre de usuario de otra persona del equipo. No están contados. Confirmá de quién son. -->

Según los commits a mi nombre, en lo que quedó en el producto trabajé en:

- Observabilidad: trazas distribuidas con Tempo, métricas de presencia y de usuarios en partida.
- Presencia en tiempo real (activo, ausente, en partida) y modo de partida visible para los amigos.
- Sesiones: desplazamiento entre pestañas y corrección del guardado de IPs de confianza.
- Tienda: monto del paquete premium, condición de carrera en el saldo e historial de compras.
- Rendimiento del front (render e imágenes), sonido y música.
- Calidad: specs de front y back, flujo E2E con Playwright, casos de integración del motor y las fachadas `RuleValidator` y `TurnManager`.
- Chat de los bots en español e inglés, y documentación de los entregables.

<!-- TODO Facundo: revisar la lista; agregar lo que hiciste sin commit propio (liderazgo, deploy en el servidor, revisiones). -->

**Después de la entrega** (diciembre de 2026) corregí, por mi cuenta:

- el ranking no se actualizaba al terminar una clasificatoria: la vista materializada se refrescaba antes del commit;
- el porcentaje de victorias aparecía como fracción en la tabla de posiciones;
- las rutas inexistentes respondían 500 en vez de 404;
- el login con Google armaba el `redirect_uri` sin el puerto detrás de Nginx;
- faltaba un texto traducido en el tablero;
- dos paneles de Grafana (requests por endpoint y por código HTTP) se leían mal.

## Cómo levantarlo

Requisitos: Docker Desktop (o Docker Engine con Compose v2), una conexión a internet para el primer arranque y Bash para el script.

```bash
cp .env.example .env     # opcional: el script lo copia si no existe
./start-demo.sh
```

La primera corrida descarga las imágenes de las cartas y las sube a MinIO (unos minutos). La app queda en <http://localhost:8088>, Grafana en <http://localhost:3000> y Prometheus en <http://localhost:9090>.

Sin completar `.env` no funcionan el correo (verificación de cuenta y 2FA), el login con Google (`OAUTH_GOOGLE_*`) ni los pagos (`MP_ACCESS_TOKEN`). Como el registro exige verificar el correo, para crear cuentas nuevas hace falta SMTP.

### La imagen de MinIO ya no está en Docker Hub

`minio/minio` y `minio/mc` dejaron de poder descargarse, así que `start-demo.sh` falla en una máquina que no las tenga en caché. Se reemplazan con un archivo local, por ejemplo `docker-compose.minio-fix.yml`:

```yaml
services:
  minio:
    image: bitnamilegacy/minio:2024.9.22
    user: root
    entrypoint: ["minio"]
    command: ["server", "/data", "--console-address", ":9001"]

  minio_setup:
    image: bitnamilegacy/minio-client:2024.9.16
    user: root
    entrypoint: >
      /bin/sh -c "
      mc alias set local http://minio:9000 ${MINIO_USER:-codemon} ${MINIO_PASSWORD:-codemon123};
      mc mb --ignore-existing local/codemon-cards;
      mc anonymous set download local/codemon-cards;
      exit 0;
      "
```

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml -f docker-compose.minio-fix.yml --env-file .env up -d --build
```

### Problema conocido

Swagger UI queda en blanco a través de Nginx: la regla de caché por extensión (`.js`, `.css`) le gana a `location /swagger-ui`. El contrato en `/v3/api-docs` sí responde.

![Los contenedores del stack de demo](docs/media/docker-compose-ps.png)

## Documentación

- [Arquitectura, datos e infraestructura](docs/arquitectura.md)
- [Autenticación y sesiones](docs/autenticacion.md)
- [Juego, bots, modalidades y tiempo real](docs/juego-y-bots.md)
- [Tienda, colección, mazos y pagos](docs/pagos.md)
- [Documentación original del equipo](docs/INDICE.md)

## Equipo y créditos

Trabajo práctico integrador hecho en equipo.

<!-- TODO Facundo: nombres con su permiso -->

Datos e imágenes de cartas: [pokemontcg.io](https://pokemontcg.io), set XY1.

<!-- TODO Facundo: créditos de música y efectos de sonido (hay commits que mencionan Epidemic Sound; revisar la licencia antes de hacer público el repo) y de los modelos 3D que quedan en el historial. -->
